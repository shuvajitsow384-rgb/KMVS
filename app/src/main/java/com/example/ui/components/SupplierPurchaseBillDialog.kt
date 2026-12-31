package com.example.ui.components

import android.app.TimePickerDialog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillPhotoHelper
import com.example.util.CashPocketEngine
import com.example.util.ExpiryDetailHelper
import com.example.util.HardwareScannerManager
import com.example.util.ProductPriceUpdate
import com.example.util.PurchaseBillHelper
import com.example.util.PurchaseBillLineDraft
import com.example.util.SupplierCashPaymentPlan
import com.example.util.SupplierCashSource
import com.example.util.SupplierPaymentModeHelper
import com.example.util.SupplierPurchaseBillDraftState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

private data class PendingPurchaseBillSubmit(
    val purchase: Purchase,
    val items: List<PurchaseItem>,
    val supplierPaymentAmt: Double,
    val priceUpdates: Map<String, ProductPriceUpdate>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierPurchaseBillDialog(
    suppliers: List<Supplier>,
    products: List<Product>,
    initialSupplier: Supplier? = null,
    draftState: SupplierPurchaseBillDraftState = SupplierPurchaseBillDraftState(
        isActive = true,
        selectedSupplierId = (initialSupplier ?: suppliers.firstOrNull())?.id,
        selectedSupplierFallback = initialSupplier ?: suppliers.firstOrNull()
    ),
    onDraftChange: ((SupplierPurchaseBillDraftState) -> SupplierPurchaseBillDraftState) -> Unit = {},
    onClearDraft: () -> Unit = {},
    managedCategories: List<String>? = null,
    isSaving: Boolean = false,
    drawerAvailable: Double? = null,
    reserveAvailable: Double? = null,
    onSaveNewProduct: ((Product, (Result<Unit>) -> Unit) -> Unit)? = null,
    onDismissRequest: () -> Unit,
    onOpenNewProduct: (Product) -> Unit = {},
    onSavePurchaseBillWithCashPlan: ((
        purchase: Purchase,
        items: List<PurchaseItem>,
        supplierPaymentAmt: Double,
        priceUpdates: Map<String, ProductPriceUpdate>,
        cashSourcePlan: SupplierCashPaymentPlan?,
        includeOwnerAddedCash: Boolean
    ) -> Unit)? = null,
    onSavePurchaseBill: (
        purchase: Purchase,
        items: List<PurchaseItem>,
        supplierPaymentAmt: Double,
        priceUpdates: Map<String, ProductPriceUpdate>
    ) -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    // Generated once when dialog opens (never regenerated on Save tap) so repeat taps share the exact same ID
    val fallbackBillId = remember { UUID.randomUUID().toString() }
    val stableBillId = draftState.billId.ifBlank { fallbackBillId }

    var supplierDropdownExpanded by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var showDiscardConfirmDialog by remember { mutableStateOf(false) }
    var showBillDatePicker by remember { mutableStateOf(false) }
    val effectiveDrawerAvailable = drawerAvailable?.let { base ->
        if (draftState.isEditMode) {
            PurchaseBillHelper.roundCurrency((base + draftState.editingOriginalDrawerAddBack).coerceAtLeast(0.0))
        } else base
    }
    val effectiveReserveAvailable = reserveAvailable?.let { base ->
        if (draftState.isEditMode) {
            PurchaseBillHelper.roundCurrency((base + draftState.editingOriginalReserveAddBack).coerceAtLeast(0.0))
        } else base
    }
    val initialEditCashPayout = remember(
        draftState.paidVia,
        draftState.paidNowInput,
        draftState.splitCashInput
    ) {
        val rawPaid = PurchaseBillHelper.parseDecimalOrZero(draftState.paidNowInput)
        val canonical = SupplierPaymentModeHelper.normalizeCanonicalMode(draftState.paidVia)
        if (canonical == SupplierPaymentModeHelper.MODE_SPLIT) {
            SupplierPaymentModeHelper.computeSplitFromCash(rawPaid, draftState.splitCashInput).cashAmount
        } else {
            SupplierPaymentModeHelper.extractCashPayout(canonical, rawPaid)
        }
    }
    var hasUserPickedCashSource by remember(stableBillId) { mutableStateOf(false) }
    var selectedCashSource by remember(stableBillId) {
        mutableStateOf(
            if (draftState.isEditMode) {
                CashPocketEngine.resolveInitialEditCashSource(
                    savedCashPocket = draftState.editingOriginalCashPocket,
                    ledgerCashPocket = draftState.editingOriginalCashPocketFromLedger,
                    cashPayout = initialEditCashPayout,
                    effectiveDrawerAvailable = effectiveDrawerAvailable,
                    effectiveReserveAvailable = effectiveReserveAvailable
                )
            } else {
                SupplierCashSource.DRAWER
            }
        )
    }
    LaunchedEffect(
        stableBillId,
        draftState.isEditMode,
        draftState.editingOriginalCashPocket,
        draftState.editingOriginalCashPocketFromLedger,
        effectiveDrawerAvailable,
        effectiveReserveAvailable
    ) {
        if (draftState.isEditMode && !hasUserPickedCashSource) {
            selectedCashSource = CashPocketEngine.resolveInitialEditCashSource(
                savedCashPocket = draftState.editingOriginalCashPocket,
                ledgerCashPocket = draftState.editingOriginalCashPocketFromLedger,
                cashPayout = initialEditCashPayout,
                effectiveDrawerAvailable = effectiveDrawerAvailable,
                effectiveReserveAvailable = effectiveReserveAvailable
            )
        }
    }
    var pendingShortfallSubmit by remember {
        mutableStateOf<Pair<PendingPurchaseBillSubmit, SupplierCashPaymentPlan>?>(null)
    }

    val selectedSupplier = remember(
        suppliers,
        draftState.selectedSupplierId,
        draftState.selectedSupplierFallback,
        initialSupplier
    ) {
        val targetId = draftState.selectedSupplierId
        when {
            targetId != null -> suppliers.find { it.id == targetId } ?: draftState.selectedSupplierFallback
            initialSupplier != null -> suppliers.find { it.id == initialSupplier.id } ?: initialSupplier
            else -> suppliers.firstOrNull()
        }
    }

    val selectedProduct = remember(
        products,
        draftState.selectedProductId,
        draftState.selectedProductFallback
    ) {
        val targetId = draftState.selectedProductId
        if (targetId != null) {
            products.find { it.id == targetId } ?: draftState.selectedProductFallback
        } else {
            draftState.selectedProductFallback
        }
    }

    val billLines = draftState.billLines
    val deliveryCharges = PurchaseBillHelper.parseDecimalOrZero(draftState.deliveryChargesInput)
    val rawSupplierBalance = selectedSupplier?.balance ?: 0.0
    val prevCreditDue = if (
        draftState.isEditMode &&
        !draftState.editingOriginalSupplierId.isNullOrBlank() &&
        selectedSupplier?.id == draftState.editingOriginalSupplierId
    ) {
        PurchaseBillHelper.roundCurrency(rawSupplierBalance - draftState.editingOriginalBillNetDue)
    } else {
        rawSupplierBalance
    }
    val paidNowAmount = PurchaseBillHelper.parseDecimalOrZero(draftState.paidNowInput)

    val totals = remember(billLines, deliveryCharges, prevCreditDue, paidNowAmount) {
        PurchaseBillHelper.computeBillTotals(
            lines = billLines,
            deliveryCharges = deliveryCharges,
            prevCreditDue = prevCreditDue,
            paidNowAmount = paidNowAmount
        )
    }

    val tabletWidth = isTabletWidth()

    fun triggerNewProductFlow(draftProduct: Product) {
        if (onSaveNewProduct != null) {
            onDraftChange { it.copy(pendingNewProductDraft = draftProduct) }
        } else {
            onOpenNewProduct(draftProduct)
        }
    }

    fun handleAttemptClose() {
        if (isSaving) return
        if (draftState.hasUnsavedChanges()) {
            showDiscardConfirmDialog = true
        } else {
            onClearDraft()
            onDismissRequest()
        }
    }

    Dialog(
        onDismissRequest = { handleAttemptClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = !isSaving
        )
    ) {
        BackHandler(enabled = isSaving) {
            // Block hardware/gesture back press while purchase bill is saving
        }
        pendingShortfallSubmit?.let { (pending, plan) ->
            SupplierCashShortfallConfirmDialog(
                plan = plan,
                isBn = isBn,
                onDismiss = { pendingShortfallSubmit = null },
                onConfirm = { confirmedPlan, includeOwnerAdded ->
                    pendingShortfallSubmit = null
                    val resolvedPocket = CashPocketEngine.resolvePrimaryCashPocketKey(
                        paidVia = pending.purchase.paidVia.ifBlank { pending.purchase.paymentMode },
                        amountPaid = pending.purchase.amountPaid,
                        plan = confirmedPlan,
                        selectedSource = selectedCashSource
                    )
                    val purchaseWithPocket = pending.purchase.copy(cashPocket = resolvedPocket)
                    if (onSavePurchaseBillWithCashPlan != null) {
                        onSavePurchaseBillWithCashPlan(
                            purchaseWithPocket,
                            pending.items,
                            pending.supplierPaymentAmt,
                            pending.priceUpdates,
                            confirmedPlan,
                            includeOwnerAdded
                        )
                    } else {
                        onSavePurchaseBill(
                            pending.purchase,
                            pending.items,
                            pending.supplierPaymentAmt,
                            pending.priceUpdates
                        )
                    }
                }
            )
        }
        if (showBarcodeScanner) {
            BarcodeScannerDialog(
                onDismissRequest = { showBarcodeScanner = false },
                onBarcodeScanned = { scannedCode ->
                    showBarcodeScanner = false
                    val cleanCode = scannedCode.trim()
                    val match = com.example.util.HardwareScannerManager.findProductByBarcode(products, cleanCode)
                    if (match != null) {
                        val matchedRecord = if (match.variantBarcode.isNotBlank()) {
                            com.example.util.ProductVariantParser.findMatchingRecord(match.product, variantBarcode = match.variantBarcode)
                        } else null
                        val packQtyMultiplier = when {
                            matchedRecord?.isSecondaryTier == true -> {
                                if (match.product.secondaryUnitRatio > 0.0) match.product.secondaryUnitRatio
                                else matchedRecord.effectivePackQty()
                            }
                            matchedRecord?.isBulkTier == true -> matchedRecord.effectivePackQty()
                            else -> null
                        }
                        onDraftChange {
                            PurchaseBillHelper.applySelectedProductToDraft(
                                draft = it,
                                product = match.product,
                                initialQtyOverride = packQtyMultiplier
                            )
                        }
                        val prodName = match.product.nameEn.ifBlank { match.product.nameBn }
                        val msg = if (matchedRecord?.isSecondaryTier == true && packQtyMultiplier != null) {
                            val qtyLabel = com.example.util.ProductFormValidator.formatCleanNumber(packQtyMultiplier)
                            val baseUnit = match.product.unitType.ifBlank { "piece" }
                            if (isBn) {
                                "প্যাক স্ক্যান হয়েছে: $prodName (${match.unitType} = $qtyLabel $baseUnit)"
                            } else {
                                "Matched pack: $prodName (${match.unitType} = $qtyLabel $baseUnit)"
                            }
                        } else {
                            if (isBn) "পাওয়া গেছে: $prodName" else "Matched: $prodName"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            context,
                            if (isBn) "নতুন বারকোড ($cleanCode) — পণ্য তৈরি করুন" else "Barcode $cleanCode not found — add new product",
                            Toast.LENGTH_SHORT
                        ).show()
                        triggerNewProductFlow(Product(barcode = cleanCode))
                    }
                }
            )
        }

        val pendingNewProd = draftState.pendingNewProductDraft
        if (pendingNewProd != null && onSaveNewProduct != null) {
            AddEditProductDialog(
                initialProduct = pendingNewProd,
                isEditMode = false,
                existingProducts = products,
                managedCategories = managedCategories,
                onSaveProduct = { newProd ->
                    onSaveNewProduct(newProd) { res ->
                        res.onSuccess {
                            onDraftChange { current ->
                                PurchaseBillHelper.applyCreatedProductToDraft(current, newProd)
                            }
                            Toast.makeText(
                                context,
                                if (isBn) "নতুন পণ্য ক্যাটালগে যোগ হয়েছে" else "Product Created",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: "Failed to save product",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                onDismissRequest = {
                    onDraftChange { it.copy(pendingNewProductDraft = null) }
                }
            )
        }

        if (showBillDatePicker) {
            val activeMillis = draftState.billDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            val initialUtcMillis = remember(activeMillis) {
                val localCal = Calendar.getInstance().apply { timeInMillis = activeMillis }
                Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                    clear()
                    set(
                        localCal.get(Calendar.YEAR),
                        localCal.get(Calendar.MONTH),
                        localCal.get(Calendar.DAY_OF_MONTH),
                        0,
                        0,
                        0
                    )
                }.timeInMillis
            }
            val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
            DatePickerDialog(
                onDismissRequest = { showBillDatePicker = false },
                confirmButton = {
                    TextButton(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { pickedUtcMillis ->
                                val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                    timeInMillis = pickedUtcMillis
                                }
                                val mergedCal = Calendar.getInstance().apply {
                                    timeInMillis = activeMillis
                                    set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                    set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                    set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                                }
                                onDraftChange { it.copy(billDateMillis = mergedCal.timeInMillis) }
                            }
                            showBillDatePicker = false
                        }
                    ) {
                        Text(if (isBn) "নির্বাচন" else "Select")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBillDatePicker = false }) {
                        Text(if (isBn) "বাতিল" else "Cancel")
                    }
                }
            ) {
                DatePicker(state = datePickerState)
            }
        }

        if (showDiscardConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showDiscardConfirmDialog = false },
                title = {
                    Text(
                        text = "Discard this bill? / বিল বাতিল করবেন?",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Text(
                        text = if (isBn) {
                            "এই বিলে যোগ করা পণ্য ও তথ্য মুছে ফেলা হবে। / Any items and details entered in this purchase bill will be lost."
                        } else {
                            "Any items and details entered in this purchase bill will be lost."
                        },
                        fontSize = 14.sp,
                        color = appColors.textSecondary
                    )
                },
                dismissButton = {
                    TextButton(
                        onClick = { showDiscardConfirmDialog = false },
                        modifier = Modifier.testTag("purchase_bill_keep_editing_button")
                    ) {
                        Text("Keep editing")
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showDiscardConfirmDialog = false
                            onClearDraft()
                            onDismissRequest()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.dangerAccent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("purchase_bill_confirm_discard_button")
                    ) {
                        Text("Discard")
                    }
                }
            )
        }

        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(if (tabletWidth) Modifier.heightIn(max = 780.dp) else Modifier)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(vertical = 12.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.background,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (draftState.isEditMode) Icons.Default.Edit else Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = appColors.accentMaroon,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (draftState.isEditMode) {
                                        val billShort = stableBillId.takeLast(6).uppercase(Locale.ROOT)
                                        if (isBn) "বিল সম্পাদনা #$billShort" else "Edit Purchase Bill #$billShort"
                                    } else {
                                        if (isBn) "মহাজন ক্রয়ের বিল (Supplier Bill)" else "Supplier Purchase Bill"
                                    },
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (draftState.isEditMode) {
                                    Text(
                                        text = if (isBn) {
                                            "স্টক ও মহাজনের খাতা স্বয়ংক্রিয়ভাবে আপডেট হবে"
                                        } else {
                                            "Stock qty delta & supplier balance adjust automatically"
                                        },
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { handleAttemptClose() },
                            enabled = !isSaving,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("purchase_bill_close_button")
                        ) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                    ) {
                        // Supplier Selector Box
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "মহাজন নির্বাচন:" else "Supplier Account:",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textSecondary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.lightRedTint
                                    ) {
                                        Text(
                                            text = "Prev Credit Due: ₹${PurchaseBillHelper.formatCurrency(totals.prevCreditDue)}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.dangerAccent,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedTextField(
                                        value = selectedSupplier?.let { "${it.name} (${it.phone})" }
                                            ?: (if (isBn) "মহাজন সিলেক্ট করুন" else "Select Supplier"),
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = {
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { supplierDropdownExpanded = true },
                                        enabled = false,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            disabledTextColor = appColors.textPrimary,
                                            disabledBorderColor = appColors.cardBorder,
                                            disabledContainerColor = appColors.elevatedSurface,
                                            disabledTrailingIconColor = appColors.textSecondary
                                        )
                                    )

                                    DropdownMenu(
                                        expanded = supplierDropdownExpanded,
                                        onDismissRequest = { supplierDropdownExpanded = false }
                                    ) {
                                        suppliers.forEach { sup ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text("${sup.name} (${sup.phone}) • Dues: ₹${PurchaseBillHelper.formatCurrency(sup.balance)}")
                                                },
                                                onClick = {
                                                    onDraftChange {
                                                        it.copy(
                                                            selectedSupplierId = sup.id,
                                                            selectedSupplierFallback = sup
                                                        )
                                                    }
                                                    supplierDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                val activeBillMillis = draftState.billDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                                val dateStr = remember(activeBillMillis) {
                                    SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(activeBillMillis))
                                }
                                val timeStr = remember(activeBillMillis) {
                                    SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(activeBillMillis))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showBillDatePicker = true },
                                        enabled = !isSaving,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("purchase_bill_date_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CalendarToday,
                                            contentDescription = if (isBn) "তারিখ পরিবর্তন" else "Change Date",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = dateStr,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val cal = Calendar.getInstance().apply { timeInMillis = activeBillMillis }
                                            TimePickerDialog(
                                                context,
                                                { _, hourOfDay, minute ->
                                                    val updatedCal = Calendar.getInstance().apply {
                                                        timeInMillis = activeBillMillis
                                                        set(Calendar.HOUR_OF_DAY, hourOfDay)
                                                        set(Calendar.MINUTE, minute)
                                                        set(Calendar.SECOND, 0)
                                                        set(Calendar.MILLISECOND, 0)
                                                    }
                                                    onDraftChange { it.copy(billDateMillis = updatedCal.timeInMillis) }
                                                },
                                                cal.get(Calendar.HOUR_OF_DAY),
                                                cal.get(Calendar.MINUTE),
                                                false
                                            ).show()
                                        },
                                        enabled = !isSaving,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(0.85f)
                                            .heightIn(min = 48.dp)
                                            .testTag("purchase_bill_time_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccessTime,
                                            contentDescription = if (isBn) "সময় পরিবর্তন" else "Change Time",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = timeStr,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Upgraded Add Items to Bill Card
                        PurchaseBillAddItemCard(
                            products = products,
                            selectedProduct = selectedProduct,
                            productSearchQuery = draftState.productSearchQuery,
                            isSearchOpen = draftState.isSearchOpen,
                            itemQtyInput = draftState.itemQtyInput,
                            itemCostInput = draftState.itemCostInput,
                            itemMrpInput = draftState.itemMrpInput,
                            itemSellingPriceInput = draftState.itemSellingPriceInput,
                            expiryInputText = draftState.expiryInputText,
                            editingIndex = draftState.editingIndex,
                            billLines = billLines,
                            isBn = isBn,
                            onSearchQueryChange = { next ->
                                onDraftChange { current ->
                                    val curProd = current.selectedProductId?.let { id ->
                                        products.find { it.id == id } ?: current.selectedProductFallback
                                    } ?: current.selectedProductFallback
                                    val currentSelectedName = curProd?.let { it.nameEn.ifBlank { it.nameBn } }
                                    val clearProd = curProd != null && next != currentSelectedName
                                    current.copy(
                                        productSearchQuery = next,
                                        selectedProductId = if (clearProd) null else current.selectedProductId,
                                        selectedProductFallback = if (clearProd) null else current.selectedProductFallback
                                    )
                                }
                            },
                            onSearchOpenChange = { open ->
                                onDraftChange { it.copy(isSearchOpen = open) }
                            },
                            onSelectProduct = { prod ->
                                onDraftChange { PurchaseBillHelper.applySelectedProductToDraft(it, prod) }
                            },
                            onClearSelection = {
                                onDraftChange { current ->
                                    PurchaseBillHelper.resetItemEntryInDraft(current)
                                }
                            },
                            onQtyChange = { nextQty ->
                                onDraftChange { it.copy(itemQtyInput = nextQty) }
                            },
                            onCostChange = { nextCost ->
                                onDraftChange { it.copy(itemCostInput = nextCost) }
                            },
                            onMrpChange = { nextMrp ->
                                onDraftChange { it.copy(itemMrpInput = nextMrp) }
                            },
                            onSellingPriceChange = { nextSell ->
                                onDraftChange { it.copy(itemSellingPriceInput = nextSell) }
                            },
                            onExpiryChange = { nextExp ->
                                onDraftChange { it.copy(expiryInputText = nextExp) }
                            },
                            batchNumberInput = draftState.batchNumberInput,
                            onBatchNumberChange = { nextBatch ->
                                onDraftChange { it.copy(batchNumberInput = nextBatch) }
                            },
                            mfgDateInput = draftState.mfgDateInput,
                            onMfgDateChange = { nextMfg ->
                                onDraftChange { it.copy(mfgDateInput = nextMfg) }
                            },
                            onOpenNewProduct = { prefillName ->
                                triggerNewProductFlow(
                                    if (prefillName.isNotBlank()) Product(nameEn = prefillName) else Product()
                                )
                            },
                            onOpenBarcodeScanner = { showBarcodeScanner = true },
                            onAddOrUpdateLine = { draft ->
                                val targetIndex = draftState.editingIndex
                                if (targetIndex != null && targetIndex in billLines.indices) {
                                    onDraftChange { current ->
                                        val updated = current.billLines.toMutableList()
                                        if (targetIndex in updated.indices) {
                                            updated[targetIndex] = draft
                                        }
                                        PurchaseBillHelper.resetItemEntryInDraft(current.copy(billLines = updated))
                                    }
                                    Toast.makeText(
                                        context,
                                        if (isBn) "আইটেম আপডেট করা হয়েছে" else "Bill item updated",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    onDraftChange { current ->
                                        PurchaseBillHelper.resetItemEntryInDraft(
                                            current.copy(billLines = current.billLines + draft)
                                        )
                                    }
                                    Toast.makeText(
                                        context,
                                        if (isBn) "বিল তালিকায় যোগ হয়েছে" else "Item added to bill",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onEditLine = { idx ->
                                val line = billLines.getOrNull(idx) ?: return@PurchaseBillAddItemCard
                                val prod = products.find { it.id == line.purchaseItem.productId }
                                val fallbackProd = prod ?: Product(
                                    id = line.purchaseItem.productId,
                                    nameEn = line.purchaseItem.productName,
                                    unitType = line.unitType,
                                    costPrice = line.purchaseItem.unitCost,
                                    mrp = line.newMrp,
                                    sellingPrice = line.newSellingPrice
                                )
                                onDraftChange { current ->
                                    current.copy(
                                        selectedProductId = fallbackProd.id,
                                        selectedProductFallback = fallbackProd,
                                        productSearchQuery = line.purchaseItem.productName,
                                        isSearchOpen = false,
                                        itemQtyInput = PurchaseBillHelper.formatQtyInput(line.purchaseItem.quantity, line.unitType).ifEmpty { "1" },
                                        itemCostInput = line.unitCostInput.ifBlank {
                                            PurchaseBillHelper.formatCostNumber(line.purchaseItem.unitCost)
                                        },
                                        itemMrpInput = PurchaseBillHelper.formatInputNumber(line.newMrp),
                                        itemSellingPriceInput = PurchaseBillHelper.formatInputNumber(line.newSellingPrice),
                                        expiryInputText = line.purchaseItem.expiryDate,
                                        batchNumberInput = line.purchaseItem.batchNumber,
                                        mfgDateInput = line.mfgDate,
                                        editingIndex = idx
                                    )
                                }
                            },
                            onCancelEdit = {
                                onDraftChange { PurchaseBillHelper.resetItemEntryInDraft(it) }
                            },
                            onRemoveLine = { idx ->
                                onDraftChange { current ->
                                    if (idx !in current.billLines.indices) return@onDraftChange current
                                    val updatedLines = current.billLines.toMutableList().apply { removeAt(idx) }
                                    val curEditing = current.editingIndex
                                    when {
                                        curEditing == idx -> PurchaseBillHelper.resetItemEntryInDraft(current.copy(billLines = updatedLines))
                                        curEditing != null && curEditing > idx -> current.copy(
                                            billLines = updatedLines,
                                            editingIndex = curEditing - 1
                                        )
                                        else -> current.copy(billLines = updatedLines)
                                    }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Delivery / Other Charges
                        OutlinedTextField(
                            value = draftState.deliveryChargesInput,
                            onValueChange = { raw ->
                                val sanitized = PurchaseBillHelper.sanitizeDecimalInput(raw)
                                onDraftChange { it.copy(deliveryChargesInput = sanitized) }
                            },
                            label = { Text(if (isBn) "পরিবহন / অন্যান্য খরচ (₹)" else "Delivery / Other Charges (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface
                            )
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Payment & Outstanding Summary Box
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.lightGoldTint),
                            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("Payment & Outstanding Calculation:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.warningAccent)
                                Spacer(modifier = Modifier.height(6.dp))

                                SummaryAmountRow(
                                    label = "Goods / Items Subtotal:",
                                    value = "₹${PurchaseBillHelper.formatCurrency(totals.goodsSubtotal)}",
                                    labelColor = appColors.textSecondary,
                                    valueColor = appColors.textPrimary,
                                    fontSize = 11.sp
                                )
                                SummaryAmountRow(
                                    label = "Delivery / Other Charges:",
                                    value = "₹${PurchaseBillHelper.formatCurrency(totals.deliveryCharges)}",
                                    labelColor = appColors.textSecondary,
                                    valueColor = appColors.textPrimary,
                                    fontSize = 11.sp
                                )
                                SummaryAmountRow(
                                    label = "Today's New Purchase Bill:",
                                    value = "₹${PurchaseBillHelper.formatCurrency(totals.todayBillTotal)}",
                                    labelColor = appColors.warningAccent,
                                    valueColor = appColors.warningAccent,
                                    fontSize = 12.sp,
                                    boldLabel = true
                                )
                                SummaryAmountRow(
                                    label = "Previous Credit Balance Due:",
                                    value = "₹${PurchaseBillHelper.formatCurrency(totals.prevCreditDue)}",
                                    labelColor = appColors.dangerAccent,
                                    valueColor = appColors.dangerAccent,
                                    fontSize = 11.sp
                                )

                                Spacer(modifier = Modifier.height(4.dp))
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(appColors.warningAccent.copy(alpha = 0.35f)))
                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Total Payable Outstanding:",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "₹${PurchaseBillHelper.formatCurrency(totals.totalPayableOutstanding)}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.warningAccent,
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            val formatted = PurchaseBillHelper.formatCurrency(totals.todayBillTotal)
                                            onDraftChange { it.copy(paidNowInput = formatted) }
                                        },
                                        label = {
                                            Text(
                                                "Today's Bill (₹${PurchaseBillHelper.formatCurrency(totals.todayBillTotal)})",
                                                fontSize = 10.sp
                                            )
                                        }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            val formatted = PurchaseBillHelper.formatCurrency(totals.totalPayableOutstanding)
                                            onDraftChange { it.copy(paidNowInput = formatted) }
                                        },
                                        label = {
                                            Text(
                                                "Full Outstanding (₹${PurchaseBillHelper.formatCurrency(totals.totalPayableOutstanding)})",
                                                fontSize = 10.sp
                                            )
                                        }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            onDraftChange { it.copy(paidNowInput = "0") }
                                        },
                                        label = { Text("Pay Nothing (Credit All)", fontSize = 10.sp) }
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedTextField(
                                    value = draftState.paidNowInput,
                                    onValueChange = { raw ->
                                        val sanitized = PurchaseBillHelper.sanitizeDecimalInput(
                                            raw = raw,
                                            maxDecimals = PurchaseBillHelper.MAX_PRICE_DECIMALS,
                                            maxIntegerDigits = PurchaseBillHelper.MAX_PAID_INTEGER_DIGITS
                                        )
                                        onDraftChange { it.copy(paidNowInput = sanitized) }
                                    },
                                    label = { Text("Amount Paid Now to Supplier (₹)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = appColors.cardSurface,
                                        unfocusedContainerColor = appColors.cardSurface
                                    )
                                )

                                if (totals.paidNowAmount > 0.005) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    SupplierPaymentModeSelector(
                                        selectedMode = draftState.paidVia,
                                        splitCashInput = draftState.splitCashInput,
                                        totalPaid = totals.paidNowAmount,
                                        isBn = isBn,
                                        includeBank = true,
                                        enabled = !isSaving,
                                        testTagPrefix = "purchase_bill_pay",
                                        selectedCashSource = selectedCashSource,
                                        drawerAvailable = effectiveDrawerAvailable,
                                        reserveAvailable = effectiveReserveAvailable,
                                        onCashSourceSelected = {
                                            hasUserPickedCashSource = true
                                            selectedCashSource = it
                                        },
                                        onModeSelected = { nextMode ->
                                            onDraftChange { it.copy(paidVia = nextMode) }
                                        },
                                        onSplitCashChange = { nextCash ->
                                            onDraftChange { it.copy(splitCashInput = nextCash) }
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Remaining Supplier Due: ₹${PurchaseBillHelper.formatCurrency(totals.remainingSupplierDue)}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.dangerAccent
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Working Bill Photos / Invoice Snapshots (Camera + Multi-Gallery up to 4 + Zoom Preview)
                        BillPhotoAttachmentsSection(
                            photos = draftState.billPhotos,
                            onPhotosChange = { nextPhotos ->
                                onDraftChange { it.copy(billPhotos = nextPhotos) }
                            },
                            isBn = isBn
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = draftState.invoiceNoInput,
                            onValueChange = { nextNote ->
                                onDraftChange { it.copy(invoiceNoInput = nextNote) }
                            },
                            label = { Text("Bill / Invoice No / Note (Optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Bottom Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { handleAttemptClose() },
                            enabled = !isSaving,
                            modifier = Modifier
                                .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("purchase_bill_cancel_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Cancel", fontSize = adaptiveBodySize(14.sp))
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Button(
                            onClick = {
                                if (isSaving) return@Button
                                val sup = selectedSupplier
                                if (sup == null) {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "মহাজন নির্বাচন করুন" else "Please select a supplier",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                if (billLines.isEmpty() && totals.deliveryCharges <= 0.0) {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "কমপক্ষে একটি পণ্য যোগ করুন" else "Please add at least one item to the bill",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val canonicalMode = if (totals.paidNowAmount <= 0.005) {
                                    SupplierPaymentModeHelper.MODE_CREDIT
                                } else {
                                    SupplierPaymentModeHelper.normalizeCanonicalMode(draftState.paidVia)
                                }
                                val finalPaidVia = if (totals.paidNowAmount <= 0.005) {
                                    SupplierPaymentModeHelper.MODE_CREDIT
                                } else if (canonicalMode == SupplierPaymentModeHelper.MODE_SPLIT) {
                                    val splitBreakdown = SupplierPaymentModeHelper.computeSplitFromCash(
                                        totalPaid = totals.paidNowAmount,
                                        cashInput = draftState.splitCashInput
                                    )
                                    if (splitBreakdown.isSplitBlank) {
                                        Toast.makeText(
                                            context,
                                            if (isBn) "স্প্লিট পেমেন্টের জন্য নগদ টাকার পরিমাণ লিখুন" else "Please enter the Cash amount for Split payment",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        return@Button
                                    }
                                    if (splitBreakdown.isCashExceedingTotal) {
                                        Toast.makeText(
                                            context,
                                            if (isBn) "নগদ টাকা মোট পরিশোধের বেশি হতে পারবে না" else "Cash amount cannot exceed total paid",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        return@Button
                                    }
                                    SupplierPaymentModeHelper.formatPaidViaStorage(
                                        selectedMode = canonicalMode,
                                        totalPaid = totals.paidNowAmount,
                                        cashAmount = splitBreakdown.cashAmount
                                    )
                                } else {
                                    canonicalMode
                                }
                                val finalPaymentMode = if (totals.billDueAmount > 0.005) {
                                    SupplierPaymentModeHelper.MODE_CREDIT
                                } else {
                                    canonicalMode
                                }

                                val purchaseId = stableBillId
                                val purchaseObj = Purchase(
                                    id = purchaseId,
                                    datetime = draftState.billDateMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                                    supplierId = sup.id,
                                    supplierName = sup.name,
                                    totalAmount = totals.todayBillTotal,
                                    amountPaid = totals.paidNowAmount,
                                    paidVia = finalPaidVia,
                                    dueAmount = totals.billDueAmount,
                                    previousBalance = totals.prevCreditDue,
                                    paymentMode = finalPaymentMode,
                                    notes = draftState.invoiceNoInput,
                                    billPhotosJson = BillPhotoHelper.encodePhotosToJson(draftState.billPhotos)
                                )
                                val itemsWithPurchaseId = billLines.map { line ->
                                    line.purchaseItem.copy(purchaseId = purchaseId)
                                }
                                val priceUpdates = billLines.associate { line ->
                                    line.purchaseItem.productId to ProductPriceUpdate(
                                        newMrp = line.newMrp.takeIf { it > 0.0 },
                                        newSellingPrice = line.newSellingPrice.takeIf { it > 0.0 },
                                        expiryDate = line.purchaseItem.expiryDate,
                                        mfgDate = line.mfgDate
                                    )
                                }
                                val cashPayout = SupplierPaymentModeHelper.extractCashPayout(
                                    paidVia = finalPaidVia,
                                    totalPaid = totals.paidNowAmount
                                )
                                val initialCashPocketKey = CashPocketEngine.resolvePrimaryCashPocketKey(
                                    paidVia = finalPaidVia,
                                    amountPaid = totals.paidNowAmount,
                                    plan = null,
                                    selectedSource = selectedCashSource
                                )
                                val purchaseObjWithPocket = purchaseObj.copy(cashPocket = initialCashPocketKey)
                                if (cashPayout > 0.005 && effectiveDrawerAvailable != null && effectiveReserveAvailable != null) {
                                    val plan = CashPocketEngine.planSupplierCashPayment(
                                        requestedCash = cashPayout,
                                        drawerAvailable = effectiveDrawerAvailable,
                                        reserveAvailable = effectiveReserveAvailable,
                                        preferredSource = selectedCashSource
                                    )
                                    val needsReserveShortFallback = plan.preferredSource == SupplierCashSource.RESERVE &&
                                        plan.drawerPart > 0.005
                                    if (plan.needsReserveConfirm || plan.needsOwnerAddedOption || needsReserveShortFallback) {
                                        pendingShortfallSubmit = PendingPurchaseBillSubmit(
                                            purchase = purchaseObjWithPocket,
                                            items = itemsWithPurchaseId,
                                            supplierPaymentAmt = totals.paidNowAmount,
                                            priceUpdates = priceUpdates
                                        ) to plan
                                        return@Button
                                    }
                                    val plannedPocketKey = CashPocketEngine.resolvePrimaryCashPocketKey(
                                        paidVia = finalPaidVia,
                                        amountPaid = totals.paidNowAmount,
                                        plan = plan,
                                        selectedSource = selectedCashSource
                                    )
                                    val plannedPurchase = purchaseObjWithPocket.copy(cashPocket = plannedPocketKey)
                                    if (onSavePurchaseBillWithCashPlan != null) {
                                        onSavePurchaseBillWithCashPlan(
                                            plannedPurchase,
                                            itemsWithPurchaseId,
                                            totals.paidNowAmount,
                                            priceUpdates,
                                            plan,
                                            false
                                        )
                                        return@Button
                                    }
                                }
                                if (onSavePurchaseBillWithCashPlan != null) {
                                    onSavePurchaseBillWithCashPlan(
                                        purchaseObjWithPocket,
                                        itemsWithPurchaseId,
                                        totals.paidNowAmount,
                                        priceUpdates,
                                        null,
                                        false
                                    )
                                } else {
                                    onSavePurchaseBill(purchaseObjWithPocket, itemsWithPurchaseId, totals.paidNowAmount, priceUpdates)
                                }
                            },
                            enabled = !isSaving,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("purchase_bill_save_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF881337))
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (draftState.isEditMode) {
                                        if (isBn) "আপডেট হচ্ছে…" else "Updating…"
                                    } else {
                                        if (isBn) "সংরক্ষণ হচ্ছে…" else "Saving…"
                                    },
                                    fontSize = adaptiveBodySize(14.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = if (draftState.isEditMode) {
                                        val amt = PurchaseBillHelper.formatCurrency(totals.todayBillTotal)
                                        if (isBn) "বিল আপডেট করুন (₹$amt)" else "Update Bill (₹$amt)"
                                    } else {
                                        "Save Purchase Bill (₹${PurchaseBillHelper.formatCurrency(totals.todayBillTotal)})"
                                    },
                                    fontSize = adaptiveBodySize(14.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryAmountRow(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    boldLabel: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = fontSize,
            fontWeight = if (boldLabel) FontWeight.Bold else FontWeight.Normal,
            color = labelColor,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1
        )
    }
}
