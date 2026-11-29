package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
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
import com.example.util.KhataUtils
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
    onRecordPayment: (Double, String, String) -> Unit,
    onAddDebit: (Double, String) -> Unit,
    onApplyInterest: (Double, String) -> Unit,
    onShareKhataLink: ((Customer) -> Unit)? = null,
    onRegenerateKhataLink: ((Customer) -> Unit)? = null,
    onSendSmsReminder: ((Customer) -> Unit)? = null,
    onSendWhatsAppReminder: ((Customer) -> Unit)? = null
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
                        .widthIn(max = 680.dp)
                        .fillMaxHeight(0.88f)
                        .padding(vertical = 12.dp)
                } else {
                    Modifier
                        .fillMaxWidth(0.96f)
                        .fillMaxHeight(0.92f)
                        .padding(vertical = 10.dp)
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
                    onShareKhataLink = onShareKhataLink,
                    onRegenerateKhataLink = onRegenerateKhataLink,
                    onSendSmsReminder = onSendSmsReminder,
                    onSendWhatsAppReminder = onSendWhatsAppReminder
                )
            }
        }
    }
}

@Composable
fun CustomerLedgerPaneContent(
    customer: Customer,
    allLedgerEntries: List<LedgerEntry>,
    sales: List<Sale> = emptyList(),
    allSaleItems: List<SaleItem> = emptyList(),
    isEmbeddedPane: Boolean = false,
    onDismiss: () -> Unit = {},
    onRecordPayment: (Double, String, String) -> Unit,
    onAddDebit: (Double, String) -> Unit = { _, _ -> },
    onApplyInterest: (Double, String) -> Unit = { _, _ -> },
    onShareKhataLink: ((Customer) -> Unit)? = null,
    onRegenerateKhataLink: ((Customer) -> Unit)? = null,
    onSendSmsReminder: ((Customer) -> Unit)? = null,
    onSendWhatsAppReminder: ((Customer) -> Unit)? = null
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()

    // Selected Tab: 0 = History, 1 = Bills & Orders, 2 = Summary
    var selectedTab by remember { mutableIntStateOf(0) }

    // Date filter for History
    var selectedDateFilter by remember { mutableStateOf("All Time") }
    var showPaymentDialog by remember { mutableStateOf(false) }

    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()) }

    // Customer specific ledger entries (deterministic descending order matching LedgerCalculator replay)
    val customerEntries = remember(allLedgerEntries, customer.id) {
        allLedgerEntries
            .filter {
                it.partyId == customer.id &&
                    (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
            }
            .sortedWith(compareByDescending<LedgerEntry>({ it.datetime }).thenByDescending { it.id })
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

    Column(modifier = Modifier.fillMaxSize()) {

                // Top Profile Header Banner
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = appColors.elevatedSurface,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(appColors.subtleSurface),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = customer.name.take(2).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = appColors.textPrimary
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = customer.name,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (customer.phone.isNotBlank()) "Ph: ${customer.phone}" else "No Phone",
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                    if (customer.phone.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Default.Call,
                                            contentDescription = "Call",
                                            tint = appColors.infoAccent,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable {
                                                    try {
                                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.phone}")))
                                                    } catch (e: Exception) {}
                                                }
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Default.Chat,
                                            contentDescription = "Chat",
                                            tint = appColors.successGreen,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable {
                                                    onSendWhatsAppReminder?.invoke(customer)
                                                        ?: KhataUtils.sendWhatsAppReminder(context, customer, isBn)
                                                }
                                        )
                                    }
                                }
                            }
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (isBn) "বাকি খাতা (Due Balance)" else "Due Balance",
                                fontSize = 10.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", customer.balance)}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (customer.balance > 0.01) appColors.dangerAccent else appColors.successGreen
                            )
                        }
                    }
                }

                // Sub Navigation Tabs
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
                        text = { Text("History (${customerEntries.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Bills & Orders (${customerSales.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Summary", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    )
                }

                // Tab Content Body
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    when (selectedTab) {
                        0 -> {
                            // History Tab Content
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp)
                            ) {
                                // Date Filter Chips
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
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

                                Spacer(modifier = Modifier.height(10.dp))

                                // Total Received / Credit Given Summary Strip
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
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
                                            color = appColors.successGreen
                                        )

                                        Text(
                                            text = "Credit Given: ₹${String.format(Locale.US, "%.2f", totalCreditGiven)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = appColors.dangerAccent
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Ledger Transactions List
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(filteredCustomerEntries, key = { it.id }) { entry ->
                                        val isPayment = KhataUtils.isPaymentEntry(entry)
                                        val relatedSale = customerSales.find { it.id == entry.referenceId }
                                        val relatedItems = if (relatedSale != null) allSaleItems.filter { it.saleId == relatedSale.id } else emptyList()
                                        val isExpanded = expandedItemsMap[entry.id] == true
                                        val balanceSnapshot = runningBalancesByEntryId[entry.id]

                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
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

                                                if (balanceSnapshot != null) {
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    LedgerBalanceTransitionStrip(
                                                        snapshot = balanceSnapshot,
                                                        entryId = entry.id,
                                                        isSupplier = false,
                                                        isBn = isBn
                                                    )
                                                }

                                                if (relatedItems.isNotEmpty()) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(
                                                        modifier = Modifier
                                                            .clickable { expandedItemsMap[entry.id] = !isExpanded }
                                                            .padding(vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "View Items (${relatedItems.size})",
                                                            fontSize = 11.sp,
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

                                                    AnimatedVisibility(visible = isExpanded) {
                                                        Column(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(top = 6.dp)
                                                        ) {
                                                            relatedItems.forEach { item ->
                                                                val name = if (isBn && item.productNameBn.isNotBlank()) item.productNameBn else item.productNameEn
                                                                Text(
                                                                    text = "• $name: ${item.quantity} @ ₹${item.unitPrice} = ₹${item.subtotal}",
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
                        }

                        1 -> {
                            // Bills & Orders Tab Content
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(customerSales, key = { it.id }) { sale ->
                                    val saleItems = allSaleItems.filter { it.saleId == sale.id }

                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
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
                                                Column {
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
                                                        color = appColors.dangerAccent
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
                                                    val name = if (isBn && item.productNameBn.isNotBlank()) item.productNameBn else item.productNameEn
                                                    Text(
                                                        text = "• $name: ${item.quantity} @ ₹${item.unitPrice} = ₹${item.subtotal}",
                                                        fontSize = 11.sp,
                                                        color = appColors.textSecondary
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        onSendSmsReminder?.invoke(customer)
                                                            ?: KhataUtils.sendSmsReminder(context, customer, isBn)
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary),
                                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                                ) {
                                                    Icon(imageVector = Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("SMS Bill", fontSize = 11.sp)
                                                }

                                                Spacer(modifier = Modifier.width(6.dp))

                                                Button(
                                                    onClick = {
                                                        onSendWhatsAppReminder?.invoke(customer)
                                                            ?: KhataUtils.sendWhatsAppReminder(context, customer, isBn)
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = Color(0xFF15803D),
                                                        contentColor = Color.White
                                                    )
                                                ) {
                                                    Icon(imageVector = Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("WhatsApp Bill", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        2 -> {
                            // Summary Tab Content
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp)
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text("Customer Info", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Name: ${customer.name}", fontSize = 12.sp, color = appColors.textSecondary)
                                        Text("Phone: ${customer.phone.ifBlank { "N/A" }}", fontSize = 12.sp, color = appColors.textSecondary)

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

                // Bottom Quick Action Controls Bar
                val regenerateTint = if (appColors.isDark) Color(0xFFA5B4FC) else Color(0xFF6366F1)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = appColors.cardSurface,
                    tonalElevation = 8.dp,
                    shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onShareKhataLink?.invoke(customer)
                                            ?: KhataUtils.shareKhataLink(context, customer, isBn)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("dialog_share_khata_link"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, tint = appColors.infoAccent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "খাতা লিঙ্ক" else "Share Khata",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.infoAccent
                                )
                            }

                            if (onRegenerateKhataLink != null) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onRegenerateKhataLink(customer) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("dialog_regenerate_khata_link"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Regenerate Link", tint = regenerateTint, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "নতুন লিঙ্ক" else "New Link",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = regenerateTint
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onSendSmsReminder?.invoke(customer)
                                            ?: KhataUtils.sendSmsReminder(context, customer, isBn)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Sms, contentDescription = null, tint = appColors.textPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("SMS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                            }

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onSendWhatsAppReminder?.invoke(customer)
                                            ?: KhataUtils.sendWhatsAppReminder(context, customer, isBn)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Chat, contentDescription = null, tint = appColors.successGreen, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("WhatsApp", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.successGreen)
                            }

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        Toast.makeText(context, "Printing Ledger Report...", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, tint = appColors.textPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Print", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { showPaymentDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = if (isTablet) 48.dp else 44.dp),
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

                            if (!isEmbeddedPane) {
                                Spacer(modifier = Modifier.width(10.dp))

                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.heightIn(min = if (isTablet) 48.dp else 44.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary)
                                ) {
                                    Text("Close", fontSize = adaptiveBodySize(13.sp, 14.sp))
                                }
                            }
                        }
                    }
                }
            }

    if (showPaymentDialog) {
        CustomPaymentAndKhataDialog(
            partyName = customer.name,
            currentDueBalance = customer.balance,
            isSupplier = false,
            onDismissRequest = { showPaymentDialog = false },
            onSavePayment = { amount, isCreditGiven, mode, note ->
                if (amount > 0.0) {
                    if (isCreditGiven) {
                        onAddDebit(amount, note)
                    } else {
                        onRecordPayment(amount, mode, note)
                    }
                    showPaymentDialog = false
                }
            }
        )
    }
}
