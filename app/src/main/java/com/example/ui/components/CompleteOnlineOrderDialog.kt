package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Customer
import com.example.data.model.CustomerAccountLink
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Product
import com.example.data.store.StoreInfoManager
import com.example.ui.theme.appColors
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillDiscountCalculator
import com.example.util.BillDiscountType
import com.example.util.CompleteOrderCheckoutLogic
import com.example.util.DeliveryChargePolicy
import com.example.util.ExcessCashAction
import com.example.util.OnlineOrderCompletionRequest
import com.example.util.OnlineOrderSaleHelper
import com.example.util.OrderPaymentChoice
import com.example.util.OrderPricingBreakdown
import com.example.util.OrderRoundOffMode
import com.example.util.OrderSettlementEvaluation
import com.example.util.OrderStockShortage
import com.example.util.PosCartLogic
import com.example.util.QrCodeGenerator
import com.example.util.SplitUpfrontMethod
import com.example.util.UpiQrUrlBuilder
import com.example.util.WebChargeMismatchChoice
import com.example.ui.screens.StorePreferences
import java.util.Locale

private enum class OwnerPinApprovalTarget {
    DISCOUNT,
    BELOW_COST,
    CREDIT_LIMIT
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompleteOnlineOrderDialog(
    order: OnlineOrder,
    products: List<Product>,
    customers: List<Customer>,
    isBn: Boolean,
    isSubmitting: Boolean,
    isOwnerOrAdmin: Boolean,
    approverDisplayName: String,
    ownerPinEnabled: Boolean,
    ownerPin: String,
    maxDiscountWithoutApprovalPct: Int,
    printedSlipAmountPaise: Long?,
    isReprintingSlip: Boolean = false,
    preselectedCustomer: Customer? = null,
    approvedCustomerAccounts: List<CustomerAccountLink> = emptyList(),
    onDismiss: () -> Unit,
    onAddNewCustomer: () -> Unit,
    onReprintSlip: (updatedOrder: OnlineOrder, payablePaise: Long) -> Unit,
    onLogApproval: (action: String) -> Unit = {},
    onConfirmComplete: (request: OnlineOrderCompletionRequest, printFinalBill: Boolean) -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val storeInfoState by StoreInfoManager.state.collectAsState()
    val storeProfile = remember(context, storeInfoState) {
        StoreInfoManager.getReceiptStoreProfile(context)
    }
    val customExtraModes = remember(storeInfoState.paymentModes) {
        PaymentModeRegistry.visibleModes(storeInfoState.paymentModes).filter { !it.isBuiltIn }
    }
    val productMap = remember(products) { products.associateBy { it.id } }

    val linkedOnlineCustomer = remember(order.customerId, approvedCustomerAccounts, customers) {
        val uid = order.customerId.trim()
        if (uid.isBlank()) null
        else {
            val link = approvedCustomerAccounts.firstOrNull { it.uid == uid && it.isApproved }
            if (link != null) customers.firstOrNull { it.id == link.linkedCustomerId } else null
        }
    }

    val stockShortages = remember(order, productMap) {
        CompleteOrderCheckoutLogic.findStockShortages(order, productMap)
    }
    val subtotalPaise = remember(order.id, order.totalAmount, order.items) {
        CompleteOrderCheckoutLogic.computeOrderSubtotalPaise(order)
    }
    val totalCostPaise = remember(order.id, order.items, productMap) {
        CompleteOrderCheckoutLogic.computeOrderTotalCostPaise(order, productMap)
    }

    // Pricing & Round-off state (default Nearest Rs1)
    var discountType by remember(order.id) { mutableStateOf(BillDiscountType.AMOUNT) }
    var discountInput by remember(order.id) { mutableStateOf("") }
    var roundOffMode by remember(order.id) { mutableStateOf(OrderRoundOffMode.NEAREST_1) }
    var selectedDiscountReason by remember(order.id) { mutableStateOf("") }
    var customOtherReason by remember(order.id) { mutableStateOf("") }

    // Delivery charge policy & Owner/Admin-only per-order override state
    val deliveryPolicy = remember(order.id, context) {
        DeliveryChargePolicy(
            enabled = StorePreferences.isDeliveryChargeEnabled(context),
            chargePaise = StorePreferences.getDeliveryChargePaise(context),
            freeAbovePaise = StorePreferences.getFreeDeliveryAbovePaise(context)
        )
    }
    var deliveryOverrideActive by remember(order.id) { mutableStateOf(false) }
    var deliveryOverrideInput by remember(order.id) { mutableStateOf("") }
    var deliveryOverrideReason by remember(order.id) { mutableStateOf("") }
    var webChargeMismatchChoice by remember(order.id) { mutableStateOf(WebChargeMismatchChoice.USE_WEB_LOCKED) }

    // Payment method state (NO default selection!)
    var selectedChoice by remember(order.id) { mutableStateOf<OrderPaymentChoice?>(null) }
    var cashReceivedInput by remember(order.id) { mutableStateOf("") }
    var putCashShortfallOnKhata by remember(order.id) { mutableStateOf(false) }
    var excessCashAction by remember(order.id) { mutableStateOf(ExcessCashAction.RETURN_CHANGE) }
    var splitUpfrontMethod by remember(order.id) { mutableStateOf(SplitUpfrontMethod.CASH) }
    var splitUpfrontInput by remember(order.id) { mutableStateOf("") }
    var upiReceivedConfirmed by remember(order.id) { mutableStateOf(false) }
    var utrLast4 by remember(order.id) { mutableStateOf("") }

    // Linked / selected Khata customer (auto-linked by phone number for Credit, Split, & Cash excess/shortfall)
    var selectedCustomer by remember(order.id, linkedOnlineCustomer?.id) {
        mutableStateOf(
            preselectedCustomer
                ?: linkedOnlineCustomer
                ?: OnlineOrderSaleHelper.findMatchingKhataCustomer(order, customers)
        )
    }
    var customerSearch by remember(order.id) { mutableStateOf("") }

    // Owner/Admin approval & override gates
    var pinApprovedDiscountPaise by remember(order.id) { mutableStateOf(-1L) }
    var pinApprovedByLabel by remember(order.id) { mutableStateOf("") }
    var belowCostOverrideChecked by remember(order.id) { mutableStateOf(false) }
    var pinApprovedBelowCostPayable by remember(order.id) { mutableStateOf(-1L) }
    var creditLimitOverrideChecked by remember(order.id) { mutableStateOf(false) }
    var pinApprovedCreditLimitForDue by remember(order.id) { mutableStateOf(-1L) }
    var activePinTarget by remember(order.id) { mutableStateOf<OwnerPinApprovalTarget?>(null) }

    // Print final bill toggle (default ON) & synchronous double-tap lock
    var printFinalBill by remember(order.id) { mutableStateOf(true) }
    var localSubmitting by remember(order.id) { mutableStateOf(false) }

    LaunchedEffect(isSubmitting) {
        if (!isSubmitting) {
            localSubmitting = false
        }
    }
    LaunchedEffect(preselectedCustomer) {
        if (preselectedCustomer != null) {
            selectedCustomer = preselectedCustomer
        }
    }

    val parsedDeliveryOverridePaise: Long? = remember(
        deliveryOverrideActive,
        deliveryOverrideInput,
        isOwnerOrAdmin
    ) {
        if (!deliveryOverrideActive || !isOwnerOrAdmin) null
        else CompleteOrderCheckoutLogic.parseNonNegativeRupeesToPaise(
            deliveryOverrideInput.ifBlank { "0" }
        ) ?: 0L
    }

    val pricing = remember(
        subtotalPaise,
        totalCostPaise,
        discountType,
        discountInput,
        roundOffMode,
        maxDiscountWithoutApprovalPct,
        order.isDeliveryOrder,
        order.chargeSource,
        order.deliveryChargePaise,
        order.freeDeliveryApplied,
        order.itemsSubtotalPaise,
        deliveryPolicy,
        parsedDeliveryOverridePaise,
        deliveryOverrideReason,
        isOwnerOrAdmin,
        webChargeMismatchChoice
    ) {
        CompleteOrderCheckoutLogic.calculatePricing(
            subtotalPaise = subtotalPaise,
            totalCostPaise = totalCostPaise,
            discountType = discountType,
            rawDiscountInput = discountInput,
            roundOffMode = roundOffMode,
            maxDiscountWithoutApprovalPct = maxDiscountWithoutApprovalPct,
            isDeliveryOrder = order.isDeliveryOrder,
            deliveryPolicy = deliveryPolicy,
            deliveryOverridePaise = parsedDeliveryOverridePaise,
            deliveryOverrideReason = deliveryOverrideReason,
            isOwnerOrAdminOverrideAllowed = isOwnerOrAdmin,
            chargeSource = order.chargeSource,
            lockedDeliveryChargePaise = if (order.isWebChargeLocked) order.deliveryChargePaise else null,
            lockedFreeDeliveryApplied = order.freeDeliveryApplied,
            orderItemsSubtotalPaiseForExpectedCheck = if (order.itemsSubtotalPaise > 0L) order.itemsSubtotalPaise else subtotalPaise,
            webChargeMismatchChoice = webChargeMismatchChoice
        )
    }
    val deliveryOverrideNeedsReason = pricing.isDeliveryChargeOverridden && deliveryOverrideReason.trim().isEmpty()

    LaunchedEffect(order.id, pricing.hasWebChargeMismatch) {
        if (pricing.hasWebChargeMismatch) {
            val mismatchMsg = CompleteOrderCheckoutLogic.formatWebChargeMismatchMessage(
                webChargePaise = pricing.webLockedDeliveryChargePaise,
                expectedChargePaise = pricing.expectedDeliveryChargePaise,
                isBn = false
            )
            val ref = order.orderNumber.ifBlank { order.id }
            onLogApproval("Delivery charge mismatch on Order #$ref — $mismatchMsg")
        }
    }

    // Reset PIN/override approvals if values become stricter
    LaunchedEffect(pricing.payablePaise) {
        if (pinApprovedBelowCostPayable >= 0L && pricing.payablePaise < pinApprovedBelowCostPayable) {
            pinApprovedBelowCostPayable = -1L
            belowCostOverrideChecked = false
        }
        // Reset UPI confirmation whenever payable changes so staff re-verify exact QR amount
        upiReceivedConfirmed = false
    }
    LaunchedEffect(pricing.discountPaise) {
        if (pinApprovedDiscountPaise >= 0L && pricing.discountPaise > pinApprovedDiscountPaise) {
            pinApprovedDiscountPaise = -1L
        }
    }

    val isDiscountApproved = !pricing.requiresDiscountApproval ||
        isOwnerOrAdmin ||
        (pinApprovedDiscountPaise >= pricing.discountPaise && pinApprovedDiscountPaise > 0L)

    val isBelowCostOverrideApproved = !pricing.isBelowCost ||
        (isOwnerOrAdmin && belowCostOverrideChecked) ||
        (pinApprovedBelowCostPayable >= 0L && pricing.payablePaise >= pinApprovedBelowCostPayable)

    val canViewLossAmount = isOwnerOrAdmin ||
        (pinApprovedBelowCostPayable >= 0L && pricing.payablePaise >= pinApprovedBelowCostPayable)

    // Pre-evaluate due for credit-limit PIN check
    val provisionalSettlement = remember(
        pricing,
        selectedChoice,
        selectedCustomer,
        cashReceivedInput,
        putCashShortfallOnKhata,
        splitUpfrontMethod,
        splitUpfrontInput,
        excessCashAction,
        upiReceivedConfirmed,
        storeProfile.upiVpa,
        isDiscountApproved,
        isBelowCostOverrideApproved,
        isOwnerOrAdmin,
        creditLimitOverrideChecked,
        pinApprovedCreditLimitForDue
    ) {
        val baseEval = CompleteOrderCheckoutLogic.evaluateSettlement(
            pricing = pricing,
            paymentChoice = selectedChoice,
            selectedCustomer = selectedCustomer,
            cashReceivedInput = cashReceivedInput,
            putCashShortfallOnKhata = putCashShortfallOnKhata,
            splitUpfrontMethod = splitUpfrontMethod,
            splitUpfrontInput = splitUpfrontInput,
            excessCashAction = excessCashAction,
            upiReceivedConfirmed = upiReceivedConfirmed,
            upiVpaConfigured = UpiQrUrlBuilder.isValidUpiVpa(storeProfile.upiVpa),
            isDiscountApproved = isDiscountApproved,
            isBelowCostOverrideApproved = isBelowCostOverrideApproved,
            isCreditLimitOverrideApproved = false
        )
        val isCreditApproved = !baseEval.isOverCreditLimit ||
            (isOwnerOrAdmin && creditLimitOverrideChecked) ||
            (pinApprovedCreditLimitForDue >= baseEval.dueToKhataPaise && pinApprovedCreditLimitForDue > 0L)
        if (isCreditApproved && baseEval.isOverCreditLimit) {
            CompleteOrderCheckoutLogic.evaluateSettlement(
                pricing = pricing,
                paymentChoice = selectedChoice,
                selectedCustomer = selectedCustomer,
                cashReceivedInput = cashReceivedInput,
                putCashShortfallOnKhata = putCashShortfallOnKhata,
                splitUpfrontMethod = splitUpfrontMethod,
                splitUpfrontInput = splitUpfrontInput,
                excessCashAction = excessCashAction,
                upiReceivedConfirmed = upiReceivedConfirmed,
                upiVpaConfigured = UpiQrUrlBuilder.isValidUpiVpa(storeProfile.upiVpa),
                isDiscountApproved = isDiscountApproved,
                isBelowCostOverrideApproved = isBelowCostOverrideApproved,
                isCreditLimitOverrideApproved = true
            )
        } else {
            baseEval
        }
    }

    val isCreditOverrideApproved = !provisionalSettlement.isOverCreditLimit ||
        (isOwnerOrAdmin && creditLimitOverrideChecked) ||
        (pinApprovedCreditLimitForDue >= provisionalSettlement.dueToKhataPaise && pinApprovedCreditLimitForDue > 0L)

    val busy = isSubmitting || localSubmitting
    val orderRef = order.orderNumber.ifBlank { order.id }
    val orderLabel = OnlineOrderSaleHelper.formatOnlineOrderLabel(orderRef)
    val showReprintSlip = printedSlipAmountPaise != null && printedSlipAmountPaise != pricing.payablePaise

    val filteredCustomers = remember(customers, customerSearch) {
        val q = customerSearch.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            customers.take(16)
        } else {
            customers.filter {
                it.name.lowercase(Locale.ROOT).contains(q) ||
                    it.phone.lowercase(Locale.ROOT).contains(q)
            }.take(16)
        }
    }

