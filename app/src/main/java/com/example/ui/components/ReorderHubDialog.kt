package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PhotoCompressor
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ReorderHubDialog(
    products: List<Product>,
    onRestockProduct: (product: Product, addedQty: Double) -> Unit,
    onCustomRestock: (product: Product, suggestedQty: Double) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    // Low & out of stock products
    val lowStockList = remember(products) {
        products.filter { it.currentStock <= it.lowStockThreshold }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilterTab by remember { mutableIntStateOf(0) } // 0 = All, 1 = Out of Stock, 2 = Low Stock
    var sortByUrgency by remember { mutableStateOf("Urgency") }

    // Selected product IDs for Purchase Order
    val selectedItemIds = remember { mutableStateListOf<String>() }

    // Map of productId -> order quantity
    val orderQuantities = remember { mutableStateMapOf<String, Double>() }

    // Initialize order quantities with suggested amounts
    LaunchedEffect(lowStockList) {
        lowStockList.forEach { p ->
            val suggested = ((p.lowStockThreshold * 2.0) - p.currentStock).coerceAtLeast(1.0)
            orderQuantities[p.id] = Math.round(suggested * 10.0) / 10.0
            if (!selectedItemIds.contains(p.id)) {
                selectedItemIds.add(p.id)
            }
        }
    }

    var showPoPreview by remember { mutableStateOf(false) }

    val filteredList = remember(lowStockList, searchQuery, selectedFilterTab, sortByUrgency) {
        lowStockList.filter { p ->
            val matchesSearch = searchQuery.isBlank() ||
                    p.nameEn.contains(searchQuery, ignoreCase = true) ||
                    p.nameBn.contains(searchQuery, ignoreCase = true) ||
                    p.barcode.contains(searchQuery, ignoreCase = true) ||
                    p.category.contains(searchQuery, ignoreCase = true)

            val matchesFilter = when (selectedFilterTab) {
                1 -> p.currentStock <= 0.0
                2 -> p.currentStock > 0.0 && p.currentStock <= p.lowStockThreshold
                else -> true
            }

            matchesSearch && matchesFilter
        }.sortedWith { p1, p2 ->
            when (sortByUrgency) {
                "Urgency" -> (p1.currentStock - p1.lowStockThreshold).compareTo(p2.currentStock - p2.lowStockThreshold)
                "Stock Low" -> p1.currentStock.compareTo(p2.currentStock)
                "Cost High" -> p2.costPrice.compareTo(p1.costPrice)
                "Name A-Z" -> p1.nameEn.compareTo(p2.nameEn)
                else -> 0
            }
        }
    }

    val outOfStockCount = remember(lowStockList) { lowStockList.count { it.currentStock <= 0.0 } }
    val lowStockCount = remember(lowStockList) { lowStockList.count { it.currentStock > 0.0 && it.currentStock <= it.lowStockThreshold } }

    val selectedProducts = lowStockList.filter { selectedItemIds.contains(it.id) }
    val selectedCost = selectedProducts.sumOf { p ->
        val qty = orderQuantities[p.id] ?: 1.0
        qty * p.costPrice
    }

    val totalAllCost = lowStockList.sumOf { p ->
        val qty = orderQuantities[p.id] ?: 1.0
        qty * p.costPrice
    }

    fun generatePoText(): String {
        val storeName = StorePreferences.getStoreName(context)
        val phone = StorePreferences.getPhone(context)
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())

        val sb = StringBuilder()
        sb.append("📦 *PURCHASE ORDER*\n")
        sb.append("🏬 *$storeName*\n")
        sb.append("📞 $phone | 📅 $dateStr\n")
        sb.append("==============================\n\n")

        val targetList = if (selectedProducts.isNotEmpty()) selectedProducts else lowStockList
        targetList.forEachIndexed { idx, p ->
            val qty = orderQuantities[p.id] ?: 1.0
            val estCost = qty * p.costPrice
            val name = if (p.nameBn.isNotBlank()) "${p.nameEn} (${p.nameBn})" else p.nameEn
            sb.append("${idx + 1}. *$name*\n")
            sb.append("   - Order Qty: *${if (qty % 1.0 == 0.0) qty.toInt().toString() else qty.toString()} ${p.unitType}*\n")
            if (p.costPrice > 0) {
                sb.append("   - Est. Rate: ₹${"%.2f".format(p.costPrice)} / ${p.unitType} (Total: ₹${"%.2f".format(estCost)})\n")
            }
            if (p.barcode.isNotBlank()) {
                sb.append("   - Barcode: ${p.barcode}\n")
            }
            sb.append("\n")
        }

        sb.append("==============================\n")
        sb.append("Total Items: ${targetList.size}\n")
        sb.append("Total Est. Cost: *₹${"%.2f".format(if (selectedProducts.isNotEmpty()) selectedCost else totalAllCost)}*\n")

        return sb.toString()
    }

    fun copyPoToClipboard() {
        val text = generatePoText()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Purchase Order", text)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, if (isBn) "পারচেজ অর্ডার কপি করা হয়েছে!" else "PO copied to clipboard!", Toast.LENGTH_SHORT).show()
    }

    fun sharePoToWhatsApp() {
        val text = generatePoText()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, "Share Purchase Order")
        context.startActivity(chooser)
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
                // Modal Header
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
                                color = appColors.lightRedTint,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Inbox,
                                        contentDescription = null,
                                        tint = appColors.dangerAccent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (isBn) "কম স্টক ও রি-অর্ডার হাব" else "Low Stock & Reorder Hub",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = "${lowStockList.size} items listed • $outOfStockCount out of stock",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = appColors.dangerAccent,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { /* Refresh */ },
                                modifier = if (tabletWidth) Modifier.size(48.dp) else Modifier
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = appColors.textSecondary)
                            }
                            IconButton(
                                onClick = onDismissRequest,
                                modifier = if (tabletWidth) Modifier.size(48.dp) else Modifier
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                            }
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

                    // Top Purchase Order Summary Box
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.lightRedTint),
                            border = androidx.compose.foundation.BorderStroke(1.dp, appColors.returnBorder)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column {
                                        Text(
                                            text = "Selected (${selectedProducts.size} items) Cost",
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary
                                        )
                                        Text(
                                            text = "₹${"%.2f".format(selectedCost)}",
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.dangerAccent
                                        )
                                        Text(
                                            text = "All Items: ₹${"%.2f".format(totalAllCost)}",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        // Copy PO Button
                                        OutlinedButton(
                                            onClick = { copyPoToClipboard() },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = appColors.cardSurface,
                                                contentColor = appColors.navyPrimary
                                            ),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                            modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Copy PO", fontSize = adaptiveBodySize(12.sp), fontWeight = FontWeight.Bold)
                                        }

                                        // WhatsApp PO Button
                                        Button(
                                            onClick = { sharePoToWhatsApp() },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF15803D),
                                                contentColor = Color.White
                                            ),
                                            modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("WhatsApp PO", fontSize = adaptiveBodySize(12.sp), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = appColors.returnBorder)
                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val isAllSelected = selectedItemIds.size == lowStockList.size && lowStockList.isNotEmpty()
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable {
                                            if (isAllSelected) {
                                                selectedItemIds.clear()
                                            } else {
                                                selectedItemIds.clear()
                                                selectedItemIds.addAll(lowStockList.map { it.id })
                                            }
                                        }
                                    ) {
                                        Checkbox(
                                            checked = isAllSelected,
                                            onCheckedChange = { checked ->
                                                if (checked) {
                                                    selectedItemIds.clear()
                                                    selectedItemIds.addAll(lowStockList.map { it.id })
                                                } else {
                                                    selectedItemIds.clear()
                                                }
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = appColors.primaryButtonBg,
                                                checkmarkColor = Color.White
                                            )
                                        )
                                        Text(
                                            text = if (isAllSelected) "Deselect All" else "Select All",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.navyPrimary
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { showPoPreview = true }
                                    ) {
                                        Icon(Icons.Default.Visibility, contentDescription = null, tint = appColors.navyPrimary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Preview Format", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                                    }
                                }
                            }
                        }
                    }

                    // Search Bar
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search by name, barcode or category...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = appColors.textMuted) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = null, tint = appColors.textMuted)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.elevatedSurface,
                                unfocusedContainerColor = appColors.elevatedSurface,
                                focusedBorderColor = appColors.primaryButtonBg,
                                unfocusedBorderColor = appColors.cardBorder
                            ),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            singleLine = true
                        )
                    }

                    // Filter Chips Row
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilterChip(
                                selected = selectedFilterTab == 0,
                                onClick = { selectedFilterTab = 0 },
                                label = { Text("All (${lowStockList.size})", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.lightGoldTint,
                                    selectedLabelColor = appColors.warningAccent
                                ),
                                shape = RoundedCornerShape(16.dp)
                            )
                            FilterChip(
                                selected = selectedFilterTab == 1,
                                onClick = { selectedFilterTab = 1 },
                                label = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(8.dp).background(appColors.dangerAccent, CircleShape))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Out of Stock ($outOfStockCount)", fontSize = 12.sp)
                                    }
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.lightRedTint,
                                    selectedLabelColor = appColors.dangerAccent
                                ),
                                shape = RoundedCornerShape(16.dp)
                            )
                            FilterChip(
                                selected = selectedFilterTab == 2,
                                onClick = { selectedFilterTab = 2 },
                                label = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(8.dp).background(appColors.warningAccent, CircleShape))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Low Stock ($lowStockCount)", fontSize = 12.sp)
                                    }
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.lightGoldTint,
                                    selectedLabelColor = appColors.warningAccent
                                ),
                                shape = RoundedCornerShape(16.dp)
                            )
                        }
                    }

                    // Selection info & sort
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedItemIds.size} of ${lowStockList.size} selected",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Sort: ", fontSize = 12.sp, color = appColors.textSecondary)
                                Text(
                                    text = sortByUrgency,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.navyPrimary,
                                    modifier = Modifier.clickable {
                                        sortByUrgency = when (sortByUrgency) {
                                            "Urgency" -> "Stock Low"
                                            "Stock Low" -> "Cost High"
                                            "Cost High" -> "Name A-Z"
                                            else -> "Urgency"
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Item cards list
                    items(filteredList, key = { it.id }) { product ->
                        val isChecked = selectedItemIds.contains(product.id)
                        val currentOrderQty = orderQuantities[product.id] ?: 1.0
                        val estProductCost = currentOrderQty * product.costPrice
                        val isOutOfStock = product.currentStock <= 0.0

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isOutOfStock) appColors.returnBorder else appColors.warningAccent.copy(alpha = 0.45f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                // Top row: Checkbox, Image, Title, Badge
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            if (checked) selectedItemIds.add(product.id)
                                            else selectedItemIds.remove(product.id)
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = appColors.primaryButtonBg,
                                            checkmarkColor = Color.White
                                        )
                                    )

                                    Spacer(modifier = Modifier.width(4.dp))

                                    // Thumbnail
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = appColors.elevatedSurface,
                                        modifier = Modifier.size(54.dp)
                                    ) {
                                        if (product.imageUri.isNotBlank()) {
                                            val bitmap = remember(product.imageUri) {
                                                if (product.imageUri.startsWith("data:image")) PhotoCompressor.base64ToBitmap(product.imageUri) else null
                                            }
                                            if (bitmap != null) {
                                                Image(
                                                    bitmap = bitmap.asImageBitmap(),
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                AsyncImage(
                                                    model = product.imageUri,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        } else {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                                Icon(Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted)
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (product.nameBn.isNotBlank()) "${product.nameEn} (${product.nameBn})" else product.nameEn,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = appColors.textPrimary
                                        )
                                        Text(
                                            text = "${product.category} • Unit: ${product.unitType}",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    // Out of Stock / Low Stock Badge
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isOutOfStock) Color(0xFFDC2626) else Color(0xFFEA580C)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                text = if (isOutOfStock) "OUT OF STOCK" else "LOW STOCK",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Details Bar
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = appColors.elevatedSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Current: ${if (product.currentStock % 1.0 == 0.0) product.currentStock.toInt().toString() else product.currentStock.toString()} ${product.unitType}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isOutOfStock) appColors.dangerAccent else appColors.warningAccent
                                            )
                                            Text(
                                                text = "Threshold: ${product.lowStockThreshold} ${product.unitType}",
                                                fontSize = 10.sp,
                                                color = appColors.textSecondary
                                            )
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "Cost: ₹${"%.2f".format(product.costPrice)} / ${product.unitType}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textPrimary
                                            )
                                            Text(
                                                text = "Sell: ₹${"%.2f".format(product.sellingPrice)}",
                                                fontSize = 10.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Order Quantity row with Stepper & Quick chips
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Order Quantity:", fontSize = 11.sp, color = appColors.textSecondary)
                                        Text(
                                            text = "Est: ₹${"%.2f".format(estProductCost)}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.successGreen
                                        )
                                    }

                                    // Stepper
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.elevatedSurface,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clickable {
                                                    val newQty = (currentOrderQty - 1.0).coerceAtLeast(0.5)
                                                    orderQuantities[product.id] = Math.round(newQty * 10.0) / 10.0
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = appColors.textPrimary, modifier = Modifier.size(16.dp))
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.subtleSurface,
                                            border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        ) {
                                            Text(
                                                text = "${if (currentOrderQty % 1.0 == 0.0) currentOrderQty.toInt().toString() else currentOrderQty.toString()} ${product.unitType}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textPrimary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.elevatedSurface,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clickable {
                                                    val newQty = currentOrderQty + 1.0
                                                    orderQuantities[product.id] = Math.round(newQty * 10.0) / 10.0
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Add, contentDescription = "Increase", tint = appColors.textPrimary, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Quick chips row (+5, +10, Suggested)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = appColors.elevatedSurface,
                                        modifier = Modifier.clickable {
                                            orderQuantities[product.id] = currentOrderQty + 5.0
                                        }
                                    ) {
                                        Text("+5", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = appColors.elevatedSurface,
                                        modifier = Modifier.clickable {
                                            orderQuantities[product.id] = currentOrderQty + 10.0
                                        }
                                    ) {
                                        Text("+10", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = appColors.lightGreenTint,
                                        modifier = Modifier.clickable {
                                            val sug = ((product.lowStockThreshold * 2.0) - product.currentStock).coerceAtLeast(1.0)
                                            orderQuantities[product.id] = Math.round(sug * 10.0) / 10.0
                                        }
                                    ) {
                                        Text("Suggested", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.successGreen, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Action Buttons: Quick Restock & Custom
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            onRestockProduct(product, currentOrderQty)
                                            Toast.makeText(context, "Restocked ${product.nameEn} +$currentOrderQty ${product.unitType}!", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = appColors.primaryButtonBg,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1.3f)
                                            .then(if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier),
                                        contentPadding = PaddingValues(vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Quick Restock (+${if (currentOrderQty % 1.0 == 0.0) currentOrderQty.toInt().toString() else currentOrderQty.toString()})",
                                            fontSize = if (tabletWidth) 13.sp else 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onCustomRestock(product, currentOrderQty)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier),
                                        contentPadding = PaddingValues(vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Custom...", fontSize = if (tabletWidth) 13.sp else 11.sp, fontWeight = FontWeight.Bold)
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
                                .then(if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary)
                        ) {
                            Text("Close", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            }
        }
    }

    // PO Preview Dialog
    if (showPoPreview) {
        AlertDialog(
            onDismissRequest = { showPoPreview = false },
            containerColor = appColors.cardSurface,
            title = { Text("Purchase Order Format Preview", color = appColors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = generatePoText(),
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().height(300.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        copyPoToClipboard()
                        showPoPreview = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.primaryButtonBg,
                        contentColor = Color.White
                    )
                ) {
                    Text("Copy PO")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPoPreview = false }) {
                    Text("Close")
                }
            }
        )
    }
}
