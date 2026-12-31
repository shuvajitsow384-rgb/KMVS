package com.example.ui.screens.khata

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.SaleItem
import com.example.data.model.Supplier
import com.example.ui.components.LedgerBalanceTransitionStrip
import com.example.ui.components.LedgerProofPhotoBadge
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.TABLET_MAX_CONTROL_WIDTH
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.util.KhataHistoryDisplayItem
import com.example.util.KhataHistoryGroupingHelper
import com.example.util.KhataUtils
import com.example.utils.LedgerBalanceSnapshot
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val PERIOD_OPTIONS = listOf(
    "All Time",
    "Today",
    "Yesterday",
    "Last 7 Days",
    "This Month",
    "Custom Range"
)

private val PARTY_OPTIONS = listOf(
    "All Parties",
    "Customers",
    "Suppliers"
)

private val ENTRY_OPTIONS = listOf(
    "All Entries",
    "Payments In/Out",
    "Credit Sales / Invoices"
)

class KhataTransactionHistoryState(
    val dateTimeFormat: SimpleDateFormat,
    val shortDateFormat: SimpleDateFormat
) {
    var searchQuery by mutableStateOf("")
    var selectedPeriod by mutableStateOf("All Time")
    var selectedPartyFilter by mutableStateOf("All Parties")
    var selectedEntryFilter by mutableStateOf("All Entries")
    var customStartMillis by mutableStateOf<Long?>(null)
    var customEndMillis by mutableStateOf<Long?>(null)
    var showStartDatePicker by mutableStateOf(false)
    var showEndDatePicker by mutableStateOf(false)
    val expandedItemsMap = mutableStateMapOf<String, Boolean>()

    var customerMap by mutableStateOf<Map<String, Customer>>(emptyMap())
    var customerNameMap by mutableStateOf<Map<String, String>>(emptyMap())
    var supplierNameMap by mutableStateOf<Map<String, String>>(emptyMap())
    var saleItemsBySaleId by mutableStateOf<Map<String, List<SaleItem>>>(emptyMap())
    var runningBalancesByEntryId by mutableStateOf<Map<String, LedgerBalanceSnapshot>>(emptyMap())
    var filteredEntries by mutableStateOf<List<LedgerEntry>>(emptyList())
    var displayItems by mutableStateOf<List<KhataHistoryDisplayItem>>(emptyList())
    var paymentsInTotal by mutableStateOf(0.0)
    var creditGivenTotal by mutableStateOf(0.0)
    var supplierPaidTotal by mutableStateOf(0.0)
}

