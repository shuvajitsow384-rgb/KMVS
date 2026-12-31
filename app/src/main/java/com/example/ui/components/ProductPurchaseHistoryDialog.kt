package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ProductPurchaseHistoryDialog(
    product: Product,
    purchases: List<Purchase>,
    allPurchaseItems: List<PurchaseItem>,
    onOpenStockIn: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var searchQuery by remember { mutableStateOf("") }
    var selectedTimeFilter by remember { mutableStateOf("All Time") }

    val productPurchaseItems = remember(allPurchaseItems, product.id) {
        allPurchaseItems.filter { it.productId == product.id }
    }

    val productPurchasesMap = remember(purchases, productPurchaseItems) {
        productPurchaseItems.mapNotNull { item ->
            val p = purchases.find { it.id == item.purchaseId }
            if (p != null) Pair(p, item) else null
        }.sortedByDescending { it.first.datetime }
    }

    val totalPurchasedQty = remember(productPurchaseItems) { productPurchaseItems.sumOf { it.quantity } }
    val totalProcurementCost = remember(productPurchaseItems) { productPurchaseItems.sumOf { it.subtotal } }
    val avgCostPrice = if (totalPurchasedQty > 0) totalProcurementCost / totalPurchasedQty else product.costPrice

    val lastRestockPair = productPurchasesMap.firstOrNull()
    val lastRestockedStr = if (lastRestockPair != null) {
        val date = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(lastRestockPair.first.datetime))
        "$date (${lastRestockPair.first.supplierName.ifBlank { "Direct Restock" }})"
    } else "None"

    val startOf30Days = remember { Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -30) }.timeInMillis }
    val startOfMonth = remember { Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis }

    val filteredList = remember(productPurchasesMap, searchQuery, selectedTimeFilter) {
        productPurchasesMap.filter { (p, item) ->
            val matchesSearch = searchQuery.isBlank() ||
                    p.id.contains(searchQuery, ignoreCase = true) ||
                    p.supplierName.contains(searchQuery, ignoreCase = true) ||
                    item.batchNumber.contains(searchQuery, ignoreCase = true)

            val matchesTime = when (selectedTimeFilter) {
                "Last 30 Days" -> p.datetime >= startOf30Days
                "This Month" -> p.datetime >= startOfMonth
                else -> true
            }

            matchesSearch && matchesTime
        }
    }

    var selectedPairForDetail by remember { mutableStateOf<Pair<Purchase, PurchaseItem>?>(null) }

    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(
                        if (tabletWidth) Modifier.heightIn(max = 740.dp)
                        else Modifier.fillMaxHeight(0.92f)
                    )
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background
            ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.bottomBarSelectedPill,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.ReceiptLong,
                                        contentDescription = null,
                                        tint = appColors.navyPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (product.nameBn.isNotBlank()) "${product.nameEn} (${product.nameBn})" else product.nameEn,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = "Purchase & Restock History",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = if (tabletWidth) Modifier.size(TABLET_MIN_TOUCH_TARGET) else Modifier
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { Spacer(modifier = Modifier.height(8.dp)) }

                    // Stats Card (Top)
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Total Purchased", fontSize = 11.sp, color = appColors.textSecondary)
                                        Text(
                                            text = "${if (totalPurchasedQty % 1.0 == 0.0) totalPurchasedQty.toInt().toString() else totalPurchasedQty.toString()} ${product.unitType}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.successGreen
                                        )
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Total Procurement Cost", fontSize = 11.sp, color = appColors.textSecondary)
                                        Text(
                                            text = "₹${"%.2f".format(totalProcurementCost)}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.dangerAccent
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("Avg. Cost Price", fontSize = 11.sp, color = appColors.textSecondary)
                                        Text(
                                            text = "₹${"%.2f".format(avgCostPrice)} / ${product.unitType}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.successGreen
                                        )
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Current Stock", fontSize = 11.sp, color = appColors.textSecondary)
                                        Text(
                                            text = "${if (product.currentStock % 1.0 == 0.0) product.currentStock.toInt().toString() else product.currentStock.toString()} ${product.unitType}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Last Restocked: $lastRestockedStr",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    }

                    // Time Filters
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf("All Time", "Last 30 Days", "This Month").forEach { filter ->
                                FilterChip(
                                    selected = selectedTimeFilter == filter,
                                    onClick = { selectedTimeFilter = filter },
                                    label = { Text(filter, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.primaryButtonBg,
                                        selectedLabelColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                        }
                    }

                    // Search Bar
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search by supplier, bill #...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = appColors.textSecondary) },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface,
                                focusedBorderColor = appColors.navyPrimary,
                                unfocusedBorderColor = appColors.cardBorder
                            ),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            singleLine = true
                        )
                    }

                    // Purchase History List
                    if (filteredList.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("No purchase/restock records found for this product", color = appColors.textSecondary, fontSize = 13.sp)
                            }
                        }
                    } else {
                        items(filteredList, key = { "${it.first.id}_${it.second.id}" }) { (purchase, item) ->
                            val isPaid = purchase.paymentMode.equals("CASH", ignoreCase = true) || purchase.dueAmount <= 0
                            val formattedDate = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(purchase.datetime))

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isPaid) appColors.lightGreenTint else appColors.lightRedTint
                                        ) {
                                            Text(
                                                text = if (isPaid) "Paid (${purchase.paymentMode})" else "Credit Bill",
                                                color = if (isPaid) appColors.successGreen else appColors.dangerAccent,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }

                                        Text(
                                            text = "Bill #${purchase.id.takeLast(6).uppercase()}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.navyPrimary
                                        )

                                        Text(
                                            text = formattedDate,
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Storefront, contentDescription = null, tint = appColors.navyPrimary, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = purchase.supplierName.ifBlank { "Direct Restock" },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = appColors.textPrimary
                                            )
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "₹${"%.2f".format(item.subtotal)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = appColors.dangerAccent
                                            )
                                            Text("Item Total", fontSize = 10.sp, color = appColors.textSecondary)
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Text(
                                        text = "Qty: ${if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString()} ${product.unitType} @ ₹${"%.2f".format(item.unitCost)}",
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.subtleSurface,
                                            modifier = Modifier.clickable {
                                                Toast.makeText(context, "No bill photo attached", Toast.LENGTH_SHORT).show()
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Outlined.CameraAlt, contentDescription = null, tint = appColors.textPrimary, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Bill Photo", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = appColors.textPrimary)
                                            }
                                        }

                                        Text(
                                            text = "Full Bill Details →",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.navyPrimary,
                                            modifier = Modifier.clickable {
                                                selectedPairForDetail = Pair(purchase, item)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }

                // Footer Buttons
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismissRequest,
                            modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                        ) {
                            Text("Close", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                        }

                        Button(
                            onClick = {
                                onDismissRequest()
                                onOpenStockIn()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D), contentColor = Color.White),
                            modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.South, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New Stock-IN / Buy", fontSize = adaptiveBodySize(13.sp), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            }
        }
    }

    if (selectedPairForDetail != null) {
        val (p, item) = selectedPairForDetail!!
        AlertDialog(
            onDismissRequest = { selectedPairForDetail = null },
            title = { Text("Bill Details #${p.id.takeLast(6).uppercase()}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Supplier: ${p.supplierName}", fontWeight = FontWeight.Bold)
                    Text("Product: ${product.nameEn}")
                    Text("Restocked Quantity: ${item.quantity} ${product.unitType}")
                    Text("Cost Rate: ₹${com.example.util.StockTransferEngine.formatUnitPrice(item.unitCost)}")
                    Text("Total Item Bill: ₹${com.example.utils.LedgerCalculator.formatMoney(item.subtotal)}", fontWeight = FontWeight.Bold, color = appColors.dangerAccent)
                    if (item.batchNumber.isNotBlank()) {
                        Text("Batch Number: ${item.batchNumber}")
                    }
                    if (item.expiryDate.isNotBlank()) {
                        Text("Expiry Date: ${item.expiryDate}")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { selectedPairForDetail = null },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.primaryButtonBg, contentColor = Color.White)
                ) {
                    Text("Close")
                }
            }
        )
    }
}