    val effectiveDiscountReason = remember(selectedDiscountReason, customOtherReason, pricing.hasDiscount) {
        if (!pricing.hasDiscount || selectedDiscountReason.isBlank()) ""
        else if (selectedDiscountReason == "Other" && customOtherReason.isNotBlank()) {
            "Other: ${customOtherReason.trim()}"
        } else {
            selectedDiscountReason
        }
    }

    val effectiveApprovedBy = remember(
        pricing.requiresDiscountApproval,
        pricing.isBelowCost,
        provisionalSettlement.isOverCreditLimit,
        isOwnerOrAdmin,
        approverDisplayName,
        pinApprovedByLabel
    ) {
        val anyApprovalNeeded = pricing.requiresDiscountApproval ||
            pricing.isBelowCost ||
            provisionalSettlement.isOverCreditLimit
        if (!anyApprovalNeeded) {
            ""
        } else if (isOwnerOrAdmin) {
            approverDisplayName.ifBlank { "Owner/Admin" }
        } else {
            pinApprovedByLabel.ifBlank { "Owner PIN" }
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = appColors.cardSurface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 560.dp)
                .heightIn(max = 780.dp)
                .imePadding()
                .testTag("complete_online_order_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // --- Sticky Header ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "অর্ডার সম্পন্ন ও বিল তৈরি" else "Complete Order & Record Sale",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = "$orderLabel • ${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.payablePaise)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.successGreen,
                            modifier = Modifier.testTag("complete_order_header_payable")
                        )
                    }
                    IconButton(
                        onClick = { if (!busy) onDismiss() },
                        enabled = !busy,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                            tint = appColors.textSecondary
                        )
                    }
                }
                HorizontalDivider(color = appColors.divider)

                // --- Scrollable Body ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Stock Shortage Warning Card (if any item stock < ordered qty)
                    if (stockShortages.isNotEmpty()) {
                        StockShortageWarningCard(
                            shortages = stockShortages,
                            isBn = isBn
                        )
                    }

                    // 2. Reprint Slip Card (if delivery slip was printed with a different amount)
                    if (showReprintSlip && printedSlipAmountPaise != null) {
                        ReprintSlipMismatchBanner(
                            printedPaise = printedSlipAmountPaise,
                            currentPayablePaise = pricing.payablePaise,
                            isBn = isBn,
                            isReprinting = isReprintingSlip,
                            enabled = !busy && !isReprintingSlip,
                            onReprint = {
                                val updatedOrder = order.copy(
                                    discountType = if (pricing.hasDiscount) discountType.storageKey else "",
                                    discountValue = if (pricing.hasDiscount) {
                                        CompleteOrderCheckoutLogic.paiseToRupees(pricing.discountInputValuePaiseOrBps)
                                    } else 0.0,
                                    discountAmount = CompleteOrderCheckoutLogic.paiseToRupees(pricing.discountPaise),
                                    deliveryChargePaise = pricing.deliveryChargePaise,
                                    deliveryChargeWaiveReason = pricing.deliveryChargeOverrideReason,
                                    roundOffPaise = pricing.roundOffPaise,
                                    finalTotal = CompleteOrderCheckoutLogic.paiseToRupees(pricing.payablePaise)
                                )
                                onReprintSlip(updatedOrder, pricing.payablePaise)
                            }
                        )
                    }

                    // 3. Totals, Round-off, Delivery Charge & Discount Card
                    PricingAndDiscountSection(
                        pricing = pricing,
                        discountType = discountType,
                        discountInput = discountInput,
                        roundOffMode = roundOffMode,
                        selectedReason = selectedDiscountReason,
                        customOtherReason = customOtherReason,
                        deliveryOverrideActive = deliveryOverrideActive,
                        deliveryOverrideInput = deliveryOverrideInput,
                        deliveryOverrideReason = deliveryOverrideReason,
                        isBn = isBn,
                        enabled = !busy,
                        isOwnerOrAdmin = isOwnerOrAdmin,
                        approverDisplayName = approverDisplayName,
                        ownerPinEnabled = ownerPinEnabled,
                        isDiscountApproved = isDiscountApproved,
                        canViewLossAmount = canViewLossAmount,
                        belowCostOverrideChecked = belowCostOverrideChecked,
                        isBelowCostOverrideApproved = isBelowCostOverrideApproved,
                        onDiscountTypeChange = { newType ->
                            if (discountType != newType) {
                                discountInput = CompleteOrderCheckoutLogic.convertDiscountInputOnModeSwitch(
                                    currentInput = discountInput,
                                    fromType = discountType,
                                    toType = newType,
                                    subtotalPaise = subtotalPaise
                                )
                                discountType = newType
                            }
                        },
                        onDiscountInputChange = { raw ->
                            if (CompleteOrderCheckoutLogic.isAcceptableDecimalInput(raw)) {
                                discountInput = raw
                            }
                        },
                        onRoundOffModeChange = { roundOffMode = it },
                        onReasonSelected = { reason ->
                            selectedDiscountReason = if (selectedDiscountReason == reason) "" else reason
                        },
                        onCustomOtherReasonChange = { customOtherReason = it.take(40) },
                        onWaiveDeliveryCharge = {
                            if (isOwnerOrAdmin) {
                                deliveryOverrideActive = true
                                deliveryOverrideInput = "0"
                            }
                        },
                        onEditDeliveryCharge = {
                            if (isOwnerOrAdmin) {
                                deliveryOverrideActive = true
                                deliveryOverrideInput = if (pricing.autoDeliveryChargePaise % 100L == 0L) {
                                    (pricing.autoDeliveryChargePaise / 100L).toString()
                                } else {
                                    CompleteOrderCheckoutLogic.formatPaisePlain(pricing.autoDeliveryChargePaise)
                                }
                            }
                        },
                        onResetDeliveryCharge = {
                            deliveryOverrideActive = false
                            deliveryOverrideInput = ""
                            deliveryOverrideReason = ""
                        },
                        onDeliveryOverrideInputChange = { raw ->
                            if (CompleteOrderCheckoutLogic.isAcceptableDecimalInput(raw)) {
                                deliveryOverrideInput = raw
                            }
                        },
                        onDeliveryOverrideReasonChange = { deliveryOverrideReason = it.take(60) },
                        onWebChargeMismatchChoiceChange = { choice ->
                            if (isOwnerOrAdmin) {
                                webChargeMismatchChoice = choice
                                deliveryOverrideActive = false
                                deliveryOverrideInput = ""
                                deliveryOverrideReason = ""
                                val chosenLabel = if (choice == WebChargeMismatchChoice.USE_EXPECTED_SETTINGS) {
                                    "Expected (${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.expectedDeliveryChargePaise)})"
                                } else {
                                    "Web locked (${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.webLockedDeliveryChargePaise)})"
                                }
                                onLogApproval("Delivery charge mismatch resolved by $approverDisplayName on Order #$orderRef: selected $chosenLabel")
                            }
                        },
                        onRequestDiscountPinApproval = {
                            activePinTarget = OwnerPinApprovalTarget.DISCOUNT
                        },
                        onToggleBelowCostOverride = { checked ->
                            belowCostOverrideChecked = checked
                        },
                        onRequestBelowCostPinOverride = {
                            activePinTarget = OwnerPinApprovalTarget.BELOW_COST
                        }
                    )

                    // 4. Customer Khata Preference Info Banner (does NOT auto-select payment method)
                    if (order.prefersKhataCredit) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightGoldTint,
                            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("order_prefers_khata_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = appColors.warningAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isBn) {
                                        "গ্রাহক খাতা (বাকি) থেকে পেমেন্টের অনুরোধ করেছেন — নিচে থেকে মাধ্যম বেছে নিন।"
                                    } else {
                                        "Customer requested Khata credit — choose a payment method below to continue."
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.warningAccent
                                )
                            }
                        }
                    }

                    // 5. Payment Method Selector (No default selection!)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isBn) "পেমেন্ট মাধ্যম নির্বাচন করুন *" else "Select Payment Method *",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selectedChoice == null) appColors.navyPrimary else appColors.textPrimary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OrderPaymentOptionChip(
                                label = if (isBn) "নগদ" else "Cash",
                                icon = Icons.Default.Payments,
                                selected = selectedChoice is OrderPaymentChoice.Cash,
                                activeColor = appColors.successGreen,
                                enabled = !busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("complete_mode_cash"),
                                onClick = {
                                    selectedChoice = OrderPaymentChoice.Cash
                                    putCashShortfallOnKhata = false
                                    excessCashAction = ExcessCashAction.RETURN_CHANGE
                                }
                            )
                            OrderPaymentOptionChip(
                                label = "UPI",
                                icon = Icons.Default.QrCode2,
                                selected = selectedChoice is OrderPaymentChoice.Upi,
                                activeColor = appColors.infoAccent,
                                enabled = !busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("complete_mode_upi"),
                                onClick = {
                                    selectedChoice = OrderPaymentChoice.Upi
                                    upiReceivedConfirmed = false
                                }
                            )
                            OrderPaymentOptionChip(
                                label = if (isBn) "খাতা (বাকি)" else "Credit",
                                icon = Icons.Default.AccountBalanceWallet,
                                selected = selectedChoice is OrderPaymentChoice.Credit,
                                activeColor = appColors.dangerAccent,
                                enabled = !busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("complete_mode_credit"),
                                onClick = {
                                    selectedChoice = OrderPaymentChoice.Credit
                                }
                            )
                            OrderPaymentOptionChip(
                                label = if (isBn) "স্প্লিট" else "Split",
                                icon = Icons.Default.CallSplit,
                                selected = selectedChoice is OrderPaymentChoice.Split,
                                activeColor = Color(0xFF7C3AED),
                                enabled = !busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("complete_mode_split"),
                                onClick = {
                                    selectedChoice = OrderPaymentChoice.Split
                                    upiReceivedConfirmed = false
                                    excessCashAction = ExcessCashAction.RETURN_CHANGE
                                }
                            )
                        }

                        if (customExtraModes.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                customExtraModes.forEach { mode ->
                                    val choice = OrderPaymentChoice.Custom(
                                        storageKey = mode.storageKey,
                                        label = mode.displayLabel(isBn)
                                    )
                                    val isSel = (selectedChoice as? OrderPaymentChoice.Custom)
                                        ?.storageKey?.equals(mode.storageKey, ignoreCase = true) == true
                                    val accent = if (mode.behavior == PaymentModeBehavior.CASH_LIKE) {
                                        appColors.successGreen
                                    } else {
                                        appColors.infoAccent
                                    }
                                    OrderPaymentOptionChip(
                                        label = mode.displayLabel(isBn),
                                        icon = Icons.Default.AccountBalance,
                                        selected = isSel,
                                        activeColor = accent,
                                        enabled = !busy,
                                        modifier = Modifier.testTag("complete_mode_${mode.id}"),
                                        onClick = { selectedChoice = choice }
                                    )
                                }
                            }
                        }
                    }

                    // 6. Payment Method Specific Panels
                    when (selectedChoice) {
                        OrderPaymentChoice.Cash -> {
                            CashPaymentPanel(
                                payablePaise = pricing.payablePaise,
                                cashReceivedInput = cashReceivedInput,
                                putShortfallOnKhata = putCashShortfallOnKhata,
                                excessCashAction = excessCashAction,
                                settlement = provisionalSettlement,
                                selectedCustomer = selectedCustomer,
                                isBn = isBn,
                                enabled = !busy,
                                onCashReceivedChange = { raw ->
                                    if (CompleteOrderCheckoutLogic.isAcceptableDecimalInput(raw)) {
                                        cashReceivedInput = raw
                                    }
                                },
                                onQuickChipClick = { paise ->
                                    cashReceivedInput = CompleteOrderCheckoutLogic.formatPaisePlain(paise)
                                },
                                onTogglePutShortfallOnKhata = { putCashShortfallOnKhata = it },
                                onExcessActionChange = { excessCashAction = it }
                            )
                        }

                        OrderPaymentChoice.Upi -> {
                            UpiPaymentPanel(
                                amountPaise = pricing.payablePaise,
                                orderRef = orderRef,
                                upiVpa = storeProfile.upiVpa,
                                storeName = storeProfile.storeName.ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
                                confirmed = upiReceivedConfirmed,
                                utrLast4 = utrLast4,
                                isBn = isBn,
                                enabled = !busy,
                                onConfirmedChange = { upiReceivedConfirmed = it },
                                onUtrChange = { utrLast4 = CompleteOrderCheckoutLogic.sanitizeUtrLast4(it) }
                            )
                        }

                        OrderPaymentChoice.Split -> {
                            SplitPaymentPanel(
                                payablePaise = pricing.payablePaise,
                                orderRef = orderRef,
                                upiVpa = storeProfile.upiVpa,
                                storeName = storeProfile.storeName.ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
                                upfrontMethod = splitUpfrontMethod,
                                upfrontInput = splitUpfrontInput,
                                excessCashAction = excessCashAction,
                                upiConfirmed = upiReceivedConfirmed,
                                utrLast4 = utrLast4,
                                settlement = provisionalSettlement,
                                selectedCustomer = selectedCustomer,
                                isBn = isBn,
                                enabled = !busy,
                                onUpfrontMethodChange = {
                                    splitUpfrontMethod = it
                                    upiReceivedConfirmed = false
                                },
                                onUpfrontInputChange = { raw ->
                                    if (CompleteOrderCheckoutLogic.isAcceptableDecimalInput(raw)) {
                                        splitUpfrontInput = raw
                                    }
                                },
                                onExcessActionChange = { excessCashAction = it },
                                onUpiConfirmedChange = { upiReceivedConfirmed = it },
                                onUtrChange = { utrLast4 = CompleteOrderCheckoutLogic.sanitizeUtrLast4(it) }
                            )
                        }

                        OrderPaymentChoice.Credit,
                        is OrderPaymentChoice.Custom,
                        null -> Unit
                    }

                    // 7. Linked Khata Customer Picker (shown for Credit, Split, or Cash shortfall-to-Khata)
                    if (provisionalSettlement.needsCustomer) {
                        KhataCustomerLinkSection(
                            selectedCustomer = selectedCustomer,
                            linkedOnlineCustomer = linkedOnlineCustomer,
                            settlement = provisionalSettlement,
                            customerSearch = customerSearch,
                            filteredCustomers = filteredCustomers,
                            isOwnerOrAdmin = isOwnerOrAdmin,
                            ownerPinEnabled = ownerPinEnabled,
                            creditLimitOverrideChecked = creditLimitOverrideChecked,
                            isCreditOverrideApproved = isCreditOverrideApproved,
                            isBn = isBn,
                            enabled = !busy,
                            onSearchChange = { customerSearch = it },
                            onSelectCustomer = {
                                selectedCustomer = it
                                creditLimitOverrideChecked = false
                                pinApprovedCreditLimitForDue = -1L
                            },
                            onClearCustomer = {
                                selectedCustomer = null
                                creditLimitOverrideChecked = false
                                pinApprovedCreditLimitForDue = -1L
                            },
                            onAddNewCustomer = onAddNewCustomer,
                            onToggleOwnerCreditOverride = { creditLimitOverrideChecked = it },
                            onRequestPinCreditOverride = {
                                activePinTarget = OwnerPinApprovalTarget.CREDIT_LIMIT
                            }
                        )
                    }

                    // 8. Live Blocking Reason Hint (when Complete button is disabled)
                    val allBlockingReasons = buildList {
                        addAll(provisionalSettlement.blockingReasons)
                        if (deliveryOverrideNeedsReason) {
                            add(
                                if (isBn) "ডেলিভারি চার্জ পরিবর্তনের কারণ লিখুন"
                                else "Enter a reason to waive or edit the delivery charge"
                            )
                        }
                    }
                    if (allBlockingReasons.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("complete_order_blocking_hints")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                allBlockingReasons.forEach { reason ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            tint = appColors.warningAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = reason,
                                            fontSize = 11.5.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // --- Sticky Footer: Print Final Bill Toggle + Action Buttons ---
                HorizontalDivider(color = appColors.divider)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !busy) { printFinalBill = !printFinalBill }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                            .testTag("complete_order_print_final_bill_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = null,
                                tint = appColors.navyPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBn) "চূড়ান্ত বিল প্রিন্ট করুন" else "Print final bill",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
                            )
                        }
                        Switch(
                            checked = printFinalBill,
                            onCheckedChange = { printFinalBill = it },
                            enabled = !busy,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = appColors.successGreen
                            ),
                            modifier = Modifier.testTag("complete_order_print_final_bill_toggle")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            enabled = !busy,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = if (isBn) "বাতিল" else "Cancel",
                                color = appColors.textSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = {
                                if (busy || !provisionalSettlement.canComplete || deliveryOverrideNeedsReason) return@Button
                                localSubmitting = true

                                val customerToAttach = if (
                                    provisionalSettlement.needsCustomer ||
                                    provisionalSettlement.adjustToDuePaise > 0L
                                ) {
                                    selectedCustomer
                                } else {
                                    null
                                }
                                val storedDiscountValue = if (pricing.hasDiscount) {
                                    CompleteOrderCheckoutLogic.paiseToRupees(pricing.discountInputValuePaiseOrBps)
                                } else {
                                    0.0
                                }
                                val request = OnlineOrderCompletionRequest(
                                    order = order,
                                    paymentMode = provisionalSettlement.effectiveStoragePaymentMode,
                                    selectedCustomer = customerToAttach,
                                    discountType = discountType,
                                    discountValue = storedDiscountValue,
                                    discountPaise = pricing.discountPaise,
                                    deliveryChargePaise = pricing.deliveryChargePaise,
                                    deliveryChargeWaiveReason = pricing.deliveryChargeOverrideReason,
                                    roundOffPaise = pricing.roundOffPaise,
                                    payablePaise = pricing.payablePaise,
                                    receivedAmountPaise = provisionalSettlement.appliedToBillPaise,
                                    dueAmountPaise = provisionalSettlement.dueToKhataPaise,
                                    khataDepositPaise = provisionalSettlement.adjustToDuePaise,
                                    discountReason = effectiveDiscountReason,
                                    discountApprovedBy = effectiveApprovedBy,
                                    utrLast4 = if (
                                        selectedChoice is OrderPaymentChoice.Upi ||
                                        (selectedChoice is OrderPaymentChoice.Split && splitUpfrontMethod == SplitUpfrontMethod.UPI)
                                    ) utrLast4 else "",
                                    isSplitPayment = selectedChoice is OrderPaymentChoice.Split ||
                                        (selectedChoice is OrderPaymentChoice.Cash && putCashShortfallOnKhata && provisionalSettlement.dueToKhataPaise > 0L),
                                    splitUpfrontMode = if (selectedChoice is OrderPaymentChoice.Split) splitUpfrontMethod.storageKey else ""
                                )
                                onConfirmComplete(request, printFinalBill)
                            },
                            enabled = !busy && provisionalSettlement.canComplete && !deliveryOverrideNeedsReason,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF15803D),
                                contentColor = Color.White,
                                disabledContainerColor = appColors.divider,
                                disabledContentColor = appColors.textMuted
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("complete_order_confirm_button")
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(
                                    text = if (isBn) "বিল তৈরি ও সম্পন্ন করুন" else "Complete & Create Bill",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Owner PIN Prompt Dialog for non-owner staff approval of Discount, Below-Cost, or Credit Limit
    val pinTarget = activePinTarget
    if (pinTarget != null) {
        val reasonTitle = when (pinTarget) {
            OwnerPinApprovalTarget.DISCOUNT ->
                if (isBn) "অর্ডার #$orderRef ছাড় অনুমোদন" else "Discount approval for Order #$orderRef"
            OwnerPinApprovalTarget.BELOW_COST ->
                if (isBn) "অর্ডার #$orderRef ক্রয়মূল্যের নিচে বিক্রয় ওভাররাইড" else "Below-cost override for Order #$orderRef"
            OwnerPinApprovalTarget.CREDIT_LIMIT ->
                if (isBn) "অর্ডার #$orderRef ক্রেডিট সীমা ওভাররাইড" else "Credit limit override for Order #$orderRef"
        }
        OwnerPinPromptDialog(
            isBn = isBn,
            reasonTitle = reasonTitle,
            ownerPin = ownerPin,
            onVerified = {
                val approver = "Owner PIN"
                pinApprovedByLabel = approver
                when (pinTarget) {
                    OwnerPinApprovalTarget.DISCOUNT -> {
                        pinApprovedDiscountPaise = pricing.discountPaise
                        onLogApproval("Owner PIN approved discount ${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.discountPaise)} on Order #$orderRef")
                    }
                    OwnerPinApprovalTarget.BELOW_COST -> {
                        pinApprovedBelowCostPayable = pricing.payablePaise
                        belowCostOverrideChecked = true
                        onLogApproval("Owner PIN approved below-cost sale on Order #$orderRef")
                    }
                    OwnerPinApprovalTarget.CREDIT_LIMIT -> {
                        pinApprovedCreditLimitForDue = provisionalSettlement.dueToKhataPaise
                        creditLimitOverrideChecked = true
                        onLogApproval("Owner PIN approved credit limit override for ${selectedCustomer?.name.orEmpty()} on Order #$orderRef")
                    }
                }
                activePinTarget = null
            },
            onFailedAttempt = { logMsg -> onLogApproval(logMsg) },
            onDismiss = { activePinTarget = null }
        )
    }
}