@Composable
fun rememberKhataTransactionHistoryState(
    ledgerEntries: List<LedgerEntry>,
    customers: List<Customer>,
    suppliers: List<Supplier>,
    allSaleItems: List<SaleItem>
): KhataTransactionHistoryState {
    val dateTimeFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val shortDateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val state = remember(dateTimeFormat, shortDateFormat) {
        KhataTransactionHistoryState(dateTimeFormat, shortDateFormat)
    }

    val customerMap = remember(customers) { customers.associateBy { it.id } }
    val customerNameMap = remember(customers) { customers.associate { it.id to it.name } }
    val supplierNameMap = remember(suppliers) { suppliers.associate { it.id to it.name } }
    val saleItemsBySaleId = remember(allSaleItems) { allSaleItems.groupBy { it.saleId } }

    // Always compute per-party running balances over full unfiltered ledger so filtered views stay accurate
    val runningBalancesByEntryId = remember(ledgerEntries) {
        LedgerCalculator.calculateAllPartyRunningBalances(ledgerEntries)
    }

    val filteredEntries = remember(
        ledgerEntries,
        state.searchQuery,
        state.selectedPeriod,
        state.customStartMillis,
        state.customEndMillis,
        state.selectedPartyFilter,
        state.selectedEntryFilter,
        customerNameMap,
        supplierNameMap
    ) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis
        val dayMs = 24L * 60 * 60 * 1000L

        val (rangeStart, rangeEnd) = when (state.selectedPeriod) {
            "Today" -> startOfToday to (startOfToday + dayMs - 1L)
            "Yesterday" -> (startOfToday - dayMs) to (startOfToday - 1L)
            "Last 7 Days" -> (startOfToday - 6L * dayMs) to Long.MAX_VALUE
            "This Month" -> {
                val monthCal = Calendar.getInstance().apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                monthCal.timeInMillis to Long.MAX_VALUE
            }
            "Custom Range" -> {
                val s = state.customStartMillis?.let { startOfDayMillis(it) } ?: Long.MIN_VALUE
                val e = state.customEndMillis?.let { endOfDayMillis(it) } ?: Long.MAX_VALUE
                s to e
            }
            else -> Long.MIN_VALUE to Long.MAX_VALUE
        }

        val query = state.searchQuery.trim()
        ledgerEntries.filter { entry ->
            val inPeriod = entry.datetime in rangeStart..rangeEnd
            if (!inPeriod) return@filter false

            val isSupp = KhataUtils.isSupplierParty(entry)
            val matchesParty = when (state.selectedPartyFilter) {
                "Customers" -> !isSupp
                "Suppliers" -> isSupp
                else -> true
            }
            if (!matchesParty) return@filter false

            val isPayment = KhataUtils.isPaymentEntry(entry)
            val isSuppRefund = isSupp && com.example.util.SupplierKhataHelper.isSupplierRefundEntry(entry)
            val matchesEntry = when (state.selectedEntryFilter) {
                "Payments In/Out" -> isPayment
                "Credit Sales / Invoices" -> !isPayment && !isSuppRefund
                else -> true
            }
            if (!matchesEntry) return@filter false

            if (query.isBlank()) return@filter true

            val resolvedPartyName = entry.partyName.ifBlank {
                if (isSupp) supplierNameMap[entry.partyId].orEmpty()
                else customerNameMap[entry.partyId].orEmpty()
            }
            resolvedPartyName.contains(query, ignoreCase = true) ||
                entry.note.contains(query, ignoreCase = true) ||
                entry.type.contains(query, ignoreCase = true) ||
                entry.referenceId.contains(query, ignoreCase = true)
        }.let { LedgerCalculator.sortForDisplayDescending(it) }
    }

    val displayItems = remember(filteredEntries, runningBalancesByEntryId) {
        KhataHistoryGroupingHelper.buildDisplayItems(
            sortedEntries = filteredEntries,
            runningBalancesByEntryId = runningBalancesByEntryId
        )
    }

    val paymentsInTotal = remember(filteredEntries) {
        LedgerCalculator.roundMoney(
            filteredEntries.filter { !KhataUtils.isSupplierParty(it) && KhataUtils.isPaymentEntry(it) }
                .sumOf { it.amount }
        )
    }
    val creditGivenTotal = remember(filteredEntries) {
        LedgerCalculator.roundMoney(
            filteredEntries.filter { !KhataUtils.isSupplierParty(it) && KhataUtils.isCreditOrInvoiceEntry(it) }
                .sumOf { it.amount }
        )
    }
    val supplierPaidTotal = remember(filteredEntries) {
        LedgerCalculator.roundMoney(
            filteredEntries.filter {
                KhataUtils.isSupplierParty(it) &&
                    KhataUtils.isPaymentEntry(it) &&
                    !com.example.util.SupplierKhataHelper.isSupplierRefundEntry(it)
            }.sumOf { it.amount }
        )
    }

    state.customerMap = customerMap
    state.customerNameMap = customerNameMap
    state.supplierNameMap = supplierNameMap
    state.saleItemsBySaleId = saleItemsBySaleId
    state.runningBalancesByEntryId = runningBalancesByEntryId
    state.filteredEntries = filteredEntries
    state.displayItems = displayItems
    state.paymentsInTotal = paymentsInTotal
    state.creditGivenTotal = creditGivenTotal
    state.supplierPaidTotal = supplierPaidTotal

    return state
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KhataTransactionHistoryTab(
    ledgerEntries: List<LedgerEntry>,
    customers: List<Customer>,
    suppliers: List<Supplier>,
    allSaleItems: List<SaleItem>,
    isTablet: Boolean,
    onRetryFailedSms: ((LedgerEntry, Customer?) -> Unit)? = null
) {
    val isBn = LanguageManager.isBengali
    val state = rememberKhataTransactionHistoryState(
        ledgerEntries = ledgerEntries,
        customers = customers,
        suppliers = suppliers,
        allSaleItems = allSaleItems
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.appColors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("khata_transaction_history_list"),
            contentPadding = PaddingValues(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            khataTransactionHistoryItems(
                state = state,
                isBn = isBn,
                isTablet = isTablet,
                onRetryFailedSms = onRetryFailedSms
            )
        }
    }

    KhataTransactionHistoryDialogs(state = state)
}

