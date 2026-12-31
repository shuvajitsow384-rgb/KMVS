package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.sync.SyncStatus
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.LowStockAlertPolicy
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReorderHubDialog(
    products: List<Product>,
    onRestockProduct: (product: Product, addedQty: Double) -> Unit,
    onCustomRestock: (product: Product, suggestedQty: Double) -> Unit,
    onDismissAlerts: (productIds: List<String>) -> Unit = {},
    onRestoreAlerts: (productIds: List<String>) -> Unit = {},
    onDismissAlertsWithFeedback: ((productIds: List<String>, onOutcome: (syncedToCloud: Boolean, statusMessage: String?) -> Unit) -> Unit)? = null,
    onRestoreAlertsWithFeedback: ((productIds: List<String>, onOutcome: (syncedToCloud: Boolean, statusMessage: String?) -> Unit) -> Unit)? = null,
    syncStatus: SyncStatus? = null,
    pendingSyncCount: Int = 0,
    lastSyncTimestamp: Long? = null,
    lastSyncError: String? = null,
    onSyncNow: (() -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val buckets = remember(products) {
        LowStockAlertPolicy.partitionForReorderHub(products)
    }
    val lowStockList = buckets.activeAll
    val dismissedList = buckets.dismissed
    val outOfStockCount = buckets.activeOutOfStock.size
    val lowStockCount = buckets.activeLowStock.size

    var searchQuery by remember { mutableStateOf("") }
    // 0 = All, 1 = Out of Stock, 2 = Low Stock, 3 = Dismissed
    var selectedFilterTab by remember { mutableIntStateOf(0) }
    var sortByUrgency by remember { mutableStateOf("Urgency") }

    // Selected product IDs for Purchase Order (never contains dismissed products)
    val selectedItemIds = remember { mutableStateListOf<String>() }
    val knownActiveIds = remember { mutableStateListOf<String>() }

    // Map of productId -> order quantity
    val orderQuantities = remember { mutableStateMapOf<String, Double>() }

    // Keep selection & order quantities aligned with active non-dismissed products
    LaunchedEffect(lowStockList) {
        val activeIds = lowStockList.mapTo(HashSet()) { it.id }
        selectedItemIds.removeAll { it !in activeIds }
        knownActiveIds.removeAll { it !in activeIds }
        lowStockList.forEach { p ->
            if (!orderQuantities.containsKey(p.id)) {
                orderQuantities[p.id] = LowStockAlertPolicy.computeSuggestedOrderQty(p)
            }
            if (p.id !in knownActiveIds) {
                knownActiveIds.add(p.id)
                if (p.id !in selectedItemIds) {
                    selectedItemIds.add(p.id)
                }
            }
        }
    }

    var showPoPreview by remember { mutableStateOf(false) }
    var pendingConfirmDismissIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingConfirmDismissSingleName by remember { mutableStateOf<String?>(null) }

    val activeSourceList = when (selectedFilterTab) {
        1 -> buckets.activeOutOfStock
        2 -> buckets.activeLowStock
        3 -> dismissedList
        else -> lowStockList
    }

    val filteredList = remember(activeSourceList, searchQuery, sortByUrgency) {
        activeSourceList.filter { p ->
            searchQuery.isBlank() ||
                p.nameEn.contains(searchQuery, ignoreCase = true) ||
                p.nameBn.contains(searchQuery, ignoreCase = true) ||
                p.barcode.contains(searchQuery, ignoreCase = true) ||
                p.category.contains(searchQuery, ignoreCase = true)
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

    val selectedProducts = remember(lowStockList, selectedItemIds.toList()) {
        val selectedSet = selectedItemIds.toSet()
        lowStockList.filter { it.id in selectedSet }
    }
    val selectedCost = remember(selectedProducts, orderQuantities.toMap()) {
        LowStockAlertPolicy.computeEstimatedOrderCost(selectedProducts, orderQuantities)
    }
    val totalAllCost = remember(lowStockList, orderQuantities.toMap()) {
        LowStockAlertPolicy.computeEstimatedOrderCost(lowStockList, orderQuantities)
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

        val targetList = LowStockAlertPolicy.resolvePoTargetProducts(lowStockList, selectedItemIds)
        targetList.forEachIndexed { idx, p ->
            val qty = orderQuantities[p.id] ?: LowStockAlertPolicy.computeSuggestedOrderQty(p)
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

        val totalCost = LowStockAlertPolicy.computeEstimatedOrderCost(targetList, orderQuantities)
        sb.append("==============================\n")
        sb.append("Total Items: ${targetList.size}\n")
        sb.append("Total Est. Cost: *₹${"%.2f".format(totalCost)}*\n")

        return sb.toString()
    }

    fun copyPoToClipboard() {
        if (lowStockList.isEmpty()) {
            Toast.makeText(
                context,
                if (isBn) "অর্ডার করার মতো কোনো সক্রিয় কম স্টক পণ্য নেই" else "No active low-stock items for PO",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val text = generatePoText()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Purchase Order", text)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, if (isBn) "পারচেজ অর্ডার কপি করা হয়েছে!" else "PO copied to clipboard!", Toast.LENGTH_SHORT).show()
    }

    fun sharePoToWhatsApp() {
        if (lowStockList.isEmpty()) {
            Toast.makeText(
                context,
                if (isBn) "শেয়ার করার মতো কোনো সক্রিয় কম স্টক পণ্য নেই" else "No active low-stock items for PO",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val text = generatePoText()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, "Share Purchase Order")
        context.startActivity(chooser)
    }

    fun showDismissSnackbar(targetIds: List<String>, singleLabel: String?, syncedToCloud: Boolean, statusMessage: String?) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val baseMsg = if (targetIds.size == 1) {
                val label = singleLabel?.ifBlank { null } ?: if (isBn) "পণ্য" else "item"
                if (isBn) "\"$label\"-এর কম স্টক সতর্কতা লুকানো হয়েছে" else "Dismissed alert for \"$label\""
            } else {
                if (isBn) "${targetIds.size}টি পণ্যের কম স্টক সতর্কতা লুকানো হয়েছে" else "Dismissed ${targetIds.size} low-stock alerts"
            }
            val message = if (syncedToCloud) {
                baseMsg
            } else {
                val reason = statusMessage?.takeIf { it.isNotBlank() } ?: if (isBn) "অফলাইন" else "offline"
                if (isBn) "$baseMsg (লোকালে সংরক্ষিত: $reason • অনলাইন হলে সিঙ্ক চাপুন)" else "$baseMsg • saved locally ($reason)"
            }
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = if (isBn) "পূর্বাবস্থায় ফেরান" else "Undo",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (onRestoreAlertsWithFeedback != null) {
                    onRestoreAlertsWithFeedback(targetIds) { restoredCloud, restoreMsg ->
                        if (!restoredCloud) {
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(
                                    message = if (isBn) {
                                        "লোকালে পুনরুদ্ধার হয়েছে • অনলাইন হলে সিঙ্ক চাপুন"
                                    } else {
                                        "Restored locally (${restoreMsg ?: "offline"}) • tap Sync when online"
                                    },
                                    duration = SnackbarDuration.Short
                                )
                            }
                        }
                    }
                } else {
                    onRestoreAlerts(targetIds)
                }
            }
        }
    }

    fun triggerDismissWithUndo(targetIds: List<String>, singleLabel: String?) {
        if (targetIds.isEmpty()) return
        selectedItemIds.removeAll(targetIds.toSet())
        if (onDismissAlertsWithFeedback != null) {
            onDismissAlertsWithFeedback(targetIds) { syncedToCloud, statusMessage ->
                showDismissSnackbar(targetIds, singleLabel, syncedToCloud, statusMessage)
            }
        } else {
            onDismissAlerts(targetIds)
            showDismissSnackbar(targetIds, singleLabel, syncedToCloud = true, statusMessage = null)
        }
    }

    fun triggerRestore(targetIds: List<String>) {
        if (targetIds.isEmpty()) return
        if (onRestoreAlertsWithFeedback != null) {
            onRestoreAlertsWithFeedback(targetIds) { syncedToCloud, statusMessage ->
                if (!syncedToCloud) {
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            message = if (isBn) {
                                "লোকালে পুনরুদ্ধার হয়েছে • অনলাইন হলে সিঙ্ক চাপুন"
                            } else {
                                "Restored locally (${statusMessage ?: "offline"}) • tap Sync when online"
                            },
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            }
        } else {
            onRestoreAlerts(targetIds)
        }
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
                        if (tabletWidth) Modifier.heightIn(max = 760.dp)
                        else Modifier.fillMaxHeight(0.92f)
                    )
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Modal Header
                        Surface(
                            color = appColors.cardSurface,
                            shadowElevation = 1.dp
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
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
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val dismissedSuffix = if (dismissedList.isNotEmpty()) {
                                                if (isBn) " • ${dismissedList.size}টি লুকানো" else " • ${dismissedList.size} dismissed"
                                            } else ""
                                            Text(
                                                text = if (isBn) {
                                                    "${lowStockList.size}টি সক্রিয় • $outOfStockCount স্টক শেষ$dismissedSuffix"
                                                } else {
                                                    "${lowStockList.size} active • $outOfStockCount out of stock$dismissedSuffix"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (lowStockList.isNotEmpty()) appColors.dangerAccent else appColors.textSecondary,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = onDismissRequest,
                                            modifier = Modifier.testTag("reorder_hub_close_button")
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                                        }
                                    }
                                }

                                if (syncStatus != null) {
                                    ReorderHubSyncStatusStrip(
                                        status = syncStatus,
                                        pendingSyncCount = pendingSyncCount,
                                        lastSyncTimestamp = lastSyncTimestamp,
                                        lastSyncError = lastSyncError,
                                        isBn = isBn,
                                        onSyncNow = onSyncNow
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 14.dp)
                                .testTag("reorder_hub_list"),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item { Spacer(modifier = Modifier.height(6.dp)) }

                            // Top Purchase Order Summary Box (active non-dismissed products only)
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.lightRedTint),
                                    border = BorderStroke(1.dp, appColors.returnBorder)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Column {
                                                Text(
                                                    text = if (isBn) "নির্বাচিত (${selectedProducts.size}টি) খরচ" else "Selected (${selectedProducts.size} items) Cost",
                                                    fontSize = 12.sp,
                                                    color = appColors.textSecondary
                                                )
                                                Text(
                                                    text = "₹${"%.2f".format(selectedCost)}",
                                                    fontSize = 22.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.dangerAccent,
                                                    modifier = Modifier.testTag("reorder_selected_cost_text")
                                                )
                                                Text(
                                                    text = if (isBn) "সব সক্রিয়: ₹${"%.2f".format(totalAllCost)}" else "All Active: ₹${"%.2f".format(totalAllCost)}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedButton(
                                                    onClick = { copyPoToClipboard() },
                                                    enabled = lowStockList.isNotEmpty(),
                                                    shape = RoundedCornerShape(10.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(
                                                        containerColor = appColors.cardSurface,
                                                        contentColor = appColors.navyPrimary
                                                    ),
                                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("reorder_copy_po_button"),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Copy PO", fontSize = adaptiveBodySize(12.sp), fontWeight = FontWeight.Bold)
                                                }

                                                Button(
                                                    onClick = { sharePoToWhatsApp() },
                                                    enabled = lowStockList.isNotEmpty(),
                                                    shape = RoundedCornerShape(10.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = Color(0xFF15803D),
                                                        contentColor = Color.White
                                                    ),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("reorder_whatsapp_po_button"),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("WhatsApp PO", fontSize = adaptiveBodySize(12.sp), fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))
                                        HorizontalDivider(color = appColors.returnBorder)
                                        Spacer(modifier = Modifier.height(6.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val isAllSelected = selectedItemIds.size == lowStockList.size && lowStockList.isNotEmpty()
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clickable(enabled = lowStockList.isNotEmpty()) {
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
                                                    enabled = lowStockList.isNotEmpty(),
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
                                                    text = if (isAllSelected) {
                                                        if (isBn) "সব আনসিলেক্ট" else "Deselect All"
                                                    } else {
                                                        if (isBn) "সব সিলেক্ট" else "Select All"
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = appColors.navyPrimary
                                                )
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clickable(enabled = lowStockList.isNotEmpty()) { showPoPreview = true }
                                                    .padding(horizontal = 6.dp)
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
                                                Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = appColors.textMuted)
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    singleLine = true
                                )
                            }

                            // Filter Chips FlowRow (wraps cleanly across phone and tablet)
                            item {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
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
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("reorder_chip_all")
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
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("reorder_chip_out")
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
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("reorder_chip_low")
                                    )
                                    FilterChip(
                                        selected = selectedFilterTab == 3,
                                        onClick = { selectedFilterTab = 3 },
                                        label = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Outlined.NotificationsOff,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBn) "লুকানো (${dismissedList.size})" else "Dismissed (${dismissedList.size})",
                                                    fontSize = 12.sp
                                                )
                                            }
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.elevatedSurface,
                                            selectedLabelColor = appColors.navyPrimary
                                        ),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("reorder_chip_dismissed")
                                    )
                                }
                            }

                            // Selection info, Bulk Dismiss Selected & Sort
                            item {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (selectedFilterTab == 3) {
                                                if (isBn) "${filteredList.size}টি সতর্কতা লুকানো" else "${filteredList.size} alerts dismissed"
                                            } else {
                                                if (isBn) "${lowStockList.size}টির মধ্যে ${selectedItemIds.size}টি নির্বাচিত" else "${selectedItemIds.size} of ${lowStockList.size} selected"
                                            },
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary
                                        )

                                        if (selectedFilterTab != 3 && selectedItemIds.isNotEmpty()) {
                                            val activeSelectedSnapshot = selectedProducts.map { it.id }
                                            if (activeSelectedSnapshot.isNotEmpty()) {
                                                OutlinedButton(
                                                    onClick = {
                                                        pendingConfirmDismissSingleName = if (activeSelectedSnapshot.size == 1) {
                                                            val p = selectedProducts.firstOrNull()
                                                            p?.let { if (isBn && it.nameBn.isNotBlank()) it.nameBn else it.nameEn.ifBlank { it.nameBn } }
                                                        } else null
                                                        pendingConfirmDismissIds = activeSelectedSnapshot
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                                    colors = ButtonDefaults.outlinedButtonColors(
                                                        containerColor = appColors.cardSurface,
                                                        contentColor = appColors.navyPrimary
                                                    ),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("reorder_dismiss_selected_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.NotificationsOff,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = if (isBn) {
                                                            "নির্বাচিত লুকান (${activeSelectedSnapshot.size})"
                                                        } else {
                                                            "Dismiss Selected (${activeSelectedSnapshot.size})"
                                                        },
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable {
                                                sortByUrgency = when (sortByUrgency) {
                                                    "Urgency" -> "Stock Low"
                                                    "Stock Low" -> "Cost High"
                                                    "Cost High" -> "Name A-Z"
                                                    else -> "Urgency"
                                                }
                                            }
                                            .padding(horizontal = 4.dp)
                                    ) {
                                        Text("Sort: ", fontSize = 12.sp, color = appColors.textSecondary)
                                        Text(
                                            text = sortByUrgency,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.navyPrimary
                                        )
                                    }
                                }
                            }

                            // Empty State
                            if (filteredList.isEmpty()) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(24.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (selectedFilterTab == 3) Icons.Outlined.NotificationsOff else Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = if (selectedFilterTab == 3) appColors.textMuted else appColors.successGreen,
                                                modifier = Modifier.size(34.dp)
                                            )
                                            Text(
                                                text = when (selectedFilterTab) {
                                                    3 -> if (isBn) "কোনো লুকানো সতর্কতা নেই" else "No dismissed low-stock alerts"
                                                    else -> if (isBn) "কোনো কম স্টক পণ্য নেই" else "No matching active low-stock items"
                                                },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary
                                            )
                                            Text(
                                                text = when (selectedFilterTab) {
                                                    3 -> if (isBn) "সক্রিয় তালিকার কোনো কার্ড থেকে Dismiss চাপলে এখানে দেখা যাবে।" else "Items muted with Dismiss appear here so you can restore them anytime."
                                                    else -> if (isBn) "সব পণ্যের পর্যাপ্ত মজুদ রয়েছে অথবা তাদের সতর্কতা লুকানো আছে।" else "All matching products are stocked up or muted under Dismissed."
                                                },
                                                fontSize = 12.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            // Item cards list
                            items(filteredList, key = { it.id }) { product ->
                                val isDismissedTab = selectedFilterTab == 3 || product.lowStockDismissed
                                if (isDismissedTab) {
                                    DismissedReorderCard(
                                        product = product,
                                        isBn = isBn,
                                        tabletWidth = tabletWidth,
                                        onRestore = {
                                            triggerRestore(listOf(product.id))
                                        }
                                    )
                                } else {
                                    val isChecked = selectedItemIds.contains(product.id)
                                    val currentOrderQty = orderQuantities[product.id] ?: 1.0
                                    val estProductCost = currentOrderQty * product.costPrice
                                    val isOutOfStock = product.currentStock <= 0.0
                                    val singleLabel = if (isBn && product.nameBn.isNotBlank()) product.nameBn else product.nameEn.ifBlank { product.nameBn }

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("reorder_card_${product.id}"),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                        border = BorderStroke(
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
                                                        if (checked) {
                                                            if (!selectedItemIds.contains(product.id)) {
                                                                selectedItemIds.add(product.id)
                                                            }
                                                        } else {
                                                            selectedItemIds.remove(product.id)
                                                        }
                                                    },
                                                    colors = CheckboxDefaults.colors(
                                                        checkedColor = appColors.primaryButtonBg,
                                                        checkmarkColor = Color.White
                                                    ),
                                                    modifier = Modifier.testTag("reorder_checkbox_${product.id}")
                                                )

                                                Spacer(modifier = Modifier.width(4.dp))

                                                // Thumbnail
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = appColors.elevatedSurface,
                                                    modifier = Modifier.size(54.dp)
                                                ) {
                                                    SafeBase64OrAsyncImage(
                                                        imageData = product.imageUri,
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        maxDimensionPx = 192,
                                                        preferRgb565 = true,
                                                        modifier = Modifier.fillMaxSize(),
                                                        fallbackContent = {
                                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                                                Icon(Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted)
                                                            }
                                                        }
                                                    )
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

                                            // Order Quantity row with Stepper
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
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clickable {
                                                                val newQty = (currentOrderQty - 1.0).coerceAtLeast(0.5)
                                                                orderQuantities[product.id] = Math.round(newQty * 10.0) / 10.0
                                                            }
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = appColors.elevatedSurface,
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = appColors.textPrimary, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }

                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = appColors.subtleSurface,
                                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                                        modifier = Modifier.padding(horizontal = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = "${if (currentOrderQty % 1.0 == 0.0) currentOrderQty.toInt().toString() else currentOrderQty.toString()} ${product.unitType}",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = appColors.textPrimary,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                        )
                                                    }

                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clickable {
                                                                val newQty = currentOrderQty + 1.0
                                                                orderQuantities[product.id] = Math.round(newQty * 10.0) / 10.0
                                                            }
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = appColors.elevatedSurface,
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(Icons.Default.Add, contentDescription = "Increase", tint = appColors.textPrimary, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(4.dp))

                                            // Quick chips row (+5, +10, Suggested) + small Dismiss alert action on right
                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clickable {
                                                                orderQuantities[product.id] = currentOrderQty + 5.0
                                                            }
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = appColors.elevatedSurface
                                                        ) {
                                                            Text("+5", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                                        }
                                                    }

                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clickable {
                                                                orderQuantities[product.id] = currentOrderQty + 10.0
                                                            }
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = appColors.elevatedSurface
                                                        ) {
                                                            Text("+10", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                                        }
                                                    }

                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clickable {
                                                                orderQuantities[product.id] = LowStockAlertPolicy.computeSuggestedOrderQty(product)
                                                            }
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = appColors.lightGreenTint
                                                        ) {
                                                            Text("Suggested", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.successGreen, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                                        }
                                                    }
                                                }

                                                // Small "Dismiss" alert button with full 48dp accessible hit target
                                                Box(
                                                    contentAlignment = Alignment.CenterEnd,
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clickable {
                                                            pendingConfirmDismissSingleName = singleLabel
                                                            pendingConfirmDismissIds = listOf(product.id)
                                                        }
                                                        .testTag("reorder_dismiss_${product.id}")
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = appColors.elevatedSurface,
                                                        border = BorderStroke(1.dp, appColors.cardBorder)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.NotificationsOff,
                                                                contentDescription = null,
                                                                tint = appColors.textSecondary,
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                            Text(
                                                                text = if (isBn) "লুকান" else "Dismiss",
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = appColors.textSecondary
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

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
                                                        .heightIn(min = 48.dp),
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
                                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp),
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
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary)
                                ) {
                                    Text("Close", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // In-dialog Snackbar with Undo action anchored cleanly above footer
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 78.dp)
                    ) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = appColors.navyPrimary,
                            contentColor = Color.White,
                            actionColor = appColors.accentGold,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
        }
    }

    // Dismiss Confirmation Popup (handles both Single Item and Bulk Selected)
    if (pendingConfirmDismissIds.isNotEmpty()) {
        val targetIds = pendingConfirmDismissIds
        val singleName = pendingConfirmDismissSingleName
        val count = targetIds.size
        AlertDialog(
            onDismissRequest = {
                pendingConfirmDismissIds = emptyList()
                pendingConfirmDismissSingleName = null
            },
            containerColor = appColors.cardSurface,
            title = {
                Text(
                    text = if (count == 1) {
                        if (isBn) "কম স্টক সতর্কতা লুকাবেন?" else "Dismiss Low Stock Alert?"
                    } else {
                        if (isBn) "${count}টি কম স্টক সতর্কতা লুকাবেন?" else "Dismiss $count Low Stock Alerts?"
                    },
                    color = appColors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                val msg = if (count == 1) {
                    val itemLabel = singleName?.ifBlank { null } ?: "this item"
                    if (isBn) {
                        "\"$itemLabel\"-এর কম স্টক সতর্কতা লুকানো হবে। স্টক ও POS স্ক্রিনে পণ্যের আসল পরিমাণ ও বিক্রি স্বাভাবিক থাকবে। পরে যেকোনো সময় 'লুকানো' ট্যাব থেকে ফিরিয়ে আনতে পারবেন বা থ্রেশহোল্ডের উপরে রিস্টক করলে এটি নিজে থেকেই রিসেট হবে।"
                    } else {
                        "Hide low-stock alerts for \"$itemLabel\"? Stock quantity will remain visible and sellable on Stock and POS screens. You can restore it anytime from the Dismissed tab, or it will reset automatically when restocked above threshold."
                    }
                } else {
                    if (isBn) {
                        "নির্বাচিত ${count}টি পণ্যের কম স্টক সতর্কতা লুকানো হবে। স্টক ও POS স্ক্রিনে আসল পরিমাণ ও বিক্রি স্বাভাবিক থাকবে। পরে 'লুকানো' ট্যাব থেকে ফিরিয়ে আনতে পারবেন বা থ্রেশহোল্ডের উপরে রিস্টক করলে নিজে থেকেই রিসেট হবে।"
                    } else {
                        "Hide low-stock alerts for $count selected items? Stock quantities will remain visible and sellable on Stock and POS screens. You can restore them anytime from the Dismissed tab, or they will reset automatically when restocked above threshold."
                    }
                }
                Text(text = msg, color = appColors.textSecondary, fontSize = 13.5.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmDismissIds = emptyList()
                        pendingConfirmDismissSingleName = null
                        triggerDismissWithUndo(targetIds, singleName)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.primaryButtonBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("reorder_confirm_dismiss_button")
                ) {
                    Text(
                        text = if (count == 1) {
                            if (isBn) "লুকান" else "Dismiss"
                        } else {
                            if (isBn) "${count}টি লুকান" else "Dismiss $count"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingConfirmDismissIds = emptyList()
                        pendingConfirmDismissSingleName = null
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("reorder_cancel_dismiss_button")
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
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

@Composable
private fun DismissedReorderCard(
    product: Product,
    isBn: Boolean,
    tabletWidth: Boolean,
    onRestore: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isOutOfStock = product.currentStock <= 0.0

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reorder_dismissed_card_${product.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.dp, appColors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.elevatedSurface,
                    modifier = Modifier.size(50.dp)
                ) {
                    SafeBase64OrAsyncImage(
                        imageData = product.imageUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        maxDimensionPx = 192,
                        preferRgb565 = true,
                        modifier = Modifier.fillMaxSize(),
                        fallbackContent = {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted)
                            }
                        }
                    )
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

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = appColors.elevatedSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsOff,
                            contentDescription = null,
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (isBn) "লুকানো" else "DISMISSED",
                            color = appColors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val stockStr = if (product.currentStock % 1.0 == 0.0) product.currentStock.toInt().toString() else product.currentStock.toString()
                    Text(
                        text = if (isOutOfStock) {
                            if (isBn) "বর্তমান: 0 ${product.unitType}" else "Current: 0 ${product.unitType}"
                        } else {
                            if (isBn) "বর্তমান: $stockStr ${product.unitType}" else "Current: $stockStr ${product.unitType}"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "থ্রেশহোল্ড: ${product.lowStockThreshold} ${product.unitType}"
                        } else {
                            "Threshold: ${product.lowStockThreshold} ${product.unitType}"
                        },
                        fontSize = 10.5.sp,
                        color = appColors.textSecondary
                    )
                }

                OutlinedButton(
                    onClick = onRestore,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, appColors.primaryButtonBg),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = appColors.cardSurface,
                        contentColor = appColors.primaryButtonBg
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("reorder_restore_${product.id}"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "ফিরিয়ে আনুন" else "Restore",
                        fontSize = if (tabletWidth) 13.sp else 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ReorderHubSyncStatusStrip(
    status: SyncStatus,
    pendingSyncCount: Int,
    lastSyncTimestamp: Long?,
    lastSyncError: String?,
    isBn: Boolean,
    onSyncNow: (() -> Unit)?
) {
    val appColors = MaterialTheme.appColors
    val infiniteTransition = rememberInfiniteTransition(label = "reorderSyncPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "reorderSyncPulseAlpha"
    )

    val isLiveWithPending = status == SyncStatus.LIVE_ACTIVE && pendingSyncCount > 0
    val bgColor = when {
        status == SyncStatus.ERROR -> appColors.lightRedTint
        status == SyncStatus.SYNCING || isLiveWithPending -> appColors.lightGoldTint
        status == SyncStatus.LIVE_ACTIVE -> appColors.lightGreenTint
        else -> appColors.elevatedSurface
    }
    val borderColor = when {
        status == SyncStatus.ERROR -> appColors.dangerAccent.copy(alpha = 0.45f)
        status == SyncStatus.SYNCING || isLiveWithPending -> appColors.warningAccent.copy(alpha = 0.5f)
        status == SyncStatus.LIVE_ACTIVE -> appColors.successGreen.copy(alpha = 0.4f)
        else -> appColors.cardBorder
    }
    val accentColor = when {
        status == SyncStatus.ERROR -> appColors.dangerAccent
        status == SyncStatus.SYNCING || isLiveWithPending -> appColors.warningAccent
        status == SyncStatus.LIVE_ACTIVE -> appColors.successGreen
        else -> appColors.textSecondary
    }
    val statusIcon = when {
        status == SyncStatus.ERROR -> Icons.Default.ErrorOutline
        status == SyncStatus.SYNCING -> Icons.Default.CloudSync
        status == SyncStatus.OFFLINE -> Icons.Default.CloudOff
        isLiveWithPending -> Icons.Default.CloudUpload
        else -> Icons.Default.CloudDone
    }

    val timeLabel = remember(lastSyncTimestamp) {
        lastSyncTimestamp?.let {
            runCatching { SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(it)) }.getOrNull()
        }
    }
    val statusLabel = when (status) {
        SyncStatus.SYNCING -> if (isBn) "ক্লাউডে সিঙ্ক হচ্ছে..." else "Syncing with cloud..."
        SyncStatus.ERROR -> {
            val cleanErr = lastSyncError?.takeIf { it.isNotBlank() }
            if (cleanErr != null) {
                if (isBn) "সিঙ্ক ত্রুটি: $cleanErr" else "Sync Error: $cleanErr"
            } else {
                if (isBn) "সিঙ্ক ত্রুটি — আবার চেষ্টা করুন" else "Sync Error — Retry"
            }
        }
        SyncStatus.OFFLINE -> if (pendingSyncCount > 0) {
            if (isBn) "অফলাইন • ${pendingSyncCount}টি বাকি" else "Offline • $pendingSyncCount pending"
        } else {
            if (isBn) "অফলাইন • লোকালে সংরক্ষিত" else "Offline • Saved locally"
        }
        SyncStatus.LIVE_ACTIVE -> when {
            pendingSyncCount > 0 -> if (isBn) "${pendingSyncCount}টি আপলোড বাকি" else "$pendingSyncCount Pending Upload"
            timeLabel != null -> if (isBn) "লাইভ সিঙ্ক সক্রিয় • $timeLabel" else "Live Synced • $timeLabel"
            else -> if (isBn) "লাইভ সিঙ্ক সক্রিয়" else "Live Synced"
        }
    }

    Surface(
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .testTag("reorder_sync_status_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 2.dp, end = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .alpha(if (status == SyncStatus.SYNCING) pulseAlpha else 1f)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = statusIcon,
                    contentDescription = if (isBn) "সিঙ্ক অবস্থা" else "Sync status",
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (status == SyncStatus.ERROR) appColors.dangerAccent else appColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("reorder_sync_status_label")
                )
            }

            if (onSyncNow != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(enabled = status != SyncStatus.SYNCING) {
                            onSyncNow()
                        }
                        .testTag("reorder_sync_now_button")
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = if (isBn) "এখনই সিঙ্ক করুন" else "Sync now",
                                tint = accentColor,
                                modifier = Modifier
                                    .size(14.dp)
                                    .alpha(if (status == SyncStatus.SYNCING) pulseAlpha else 1f)
                            )
                            Text(
                                text = if (status == SyncStatus.SYNCING) {
                                    if (isBn) "চলছে" else "Syncing"
                                } else {
                                    if (isBn) "সিঙ্ক" else "Sync"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