@Composable
private fun StockShortageWarningCard(
    shortages: List<OrderStockShortage>,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.lightRedTint,
        border = BorderStroke(1.2.dp, appColors.dangerAccent.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("complete_order_stock_warning")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Inventory2,
                    contentDescription = null,
                    tint = appColors.dangerAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isBn) {
                        "কম স্টক সতর্কতা (স্টক ০-এর নিচে যাবে না)"
                    } else {
                        "Low Stock Warning (stock will floor at 0, never negative)"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.dangerAccent
                )
            }
            shortages.forEach { item ->
                val line = if (item.isMissingProduct) {
                    "• ${item.productName}: not found in catalog"
                } else {
                    "• ${item.productName}: ordered ${com.example.util.ProductFormValidator.formatStockQuantity(item.requestedBaseQty)} ${item.baseUnitType}, in stock ${com.example.util.ProductFormValidator.formatStockQuantity(item.availableBaseStock)} ${item.baseUnitType}"
                }
                Text(
                    text = line,
                    fontSize = 11.5.sp,
                    color = appColors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun ReprintSlipMismatchBanner(
    printedPaise: Long,
    currentPayablePaise: Long,
    isBn: Boolean,
    isReprinting: Boolean,
    enabled: Boolean,
    onReprint: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.lightGoldTint,
        border = BorderStroke(1.dp, appColors.warningAccent),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("complete_order_reprint_slip_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "স্লিপের টাকার পরিমাণ পরিবর্তিত হয়েছে" else "Delivery slip amount changed",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.warningAccent
                )
                Text(
                    text = if (isBn) {
                        "প্রিন্ট করা স্লিপ: ${CompleteOrderCheckoutLogic.formatPaiseRupee(printedPaise)} • এখন দেয়: ${CompleteOrderCheckoutLogic.formatPaiseRupee(currentPayablePaise)}"
                    } else {
                        "Printed slip: ${CompleteOrderCheckoutLogic.formatPaiseRupee(printedPaise)} • Final payable: ${CompleteOrderCheckoutLogic.formatPaiseRupee(currentPayablePaise)}"
                    },
                    fontSize = 11.sp,
                    color = appColors.textPrimary
                )
            }
            OutlinedButton(
                onClick = onReprint,
                enabled = enabled,
                border = BorderStroke(1.dp, appColors.warningAccent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .testTag("complete_order_reprint_slip_button")
            ) {
                if (isReprinting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = appColors.warningAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Print,
                        contentDescription = null,
                        tint = appColors.warningAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isBn) "স্লিপ রিপ্রিন্ট" else "Reprint slip",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.warningAccent
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PricingAndDiscountSection(
    pricing: OrderPricingBreakdown,
    discountType: BillDiscountType,
    discountInput: String,
    roundOffMode: OrderRoundOffMode,
    selectedReason: String,
    customOtherReason: String,
    deliveryOverrideActive: Boolean,
    deliveryOverrideInput: String,
    deliveryOverrideReason: String,
    isBn: Boolean,
    enabled: Boolean,
    isOwnerOrAdmin: Boolean,
    approverDisplayName: String,
    ownerPinEnabled: Boolean,
    isDiscountApproved: Boolean,
    canViewLossAmount: Boolean,
    belowCostOverrideChecked: Boolean,
    isBelowCostOverrideApproved: Boolean,
    onDiscountTypeChange: (BillDiscountType) -> Unit,
    onDiscountInputChange: (String) -> Unit,
    onRoundOffModeChange: (OrderRoundOffMode) -> Unit,
    onReasonSelected: (String) -> Unit,
    onCustomOtherReasonChange: (String) -> Unit,
    onWaiveDeliveryCharge: () -> Unit,
    onEditDeliveryCharge: () -> Unit,
    onResetDeliveryCharge: () -> Unit,
    onDeliveryOverrideInputChange: (String) -> Unit,
    onDeliveryOverrideReasonChange: (String) -> Unit,
    onWebChargeMismatchChoiceChange: (WebChargeMismatchChoice) -> Unit,
    onRequestDiscountPinApproval: () -> Unit,
    onToggleBelowCostOverride: (Boolean) -> Unit,
    onRequestBelowCostPinOverride: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (pricing.isBelowCost) appColors.dangerAccent else appColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("online_order_discount_section")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Discount Header + Flat/Percent Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocalOffer,
                        contentDescription = null,
                        tint = appColors.navyPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isBn) "ছাড় ও রাউন্ড-অফ" else "Discount & Round-off",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        BillDiscountType.AMOUNT to "₹ Flat",
                        BillDiscountType.PERCENT to "%"
                    ).forEach { (typeOption, chipLabel) ->
                        val active = discountType == typeOption
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) appColors.navyPrimary else appColors.cardSurface,
                            border = BorderStroke(1.dp, if (active) appColors.navyPrimary else appColors.cardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled) { onDiscountTypeChange(typeOption) }
                                .testTag("complete_order_discount_type_${typeOption.storageKey}")
                        ) {
                            Text(
                                text = chipLabel,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Discount Input
            OutlinedTextField(
                value = discountInput,
                onValueChange = onDiscountInputChange,
                enabled = enabled,
                label = {
                    Text(
                        text = if (discountType == BillDiscountType.PERCENT) {
                            if (isBn) "ছাড়ের শতাংশ (0–100%)" else "Discount (0–100%)"
                        } else {
                            if (isBn) "ছাড়ের পরিমাণ (₹)" else "Discount Amount (₹)"
                        },
                        fontSize = 12.sp
                    )
                },
                prefix = { Text(if (discountType == BillDiscountType.PERCENT) "% " else "₹ ") },
                trailingIcon = if (discountInput.isNotEmpty()) {
                    {
                        IconButton(onClick = { onDiscountInputChange("") }, enabled = enabled) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear discount",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else null,
                supportingText = if (pricing.discountWasCapped) {
                    {
                        Text(
                            text = if (discountType == BillDiscountType.PERCENT) {
                                if (isBn) "সর্বোচ্চ ১০০% পর্যন্ত সীমাবদ্ধ" else "Capped at 100%"
                            } else {
                                if (isBn) "উপ-মোট (${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.subtotalPaise)}) পর্যন্ত সীমাবদ্ধ"
                                else "Capped at subtotal (${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.subtotalPaise)})"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.warningAccent
                        )
                    }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = appColors.cardSurface,
                    unfocusedContainerColor = appColors.cardSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_order_discount_input")
            )

            // Optional Discount Reason Chips (visible when any discount is entered)
            if (pricing.hasDiscount) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isBn) "ছাড়ের কারণ (ঐচ্ছিক)" else "Discount reason (optional)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompleteOrderCheckoutLogic.DISCOUNT_REASONS.forEach { reason ->
                            val isSelected = selectedReason == reason
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSelected) appColors.navyPrimary else appColors.cardSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) appColors.navyPrimary else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(enabled = enabled) { onReasonSelected(reason) }
                                    .testTag("complete_order_discount_reason_${reason.lowercase(Locale.ROOT).replace(" ", "_")}")
                            ) {
                                Text(
                                    text = reason,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else appColors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    if (selectedReason == "Other") {
                        OutlinedTextField(
                            value = customOtherReason,
                            onValueChange = onCustomOtherReasonChange,
                            enabled = enabled,
                            placeholder = { Text(if (isBn) "কারণ লিখুন (ঐচ্ছিক)..." else "Enter reason (optional)...", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("complete_order_discount_other_reason")
                        )
                    }
                }
            }

            // Discount Approval Gate Banner (above configured maxDiscountWithoutApprovalPct)
            if (pricing.requiresDiscountApproval) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isDiscountApproved) appColors.lightGreenTint else appColors.lightGoldTint,
                    border = BorderStroke(
                        1.dp,
                        if (isDiscountApproved) appColors.successGreen else appColors.warningAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("complete_order_discount_approval_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isDiscountApproved) Icons.Default.VerifiedUser else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isDiscountApproved) appColors.successGreen else appColors.warningAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isOwnerOrAdmin -> if (isBn) {
                                        "মালিক/অ্যাডমিন অনুমোদিত ($approverDisplayName)"
                                    } else {
                                        "Approved by Owner/Admin ($approverDisplayName)"
                                    }
                                    isDiscountApproved -> if (isBn) {
                                        "মালিক পিন দ্বারা অনুমোদিত"
                                    } else {
                                        "Approved via Owner PIN"
                                    }
                                    else -> if (isBn) {
                                        "${pricing.maxDiscountWithoutApprovalPct}%-এর বেশি ছাড়ের জন্য মালিক/অ্যাডমিন অনুমোদন প্রয়োজন"
                                    } else {
                                        "Discount exceeds ${pricing.maxDiscountWithoutApprovalPct}% limit — Owner/Admin approval required"
                                    }
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDiscountApproved) appColors.successGreen else appColors.warningAccent
                            )
                        }
                        if (!isDiscountApproved && ownerPinEnabled) {
                            OutlinedButton(
                                onClick = onRequestDiscountPinApproval,
                                enabled = enabled,
                                border = BorderStroke(1.dp, appColors.warningAccent),
                                modifier = Modifier.testTag("complete_order_approve_discount_pin_button")
                            ) {
                                Text(
                                    text = if (isBn) "পিন অনুমোদন" else "Owner PIN",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.warningAccent
                                )
                            }
                        }
                    }
                }
            }

            // Below-Cost Red Warning Card (Owner/Admin override only; loss shown ONLY to Owner/Admin)
            if (pricing.isBelowCost) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightRedTint,
                    border = BorderStroke(1.2.dp, appColors.dangerAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("complete_order_below_cost_warning")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "সতর্কতা: বিক্রয়মূল্য মোট ক্রয়মূল্যের চেয়ে কম!"
                                } else {
                                    "Warning: Payable is below total item cost!"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.dangerAccent
                            )
                        }
                        // Loss amount is shown STRICTLY to Owner/Admin
                        if (canViewLossAmount) {
                            Text(
                                text = if (isBn) {
                                    "সম্ভাব্য ক্ষতি: ${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.lossPaise)}"
                                } else {
                                    "Estimated loss: ${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.lossPaise)}"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.dangerAccent,
                                modifier = Modifier.testTag("complete_order_below_cost_loss")
                            )
                        }
                        when {
                            isOwnerOrAdmin -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = enabled) {
                                            onToggleBelowCostOverride(!belowCostOverrideChecked)
                                        }
                                        .testTag("complete_order_below_cost_override_checkbox")
                                ) {
                                    Checkbox(
                                        checked = belowCostOverrideChecked,
                                        onCheckedChange = onToggleBelowCostOverride,
                                        enabled = enabled,
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = appColors.dangerAccent,
                                            uncheckedColor = appColors.dangerAccent
                                        )
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "মালিক/অ্যাডমিন হিসেবে ওভাররাইড অনুমোদন করছি"
                                        } else {
                                            "Override below-cost sale (Owner/Admin)"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                            isBelowCostOverrideApproved -> {
                                Text(
                                    text = if (isBn) "✓ মালিক পিন দ্বারা ওভাররাইড অনুমোদিত" else "✓ Below-cost override approved via Owner PIN",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.successGreen
                                )
                            }
                            ownerPinEnabled -> {
                                OutlinedButton(
                                    onClick = onRequestBelowCostPinOverride,
                                    enabled = enabled,
                                    border = BorderStroke(1.dp, appColors.dangerAccent),
                                    modifier = Modifier.testTag("complete_order_below_cost_pin_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = appColors.dangerAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "মালিক পিন দিয়ে ওভাররাইড করুন" else "Owner PIN Override",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = if (isBn) {
                                        "শুধুমাত্র মালিক/অ্যাডমিন ক্রয়মূল্যের নিচে বিক্রয় ওভাররাইড করতে পারবেন।"
                                    } else {
                                        "Only Owner/Admin can override a below-cost sale."
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.dangerAccent
                                )
                            }
                        }
                    }
                }
            }

            // Delivery Charge Status, Locked Web Charge Mismatch & Owner/Admin-Only Override Controls
            val showDeliverySection = (pricing.isDeliveryOrder && pricing.deliveryChargeEnabled) ||
                pricing.isWebChargeLocked ||
                pricing.deliveryChargePaise > 0L ||
                pricing.hasWebChargeMismatch
            if (showDeliverySection) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        pricing.hasWebChargeMismatch -> appColors.lightGoldTint
                        pricing.isFreeDeliveryApplied || (pricing.isDeliveryChargeOverridden && pricing.deliveryChargePaise == 0L) ->
                            appColors.lightGreenTint
                        else -> appColors.cardSurface
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            pricing.hasWebChargeMismatch -> appColors.warningAccent
                            pricing.isFreeDeliveryApplied -> appColors.successGreen
                            else -> appColors.cardBorder
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("complete_order_delivery_charge_section")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Amber Web-Charge Mismatch Warning Card
                        if (pricing.hasWebChargeMismatch) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("complete_order_web_charge_mismatch_warning"),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = appColors.warningAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = CompleteOrderCheckoutLogic.formatWebChargeMismatchMessage(
                                            webChargePaise = pricing.webLockedDeliveryChargePaise,
                                            expectedChargePaise = pricing.expectedDeliveryChargePaise,
                                            isBn = isBn
                                        ),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = appColors.warningAccent
                                    )
                                }
                                if (isOwnerOrAdmin) {
                                    val webStr = CompleteOrderCheckoutLogic.formatPaiseCompactRupees(pricing.webLockedDeliveryChargePaise)
                                    val expStr = CompleteOrderCheckoutLogic.formatPaiseCompactRupees(pricing.expectedDeliveryChargePaise)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            WebChargeMismatchChoice.USE_WEB_LOCKED to (
                                                if (isBn) "ওয়েব চার্জ (₹$webStr)" else "Use Web (Rs $webStr)"
                                                ),
                                            WebChargeMismatchChoice.USE_EXPECTED_SETTINGS to (
                                                if (isBn) "প্রত্যাশিত (₹$expStr)" else "Use Expected (Rs $expStr)"
                                                )
                                        ).forEach { (choice, label) ->
                                            val active = !deliveryOverrideActive && pricing.webChargeMismatchChoice == choice
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (active) appColors.navyPrimary else appColors.cardSurface,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (active) appColors.navyPrimary else appColors.warningAccent
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = 40.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(enabled = enabled) {
                                                        onWebChargeMismatchChoiceChange(choice)
                                                    }
                                                    .testTag("complete_order_mismatch_choice_${choice.name.lowercase(Locale.ROOT)}")
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                                ) {
                                                    Text(
                                                        text = label,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (active) Color.White else appColors.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = if (isBn) {
                                            "ওয়েব থেকে লক করা চার্জ ব্যবহার হচ্ছে। পরিবর্তনের জন্য মালিক/অ্যাডমিন প্রয়োজন।"
                                        } else {
                                            "Using web-locked charge. Only Owner/Admin can switch to expected charge."
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.warningAccent
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = when {
                                            pricing.isFreeDeliveryApplied ->
                                                if (isBn) "ফ্রি ডেলিভারি" else "Free delivery"
                                            pricing.isDeliveryChargeOverridden && pricing.deliveryChargePaise == 0L ->
                                                if (isBn) "ডেলিভারি চার্জ মওকুফ (মালিক)" else "Delivery charge waived (Owner)"
                                            else ->
                                                if (isBn) "ডেলিভারি চার্জ: ${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.deliveryChargePaise)}"
                                                else "Delivery charge: ${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.deliveryChargePaise)}"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (pricing.isFreeDeliveryApplied || pricing.deliveryChargePaise == 0L) {
                                            appColors.successGreen
                                        } else {
                                            appColors.textPrimary
                                        }
                                    )
                                    if (pricing.isWebChargeLocked && !pricing.isDeliveryChargeOverridden) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = appColors.elevatedSurface,
                                            border = BorderStroke(1.dp, appColors.cardBorder)
                                        ) {
                                            Text(
                                                text = if (isBn) "ওয়েব লকড" else "Web locked",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textSecondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (pricing.amountNeededForFreeDeliveryPaise > 0L && !pricing.isDeliveryChargeOverridden && !pricing.isWebChargeLocked) {
                                    val neededText = if (pricing.amountNeededForFreeDeliveryPaise % 100L == 0L) {
                                        (pricing.amountNeededForFreeDeliveryPaise / 100L).toString()
                                    } else {
                                        CompleteOrderCheckoutLogic.formatPaisePlain(pricing.amountNeededForFreeDeliveryPaise)
                                    }
                                    Text(
                                        text = if (isBn) {
                                            "ফ্রি ডেলিভারির জন্য আরও ₹$neededText যোগ করুন"
                                        } else {
                                            "Add Rs $neededText more for free delivery"
                                        },
                                        fontSize = 11.sp,
                                        color = appColors.infoAccent,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.testTag("complete_order_free_delivery_hint")
                                    )
                                }
                            }

                            // Owner/Admin only: Waive or Edit delivery charge per order. Staff cannot.
                            if (isOwnerOrAdmin && (pricing.isDeliveryOrder || pricing.deliveryChargePaise > 0L)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (!deliveryOverrideActive) {
                                        if (pricing.deliveryChargePaise > 0L) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = appColors.elevatedSurface,
                                                border = BorderStroke(1.dp, appColors.cardBorder),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(enabled = enabled, onClick = onWaiveDeliveryCharge)
                                                    .testTag("complete_order_waive_delivery_button")
                                            ) {
                                                Text(
                                                    text = if (isBn) "মওকুফ" else "Waive",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.navyPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.elevatedSurface,
                                            border = BorderStroke(1.dp, appColors.cardBorder),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = enabled, onClick = onEditDeliveryCharge)
                                                .testTag("complete_order_edit_delivery_button")
                                        ) {
                                            Text(
                                                text = if (isBn) "সম্পাদনা" else "Edit",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.navyPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.elevatedSurface,
                                            border = BorderStroke(1.dp, appColors.cardBorder),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = enabled, onClick = onResetDeliveryCharge)
                                                .testTag("complete_order_reset_delivery_button")
                                        ) {
                                            Text(
                                                text = if (isBn) "রিসেট" else "Reset",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textSecondary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (isOwnerOrAdmin && deliveryOverrideActive) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = deliveryOverrideInput,
                                    onValueChange = onDeliveryOverrideInputChange,
                                    enabled = enabled,
                                    label = { Text(if (isBn) "চার্জ (₹)" else "Charge (₹)", fontSize = 11.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(0.4f)
                                        .testTag("complete_order_delivery_override_amount")
                                )
                                OutlinedTextField(
                                    value = deliveryOverrideReason,
                                    onValueChange = onDeliveryOverrideReasonChange,
                                    enabled = enabled,
                                    label = { Text(if (isBn) "কারণ *" else "Reason *", fontSize = 11.sp) },
                                    placeholder = { Text(if (isBn) "যেমন: নিয়মিত গ্রাহক" else "e.g. Regular customer", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(0.6f)
                                        .testTag("complete_order_delivery_override_reason")
                                )
                            }
                        }
                    }
                }
            }

            // Round-off Control Chips: Off / Nearest Rs1 / Down to Rs1
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isBn) "রাউন্ড-অফ" else "Round-off",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        OrderRoundOffMode.OFF to (if (isBn) "বন্ধ" else "Off"),
                        OrderRoundOffMode.NEAREST_1 to (if (isBn) "নিকটতম ₹1" else "Nearest Rs1"),
                        OrderRoundOffMode.DOWN_1 to (if (isBn) "নিচে ₹1" else "Down to Rs1")
                    ).forEach { (mode, label) ->
                        val active = roundOffMode == mode
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (active) appColors.navyPrimary else appColors.cardSurface,
                            border = BorderStroke(
                                1.dp,
                                if (active) appColors.navyPrimary else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable(enabled = enabled) { onRoundOffModeChange(mode) }
                                .testTag("complete_order_roundoff_${mode.storageKey.lowercase(Locale.ROOT)}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) Color.White else appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = appColors.divider)

            // Exact Paise Breakdown Lines (hiding zero ones):
            // Item subtotal - Discount + Delivery charge, then Round-off = Payable
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SummaryLineRow(
                    label = if (isBn) "উপ-মোট (Subtotal)" else "Subtotal",
                    value = CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.subtotalPaise),
                    valueColor = appColors.textPrimary
                )

                if (pricing.hasDiscount) {
                    val discLabel = if (discountType == BillDiscountType.PERCENT) {
                        val pctStr = BillDiscountCalculator.formatInputNumber(
                            CompleteOrderCheckoutLogic.paiseToRupees(pricing.discountInputValuePaiseOrBps)
                        )
                        if (isBn) "ছাড় ($pctStr%)" else "Discount ($pctStr%)"
                    } else {
                        if (isBn) "ছাড়" else "Discount"
                    }
                    SummaryLineRow(
                        label = discLabel,
                        value = "-${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.discountPaise)}",
                        labelColor = appColors.successGreen,
                        valueColor = appColors.successGreen,
                        bold = true
                    )
                }

                if (pricing.hasDeliveryCharge) {
                    SummaryLineRow(
                        label = if (isBn) "ডেলিভারি চার্জ" else "Delivery charge",
                        value = "+${CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.deliveryChargePaise)}",
                        valueColor = appColors.textPrimary
                    )
                }

                if (pricing.showAmountBeforeRoundOff) {
                    SummaryLineRow(
                        label = if (isBn) "রাউন্ড-অফের আগে" else "Amount before round-off",
                        value = CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.amountBeforeRoundOffPaise),
                        valueColor = appColors.textSecondary
                    )
                }

                if (pricing.hasRoundOff) {
                    val roundText = CompleteOrderCheckoutLogic.formatRoundOffDisplay(pricing.roundOffPaise, isBn)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("complete_order_roundoff_line"),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isBn) "রাউন্ড-অফ" else "Round off",
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                        Text(
                            text = roundText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (pricing.roundOffPaise < 0L) appColors.successGreen else appColors.textPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "মোট প্রদেয় (Payable)" else "Payable",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = CompleteOrderCheckoutLogic.formatPaiseRupee(pricing.payablePaise),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = appColors.successGreen,
                        modifier = Modifier.testTag("complete_order_final_total")
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryLineRow(
    label: String,
    value: String,
    labelColor: Color = MaterialTheme.appColors.textSecondary,
    valueColor: Color = MaterialTheme.appColors.textPrimary,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = labelColor
        )
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CashPaymentPanel(
    payablePaise: Long,
    cashReceivedInput: String,
    putShortfallOnKhata: Boolean,
    excessCashAction: ExcessCashAction,
    settlement: OrderSettlementEvaluation,
    selectedCustomer: Customer?,
    isBn: Boolean,
    enabled: Boolean,
    onCashReceivedChange: (String) -> Unit,
    onQuickChipClick: (Long) -> Unit,
    onTogglePutShortfallOnKhata: (Boolean) -> Unit,
    onExcessActionChange: (ExcessCashAction) -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("complete_order_cash_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = cashReceivedInput,
                onValueChange = onCashReceivedChange,
                enabled = enabled,
                label = { Text(if (isBn) "প্রাপ্ত নগদ (₹)" else "Amount received (₹)", fontSize = 12.5.sp) },
                prefix = { Text("₹ ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = appColors.cardSurface,
                    unfocusedContainerColor = appColors.cardSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_order_cash_received_input")
            )

            // Quick chips: Exact, 100, 200, 500
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickAmountChip(
                    label = if (isBn) "সঠিক (${CompleteOrderCheckoutLogic.formatPaiseRupee(payablePaise)})" else "Exact",
                    enabled = enabled,
                    testTag = "cash_chip_exact",
                    onClick = { onQuickChipClick(payablePaise) }
                )
                CompleteOrderCheckoutLogic.CASH_QUICK_CHIP_PAISE.forEach { chipPaise ->
                    val rupees = chipPaise / 100L
                    QuickAmountChip(
                        label = "₹$rupees",
                        enabled = enabled,
                        testTag = "cash_chip_$rupees",
                        onClick = { onQuickChipClick(chipPaise) }
                    )
                }
            }

            // Live Change / Excess / Shortfall feedback
            if (settlement.shortfallPaise > 0L) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightGoldTint,
                    border = BorderStroke(1.dp, appColors.warningAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isBn) {
                                "প্রাপ্ত টাকা ${CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.shortfallPaise)} কম আছে।"
                            } else {
                                "Short by ${CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.shortfallPaise)}."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.warningAccent
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled) {
                                    onTogglePutShortfallOnKhata(!putShortfallOnKhata)
                                }
                                .testTag("complete_order_put_shortfall_on_khata")
                        ) {
                            Checkbox(
                                checked = putShortfallOnKhata,
                                onCheckedChange = onTogglePutShortfallOnKhata,
                                enabled = enabled
                            )
                            Text(
                                text = if (isBn) {
                                    "বাকি ${CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.shortfallPaise)} খাতায় যোগ করুন"
                                } else {
                                    "Put remaining ${CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.shortfallPaise)} on Khata"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
                            )
                        }
                    }
                }
            } else if (cashReceivedInput.isNotBlank() && settlement.excessPaise >= 0L) {
                // Excess cash handling: ask "Return change" or "Adjust to due" when excess > 0
                if (settlement.excessPaise > 0L && settlement.maxAdjustableToDuePaise > 0L && selectedCustomer != null) {
                    ExcessCashActionSelector(
                        excessPaise = settlement.excessPaise,
                        maxAdjustablePaise = settlement.maxAdjustableToDuePaise,
                        customerName = selectedCustomer.name,
                        action = excessCashAction,
                        changeToReturnPaise = settlement.changeToReturnPaise,
                        adjustToDuePaise = settlement.adjustToDuePaise,
                        isBn = isBn,
                        enabled = enabled,
                        onActionChange = onExcessActionChange
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGreenTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("complete_order_cash_change_line")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "ফেরত দিতে হবে (Change)" else "Change to return",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.successGreen
                            )
                            Text(
                                text = CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.changeToReturnPaise),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.successGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExcessCashActionSelector(
    excessPaise: Long,
    maxAdjustablePaise: Long,
    customerName: String,
    action: ExcessCashAction,
    changeToReturnPaise: Long,
    adjustToDuePaise: Long,
    isBn: Boolean,
    enabled: Boolean,
    onActionChange: (ExcessCashAction) -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = appColors.infoTint,
        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("complete_order_excess_cash_selector")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isBn) {
                    "অতিরিক্ত ${CompleteOrderCheckoutLogic.formatPaiseRupee(excessPaise)} — $customerName-এর আগের বাকি আছে (${CompleteOrderCheckoutLogic.formatPaiseRupee(maxAdjustablePaise)} পর্যন্ত সমন্বয়যোগ্য)"
                } else {
                    "Extra ${CompleteOrderCheckoutLogic.formatPaiseRupee(excessPaise)} received — $customerName has previous due (up to ${CompleteOrderCheckoutLogic.formatPaiseRupee(maxAdjustablePaise)} adjustable)"
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.infoAccent
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    ExcessCashAction.RETURN_CHANGE to (if (isBn) "ভাংতি ফেরত" else "Return change"),
                    ExcessCashAction.ADJUST_TO_DUE to (if (isBn) "বাকিতে সমন্বয়" else "Adjust to due")
                ).forEach { (opt, label) ->
                    val active = action == opt
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (active) appColors.navyPrimary else appColors.cardSurface,
                        border = BorderStroke(1.dp, if (active) appColors.navyPrimary else appColors.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 42.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(enabled = enabled) { onActionChange(opt) }
                            .testTag("excess_action_${opt.name.lowercase(Locale.ROOT)}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else appColors.textPrimary
                            )
                        }
                    }
                }
            }
            if (adjustToDuePaise > 0L) {
                Text(
                    text = if (isBn) {
                        "খাতায় সমন্বয়: ${CompleteOrderCheckoutLogic.formatPaiseRupee(adjustToDuePaise)} • ফেরত: ${CompleteOrderCheckoutLogic.formatPaiseRupee(changeToReturnPaise)}"
                    } else {
                        "Adjusted to due: ${CompleteOrderCheckoutLogic.formatPaiseRupee(adjustToDuePaise)} • Change to return: ${CompleteOrderCheckoutLogic.formatPaiseRupee(changeToReturnPaise)}"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.successGreen
                )
            } else {
                Text(
                    text = if (isBn) {
                        "ফেরত দিতে হবে: ${CompleteOrderCheckoutLogic.formatPaiseRupee(changeToReturnPaise)}"
                    } else {
                        "Change to return: ${CompleteOrderCheckoutLogic.formatPaiseRupee(changeToReturnPaise)}"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.successGreen
                )
            }
        }
    }
}

@Composable
private fun UpiPaymentPanel(
    amountPaise: Long,
    orderRef: String,
    upiVpa: String,
    storeName: String,
    confirmed: Boolean,
    utrLast4: String,
    isBn: Boolean,
    enabled: Boolean,
    onConfirmedChange: (Boolean) -> Unit,
    onUtrChange: (String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val upiUrl = remember(upiVpa, storeName, amountPaise, orderRef) {
        UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl(
            upiVpa = upiVpa,
            storeName = storeName,
            amountPaise = amountPaise,
            billNo = orderRef,
            customNote = "Order $orderRef"
        )
    }
    val qrBitmap = remember(upiUrl) {
        upiUrl?.let {
            QrCodeGenerator.generateBitmap(
                text = it,
                pixelSize = 320,
                quietZone = 4,
                minCellPx = 4
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("complete_order_upi_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isBn) {
                    "UPI পেমেন্ট QR — ${CompleteOrderCheckoutLogic.formatPaiseRupee(amountPaise)}"
                } else {
                    "Live UPI QR — ${CompleteOrderCheckoutLogic.formatPaiseRupee(amountPaise)}"
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.infoAccent
            )

            if (qrBitmap != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "UPI QR for ${CompleteOrderCheckoutLogic.formatPaiseRupee(amountPaise)}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(180.dp)
                            .padding(8.dp)
                            .testTag("complete_order_upi_qr_image")
                    )
                }
                Text(
                    text = upiVpa.trim(),
                    fontSize = 11.5.sp,
                    color = appColors.textSecondary
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightGoldTint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isBn) {
                            "স্টোর সেটিংসে UPI ID যুক্ত করুন অথবা পেমেন্ট গ্রহণ করে নিচে টিক দিন।"
                        } else {
                            "Add a valid Store UPI ID in Settings to display a live QR, or confirm receipt below."
                        },
                        fontSize = 11.5.sp,
                        color = appColors.warningAccent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Mandatory Confirmation Checkbox
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (confirmed) appColors.lightGreenTint else appColors.cardSurface,
                border = BorderStroke(
                    1.2.dp,
                    if (confirmed) appColors.successGreen else appColors.infoAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = enabled) { onConfirmedChange(!confirmed) }
                    .testTag("complete_order_upi_confirm_checkbox")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = confirmed,
                        onCheckedChange = onConfirmedChange,
                        enabled = enabled,
                        colors = CheckboxDefaults.colors(checkedColor = appColors.successGreen)
                    )
                    Text(
                        text = if (isBn) "আমি UPI পেমেন্ট পেয়েছি *" else "I received the payment *",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (confirmed) appColors.successGreen else appColors.textPrimary
                    )
                }
            }

            // Optional Last 4 digits of UTR
            OutlinedTextField(
                value = utrLast4,
                onValueChange = onUtrChange,
                enabled = enabled,
                label = {
                    Text(
                        text = if (isBn) "UTR-এর শেষ ৪ সংখ্যা (ঐচ্ছিক)" else "Last 4 digits of UTR (optional)",
                        fontSize = 12.sp
                    )
                },
                placeholder = { Text("1234", fontSize = 12.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = appColors.cardSurface,
                    unfocusedContainerColor = appColors.cardSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_order_utr_input")
            )
        }
    }
}

@Composable
private fun SplitPaymentPanel(
    payablePaise: Long,
    orderRef: String,
    upiVpa: String,
    storeName: String,
    upfrontMethod: SplitUpfrontMethod,
    upfrontInput: String,
    excessCashAction: ExcessCashAction,
    upiConfirmed: Boolean,
    utrLast4: String,
    settlement: OrderSettlementEvaluation,
    selectedCustomer: Customer?,
    isBn: Boolean,
    enabled: Boolean,
    onUpfrontMethodChange: (SplitUpfrontMethod) -> Unit,
    onUpfrontInputChange: (String) -> Unit,
    onExcessActionChange: (ExcessCashAction) -> Unit,
    onUpiConfirmedChange: (Boolean) -> Unit,
    onUtrChange: (String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, Color(0xFF7C3AED).copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("complete_order_split_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isBn) "এখন আংশিক পেমেন্ট + বাকি খাতায়" else "Part paid now + remaining to Khata",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF7C3AED)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    SplitUpfrontMethod.CASH to (if (isBn) "নগদ + খাতা" else "Cash + Khata"),
                    SplitUpfrontMethod.UPI to (if (isBn) "UPI + খাতা" else "UPI + Khata")
                ).forEach { (method, label) ->
                    val active = upfrontMethod == method
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (active) Color(0xFF7C3AED) else appColors.cardSurface,
                        border = BorderStroke(1.dp, if (active) Color(0xFF7C3AED) else appColors.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(enabled = enabled) { onUpfrontMethodChange(method) }
                            .testTag("split_method_${method.storageKey.lowercase(Locale.ROOT)}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else appColors.textPrimary
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = upfrontInput,
                onValueChange = onUpfrontInputChange,
                enabled = enabled,
                label = {
                    Text(
                        text = if (isBn) "এখন প্রাপ্ত টাকা (₹)" else "Amount paid now (₹)",
                        fontSize = 12.sp
                    )
                },
                prefix = { Text("₹ ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = appColors.cardSurface,
                    unfocusedContainerColor = appColors.cardSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("complete_order_split_upfront_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isBn) "এখন প্রদান:" else "Applied now:",
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )
                Text(
                    text = CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.appliedToBillPaise),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.successGreen
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isBn) "খাতায় বাকি যাবে:" else "Remaining to Khata:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.textPrimary
                )
                Text(
                    text = CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.dueToKhataPaise),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = appColors.dangerAccent,
                    modifier = Modifier.testTag("complete_order_split_due_amount")
                )
            }

            if (settlement.excessPaise > 0L && settlement.maxAdjustableToDuePaise > 0L && selectedCustomer != null) {
                ExcessCashActionSelector(
                    excessPaise = settlement.excessPaise,
                    maxAdjustablePaise = settlement.maxAdjustableToDuePaise,
                    customerName = selectedCustomer.name,
                    action = excessCashAction,
                    changeToReturnPaise = settlement.changeToReturnPaise,
                    adjustToDuePaise = settlement.adjustToDuePaise,
                    isBn = isBn,
                    enabled = enabled,
                    onActionChange = onExcessActionChange
                )
            }

            if (upfrontMethod == SplitUpfrontMethod.UPI && settlement.appliedToBillPaise > 0L) {
                UpiPaymentPanel(
                    amountPaise = settlement.appliedToBillPaise,
                    orderRef = orderRef,
                    upiVpa = upiVpa,
                    storeName = storeName,
                    confirmed = upiConfirmed,
                    utrLast4 = utrLast4,
                    isBn = isBn,
                    enabled = enabled,
                    onConfirmedChange = onUpiConfirmedChange,
                    onUtrChange = onUtrChange
                )
            }
        }
    }
}

@Composable
private fun KhataCustomerLinkSection(
    selectedCustomer: Customer?,
    linkedOnlineCustomer: Customer?,
    settlement: OrderSettlementEvaluation,
    customerSearch: String,
    filteredCustomers: List<Customer>,
    isOwnerOrAdmin: Boolean,
    ownerPinEnabled: Boolean,
    creditLimitOverrideChecked: Boolean,
    isCreditOverrideApproved: Boolean,
    isBn: Boolean,
    enabled: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectCustomer: (Customer) -> Unit,
    onClearCustomer: () -> Unit,
    onAddNewCustomer: () -> Unit,
    onToggleOwnerCreditOverride: (Boolean) -> Unit,
    onRequestPinCreditOverride: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("complete_order_khata_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(color = appColors.divider)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isBn) "খাতা গ্রাহক *" else "Khata Customer *",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (selectedCustomer == null) appColors.dangerAccent else appColors.textPrimary
            )
            TextButton(
                onClick = onAddNewCustomer,
                enabled = enabled,
                modifier = Modifier.testTag("complete_order_add_customer_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PersonAdd,
                    contentDescription = null,
                    tint = appColors.infoAccent,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isBn) "+ নতুন" else "+ New",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.infoAccent
                )
            }
        }

        if (selectedCustomer != null) {
            val isVerifiedOnlineLink = linkedOnlineCustomer?.id == selectedCustomer.id
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (settlement.isOverCreditLimit) appColors.lightRedTint else appColors.elevatedSurface,
                border = BorderStroke(
                    width = 1.2.dp,
                    color = if (settlement.isOverCreditLimit) appColors.dangerAccent else appColors.infoAccent.copy(alpha = 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = selectedCustomer.name,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                if (isVerifiedOnlineLink) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = appColors.lightGreenTint
                                    ) {
                                        Text(
                                            text = if (isBn) "লিঙ্কড" else "Linked",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.successGreen,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            if (selectedCustomer.phone.isNotBlank()) {
                                Text(
                                    text = selectedCustomer.phone,
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = onClearCustomer,
                            enabled = enabled,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "গ্রাহক সরান" else "Clear customer",
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    SummaryLineRow(
                        label = if (isBn) "আগের বাকি (Previous due)" else "Previous due",
                        value = CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.customerPreviousDuePaise),
                        valueColor = appColors.textPrimary
                    )
                    SummaryLineRow(
                        label = if (isBn) "ক্রেডিট সীমা (Credit limit)" else "Credit limit",
                        value = if (settlement.customerCreditLimitPaise > 0L) {
                            CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.customerCreditLimitPaise)
                        } else {
                            if (isBn) "সীমা নেই" else "No limit"
                        },
                        valueColor = appColors.textSecondary
                    )
                    SummaryLineRow(
                        label = if (isBn) "নতুন বাকি (New due)" else "New due",
                        value = CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.customerProjectedDuePaise),
                        labelColor = if (settlement.isOverCreditLimit) appColors.dangerAccent else appColors.textPrimary,
                        valueColor = if (settlement.isOverCreditLimit) appColors.dangerAccent else appColors.navyPrimary,
                        bold = true
                    )

                    // Over-limit Credit Protection (Owner approval only)
                    if (settlement.isOverCreditLimit) {
                        Text(
                            text = if (isBn) {
                                "⚠ ক্রেডিট সীমা অতিক্রম (+${CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.overCreditLimitByPaise)}) — মালিক অনুমোদন ছাড়া সম্পন্ন হবে না"
                            } else {
                                "⚠ Over credit limit by ${CompleteOrderCheckoutLogic.formatPaiseRupee(settlement.overCreditLimitByPaise)} — Owner approval required"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent
                        )
                        when {
                            isOwnerOrAdmin -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = enabled) {
                                            onToggleOwnerCreditOverride(!creditLimitOverrideChecked)
                                        }
                                        .testTag("complete_order_credit_limit_override_checkbox")
                                ) {
                                    Checkbox(
                                        checked = creditLimitOverrideChecked,
                                        onCheckedChange = onToggleOwnerCreditOverride,
                                        enabled = enabled,
                                        colors = CheckboxDefaults.colors(checkedColor = appColors.dangerAccent)
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "মালিক অনুমোদন: সীমার বেশি বাকি অনুমোদন করুন"
                                        } else {
                                            "Owner approval: allow over-limit credit"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                            isCreditOverrideApproved -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = appColors.successGreen,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (isBn) "মালিক পিন দ্বারা অনুমোদিত" else "Approved via Owner PIN",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.successGreen
                                    )
                                }
                            }
                            ownerPinEnabled -> {
                                OutlinedButton(
                                    onClick = onRequestPinCreditOverride,
                                    enabled = enabled,
                                    border = BorderStroke(1.dp, appColors.dangerAccent),
                                    modifier = Modifier.testTag("complete_order_credit_limit_pin_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = appColors.dangerAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "মালিক পিন অনুমোদন" else "Owner PIN Approval",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = if (isBn) {
                                        "শুধুমাত্র মালিক ক্রেডিট সীমা ওভাররাইড করতে পারবেন।"
                                    } else {
                                        "Blocked: Only an Owner can approve over-limit credit."
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.dangerAccent
                                )
                            }
                        }
                    }
                }
            }
        }

        // Search & Pick Customer
        OutlinedTextField(
            value = customerSearch,
            onValueChange = onSearchChange,
            enabled = enabled,
            placeholder = {
                Text(
                    text = if (isBn) "নাম বা ফোন নম্বর খুঁজুন..." else "Search customer name or phone...",
                    fontSize = 12.sp
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = appColors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = appColors.elevatedSurface,
                unfocusedContainerColor = appColors.elevatedSurface
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("complete_order_customer_search")
        )

        if (selectedCustomer == null || customerSearch.isNotBlank()) {
            if (filteredCustomers.isEmpty()) {
                Text(
                    text = if (isBn) "কোনো গ্রাহক পাওয়া যায়নি। '+ নতুন' বাটনে ট্যাপ করুন।" else "No customers found. Tap '+ New' to add one.",
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filteredCustomers.take(8).forEach { customer ->
                        val isPicked = selectedCustomer?.id == customer.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isPicked) appColors.infoTint else appColors.elevatedSurface,
                            border = BorderStroke(
                                width = if (isPicked) 1.5.dp else 1.dp,
                                color = if (isPicked) appColors.infoAccent else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = enabled) { onSelectCustomer(customer) }
                                .testTag("complete_order_customer_${customer.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = appColors.navyPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = customer.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (customer.phone.isNotBlank()) {
                                            Text(
                                                text = customer.phone,
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = CompleteOrderCheckoutLogic.formatPaiseRupee(
                                        CompleteOrderCheckoutLogic.rupeesToPaise(customer.balance)
                                    ),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (customer.balance > 0.0) appColors.dangerAccent else appColors.successGreen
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
private fun QuickAmountChip(
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = appColors.textPrimary
            )
        }
    }
}

@Composable
private fun OrderPaymentOptionChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    activeColor: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) activeColor.copy(alpha = if (appColors.isDark) 0.22f else 0.14f) else appColors.elevatedSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) activeColor else appColors.cardBorder
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) activeColor else appColors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) activeColor else appColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
