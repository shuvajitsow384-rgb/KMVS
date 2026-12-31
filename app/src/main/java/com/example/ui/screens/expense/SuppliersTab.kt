package com.example.ui.screens.expense

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import android.content.Intent
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.Supplier
import com.example.ui.components.BrokenSupplierRefundsBanner
import com.example.ui.components.BrokenSupplierRefundsReviewDialog
import com.example.ui.components.DeleteSupplierConfirmDialog
import com.example.ui.components.DeleteSupplierLedgerEntryDialog
import com.example.ui.components.EditSupplierLedgerEntryDialog
import com.example.ui.components.SupplierCashShortfallConfirmDialog
import com.example.ui.components.SupplierKhataHistoryDialog
import com.example.ui.components.SupplierPaymentModeSelector
import com.example.ui.components.SupplierPurchaseBillDialog
import com.example.ui.components.SupplierRefundDialog
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.adaptiveMaxControlWidth
import com.example.ui.theme.appColors
import com.example.ui.theme.isExpandedTabletWidth
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.BrokenSupplierRefundCandidate
import com.example.util.CashPocket
import com.example.util.CashPocketEngine
import com.example.util.SupplierCashPaymentPlan
import com.example.util.SupplierCashSource
import com.example.util.SupplierContactHelper
import com.example.util.SupplierKhataHelper
import com.example.util.SupplierPaymentModeHelper
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun SuppliersTab(
    viewModel: StoreViewModel,
    isBn: Boolean
) {
    val context = LocalContext.current
    val suppliers by viewModel.suppliers.collectAsState()
    val ledgerEntries by viewModel.ledgerEntries.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val allPurchaseItems by viewModel.allPurchaseItems.collectAsState()
    val products by viewModel.products.collectAsState()
    val managedCategories by viewModel.managedCategories.collectAsState()
    val purchaseBillDraft by viewModel.purchaseBillDraft.collectAsState()
    val isSavingPurchaseBill by viewModel.isSavingPurchaseBill.collectAsState()
    val cashBalances by viewModel.cashBalances.collectAsState()
    val cashLedgerEntries by viewModel.cashLedgerEntries.collectAsState()
    val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val reserveAvailable = cashBalances?.reserveBalance ?: 0.0
    val drawerAvailable = remember(
        cashLedgerEntries,
        cashRegisterClosings,
        cashDrawerMovements,
        purchases,
        ledgerEntries
    ) {
        viewModel.buildLiveGallaSummary().expectedCash
    }
    val isExpanded = isExpandedTabletWidth()
    val isTablet = isTabletWidth()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedSupplierId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var supplierToEdit by remember { mutableStateOf<Supplier?>(null) }
    var supplierForPayment by remember { mutableStateOf<Supplier?>(null) }
    var supplierForLedger by remember { mutableStateOf<Supplier?>(null) }
    var showPurchaseBillDialog by rememberSaveable { mutableStateOf(false) }
    var supplierToDelete by remember { mutableStateOf<Supplier?>(null) }
    var supplierLedgerEntryToEdit by remember { mutableStateOf<LedgerEntry?>(null) }
    var supplierLedgerEntryToDelete by remember { mutableStateOf<LedgerEntry?>(null) }
    var supplierForRefund by remember { mutableStateOf<Supplier?>(null) }
    var refundEntryToEdit by remember { mutableStateOf<LedgerEntry?>(null) }
    var isSavingSupplierRefund by remember { mutableStateOf(false) }
    var brokenRefundCandidates by remember { mutableStateOf<List<BrokenSupplierRefundCandidate>>(emptyList()) }
    var showBrokenRefundsDialog by remember { mutableStateOf(false) }
    var isApplyingBrokenRefunds by remember { mutableStateOf(false) }
    var brokenRefundScanTrigger by remember { mutableIntStateOf(0) }
    val gallaActionInFlight by viewModel.gallaActionInFlight.collectAsState()

    LaunchedEffect(brokenRefundScanTrigger, suppliers.size, ledgerEntries.size, cashLedgerEntries.size, cashDrawerMovements.size) {
        brokenRefundCandidates = runCatching { viewModel.findBrokenSupplierRefundCandidates() }.getOrDefault(emptyList())
    }

    // Reconcile live balances for each supplier
    val reconciledSuppliers = remember(suppliers, ledgerEntries) {
        suppliers.map { sup ->
            val liveBal = LedgerCalculator.calculateSupplierBalance(sup.id, ledgerEntries)
            sup.copy(balance = liveBal)
        }
    }

    val totalPayable = remember(reconciledSuppliers) {
        reconciledSuppliers.filter { it.balance > 0 }.sumOf { it.balance }
    }

    val filteredSuppliers = remember(reconciledSuppliers, searchQuery) {
        if (searchQuery.isBlank()) reconciledSuppliers
        else {
            val q = searchQuery.trim().lowercase()
            reconciledSuppliers.filter {
                it.name.lowercase().contains(q) ||
                        it.phone.contains(q) ||
                        it.address.lowercase().contains(q) ||
                        it.gstin.lowercase().contains(q)
            }
        }
    }

    val effectiveSelectedSupplier = remember(filteredSuppliers, selectedSupplierId) {
        filteredSuppliers.find { it.id == selectedSupplierId } ?: filteredSuppliers.firstOrNull()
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
                            .testTag("suppliers_summary_card"),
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
                                        imageVector = Icons.Default.LocalShipping,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "মহাজন / সরবরাহকারী হিসাব" else "Supplier Accounts",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Text(
                                        text = if (isBn) "মোট ${suppliers.size} জন" else "${suppliers.size} Suppliers",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = if (isBn) "মহাজনদের মোট দেনা (Payable)" else "Total Outstanding Payable",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.2f", totalPayable)}",
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (totalPayable > 0) MaterialTheme.colorScheme.error else MaterialTheme.appColors.successGreen
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowOutward,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Search Bar & Add Button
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
                                .testTag("supplier_search_input"),
                            placeholder = { Text(if (isBn) "মহাজনের নাম বা ফোন নম্বর..." else "Search supplier or phone...") },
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
                            onClick = {
                                supplierToEdit = null
                                showAddEditDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("add_supplier_button")
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "নতুন" else "Add")
                        }
                    }
                }

                if (brokenRefundCandidates.isNotEmpty()) {
                    item {
                        BrokenSupplierRefundsBanner(
                            count = brokenRefundCandidates.size,
                            isBn = isBn,
                            onClick = { showBrokenRefundsDialog = true },
                            testTag = "suppliers_broken_refunds_banner"
                        )
                    }
                }

                // Suppliers List Title
                item {
                    Text(
                        text = if (isBn) "সরবরাহকারী তালিকা (${filteredSuppliers.size})" else "Suppliers List (${filteredSuppliers.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                if (filteredSuppliers.isEmpty()) {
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
                                    imageVector = Icons.Outlined.People,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (searchQuery.isBlank())
                                        (if (isBn) "কোনো মহাজন যুক্ত করা হয়নি" else "No suppliers added yet")
                                    else
                                        (if (isBn) "খুঁজে পাওয়া যায়নি" else "No matching suppliers found"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredSuppliers, key = { it.id }) { supplier ->
                        SupplierItemCard(
                            supplier = supplier,
                            isBn = isBn,
                            isSelected = isExpanded && effectiveSelectedSupplier?.id == supplier.id,
                            onSelect = {
                                if (isExpanded) {
                                    selectedSupplierId = supplier.id
                                } else {
                                    supplierForLedger = supplier
                                }
                            },
                            onPay = { supplierForPayment = supplier },
                            onRefund = {
                                refundEntryToEdit = null
                                supplierForRefund = supplier
                            },
                            onViewLedger = {
                                supplierForLedger = supplier
                            },
                            onEdit = {
                                supplierToEdit = supplier
                                showAddEditDialog = true
                            },
                            onDelete = { supplierToDelete = supplier }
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
            SupplierTabletDetailPane(
                supplier = effectiveSelectedSupplier,
                allEntries = ledgerEntries,
                isBn = isBn,
                onPay = { sup -> supplierForPayment = sup },
                onRefund = { sup ->
                    refundEntryToEdit = null
                    supplierForRefund = sup
                },
                onEdit = { sup ->
                    supplierToEdit = sup
                    showAddEditDialog = true
                },
                onDelete = { sup -> supplierToDelete = sup },
                onAddSupplier = {
                    supplierToEdit = null
                    showAddEditDialog = true
                },
                onEditLedgerEntry = { entry ->
                    if (SupplierKhataHelper.isSupplierRefundEntry(entry)) {
                        refundEntryToEdit = entry
                        supplierForRefund = reconciledSuppliers.find { it.id == entry.partyId } ?: effectiveSelectedSupplier
                    } else {
                        supplierLedgerEntryToEdit = entry
                    }
                },
                onDeleteLedgerEntry = { entry -> supplierLedgerEntryToDelete = entry },
                modifier = Modifier
                    .weight(0.52f)
                    .fillMaxHeight()
                    .testTag("supplier_tablet_detail_pane")
            )
        }
    } else {
        listPane(Modifier.fillMaxSize())
    }

    // Add / Edit Supplier Dialog
    if (showAddEditDialog) {
        AddEditSupplierDialog(
            supplier = supplierToEdit,
            isBn = isBn,
            onDismiss = { showAddEditDialog = false },
            onSave = { savedSupplier, openingBal ->
                viewModel.saveSupplier(savedSupplier) {
                    if (supplierToEdit == null && openingBal > 0.0) {
                        // Insert opening balance entry
                        val openingEntry = LedgerEntry(
                            id = UUID.randomUUID().toString(),
                            partyType = "SUPPLIER",
                            partyId = savedSupplier.id,
                            partyName = savedSupplier.name,
                            type = "OPENING_BALANCE",
                            amount = openingBal,
                            datetime = System.currentTimeMillis(),
                            note = if (isBn) "মহাজনের প্রারম্ভিক বাকি" else "Supplier Opening Due",
                            referenceId = "OPENING",
                            needsSync = true
                        )
                        viewModel.addLedgerEntry(openingEntry)
                    }
                }
                showAddEditDialog = false
            }
        )
    }

    // Record Payment to Supplier Dialog
    if (supplierForPayment != null) {
        val sup = supplierForPayment!!
        RecordSupplierPaymentDialog(
            supplier = sup,
            isBn = isBn,
            drawerAvailable = drawerAvailable,
            reserveAvailable = reserveAvailable,
            onDismiss = { supplierForPayment = null },
            onConfirm = { amount, paidVia, note, cashSourcePlan, includeOwnerAddedCash ->
                viewModel.recordSupplierPayment(
                    supplierId = sup.id,
                    amount = amount,
                    paidVia = paidVia,
                    note = note,
                    cashSourcePlan = cashSourcePlan,
                    includeOwnerAddedCash = includeOwnerAddedCash
                )
                supplierForPayment = null
            }
        )
    }

    // View Full Supplier Khata & History Dialog (Ledger + Purchase Bills & Items)
    if (supplierForLedger != null) {
        val sup = reconciledSuppliers.find { it.id == supplierForLedger!!.id } ?: supplierForLedger!!
        SupplierKhataHistoryDialog(
            supplier = sup,
            allLedgerEntries = ledgerEntries,
            purchases = purchases,
            allPurchaseItems = allPurchaseItems,
            products = products,
            initialTab = 0,
            onDismiss = { supplierForLedger = null },
            onPayDuesClick = { targetSup ->
                supplierForPayment = targetSup
            },
            onAddBillClick = { targetSup ->
                viewModel.openSupplierPurchaseBillDraft(
                    initialSupplier = targetSup,
                    defaultSuppliers = reconciledSuppliers
                )
                showPurchaseBillDialog = true
            },
            onShareStatementClick = { targetSup, statementText ->
                val title = "Supplier Statement: ${targetSup.name}"
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, statementText)
                }
                context.startActivity(Intent.createChooser(shareIntent, title))
            },
            onEditSupplierClick = { targetSup ->
                supplierToEdit = targetSup
                showAddEditDialog = true
            },
            onEditLedgerEntryClick = { entry ->
                if (SupplierKhataHelper.isSupplierRefundEntry(entry)) {
                    refundEntryToEdit = entry
                    supplierForRefund = reconciledSuppliers.find { it.id == entry.partyId } ?: sup
                } else {
                    supplierLedgerEntryToEdit = entry
                }
            },
            onDeleteLedgerEntryClick = { entry ->
                supplierLedgerEntryToDelete = entry
            },
            onEditBillClick = { purch, billItems ->
                viewModel.openPurchaseBillEditDraft(purch, billItems)
                showPurchaseBillDialog = true
            },
            onRefundClick = { targetSup ->
                refundEntryToEdit = null
                supplierForRefund = targetSup
            }
        )
    }

    // Supplier Purchase Bill Dialog launched from inside Supplier Khata History
    if (showPurchaseBillDialog) {
        SupplierPurchaseBillDialog(
            suppliers = reconciledSuppliers,
            products = products,
            draftState = purchaseBillDraft,
            onDraftChange = { transform ->
                viewModel.updateSupplierPurchaseBillDraft(transform)
            },
            onClearDraft = {
                viewModel.clearSupplierPurchaseBillDraft()
            },
            managedCategories = managedCategories,
            isSaving = isSavingPurchaseBill,
            drawerAvailable = drawerAvailable,
            reserveAvailable = reserveAvailable,
            onSaveNewProduct = { newProd, onResult ->
                viewModel.saveProduct(newProd, onResult)
            },
            onDismissRequest = {
                if (!isSavingPurchaseBill) {
                    showPurchaseBillDialog = false
                }
            },
            onSavePurchaseBillWithCashPlan = { purchase, items, _, priceUpdates, cashPlan, includeOwnerAdded ->
                if (purchaseBillDraft.isEditMode) {
                    viewModel.updatePurchase(
                        purchase = purchase,
                        items = items,
                        priceUpdates = priceUpdates,
                        cashSourcePlan = cashPlan,
                        includeOwnerAddedCash = includeOwnerAdded,
                        onError = { errMsg ->
                            Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                        },
                        onComplete = {
                            viewModel.clearSupplierPurchaseBillDraft()
                            showPurchaseBillDialog = false
                            Toast.makeText(
                                context,
                                if (isBn) "ক্রয় বিল আপডেট হয়েছে" else "Purchase bill updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                } else {
                    viewModel.recordPurchase(
                        purchase = purchase,
                        items = items,
                        priceUpdates = priceUpdates,
                        cashSourcePlan = cashPlan,
                        includeOwnerAddedCash = includeOwnerAdded,
                        onError = { errMsg ->
                            Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                        },
                        onComplete = {
                            viewModel.clearSupplierPurchaseBillDraft()
                            showPurchaseBillDialog = false
                            Toast.makeText(context, "Purchase bill saved", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            },
            onSavePurchaseBill = { _, _, _, _ -> }
        )
    }

    supplierLedgerEntryToEdit?.let { entry ->
        EditSupplierLedgerEntryDialog(
            entry = entry,
            isBn = isBn,
            onDismiss = { supplierLedgerEntryToEdit = null },
            onConfirm = { updatedEntry ->
                viewModel.updateLedgerEntry(updatedEntry) { res ->
                    res.onSuccess {
                        supplierLedgerEntryToEdit = null
                        Toast.makeText(
                            context,
                            if (isBn) "লেনদেন এন্ট্রি আপডেট হয়েছে" else "Ledger entry updated",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: if (isBn) "আপডেট ব্যর্থ হয়েছে" else "Failed to update ledger entry",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    supplierLedgerEntryToDelete?.let { entry ->
        if (SupplierKhataHelper.isSupplierRefundEntry(entry)) {
            val pocketLabel = SupplierKhataHelper.refundPocketLabel(entry.cashSource, isBn)
            AlertDialog(
                onDismissRequest = { if (!gallaActionInFlight) supplierLedgerEntryToDelete = null },
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(
                        text = if (isBn) "রিফান্ড এন্ট্রি মুছবেন?" else "Delete Supplier Refund?",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = if (isBn) {
                            "এই ₹${LedgerCalculator.formatMoney(entry.amount)} রিফান্ডটি মুছে ফেললে সরবরাহকারীর খাতার হিসাব এবং $pocketLabel-এর টাকার লেজার উভয়ই আগের অবস্থায় ফিরে যাবে।"
                        } else {
                            "Deleting this ₹${LedgerCalculator.formatMoney(entry.amount)} refund will reverse both the supplier Khata balance and the $pocketLabel money ledger entry together."
                        }
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteSupplierRefund(
                                refundId = entry.id,
                                onResult = { res ->
                                    res.onSuccess {
                                        supplierLedgerEntryToDelete = null
                                        Toast.makeText(
                                            context,
                                            if (isBn) "রিফান্ড মুছে হিসাব রিভার্স করা হয়েছে" else "Refund deleted and balances reversed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.message ?: if (isBn) "রিফান্ড মুছতে ব্যর্থ" else "Failed to delete refund",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            )
                        },
                        enabled = !gallaActionInFlight,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("confirm_delete_supplier_refund_btn")
                    ) {
                        Text(if (isBn) "মুছে রিভার্স করুন" else "Delete & Reverse")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { supplierLedgerEntryToDelete = null },
                        enabled = !gallaActionInFlight,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel")
                    }
                }
            )
        } else {
            DeleteSupplierLedgerEntryDialog(
                entry = entry,
                isBn = isBn,
                onDismiss = { supplierLedgerEntryToDelete = null },
                onConfirmDelete = { target ->
                    viewModel.deleteLedgerEntry(target.id) { res ->
                        res.onSuccess {
                            supplierLedgerEntryToDelete = null
                            Toast.makeText(
                                context,
                                if (isBn) "লেনদেন এন্ট্রি মুছে ফেলা হয়েছে" else "Ledger entry deleted",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "মুছে ফেলা ব্যর্থ হয়েছে" else "Failed to delete ledger entry",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }
    }

    if (supplierForRefund != null || refundEntryToEdit != null) {
        val editingEntry = refundEntryToEdit
        val initialSupId = editingEntry?.partyId?.takeIf { it.isNotBlank() } ?: supplierForRefund?.id.orEmpty()
        SupplierRefundDialog(
            suppliers = reconciledSuppliers,
            initialSupplierId = initialSupId,
            initialLedgerEntry = editingEntry,
            initialPocket = CashPocket.DRAWER,
            isSaving = isSavingSupplierRefund || gallaActionInFlight,
            isBn = isBn,
            onSave = { refundId, supplierId, amount, pocket, note, datetimeMs ->
                isSavingSupplierRefund = true
                viewModel.saveSupplierRefund(
                    refundId = refundId,
                    supplierId = supplierId,
                    amount = amount,
                    pocket = pocket,
                    note = note,
                    datetimeMs = datetimeMs,
                    onResult = { res ->
                        isSavingSupplierRefund = false
                        res.onSuccess {
                            refundEntryToEdit = null
                            supplierForRefund = null
                            Toast.makeText(
                                context,
                                if (editingEntry != null) {
                                    if (isBn) "রিফান্ড আপডেট হয়েছে" else "Supplier refund updated"
                                } else {
                                    if (isBn) "রিফান্ড সেভ হয়েছে" else "Supplier refund saved"
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "রিফান্ড সেভ করা যায়নি" else "Failed to save supplier refund",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
            },
            onDismiss = {
                if (!isSavingSupplierRefund && !gallaActionInFlight) {
                    refundEntryToEdit = null
                    supplierForRefund = null
                }
            }
        )
    }

    if (showBrokenRefundsDialog) {
        BrokenSupplierRefundsReviewDialog(
            candidates = brokenRefundCandidates,
            isApplying = isApplyingBrokenRefunds || gallaActionInFlight,
            isBn = isBn,
            onApplyRepairs = { selections ->
                if (!isApplyingBrokenRefunds && !gallaActionInFlight) {
                    isApplyingBrokenRefunds = true
                    viewModel.applySupplierRefundRepairs(selections) { res ->
                        isApplyingBrokenRefunds = false
                        res.onSuccess { count ->
                            showBrokenRefundsDialog = false
                            brokenRefundScanTrigger++
                            Toast.makeText(
                                context,
                                if (isBn) "$count টি রিফান্ড সংশোধন করা হয়েছে" else "Fixed $count supplier refund(s)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "সংশোধন ব্যর্থ হয়েছে" else "Failed to fix refunds",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { if (!isApplyingBrokenRefunds) showBrokenRefundsDialog = false }
        )
    }

    // Delete Supplier Confirmation
    if (supplierToDelete != null) {
        val sup = supplierToDelete!!
        val linkedBillsCount = remember(purchases, sup.id, sup.name) {
            purchases.count { SupplierKhataHelper.matchesSupplierPurchase(sup, it) }
        }
        val linkedLedgerCount = remember(ledgerEntries, sup.id, sup.name) {
            ledgerEntries.count { SupplierKhataHelper.matchesSupplierLedgerEntry(sup, it) }
        }
        DeleteSupplierConfirmDialog(
            supplier = sup,
            billsCount = linkedBillsCount,
            paymentHistoryCount = linkedLedgerCount,
            onDismiss = { supplierToDelete = null },
            onConfirmDelete = {
                supplierToDelete = null
                viewModel.deleteSupplier(sup.id) {
                    Toast.makeText(
                        context,
                        if (isBn) "সরবরাহকারী মুছে ফেলা হয়েছে" else "Supplier Deleted",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupplierItemCard(
    supplier: Supplier,
    isBn: Boolean,
    isSelected: Boolean = false,
    onSelect: (() -> Unit)? = null,
    onPay: () -> Unit,
    onRefund: (() -> Unit)? = null,
    onViewLedger: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val isTablet = isTabletWidth()
    val appColors = MaterialTheme.appColors
    val displayPhone = remember(supplier.phone) {
        SupplierContactHelper.formatDisplayPhone(supplier.phone)
    }
    val canWhatsApp = remember(supplier.phone) {
        SupplierContactHelper.buildWhatsAppUriString(supplier.phone) != null
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onSelect != null) {
                    Modifier.clickable(onClick = onSelect)
                } else {
                    Modifier
                }
            )
            .testTag("supplier_card_${supplier.id}"),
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
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Avatar
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.appColors.lightGreenTint,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = supplier.name.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.appColors.successGreen
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Name & Phone
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = supplier.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    if (displayPhone.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable {
                                        SupplierContactHelper.dialSupplier(context, supplier.phone, isBn)
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Phone,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = displayPhone,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = appColors.infoAccent.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .size(if (isTablet) 32.dp else 26.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        SupplierContactHelper.dialSupplier(context, supplier.phone, isBn)
                                    }
                                    .testTag("expense_supplier_call_${supplier.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Call,
                                        contentDescription = if (isBn) "${supplier.name}-কে কল করুন" else "Call ${supplier.name}",
                                        tint = appColors.infoAccent,
                                        modifier = Modifier.size(if (isTablet) 16.dp else 14.dp)
                                    )
                                }
                            }
                            if (canWhatsApp) {
                                Surface(
                                    shape = CircleShape,
                                    color = appColors.successGreen.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .size(if (isTablet) 32.dp else 26.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            SupplierContactHelper.openSupplierWhatsApp(context, supplier.phone, isBn)
                                        }
                                        .testTag("expense_supplier_whatsapp_${supplier.id}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Chat,
                                            contentDescription = if (isBn) "${supplier.name}-কে হোয়াটসঅ্যাপ করুন" else "WhatsApp ${supplier.name}",
                                            tint = appColors.successGreen,
                                            modifier = Modifier.size(if (isTablet) 16.dp else 14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Balance Badge
                Column(horizontalAlignment = Alignment.End) {
                    val roundedBal = LedgerCalculator.roundMoney(supplier.balance)
                    when {
                        roundedBal > 0.0 -> {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                            ) {
                                Text(
                                    text = if (isBn) "দেনা: ₹${LedgerCalculator.formatMoney(roundedBal)}" else "Due: ₹${LedgerCalculator.formatMoney(roundedBal)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                        roundedBal < 0.0 -> {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            ) {
                                Text(
                                    text = if (isBn) "অগ্রিম: ₹${LedgerCalculator.formatMoney(-roundedBal)}" else "Adv: ₹${LedgerCalculator.formatMoney(-roundedBal)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                        else -> {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.appColors.lightGreenTint
                            ) {
                                Text(
                                    text = if (isBn) "পরিশোধিত" else "Settled",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.appColors.successGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Extra Info (Address / GSTIN / Notes)
            if (supplier.address.isNotBlank() || supplier.gstin.isNotBlank() || supplier.notes.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (supplier.address.isNotBlank()) {
                        Text(
                            text = "📍 ${supplier.address}",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    if (supplier.gstin.isNotBlank()) {
                        Text(
                            text = "GST: ${supplier.gstin}",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(modifier = Modifier.height(8.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Pay Button
                    FilledTonalButton(
                        onClick = onPay,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = if (isTablet) 48.dp else 34.dp)
                            .testTag("pay_supplier_${supplier.id}")
                    ) {
                        Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isBn) "টাকা দিন" else "Pay", fontSize = if (isTablet) 14.sp else 12.sp, maxLines = 1)
                    }

                    // Refund Button
                    if (onRefund != null) {
                        OutlinedButton(
                            onClick = onRefund,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = if (isTablet) 48.dp else 34.dp)
                                .testTag("refund_supplier_${supplier.id}")
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "রিফান্ড" else "Refund", fontSize = if (isTablet) 14.sp else 12.sp, maxLines = 1)
                        }
                    }

                    // Ledger History Button
                    OutlinedButton(
                        onClick = onViewLedger,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = if (isTablet) 48.dp else 34.dp)
                            .testTag("ledger_supplier_${supplier.id}")
                    ) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isBn) "হিসাব / লেজার" else "Ledger", fontSize = if (isTablet) 14.sp else 12.sp, maxLines = 1)
                    }
                }

                Row {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(if (isTablet) 48.dp else 32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(if (isTablet) 20.dp else 16.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(if (isTablet) 48.dp else 32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                            modifier = Modifier.size(if (isTablet) 20.dp else 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditSupplierDialog(
    supplier: Supplier?,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSave: (Supplier, Double) -> Unit
) {
    var name by remember { mutableStateOf(supplier?.name ?: "") }
    var phone by remember { mutableStateOf(supplier?.phone ?: "") }
    var address by remember { mutableStateOf(supplier?.address ?: "") }
    var gstin by remember { mutableStateOf(supplier?.gstin ?: "") }
    var notes by remember { mutableStateOf(supplier?.notes ?: "") }
    var openingBalanceText by remember { mutableStateOf(if (supplier != null) "" else "0") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (supplier == null)
                    (if (isBn) "নতুন মহাজন / সরবরাহকারী যুক্ত করুন" else "Add New Supplier")
                else
                    (if (isBn) "মহাজনের তথ্য পরিবর্তন করুন" else "Edit Supplier Details"),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isBn) "মহাজন / কোম্পানির নাম *" else "Supplier / Company Name *") },
                    modifier = Modifier.fillMaxWidth().testTag("supplier_name_input"),
                    singleLine = true
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(if (isBn) "মোবাইল নম্বর" else "Phone Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("supplier_phone_input"),
                    singleLine = true
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(if (isBn) "ঠিকানা / মার্কেট" else "Address / Location") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = gstin,
                    onValueChange = { gstin = it },
                    label = { Text("GSTIN (ঐচ্ছিক / Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                if (supplier == null) {
                    OutlinedTextField(
                        value = openingBalanceText,
                        onValueChange = {
                            if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                openingBalanceText = it
                            }
                        },
                        label = { Text(if (isBn) "প্রারম্ভিক দেনা / বাকি (₹)" else "Opening Balance Due (₹)") },
                        leadingIcon = { Text("₹", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("supplier_opening_balance_input"),
                        singleLine = true
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(if (isBn) "মন্তব্য / নোট (ঐচ্ছিক)" else "Notes (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        errorMessage = if (isBn) "অনুগ্রহ করে মহাজনের নাম লিখুন" else "Please enter supplier name"
                        return@Button
                    }
                    val openingBal = openingBalanceText.toDoubleOrNull() ?: 0.0
                    val resultSupplier = Supplier(
                        id = supplier?.id ?: UUID.randomUUID().toString(),
                        name = name.trim(),
                        phone = phone.trim(),
                        balance = supplier?.balance ?: openingBal,
                        address = address.trim(),
                        gstin = gstin.trim().uppercase(),
                        notes = notes.trim(),
                        photoUri = supplier?.photoUri ?: "",
                        needsSync = true
                    )
                    onSave(resultSupplier, openingBal)
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                modifier = Modifier.testTag("save_supplier_button")
            ) {
                Text(if (isBn) "সংরক্ষণ করুন" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun RecordSupplierPaymentDialog(
    supplier: Supplier,
    isBn: Boolean,
    drawerAvailable: Double? = null,
    reserveAvailable: Double? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        amount: Double,
        paidVia: String,
        note: String,
        cashSourcePlan: SupplierCashPaymentPlan?,
        includeOwnerAddedCash: Boolean
    ) -> Unit
) {
    var amountText by remember { mutableStateOf(if (supplier.balance > 0) String.format(Locale.US, "%.2f", supplier.balance) else "") }
    var selectedPaidVia by remember { mutableStateOf(SupplierPaymentModeHelper.MODE_CASH) }
    var splitCashInput by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedCashSource by remember { mutableStateOf(SupplierCashSource.DRAWER) }
    var pendingShortfallConfirm by remember {
        mutableStateOf<Triple<Double, String, SupplierCashPaymentPlan>?>(null)
    }
    val parsedAmount = amountText.toDoubleOrNull() ?: 0.0

    pendingShortfallConfirm?.let { (amt, resolvedMode, plan) ->
        SupplierCashShortfallConfirmDialog(
            plan = plan,
            isBn = isBn,
            onDismiss = { pendingShortfallConfirm = null },
            onConfirm = { confirmedPlan, includeOwnerAdded ->
                pendingShortfallConfirm = null
                onConfirm(amt, resolvedMode, note.trim(), confirmedPlan, includeOwnerAdded)
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isBn) "মহাজনকে টাকা পরিশোধ" else "Pay Supplier",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = supplier.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (isBn) "বর্তমান বাকি: ₹${String.format(Locale.US, "%.2f", supplier.balance)}" else "Current Balance Due: ₹${String.format(Locale.US, "%.2f", supplier.balance)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            amountText = it
                            errorMessage = null
                        }
                    },
                    label = { Text(if (isBn) "পরিশোধের পরিমাণ (₹) *" else "Payment Amount (₹) *") },
                    leadingIcon = { Text("₹", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("supplier_pay_amount_input"),
                    singleLine = true
                )

                SupplierPaymentModeSelector(
                    selectedMode = selectedPaidVia,
                    splitCashInput = splitCashInput,
                    totalPaid = parsedAmount,
                    isBn = isBn,
                    includeBank = true,
                    testTagPrefix = "supplier_dialog_pay",
                    selectedCashSource = selectedCashSource,
                    drawerAvailable = drawerAvailable,
                    reserveAvailable = reserveAvailable,
                    onCashSourceSelected = { selectedCashSource = it },
                    onModeSelected = {
                        selectedPaidVia = it
                        errorMessage = null
                    },
                    onSplitCashChange = {
                        splitCashInput = it
                        errorMessage = null
                    }
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(if (isBn) "নোট / রেফারেন্স (ঐচ্ছিক)" else "Note / Reference (Optional)") },
                    placeholder = { Text(if (isBn) "যেমন: চেক নম্বর / চালান শোধ..." else "e.g. Cheque # / Bill settlement...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountText.toDoubleOrNull()
                    if (amount == null || amount <= 0.0) {
                        errorMessage = if (isBn) "অনুগ্রহ করে সঠিক টাকার পরিমাণ লিখুন" else "Please enter a valid amount"
                        return@Button
                    }
                    val finalPaidVia = if (SupplierPaymentModeHelper.normalizeCanonicalMode(selectedPaidVia) == SupplierPaymentModeHelper.MODE_SPLIT) {
                        val splitCheck = SupplierPaymentModeHelper.computeSplitFromCash(amount, splitCashInput)
                        if (splitCheck.isSplitBlank) {
                            errorMessage = if (isBn) "স্প্লিটের জন্য নগদ টাকার পরিমাণ লিখুন" else "Please enter Cash amount for Split"
                            return@Button
                        }
                        if (splitCheck.isCashExceedingTotal) {
                            errorMessage = if (isBn) "নগদ টাকা মোট পরিশোধের বেশি হতে পারবে না" else "Cash cannot exceed total payment"
                            return@Button
                        }
                        SupplierPaymentModeHelper.formatPaidViaStorage(selectedPaidVia, amount, splitCheck.cashAmount)
                    } else {
                        SupplierPaymentModeHelper.normalizeCanonicalMode(selectedPaidVia)
                    }
                    val cashPayout = SupplierPaymentModeHelper.extractCashPayout(finalPaidVia, amount)
                    if (cashPayout > 0.005 && drawerAvailable != null && reserveAvailable != null) {
                        val plan = CashPocketEngine.planSupplierCashPayment(
                            requestedCash = cashPayout,
                            drawerAvailable = drawerAvailable,
                            reserveAvailable = reserveAvailable,
                            preferredSource = selectedCashSource
                        )
                        if (plan.needsReserveConfirm || plan.needsOwnerAddedOption) {
                            pendingShortfallConfirm = Triple(amount, finalPaidVia, plan)
                            return@Button
                        }
                        onConfirm(amount, finalPaidVia, note.trim(), plan, false)
                        return@Button
                    }
                    onConfirm(amount, finalPaidVia, note.trim(), null, false)
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                modifier = Modifier.testTag("confirm_supplier_payment_button")
            ) {
                Text(if (isBn) "পরিশোধ নিশ্চিত করুন" else "Confirm Payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun SupplierLedgerHistoryDialog(
    supplier: Supplier,
    entries: List<LedgerEntry>,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onAddPayment: () -> Unit
) {
    val liveBalance = remember(supplier.id, entries) {
        LedgerCalculator.calculateSupplierBalance(supplier.id, entries)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .fillMaxHeight(0.85f)
                    .testTag("supplier_ledger_dialog"),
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
                            text = supplier.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (isBn) "মহাজন খাতা / হিসাবের খতিয়ান" else "Supplier Ledger History",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Balance Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (liveBalance > 0) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f) else MaterialTheme.appColors.lightGreenTint
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (isBn) "বর্তমান বাকি / দেনা (Balance Due)" else "Net Balance Due to Supplier",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                text = SupplierKhataHelper.formatSupplierBalanceDisplay(liveBalance),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (liveBalance > 0) MaterialTheme.colorScheme.error else MaterialTheme.appColors.successGreen
                            )
                        }

                        Button(
                            onClick = onAddPayment,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen)
                        ) {
                            Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "টাকা দিন" else "Pay")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (isBn) "লেনদেনের ইতিহাস (${entries.size})" else "Transaction Entries (${entries.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Entries List
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (entries.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBn) "কোনো লেনদেনের হিসাব নেই" else "No ledger transactions recorded",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(entries, key = { it.id }) { entry ->
                            val isRefund = SupplierKhataHelper.isSupplierRefundEntry(entry)
                            val isDue = SupplierKhataHelper.isSupplierDueIncrease(entry)
                            val sdf = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
                            val dateStr = remember(entry.datetime) { sdf.format(Date(entry.datetime)) }
                            val entryTint = when {
                                isRefund -> Color(0xFF0369A1)
                                isDue -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.appColors.successGreen
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = when {
                                            isRefund -> Color(0xFF0369A1).copy(alpha = 0.14f)
                                            isDue -> MaterialTheme.colorScheme.errorContainer
                                            else -> MaterialTheme.appColors.lightGreenTint
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = when {
                                                    isRefund -> Icons.Default.ArrowDownward
                                                    isDue -> Icons.Default.Add
                                                    else -> Icons.Default.Remove
                                                },
                                                contentDescription = null,
                                                tint = entryTint,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = when {
                                                isRefund -> if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"
                                                isDue -> if (isBn) "মাল ক্রয় / বাকি বৃদ্ধি" else "Purchase Due / Added"
                                                else -> if (isBn) "টাকা পরিশোধ" else "Payment Made"
                                            },
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                                        )
                                        if (entry.note.isNotBlank()) {
                                            Text(
                                                text = entry.note,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }

                                    Text(
                                        text = (if (isDue || isRefund) "+" else "-") + "₹${String.format(Locale.US, "%.2f", entry.amount)}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = entryTint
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
private fun SupplierTabletDetailPane(
    supplier: Supplier?,
    allEntries: List<LedgerEntry>,
    isBn: Boolean,
    onPay: (Supplier) -> Unit,
    onRefund: ((Supplier) -> Unit)? = null,
    onEdit: (Supplier) -> Unit,
    onDelete: (Supplier) -> Unit,
    onAddSupplier: () -> Unit,
    onEditLedgerEntry: (LedgerEntry) -> Unit = {},
    onDeleteLedgerEntry: (LedgerEntry) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (supplier == null) {
        Box(
            modifier = modifier.padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.People,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (isBn) "হিসাব দেখতে একজন সরবরাহকারী নির্বাচন করুন" else "Select a supplier to inspect details & ledger",
                    style = MaterialTheme.typography.bodyLarge
                )
                Button(
                    onClick = onAddSupplier,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                    modifier = Modifier
                        .adaptiveMaxControlWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isBn) "নতুন সরবরাহকারী" else "Add New Supplier", fontSize = 14.sp)
                }
            }
        }
        return
    }

    val supplierEntries = remember(allEntries, supplier.id) {
        LedgerCalculator.sortForDisplayDescending(
            allEntries.filter {
                it.partyId == supplier.id && (it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank())
            }
        )
    }
    val liveBalance = remember(supplier.id, supplierEntries) {
        LedgerCalculator.calculateSupplierBalance(supplier.id, supplierEntries)
    }

    Column(
        modifier = modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(2.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.appColors.lightGreenTint,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = supplier.name.take(1).uppercase(),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.appColors.successGreen
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = supplier.name,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        if (supplier.phone.isNotBlank()) {
                            Text(
                                text = "📞 ${supplier.phone}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (supplier.address.isNotBlank()) {
                    Text(
                        text = "📍 ${supplier.address}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (supplier.gstin.isNotBlank()) {
                    Text(
                        text = "GSTIN: ${supplier.gstin}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (supplier.notes.isNotBlank()) {
                    Text(
                        text = supplier.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isBn) "বর্তমান বাকি / দেনা" else "Net Balance Due",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = SupplierKhataHelper.formatSupplierBalanceDisplay(liveBalance),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (liveBalance > 0) MaterialTheme.colorScheme.error else MaterialTheme.appColors.successGreen
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onPay(supplier) },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "টাকা দিন" else "Pay", fontSize = 14.sp)
                        }
                        if (onRefund != null) {
                            OutlinedButton(
                                onClick = { onRefund(supplier) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("tablet_refund_supplier_${supplier.id}")
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "রিফান্ড" else "Refund", fontSize = 14.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { onEdit(supplier) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "সম্পাদনা" else "Edit", fontSize = 14.sp)
                        }
                        IconButton(
                            onClick = { onDelete(supplier) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = if (isBn) "লেনদেনের খতিয়ান (${supplierEntries.size})" else "Ledger Entries (${supplierEntries.size})",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (supplierEntries.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isBn) "কোনো লেনদেনের হিসাব নেই" else "No ledger transactions recorded",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(supplierEntries, key = { it.id }) { entry ->
                    val isDue = SupplierKhataHelper.isSupplierDueIncrease(entry)
                    val isRefund = SupplierKhataHelper.isSupplierRefundEntry(entry)
                    val refundPocket = remember(entry.cashSource, isBn, isRefund) {
                        if (isRefund) SupplierKhataHelper.refundPocketLabel(entry.cashSource, isBn) else ""
                    }
                    val sdf = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
                    val dateStr = remember(entry.datetime) { sdf.format(Date(entry.datetime)) }
                    val entryTint = when {
                        isRefund -> Color(0xFF0369A1)
                        isDue -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.appColors.successGreen
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = when {
                                        isRefund -> Color(0xFF0369A1).copy(alpha = 0.14f)
                                        isDue -> MaterialTheme.colorScheme.errorContainer
                                        else -> MaterialTheme.appColors.lightGreenTint
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = when {
                                                isRefund -> Icons.Default.ArrowDownward
                                                isDue -> Icons.Default.Add
                                                else -> Icons.Default.Remove
                                            },
                                            contentDescription = null,
                                            tint = entryTint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            isRefund -> {
                                                val base = if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"
                                                if (refundPocket.isNotBlank()) "$base • $refundPocket" else base
                                            }
                                            isDue -> if (isBn) "মাল ক্রয় / বাকি বৃদ্ধি" else "Purchase Due / Added"
                                            else -> if (isBn) "টাকা পরিশোধ" else "Payment Made"
                                        },
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (entry.note.isNotBlank()) {
                                        Text(
                                            text = entry.note,
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = dateStr,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                    )
                                }
                                Text(
                                    text = (if (isDue || isRefund) "+" else "-") + "₹${String.format(Locale.US, "%.2f", entry.amount)}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = entryTint
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { onEditLedgerEntry(entry) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = if (isBn) "সম্পাদনা" else "Edit Entry",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isBn) "সম্পাদনা" else "Edit", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = { onDeleteLedgerEntry(entry) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = if (isBn) "মুছে ফেলুন" else "Delete Entry",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "মুছে ফেলুন" else "Delete",
                                        fontSize = 12.sp,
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

