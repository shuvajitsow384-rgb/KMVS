package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.model.Customer
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.store.StoreInfoManager
import com.example.ui.i18n.LanguageManager
import com.example.ui.model.CartItem
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.TABLET_DIALOG_MAX_WIDTH
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.util.HardwareScannerManager
import com.example.util.PosCreditSaleLogic
import com.example.util.PosKhataBreakdownCalculator
import com.example.util.PosSavingsCalculator
import com.example.util.ReceiptPrinter
import com.example.util.RoundOffCalculator
import com.example.util.RoundOffMode
import com.example.util.SaleCostCalculator
import com.example.util.SmartCashChipCalculator
import com.example.util.SplitPaymentLogic
import com.example.ui.theme.isTabletWidth
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartBottomSheet(
    cartItems: List<CartItem>,
    customers: List<Customer>,
    currentUser: AuthUser?,
    onDismissRequest: () -> Unit,
    onUpdateQuantity: (String, Double) -> Unit,
    onRemoveItem: (String) -> Unit,
    onHoldBill: (Sale, List<SaleItem>) -> Unit,
    onCompleteSale: (Sale, List<SaleItem>, Customer?) -> Unit
) {
    val isBn = LanguageManager.isBengali
    val context = LocalContext.current
    val tabletWidth = isTabletWidth()
    val appColors = MaterialTheme.appColors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Customer Selection
    var selectedCustomer by remember { mutableStateOf<Customer?>(null) }
    var customerDropdownExpanded by remember { mutableStateOf(false) }
    var customerSearchQuery by remember { mutableStateOf("") }
    var showAddCustomerDialog by remember { mutableStateOf(false) }

    // Discount & Round Off
    var discountText by remember { mutableStateOf("0") }
    var isPercentDiscount by remember { mutableStateOf(false) }
    var roundOffMode by remember { mutableStateOf(RoundOffMode.OFF) }
    var roundOffMenuExpanded by remember { mutableStateOf(false) }
    var permissionWarningMessage by remember { mutableStateOf<String?>(null) }

    // Payment Mode: "CASH", "UPI", "SPLIT", "CREDIT"
    var selectedPaymentMode by remember { mutableStateOf("CASH") }
    var cashTenderedText by remember { mutableStateOf("") }
    var splitCashText by remember { mutableStateOf("0") }
    var splitUpiText by remember { mutableStateOf("") }
    var notesText by remember { mutableStateOf("") }
    var isSavingSale by remember { mutableStateOf(false) }
    var sessionCheckoutId by remember { mutableStateOf(UUID.randomUUID().toString()) }
    LaunchedEffect(cartItems.size) {
        if (cartItems.isEmpty() && !isSavingSale) {
            sessionCheckoutId = UUID.randomUUID().toString()
        }
    }

    // Calculations
    val rawSubtotal = com.example.util.BillDiscountCalculator.round2(cartItems.sumOf { it.subtotal })
    val discountVal = discountText.toDoubleOrNull() ?: 0.0
    val calculatedDiscount = com.example.util.BillDiscountCalculator.computeDiscountAmount(
        subtotal = rawSubtotal,
        discountType = if (isPercentDiscount) {
            com.example.util.BillDiscountType.PERCENT
        } else {
            com.example.util.BillDiscountType.AMOUNT
        },
        discountValue = discountVal
    )
    val amountBeforeRound = com.example.util.BillDiscountCalculator.round2((rawSubtotal - calculatedDiscount).coerceAtLeast(0.0))
    val roundOffResult = RoundOffCalculator.calculate(amountBeforeRound, roundOffMode)
    val finalTotal = roundOffResult.finalTotal
    val savingsBreakdown = remember(cartItems.toList(), calculatedDiscount, roundOffResult) {
        PosSavingsCalculator.calculate(
            cartItems = cartItems,
            calculatedDiscount = calculatedDiscount,
            roundOffResult = roundOffResult
        )
    }

    val isSplitMode = selectedPaymentMode.equals(SplitPaymentLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)
    val splitSettlement = remember(splitCashText, splitUpiText, finalTotal) {
        SplitPaymentLogic.resolveSplitSettlement(
            cashInput = splitCashText,
            upiInput = splitUpiText,
            netPayable = finalTotal
        )
    }

    val cashTendered = cashTenderedText.toDoubleOrNull() ?: finalTotal
    val changeAmount = if (isSplitMode) {
        splitSettlement.changeToReturn
    } else {
        (cashTendered - finalTotal).coerceAtLeast(0.0)
    }
    val cashBalanceDue = if (isSplitMode) {
        splitSettlement.dueToKhata
    } else {
        (finalTotal - cashTendered).coerceAtLeast(0.0)
    }
    val hasCashBalanceDue = cashBalanceDue > 0.005

    // Check staff discount permission
    val canDiscount = currentUser == null || currentUser.isPermanentAdmin ||
            currentUser.role == UserRole.ADMIN || currentUser.role == UserRole.STORE_MANAGER ||
            currentUser.canGiveDiscount

    val customerBalance = selectedCustomer?.balance ?: 0.0
    val customerLimit = selectedCustomer?.creditLimit ?: 5000.0
    val addedDuePreview = when {
        selectedPaymentMode == "CREDIT" -> (finalTotal - (cashTenderedText.toDoubleOrNull() ?: 0.0)).coerceAtLeast(0.0)
        isSplitMode -> splitSettlement.dueToKhata
        else -> cashBalanceDue
    }
    val projectedBalance = customerBalance + addedDuePreview
    val isOverCreditLimit = (selectedPaymentMode == "CREDIT" || hasCashBalanceDue) &&
        selectedCustomer != null && projectedBalance > customerLimit

    if (permissionWarningMessage != null) {
        AlertDialog(
            onDismissRequest = { permissionWarningMessage = null },
            title = { Text(if (isBn) "অনুমতি নেই" else "Permission Denied") },
            text = { Text(permissionWarningMessage ?: "") },
            confirmButton = {
                TextButton(onClick = { permissionWarningMessage = null }) {
                    Text(if (isBn) "ঠিক আছে" else "OK")
                }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        sheetMaxWidth = if (tabletWidth) TABLET_DIALOG_MAX_WIDTH else BottomSheetDefaults.SheetMaxWidth,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PointOfSale,
                        contentDescription = null,
                        tint = appColors.infoAccent,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "বিক্রয় বিল ও কার্ট (${cartItems.size})" else "Bill & Checkout (${cartItems.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(onClick = onDismissRequest) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Customer Selector Row
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { customerDropdownExpanded = true }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = appColors.infoAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            val custLabel = selectedCustomer?.name ?: if (isBn) "খুচরা ক্রেতা (Walk-in)" else "Walk-in Customer"
                            Text(
                                text = custLabel,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            if (selectedCustomer != null) {
                                Text(
                                    text = "Ph: ${selectedCustomer?.phone} • ${if (isBn) "বাকি:" else "Due:"} ₹${"%.2f".format(selectedCustomer?.balance ?: 0.0)} (Lim: ₹${"%.0f".format(customerLimit)})",
                                    fontSize = 11.sp,
                                    color = if (isOverCreditLimit) appColors.dangerAccent else appColors.textSecondary
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedCustomer != null) {
                            IconButton(
                                onClick = { selectedCustomer = null },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("sheet_customer_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "গ্রাহক সরান" else "Clear customer",
                                    tint = appColors.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = if (isBn) "পরিবর্তন ▾" else "Change ▾",
                            color = appColors.infoAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                DropdownMenu(
                    expanded = customerDropdownExpanded,
                    onDismissRequest = { customerDropdownExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (isBn) "খুচরা ক্রেতা (Walk-in)" else "Walk-in Customer") },
                        onClick = {
                            selectedCustomer = null
                            customerDropdownExpanded = false
                        }
                    )
                    customers.forEach { customer ->
                        DropdownMenuItem(
                            text = { Text("${customer.name} (${customer.phone}) - Due: ₹${customer.balance.toInt()}") },
                            onClick = {
                                selectedCustomer = customer
                                customerDropdownExpanded = false
                            }
                        )
                    }
                }
            }

            // Credit Limit Warning Banner
            if (isOverCreditLimit) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = appColors.lightRedTint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = appColors.dangerAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "সতর্কতা: ক্রেতার ক্রেডিট সীমা (₹${customerLimit.toInt()}) অতিক্রম করবে!" else "Warning: Customer will exceed credit limit (₹${customerLimit.toInt()})!",
                            color = appColors.dangerAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Cart Items List
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 160.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(cartItems, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val name = if (isBn && item.product.nameBn.isNotBlank()) item.product.nameBn else item.product.nameEn
                                Text(
                                    text = name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "₹${"%.1f".format(item.unitPrice)} / ${item.unitType}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Stepper
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val newQ = item.quantity - 1.0
                                        if (newQ <= 0) onRemoveItem(item.id) else onUpdateQuantity(item.id, newQ)
                                    },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                ) {
                                    Icon(imageVector = Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(14.dp))
                                }

                                val qStr = if (item.quantity % 1.0 == 0.0) "${item.quantity.toInt()}" else "%.1f".format(item.quantity)
                                Text(
                                    text = qStr,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )

                                IconButton(
                                    onClick = { onUpdateQuantity(item.id, item.quantity + 1.0) },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                ) {
                                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Text(
                                text = "₹${"%.2f".format(item.subtotal)}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = appColors.infoAccent
                            )

                            IconButton(
                                onClick = { onRemoveItem(item.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Remove",
                                    tint = appColors.dangerAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Discount Input Row + Round Off chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DisposableEffect(Unit) {
                    onDispose {
                        HardwareScannerManager.setOtherTextFieldFocused("CART_DISCOUNT", false)
                        HardwareScannerManager.setOtherTextFieldFocused("CART_CASH", false)
                    }
                }
                OutlinedTextField(
                    value = discountText,
                    onValueChange = { input ->
                        if (canDiscount) {
                            discountText = input
                        } else {
                            permissionWarningMessage = if (isBn) "শুধুমাত্র অ্যাডমিন বা অনুমোদিত কর্মীরা ডিসকাউন্ট দিতে পারেন।" else "Only Admin or authorized staff can give discounts."
                        }
                    },
                    label = { Text(if (isBn) "ছাড় (Discount)" else "Discount") },
                    prefix = { Text(if (isPercentDiscount) "% " else "₹ ") },
                    trailingIcon = if ((discountText.toDoubleOrNull() ?: 0.0) > 0.005) {
                        {
                            IconButton(
                                onClick = {
                                    discountText = "0"
                                    isPercentDiscount = false
                                },
                                modifier = Modifier.testTag("sheet_discount_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "ছাড় মুছুন" else "Clear discount",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else null,
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged {
                            HardwareScannerManager.setOtherTextFieldFocused("CART_DISCOUNT", it.isFocused)
                        },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )

                FilterChip(
                    selected = !isPercentDiscount,
                    onClick = { isPercentDiscount = false },
                    label = { Text("₹") }
                )
                FilterChip(
                    selected = isPercentDiscount,
                    onClick = { isPercentDiscount = true },
                    label = { Text("%") }
                )

                Box {
                    val deltaText = RoundOffCalculator.formatSignedDelta(roundOffResult.delta, isBn)
                    FilterChip(
                        selected = roundOffResult.isActive,
                        onClick = { roundOffMenuExpanded = true },
                        label = {
                            Text(
                                text = when (roundOffMode) {
                                    RoundOffMode.OFF -> if (isBn) "রাউন্ড" else "Round"
                                    RoundOffMode.NEAREST -> if (roundOffResult.hasNonZeroDelta) deltaText else "₹0"
                                    RoundOffMode.FLOOR -> if (roundOffResult.hasNonZeroDelta) "F $deltaText" else "F ₹0"
                                    RoundOffMode.CEIL -> if (roundOffResult.hasNonZeroDelta) "C $deltaText" else "C ₹0"
                                },
                                fontSize = 11.sp
                            )
                        }
                    )
                    DropdownMenu(
                        expanded = roundOffMenuExpanded,
                        onDismissRequest = { roundOffMenuExpanded = false }
                    ) {
                        RoundOffMode.entries.forEach { modeOpt ->
                            val preview = RoundOffCalculator.calculate(amountBeforeRound, modeOpt)
                            DropdownMenuItem(
                                text = {
                                    val deltaPart = if (modeOpt == RoundOffMode.OFF) "" else " (${RoundOffCalculator.formatSignedDelta(preview.delta, isBn)})"
                                    Text("${modeOpt.label(isBn)}$deltaPart → ₹${PosKhataBreakdownCalculator.formatAmount(preview.finalTotal)}")
                                },
                                onClick = {
                                    roundOffMode = modeOpt
                                    roundOffMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Payment Mode Selector Chips
            Text(
                text = if (isBn) "পেমেন্ট মাধ্যম:" else "Payment Method:",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))

            val storeInfoState by StoreInfoManager.state.collectAsState()
            val visibleModes = remember(storeInfoState.paymentModes) {
                val base = PaymentModeRegistry.visibleModes(storeInfoState.paymentModes)
                val splitOption = com.example.data.model.PaymentModeOption(
                    id = PaymentModeRegistry.ID_SPLIT,
                    nameEn = "Split",
                    nameBn = "নগদ+UPI",
                    behavior = PaymentModeBehavior.CASH_LIKE,
                    isBuiltIn = true,
                    isHidden = false,
                    sortOrder = 2
                )
                val list = mutableListOf<com.example.data.model.PaymentModeOption>()
                var inserted = false
                for (opt in base) {
                    if (!inserted && opt.id == PaymentModeRegistry.ID_CREDIT) {
                        list.add(splitOption)
                        inserted = true
                    }
                    if (!opt.id.equals(PaymentModeRegistry.ID_SPLIT, ignoreCase = true)) {
                        list.add(opt)
                    }
                }
                if (!inserted) list.add(splitOption)
                list
            }
            val selectedBehavior = remember(selectedPaymentMode, storeInfoState.paymentModes, storeInfoState.paymentModeBehaviorHistory) {
                PaymentModeRegistry.resolveBehavior(
                    rawMode = selectedPaymentMode,
                    configuredModes = storeInfoState.paymentModes,
                    behaviorHistory = storeInfoState.paymentModeBehaviorHistory
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val cols = if (visibleModes.size == 4) 4 else 3
                visibleModes.chunked(cols).forEach { rowModes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowModes.forEach { option ->
                            val mode = option.storageKey
                            val isSelected = selectedPaymentMode.equals(mode, ignoreCase = true)
                            val label = when (option.id) {
                                PaymentModeRegistry.ID_CASH -> "💵 ${option.displayLabel(isBn)}"
                                PaymentModeRegistry.ID_UPI -> "📱 ${option.displayLabel(isBn)}"
                                PaymentModeRegistry.ID_SPLIT -> if (isBn) "নগদ+UPI" else "Split"
                                PaymentModeRegistry.ID_CREDIT -> "📖 ${if (isBn) "বাকি (খাতা)" else "Khata"}"
                                else -> option.displayLabel(isBn)
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (option.behavior == PaymentModeBehavior.CREDIT && selectedCustomer == null) {
                                            permissionWarningMessage = if (isBn) "বাকি খাতার জন্য একজন ক্রেতা নির্বাচন করতে হবে।" else "Please select a customer for Khata credit billing."
                                        } else {
                                            selectedPaymentMode = mode
                                            if (mode.equals(SplitPaymentLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)) {
                                                splitCashText = "0"
                                                splitUpiText = SplitPaymentLogic.formatSplitInputValue(finalTotal)
                                            }
                                        }
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isSelected) Color.White else appColors.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        repeat(cols - rowModes.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Payment Mode Specific Details
            when {
                isSplitMode -> {
                    PosSplitPaymentStrip(
                        visible = true,
                        netPayable = finalTotal,
                        splitCashInput = splitCashText,
                        splitUpiInput = splitUpiText,
                        isBn = isBn,
                        onSplitInputsChange = { c, u ->
                            splitCashText = c
                            splitUpiText = u
                        }
                    )
                }

                selectedBehavior == PaymentModeBehavior.CASH_LIKE -> {
                    Column {
                        val smartChips = remember(finalTotal, isBn) {
                            SmartCashChipCalculator.generateChips(
                                netPayable = finalTotal,
                                isCreditMode = false,
                                isBn = isBn
                            )
                        }
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(smartChips, key = { "${it.label}_${it.amount}" }) { chip ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (chip.isExact) appColors.infoTint else appColors.elevatedSurface,
                                    modifier = Modifier
                                        .clickable {
                                            cashTenderedText = if (chip.amount % 1.0 == 0.0) {
                                                "${chip.amount.toInt()}"
                                            } else {
                                                String.format(Locale.US, "%.2f", chip.amount)
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = chip.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (chip.isExact) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (chip.isExact) appColors.infoAccent else appColors.textPrimary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = cashTenderedText,
                                onValueChange = { cashTenderedText = it },
                                label = { Text(if (isBn) "প্রাপ্ত নগদ (₹)" else "Cash Tendered (₹)") },
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged {
                                        HardwareScannerManager.setOtherTextFieldFocused("CART_CASH", it.isFocused)
                                    },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            )
                            val cashCardAccent = if (hasCashBalanceDue) appColors.dangerAccent else appColors.successGreen
                            Card(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (hasCashBalanceDue) appColors.lightRedTint else appColors.lightGreenTint
                                )
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = if (hasCashBalanceDue) {
                                            if (isBn) "বাকি থাকবে:" else "Balance Due:"
                                        } else {
                                            if (isBn) "ফেরত দিতে হবে:" else "Change to Return:"
                                        },
                                        fontSize = 10.sp,
                                        color = cashCardAccent
                                    )
                                    Text(
                                        text = "₹${"%.2f".format(if (hasCashBalanceDue) cashBalanceDue else changeAmount)}",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = cashCardAccent
                                    )
                                }
                            }
                        }
                    }
                }

                selectedBehavior == PaymentModeBehavior.UPI_LIKE -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.infoTint,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Default.QrCode, contentDescription = null, tint = appColors.infoAccent, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                val sheetContext = androidx.compose.ui.platform.LocalContext.current
                                val savedUpiVpa = com.example.data.store.StoreInfoManager
                                    .getReceiptStoreProfile(sheetContext).upiVpa
                                val modeLabel = PaymentModeRegistry.resolveDisplayLabel(
                                    selectedPaymentMode,
                                    isBn,
                                    storeInfoState.paymentModes
                                )
                                Text(
                                    text = if (selectedPaymentMode.equals("UPI", ignoreCase = true)) {
                                        if (isBn) "ইউপিআই কিউআর কোড" else "UPI / QR Payment"
                                    } else {
                                        "$modeLabel (${if (isBn) "ব্যাংক/UPI পরিশোধিত" else "Bank/UPI Paid"})"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = appColors.infoAccent
                                )
                                Text(
                                    text = if (savedUpiVpa.isNotBlank()) {
                                        "ID: $savedUpiVpa"
                                    } else {
                                        if (isBn) "সেটিংস থেকে UPI VPA সেট করুন" else "Set UPI VPA in Settings"
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.infoAccent
                                )
                            }
                        }
                    }
                }

                selectedBehavior == PaymentModeBehavior.CREDIT -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGoldTint,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (isBn) "ক্রেতার খাতায় বকেয়া যোগ হবে: ₹${"%.2f".format(finalTotal)}" else "Entire amount ₹${"%.2f".format(finalTotal)} will be added to Customer Khata",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = appColors.warningAccent
                            )
                            Text(
                                text = "${if (isBn) "বর্তমান বকেয়া:" else "Current Balance:"} ₹${"%.2f".format(customerBalance)} ➔ ${if (isBn) "নতুন বকেয়া:" else "New Balance:"} ₹${"%.2f".format(projectedBalance)}",
                                fontSize = 11.sp,
                                color = appColors.warningAccent
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Net Payable Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2563EB))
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
                            text = if (isBn) "সর্বমোট প্রদেয় টাকা" else "NET PAYABLE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                        Text(
                            text = "₹${"%.2f".format(finalTotal)}",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }

                    if (savingsBreakdown.totalSaved > 0.005) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "${if (isBn) "সাশ্রয়" else "Saved"} ₹${PosKhataBreakdownCalculator.formatAmount(savingsBreakdown.totalSaved)}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Action Buttons: Hold Bill & Complete Sale
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val saleId = UUID.randomUUID().toString()
                        val saleItems = cartItems.map { itToSaleItem(it, saleId) }
                        val heldSale = Sale(
                            id = saleId,
                            datetime = System.currentTimeMillis(),
                            totalAmount = rawSubtotal,
                            discount = calculatedDiscount,
                            finalAmount = finalTotal,
                            paymentMode = "HOLD",
                            customerId = selectedCustomer?.id ?: "",
                            customerName = selectedCustomer?.name ?: (if (isBn) "খুচরা ক্রেতা" else "Walk-in Customer"),
                            isHeld = true,
                            notes = PosCreditSaleLogic.encodeHeldBillNotes(
                                paymentMode = selectedPaymentMode,
                                splitCashAmount = if (isSplitMode) splitSettlement.cashEntered else 0.0,
                                splitUpiAmount = if (isSplitMode) splitSettlement.upiEntered else 0.0
                            ).let { tagNotes ->
                                if (notesText.isBlank()) tagNotes else "$notesText $tagNotes"
                            },
                            staffId = currentUser?.email ?: "",
                            staffName = currentUser?.displayName ?: "Staff",
                            roundOffPaise = roundOffResult.deltaPaise,
                            heldByDeviceId = com.example.ui.screens.StorePreferences.getOrCreateDeviceId(context),
                            heldByDeviceName = com.example.ui.screens.StorePreferences.getDeviceDisplayName()
                        )
                        onHoldBill(heldSale, saleItems)
                    },
                    enabled = !isSavingSale,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(imageVector = Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isBn) "হোল্ড করুন" else "Hold Bill", fontSize = adaptiveBodySize(14.sp))
                }

                Button(
                    enabled = !isSavingSale,
                    onClick = {
                        if (isSavingSale) return@Button
                        val splitCashArg = if (isSplitMode) splitCashText else null
                        val splitUpiArg = if (isSplitMode) splitUpiText else null
                        val rawRecvArg = when {
                            isSplitMode -> null
                            selectedBehavior == PaymentModeBehavior.CREDIT -> cashTenderedText.ifBlank { "0" }
                            else -> cashTenderedText.ifBlank { null }
                        }
                        val validation = PosCreditSaleLogic.validateSaleSubmission(
                            cartNotEmpty = cartItems.isNotEmpty(),
                            paymentMode = selectedPaymentMode,
                            selectedCustomer = selectedCustomer,
                            rawReceivedInput = rawRecvArg,
                            netPayable = finalTotal,
                            allowCreditLimitOverride = true,
                            splitCashInput = splitCashArg,
                            splitUpiInput = splitUpiArg
                        )
                        when (validation) {
                            is PosCreditSaleLogic.PayValidationResult.MissingCustomerForCredit -> {
                                permissionWarningMessage = validation.localizedMessage(isBn)
                                return@Button
                            }
                            is PosCreditSaleLogic.PayValidationResult.Valid -> {
                                isSavingSale = true
                                val resolved = validation.resolvedPayment
                                val saleId = sessionCheckoutId
                                val saleItems = cartItems.map { itToSaleItem(it, saleId) }
                                val finalNotes = if (resolved.effectivePaymentMode.equals(SplitPaymentLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)) {
                                    SplitPaymentLogic.encodeSplitNotes(
                                        existingNotes = notesText,
                                        cashApplied = splitSettlement.cashAppliedToSale,
                                        upiApplied = splitSettlement.upiAppliedToSale
                                    )
                                } else {
                                    notesText
                                }
                                val sale = Sale(
                                    id = saleId,
                                    datetime = System.currentTimeMillis(),
                                    totalAmount = rawSubtotal,
                                    discount = calculatedDiscount,
                                    finalAmount = finalTotal,
                                    paymentMode = resolved.effectivePaymentMode,
                                    customerId = selectedCustomer?.id ?: "",
                                    customerName = selectedCustomer?.name ?: (if (isBn) "খুচরা ক্রেতা" else "Walk-in Customer"),
                                    isHeld = false,
                                    notes = finalNotes,
                                    receivedAmount = resolved.receivedAmount,
                                    dueAmount = resolved.dueAmount,
                                    previousBalance = customerBalance,
                                    staffId = currentUser?.email ?: "",
                                    staffName = currentUser?.displayName ?: "Staff",
                                    needsSync = true,
                                    roundOffPaise = roundOffResult.deltaPaise,
                                    createdByDeviceId = StorePreferences.getOrCreateDeviceId(context),
                                    createdByDeviceName = StorePreferences.getDeviceDisplayName()
                                )
                                onCompleteSale(sale, saleItems, selectedCustomer)
                            }
                            else -> Unit
                        }
                    },
                    modifier = Modifier
                        .weight(1.6f)
                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                        .testTag("complete_sale_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF15803D),
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = when {
                            isSavingSale -> if (isBn) "সংরক্ষণ হচ্ছে..." else "Saving..."
                            else -> if (isBn) "✓ বিল সম্পন্ন ও প্রিন্ট" else "✓ Complete & Print"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = adaptiveBodySize(14.sp)
                    )
                }
            }
        }
    }
}

private fun itToSaleItem(cartItem: CartItem, saleId: String): SaleItem {
    val raw = SaleItem(
        id = UUID.randomUUID().toString(),
        saleId = saleId,
        productId = cartItem.product.id,
        productNameEn = cartItem.product.nameEn,
        productNameBn = cartItem.product.nameBn,
        unitType = cartItem.unitType,
        quantity = cartItem.quantity,
        unitPrice = cartItem.unitPrice,
        costPrice = cartItem.costPrice,
        subtotal = com.example.util.BillDiscountCalculator.round2(cartItem.subtotal),
        totalCost = cartItem.costPrice * cartItem.quantity,
        mrp = cartItem.mrp,
        variantBarcode = cartItem.variantBarcode
    )
    return SaleCostCalculator.normalizeSaleItem(raw, cartItem.product)
}
