package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Button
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillPhotoHelper
import com.example.util.ClearedBillAllocation
import com.example.util.KhataHistoryDisplayItem
import com.example.util.KhataHistoryGroupingHelper
import com.example.util.KhataStatementPartyType
import com.example.util.SupplierContactHelper
import com.example.util.SupplierKhataHelper
import com.example.utils.LedgerBalanceSnapshot
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Full Supplier Khata & History Dialog:
 * - Tab 0: Chronological Ledger History (Payments & Dues) with date filters and Before -> After running balances.
 * - Tab 1: Purchase Bills & Items with expandable line-item details (qty, unit cost, batch, expiry) and zoomable Bill Photos.
 * - Quick Actions: Pay Dues, + Add Bill (pre-selecting this supplier), Share Statement, and optional Edit Supplier.
 */
@Composable
fun SupplierKhataHistoryDialog(
    supplier: Supplier,
    allLedgerEntries: List<LedgerEntry>,
    purchases: List<Purchase>,
    allPurchaseItems: List<PurchaseItem>,
    products: List<Product> = emptyList(),
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onPayDuesClick: (Supplier) -> Unit,
    onAddBillClick: (Supplier) -> Unit,
    onShareStatementClick: (Supplier, String) -> Unit,
    onEditSupplierClick: ((Supplier) -> Unit)? = null,
    onEditLedgerEntryClick: ((LedgerEntry) -> Unit)? = null,
    onDeleteLedgerEntryClick: ((LedgerEntry) -> Unit)? = null,
    onEditBillClick: ((Purchase, List<PurchaseItem>) -> Unit)? = null,
    onRefundClick: ((Supplier) -> Unit)? = null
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
                        .testTag("supplier_khata_history_dialog")
                } else {
                    Modifier
                        .fillMaxWidth(0.98f)
                        .fillMaxHeight(0.95f)
                        .padding(vertical = 4.dp)
                        .testTag("supplier_khata_history_dialog")
                },
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.appColors.background,
                tonalElevation = 8.dp
            ) {
                SupplierKhataHistoryContent(
                    supplier = supplier,
                    allLedgerEntries = allLedgerEntries,
                    purchases = purchases,
                    allPurchaseItems = allPurchaseItems,
                    products = products,
                    initialTab = initialTab,
                    onDismiss = onDismiss,
                    onPayDuesClick = onPayDuesClick,
                    onAddBillClick = onAddBillClick,
                    onShareStatementClick = onShareStatementClick,
                    onEditSupplierClick = onEditSupplierClick,
                    onEditLedgerEntryClick = onEditLedgerEntryClick,
                    onDeleteLedgerEntryClick = onDeleteLedgerEntryClick,
                    onEditBillClick = onEditBillClick,
                    onRefundClick = onRefundClick
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SupplierKhataHistoryContent(
    supplier: Supplier,
    allLedgerEntries: List<LedgerEntry>,
    purchases: List<Purchase>,
    allPurchaseItems: List<PurchaseItem>,
    products: List<Product> = emptyList(),
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onPayDuesClick: (Supplier) -> Unit,
    onAddBillClick: (Supplier) -> Unit,
    onShareStatementClick: (Supplier, String) -> Unit,
    onEditSupplierClick: ((Supplier) -> Unit)? = null,
    onEditLedgerEntryClick: ((LedgerEntry) -> Unit)? = null,
    onDeleteLedgerEntryClick: ((LedgerEntry) -> Unit)? = null,
    onEditBillClick: ((Purchase, List<PurchaseItem>) -> Unit)? = null,
    onRefundClick: ((Supplier) -> Unit)? = null
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()
    val appColors = MaterialTheme.appColors
    val displayPhone = remember(supplier.phone) {
        SupplierContactHelper.formatDisplayPhone(supplier.phone)
    }
    val canWhatsApp = remember(supplier.phone) {
        SupplierContactHelper.buildWhatsAppUriString(supplier.phone) != null
    }

    var selectedTab by remember(supplier.id) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    LaunchedEffect(initialTab, supplier.id) {
        selectedTab = initialTab.coerceIn(0, 1)
    }

    var selectedDateFilter by remember(supplier.id) { mutableStateOf("All Time") }
    val expandedBillIds = remember(supplier.id) { mutableStateMapOf<String, Boolean>() }
    val expandedLedgerEntryIds = remember(supplier.id) { mutableStateMapOf<String, Boolean>() }
    var fullScreenPhotoState by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    var showPrintStatementDialog by remember(supplier.id) { mutableStateOf(false) }

    val productsById = remember(products) {
        products.associateBy { it.id }
    }

    // Supplier ledger entries & running balances
    val supplierEntries = remember(allLedgerEntries, supplier.id, supplier.name) {
        SupplierKhataHelper.filterLedgerEntriesForSupplier(supplier, allLedgerEntries)
    }

    val runningBalancesByEntryId = remember(allLedgerEntries, supplier.id) {
        LedgerCalculator.calculateSupplierRunningBalances(supplier.id, allLedgerEntries)
    }

    val liveBalance = remember(supplier, allLedgerEntries) {
        SupplierKhataHelper.computeLiveSupplierBalance(supplier, allLedgerEntries)
    }

    val filteredLedgerEntries = remember(supplierEntries, selectedDateFilter) {
        SupplierKhataHelper.filterEntriesByDateRange(supplierEntries, selectedDateFilter)
    }

    val allLedgerDisplayItems = remember(supplierEntries, runningBalancesByEntryId) {
        KhataHistoryGroupingHelper.buildDisplayItems(
            sortedEntries = supplierEntries,
            runningBalancesByEntryId = runningBalancesByEntryId
        )
    }

    val filteredLedgerDisplayItems = remember(filteredLedgerEntries, runningBalancesByEntryId) {
        KhataHistoryGroupingHelper.buildDisplayItems(
            sortedEntries = filteredLedgerEntries,
            runningBalancesByEntryId = runningBalancesByEntryId
        )
    }

    val periodTotals = remember(filteredLedgerEntries) {
        SupplierKhataHelper.computePeriodTotals(filteredLedgerEntries)
    }

    // Supplier purchase bills & grouped items
    val supplierPurchases = remember(purchases, supplier.id, supplier.name) {
        SupplierKhataHelper.filterPurchasesForSupplier(supplier, purchases)
    }

    val itemsByPurchaseId = remember(allPurchaseItems, supplierPurchases) {
        val validIds = supplierPurchases.map { it.id }.toSet()
        allPurchaseItems
            .filter { it.purchaseId in validIds }
            .groupBy { it.purchaseId }
    }

    val clearedBillsByPaymentId = remember(supplierPurchases, supplierEntries) {
        SupplierKhataHelper.resolveClearedBillsByPaymentEntryId(supplierPurchases, supplierEntries)
    }

    val purchaseSummary = remember(supplierPurchases, itemsByPurchaseId) {
        SupplierKhataHelper.computePurchaseSummary(supplierPurchases, itemsByPurchaseId)
    }

    // Auto-expand the first purchase bill when opening directly on the Bills & Items tab
    LaunchedEffect(supplierPurchases.firstOrNull()?.id, selectedTab) {
        if (selectedTab == 1 && supplierPurchases.isNotEmpty() && expandedBillIds.isEmpty()) {
            expandedBillIds[supplierPurchases.first().id] = true
        }
    }

    val dateTimeFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    val extraMeta = remember(supplier.gstin, supplier.address) {
        buildList {
            if (supplier.gstin.isNotBlank()) add("GST: ${supplier.gstin}")
            if (supplier.address.isNotBlank()) add(supplier.address)
        }.joinToString(" • ")
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Slim Pinned Top Identity Bar (Avatar, Name, Phone/Call/WhatsApp, Edit & Close)
        Surface(
            color = appColors.cardSurface,
            shadowElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = supplier.name.trim().take(2).uppercase().ifBlank { "SP" },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = appColors.navyPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = supplier.name,
                                fontSize = adaptiveBodySize(15.sp, 17.sp),
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (displayPhone.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = displayPhone,
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                SupplierContactHelper.dialSupplier(context, supplier.phone, isBn)
                                            }
                                            .testTag("supplier_history_phone_text")
                                    )
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(appColors.infoAccent.copy(alpha = 0.14f))
                                            .clickable {
                                                SupplierContactHelper.dialSupplier(context, supplier.phone, isBn)
                                            }
                                            .testTag("supplier_history_call_btn"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Call,
                                            contentDescription = if (isBn) "${supplier.name}-কে কল করুন" else "Call ${supplier.name}",
                                            tint = appColors.infoAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    if (canWhatsApp) {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(appColors.successGreen.copy(alpha = 0.14f))
                                                .clickable {
                                                    SupplierContactHelper.openSupplierWhatsApp(context, supplier.phone, isBn)
                                                }
                                                .testTag("supplier_history_whatsapp_btn"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Chat,
                                                contentDescription = if (isBn) "${supplier.name}-কে হোয়াটসঅ্যাপ করুন" else "WhatsApp ${supplier.name}",
                                                tint = appColors.successGreen,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = if (isBn) "মহাজন খাতা ও ক্রয় ইতিহাস" else "Supplier Khata & Purchase History",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onEditSupplierClick != null) {
                            IconButton(
                                onClick = { onEditSupplierClick(supplier) },
                                modifier = Modifier.testTag("supplier_history_edit_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit Supplier",
                                    tint = appColors.textSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("supplier_history_close_btn")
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

        // Unified Scrollable Feed: Balance Hero + Quick Actions scroll smoothly with list; Tabs stay sticky
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.Top
        ) {
            item(key = "supplier_balance_hero") {
                Surface(color = appColors.cardSurface) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        if (extraMeta.isNotBlank()) {
                            Text(
                                text = extraMeta,
                                fontSize = 11.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    liveBalance > 0.0 -> appColors.lightRedTint.copy(alpha = 0.65f)
                                    liveBalance < 0.0 -> appColors.infoTint.copy(alpha = 0.65f)
                                    else -> appColors.lightGreenTint.copy(alpha = 0.65f)
                                }
                            ),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    liveBalance > 0.0 -> appColors.accentMaroon.copy(alpha = 0.25f)
                                    liveBalance < 0.0 -> appColors.infoAccent.copy(alpha = 0.25f)
                                    else -> appColors.successGreen.copy(alpha = 0.25f)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = when {
                                                LedgerCalculator.roundMoney(liveBalance) > 0.0 -> if (isBn) "বর্তমান বাকি (Payable Due)" else "Payable Balance (Due)"
                                                LedgerCalculator.roundMoney(liveBalance) < 0.0 -> if (isBn) "অগ্রিম জমা (Advance Paid)" else "Advance Paid to Supplier"
                                                else -> if (isBn) "পরিশোধিত (Settled)" else "Payable Balance (Settled)"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = SupplierKhataHelper.formatSupplierBalanceDisplay(liveBalance),
                                            fontSize = adaptiveBodySize(19.sp, 22.sp),
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            color = when {
                                                LedgerCalculator.roundMoney(liveBalance) > 0.0 -> appColors.accentMaroon
                                                LedgerCalculator.roundMoney(liveBalance) < 0.0 -> appColors.infoAccent
                                                else -> appColors.successGreen
                                            }
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.cardSurface
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                horizontalAlignment = Alignment.End
                                            ) {
                                                Text(
                                                    text = if (isBn) "মোট বিল" else "Bills",
                                                    fontSize = 9.sp,
                                                    color = appColors.textSecondary
                                                )
                                                Text(
                                                    text = "${purchaseSummary.billCount}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.textPrimary
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.cardSurface
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                horizontalAlignment = Alignment.End
                                            ) {
                                                Text(
                                                    text = if (isBn) "মোট ক্রয়" else "Purchased",
                                                    fontSize = 9.sp,
                                                    color = appColors.textSecondary
                                                )
                                                Text(
                                                    text = "₹${LedgerCalculator.formatMoney(purchaseSummary.totalPurchasedAmount)}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    color = appColors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Single-Row Horizontal Quick Actions (saves vertical height on phones)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { onPayDuesClick(supplier.copy(balance = liveBalance)) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF15803D),
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = if (isTablet) 48.dp else 38.dp)
                                            .testTag("supplier_history_pay_dues_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Payment,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (isBn) "টাকা দিন" else "Pay Dues",
                                            fontSize = adaptiveBodySize(11.5.sp, 13.sp),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }

                                    Button(
                                        onClick = { onAddBillClick(supplier.copy(balance = liveBalance)) },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (appColors.isDark) Color(0xFF881B38) else appColors.accentMaroon,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = if (isTablet) 48.dp else 38.dp)
                                            .testTag("supplier_history_add_bill_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ShoppingCart,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (isBn) "+ নতুন বিল" else "+ Add Bill",
                                            fontSize = adaptiveBodySize(11.5.sp, 13.sp),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }

                                    if (onRefundClick != null) {
                                        OutlinedButton(
                                            onClick = { onRefundClick(supplier.copy(balance = liveBalance)) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = if (isTablet) 48.dp else 38.dp)
                                                .testTag("supplier_history_refund_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDownward,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = if (isBn) "রিফান্ড" else "Refund",
                                                fontSize = adaptiveBodySize(11.5.sp, 13.sp),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val statementText = SupplierKhataHelper.buildShareStatementText(
                                                supplier = supplier,
                                                liveBalance = liveBalance,
                                                supplierEntries = supplierEntries,
                                                supplierPurchases = supplierPurchases,
                                                isBn = isBn
                                            )
                                            onShareStatementClick(supplier, statementText)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = appColors.cardSurface,
                                            contentColor = appColors.navyPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = if (isTablet) 48.dp else 38.dp)
                                            .testTag("supplier_history_share_statement_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (isBn) "শেয়ার" else "Share",
                                            fontSize = adaptiveBodySize(11.5.sp, 13.sp),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = { showPrintStatementDialog = true },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = appColors.cardSurface,
                                            contentColor = appColors.navyPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = if (isTablet) 48.dp else 38.dp)
                                            .testTag("supplier_history_print_statement_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Print,
                                            contentDescription = if (isBn) "স্টেটমেন্ট প্রিন্ট" else "Print Statement",
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (isBn) "প্রিন্ট" else "Print",
                                            fontSize = adaptiveBodySize(11.5.sp, 13.sp),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            stickyHeader(key = "supplier_tabs") {
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 2.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = appColors.cardSurface,
                            contentColor = appColors.navyPrimary,
                            indicator = { tabPositions ->
                                if (selectedTab < tabPositions.size) {
                                    TabRowDefaults.SecondaryIndicator(
                                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                        height = 3.dp,
                                        color = appColors.accentMaroon
                                    )
                                }
                            }
                        ) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("supplier_history_tab_ledger"),
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ReceiptLong,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "লেনদেন খতিয়ান (${allLedgerDisplayItems.size})"
                                            } else {
                                                "Ledger History (${allLedgerDisplayItems.size})"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = adaptiveBodySize(12.sp, 13.sp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            )

                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("supplier_history_tab_bills"),
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Work,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "বিল ও মাল (${purchaseSummary.billCount})"
                                            } else {
                                                "Bills & Items (${purchaseSummary.billCount})"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = adaptiveBodySize(12.sp, 13.sp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> supplierLedgerHistoryTabItems(
                    supplier = supplier,
                    displayItems = filteredLedgerDisplayItems,
                    supplierPurchases = supplierPurchases,
                    itemsByPurchaseId = itemsByPurchaseId,
                    productsById = productsById,
                    clearedBillsByPaymentId = clearedBillsByPaymentId,
                    expandedEntryIds = expandedLedgerEntryIds,
                    onToggleExpandEntry = { entryId ->
                        val current = expandedLedgerEntryIds[entryId] ?: false
                        expandedLedgerEntryIds[entryId] = !current
                    },
                    onOpenBillPhotos = { photos, startIndex ->
                        fullScreenPhotoState = photos to startIndex
                    },
                    periodTotals = periodTotals,
                    selectedDateFilter = selectedDateFilter,
                    onSelectDateFilter = { selectedDateFilter = it },
                    supplierPurchasesCount = supplierPurchases.size,
                    onSwitchToBillsTab = { selectedTab = 1 },
                    onEditLedgerEntryClick = onEditLedgerEntryClick,
                    onDeleteLedgerEntryClick = onDeleteLedgerEntryClick,
                    onEditBillClick = onEditBillClick,
                    dateTimeFormatter = dateTimeFormatter,
                    isBn = isBn
                )

                1 -> supplierPurchaseBillsTabItems(
                    supplierPurchases = supplierPurchases,
                    itemsByPurchaseId = itemsByPurchaseId,
                    productsById = productsById,
                    purchaseSummary = purchaseSummary,
                    expandedBillIds = expandedBillIds,
                    onToggleExpandBill = { purchaseId ->
                        val current = expandedBillIds[purchaseId] ?: false
                        expandedBillIds[purchaseId] = !current
                    },
                    onOpenBillPhotos = { photos, startIndex ->
                        fullScreenPhotoState = photos to startIndex
                    },
                    onAddBillClick = { onAddBillClick(supplier.copy(balance = liveBalance)) },
                    onEditBillClick = onEditBillClick,
                    dateTimeFormatter = dateTimeFormatter,
                    isBn = isBn
                )
            }
        }

        // Full-screen zoomable Bill Photo Viewer
        fullScreenPhotoState?.let { (photos, startIndex) ->
            BillPhotoViewerDialog(
                photos = photos,
                initialIndex = startIndex,
                isBn = isBn,
                onDismiss = { fullScreenPhotoState = null }
            )
        }

        if (showPrintStatementDialog) {
            val supplierSecondaryMeta = remember(supplier.gstin, supplier.address) {
                buildList {
                    if (supplier.gstin.isNotBlank()) add("GST: ${supplier.gstin}")
                    if (supplier.address.isNotBlank()) add(supplier.address)
                }.joinToString(" • ")
            }
            KhataStatementPrintDialog(
                partyType = KhataStatementPartyType.SUPPLIER,
                partyId = supplier.id,
                partyName = supplier.name,
                partyPhone = supplier.phone,
                partySecondaryMeta = supplierSecondaryMeta,
                dateFilterKey = selectedDateFilter,
                filteredEntries = filteredLedgerEntries,
                runningBalancesByEntryId = runningBalancesByEntryId,
                liveBalance = liveBalance,
                onDismiss = { showPrintStatementDialog = false }
            )
        }
    }
}

private fun LazyListScope.supplierLedgerHistoryTabItems(
    supplier: Supplier,
    displayItems: List<KhataHistoryDisplayItem>,
    supplierPurchases: List<Purchase>,
    itemsByPurchaseId: Map<String, List<PurchaseItem>>,
    productsById: Map<String, Product>,
    clearedBillsByPaymentId: Map<String, List<ClearedBillAllocation>>,
    expandedEntryIds: Map<String, Boolean>,
    onToggleExpandEntry: (String) -> Unit,
    onOpenBillPhotos: (List<String>, Int) -> Unit,
    periodTotals: com.example.util.SupplierPeriodTotals,
    selectedDateFilter: String,
    onSelectDateFilter: (String) -> Unit,
    supplierPurchasesCount: Int,
    onSwitchToBillsTab: () -> Unit,
    onEditLedgerEntryClick: ((LedgerEntry) -> Unit)?,
    onDeleteLedgerEntryClick: ((LedgerEntry) -> Unit)?,
    onEditBillClick: ((Purchase, List<PurchaseItem>) -> Unit)?,
    dateTimeFormatter: SimpleDateFormat,
    isBn: Boolean
) {
    val dateFilters = listOf("All Time", "Today", "Last 7 Days", "This Month")

    item(key = "supplier_ledger_filters") {
        val appColors = MaterialTheme.appColors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            dateFilters.forEach { filter ->
                val label = when (filter) {
                    "All Time" -> if (isBn) "সব সময়" else "All Time"
                    "Today" -> if (isBn) "আজ" else "Today"
                    "Last 7 Days" -> if (isBn) "গত ৭ দিন" else "Last 7 Days"
                    "This Month" -> if (isBn) "এই মাস" else "This Month"
                    else -> filter
                }
                FilterChip(
                    selected = selectedDateFilter == filter,
                    onClick = { onSelectDateFilter(filter) },
                    label = {
                        Text(
                            text = label,
                            fontSize = adaptiveBodySize(11.sp, 12.sp),
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = appColors.primaryButtonBg,
                        selectedLabelColor = Color.White,
                        containerColor = appColors.cardSurface,
                        labelColor = appColors.textSecondary
                    )
                )
            }
        }
    }

    item(key = "supplier_ledger_summary") {
        val appColors = MaterialTheme.appColors
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = if (isBn) "মোট বাকি / ক্রয় যোগ" else "Credit / Billed (+)",
                            fontSize = 10.sp,
                            color = appColors.textSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = "+₹${String.format(Locale.US, "%.2f", periodTotals.totalCreditAdded)}",
                            fontSize = adaptiveBodySize(14.sp, 15.sp),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            color = appColors.accentMaroon
                        )
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = if (isBn) "মোট পরিশোধ" else "Payments Made (-)",
                            fontSize = 10.sp,
                            color = appColors.textSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = "-₹${String.format(Locale.US, "%.2f", periodTotals.totalPaymentsMade)}",
                            fontSize = adaptiveBodySize(14.sp, 15.sp),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            color = appColors.successGreen
                        )
                    }
                }
            }

            if (periodTotals.totalRefundsFromSupplier > 0.005) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF0F9FF)),
                    border = BorderStroke(1.dp, Color(0xFFBAE6FD))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0369A1)
                        )
                        Text(
                            text = "+₹${String.format(Locale.US, "%.2f", periodTotals.totalRefundsFromSupplier)}",
                            fontSize = adaptiveBodySize(13.5.sp, 14.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0369A1)
                        )
                    }
                }
            }
        }
    }

    if (displayItems.isEmpty()) {
        item(key = "supplier_ledger_empty") {
            val appColors = MaterialTheme.appColors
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
                        imageVector = Icons.Outlined.ReceiptLong,
                        contentDescription = null,
                        tint = appColors.textMuted,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isBn) "কোনো লেনদেনের এন্ট্রি পাওয়া যায়নি" else "No ledger entries in this period",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = appColors.textPrimary
                    )
                    if (supplierPurchasesCount > 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isBn) {
                                "এই মহাজনের $supplierPurchasesCount টি ক্রয় বিল আছে — নিচে ট্যাপ করে বিল ও আইটেম দেখুন।"
                            } else {
                                "This supplier has $supplierPurchasesCount purchase bills — tap below to view bills & items."
                            },
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onSwitchToBillsTab,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Work, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "বিল ও মাল দেখুন ($supplierPurchasesCount)" else "View $supplierPurchasesCount Bills & Items",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    } else {
        items(displayItems, key = { "sup_ledger_${it.itemKey}" }) { displayItem ->
            when (displayItem) {
                is KhataHistoryDisplayItem.PairedSupplierPurchaseBill -> {
                    SupplierPairedPurchaseCard(
                        item = displayItem,
                        supplier = supplier,
                        supplierPurchases = supplierPurchases,
                        itemsByPurchaseId = itemsByPurchaseId,
                        productsById = productsById,
                        isExpanded = expandedEntryIds[displayItem.itemKey] == true,
                        onToggleExpand = { onToggleExpandEntry(displayItem.itemKey) },
                        onOpenBillPhotos = onOpenBillPhotos,
                        onEditBillClick = onEditBillClick,
                        onEditLedgerEntryClick = onEditLedgerEntryClick,
                        onDeleteLedgerEntryClick = onDeleteLedgerEntryClick,
                        dateTimeFormatter = dateTimeFormatter,
                        isBn = isBn
                    )
                }

                is KhataHistoryDisplayItem.SingleEntry -> {
                    val entry = displayItem.entry
                    val appColors = MaterialTheme.appColors
                    val isDueIncrease = SupplierKhataHelper.isSupplierDueIncrease(entry)
                    val isRefundEntry = SupplierKhataHelper.isSupplierRefundEntry(entry)
                    val refundPocketLabel = remember(entry.cashSource, isBn, isRefundEntry) {
                        if (isRefundEntry) SupplierKhataHelper.refundPocketLabel(entry.cashSource, isBn) else ""
                    }
                    val runningSnapshot = displayItem.balanceSnapshot
                    val formattedDate = remember(entry.datetime) {
                        dateTimeFormatter.format(Date(entry.datetime))
                    }
            val linkedPurchase = remember(entry.id, entry.referenceId, entry.note, supplierPurchases) {
                SupplierKhataHelper.findLinkedPurchaseForEntry(entry, supplierPurchases)
            }
            val linkedItems = linkedPurchase?.let { itemsByPurchaseId[it.id].orEmpty() }.orEmpty()
            val clearedBills = clearedBillsByPaymentId[entry.id].orEmpty()
            val isExpanded = expandedEntryIds[entry.id] == true
            val hasRichDetails = linkedPurchase != null || !isDueIncrease || isRefundEntry || entry.proofPhotoUri.isNotBlank()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                border = BorderStroke(
                    width = if (isExpanded) 1.5.dp else 1.dp,
                    color = if (isExpanded) appColors.navyPrimary.copy(alpha = 0.45f) else appColors.cardBorder
                )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleExpandEntry(entry.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("supplier_ledger_row_${entry.id}"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = when {
                                        isRefundEntry -> Color(0xFF0369A1).copy(alpha = 0.14f)
                                        isDueIncrease -> appColors.lightRedTint
                                        else -> appColors.lightGreenTint
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = when {
                                                isRefundEntry -> Icons.Default.ArrowDownward
                                                isDueIncrease -> Icons.Default.NorthEast
                                                else -> Icons.Default.SouthWest
                                            },
                                            contentDescription = null,
                                            tint = when {
                                                isRefundEntry -> Color(0xFF0369A1)
                                                isDueIncrease -> appColors.accentMaroon
                                                else -> appColors.successGreen
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            isRefundEntry -> {
                                                val base = if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"
                                                if (refundPocketLabel.isNotBlank()) "$base • $refundPocketLabel" else base
                                            }
                                            entry.type.equals("OPENING_BALANCE", ignoreCase = true) ->
                                                if (isBn) "প্রারম্ভিক বাকি (Opening Due)" else "Opening Due Balance"
                                            isDueIncrease ->
                                                if (isBn) "মাল ক্রয় / বাকি বৃদ্ধি" else "Purchase Credit / Due Added"
                                            else ->
                                                if (isBn) "মহাজনকে পরিশোধ (Payment)" else "Payment Made to Supplier"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                                        color = appColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (entry.note.isNotBlank()) {
                                        Text(
                                            text = entry.note,
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!isExpanded && entry.proofPhotoUri.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        LedgerProofPhotoBadge(
                                            proofPhotoUri = entry.proofPhotoUri,
                                            isBn = isBn,
                                            testTag = "supplier_ledger_proof_${entry.id}"
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Text(
                                text = "${if (isDueIncrease) "+" else "-"}₹${LedgerCalculator.formatMoney(entry.amount)}",
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(14.sp, 15.sp),
                                maxLines = 1,
                                softWrap = false,
                                color = when {
                                    isRefundEntry -> Color(0xFF0369A1)
                                    isDueIncrease -> appColors.accentMaroon
                                    else -> appColors.successGreen
                                }
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 44.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = formattedDate,
                                    fontSize = 10.sp,
                                    color = appColors.textMuted
                                )
                                Text(
                                    text = if (isExpanded) {
                                        if (isBn) "বিবরণ ▴" else "Details ▴"
                                    } else {
                                        if (isBn) "বিবরণ ▾" else "Details ▾"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasRichDetails) appColors.infoAccent else appColors.textMuted,
                                    modifier = Modifier.testTag("supplier_ledger_details_hint_${entry.id}")
                                )
                            }

                            if (runningSnapshot != null) {
                                val beforeText = SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceBefore)
                                val afterText = SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceAfter)
                                Text(
                                    text = if (isBn) {
                                        "ব্যালেন্স: $beforeText → $afterText"
                                    } else {
                                        "Bal: $beforeText → $afterText"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = isExpanded) {
                        SupplierLedgerExpandedDetails(
                            entry = entry,
                            isDueIncrease = isDueIncrease,
                            supplier = supplier,
                            linkedPurchase = linkedPurchase,
                            billItems = linkedItems,
                            productsById = productsById,
                            runningSnapshot = runningSnapshot,
                            clearedBills = clearedBills,
                            dateTimeFormatter = dateTimeFormatter,
                            isBn = isBn,
                            onOpenBillPhotos = onOpenBillPhotos
                        )
                    }

                    if (onEditLedgerEntryClick != null || onDeleteLedgerEntryClick != null) {
                        HorizontalDivider(
                            color = appColors.cardBorder.copy(alpha = 0.65f),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onEditLedgerEntryClick != null) {
                                TextButton(
                                    onClick = { onEditLedgerEntryClick(entry) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("supplier_ledger_edit_${entry.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = if (isBn) "সম্পাদনা" else "Edit Entry",
                                        tint = appColors.primaryButtonBg,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "সম্পাদনা" else "Edit",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.primaryButtonBg
                                    )
                                }
                            }
                            if (onDeleteLedgerEntryClick != null) {
                                TextButton(
                                    onClick = { onDeleteLedgerEntryClick(entry) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("supplier_ledger_delete_${entry.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = if (isBn) "মুছে ফেলুন" else "Delete Entry",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "মুছে ফেলুন" else "Delete",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.error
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
}

@Composable
private fun SupplierPairedPurchaseCard(
    item: KhataHistoryDisplayItem.PairedSupplierPurchaseBill,
    supplier: Supplier,
    supplierPurchases: List<Purchase>,
    itemsByPurchaseId: Map<String, List<PurchaseItem>>,
    productsById: Map<String, Product>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenBillPhotos: (List<String>, Int) -> Unit,
    onEditBillClick: ((Purchase, List<PurchaseItem>) -> Unit)?,
    onEditLedgerEntryClick: ((LedgerEntry) -> Unit)?,
    onDeleteLedgerEntryClick: ((LedgerEntry) -> Unit)?,
    dateTimeFormatter: SimpleDateFormat,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    val isSettledBill = abs(item.netDelta) < 0.005
    val isNetPayableReduced = item.netDelta < -0.005
    val linkedPurchase = remember(item.purchaseId, item.creditEntry.id, item.paymentEntry.id, supplierPurchases) {
        SupplierKhataHelper.findLinkedPurchaseForEntry(item.creditEntry, supplierPurchases)
            ?: SupplierKhataHelper.findLinkedPurchaseForEntry(item.paymentEntry, supplierPurchases)
            ?: supplierPurchases.firstOrNull { it.id == item.purchaseId }
    }
    val linkedItems = linkedPurchase?.let { itemsByPurchaseId[it.id].orEmpty() }.orEmpty()
    val formattedDate = remember(item.datetime) {
        dateTimeFormatter.format(Date(item.datetime))
    }
    val accentColor = if (isSettledBill || isNetPayableReduced) appColors.successGreen else appColors.accentMaroon
    val iconBg = if (isSettledBill || isNetPayableReduced) appColors.lightGreenTint else appColors.lightRedTint
    val titleText = when {
        isSettledBill -> if (isBn) "ক্রয় বিল (পরিশোধিত)" else "Purchase Bill (Paid)"
        isNetPayableReduced -> if (isBn) "ক্রয় বিল ও পরিশোধ" else "Purchase Bill & Payment"
        else -> if (isBn) "ক্রয় বিল (আংশিক জমা)" else "Purchase Bill (Partial)"
    }
    val amountText = when {
        isSettledBill -> "₹${LedgerCalculator.formatMoney(item.billTotal)}"
        isNetPayableReduced -> "-₹${LedgerCalculator.formatMoney(abs(item.netDelta))}"
        else -> "+₹${LedgerCalculator.formatMoney(item.netDelta)}"
    }
    val amountSubtext = when {
        isSettledBill -> if (isBn) "পুরো পরিশোধ" else "Paid in full"
        isNetPayableReduced -> if (isBn) "বাকি কমেছে" else "Payable reduced"
        else -> if (isBn) "বাকি যোগ" else "Due added"
    }
    val summaryLine = if (isBn) {
        "${item.invoiceLabel} • বিল ₹${LedgerCalculator.formatMoney(item.billTotal)} • জমা ₹${LedgerCalculator.formatMoney(item.paidAmount)} (${item.paidViaLabel})"
    } else {
        "${item.invoiceLabel} • Bill ₹${LedgerCalculator.formatMoney(item.billTotal)} • Paid ₹${LedgerCalculator.formatMoney(item.paidAmount)} via ${item.paidViaLabel}"
    }
    val hasProofPhoto = item.paymentEntry.proofPhotoUri.isNotBlank() || item.creditEntry.proofPhotoUri.isNotBlank()
    val proofPhotoUri = item.paymentEntry.proofPhotoUri.ifBlank { item.creditEntry.proofPhotoUri }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("supplier_paired_bill_card_${item.purchaseId}"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(
            width = if (isExpanded) 1.5.dp else 1.dp,
            color = if (isExpanded) appColors.navyPrimary.copy(alpha = 0.45f) else appColors.cardBorder
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("supplier_paired_bill_row_${item.purchaseId}"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = iconBg,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = titleText,
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(13.sp, 14.sp),
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = summaryLine,
                                fontSize = 11.sp,
                                color = appColors.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!isExpanded && hasProofPhoto) {
                                Spacer(modifier = Modifier.height(6.dp))
                                LedgerProofPhotoBadge(
                                    proofPhotoUri = proofPhotoUri,
                                    isBn = isBn,
                                    testTag = "supplier_paired_bill_proof_${item.purchaseId}"
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = amountText,
                            fontWeight = FontWeight.Bold,
                            fontSize = adaptiveBodySize(14.sp, 15.sp),
                            maxLines = 1,
                            softWrap = false,
                            color = accentColor
                        )
                        Text(
                            text = amountSubtext,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            color = accentColor
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 44.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formattedDate,
                            fontSize = 10.sp,
                            color = appColors.textMuted
                        )
                        Text(
                            text = if (isExpanded) {
                                if (isBn) "বিবরণ ▴" else "Details ▴"
                            } else {
                                if (isBn) "বিবরণ ▾" else "Details ▾"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (linkedPurchase != null || hasProofPhoto) appColors.infoAccent else appColors.textMuted,
                            modifier = Modifier.testTag("supplier_paired_bill_details_hint_${item.purchaseId}")
                        )
                    }

                    item.balanceSnapshot?.let { snapshot ->
                        val beforeText = SupplierKhataHelper.formatSupplierBalanceDisplay(snapshot.balanceBefore)
                        val afterText = SupplierKhataHelper.formatSupplierBalanceDisplay(snapshot.balanceAfter)
                        Text(
                            text = if (isBn) {
                                "ব্যালেন্স: $beforeText → $afterText"
                            } else {
                                "Bal: $beforeText → $afterText"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            color = appColors.textSecondary
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                SupplierLedgerExpandedDetails(
                    entry = item.paymentEntry,
                    isDueIncrease = item.netDelta > 0.005,
                    supplier = supplier,
                    linkedPurchase = linkedPurchase,
                    billItems = linkedItems,
                    productsById = productsById,
                    runningSnapshot = item.balanceSnapshot,
                    clearedBills = emptyList(),
                    dateTimeFormatter = dateTimeFormatter,
                    isBn = isBn,
                    onOpenBillPhotos = onOpenBillPhotos
                )
            }

            val canEditBill = linkedPurchase != null && onEditBillClick != null
            if (canEditBill || onEditLedgerEntryClick != null || onDeleteLedgerEntryClick != null) {
                HorizontalDivider(
                    color = appColors.cardBorder.copy(alpha = 0.65f),
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canEditBill) {
                        TextButton(
                            onClick = { onEditBillClick?.invoke(linkedPurchase!!, linkedItems) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("supplier_paired_bill_edit_${item.purchaseId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = if (isBn) "বিল সম্পাদনা" else "Edit Bill",
                                tint = appColors.primaryButtonBg,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "বিল সম্পাদনা" else "Edit Bill",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.primaryButtonBg
                            )
                        }
                    } else if (onEditLedgerEntryClick != null) {
                        TextButton(
                            onClick = { onEditLedgerEntryClick(item.paymentEntry) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("supplier_paired_bill_edit_pay_${item.purchaseId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = if (isBn) "সম্পাদনা" else "Edit Payment",
                                tint = appColors.primaryButtonBg,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "সম্পাদনা" else "Edit",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.primaryButtonBg
                            )
                        }
                    }
                    if (onDeleteLedgerEntryClick != null) {
                        TextButton(
                            onClick = { onDeleteLedgerEntryClick(item.paymentEntry) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("supplier_paired_bill_delete_${item.purchaseId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = if (isBn) "পেমেন্ট মুছুন" else "Delete Payment",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "মুছে ফেলুন" else "Delete",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.supplierPurchaseBillsTabItems(
    supplierPurchases: List<Purchase>,
    itemsByPurchaseId: Map<String, List<PurchaseItem>>,
    productsById: Map<String, Product>,
    purchaseSummary: com.example.util.SupplierPurchaseSummary,
    expandedBillIds: Map<String, Boolean>,
    onToggleExpandBill: (String) -> Unit,
    onOpenBillPhotos: (List<String>, Int) -> Unit,
    onAddBillClick: () -> Unit,
    onEditBillClick: ((Purchase, List<PurchaseItem>) -> Unit)? = null,
    dateTimeFormatter: SimpleDateFormat,
    isBn: Boolean
) {
    item(key = "supplier_bills_summary") {
        val appColors = MaterialTheme.appColors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                border = BorderStroke(1.dp, appColors.cardBorder)
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = if (isBn) "মোট বিল ও আইটেম" else "Bills & Line Items",
                        fontSize = 10.sp,
                        color = appColors.textSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = if (isBn) {
                            "${purchaseSummary.billCount}টি বিল • ${purchaseSummary.totalItemsCount}টি মাল"
                        } else {
                            "${purchaseSummary.billCount} Bills • ${purchaseSummary.totalItemsCount} Items"
                        },
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        color = appColors.textPrimary
                    )
                }
            }

            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                border = BorderStroke(1.dp, appColors.cardBorder)
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = if (isBn) "মোট ক্রয় মূল্য" else "Total Bill Value",
                        fontSize = 10.sp,
                        color = appColors.textSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", purchaseSummary.totalPurchasedAmount)}",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        color = appColors.navyPrimary
                    )
                }
            }
        }
    }

    if (supplierPurchases.isEmpty()) {
        item(key = "supplier_bills_empty") {
            val appColors = MaterialTheme.appColors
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
                        imageVector = Icons.Default.Work,
                        contentDescription = null,
                        tint = appColors.textMuted,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isBn) "এই মহাজনের কোনো ক্রয় বিল নেই" else "No purchase bills recorded for this supplier",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = appColors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onAddBillClick,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.accentMaroon,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "+ প্রথম ক্রয় বিল যোগ করুন" else "+ Record First Purchase Bill",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    } else {
        items(supplierPurchases, key = { "sup_bill_${it.id}" }) { purchase ->
            val appColors = MaterialTheme.appColors
                    val billItems = itemsByPurchaseId[purchase.id].orEmpty()
                    val billPhotos = remember(purchase.billPhotosJson) {
                        BillPhotoHelper.decodePhotosFromJson(purchase.billPhotosJson)
                    }
                    val isExpanded = expandedBillIds[purchase.id] == true
                    val isCredit = purchase.dueAmount > 0.0 || purchase.paymentMode.equals("CREDIT", ignoreCase = true)
                    val formattedDate = remember(purchase.datetime) {
                        dateTimeFormatter.format(Date(purchase.datetime))
                    }
                    val compactItemsPreview = remember(billItems) {
                        billItems.joinToString(", ") { item ->
                            val qtyStr = if (item.quantity % 1.0 == 0.0) {
                                item.quantity.toInt().toString()
                            } else {
                                item.quantity.toString()
                            }
                            "${item.productName} ($qtyStr)"
                        }
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleExpandBill(purchase.id) }
                            .testTag("supplier_purchase_bill_card_${purchase.id}"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(
                            width = if (isExpanded) 1.5.dp else 1.dp,
                            color = if (isExpanded) appColors.navyPrimary.copy(alpha = 0.45f) else appColors.cardBorder
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            // Top Row: Bill #, Credit/Paid Badge, Photo Badge, Total & Expand Chevron
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Bill #${purchase.id.takeLast(6).uppercase()}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                                        color = appColors.textPrimary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isCredit) appColors.lightRedTint else appColors.lightGreenTint
                                    ) {
                                        Text(
                                            text = if (isCredit) "CREDIT" else purchase.paymentMode.ifBlank { "PAID" }.uppercase(),
                                            color = if (isCredit) appColors.accentMaroon else appColors.successGreen,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (billPhotos.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = appColors.infoTint,
                                            modifier = Modifier.clickable {
                                                onOpenBillPhotos(billPhotos, 0)
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PhotoLibrary,
                                                    contentDescription = "Bill Photos",
                                                    tint = appColors.infoAccent,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    text = "${billPhotos.size}",
                                                    color = appColors.infoAccent,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.2f", purchase.totalAmount)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = adaptiveBodySize(15.sp, 16.sp),
                                            color = appColors.textPrimary
                                        )
                                        Text(
                                            text = if (isBn) "${billItems.size}টি আইটেম" else "${billItems.size} Items",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (isExpanded) "Collapse Bill" else "Expand Bill",
                                        tint = appColors.textSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Date + Paid/Due Breakdown line
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formattedDate,
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )

                                if (purchase.dueAmount > 0.0 || purchase.amountPaid > 0.0) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (purchase.amountPaid > 0.0) {
                                            Text(
                                                text = "Paid: ₹${LedgerCalculator.formatMoney(purchase.amountPaid)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.successGreen
                                            )
                                        }
                                        if (purchase.dueAmount > 0.0) {
                                            Text(
                                                text = "Due: ₹${LedgerCalculator.formatMoney(purchase.dueAmount)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.accentMaroon
                                            )
                                        }
                                    }
                                }
                            }

                            // Collapsed 1-line preview of items
                            if (!isExpanded && compactItemsPreview.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = compactItemsPreview,
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Expandable Details: Line Items + Notes + Bill Photos Thumbnail Strip
                            AnimatedVisibility(visible = isExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HorizontalDivider(color = appColors.divider)

                                    if (purchase.notes.isNotBlank()) {
                                        Text(
                                            text = if (isBn) "নোট / ইনভয়েস: ${purchase.notes}" else "Invoice / Note: ${purchase.notes}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = appColors.textSecondary
                                        )
                                    }

                                    Text(
                                        text = if (isBn) "ক্রয়কৃত পণ্যের তালিকা (${billItems.size}):" else "Purchased Items (${billItems.size}):",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )

                                    if (billItems.isEmpty()) {
                                        Text(
                                            text = if (isBn) "এই বিলের বিস্তারিত আইটেম সংরক্ষিত নেই" else "No itemized lines recorded on this bill",
                                            fontSize = 11.sp,
                                            color = appColors.textMuted
                                        )
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    color = appColors.elevatedSurface.copy(alpha = 0.6f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            billItems.forEachIndexed { idx, item ->
                                                val unitType = productsById[item.productId]?.unitType.orEmpty()
                                                val qtyFormatted = SupplierKhataHelper.formatPurchaseQuantity(item.quantity, unitType)
                                                val unitCostFormatted = SupplierKhataHelper.formatUnitCostDisplay(item.unitCost)
                                                Column(modifier = Modifier.fillMaxWidth()) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "${idx + 1}. ${item.productName}",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = appColors.textPrimary,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Text(
                                                            text = "₹${LedgerCalculator.formatMoney(item.subtotal)}",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = appColors.textPrimary
                                                        )
                                                    }

                                                    val metaParts = buildList {
                                                        add("Qty: $qtyFormatted × ₹$unitCostFormatted")
                                                        if (item.batchNumber.isNotBlank()) add("Batch: ${item.batchNumber}")
                                                        if (item.expiryDate.isNotBlank()) add("Exp: ${item.expiryDate}")
                                                    }
                                                    Text(
                                                        text = metaParts.joinToString(" • "),
                                                        fontSize = 11.sp,
                                                        color = appColors.textSecondary
                                                    )
                                                }
                                                if (idx < billItems.lastIndex) {
                                                    HorizontalDivider(
                                                        color = appColors.divider.copy(alpha = 0.5f),
                                                        modifier = Modifier.padding(top = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Bill Photos Thumbnail Strip
                                    if (billPhotos.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (isBn) {
                                                "বিলের ছবি (${billPhotos.size}) — বড় করে দেখতে ট্যাপ করুন:"
                                            } else {
                                                "Bill Photos (${billPhotos.size}) — tap to zoom:"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary
                                        )
                                        BillPhotoThumbnailStrip(
                                            photos = billPhotos,
                                            isBn = isBn,
                                            thumbnailSize = 72.dp,
                                            onPhotoClick = { photoIndex ->
                                                onOpenBillPhotos(billPhotos, photoIndex)
                                            }
                                        )
                                    }

                                    if (onEditBillClick != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            OutlinedButton(
                                                onClick = { onEditBillClick(purchase, billItems) },
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, appColors.navyPrimary.copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("supplier_khata_edit_bill_btn_${purchase.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Edit,
                                                    contentDescription = if (isBn) "বিল সম্পাদনা" else "Edit Bill",
                                                    tint = appColors.navyPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (isBn) "বিল সম্পাদনা করুন" else "Edit Bill",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.navyPrimary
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
