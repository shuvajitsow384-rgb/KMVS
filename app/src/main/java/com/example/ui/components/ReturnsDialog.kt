package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AssignmentReturn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthUser
import com.example.data.model.Customer
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BengaliReceiptTranslator
import com.example.util.ReturnExchangeCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun ReturnsDialog(
    sales: List<Sale>,
    allSaleItems: List<SaleItem>,
    products: List<Product> = emptyList(),
    customers: List<Customer> = emptyList(),
    saleReturns: List<SaleReturn> = emptyList(),
    allReturnItems: List<ReturnItem> = emptyList(),
    currentUser: AuthUser?,
    staffId: String = "",
    staffName: String = "",
    canDeleteReturn: Boolean = true,
    onDeleteReturn: ((String) -> Unit)? = null,
    onProcessReturn: (SaleReturn, List<ReturnItem>) -> Unit,
    onDismissRequest: () -> Unit
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = New Return / Replace, 1 = Return History
    var searchQuery by remember { mutableStateOf("") }
    var historyFilter by remember { mutableStateOf("ALL") } // ALL, RETURN, REPLACE
    var selectedSaleForReturn by remember { mutableStateOf<Sale?>(null) }
    var voucherPreview by remember { mutableStateOf<Triple<SaleReturn, List<ReturnItem>, Boolean>?>(null) }

    val saleItemsBySaleId = remember(allSaleItems) {
        allSaleItems.groupBy { it.saleId }
    }
    val returnItemsByReturnId = remember(allReturnItems) {
        allReturnItems.groupBy { it.returnId }
    }
    val customerById = remember(customers) {
        customers.associateBy { it.id }
    }

    val billProgressBySaleId = remember(sales, saleItemsBySaleId, saleReturns, allReturnItems) {
        sales.asSequence()
            .filter { !it.isHeld }
            .associate { sale ->
                sale.id to ReturnExchangeCalculator.computeBillReturnProgress(
                    saleId = sale.id,
                    saleItems = saleItemsBySaleId[sale.id].orEmpty(),
                    allReturns = saleReturns,
                    allReturnItems = allReturnItems
                )
            }
    }

    val completedSales = remember(sales, saleItemsBySaleId, searchQuery) {
        val nonHeld = sales.filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
        val q = searchQuery.trim()
        if (q.isBlank()) {
            nonHeld
        } else {
            nonHeld.filter { sale ->
                val items = saleItemsBySaleId[sale.id].orEmpty()
                sale.id.contains(q, ignoreCase = true) ||
                    sale.customerName.contains(q, ignoreCase = true) ||
                    items.any {
                        it.productNameEn.contains(q, ignoreCase = true) ||
                            it.productNameBn.contains(q, ignoreCase = true)
                    }
            }
        }
    }

    val filteredHistory = remember(saleReturns, returnItemsByReturnId, searchQuery, historyFilter) {
        val q = searchQuery.trim()
        saleReturns.filter { ret ->
            val matchesType = when (historyFilter) {
                "RETURN" -> !ret.type.equals(ReturnExchangeCalculator.TYPE_REPLACE, ignoreCase = true)
                "REPLACE" -> ret.type.equals(ReturnExchangeCalculator.TYPE_REPLACE, ignoreCase = true)
                else -> true
            }
            if (!matchesType) return@filter false
            if (q.isBlank()) return@filter true
            val items = returnItemsByReturnId[ret.id].orEmpty()
            ret.id.contains(q, ignoreCase = true) ||
                ret.voucherNumber.contains(q, ignoreCase = true) ||
                ret.saleId.contains(q, ignoreCase = true) ||
                ret.customerName.contains(q, ignoreCase = true) ||
                ret.note.contains(q, ignoreCase = true) ||
                items.any {
                    it.productNameEn.contains(q, ignoreCase = true) ||
                        it.productNameBn.contains(q, ignoreCase = true)
                }
        }
    }

    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    // Voucher confirmation / detail modal
    if (voucherPreview != null) {
        val (ret, items, justCreated) = voucherPreview!!
        val custPhone = customerById[ret.customerId]?.phone ?: ""
        ReturnVoucherDetailDialog(
            saleReturn = ret,
            returnItems = items,
            customerPhone = custPhone,
            justCreated = justCreated,
            canDeleteReturn = canDeleteReturn,
            onDeleteReturn = onDeleteReturn,
            onDismissRequest = { voucherPreview = null }
        )
    }

    // Active bill Return & Replacement sheet
    if (selectedSaleForReturn != null) {
        val targetSale = selectedSaleForReturn!!
        ReturnItemsSelectionDialog(
            sale = targetSale,
            saleItems = saleItemsBySaleId[targetSale.id].orEmpty(),
            products = products,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            linkedCustomer = customerById[targetSale.customerId],
            staffId = staffId.ifBlank { currentUser?.email ?: "" },
            staffName = staffName.ifBlank { currentUser?.displayName ?: "" },
            onDismissRequest = { selectedSaleForReturn = null },
            onConfirmReturn = { saleReturn, items ->
                onProcessReturn(saleReturn, items)
                selectedSaleForReturn = null
                voucherPreview = Triple(saleReturn, items, true)
            }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .heightIn(max = if (tabletWidth) 760.dp else 700.dp)
                    .padding(vertical = 14.dp)
                    .testTag("returns_hub_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = appColors.lightRedTint,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.AssignmentReturn,
                                        contentDescription = null,
                                        tint = appColors.dangerAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (isBn) "ফেরত ও প্রতিস্থাপন" else "Returns & Replacements",
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = appColors.textPrimary
                            )
                        }

                        IconButton(onClick = onDismissRequest) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }

                    // Sub-tabs with live count
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = Color.Transparent,
                        contentColor = appColors.navyPrimary,
                        indicator = { tabPositions ->
                            TabRowDefaults.Indicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                color = appColors.primaryButtonBg,
                                height = 3.dp
                            )
                        }
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.testTag("returns_tab_new"),
                            text = {
                                Text(
                                    text = if (isBn) "নতুন ফেরত / বদল" else "New Return / Replace",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.testTag("returns_tab_history"),
                            text = {
                                Text(
                                    text = if (isBn) "ফেরতের ইতিহাস (${saleReturns.size})" else "Return History (${saleReturns.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Search Bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                if (selectedTab == 0) {
                                    if (isBn) "বিল #, গ্রাহক বা পণ্য খুঁজুন..." else "Search by Bill #, Customer or Product..."
                                } else {
                                    if (isBn) "ভাউচার #, বিল #, গ্রাহক বা পণ্য..." else "Search by Voucher #, Bill #, Customer or Item..."
                                },
                                fontSize = 13.sp
                            )
                        },
                        leadingIcon = {
                            Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = appColors.textMuted)
                        },
                        trailingIcon = if (searchQuery.isNotBlank()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                                }
                            }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("returns_search_input"),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = appColors.elevatedSurface,
                            unfocusedContainerColor = appColors.elevatedSurface,
                            focusedBorderColor = appColors.primaryButtonBg,
                            unfocusedBorderColor = appColors.cardBorder
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (selectedTab == 0) {
                        Text(
                            text = if (isBn) "বিক্রয় বিল (ফেরত বা প্রতিস্থাপনের জন্য ট্যাপ করুন):" else "Sales Bills (Tap to Return or Replace):",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )

                        if (completedSales.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBn) "কোনো বিক্রয় বিল পাওয়া যায়নি" else "No matching sales bills found.",
                                    fontSize = 13.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(completedSales, key = { it.id }) { sale ->
                                    val itemsCount = saleItemsBySaleId[sale.id]?.size ?: 0
                                    val progress = billProgressBySaleId[sale.id]
                                    val isFullyReturned = progress?.isFullyReturned == true
                                    val isPartiallyReturned = progress?.isPartiallyReturned == true

                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isFullyReturned) appColors.elevatedSurface else appColors.cardSurface
                                        ),
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isFullyReturned) { selectedSaleForReturn = sale }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(
                                                        text = "Bill ${BengaliReceiptTranslator.formatBillNumber(sale.id)}",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp,
                                                        color = appColors.navyPrimary
                                                    )
                                                    if (isFullyReturned) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = appColors.lightRedTint
                                                        ) {
                                                            Text(
                                                                text = if (isBn) "সম্পূর্ণ ফেরত" else "FULLY RETURNED",
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = appColors.dangerAccent,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    } else if (isPartiallyReturned) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = appColors.lightGoldTint
                                                        ) {
                                                            Text(
                                                                text = if (isBn) "আংশিক ফেরত" else "PARTIAL",
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = appColors.accentGold,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "${sale.customerName.ifBlank { "Walk-in Customer" }} • ${dateFormat.format(Date(sale.datetime))}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "$itemsCount items • ${sale.paymentMode}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }

                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = "₹${"%.2f".format(sale.finalAmount)}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = appColors.successGreen
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                if (!isFullyReturned) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = appColors.lightRedTint,
                                                        modifier = Modifier.clickable { selectedSaleForReturn = sale }
                                                    ) {
                                                        Text(
                                                            text = if (isBn) "ফেরত / বদল" else "Return / Replace",
                                                            color = appColors.dangerAccent,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 11.sp,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Filter chips for live Return History
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "ALL" to (if (isBn) "সব (${saleReturns.size})" else "All (${saleReturns.size})"),
                                "RETURN" to (if (isBn) "ফেরত" else "Returns"),
                                "REPLACE" to (if (isBn) "প্রতিস্থাপন" else "Exchanges")
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = historyFilter == key,
                                    onClick = { historyFilter = key },
                                    label = { Text(label, fontSize = 11.5.sp) }
                                )
                            }
                        }

                        if (filteredHistory.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (saleReturns.isEmpty()) {
                                        if (isBn) "এখনও কোনো ফেরত বা প্রতিস্থাপন রেকর্ড করা হয়নি।" else "No returns or exchanges recorded yet."
                                    } else {
                                        if (isBn) "কোনো মিল পাওয়া যায়নি।" else "No vouchers match your filter."
                                    },
                                    fontSize = 13.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredHistory, key = { it.id }) { ret ->
                                    val items = returnItemsByReturnId[ret.id].orEmpty()
                                    val isReplace = ret.type.equals(ReturnExchangeCalculator.TYPE_REPLACE, ignoreCase = true) ||
                                        items.any { ReturnExchangeCalculator.isReplacementItem(it) }
                                    val retCount = items.count { !ReturnExchangeCalculator.isReplacementItem(it) }
                                    val repCount = items.count { ReturnExchangeCalculator.isReplacementItem(it) }
                                    val voucherNo = ret.voucherNumber.ifBlank { ret.id }

                                    val amountText = when {
                                        ret.totalRefundAmount > 0.005 -> "-₹${"%.2f".format(ret.totalRefundAmount)}"
                                        ret.totalRefundAmount < -0.005 -> "+₹${"%.2f".format(abs(ret.totalRefundAmount))}"
                                        else -> "₹0.00"
                                    }
                                    val amountSub = when {
                                        ret.totalRefundAmount > 0.005 -> if (isBn) "ফেরত (${ret.paymentMode})" else "Refund (${ret.paymentMode})"
                                        ret.totalRefundAmount < -0.005 -> if (isBn) "আদায় (${ret.paymentMode})" else "Collected (${ret.paymentMode})"
                                        else -> if (isBn) "সমমূল্য বদল" else "Even Exchange"
                                    }
                                    val amountColor = when {
                                        ret.totalRefundAmount > 0.005 -> appColors.dangerAccent
                                        ret.totalRefundAmount < -0.005 -> appColors.successGreen
                                        else -> appColors.navyPrimary
                                    }

                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                        border = BorderStroke(1.dp, if (!isReplace) appColors.returnBorder else appColors.cardBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                voucherPreview = Triple(ret, items, false)
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = if (!isReplace) appColors.lightRedTint else appColors.bottomBarSelectedPill
                                                    ) {
                                                        Text(
                                                            text = if (isReplace) "REPLACE" else "RETURN",
                                                            color = if (!isReplace) appColors.dangerAccent else appColors.navyPrimary,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "#$voucherNo",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = appColors.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = "Bill ${BengaliReceiptTranslator.formatBillNumber(ret.saleId)} • ${ret.customerName.ifBlank { "Walk-in Customer" }}",
                                                    fontSize = 11.5.sp,
                                                    color = appColors.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val itemStats = if (isReplace) {
                                                    "$retCount ret / $repCount new"
                                                } else {
                                                    "$retCount item(s)"
                                                }
                                                Text(
                                                    text = "${dateFormat.format(Date(ret.datetime))} • $itemStats",
                                                    fontSize = 10.5.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }

                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = amountText,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = amountColor
                                                )
                                                Text(
                                                    text = amountSub,
                                                    fontSize = 10.5.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}