fun LazyListScope.khataTransactionHistoryItems(
    state: KhataTransactionHistoryState,
    isBn: Boolean,
    isTablet: Boolean,
    onRetryFailedSms: ((LedgerEntry, Customer?) -> Unit)? = null
) {
    val tabletContentModifier = if (isTablet) Modifier.widthIn(max = 980.dp).fillMaxWidth() else Modifier.fillMaxWidth()

    // Search Field
    item(key = "history_search_field") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(modifier = tabletContentModifier) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = { state.searchQuery = it },
                    placeholder = {
                        Text(
                            text = if (isBn) "নাম, নোট বা ইনভয়েস দিয়ে খুঁজুন..." else "Search by party name, note, or invoice...",
                            fontSize = adaptiveBodySize(12.sp, 14.sp)
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = if (state.searchQuery.isNotBlank()) {
                        {
                            IconButton(onClick = { state.searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear search",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .then(if (isTablet) Modifier.widthIn(max = TABLET_MAX_CONTROL_WIDTH).fillMaxWidth() else Modifier.fillMaxWidth())
                        .testTag("khata_history_search"),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.appColors.cardSurface,
                        unfocusedContainerColor = MaterialTheme.appColors.cardSurface,
                        focusedBorderColor = MaterialTheme.appColors.navyPrimary,
                        unfocusedBorderColor = MaterialTheme.appColors.cardBorder
                    )
                )
            }
        }
    }

    // Period Chips Row
    item(key = "history_period_chips") {
        val chipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
            selectedLabelColor = Color.White,
            containerColor = MaterialTheme.appColors.cardSurface,
            labelColor = MaterialTheme.appColors.textSecondary
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(modifier = tabletContentModifier) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PERIOD_OPTIONS.forEach { period ->
                        FilterChip(
                            selected = state.selectedPeriod == period,
                            onClick = {
                                state.selectedPeriod = period
                                if (period == "Custom Range" && state.customStartMillis == null) {
                                    val now = System.currentTimeMillis()
                                    state.customStartMillis = now - 7L * 24L * 60L * 60L * 1000L
                                    state.customEndMillis = now
                                }
                            },
                            label = {
                                Text(
                                    text = period,
                                    fontSize = adaptiveBodySize(11.sp, 13.sp),
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            colors = chipColors,
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.selectedPeriod == period,
                                borderColor = MaterialTheme.appColors.cardBorder
                            )
                        )
                    }
                }
            }
        }
    }

    // Custom Range Date Selectors
    if (state.selectedPeriod == "Custom Range") {
        item(key = "history_custom_dates") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = tabletContentModifier) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.appColors.cardSurface,
                            border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = if (isTablet) 48.dp else 40.dp)
                                .clickable { state.showStartDatePicker = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.navyPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "From: ${state.customStartMillis?.let { state.shortDateFormat.format(Date(it)) } ?: "Select"}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.appColors.textPrimary
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.appColors.cardSurface,
                            border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = if (isTablet) 48.dp else 40.dp)
                                .clickable { state.showEndDatePicker = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.navyPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "To: ${state.customEndMillis?.let { state.shortDateFormat.format(Date(it)) } ?: "Select"}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.appColors.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Party Chips Row
    item(key = "history_party_chips") {
        val chipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
            selectedLabelColor = Color.White,
            containerColor = MaterialTheme.appColors.cardSurface,
            labelColor = MaterialTheme.appColors.textSecondary
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(modifier = tabletContentModifier) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PARTY_OPTIONS.forEach { party ->
                        FilterChip(
                            selected = state.selectedPartyFilter == party,
                            onClick = { state.selectedPartyFilter = party },
                            label = {
                                Text(
                                    text = party,
                                    fontSize = adaptiveBodySize(11.sp, 13.sp),
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            colors = chipColors,
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.selectedPartyFilter == party,
                                borderColor = MaterialTheme.appColors.cardBorder
                            )
                        )
                    }
                }
            }
        }
    }

    // Entry Type Chips Row
    item(key = "history_entry_chips") {
        val chipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
            selectedLabelColor = Color.White,
            containerColor = MaterialTheme.appColors.cardSurface,
            labelColor = MaterialTheme.appColors.textSecondary
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(modifier = tabletContentModifier) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ENTRY_OPTIONS.forEach { entryFilter ->
                        FilterChip(
                            selected = state.selectedEntryFilter == entryFilter,
                            onClick = { state.selectedEntryFilter = entryFilter },
                            label = {
                                Text(
                                    text = entryFilter,
                                    fontSize = adaptiveBodySize(11.sp, 13.sp),
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            colors = chipColors,
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.selectedEntryFilter == entryFilter,
                                borderColor = MaterialTheme.appColors.cardBorder
                            )
                        )
                    }
                }
            }
        }
    }

    // Period Ledger Summary Card
    item(key = "history_summary_card") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(modifier = tabletContentModifier) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("period_ledger_summary_card"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Period Ledger Summary",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.appColors.bottomBarSelectedPill
                            ) {
                                Text(
                                    text = "${state.displayItems.size} ${if (state.displayItems.size == 1) "Entry" else "Entries"}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.navyPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.appColors.cardBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SummaryMetricBox(
                                label = "Payments In",
                                amount = state.paymentsInTotal,
                                valueColor = MaterialTheme.appColors.successGreen,
                                tintColor = MaterialTheme.appColors.lightGreenTint,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryMetricBox(
                                label = "Credit Given",
                                amount = state.creditGivenTotal,
                                valueColor = MaterialTheme.appColors.dangerAccent,
                                tintColor = MaterialTheme.appColors.lightRedTint,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryMetricBox(
                                label = "Supplier Paid",
                                amount = state.supplierPaidTotal,
                                valueColor = MaterialTheme.appColors.accentMaroon,
                                tintColor = MaterialTheme.appColors.restockAlertTint,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    // Ledger Entries List (Newest First)
    if (state.displayItems.isEmpty()) {
        item(key = "history_empty_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = tabletContentModifier) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.textMuted,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (isBn) "কোনো লেনদেন পাওয়া যায়নি" else "No matching ledger transactions",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) "অন্য সময়সীমা বা ফিল্টার চেষ্টা করুন" else "Try clearing search or selecting another period",
                                fontSize = 12.sp,
                                color = MaterialTheme.appColors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    } else {
        items(state.displayItems, key = { it.itemKey }) { item ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = tabletContentModifier) {
                    when (item) {
                        is KhataHistoryDisplayItem.PairedSupplierPurchaseBill -> {
                            val partyName = item.partyName.ifBlank {
                                state.supplierNameMap[item.partyId] ?: "Supplier"
                            }
                            PairedPurchaseBillRowCard(
                                item = item,
                                partyName = partyName,
                                isBn = isBn,
                                dateText = state.dateTimeFormat.format(Date(item.datetime))
                            )
                        }

                        is KhataHistoryDisplayItem.SingleEntry -> {
                            val entry = item.entry
                            val isSupp = KhataUtils.isSupplierParty(entry)
                            val partyName = entry.partyName.ifBlank {
                                if (isSupp) state.supplierNameMap[entry.partyId] ?: "Supplier"
                                else state.customerNameMap[entry.partyId] ?: "Customer"
                            }
                            val isPayment = KhataUtils.isPaymentEntry(entry)
                            val isCreditSale = !isSupp && !isPayment && entry.referenceId.isNotBlank()
                            val saleItemsForEntry = if (isCreditSale || (!isSupp && entry.referenceId.isNotBlank())) {
                                state.saleItemsBySaleId[entry.referenceId].orEmpty()
                            } else {
                                emptyList()
                            }
                            val isExpanded = state.expandedItemsMap[entry.id] == true
                            val linkedCustomer = if (!isSupp) state.customerMap[entry.partyId] else null
                            LedgerTransactionRowCard(
                                entry = entry,
                                partyName = partyName,
                                isSupplier = isSupp,
                                isPayment = isPayment,
                                isBn = isBn,
                                dateText = state.dateTimeFormat.format(Date(entry.datetime)),
                                balanceSnapshot = item.balanceSnapshot,
                                saleItems = saleItemsForEntry,
                                isExpanded = isExpanded,
                                onToggleExpand = { state.expandedItemsMap[entry.id] = !isExpanded },
                                onRetrySms = if (!isSupp && entry.smsStatus.equals("FAILED", ignoreCase = true) && onRetryFailedSms != null) {
                                    { onRetryFailedSms(entry, linkedCustomer) }
                                } else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KhataTransactionHistoryDialogs(state: KhataTransactionHistoryState) {
    if (state.showStartDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = state.customStartMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { state.showStartDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.customStartMillis = datePickerState.selectedDateMillis
                        state.showStartDatePicker = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { state.showStartDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (state.showEndDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = state.customEndMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { state.showEndDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.customEndMillis = datePickerState.selectedDateMillis
                        state.showEndDatePicker = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { state.showEndDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun SummaryMetricBox(
    label: String,
    amount: Double,
    valueColor: Color,
    tintColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = tintColor
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.appColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "₹${String.format(Locale.US, "%.2f", amount)}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LedgerTransactionRowCard(
    entry: LedgerEntry,
    partyName: String,
    isSupplier: Boolean,
    isPayment: Boolean,
    isBn: Boolean,
    dateText: String,
    balanceSnapshot: LedgerBalanceSnapshot? = null,
    saleItems: List<SaleItem>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onRetrySms: (() -> Unit)? = null
) {
    val initials = remember(partyName) {
        val parts = partyName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.US)
            parts.size == 1 -> parts[0].take(2).uppercase(Locale.US)
            else -> if (isSupplier) "SU" else "CU"
        }
    }

    val isRefund = remember(entry.type, entry.referenceId, isSupplier) {
        isSupplier && com.example.util.SupplierKhataHelper.isSupplierRefundEntry(entry)
    }
    val entryTypeLabel = remember(entry.type, isSupplier, isPayment, isRefund, isBn) {
        val t = entry.type.uppercase(Locale.US)
        when {
            isRefund -> if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"
            isSupplier && isPayment -> "Payment Made"
            isSupplier -> "Purchase Bill"
            t == "SALE_CREDIT" -> "Credit Sale"
            t == "CREDIT_GIVEN" || t == "DEBIT" -> "Credit Given"
            t.contains("INTEREST") -> "Interest"
            t == "OPENING_BALANCE" || t == "OPENING_DUE" || t == "INITIAL_DUE" -> "Opening Due"
            isPayment -> "Payment In"
            else -> t.replace("_", " ")
        }
    }

    val amountColor = when {
        isRefund -> Color(0xFF0369A1)
        isPayment -> MaterialTheme.appColors.successGreen
        else -> MaterialTheme.appColors.dangerAccent
    }
    val signedAmountText = "${if (isPayment && !isRefund) "-" else "+"} ₹${String.format(Locale.US, "%.2f", entry.amount)}"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Initials Avatar
                Surface(
                    shape = CircleShape,
                    color = if (isSupplier) MaterialTheme.appColors.restockAlertTint else MaterialTheme.appColors.bottomBarSelectedPill,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSupplier) MaterialTheme.appColors.accentMaroon else MaterialTheme.appColors.navyPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = partyName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        // Cust / Supp Badge
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSupplier) MaterialTheme.appColors.restockAlertTint else MaterialTheme.appColors.bottomBarSelectedPill
                        ) {
                            Text(
                                text = if (isSupplier) "Supp" else "Cust",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSupplier) MaterialTheme.appColors.accentMaroon else MaterialTheme.appColors.navyPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        // Entry Type Badge
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isPayment) MaterialTheme.appColors.lightGreenTint else MaterialTheme.appColors.lightRedTint
                        ) {
                            Text(
                                text = entryTypeLabel,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPayment) MaterialTheme.appColors.successGreen else MaterialTheme.appColors.dangerAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = dateText,
                        fontSize = 11.sp,
                        color = MaterialTheme.appColors.textSecondary
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = signedAmountText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = amountColor
                )
            }

            if (entry.note.isNotBlank()) {
                Text(
                    text = entry.note,
                    fontSize = 12.sp,
                    color = MaterialTheme.appColors.textSecondary
                )
            }

            if (entry.proofPhotoUri.isNotBlank()) {
                LedgerProofPhotoBadge(
                    proofPhotoUri = entry.proofPhotoUri,
                    isBn = isBn,
                    testTag = "khata_history_proof_${entry.id}"
                )
            }

            if (balanceSnapshot != null) {
                LedgerBalanceTransitionStrip(
                    snapshot = balanceSnapshot,
                    entryId = entry.id,
                    isSupplier = isSupplier,
                    isBn = isBn
                )
            }

            if (!isSupplier && entry.smsStatus.isNotBlank()) {
                val statusUpper = entry.smsStatus.uppercase(Locale.US)
                if (statusUpper == "FAILED" && onRetrySms != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.appColors.lightRedTint,
                        border = BorderStroke(1.dp, MaterialTheme.appColors.dangerAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRetrySms() }
                            .testTag("retry_sms_entry_${entry.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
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
                                    tint = MaterialTheme.appColors.dangerAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val reason = entry.smsError.trim()
                                    .ifBlank { com.example.util.CustomerNotificationService.ERROR_GENERIC_FAILURE }
                                Text(
                                    text = if (isBn) "ব্যর্থ: $reason" else "Failed: $reason",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.appColors.dangerAccent,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.dangerAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "আবার পাঠান" else "Retry SMS",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.dangerAccent
                                )
                            }
                        }
                    }
                } else if (statusUpper == "SENDING") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("sms_sending_entry_${entry.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sms,
                            contentDescription = null,
                            tint = MaterialTheme.appColors.infoAccent,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "SMS পাঠানো হচ্ছে..." else "Sending SMS...",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.appColors.infoAccent
                        )
                    }
                } else if (statusUpper == "SENT") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("sms_sent_entry_${entry.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sms,
                            contentDescription = null,
                            tint = MaterialTheme.appColors.successGreen,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "SMS পাঠানো হয়েছে" else "SMS Sent",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.appColors.successGreen
                        )
                    }
                }
            }

            if (saleItems.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.appColors.bottomBarSelectedPill,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleExpand() }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Items (${saleItems.size})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.navyPrimary
                            )
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isExpanded) "Hide Items" else "Show Items",
                                tint = MaterialTheme.appColors.navyPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                HorizontalDivider(color = MaterialTheme.appColors.cardBorder)
                                Spacer(modifier = Modifier.height(2.dp))
                                saleItems.forEach { item ->
                                    val itemName = if (isBn && item.productNameBn.isNotBlank()) {
                                        item.productNameBn
                                    } else {
                                        item.productNameEn
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "• $itemName (${formatQty(item.quantity)} ${item.unitType} × ₹${String.format(Locale.US, "%.2f", item.unitPrice)})",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.appColors.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.2f", item.subtotal)}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.appColors.textPrimary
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

@Composable
private fun PairedPurchaseBillRowCard(
    item: KhataHistoryDisplayItem.PairedSupplierPurchaseBill,
    partyName: String,
    isBn: Boolean,
    dateText: String
) {
    val initials = remember(partyName) {
        val parts = partyName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.US)
            parts.size == 1 -> parts[0].take(2).uppercase(Locale.US)
            else -> "SU"
        }
    }

    val isSettledBill = abs(item.netDelta) < 0.005
    val isNetPayableReduced = item.netDelta < -0.005

    val badgeLabel = when {
        isSettledBill -> if (isBn) "কেনা (পরিশোধিত)" else "Purchase (Paid)"
        isNetPayableReduced -> if (isBn) "বিল ও জমা" else "Bill & Paid"
        else -> if (isBn) "ক্রয় বিল" else "Purchase Bill"
    }
    val badgeBg = if (isSettledBill || isNetPayableReduced) {
        MaterialTheme.appColors.lightGreenTint
    } else {
        MaterialTheme.appColors.lightRedTint
    }
    val badgeFg = if (isSettledBill || isNetPayableReduced) {
        MaterialTheme.appColors.successGreen
    } else {
        MaterialTheme.appColors.dangerAccent
    }
    val amountText = when {
        isSettledBill -> "₹${LedgerCalculator.formatMoney(item.billTotal)}"
        isNetPayableReduced -> "- ₹${LedgerCalculator.formatMoney(abs(item.netDelta))}"
        else -> "+ ₹${LedgerCalculator.formatMoney(item.netDelta)}"
    }
    val amountSubtext = when {
        isSettledBill -> if (isBn) "পুরো পরিশোধ" else "Paid in full"
        isNetPayableReduced -> if (isBn) "বাকি কমেছে" else "Payable reduced"
        else -> null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("paired_purchase_card_${item.purchaseId}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.appColors.restockAlertTint,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.accentMaroon
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = partyName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.appColors.restockAlertTint
                        ) {
                            Text(
                                text = "Supp",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.accentMaroon,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeBg
                        ) {
                            Text(
                                text = badgeLabel,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = dateText,
                        fontSize = 11.sp,
                        color = MaterialTheme.appColors.textSecondary
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = amountText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg
                    )
                    if (amountSubtext != null) {
                        Text(
                            text = amountSubtext,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeFg
                        )
                    }
                }
            }

            Text(
                text = if (isBn) {
                    "${item.invoiceLabel} • বিল ₹${LedgerCalculator.formatMoney(item.billTotal)} • জমা ₹${LedgerCalculator.formatMoney(item.paidAmount)} (${item.paidViaLabel})"
                } else {
                    "${item.invoiceLabel} • Bill ₹${LedgerCalculator.formatMoney(item.billTotal)} • Paid ₹${LedgerCalculator.formatMoney(item.paidAmount)} via ${item.paidViaLabel}"
                },
                fontSize = 12.sp,
                color = MaterialTheme.appColors.textSecondary
            )

            item.balanceSnapshot?.let { snapshot ->
                LedgerBalanceTransitionStrip(
                    snapshot = snapshot,
                    entryId = item.itemKey,
                    isSupplier = true,
                    isBn = isBn
                )
            }
        }
    }
}

private fun formatQty(qty: Double): String {
    return if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale.US, "%.2f", qty)
}

private fun startOfDayMillis(millis: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

private fun endOfDayMillis(millis: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }
    return cal.timeInMillis
}
