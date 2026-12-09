package com.example.ui.screens.expense

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.adaptiveMaxControlWidth
import com.example.ui.theme.appColors
import com.example.ui.theme.isExpandedTabletWidth
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.PurchaseBillHelper
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun PurchasesTab(
    viewModel: StoreViewModel,
    isBn: Boolean
) {
    val purchases by viewModel.purchases.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val products by viewModel.products.collectAsState()
    val isExpanded = isExpandedTabletWidth()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedPurchaseId by rememberSaveable { mutableStateOf<String?>(null) }
    var showNewPurchaseDialog by remember { mutableStateOf(false) }
    var selectedPurchaseForDetails by remember { mutableStateOf<Purchase?>(null) }
    var purchaseToDelete by remember { mutableStateOf<Purchase?>(null) }

    val totalPurchased = remember(purchases) { purchases.sumOf { it.totalAmount } }
    val totalPaid = remember(purchases) { purchases.sumOf { it.amountPaid } }
    val totalDue = remember(purchases) { purchases.sumOf { it.dueAmount } }

    val filteredPurchases = remember(purchases, searchQuery) {
        if (searchQuery.isBlank()) purchases
        else {
            val q = searchQuery.trim().lowercase()
            purchases.filter {
                it.supplierName.lowercase().contains(q) ||
                        it.id.lowercase().contains(q) ||
                        it.paymentMode.lowercase().contains(q) ||
                        it.notes.lowercase().contains(q)
            }
        }
    }

    val effectiveSelectedPurchase = remember(filteredPurchases, selectedPurchaseId) {
        filteredPurchases.find { it.id == selectedPurchaseId } ?: filteredPurchases.firstOrNull()
    }

    val listPane: @Composable (Modifier) -> Unit = { containerModifier ->
        Box(modifier = containerModifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { Spacer(modifier = Modifier.height(4.dp)) }

                // Summary Banner
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("purchases_summary_card"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        elevation = CardDefaults.cardElevation(2.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.ShoppingCart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "মাল ক্রয় ও চালান হিসাব" else "Purchase Invoices",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Text(
                                        text = if (isBn) "মোট ${purchases.size} টি চালান" else "${purchases.size} Invoices",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = if (isBn) "মোট ক্রয়" else "Total Purchased",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.1f", totalPurchased)}",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = if (isBn) "নগদ শোধ" else "Total Paid",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.1f", totalPaid)}",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.appColors.successGreen
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = if (isBn) "বাকি দেনা" else "Total Due",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.1f", totalDue)}",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (totalDue > 0) MaterialTheme.colorScheme.error else MaterialTheme.appColors.successGreen
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Search & New Purchase Button
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .adaptiveMaxControlWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("purchase_search_input"),
                            placeholder = { Text(if (isBn) "চালান বা মহাজনের নাম..." else "Search bill # or supplier...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )

                        Button(
                            onClick = { showNewPurchaseDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("new_purchase_button")
                        ) {
                            Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "নতুন ক্রয়" else "New Purchase")
                        }
                    }
                }

                // Section Header
                item {
                    Text(
                        text = if (isBn) "ক্রয়ের ইতিহাস (${filteredPurchases.size})" else "Purchase History (${filteredPurchases.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                if (filteredPurchases.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Receipt,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (searchQuery.isBlank())
                                        (if (isBn) "কোনো মাল ক্রয়ের চালান নেই" else "No purchase invoices recorded yet")
                                    else
                                        (if (isBn) "খুঁজে পাওয়া যায়নি" else "No matching purchases found"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredPurchases, key = { it.id }) { purchase ->
                        PurchaseItemCard(
                            purchase = purchase,
                            isBn = isBn,
                            isSelected = isExpanded && effectiveSelectedPurchase?.id == purchase.id,
                            onClick = {
                                if (isExpanded) {
                                    selectedPurchaseId = purchase.id
                                } else {
                                    selectedPurchaseForDetails = purchase
                                }
                            },
                            onDelete = { purchaseToDelete = purchase }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(72.dp)) }
            }
        }
    }

    if (isExpanded) {
        Row(modifier = Modifier.fillMaxSize()) {
            listPane(
                Modifier
                    .weight(0.48f)
                    .fillMaxHeight()
            )
            VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            val detailItems by (effectiveSelectedPurchase?.let {
                viewModel.getItemsForPurchase(it.id).collectAsState(initial = emptyList())
            } ?: remember { mutableStateOf(emptyList()) })

            PurchaseTabletDetailPane(
                purchase = effectiveSelectedPurchase,
                items = detailItems,
                isBn = isBn,
                onDelete = { purch -> purchaseToDelete = purch },
                onNewPurchase = { showNewPurchaseDialog = true },
                modifier = Modifier
                    .weight(0.52f)
                    .fillMaxHeight()
                    .testTag("purchase_tablet_detail_pane")
            )
        }
    } else {
        listPane(Modifier.fillMaxSize())
    }

    // New Purchase Dialog
    if (showNewPurchaseDialog) {
        NewPurchaseDialog(
            suppliers = suppliers,
            products = products,
            isBn = isBn,
            onDismiss = { showNewPurchaseDialog = false },
            onSave = { purchase, items ->
                viewModel.recordPurchase(purchase, items)
                showNewPurchaseDialog = false
            }
        )
    }

    // Purchase Detail Dialog
    if (selectedPurchaseForDetails != null) {
        val purch = selectedPurchaseForDetails!!
        val purchaseItems by viewModel.getItemsForPurchase(purch.id).collectAsState(initial = emptyList())

        PurchaseDetailsDialog(
            purchase = purch,
            items = purchaseItems,
            isBn = isBn,
            onDismiss = { selectedPurchaseForDetails = null }
        )
    }

    // Delete Purchase Confirmation
    if (purchaseToDelete != null) {
        val purch = purchaseToDelete!!
        AlertDialog(
            onDismissRequest = { purchaseToDelete = null },
            title = { Text(if (isBn) "চালান মুছে ফেলবেন?" else "Delete Purchase Invoice?") },
            text = {
                Text(
                    if (isBn)
                        "আপনি কি নিশ্চিত যে #${purch.id.takeLast(6)} চালানটি মুছে ফেলতে চান?"
                    else
                        "Are you sure you want to delete purchase #${purch.id.takeLast(6)}?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePurchase(purch.id)
                        purchaseToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isBn) "মুছে ফেলুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { purchaseToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
fun PurchaseItemCard(
    purchase: Purchase,
    isBn: Boolean,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isTablet = isTabletWidth()
    val sdf = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = remember(purchase.datetime) { sdf.format(Date(purchase.datetime)) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("purchase_card_${purchase.id}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.appColors.successGreen.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
        ),
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.appColors.successGreen) else null,
        elevation = CardDefaults.cardElevation(if (isSelected) 3.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "#${purchase.id.takeLast(6)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = purchase.supplierName.ifBlank { if (isBn) "সাধারণ মহাজন" else "Direct Supplier" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }

                // Payment Mode Badge
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when (purchase.paymentMode.uppercase()) {
                        "CASH" -> MaterialTheme.appColors.lightGreenTint
                        "UPI" -> MaterialTheme.appColors.infoTint
                        else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                    }
                ) {
                    Text(
                        text = when (purchase.paymentMode.uppercase()) {
                            "CASH" -> if (isBn) "নগদ (CASH)" else "CASH"
                            "UPI" -> "UPI"
                            else -> if (isBn) "বাকি (CREDIT)" else "CREDIT"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = when (purchase.paymentMode.uppercase()) {
                            "CASH" -> MaterialTheme.appColors.successGreen
                            "UPI" -> MaterialTheme.appColors.infoAccent
                            else -> MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Amount row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (purchase.notes.isNotBlank()) {
                        Text(
                            text = purchase.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", purchase.totalAmount)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (purchase.dueAmount > 0) {
                            Text(
                                text = if (isBn) "বাকি: ₹${String.format(Locale.US, "%.2f", purchase.dueAmount)}" else "Due: ₹${String.format(Locale.US, "%.2f", purchase.dueAmount)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text(
                                text = if (isBn) "পরিশোধিত" else "Paid in Full",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.appColors.successGreen
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(if (isTablet) 48.dp else 28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                            modifier = Modifier.size(if (isTablet) 20.dp else 16.dp)
                        )
                    }
                }
            }
        }
    }
}

data class PurchaseItemDraft(
    val productId: String = "",
    val productName: String = "",
    val quantityText: String = "1",
    val unitCostText: String = "0",
    val batchNumber: String = "",
    val expiryDate: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewPurchaseDialog(
    suppliers: List<Supplier>,
    products: List<Product>,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSave: (Purchase, List<PurchaseItem>) -> Unit
) {
    var selectedSupplier by remember { mutableStateOf<Supplier?>(suppliers.firstOrNull()) }
    var isSupplierDropdownExpanded by remember { mutableStateOf(false) }

    var itemsDraft by remember {
        mutableStateOf(listOf(PurchaseItemDraft()))
    }

    var amountPaidText by remember { mutableStateOf("") }
    var selectedPaidVia by remember { mutableStateOf("CASH") } // CASH, UPI, BANK
    var notes by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Calculate total amount from items
    val calculatedTotal = remember(itemsDraft) {
        itemsDraft.sumOf { item ->
            val qty = PurchaseBillHelper.parseDecimalOrZero(item.quantityText)
            val cost = PurchaseBillHelper.parseDecimalOrZero(item.unitCostText)
            PurchaseBillHelper.computeLineSubtotal(qty, cost)
        }.let { PurchaseBillHelper.roundCurrency(it) }
    }

    val amountPaid = PurchaseBillHelper.parseDecimalOrNull(amountPaidText) ?: calculatedTotal
    val dueAmount = PurchaseBillHelper.roundCurrency((calculatedTotal - amountPaid).coerceAtLeast(0.0))
    val paymentMode = if (dueAmount > 0.0) "CREDIT" else selectedPaidVia

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .fillMaxHeight(0.92f)
                    .testTag("new_purchase_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "নতুন মাল ক্রয় / চালান লিপিবদ্ধ" else "Record New Purchase Invoice",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Supplier Picker
                    item {
                        Column {
                            Text(
                                text = if (isBn) "সরবরাহকারী / মহাজন নির্বাচন করুন" else "Select Supplier",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            ExposedDropdownMenuBox(
                                expanded = isSupplierDropdownExpanded,
                                onExpandedChange = { isSupplierDropdownExpanded = it }
                            ) {
                                OutlinedTextField(
                                    value = selectedSupplier?.name ?: (if (isBn) "মহাজন নির্বাচন করুন..." else "Select Supplier..."),
                                    onValueChange = {},
                                    readOnly = true,
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSupplierDropdownExpanded) },
                                    modifier = Modifier.fillMaxWidth().menuAnchor().testTag("purchase_supplier_picker")
                                )
                                ExposedDropdownMenu(
                                    expanded = isSupplierDropdownExpanded,
                                    onDismissRequest = { isSupplierDropdownExpanded = false }
                                ) {
                                    suppliers.forEach { sup ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(sup.name, fontWeight = FontWeight.Bold)
                                                    if (sup.phone.isNotBlank()) {
                                                        Text(sup.phone, style = MaterialTheme.typography.labelSmall)
                                                    }
                                                }
                                            },
                                            onClick = {
                                                selectedSupplier = sup
                                                isSupplierDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Items Section Header
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "চালানের মালামাল (${itemsDraft.size})" else "Purchase Items (${itemsDraft.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            TextButton(
                                onClick = {
                                    itemsDraft = itemsDraft + PurchaseItemDraft()
                                },
                                modifier = Modifier.testTag("add_purchase_item_row_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "আইটেম যোগ করুন" else "Add Item")
                            }
                        }
                    }

                    // Items List
                    items(itemsDraft.indices.toList()) { index ->
                        val draft = itemsDraft[index]
                        PurchaseItemRowEditor(
                            draft = draft,
                            products = products,
                            index = index + 1,
                            isBn = isBn,
                            onUpdate = { updated ->
                                val list = itemsDraft.toMutableList()
                                list[index] = updated
                                itemsDraft = list
                            },
                            onDelete = {
                                if (itemsDraft.size > 1) {
                                    val list = itemsDraft.toMutableList()
                                    list.removeAt(index)
                                    itemsDraft = list
                                }
                            }
                        )
                    }

                    // Payment & Settlement Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "মোট চালান মূল্য:" else "Total Invoice Amount:",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.2f", calculatedTotal)}",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                                // Amount Paid
                                OutlinedTextField(
                                    value = amountPaidText,
                                    onValueChange = {
                                        amountPaidText = PurchaseBillHelper.sanitizeDecimalInput(
                                            raw = it,
                                            maxDecimals = PurchaseBillHelper.MAX_PRICE_DECIMALS,
                                            maxIntegerDigits = PurchaseBillHelper.MAX_PAID_INTEGER_DIGITS
                                        )
                                    },
                                    label = { Text(if (isBn) "পরিশোধিত টাকা (₹) (ডিফল্ট: সম্পূর্ণ শোধ)" else "Amount Paid (₹) (Default: Full)") },
                                    placeholder = { Text(PurchaseBillHelper.formatCurrency(calculatedTotal)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth().testTag("purchase_amount_paid_input"),
                                    singleLine = true
                                )

                                // Paid Via
                                Column {
                                    Text(
                                        text = if (isBn) "পরিশোধের মাধ্যম" else "Paid Via",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            "CASH" to (if (isBn) "নগদ (Cash)" else "Cash"),
                                            "UPI" to (if (isBn) "ইউপিআই (UPI)" else "UPI"),
                                            "BANK" to (if (isBn) "ব্যাংক (Bank)" else "Bank")
                                        ).forEach { (mode, label) ->
                                            FilterChip(
                                                selected = selectedPaidVia == mode,
                                                onClick = { selectedPaidVia = mode },
                                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                // Due Amount calculation display
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "বাকি পরিমাণ (Due):" else "Due / Credit Amount:",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.2f", dueAmount)}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (dueAmount > 0) MaterialTheme.colorScheme.error else MaterialTheme.appColors.successGreen
                                    )
                                }

                                // Notes
                                OutlinedTextField(
                                    value = notes,
                                    onValueChange = { notes = it },
                                    label = { Text(if (isBn) "চালানের বিবরণ বা মন্তব্য" else "Invoice Notes / Memo #") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                            }
                        }
                    }

                    if (errorMessage != null) {
                        item {
                            Text(
                                text = errorMessage!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel")
                    }

                    Button(
                        onClick = {
                            if (selectedSupplier == null && suppliers.isNotEmpty()) {
                                selectedSupplier = suppliers.first()
                            }
                            if (calculatedTotal <= 0.0) {
                                errorMessage = if (isBn) "অনুগ্রহ করে অন্তত একটি পণ্যের সঠিক মূল্য ও পরিমাণ দিন" else "Please add valid items and cost"
                                return@Button
                            }

                            val purchaseId = UUID.randomUUID().toString()
                            val now = System.currentTimeMillis()
                            val finalAmountPaid = PurchaseBillHelper.parseDecimalOrNull(amountPaidText) ?: calculatedTotal
                            val finalDue = PurchaseBillHelper.roundCurrency((calculatedTotal - finalAmountPaid).coerceAtLeast(0.0))

                            val purchaseItems = itemsDraft.mapNotNull { draft ->
                                val qty = PurchaseBillHelper.parseDecimalOrZero(draft.quantityText)
                                val cost = PurchaseBillHelper.parseDecimalOrZero(draft.unitCostText)
                                if (qty > 0 && cost >= 0) {
                                    PurchaseItem(
                                        id = UUID.randomUUID().toString(),
                                        purchaseId = purchaseId,
                                        productId = draft.productId,
                                        productName = draft.productName.ifBlank { "Item" },
                                        quantity = qty, // Stock is decimal!
                                        unitCost = cost,
                                        subtotal = PurchaseBillHelper.computeLineSubtotal(qty, cost),
                                        batchNumber = draft.batchNumber.trim(),
                                        expiryDate = draft.expiryDate.trim()
                                    )
                                } else null
                            }

                            if (purchaseItems.isEmpty()) {
                                errorMessage = if (isBn) "কমপক্ষে একটি পণ্য যুক্ত করুন" else "Please enter at least one item"
                                return@Button
                            }

                            val purchase = Purchase(
                                id = purchaseId,
                                datetime = now,
                                supplierId = selectedSupplier?.id ?: "",
                                supplierName = selectedSupplier?.name ?: "Direct Supplier",
                                totalAmount = calculatedTotal,
                                amountPaid = finalAmountPaid,
                                paidVia = selectedPaidVia,
                                dueAmount = finalDue,
                                previousBalance = selectedSupplier?.balance ?: 0.0,
                                paymentMode = if (finalDue > 0.0) "CREDIT" else selectedPaidVia,
                                notes = notes.trim(),
                                needsSync = true
                            )

                            onSave(purchase, purchaseItems)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                        modifier = Modifier.weight(1f).testTag("save_purchase_button")
                    ) {
                        Text(if (isBn) "চালান সংরক্ষণ করুন" else "Save Purchase")
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseItemRowEditor(
    draft: PurchaseItemDraft,
    products: List<Product>,
    index: Int,
    isBn: Boolean,
    onUpdate: (PurchaseItemDraft) -> Unit,
    onDelete: () -> Unit
) {
    var isProductDropdownExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${if (isBn) "পণ্য #" else "Item #"}$index",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Remove item",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Product Selection or Custom Name
            ExposedDropdownMenuBox(
                expanded = isProductDropdownExpanded,
                onExpandedChange = { isProductDropdownExpanded = it }
            ) {
                OutlinedTextField(
                    value = draft.productName,
                    onValueChange = { onUpdate(draft.copy(productName = it, productId = "")) },
                    label = { Text(if (isBn) "পণ্যের নাম (বা নির্বাচন করুন)" else "Product Name (or pick)") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isProductDropdownExpanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded = isProductDropdownExpanded,
                    onDismissRequest = { isProductDropdownExpanded = false }
                ) {
                    products.take(30).forEach { prod ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(prod.nameEn.ifBlank { prod.nameBn }, fontWeight = FontWeight.Bold)
                                    Text("Cost: ₹${prod.costPrice}", style = MaterialTheme.typography.labelSmall)
                                }
                            },
                            onClick = {
                                onUpdate(
                                    draft.copy(
                                        productId = prod.id,
                                        productName = prod.nameEn.ifBlank { prod.nameBn },
                                        unitCostText = if (prod.costPrice > 0) prod.costPrice.toString() else draft.unitCostText
                                    )
                                )
                                isProductDropdownExpanded = false
                            }
                        )
                    }
                }
            }

            // Quantity & Unit Cost
            val pickedProduct = remember(products, draft.productId) {
                draft.productId.takeIf { it.isNotBlank() }?.let { id -> products.find { it.id == id } }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.quantityText,
                    onValueChange = {
                        val sanitized = if (pickedProduct != null) {
                            PurchaseBillHelper.sanitizeQuantityInput(it, pickedProduct.unitType)
                        } else {
                            PurchaseBillHelper.sanitizeDecimalInput(
                                raw = it,
                                maxDecimals = PurchaseBillHelper.MAX_QTY_DECIMALS_DECIMAL_UNIT,
                                maxIntegerDigits = PurchaseBillHelper.MAX_INTEGER_DIGITS
                            )
                        }
                        onUpdate(draft.copy(quantityText = sanitized))
                    },
                    label = { Text(if (isBn) "পরিমাণ (Qty)" else "Quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )

                OutlinedTextField(
                    value = draft.unitCostText,
                    onValueChange = {
                        onUpdate(draft.copy(unitCostText = PurchaseBillHelper.sanitizeDecimalInput(it)))
                    },
                    label = { Text(if (isBn) "কেনা দর (₹)" else "Unit Cost (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }

            // Optional Batch and Expiry
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.batchNumber,
                    onValueChange = { onUpdate(draft.copy(batchNumber = it)) },
                    label = { Text(if (isBn) "ব্যাচ নং (ঐচ্ছিক)" else "Batch # (Opt)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )

                OutlinedTextField(
                    value = draft.expiryDate,
                    onValueChange = { onUpdate(draft.copy(expiryDate = it)) },
                    label = { Text(if (isBn) "মেয়াদ (YYYY-MM)" else "Expiry (YYYY-MM)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
        }
    }
}

@Composable
fun PurchaseDetailsDialog(
    purchase: Purchase,
    items: List<PurchaseItem>,
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    val sdf = remember { SimpleDateFormat("dd MMMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = remember(purchase.datetime) { sdf.format(Date(purchase.datetime)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .fillMaxHeight(0.85f)
                    .testTag("purchase_details_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isBn) "চালানের বিস্তারিত বিবরণ" else "Purchase Invoice Details",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "#${purchase.id}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Meta Info Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = if (isBn) "মহাজন / সরবরাহকারী:" else "Supplier:", style = MaterialTheme.typography.labelMedium)
                            Text(text = purchase.supplierName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = if (isBn) "তারিখ ও সময়:" else "Date & Time:", style = MaterialTheme.typography.labelMedium)
                            Text(text = dateStr, style = MaterialTheme.typography.labelMedium)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = if (isBn) "পেমেন্ট মাধ্যম:" else "Payment Mode:", style = MaterialTheme.typography.labelMedium)
                            Text(text = "${purchase.paymentMode} (${purchase.paidVia})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (isBn) "পণ্য তালিকা (${items.size})" else "Items List (${items.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Items List
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.productName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "${item.quantity} × ₹${String.format(Locale.US, "%.2f", item.unitCost)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (item.batchNumber.isNotBlank() || item.expiryDate.isNotBlank()) {
                                        Text(
                                            text = "Batch: ${item.batchNumber.ifBlank { "-" }} | Exp: ${item.expiryDate.ifBlank { "-" }}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                }

                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", item.subtotal)}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Totals
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = if (isBn) "মোট চালান মূল্য" else "Total Amount", style = MaterialTheme.typography.labelMedium)
                            Text(text = "₹${String.format(Locale.US, "%.2f", purchase.totalAmount)}", fontWeight = FontWeight.Bold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = if (isBn) "পরিশোধিত" else "Amount Paid", style = MaterialTheme.typography.labelMedium)
                            Text(text = "₹${String.format(Locale.US, "%.2f", purchase.amountPaid)}", color = MaterialTheme.appColors.successGreen, fontWeight = FontWeight.Bold)
                        }
                        if (purchase.dueAmount > 0) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = if (isBn) "বাকি দেনা" else "Due Amount", style = MaterialTheme.typography.labelMedium)
                                Text(text = "₹${String.format(Locale.US, "%.2f", purchase.dueAmount)}", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(if (isBn) "ঠিক আছে" else "OK")
                }
            }
        }
        }
    }
}

@Composable
private fun PurchaseTabletDetailPane(
    purchase: Purchase?,
    items: List<PurchaseItem>,
    isBn: Boolean,
    onDelete: (Purchase) -> Unit,
    onNewPurchase: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (purchase == null) {
        Box(
            modifier = modifier.padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Receipt,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isBn) "বিস্তারিত দেখতে বাম দিক থেকে একটি চালান নির্বাচন করুন" else "Select a purchase invoice to view item details",
                    style = MaterialTheme.typography.bodyLarge
                )
                Button(
                    onClick = onNewPurchase,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                    modifier = Modifier
                        .adaptiveMaxControlWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.AddShoppingCart, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isBn) "নতুন ক্রয় লিপিবদ্ধ করুন" else "Record New Purchase", fontSize = 14.sp)
                }
            }
        }
        return
    }

    val sdf = remember { SimpleDateFormat("dd MMMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = remember(purchase.datetime) { sdf.format(Date(purchase.datetime)) }

    Column(
        modifier = modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "চালানের বিস্তারিত বিবরণ" else "Purchase Invoice Details",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "#${purchase.id}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { onDelete(purchase) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete Invoice",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = if (isBn) "মহাজন / সরবরাহকারী:" else "Supplier:", fontSize = 14.sp)
                    Text(
                        text = purchase.supplierName.ifBlank { if (isBn) "সাধারণ মহাজন" else "Direct Supplier" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = if (isBn) "তারিখ ও সময়:" else "Date & Time:", fontSize = 14.sp)
                    Text(text = dateStr, fontSize = 14.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = if (isBn) "পেমেন্ট মাধ্যম:" else "Payment Mode:", fontSize = 14.sp)
                    Text(text = "${purchase.paymentMode} (${purchase.paidVia})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                if (purchase.notes.isNotBlank()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(text = if (isBn) "নোট:" else "Notes:", fontSize = 14.sp)
                        Text(text = purchase.notes, fontSize = 14.sp)
                    }
                }
            }
        }

        Text(
            text = if (isBn) "পণ্য তালিকা (${items.size})" else "Items List (${items.size})",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.productName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                text = "${item.quantity} × ₹${String.format(Locale.US, "%.2f", item.unitCost)}",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.batchNumber.isNotBlank() || item.expiryDate.isNotBlank()) {
                                Text(
                                    text = "Batch: ${item.batchNumber.ifBlank { "-" }} | Exp: ${item.expiryDate.ifBlank { "-" }}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                )
                            }
                        }

                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", item.subtotal)}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = if (isBn) "মোট চালান মূল্য" else "Total Amount", fontSize = 14.sp)
                    Text(text = "₹${String.format(Locale.US, "%.2f", purchase.totalAmount)}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = if (isBn) "পরিশোধিত" else "Amount Paid", fontSize = 14.sp)
                    Text(text = "₹${String.format(Locale.US, "%.2f", purchase.amountPaid)}", color = MaterialTheme.appColors.successGreen, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                if (purchase.dueAmount > 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(text = if (isBn) "বাকি দেনা" else "Due Amount", fontSize = 14.sp)
                        Text(text = "₹${String.format(Locale.US, "%.2f", purchase.dueAmount)}", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

