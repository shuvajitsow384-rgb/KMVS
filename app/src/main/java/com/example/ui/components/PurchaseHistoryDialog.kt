package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillPhotoHelper
import com.example.util.SupplierPaymentModeHelper
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun PurchaseHistoryDialog(
    purchases: List<Purchase>,
    allPurchaseItems: List<PurchaseItem>,
    onEditPurchase: (Purchase, List<PurchaseItem>) -> Unit = { _, _ -> },
    onDeletePurchase: (String) -> Unit = {},
    onDismissRequest: () -> Unit
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var searchQuery by remember { mutableStateOf("") }
    var selectedTimeFilter by remember { mutableStateOf("All Time") } // "All Time", "Today", "This Week", "This Month"
    var selectedSupplierFilter by remember { mutableStateOf("All Suppliers") }

    var selectedPurchaseForDetails by remember { mutableStateOf<Purchase?>(null) }
    var purchasePendingDelete by remember { mutableStateOf<Purchase?>(null) }
    var fullScreenPhotoState by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }

    val suppliersList = remember(purchases) {
        listOf("All Suppliers") + purchases.map { it.supplierName }.filter { it.isNotBlank() }.distinct()
    }

    val now = System.currentTimeMillis()
    val startOfToday = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val startOfWeek = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val startOfMonth = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val filteredPurchases = remember(purchases, allPurchaseItems, searchQuery, selectedTimeFilter, selectedSupplierFilter) {
        purchases.filter { p ->
            val itemsForP = allPurchaseItems.filter { it.purchaseId == p.id }
            val itemNamesMatch = itemsForP.any { it.productName.contains(searchQuery, ignoreCase = true) }

            val matchesSearch = searchQuery.isBlank() ||
                    p.id.contains(searchQuery, ignoreCase = true) ||
                    p.supplierName.contains(searchQuery, ignoreCase = true) ||
                    p.notes.contains(searchQuery, ignoreCase = true) ||
                    itemNamesMatch

            val matchesTime = when (selectedTimeFilter) {
                "Today" -> p.datetime >= startOfToday
                "This Week" -> p.datetime >= startOfWeek
                "This Month" -> p.datetime >= startOfMonth
                else -> true
            }

            val matchesSupplier = selectedSupplierFilter == "All Suppliers" || p.supplierName.equals(selectedSupplierFilter, ignoreCase = true)

            matchesSearch && matchesTime && matchesSupplier
        }.sortedByDescending { it.datetime }
    }

    val totalBillValue = remember(filteredPurchases) {
        filteredPurchases.sumOf { it.totalAmount }
    }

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
                    color = MaterialTheme.appColors.cardSurface,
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
                                color = MaterialTheme.appColors.lightGreenTint,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.ReceiptLong,
                                        contentDescription = null,
                                        tint = appColors.successGreen,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = if (isBn) "ক্রয় খাতা ও ইনভয়েস ইতিহাস" else "Purchase History & Invoices",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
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

                    // Metrics Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.lightGreenTint),
                            border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Total Purchases", fontSize = 12.sp, color = appColors.textSecondary)
                                    Text(
                                        text = "${filteredPurchases.size} Bills",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.successGreen
                                    )
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Total Bill Value", fontSize = 12.sp, color = appColors.textSecondary)
                                    Text(
                                        text = "₹${"%.2f".format(totalBillValue)}",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                        }
                    }

                    // Search Bar
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search by item, supplier, invoice #...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = appColors.textSecondary) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = null, tint = appColors.textSecondary)
                                    }
                                }
                            },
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

                    // Time Filters
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf("All Time", "Today", "This Week", "This Month").forEach { tFilter ->
                                FilterChip(
                                    selected = selectedTimeFilter == tFilter,
                                    onClick = { selectedTimeFilter = tFilter },
                                    label = { Text(tFilter, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.primaryButtonBg,
                                        selectedLabelColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                )
                            }
                        }
                    }

                    // Supplier Filters
                    if (suppliersList.size > 1) {
                        item {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(suppliersList) { supplier ->
                                    FilterChip(
                                        selected = selectedSupplierFilter == supplier,
                                        onClick = { selectedSupplierFilter = supplier },
                                        label = { Text(supplier, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.lightGoldTint,
                                            selectedLabelColor = appColors.warningAccent
                                        ),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bills List
                    if (filteredPurchases.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBn) "কোনো ক্রয়ের ইতিহাস পাওয়া যায়নি" else "No purchase invoices recorded yet",
                                    color = Color.Gray,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else {
                        items(filteredPurchases, key = { it.id }) { purchase ->
                            val itemsForThisPurchase = allPurchaseItems.filter { it.purchaseId == purchase.id }
                            val itemsSummary = itemsForThisPurchase.joinToString(", ") { "${it.productName} (${it.quantity})" }
                            val purchasePhotos = remember(purchase.billPhotosJson) {
                                BillPhotoHelper.decodePhotosFromJson(purchase.billPhotosJson)
                            }
                            val isCredit = purchase.dueAmount > 0 || purchase.paymentMode.equals("CREDIT", ignoreCase = true)
                            val formattedDate = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(purchase.datetime))

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    // Top Line: Bill #, Badge, Photo Chip, Amount
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "Bill #${purchase.id.takeLast(6).uppercase()}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isCredit) appColors.lightRedTint else appColors.lightGreenTint
                                            ) {
                                                Text(
                                                    text = if (isCredit) "CREDIT" else "PAID",
                                                    color = if (isCredit) appColors.dangerAccent else appColors.successGreen,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (purchasePhotos.isNotEmpty()) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = appColors.infoTint,
                                                    modifier = Modifier.clickable {
                                                        fullScreenPhotoState = purchasePhotos to 0
                                                    }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.PhotoLibrary,
                                                            contentDescription = null,
                                                            tint = appColors.infoAccent,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = "${purchasePhotos.size}",
                                                            color = appColors.infoAccent,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "₹${"%.2f".format(purchase.totalAmount)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp,
                                                color = appColors.dangerAccent
                                            )
                                            Text(
                                                text = "${itemsForThisPurchase.size} Items",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    // Supplier & Date
                                    Text(
                                        text = purchase.supplierName.ifBlank { "Unassigned Supplier" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = appColors.textPrimary
                                    )
                                    Text(
                                        text = formattedDate,
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )

                                    if (itemsSummary.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        HorizontalDivider(color = appColors.divider)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = itemsSummary,
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary,
                                            maxLines = 2
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    // Action buttons row
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = { onEditPurchase(purchase, itemsForThisPurchase) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("purchase_history_edit_btn_${purchase.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = if (isBn) "বিল সম্পাদনা" else "Edit Bill",
                                                tint = appColors.navyPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (isBn) "সম্পাদনা" else "Edit",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.navyPrimary
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(16.dp))

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable {
                                                selectedPurchaseForDetails = purchase
                                            }
                                        ) {
                                            Text("View Bill Details →", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }

                // Modal Footer
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 4.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Close", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            }
        }
    }

    // Invoice Detail Modal
    if (selectedPurchaseForDetails != null) {
        val p = selectedPurchaseForDetails!!
        val itemsForP = allPurchaseItems.filter { it.purchaseId == p.id }
        val detailPhotos = remember(p.billPhotosJson) {
            BillPhotoHelper.decodePhotosFromJson(p.billPhotosJson)
        }

        AlertDialog(
            onDismissRequest = { selectedPurchaseForDetails = null },
            title = { Text("Purchase Bill #${p.id.takeLast(6).uppercase()}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Supplier: ${p.supplierName.ifBlank { "N/A" }}", fontWeight = FontWeight.Bold)
                    Text("Date: ${SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(p.datetime))}")
                    val formattedPaymentMode = SupplierPaymentModeHelper.formatPurchasePaymentSummary(
                        paymentMode = p.paymentMode,
                        paidVia = p.paidVia,
                        amountPaid = p.amountPaid,
                        dueAmount = p.dueAmount,
                        isBn = isBn
                    )
                    Text(if (isBn) "পেমেন্ট মাধ্যম: $formattedPaymentMode" else "Payment Mode: $formattedPaymentMode")
                    if (p.notes.isNotBlank()) {
                        Text("Invoice / Note: ${p.notes}", fontSize = 12.sp, color = appColors.textSecondary)
                    }
                    if (p.dueAmount > 0) {
                        Text("Due Amount: ₹${"%.2f".format(p.dueAmount)}", color = appColors.dangerAccent, fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider()
                    Text("Items Purchased:", fontWeight = FontWeight.Bold, fontSize = 13.sp)

                    itemsForP.forEach { item ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${item.productName} x${item.quantity}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text("₹${"%.2f".format(item.subtotal)}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            val extraMeta = listOfNotNull(
                                item.batchNumber.takeIf { it.isNotBlank() }?.let { "Batch: $it" },
                                item.expiryDate.takeIf { it.isNotBlank() }?.let { "Exp: $it" }
                            )
                            if (extraMeta.isNotEmpty()) {
                                Text(
                                    text = extraMeta.joinToString(" • "),
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    }

                    if (detailPhotos.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = if (isBn) {
                                "বিলের ছবি (${detailPhotos.size}) — বড় করতে ট্যাপ করুন:"
                            } else {
                                "Bill Photos (${detailPhotos.size}) — tap to zoom:"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = appColors.textPrimary
                        )
                        BillPhotoThumbnailStrip(
                            photos = detailPhotos,
                            isBn = isBn,
                            thumbnailSize = 76.dp,
                            onPhotoClick = { idx ->
                                fullScreenPhotoState = detailPhotos to idx
                            }
                        )
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total Amount:", fontWeight = FontWeight.Bold)
                        Text("₹${"%.2f".format(p.totalAmount)}", fontWeight = FontWeight.Bold, color = appColors.dangerAccent)
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            selectedPurchaseForDetails = null
                            onEditPurchase(p, itemsForP)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("purchase_history_detail_edit_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isBn) "সম্পাদনা" else "Edit Bill")
                    }
                    Button(
                        onClick = { selectedPurchaseForDetails = null },
                        colors = ButtonDefaults.buttonColors(containerColor = appColors.primaryButtonBg, contentColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বন্ধ করুন" else "Close")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { purchasePendingDelete = p },
                    colors = ButtonDefaults.textButtonColors(contentColor = appColors.dangerAccent),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("purchase_history_delete_bill_btn")
                ) {
                    Text(if (isBn) "মুছুন" else "Delete Bill")
                }
            }
        )
    }

    if (purchasePendingDelete != null) {
        val target = purchasePendingDelete!!
        val billLabel = "#${target.id.takeLast(6).uppercase()}"
        val supplierLabel = target.supplierName.ifBlank { if (isBn) "সরবরাহকারী" else "Supplier" }
        val amountLabel = "₹${"%.2f".format(target.totalAmount)}"
        AlertDialog(
            onDismissRequest = { purchasePendingDelete = null },
            modifier = Modifier.testTag("confirm_delete_purchase_history_dialog"),
            icon = {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = "Delete Purchase Bill? / ক্রয় বিল মুছবেন?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Bill $billLabel ($supplierLabel, $amountLabel) will be permanently deleted. This cannot be undone.",
                        fontSize = 13.5.sp,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = "বিল $billLabel ($supplierLabel, $amountLabel) স্থায়ীভাবে মুছে ফেলা হবে। এটি পূর্বাবস্থায় ফেরানো যাবে না।",
                        fontSize = 12.5.sp,
                        color = appColors.textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePurchase(target.id)
                        purchasePendingDelete = null
                        selectedPurchaseForDetails = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_delete_purchase_history_button")
                ) {
                    Text("Delete / মুছুন", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { purchasePendingDelete = null }) {
                    Text("Cancel / বাতিল")
                }
            }
        )
    }

    fullScreenPhotoState?.let { (photos, startIndex) ->
        BillPhotoViewerDialog(
            photos = photos,
            initialIndex = startIndex,
            isBn = isBn,
            onDismiss = { fullScreenPhotoState = null }
        )
    }
}
