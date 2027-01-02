package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AssignmentReturn
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.DisposableEffect
import com.example.data.auth.AuthManager
import com.example.data.auth.UserRole
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.sync.SyncStatus
import com.example.ui.components.AddCustomerModal
import com.example.ui.components.AddEditProductDialog
import com.example.ui.components.ApplyBillDiscountDialog
import com.example.ui.components.BarcodeScanFeedback
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.BarcodeVariant
import com.example.data.store.StoreInfoManager
import com.example.ui.components.BluetoothPrinterDialog
import com.example.ui.components.CashCalculatorDialog
import com.example.ui.components.DailySalesSummaryDialog
import com.example.ui.components.GallaRegisterDialog
import com.example.ui.components.HeldBillsDialog
import com.example.ui.components.ItemQuantityModal
import com.example.ui.components.ManageCategoriesDialog
import com.example.ui.components.MoneyOverviewDialog
import com.example.ui.components.OfflineLocalModeDialog
import com.example.ui.components.OrdersDialog
import com.example.ui.components.PosCheckoutPaymentModeBar
import com.example.ui.components.PosCouponAndLoyaltyDialog
import com.example.ui.components.PosCouponLoyaltyAndRepeatRow
import com.example.ui.components.PosDiscountRoundOffSavingsRow
import com.example.ui.components.PosKhataSummaryCard
import com.example.ui.components.PosRecvAndCustomerRow
import com.example.ui.components.PosSmartQuickCashRow
import com.example.ui.components.PosSplitPaymentStrip
import com.example.ui.components.ReceiptModal
import com.example.ui.components.ReturnsDialog
import com.example.ui.components.SalesHistoryDialog
import com.example.ui.components.SelectCustomerDialog
import com.example.ui.components.UnifiedOffersHubDialog
import com.example.ui.components.VoiceSearchSheet
import com.example.ui.i18n.LanguageManager
import com.example.ui.model.CartItem
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.PosSuccessGreen
import com.example.ui.theme.TABLET_MAX_CONTROL_WIDTH
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isExpandedTabletWidth
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.BarcodeScannerEngine
import com.example.util.HardwareScannerManager
import com.example.util.InsufficientStockLine
import com.example.util.PhotoCompressor
import com.example.util.PnlCalculations
import com.example.util.PnlTimeRange
import com.example.util.PosKhataBreakdownCalculator
import com.example.util.PosCardTapOutcome
import com.example.util.PosCartLogic
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.example.util.PosCatalogIndexHelper
import com.example.util.PosCatalogScrollPolicy
import com.example.util.PosProductUiModel
import com.example.util.PosSavingsCalculator
import com.example.util.PosScanResolution
import com.example.util.PosSearchHelper
import com.example.util.BillDiscountCalculator
import com.example.util.BillDiscountType
import com.example.util.PosCreditSaleLogic
import com.example.util.ProductVariantParser
import com.example.util.ProductVariantRecord
import com.example.util.RoundOffCalculator
import com.example.util.RoundOffMode
import com.example.util.RoundOffResult
import com.example.util.SaleCostCalculator
import com.example.util.SplitPaymentLogic
import com.example.util.ThermalPrintingService
import com.example.util.VoiceQueryParser
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private val PosCardShape = RoundedCornerShape(11.dp)
private val PosThumbShape = RoundedCornerShape(8.dp)
private val PosBadgeShape = RoundedCornerShape(4.dp)
private val PosChipShape = RoundedCornerShape(6.dp)
private val PosAddBtnShape = RoundedCornerShape(7.dp)
private val PosQtyPillShape = RoundedCornerShape(5.dp)

@Immutable
private data class PosCardCartBadgeState(
    val inBillBannerText: String,
    val qtyDisplayText: String
)

private fun parsePosBarcodeVariants(product: Product): List<BarcodeVariant> {
    return ProductVariantParser.parseBarcodeVariants(product).map { rec ->
        BarcodeVariant(
            barcode = rec.barcode,
            name = rec.name,
            unitPrice = rec.unitPrice,
            costPrice = rec.costPrice,
            mrp = rec.mrp,
            packQty = rec.effectivePackQty(),
            unitLabel = rec.unitLabel,
            tierType = rec.tierType,
            isPrimaryBulk = rec.isPrimaryBulk
        )
    }
}

private fun formatPosStockValue(value: Double): String {
    return PosCartLogic.formatCleanNumber(value)
}

private fun totalPrimaryQtyInCart(
    product: Product,
    cartItems: List<CartItem>,
    excludeCartItemId: String? = null
): Double {
    return cartItems
        .filter { it.product.id == product.id && it.id != excludeCartItemId }
        .sumOf { item ->
            item.quantity * PosCartLogic.toBaseMultiplier(product, item.unitType, item.variantBarcode)
        }
}

@Composable
fun PosScreen(
    viewModel: StoreViewModel,
    currentUserOverride: com.example.data.auth.AuthUser? = null,
    onRequestOwnerPinUnlock: ((reason: String, onUnlocked: () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        com.example.util.BarcodeScannerWarmup.warmUp(context)
    }
    val isBn = LanguageManager.isBengali

    val products by viewModel.products.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val sales by viewModel.sales.collectAsState()
    val heldSales by viewModel.heldSales.collectAsState()
    val allSaleItems by viewModel.allSaleItems.collectAsState()
    val saleReturns by viewModel.saleReturns.collectAsState()
    val allReturnItems by viewModel.allReturnItems.collectAsState()
    val ledgerEntries by viewModel.ledgerEntries.collectAsState()
    val customerLedgerBalances by viewModel.customerLedgerBalances.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val salaryPayments by viewModel.salaryPayments.collectAsState()
    val employeeAdvances by viewModel.employeeAdvances.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
    val cashLedgerEntries by viewModel.cashLedgerEntries.collectAsState()
    val cashBalances by viewModel.cashBalances.collectAsState()
    val lastGallaRetainedFloat by viewModel.lastGallaRetainedFloat.collectAsState()
    val posStoreInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    val liveGallaSummary = remember(
        sales,
        allSaleItems,
        saleReturns,
        allReturnItems,
        products,
        ledgerEntries,
        expenses,
        purchases,
        salaryPayments,
        employeeAdvances,
        cashDrawerMovements,
        cashRegisterClosings,
        cashLedgerEntries,
        lastGallaRetainedFloat,
        posStoreInfoState.paymentModes,
        posStoreInfoState.paymentModeBehaviorHistory
    ) {
        viewModel.buildLiveGallaSummary()
    }
    val stockOutEntries by viewModel.stockOutEntries.collectAsState()
    val allBatches by viewModel.allBatches.collectAsState()
    val batchesByProduct = remember(allBatches) { allBatches.groupBy { it.productId } }
    val syncStatus by viewModel.syncStatus.collectAsState()
    val pendingCount by viewModel.pendingSyncCount.collectAsState()
    val lastSyncTime by viewModel.lastSyncTimestamp.collectAsState()
    val onlineOrders by viewModel.onlineOrders.collectAsState()
    val openOrdersDialogRequested by viewModel.openOrdersDialogRequested.collectAsState()
    val pendingOnlineOrdersCount = remember(onlineOrders) {
        onlineOrders.count { it.isPendingTab }
    }
    val authCurrentUser by AuthManager.getInstance(context).currentUser.collectAsState()
    val activeStaffId by viewModel.activeStaffId.collectAsState()
    val activeStaffName by viewModel.activeStaffName.collectAsState()
    val currentUser = currentUserOverride ?: authCurrentUser
    val isOwnerActive = activeStaffId == com.example.util.StaffAccessEngine.OWNER_PROFILE_ID
    val billStaffId = if (isOwnerActive) (currentUser?.email ?: "") else activeStaffId
    val billStaffName = if (isOwnerActive) (currentUser?.displayName?.ifBlank { activeStaffName } ?: activeStaffName) else activeStaffName

    val isTablet = isTabletWidth()
    val isExpanded = isExpandedTabletWidth()

    // ViewModel-backed POS UI Session State (survives rotation, split-screen & tab switches)
    var selectedPosTab by viewModel.posSelectedTab
    var searchQuery by viewModel.posSearchQuery
    var selectedCategory by viewModel.posSelectedCategory
    val cartItems = viewModel.posCartItems
    var isGlobalWholesaleMode by viewModel.posIsGlobalWholesaleMode
    var selectedCustomer by viewModel.posSelectedCustomer
    val selectedCustomerLiveDue = selectedCustomer?.let { customerLedgerBalances[it.id] ?: 0.0 } ?: 0.0
    var selectedPaymentMode by viewModel.posSelectedPaymentMode
    var cashReceivedInput by viewModel.posCashReceivedInput
    var splitCashInput by viewModel.posSplitCashInput
    var splitUpiInput by viewModel.posSplitUpiInput
    var discountInput by viewModel.posDiscountInput
    var isPercentDiscount by viewModel.posIsPercentDiscount
    val roundOffMode by viewModel.posRoundOffMode
    var depositExtraToKhata by viewModel.posDepositExtraToKhata
    var isCompletingSale by viewModel.posIsCompletingSale
    val highlightCustomerError by viewModel.posHighlightCustomerError
    val pendingCreditLimitWarning by viewModel.posPendingCreditLimitWarning
    val pinnedQuickProductIds by viewModel.pinnedQuickProductIds.collectAsState()
    val voiceLocaleOption by viewModel.voiceLocaleOption.collectAsState()
    val voiceAutoAddSingleMatch by viewModel.voiceAutoAddSingleMatch.collectAsState()
    val voiceContinuousMode by viewModel.voiceContinuousMode.collectAsState()
    val voiceSoundFeedbackEnabled by viewModel.voiceSoundFeedbackEnabled.collectAsState()
    val voiceSpokenConfirmEnabled by viewModel.voiceSpokenConfirmEnabled.collectAsState()
    val voiceAiBoostEnabled by viewModel.voiceAiBoostEnabled.collectAsState()
    val voiceAiBoostState by viewModel.voiceAiBoostState.collectAsState()
    val rewardCoupons by viewModel.rewardCoupons.collectAsState()
    val loyaltyConfig by viewModel.loyaltyConfig.collectAsState()
    val appliedCouponCode by viewModel.posAppliedCouponCode
    val appliedCouponDiscount by viewModel.posAppliedCouponDiscount
    val redeemedLoyaltyPoints by viewModel.posRedeemedLoyaltyPoints
    val loyaltyDiscountAmount by viewModel.posLoyaltyDiscountAmount
    val posScope = rememberCoroutineScope()

    var pendingExpiredGuard by remember { mutableStateOf<PendingExpiredPosGuard?>(null) }
    var posQuickExpiryTarget by remember { mutableStateOf<Pair<Product, com.example.data.model.ProductBatch?>?>(null) }

    val resolveExpiredState: (Product) -> Pair<com.example.util.ParsedExpiry, com.example.data.model.ProductBatch?>? = { prod ->
        val prodBatches = batchesByProduct[prod.id].orEmpty()
        val badge = com.example.util.ExpiryUtils.getProductExpiryBadge(
            product = prod,
            productBatches = prodBatches,
            thresholdDays = 30,
            onlyInStock = true
        )
        if (badge != null && badge.urgency == com.example.util.ExpiryUrgency.EXPIRED) {
            val expiredBatch = com.example.util.ExpiryBatchFefoEngine
                .sortBatchesFefo(prodBatches.filter { it.quantity > 0.0005 && it.expiryDate.isNotBlank() })
                .firstOrNull()
            badge to expiredBatch
        } else {
            null
        }
    }

    val guardExpiredBeforeAdd: (Product, () -> Unit) -> Unit = { prod, onProceed ->
        val expiredInfo = resolveExpiredState(prod)
        if (expiredInfo != null) {
            pendingExpiredGuard = PendingExpiredPosGuard(
                product = prod,
                batch = expiredInfo.second,
                parsedExpiry = expiredInfo.first,
                onProceedAnyway = onProceed
            )
        } else {
            onProceed()
        }
    }

    LaunchedEffect(cartItems.size) {
        if (cartItems.isNotEmpty()) {
            viewModel.ensurePosCheckoutId()
        } else if (!isCompletingSale) {
            viewModel.resetPosCheckoutId()
        }
    }

    // Dialog States (Quantity dialog hoisted at PosScreen level above Products/Cart tabs)
    var showQuantityDialog by remember { mutableStateOf(false) }
    var productForQuantityDialog by remember { mutableStateOf<Product?>(null) }
    var selectedCartLine by remember { mutableStateOf<CartItem?>(null) }
    var selectedProductForVariants by remember { mutableStateOf<Product?>(null) }
    var previewProductPhoto by remember { mutableStateOf<Product?>(null) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var scannerSingleScanOnly by remember { mutableStateOf(false) }
    var showDailySummary by remember { mutableStateOf(false) }
    var showSalesHistory by remember { mutableStateOf(false) }
    var showReturnsDialog by remember { mutableStateOf(false) }
    var showOrdersDialog by remember { mutableStateOf(false) }
    LaunchedEffect(openOrdersDialogRequested) {
        if (openOrdersDialogRequested) {
            showOrdersDialog = true
            viewModel.consumeOpenOrdersDialogRequest()
        }
    }
    var showOffersDialog by remember { mutableStateOf(false) }
    var showOfflineSyncDialog by remember { mutableStateOf(false) }
    var showCashCalculator by remember { mutableStateOf(false) }
    var showSelectCustomerDialog by remember { mutableStateOf(false) }
    var showAddCustomerModal by remember { mutableStateOf(false) }
    var showDiscountDialog by remember { mutableStateOf(false) }
    var showHeldBillsDialog by remember { mutableStateOf(false) }
    var showVoiceSearchDialog by remember { mutableStateOf(false) }
    var showCouponLoyaltyDialog by remember { mutableStateOf(false) }
    var showGallaDialog by remember { mutableStateOf(false) }
    var showMoneyOverviewDialog by remember { mutableStateOf(false) }
    var completedSaleReceipt by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }
    var insufficientStockLines by remember { mutableStateOf<List<InsufficientStockLine>>(emptyList()) }
    var isPrintingEstimate by remember { mutableStateOf(false) }
    var pendingEstimatePrintSnapshot by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }
    var estimatePrinterPickerData by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    var barcodeToCreateProduct by remember { mutableStateOf<String?>(null) }
    val managedCategories by viewModel.managedCategories.collectAsState()
    val isUpdatingCategories by viewModel.isUpdatingCategories.collectAsState()
    var showManageCategoriesDialog by remember { mutableStateOf(false) }
    var categoryOverrideSignal by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var categoryRenameSignal by remember { mutableStateOf<Triple<Int, String, String>?>(null) }

    // Keep global Bluetooth/USB HID scanner capture active on POS screen,
    // while ignoring fast key capture whenever any input modal/dialog is open.
    DisposableEffect(Unit) {
        HardwareScannerManager.setCaptureScreenActive("POS", true)
        onDispose {
            HardwareScannerManager.setCaptureScreenActive("POS", false)
            HardwareScannerManager.setOtherTextFieldFocused("POS_MODAL", false)
        }
    }

    val isPosInputModalOpen = showQuantityDialog ||
        showDiscountDialog ||
        showCashCalculator ||
        showSelectCustomerDialog ||
        showAddCustomerModal ||
        barcodeToCreateProduct != null ||
        showManageCategoriesDialog ||
        showBarcodeScanner ||
        showVoiceSearchDialog ||
        showCouponLoyaltyDialog ||
        showGallaDialog ||
        showMoneyOverviewDialog ||
        showReturnsDialog ||
        showOffersDialog ||
        showSalesHistory ||
        showHeldBillsDialog ||
        showDailySummary ||
        showOfflineSyncDialog ||
        completedSaleReceipt != null ||
        estimatePrinterPickerData != null

    DisposableEffect(isPosInputModalOpen) {
        HardwareScannerManager.setOtherTextFieldFocused("POS_MODAL", isPosInputModalOpen)
        onDispose { }
    }

    val latestShowOrdersDialog by androidx.compose.runtime.rememberUpdatedState(showOrdersDialog)
    LaunchedEffect(products, isGlobalWholesaleMode, isBn) {
        HardwareScannerManager.scanEvents.collect { scannedBarcode ->
            if (latestShowOrdersDialog) return@collect
            when (
                val outcome = BarcodeScannerEngine.resolveAndAddPosScan(
                    products = products,
                    cartItems = cartItems,
                    scannedBarcode = scannedBarcode,
                    isGlobalWholesaleMode = isGlobalWholesaleMode,
                    isBn = isBn
                )
            ) {
                is PosScanResolution.AddedToCart -> {
                    val scannedProd = outcome.cartItem.product
                    val expiredInfo = resolveExpiredState(scannedProd)
                    if (expiredInfo != null) {
                        HardwareScannerManager.soundFeedback(context, isSuccess = false)
                        pendingExpiredGuard = PendingExpiredPosGuard(
                            product = scannedProd,
                            batch = expiredInfo.second,
                            parsedExpiry = expiredInfo.first,
                            onProceedAnyway = {},
                            onCancelRemove = {
                                val idx = cartItems.indexOfFirst { it.id == outcome.cartItem.id }
                                if (idx >= 0) {
                                    val cur = cartItems[idx]
                                    if (cur.quantity <= 1.0005) {
                                        cartItems.removeAt(idx)
                                    } else {
                                        cartItems[idx] = cur.copy(quantity = (cur.quantity - 1.0).coerceAtLeast(0.0))
                                    }
                                }
                            }
                        )
                    } else {
                        HardwareScannerManager.soundFeedback(context, isSuccess = true)
                    }
                }
                is PosScanResolution.OutOfStock -> {
                    HardwareScannerManager.soundFeedback(context, isSuccess = false)
                    snackbarHostState.showSnackbar(
                        message = if (isBn) {
                            "স্টক শেষ: ${outcome.displayName} (${outcome.availableText})"
                        } else {
                            "Out of stock: ${outcome.displayName} (${outcome.availableText})"
                        },
                        duration = SnackbarDuration.Short
                    )
                }
                is PosScanResolution.NotFound -> {
                    HardwareScannerManager.soundFeedback(context, isSuccess = false)
                    val result = snackbarHostState.showSnackbar(
                        message = if (isBn) "পাওয়া যায়নি: ${outcome.barcode}" else "Not found: ${outcome.barcode}",
                        actionLabel = if (isBn) "পণ্য যোগ করুন" else "Add product",
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        barcodeToCreateProduct = outcome.barcode
                    }
                }
            }
        }
    }

    val productMap = remember(products) { products.associateBy { it.id } }
    val itemsBySaleId = remember(allSaleItems) { allSaleItems.groupBy { it.saleId } }
    val todaySummary = remember(sales, allSaleItems, products, expenses, stockOutEntries, saleReturns, allReturnItems) {
        PnlCalculations.calculatePeriodSalesSummary(
            period = PnlTimeRange.TODAY,
            sales = sales,
            allSaleItems = allSaleItems,
            products = products,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems
        )
    }
    val todaySales = todaySummary.filteredSales
    val todaySalesTotal = todaySummary.totalBilledRevenue
    val todayProfit = todaySummary.grossBilledProfit

    // Filtered Products & Dynamic Categories (most products first)
    val categories = remember(products) {
        val rankedCategories = products
            .asSequence()
            .map { it.category.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key }
        listOf("All Items") + rankedCategories
    }

    val filteredProducts = remember(products, searchQuery, selectedCategory) {
        PosSearchHelper.filterAndRankProducts(
            products = products,
            searchQuery = searchQuery,
            selectedCategory = selectedCategory
        )
    }

    val modelCacheHolder = remember { HashMap<String, PosProductUiModel>() }
    val productUiModelMap by produceState<Map<String, PosProductUiModel>>(
        initialValue = emptyMap(),
        key1 = products,
        key2 = batchesByProduct
    ) {
        val updated = withContext(Dispatchers.Default) {
            PosCatalogIndexHelper.buildIncrementalModelMap(
                products = products,
                batchesByProduct = batchesByProduct,
                previousMap = modelCacheHolder,
                expiryThresholdDays = 7
            )
        }
        modelCacheHolder.clear()
        modelCacheHolder.putAll(updated)
        value = updated
    }

    val filteredModels = remember(filteredProducts, productUiModelMap) {
        filteredProducts.map { prod ->
            productUiModelMap[prod.id] ?: PosCatalogIndexHelper.buildUiModel(
                product = prod,
                productBatches = batchesByProduct[prod.id].orEmpty(),
                expiryThresholdDays = 7
            )
        }
    }

    val quickPinProducts = remember(products, pinnedQuickProductIds, allSaleItems) {
        val activeProducts = products.filter { !it.isDeleted }
        val activeMap = activeProducts.associateBy { it.id }
        val pinned = pinnedQuickProductIds.mapNotNull { activeMap[it] }
        val remainingSlots = (10 - pinned.size).coerceAtLeast(0)
        val topSold = if (remainingSlots > 0) {
            val qtyByProd = mutableMapOf<String, Double>()
            allSaleItems.forEach { item ->
                qtyByProd[item.productId] = (qtyByProd[item.productId] ?: 0.0) + item.quantity
            }
            qtyByProd.entries
                .sortedByDescending { it.value }
                .mapNotNull { activeMap[it.key] }
                .filter { it.id !in pinnedQuickProductIds }
                .take(remainingSlots)
        } else emptyList()
        val combined = (pinned + topSold)
        if (combined.size < 6) {
            val used = combined.map { it.id }.toSet()
            combined + activeProducts.filter { it.id !in used && it.currentStock > 0.0 }.take(6 - combined.size)
        } else {
            combined
        }
    }

    // Cart calculations
    val rawSubtotal = BillDiscountCalculator.round2(cartItems.sumOf { it.subtotal })
    val discountVal = discountInput.toDoubleOrNull() ?: 0.0
    val activeDiscountType = if (isPercentDiscount) BillDiscountType.PERCENT else BillDiscountType.AMOUNT
    val calculatedDiscount = BillDiscountCalculator.computeDiscountAmount(
        subtotal = rawSubtotal,
        discountType = activeDiscountType,
        discountValue = discountVal
    )
    val afterBillDiscount = (rawSubtotal - calculatedDiscount).coerceAtLeast(0.0)
    val effectiveCouponDiscount = if (appliedCouponCode.isNotBlank()) {
        BillDiscountCalculator.round2(appliedCouponDiscount.coerceIn(0.0, afterBillDiscount))
    } else 0.0
    val afterCouponDiscount = (afterBillDiscount - effectiveCouponDiscount).coerceAtLeast(0.0)
    val effectiveLoyaltyDiscount = if (selectedCustomer != null && redeemedLoyaltyPoints > 0.001) {
        BillDiscountCalculator.round2(loyaltyDiscountAmount.coerceIn(0.0, afterCouponDiscount))
    } else 0.0
    val amountBeforeRoundOff = BillDiscountCalculator.round2((afterCouponDiscount - effectiveLoyaltyDiscount).coerceAtLeast(0.0))
    val roundOffResult = RoundOffCalculator.calculate(amountBeforeRoundOff, roundOffMode)
    val finalTotal = roundOffResult.finalTotal
    val isSplitMode = selectedPaymentMode.equals(PosCreditSaleLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)

    val effectiveCashReceived = PosCreditSaleLogic.resolveEffectiveReceivedAmount(
        paymentMode = selectedPaymentMode,
        rawReceivedInput = cashReceivedInput,
        netPayable = finalTotal,
        splitCashInput = if (isSplitMode) splitCashInput else null,
        splitUpiInput = if (isSplitMode) splitUpiInput else null
    )

    val onHoldBillAction: () -> Unit = onHoldBillActionLabel@{
        if (cartItems.isEmpty()) {
            Toast.makeText(context, if (isBn) "কার্ট খালি" else "Cart is empty", Toast.LENGTH_SHORT).show()
            return@onHoldBillActionLabel
        }
        val saleId = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val rawHeldItems = cartItems.map { cItem ->
            SaleCostCalculator.normalizeSaleItem(
                SaleItem(
                    id = UUID.randomUUID().toString(),
                    saleId = saleId,
                    productId = cItem.product.id,
                    productNameEn = cItem.product.nameEn,
                    productNameBn = cItem.product.nameBn,
                    unitType = cItem.unitType,
                    quantity = cItem.quantity,
                    unitPrice = cItem.unitPrice,
                    costPrice = cItem.costPrice,
                    subtotal = BillDiscountCalculator.round2(cItem.subtotal),
                    totalCost = cItem.costPrice * cItem.quantity,
                    mrp = cItem.mrp,
                    variantBarcode = cItem.variantBarcode
                ),
                cItem.product
            )
        }
        val saleItemList = BillDiscountCalculator.applyProportionalDiscountToSaleItems(
            items = rawHeldItems,
            billDiscountAmount = calculatedDiscount
        )
        val heldSale = Sale(
            id = saleId,
            datetime = timestamp,
            totalAmount = rawSubtotal,
            discount = calculatedDiscount,
            discountType = if (calculatedDiscount > 0.0) activeDiscountType.storageKey else "",
            discountValue = if (calculatedDiscount > 0.0) BillDiscountCalculator.round2(discountVal) else 0.0,
            finalAmount = finalTotal,
            paymentMode = "HOLD",
            customerId = selectedCustomer?.id ?: "",
            customerName = selectedCustomer?.name ?: "Walk-in Customer",
            isHeld = true,
            notes = PosCreditSaleLogic.encodeHeldBillNotes(
                paymentMode = selectedPaymentMode,
                splitCashAmount = if (isSplitMode) (splitCashInput.toDoubleOrNull() ?: 0.0) else 0.0,
                splitUpiAmount = if (isSplitMode) (splitUpiInput.toDoubleOrNull() ?: 0.0) else 0.0
            ),
            receivedAmount = 0.0,
            dueAmount = 0.0,
            previousBalance = selectedCustomerLiveDue,
            staffId = billStaffId,
            staffName = billStaffName,
            dueDate = "",
            roundOffPaise = roundOffResult.deltaPaise,
            heldByDeviceId = StorePreferences.getOrCreateDeviceId(context),
            heldByDeviceName = StorePreferences.getDeviceDisplayName()
        )
        viewModel.holdSale(heldSale, saleItemList) {
            viewModel.resetPosCheckoutId()
            cartItems.clear()
            cashReceivedInput = null
            splitCashInput = ""
            splitUpiInput = ""
            discountInput = "0"
            isPercentDiscount = false
            viewModel.clearPosCoupon()
            viewModel.clearPosLoyaltyRedemption()
            viewModel.resetPosRoundOffToDefault()
            depositExtraToKhata = true
            viewModel.onPosCustomerSelected(null)
            viewModel.onPosPaymentModeChanged(PosCreditSaleLogic.PAYMENT_MODE_CASH)
            selectedPosTab = 0
            Toast.makeText(context, if (isBn) "বিল হোল্ড করা হয়েছে" else "Bill Held", Toast.LENGTH_SHORT).show()
        }
    }

    val executeCompleteSale: (Boolean) -> Unit = { allowCreditLimitOverride ->
        val selectedCustomerSnapshot = selectedCustomer
        viewModel.submitPosSale(
            rawSubtotal = rawSubtotal,
            calculatedDiscount = calculatedDiscount,
            finalTotal = finalTotal,
            staffId = billStaffId,
            staffName = billStaffName,
            isBn = isBn,
            discountType = if (calculatedDiscount > 0.0) activeDiscountType.storageKey else "",
            discountValue = if (calculatedDiscount > 0.0) BillDiscountCalculator.round2(discountVal) else 0.0,
            roundOffPaise = roundOffResult.deltaPaise,
            allowCreditLimitOverride = allowCreditLimitOverride,
            loyaltyPointsRedeemed = redeemedLoyaltyPoints,
            loyaltyDiscountAmount = effectiveLoyaltyDiscount,
            appliedCouponCode = appliedCouponCode,
            couponDiscountAmount = effectiveCouponDiscount,
            onEmptyCart = {
                Toast.makeText(context, if (isBn) "কার্ট খালি" else "Cart is empty", Toast.LENGTH_SHORT).show()
            },
            onRequireCustomer = { message ->
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                showSelectCustomerDialog = true
            },
            onSuccess = { finalSale, saleItemList, autoSwitchedToCash ->
                if (autoSwitchedToCash) {
                    Toast.makeText(
                        context,
                        if (isBn) "সম্পূর্ণ টাকা প্রাপ্ত — নগদ বিক্রয় হিসেবে সংরক্ষিত হয়েছে (₹0 বাকি)"
                        else "Full amount received — saved as Cash sale (₹0 due)",
                        Toast.LENGTH_LONG
                    ).show()
                }
                if (saleItemList.isNotEmpty()) {
                    completedSaleReceipt = finalSale to saleItemList
                }
                // Dispatch automatic background SMS (or fallback dialog only if Auto-send is OFF or SEND_SMS permission is missing)
                // after ANY sale where Khata balance changed (Credit sale OR Cash/UPI sale with Khata deposit).
                val linkedCustomer = customers.find { it.id == finalSale.customerId }
                    ?: selectedCustomerSnapshot
                val khataDeposit = com.example.util.CustomerNotificationService.resolveSaleKhataDeposit(finalSale)
                if (linkedCustomer != null && finalSale.customerId.isNotBlank() &&
                    (finalSale.dueAmount > 0.005 || khataDeposit > 0.005)
                ) {
                    runCatching {
                        val createdEntryId = viewModel.getLastCreatedLedgerEntryId(finalSale.customerId)
                        val existingToken = linkedCustomer.shareToken.trim()
                            .takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) }

                        fun dispatchSaleSms(resolvedToken: String?) {
                            val event = com.example.util.CustomerNotificationService.buildEventForSale(
                                context = context,
                                sale = finalSale,
                                items = saleItemList,
                                customer = linkedCustomer,
                                shareTokenOverride = resolvedToken
                            ) ?: return
                            com.example.util.CustomerNotificationService.dispatchPostEntrySms(
                                context = context,
                                customer = linkedCustomer,
                                event = event,
                                entryId = createdEntryId,
                                isBn = isBn,
                                label = "PosSaleCheckout"
                            )
                        }

                        if (existingToken != null || com.example.util.CustomerNotificationService.normalizePhoneNumber(linkedCustomer.phone) == null || linkedCustomer.dontSendSms) {
                            dispatchSaleSms(existingToken)
                        } else {
                            viewModel.ensureCustomerShareLink(
                                customerId = finalSale.customerId,
                                regenerate = false
                            ) { linkResult ->
                                val ensuredToken = linkResult.getOrNull()?.shareToken?.trim()
                                    ?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) }
                                dispatchSaleSms(ensuredToken)
                            }
                        }
                    }.onFailure { err ->
                        android.util.Log.e("PosScreen", "Non-fatal error dispatching sale notification SMS", err)
                    }
                }
            },
            onFailure = { errorMessage ->
                Toast.makeText(context, errorMessage, Toast.LENGTH_LONG).show()
            }
        )
    }

    val onCompleteSaleAction: () -> Unit = onCompleteSaleActionLabel@{
        if (isCompletingSale || viewModel.posIsCompletingSale.value) return@onCompleteSaleActionLabel
        if (cartItems.isEmpty()) {
            Toast.makeText(context, if (isBn) "কার্ট খালি" else "Cart is empty", Toast.LENGTH_SHORT).show()
            return@onCompleteSaleActionLabel
        }
        val dueBeforePay = (finalTotal - effectiveCashReceived).coerceAtLeast(0.0)
        // Validate missing Credit customer via ViewModel Pay handler first (before stock prompt)
        if ((dueBeforePay > 0.005 || PosCreditSaleLogic.isCreditMissingCustomer(selectedPaymentMode, selectedCustomer)) && selectedCustomer == null) {
            executeCompleteSale(false)
            return@onCompleteSaleActionLabel
        }
        val shortages = PosCartLogic.findInsufficientStockLines(
            cartItems = cartItems,
            productMap = productMap,
            isBn = isBn
        )
        if (shortages.isNotEmpty()) {
            insufficientStockLines = shortages
            return@onCompleteSaleActionLabel
        }
        executeCompleteSale(false)
    }

    val estimateBluetoothPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        }
    }

    fun showEstimatePrinterDisconnectedMessage(
        snapshot: Pair<Sale, List<SaleItem>>,
        errorDetail: String? = null
    ) {
        posScope.launch {
            val message = when {
                !errorDetail.isNullOrBlank() && isBn -> "প্রিন্ট ব্যর্থ: প্রিন্টার সংযুক্ত নেই ($errorDetail)"
                !errorDetail.isNullOrBlank() -> "Printer not connected ($errorDetail)"
                isBn -> "কোনো থার্মাল প্রিন্টার সংযুক্ত নেই"
                else -> "No thermal printer connected"
            }
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = if (isBn) "প্রিন্টার বাছুন" else "Pick Printer",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                estimatePrinterPickerData = snapshot
            }
        }
    }

    fun executeEstimateThermalPrint(
        device: BluetoothDevice,
        snapshot: Pair<Sale, List<SaleItem>>
    ) {
        if (isPrintingEstimate) return
        isPrintingEstimate = true
        val (estSale, estItems) = snapshot
        posScope.launch {
            val storeProfile = StoreInfoManager.getReceiptStoreProfile(context)
            val feedMm = StoreInfoManager.readPersistedFooterFeedMm(context)
            val result = ThermalPrintingService.printReceiptOverBluetooth(
                device = device,
                sale = estSale,
                items = estItems,
                width = StorePreferences.getPaperWidth(context),
                isBengali = StorePreferences.isReceiptBengali(context),
                storeProfile = storeProfile,
                darkness = StorePreferences.getPrintDarkness(context),
                feedMm = feedMm,
                feedCommandMode = StorePreferences.getPaperFeedCommandMode(context),
                speedMode = StorePreferences.getPrintSpeedMode(context),
                includeUpiQr = StorePreferences.isPrintDynamicUpiQrEnabled(context),
                customerRunningBalance = estSale.previousBalance.takeIf { it > 0.005 },
                isEstimate = true
            )
            isPrintingEstimate = false
            if (result.isSuccess) {
                Toast.makeText(
                    context,
                    if (isBn) "✓ আনুমানিক বিল প্রিন্ট হয়েছে" else "✓ Estimate bill printed",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                showEstimatePrinterDisconnectedMessage(
                    snapshot = snapshot,
                    errorDetail = result.exceptionOrNull()?.message
                )
            }
        }
    }

    val estimateBtPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.all { it }
        val pending = pendingEstimatePrintSnapshot
        pendingEstimatePrintSnapshot = null
        if (granted && pending != null) {
            val savedAddress = StorePreferences.getDefaultPrinterAddress(context)
            val paired = ThermalPrintingService.getPairedPrinters(context)
            val matched = paired.firstOrNull {
                savedAddress.isNotBlank() && it.address.equals(savedAddress, ignoreCase = true)
            }
            if (matched != null) {
                executeEstimateThermalPrint(matched, pending)
            } else {
                showEstimatePrinterDisconnectedMessage(pending)
            }
        } else if (!granted) {
            Toast.makeText(
                context,
                if (isBn) "ব্লুটুথ অনুমতি প্রয়োজন" else "Bluetooth permission is required to print",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val onPrintEstimateAction: () -> Unit = onPrintEstimateActionLabel@{
        if (isPrintingEstimate || isCompletingSale) return@onPrintEstimateActionLabel
        if (cartItems.isEmpty()) return@onPrintEstimateActionLabel

        // Build pure in-memory estimate snapshot: NEVER saves, updates stock, adds Khata,
        // generates a bill number, or writes to Firestore.
        val estTimestamp = System.currentTimeMillis()
        val estItems = cartItems.map { cItem ->
            SaleItem(
                id = "",
                saleId = "",
                productId = cItem.product.id,
                productNameEn = cItem.product.nameEn,
                productNameBn = cItem.product.nameBn,
                unitType = cItem.unitType,
                quantity = cItem.quantity,
                unitPrice = cItem.unitPrice,
                costPrice = cItem.costPrice,
                subtotal = BillDiscountCalculator.round2(cItem.subtotal),
                totalCost = cItem.costPrice * cItem.quantity,
                mrp = cItem.mrp,
                variantBarcode = cItem.variantBarcode
            )
        }
        val estNotes = if (isSplitMode) {
            val splitCash = splitCashInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            val splitUpi = splitUpiInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            SplitPaymentLogic.encodeSplitNotes("", splitCash, splitUpi)
        } else {
            ""
        }
        val estPrevDue = if (selectedCustomer != null && selectedCustomerLiveDue > 0.005) {
            selectedCustomerLiveDue
        } else {
            0.0
        }
        val estSale = Sale(
            id = "",
            datetime = estTimestamp,
            totalAmount = rawSubtotal,
            discount = calculatedDiscount,
            discountType = if (calculatedDiscount > 0.0) activeDiscountType.storageKey else "",
            discountValue = if (calculatedDiscount > 0.0) BillDiscountCalculator.round2(discountVal) else 0.0,
            appliedCouponCode = if (effectiveCouponDiscount > 0.005) appliedCouponCode.trim() else "",
            couponDiscountAmount = effectiveCouponDiscount,
            loyaltyPointsRedeemed = if (effectiveLoyaltyDiscount > 0.005) redeemedLoyaltyPoints else 0.0,
            loyaltyDiscountAmount = effectiveLoyaltyDiscount,
            finalAmount = finalTotal,
            paymentMode = selectedPaymentMode,
            customerId = selectedCustomer?.id ?: "",
            customerName = selectedCustomer?.name ?: "",
            isHeld = false,
            notes = estNotes,
            receivedAmount = 0.0,
            dueAmount = 0.0,
            previousBalance = estPrevDue,
            roundOffPaise = roundOffResult.deltaPaise
        )
        val snapshot = estSale to estItems

        val savedAddress = StorePreferences.getDefaultPrinterAddress(context)
        if (savedAddress.isBlank()) {
            showEstimatePrinterDisconnectedMessage(snapshot)
            return@onPrintEstimateActionLabel
        }
        if (!ThermalPrintingService.hasBluetoothPermission(context)) {
            pendingEstimatePrintSnapshot = snapshot
            estimateBtPermissionLauncher.launch(estimateBluetoothPermissions)
            return@onPrintEstimateActionLabel
        }
        val paired = ThermalPrintingService.getPairedPrinters(context)
        val matched = paired.firstOrNull { it.address.equals(savedAddress, ignoreCase = true) }
        if (matched == null) {
            showEstimatePrinterDisconnectedMessage(snapshot)
        } else {
            executeEstimateThermalPrint(matched, snapshot)
        }
    }

    val appColors = MaterialTheme.appColors
    Box(modifier = Modifier.fillMaxSize().background(appColors.background)) {
        val topActionRowContent: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isGlobalWholesaleMode) MaterialTheme.colorScheme.primary else appColors.lightGreenTint,
                        border = BorderStroke(1.dp, if (isGlobalWholesaleMode) MaterialTheme.colorScheme.primary else appColors.selectedQuickCashBg),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable {
                                isGlobalWholesaleMode = !isGlobalWholesaleMode
                                val updated = cartItems.map { item ->
                                    if (item.variantBarcode.isNotBlank() || PosCartLogic.isFreeGiftLine(item)) {
                                        item
                                    } else {
                                        val wholesaleOn = isGlobalWholesaleMode && item.product.wholesalePrice > 0.0
                                        val rate = PosCartLogic.resolveEffectiveUnitPrice(
                                            product = item.product,
                                            unitType = item.unitType,
                                            isWholesale = wholesaleOn
                                        )
                                        item.copy(unitPrice = rate, isWholesaleApplied = wholesaleOn)
                                    }
                                }
                                cartItems.clear()
                                cartItems.addAll(updated)
                                Toast.makeText(context, if (isGlobalWholesaleMode) "Wholesale Mode Active" else "Retail Mode Active", Toast.LENGTH_SHORT).show()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ShoppingBag,
                                contentDescription = null,
                                tint = if (isGlobalWholesaleMode) MaterialTheme.colorScheme.onPrimary else appColors.successGreen,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isGlobalWholesaleMode) "✓ Wholesale" else (if (isBn) "খুচরা" else "Retail"),
                                color = if (isGlobalWholesaleMode) MaterialTheme.colorScheme.onPrimary else appColors.successGreen,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    val isGallaClosedToday = !liveGallaSummary.hasUnclosedActivity && liveGallaSummary.todayClosingsCount > 0
                    val gallaBadgeBg = if (isGallaClosedToday) appColors.lightGreenTint else appColors.lightGoldTint
                    val gallaBadgeAccent = if (isGallaClosedToday) appColors.successGreen else appColors.warningAccent
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = gallaBadgeBg,
                        border = BorderStroke(1.dp, gallaBadgeAccent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable { showGallaDialog = true }
                            .testTag("pos_live_galla_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(gallaBadgeAccent, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Icon(
                                imageVector = Icons.Default.PointOfSale,
                                contentDescription = if (isBn) "দৈনিক গাল্লা খুলুন" else "Open Daily Galla",
                                tint = gallaBadgeAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${if (isBn) "গাল্লা" else "Galla"} ${PnlCalculations.formatInr(liveGallaSummary.expectedCash)}${if (isGallaClosedToday) " ✓" else ""}",
                                color = gallaBadgeAccent,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    val totalBusinessMoney = com.example.util.BillDiscountCalculator.round2(
                        liveGallaSummary.expectedCash +
                            (cashBalances?.reserveBalance ?: 0.0) +
                            (cashBalances?.bankBalance ?: 0.0)
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.infoTint,
                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable { showMoneyOverviewDialog = true }
                            .testTag("pos_money_overview_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = if (isBn) "ব্যবসার টাকার হিসাব" else "Open Money Overview",
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${if (isBn) "টাকা" else "Money"} ${PnlCalculations.formatInr(totalBusinessMoney)}",
                                color = appColors.infoAccent,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.returnTint,
                        border = BorderStroke(1.dp, appColors.returnBorder),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable { showReturnsDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Default.AssignmentReturn, contentDescription = null, tint = appColors.returnBorder, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "ফেরত" else "Return",
                                color = appColors.returnBorder,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable { showOffersDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Default.LocalOffer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "অফার" else "Offers",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (pendingOnlineOrdersCount > 0) appColors.lightRedTint else appColors.cardSurface,
                        border = BorderStroke(
                            1.dp,
                            if (pendingOnlineOrdersCount > 0) appColors.dangerAccent.copy(alpha = 0.55f) else appColors.cardBorder
                        ),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable { showOrdersDialog = true }
                            .testTag("pos_orders_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Default.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "অর্ডার" else "Orders",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (pendingOnlineOrdersCount > 0) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFFDC2626),
                                    modifier = Modifier.testTag("pos_orders_badge")
                                ) {
                                    Text(
                                        text = if (pendingOnlineOrdersCount > 99) "99+" else pendingOnlineOrdersCount.toString(),
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGoldTint,
                        border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable {
                                if (heldSales.isNotEmpty()) {
                                    showHeldBillsDialog = true
                                } else if (cartItems.isNotEmpty()) {
                                    onHoldBillAction()
                                } else {
                                    showHeldBillsDialog = true
                                }
                            }
                            .testTag("pos_held_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Default.Pause, contentDescription = null, tint = appColors.warningAccent, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${if (isBn) "হোল্ড" else "Held"} (${heldSales.size})",
                                color = appColors.warningAccent,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.infoTint,
                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable { showSalesHistory = true }
                            .testTag("pos_history_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isTablet) 7.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "ইতিহাস" else "History",
                                color = appColors.infoAccent,
                                fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (syncStatus == SyncStatus.LIVE_ACTIVE) appColors.lightGreenTint else appColors.lightGoldTint,
                    border = BorderStroke(
                        1.dp,
                        if (syncStatus == SyncStatus.LIVE_ACTIVE) appColors.selectedQuickCashBg else appColors.warningAccent.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                        .clickable { showOfflineSyncDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(
                                    if (syncStatus == SyncStatus.LIVE_ACTIVE) appColors.successGreen else appColors.warningAccent,
                                    CircleShape
                                )
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Icon(
                            imageVector = if (syncStatus == SyncStatus.LIVE_ACTIVE) Icons.Default.CloudDone else Icons.Default.CloudOff,
                            contentDescription = "Sync Status",
                            tint = if (syncStatus == SyncStatus.LIVE_ACTIVE) appColors.successGreen else appColors.warningAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        val collapsibleToolsHeaderContent: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth()) {
                topActionRowContent()

                // Today's Sales Banner Widget
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightGreenTint,
                    border = BorderStroke(1.dp, appColors.selectedQuickCashBg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .clickable { showDailySummary = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Leaderboard,
                                contentDescription = null,
                                tint = appColors.successGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${if (isBn) "আজকের বিক্রয়:" else "Today's Sales:"} ${PnlCalculations.formatInr(todaySalesTotal)}",
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(12.5.sp, 13.5.sp),
                                color = appColors.successGreen
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${if (isBn) "লাভ:" else "Profit:"} ${PnlCalculations.formatInr(todayProfit)}",
                                fontSize = adaptiveBodySize(11.5.sp, 13.sp),
                                color = if (todayProfit < -0.005) appColors.dangerAccent else appColors.successGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = appColors.selectedQuickCashBg
                            ) {
                                Text(
                                    text = "${todaySales.size} ${if (isBn) "বিল" else "Bills"} >",
                                    fontSize = adaptiveBodySize(10.5.sp, 12.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.successGreen,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Quick-Pin Favorites / Fast-Moving Rush-Hour Bar
                if (quickPinProducts.isNotEmpty() && searchQuery.isBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pos_quick_pin_strip"),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(quickPinProducts, key = { "qpin_${it.id}" }) { quickProd ->
                            val isPinned = quickProd.id in pinnedQuickProductIds
                            val quickLabel = if (isBn && quickProd.nameBn.isNotBlank()) quickProd.nameBn else quickProd.nameEn.ifBlank { quickProd.nameBn }
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (isPinned) appColors.lightGoldTint else appColors.elevatedSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isPinned) appColors.warningAccent.copy(alpha = 0.5f) else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        guardExpiredBeforeAdd(quickProd) {
                                            val unit = PosCartLogic.resolveQuickAddUnit(quickProd)
                                            PosCartLogic.addOrMergeItem(
                                                cartItems = cartItems,
                                                product = quickProd,
                                                unitType = unit,
                                                quantity = 1.0,
                                                isGlobalWholesaleMode = isGlobalWholesaleMode
                                            )
                                        }
                                    }
                                    .testTag("pos_quick_pin_${quickProd.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (isPinned) {
                                        Icon(
                                            imageVector = Icons.Default.PushPin,
                                            contentDescription = null,
                                            tint = appColors.warningAccent,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                    Text(
                                        text = "$quickLabel • ₹${formatPosStockValue(quickProd.sellingPrice)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        val pinnedSearchAndCategoriesContent: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(appColors.background)
                    .testTag("pos_pinned_search_categories")
            ) {
                Spacer(modifier = Modifier.height(3.dp))

                val searchFocusRequester = remember { FocusRequester() }
                val searchBarInteraction = remember { MutableInteractionSource() }

                // Compact Single-Line Search Bar & Voice / Scan Controls (42.dp height)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(
                            1.dp,
                            if (searchQuery.isNotBlank()) MaterialTheme.colorScheme.primary else appColors.cardBorder
                        ),
                        modifier = Modifier
                            .weight(1f, fill = !isTablet)
                            .then(if (isTablet) Modifier.widthIn(max = TABLET_MAX_CONTROL_WIDTH) else Modifier)
                            .height(42.dp)
                            .clickable(
                                interactionSource = searchBarInteraction,
                                indication = null
                            ) {
                                searchFocusRequester.requestFocus()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = if (searchQuery.isNotBlank()) MaterialTheme.colorScheme.primary else appColors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = if (isBn) "পণ্য বা বারকোড খুঁজুন..." else "Search item or barcode...",
                                        fontSize = adaptiveBodySize(13.sp, 13.5.sp),
                                        color = appColors.textMuted,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    maxLines = 1,
                                    textStyle = TextStyle(
                                        color = appColors.textPrimary,
                                        fontSize = adaptiveBodySize(13.sp, 13.5.sp),
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                        .testTag("pos_search_input")
                                )
                            }
                            if (searchQuery.isNotBlank()) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable { searchQuery = "" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear",
                                        tint = appColors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.infoTint,
                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showVoiceSearchDialog = true }
                            .testTag("pos_voice_search_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = if (isBn) "ভয়েস সার্চ" else "Voice item search",
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Button(
                        onClick = {
                            scannerSingleScanOnly = false
                            showBarcodeScanner = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .height(42.dp)
                            .testTag("pos_scan_barcode_button")
                    ) {
                        Icon(imageVector = Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isBn) "স্ক্যান" else "Scan", fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(13.sp, 13.5.sp))
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Category Filter Chips (pinned below Search)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(categories, key = { it }) { cat ->
                        val isSelected = selectedCategory == cat
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else appColors.cardSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                                .clickable { selectedCategory = cat }
                        ) {
                            Text(
                                text = cat,
                                fontSize = adaptiveBodySize(11.5.sp, 13.sp),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = if (isTablet) 7.dp else 5.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.65f))
            }
        }

        val openVariantSelectorStable: (Product) -> Unit = remember {
            { prod -> selectedProductForVariants = prod }
        }
        val openQuantityDialogStable: (Product, CartItem?) -> Unit = remember {
            { prod, line ->
                selectedCartLine = line?.takeIf { it.quantity > 0.0 }
                productForQuantityDialog = prod
                showQuantityDialog = true
            }
        }
        val previewPhotoStable: (Product) -> Unit = remember {
            { prod -> previewProductPhoto = prod }
        }
        val latestGuardExpiredBeforeAdd by rememberUpdatedState(guardExpiredBeforeAdd)
        val stableGuardExpiredBeforeAdd: (Product, () -> Unit) -> Unit = remember {
            { prod, onProceed -> latestGuardExpiredBeforeAdd(prod, onProceed) }
        }

        val productsGridContent: @Composable () -> Unit = {
            PosProductsGridPane(
                viewModel = viewModel,
                hasAnyCatalogProducts = products.isNotEmpty(),
                filteredModels = filteredModels,
                cartItems = cartItems,
                selectedCategory = selectedCategory,
                searchQuery = searchQuery,
                pinnedQuickProductIds = pinnedQuickProductIds,
                isBn = isBn,
                isTablet = isTablet,
                isExpanded = isExpanded,
                isGlobalWholesaleMode = isGlobalWholesaleMode,
                guardExpiredBeforeAdd = stableGuardExpiredBeforeAdd,
                onOpenVariantSelector = openVariantSelectorStable,
                onOpenQuantityDialog = openQuantityDialogStable,
                onPreviewProductPhoto = previewPhotoStable,
                collapsibleToolsHeaderContent = collapsibleToolsHeaderContent,
                pinnedSearchAndCategoriesContent = pinnedSearchAndCategoriesContent
            )
        }

        val customerHasPriorBills = remember(selectedCustomer?.id, sales) {
            val cid = selectedCustomer?.id ?: return@remember false
            sales.any { !it.isDeleted && !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) && it.customerId == cid }
        }

        val cartPaneContent: @Composable (Boolean) -> Unit = { isEmbeddedRightPane ->
            PosCartView(
                cartItems = cartItems,
                customers = customers,
                currentUser = currentUser,
                selectedCustomer = selectedCustomer,
                selectedCustomerPreviousDue = selectedCustomerLiveDue,
                selectedPaymentMode = selectedPaymentMode,
                cashReceivedInput = cashReceivedInput,
                splitCashInput = splitCashInput,
                splitUpiInput = splitUpiInput,
                discountInput = discountInput,
                roundOffResult = roundOffResult,
                depositExtraToKhata = depositExtraToKhata,
                rawSubtotal = rawSubtotal,
                calculatedDiscount = calculatedDiscount,
                appliedCouponCode = appliedCouponCode,
                appliedCouponDiscount = effectiveCouponDiscount,
                redeemedLoyaltyPoints = redeemedLoyaltyPoints,
                loyaltyDiscountAmount = effectiveLoyaltyDiscount,
                customerHasPriorBills = customerHasPriorBills,
                finalTotal = finalTotal,
                effectiveCashReceived = effectiveCashReceived,
                isBn = isBn,
                isTablet = isTablet,
                isEmbeddedRightPane = isEmbeddedRightPane,
                isCompletingSale = isCompletingSale,
                isPrintingEstimate = isPrintingEstimate,
                highlightCustomerError = highlightCustomerError ||
                    PosCreditSaleLogic.isCreditMissingCustomer(selectedPaymentMode, selectedCustomer),
                onBackToProducts = { selectedPosTab = 0 },
                onScanBarcode = {
                    scannerSingleScanOnly = true
                    showBarcodeScanner = true
                },
                onSelectPaymentMode = { mode ->
                    viewModel.onPosPaymentModeChanged(mode, currentNetPayable = finalTotal)
                    if (mode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true) && selectedCustomer == null) {
                        showSelectCustomerDialog = true
                    }
                },
                onCashReceivedChange = { cashReceivedInput = it },
                onSplitInputsChange = { cashVal, upiVal ->
                    splitCashInput = cashVal
                    splitUpiInput = upiVal
                },
                onToggleDepositExtraToKhata = { depositExtraToKhata = it },
                onOpenCashCalculator = { showCashCalculator = true },
                onOpenSelectCustomer = { showSelectCustomerDialog = true },
                onClearCustomer = { viewModel.onPosCustomerSelected(null) },
                onOpenAddCustomer = { showAddCustomerModal = true },
                onOpenDiscountDialog = {
                    if (currentUser?.canGiveDiscount != false) {
                        showDiscountDialog = true
                    } else if (onRequestOwnerPinUnlock != null) {
                        onRequestOwnerPinUnlock(if (isBn) "বিল ডিসকাউন্ট" else "Bill Discount") {
                            showDiscountDialog = true
                        }
                    } else {
                        Toast.makeText(
                            context,
                            if (isBn) "ডিসকাউন্ট দেওয়ার অনুমতি নেই" else "No permission to apply bill discounts",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onClearDiscount = {
                    discountInput = "0"
                    isPercentDiscount = false
                },
                onSelectRoundOffMode = { mode ->
                    viewModel.onPosRoundOffModeChanged(mode)
                },
                onUpdateItemQty = { itemId, newQty ->
                    val idx = cartItems.indexOfFirst { it.id == itemId }
                    if (idx >= 0) {
                        if (newQty <= 1e-6) cartItems.removeAt(idx)
                        else cartItems[idx] = cartItems[idx].copy(
                            quantity = PosCartLogic.normalizeQuantityForUnit(newQty, cartItems[idx].unitType),
                            exactSubtotal = null
                        )
                    }
                },
                onTapItemQuantity = { item ->
                    val liveProd = productMap[item.product.id] ?: item.product
                    selectedCartLine = item
                    productForQuantityDialog = liveProd
                    showQuantityDialog = true
                },
                onToggleWholesale = { itemId ->
                    val idx = cartItems.indexOfFirst { it.id == itemId }
                    if (idx >= 0) {
                        val item = cartItems[idx]
                        if (item.product.wholesalePrice > 0.0 && item.variantBarcode.isBlank() && !PosCartLogic.isFreeGiftLine(item)) {
                            val nextWholesale = !item.isWholesaleApplied
                            val newPrice = PosCartLogic.resolveEffectiveUnitPrice(
                                product = item.product,
                                unitType = item.unitType,
                                isWholesale = nextWholesale
                            )
                            cartItems[idx] = item.copy(
                                unitPrice = newPrice,
                                isWholesaleApplied = nextWholesale,
                                exactSubtotal = null
                            )
                        }
                    }
                },
                onRemoveItem = { itemId ->
                    cartItems.removeAll { it.id == itemId }
                },
                onClearCart = {
                    if (!isCompletingSale) {
                        viewModel.resetPosCheckoutId()
                        cartItems.clear()
                        cashReceivedInput = null
                        splitCashInput = ""
                        splitUpiInput = ""
                        discountInput = "0"
                        isPercentDiscount = false
                        viewModel.clearPosCoupon()
                        viewModel.clearPosLoyaltyRedemption()
                        viewModel.resetPosRoundOffToDefault()
                        depositExtraToKhata = true
                        viewModel.onPosCustomerSelected(null)
                        viewModel.onPosPaymentModeChanged(PosCreditSaleLogic.PAYMENT_MODE_CASH)
                    }
                },
                onOpenCouponLoyalty = { showCouponLoyaltyDialog = true },
                onRepeatLastBill = {
                    val cust = selectedCustomer
                    if (cust != null) {
                        viewModel.repeatCustomerLastBill(cust.id) { res ->
                            res.onSuccess { (addedCount, skippedCount) ->
                                posScope.launch {
                                    val msg = if (isBn) {
                                        if (skippedCount > 0) "আগের বিল থেকে $addedCount টি পণ্য যোগ হয়েছে ($skippedCount টি স্টকহীন)"
                                        else "আগের বিলের $addedCount টি পণ্য কার্টে যোগ হয়েছে"
                                    } else {
                                        if (skippedCount > 0) "Added $addedCount items from last bill ($skippedCount unavailable)"
                                        else "Repeated $addedCount items from last bill"
                                    }
                                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                                }
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "No repeat bill available", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onHoldBill = {
                    if (!isCompletingSale) {
                        onHoldBillAction()
                    }
                },
                onCompleteSale = onCompleteSaleAction,
                onPrintEstimate = onPrintEstimateAction
            )
        }

        if (isExpanded) {
            // Expanded / landscape tablet: Two-pane layout (~67% products left scrolling as one list, ~33% fixed bill panel right)
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(0.67f)
                        .fillMaxHeight()
                ) {
                    productsGridContent()
                }
                VerticalDivider(color = appColors.divider, thickness = 1.dp)
                Surface(
                    color = appColors.background,
                    modifier = Modifier
                        .weight(0.33f)
                        .fillMaxHeight()
                        .testTag("pos_tablet_cart_pane")
                ) {
                    cartPaneContent(true)
                }
            }
        } else {
            // Phone (Compact) & Medium tablet: single-pane tab layout
            Column(modifier = Modifier.fillMaxSize()) {
                if (selectedPosTab == 1) {
                    topActionRowContent()
                }

                TabRow(
                    selectedTabIndex = selectedPosTab,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    indicator = { tabPositions ->
                        TabRowDefaults.Indicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedPosTab]),
                            color = MaterialTheme.colorScheme.primary,
                            height = 3.dp
                        )
                    }
                ) {
                    Tab(
                        selected = selectedPosTab == 0,
                        onClick = { selectedPosTab = 0 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("📦", fontSize = 14.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${if (isBn) "পণ্য" else "Products"} (${filteredProducts.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                                    color = if (selectedPosTab == 0) MaterialTheme.colorScheme.primary else appColors.textSecondary
                                )
                            }
                        }
                    )
                    Tab(
                        selected = selectedPosTab == 1,
                        onClick = { selectedPosTab = 1 },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("🛒", fontSize = 14.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "বিল / কার্ট" else "Bill / Cart",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                                    color = if (selectedPosTab == 1) MaterialTheme.colorScheme.primary else appColors.textSecondary
                                )
                                if (cartItems.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "${cartItems.size}",
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    )
                }

                if (selectedPosTab == 0) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        productsGridContent()
                    }
                } else {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        cartPaneContent(false)
                    }
                }
            }
        }

        // Floating Bottom Cart Banner (only when NOT in Expanded two-pane mode)
        if (!isExpanded && selectedPosTab == 0 && cartItems.isNotEmpty()) {
            val totalBillAmount = cartItems.sumOf { it.subtotal }
            val totalBillUnits = cartItems.size

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(if (isTablet) Modifier.widthIn(max = TABLET_MAX_CONTROL_WIDTH) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .clickable { selectedPosTab = 1 }
                    .testTag("floating_cart_banner")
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
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingBag,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "$totalBillUnits ${if (totalBillUnits > 1) "items in bill" else "item in bill"}",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = adaptiveBodySize(13.sp, 14.sp)
                            )
                            Text(
                                text = "Total: ₹${"%.2f".format(totalBillAmount)}",
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.minimumInteractiveComponentSize() else Modifier)
                            .clickable { selectedPosTab = 1 }
                    ) {
                        Text(
                            text = if (isBn) "বিল দেখুন →" else "View Bill →",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (!isExpanded && cartItems.isNotEmpty()) 80.dp else 16.dp)
        )
    }

    if (barcodeToCreateProduct != null) {
        AddEditProductDialog(
            initialProduct = Product(
                id = UUID.randomUUID().toString(),
                barcode = barcodeToCreateProduct!!
            ),
            isEditMode = false,
            existingProducts = products,
            managedCategories = managedCategories,
            externalCategorySelection = categoryOverrideSignal,
            externalCategoryRename = categoryRenameSignal,
            onOpenCategoryManager = { showManageCategoriesDialog = true },
            onSaveProduct = { newProduct ->
                viewModel.saveProduct(newProduct) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync product",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                barcodeToCreateProduct = null
            },
            onSaveAndAddAnother = { newProduct ->
                viewModel.saveProduct(newProduct) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync product",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismissRequest = { barcodeToCreateProduct = null }
        )
    }

    if (showManageCategoriesDialog) {
        ManageCategoriesDialog(
            categories = managedCategories,
            products = products,
            isUpdating = isUpdatingCategories,
            allowTapToSelect = true,
            onSelectCategory = { picked ->
                categoryOverrideSignal = ((categoryOverrideSignal?.first ?: 0) + 1) to picked
                showManageCategoriesDialog = false
            },
            onAddCategory = { newCat, cb ->
                viewModel.addProductCategory(newCat, cb)
            },
            onRenameCategory = { oldName, newName, cb ->
                viewModel.renameProductCategory(oldName, newName) { res ->
                    res.onSuccess { outcome ->
                        categoryRenameSignal = Triple(
                            (categoryRenameSignal?.first ?: 0) + 1,
                            outcome.oldName,
                            outcome.newName
                        )
                    }
                    cb(res)
                }
            },
            onDeleteCategory = { targetName, replacementName, cb ->
                viewModel.deleteProductCategory(targetName, replacementName) { res ->
                    res.onSuccess { outcome ->
                        val fallbackCat = outcome.replacementName
                            ?: managedCategories.firstOrNull { !it.equals(outcome.deletedName, ignoreCase = true) }
                            ?: "Other"
                        categoryRenameSignal = Triple(
                            (categoryRenameSignal?.first ?: 0) + 1,
                            outcome.deletedName,
                            fallbackCat
                        )
                    }
                    cb(res)
                }
            },
            onRestoreDefaults = { cb ->
                viewModel.restoreDefaultCategories(cb)
            },
            onDismissRequest = { showManageCategoriesDialog = false }
        )
    }

    // Hoisted Modal: Item Quantity / Weight (shared across Products and Cart tabs)
    val modalProduct = productForQuantityDialog
    if (showQuantityDialog && modalProduct != null) {
        val editingLine = selectedCartLine
        val otherCartPrimaryQty = totalPrimaryQtyInCart(
            product = modalProduct,
            cartItems = cartItems,
            excludeCartItemId = editingLine?.id
        )
        ItemQuantityModal(
            product = modalProduct,
            existingCartItem = editingLine,
            alreadyInCartPrimaryQty = otherCartPrimaryQty,
            isGlobalWholesaleMode = isGlobalWholesaleMode,
            onDismissRequest = {
                showQuantityDialog = false
                productForQuantityDialog = null
                selectedCartLine = null
            },
            onAddToCart = { newItem ->
                val updatedExisting = editingLine != null &&
                    PosCartLogic.replaceCartLineById(cartItems, editingLine.id, newItem)
                if (!updatedExisting) {
                    PosCartLogic.addOrMergeItem(
                        cartItems = cartItems,
                        product = newItem.product,
                        unitType = newItem.unitType,
                        quantity = newItem.quantity,
                        variantUnitPrice = if (newItem.variantBarcode.isNotBlank()) newItem.unitPrice else null,
                        costPriceOverride = newItem.costPrice,
                        mrpOverride = newItem.mrp,
                        variantBarcode = newItem.variantBarcode,
                        isGlobalWholesaleMode = newItem.isWholesaleApplied || isGlobalWholesaleMode,
                        exactSubtotal = newItem.exactSubtotal
                    )
                }
                showQuantityDialog = false
                productForQuantityDialog = null
                selectedCartLine = null
            }
        )
    }

    // Dialog: Barcode Variant Selector
    if (selectedProductForVariants != null) {
        val variantProduct = selectedProductForVariants!!
        val variantList = remember(variantProduct.id, variantProduct.barcodeVariantsJson) {
            parsePosBarcodeVariants(variantProduct)
        }
        BarcodeVariantSelectorDialog(
            product = variantProduct,
            variants = variantList,
            isBn = isBn,
            onDismissRequest = { selectedProductForVariants = null },
            onSelectVariant = { unitType, unitPrice, costPrice, mrp, variantBarcode ->
                val isStandardBase = variantBarcode.isBlank() &&
                    unitType.equals(variantProduct.unitType.trim(), ignoreCase = true) &&
                    !PosCartLogic.isBulkTierUnit(variantProduct, unitType)
                PosCartLogic.addOrMergeItem(
                    cartItems = cartItems,
                    product = variantProduct,
                    unitType = unitType,
                    quantity = 1.0,
                    variantUnitPrice = if (isStandardBase) null else unitPrice.takeIf { it > 0.0 },
                    costPriceOverride = costPrice.takeIf { it > 0.0 },
                    mrpOverride = mrp.takeIf { it > 0.0 },
                    variantBarcode = variantBarcode,
                    isGlobalWholesaleMode = isGlobalWholesaleMode
                )
                selectedProductForVariants = null
            }
        )
    }

    // Dialog: Product Photo Preview (loads full-resolution ~1000px image with thumbnail placeholder)
    if (previewProductPhoto != null) {
        val previewProd = previewProductPhoto!!
        com.example.ui.components.ProductPhotoPreviewDialog(
            product = previewProd,
            isBn = isBn,
            resolveFullImageFile = { viewModel.resolveProductFullImageFile(it) },
            subtitleText = "₹${"%.2f".format(previewProd.sellingPrice)} / ${previewProd.unitType} • Stock: ${formatPosStockValue(previewProd.currentStock)} ${previewProd.unitType}",
            onDismissRequest = { previewProductPhoto = null }
        )
    }

    // Dialog: Cash Received Calculator
    if (showCashCalculator) {
        CashCalculatorDialog(
            netBillAmount = finalTotal,
            initialCashReceived = if (isSplitMode) {
                splitCashInput.toDoubleOrNull() ?: 0.0
            } else {
                effectiveCashReceived
            },
            allowZeroInitial = isSplitMode ||
                selectedPaymentMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true),
            onDismissRequest = { showCashCalculator = false },
            onApplyCash = { newCash ->
                val formatted = if (newCash % 1.0 == 0.0) {
                    "${newCash.toInt()}"
                } else {
                    String.format(Locale.US, "%.2f", newCash)
                }
                if (isSplitMode) {
                    val remainingUpi = SplitPaymentLogic.suggestComplementaryUpi(formatted, finalTotal)
                    splitCashInput = formatted
                    splitUpiInput = SplitPaymentLogic.formatSplitInputValue(remainingUpi)
                } else {
                    cashReceivedInput = formatted
                }
            }
        )
    }

    // Dialog: Select Customer for Credit Sale (matching Screenshot 22-02-23)
    if (showSelectCustomerDialog) {
        val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
        val isAdminForAdd = com.example.util.CustomerFormValidator.isAdminSession(
            effectiveUser = currentUser,
            activeStaffId = activeStaffId,
            ownerTempUnlocked = ownerTempUnlocked
        )
        SelectCustomerDialog(
            customers = customers,
            selectedCustomer = selectedCustomer,
            customerBalances = customerLedgerBalances,
            isAdmin = isAdminForAdd,
            onSelectCustomer = { cust ->
                viewModel.onPosCustomerSelected(cust)
            },
            onAddNewCustomer = { newCust ->
                viewModel.createCustomerWithOpeningDue(
                    customer = newCust,
                    openingDue = newCust.balance,
                    openingDueNote = if (isBn) "প্রারম্ভিক বকেয়া" else "Opening Due"
                ) { res ->
                    res.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: "Failed to save customer",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                viewModel.onPosCustomerSelected(newCust)
            },
            onAddNewCustomerWithDue = { newCust, openingDue, note, proofUri ->
                viewModel.createCustomerWithOpeningDue(
                    customer = newCust,
                    openingDue = openingDue,
                    openingDueNote = note,
                    proofPhotoUri = proofUri
                ) { res ->
                    res.onSuccess { saved ->
                        val msg = if (openingDue > 0.005) {
                            val dueFmt = if (openingDue % 1.0 == 0.0) openingDue.toLong().toString() else String.format(Locale.US, "%.2f", openingDue)
                            if (isBn) "₹$dueFmt পূর্বের বাকি সহ গ্রাহক যোগ হয়েছে" else "Customer added with ₹$dueFmt previous due"
                        } else {
                            if (isBn) "গ্রাহক যোগ হয়েছে" else "Customer Added"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        viewModel.onPosCustomerSelected(saved)
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: "Failed to save customer",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismissRequest = { showSelectCustomerDialog = false }
        )
    }

    // Modal: Add Customer Modal (matching Screenshot 22-02-30)
    if (showAddCustomerModal) {
        val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
        val isAdminForAdd = com.example.util.CustomerFormValidator.isAdminSession(
            effectiveUser = currentUser,
            activeStaffId = activeStaffId,
            ownerTempUnlocked = ownerTempUnlocked
        )
        AddCustomerModal(
            isAdmin = isAdminForAdd,
            onDismissRequest = { showAddCustomerModal = false },
            onSaveCustomer = { newCust ->
                viewModel.createCustomerWithOpeningDue(
                    customer = newCust,
                    openingDue = newCust.balance,
                    openingDueNote = if (isBn) "প্রারম্ভিক বকেয়া" else "Opening Due"
                ) { res ->
                    res.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: "Failed to save customer",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                viewModel.onPosCustomerSelected(newCust)
                showAddCustomerModal = false
            },
            onSaveCustomerWithDue = { newCust, openingDue, note, proofUri ->
                viewModel.createCustomerWithOpeningDue(
                    customer = newCust,
                    openingDue = openingDue,
                    openingDueNote = note,
                    proofPhotoUri = proofUri
                ) { res ->
                    res.onSuccess { saved ->
                        val msg = if (openingDue > 0.005) {
                            val dueFmt = if (openingDue % 1.0 == 0.0) openingDue.toLong().toString() else String.format(Locale.US, "%.2f", openingDue)
                            if (isBn) "₹$dueFmt পূর্বের বাকি সহ গ্রাহক যোগ হয়েছে" else "Customer added with ₹$dueFmt previous due"
                        } else {
                            if (isBn) "গ্রাহক যোগ হয়েছে" else "Customer Added"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        viewModel.onPosCustomerSelected(saved)
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: "Failed to save customer",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                showAddCustomerModal = false
            }
        )
    }

    // Dialog: POS Barcode & QR Scanner (720p, Continuous Auto-Focus, Center Crop, Instant Local Lookup)
    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            onDismissRequest = {
                showBarcodeScanner = false
                scannerSingleScanOnly = false
            },
            initialMultiScan = if (scannerSingleScanOnly) false else StorePreferences.isScannerContinuousModeEnabled(context),
            cartTotal = finalTotal,
            cartItemCount = cartItems.size,
            onDoneToCart = {
                showBarcodeScanner = false
                scannerSingleScanOnly = false
                if (!isExpanded) {
                    selectedPosTab = 1
                }
            },
            onAddNewProduct = { unknownBarcode ->
                showBarcodeScanner = false
                scannerSingleScanOnly = false
                barcodeToCreateProduct = unknownBarcode
            },
            preCheckSuccessForBeep = { scannedCode ->
                BarcodeScannerEngine.previewPosScanIsSuccess(
                    products = products,
                    cartItems = cartItems,
                    scannedCode = scannedCode
                )
            },
            onScanWithFeedback = { scannedCode, isMultiScan ->
                when (
                    val outcome = BarcodeScannerEngine.resolveAndAddPosScan(
                        products = products,
                        cartItems = cartItems,
                        scannedBarcode = scannedCode,
                        isGlobalWholesaleMode = isGlobalWholesaleMode,
                        isBn = isBn
                    )
                ) {
                    is PosScanResolution.AddedToCart -> {
                        val scannedProd = outcome.cartItem.product
                        val expiredInfo = resolveExpiredState(scannedProd)
                        if (expiredInfo != null) {
                            showBarcodeScanner = false
                            scannerSingleScanOnly = false
                            pendingExpiredGuard = PendingExpiredPosGuard(
                                product = scannedProd,
                                batch = expiredInfo.second,
                                parsedExpiry = expiredInfo.first,
                                onProceedAnyway = {},
                                onCancelRemove = {
                                    val idx = cartItems.indexOfFirst { it.id == outcome.cartItem.id }
                                    if (idx >= 0) {
                                        val cur = cartItems[idx]
                                        if (cur.quantity <= 1.0005) {
                                            cartItems.removeAt(idx)
                                        } else {
                                            cartItems[idx] = cur.copy(quantity = (cur.quantity - 1.0).coerceAtLeast(0.0))
                                        }
                                    }
                                }
                            )
                        } else if (!isMultiScan || scannerSingleScanOnly) {
                            showBarcodeScanner = false
                            scannerSingleScanOnly = false
                        }
                        BarcodeScanFeedback.Matched(
                            barcode = outcome.barcode,
                            productName = outcome.displayName,
                            priceText = outcome.priceText,
                            itemCartQty = outcome.cartItem.quantity,
                            totalCartItems = outcome.totalCartItems,
                            cartTotal = outcome.cartTotal
                        )
                    }
                    is PosScanResolution.OutOfStock -> {
                        BarcodeScanFeedback.OutOfStock(
                            barcode = outcome.barcode,
                            productName = outcome.displayName,
                            availableText = outcome.availableText
                        )
                    }
                    is PosScanResolution.NotFound -> {
                        BarcodeScanFeedback.NotFound(barcode = outcome.barcode)
                    }
                }
            }
        )
    }

    // Dialog: Daily Sales Summary (matching Screenshot 22-03-14 & 22-03-19)
    val isLoadingOlderSales by viewModel.isLoadingOlderSales.collectAsState()
    if (showDailySummary) {
        DailySalesSummaryDialog(
            sales = sales,
            allSaleItems = allSaleItems,
            returns = saleReturns,
            allReturnItems = allReturnItems,
            products = products,
            ledgerEntries = ledgerEntries,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            customers = customers,
            staffId = billStaffId,
            staffName = billStaffName,
            canDeleteSales = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            canDeleteReturns = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            onDeleteSale = { saleId ->
                if (currentUser?.canDeleteSales != false) {
                    viewModel.deleteSale(saleId)
                    viewModel.logStaffActivity("Deleted sale #$saleId from Daily Summary", "OPERATIONS")
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "বিল মুছুন" else "Delete Sale") {
                        viewModel.deleteSale(saleId)
                        viewModel.logStaffActivity("Deleted sale #$saleId (Owner PIN override)", "OPERATIONS")
                    }
                }
            },
            onDismissDuplicate = { saleId ->
                viewModel.dismissDuplicateWarning(saleId)
                Toast.makeText(
                    context,
                    if (isBn) "ডুপ্লিকেট নয় হিসেবে চিহ্নিত হয়েছে" else "Marked as not a duplicate",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDeleteReturn = { returnId ->
                val doUndo = {
                    viewModel.deleteSaleReturn(returnId) {
                        Toast.makeText(
                            context,
                            if (isBn) "ভাউচার বাতিল হয়েছে এবং স্টক ও হিসাব পুনরুদ্ধার হয়েছে" else "Return voucher reversed & deleted",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                if (currentUser?.canDeleteSales != false) {
                    doUndo()
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "ফেরত ভাউচার বাতিল" else "Undo Return Voucher") {
                        doUndo()
                    }
                }
            },
            onProcessReturn = { saleReturn, returnItems ->
                viewModel.recordSaleReturn(saleReturn, returnItems)
            },
            onEnsureShareToken = { customerId, callback ->
                viewModel.ensureCustomerShareLink(customerId, regenerate = false) { res ->
                    callback(res.getOrNull()?.shareToken?.trim()?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) })
                }
            },
            isLoadingOlderHistory = isLoadingOlderSales,
            onLoadOlderHistory = {
                viewModel.loadOlderSalesHistory { res ->
                    res.onSuccess { loaded ->
                        val msg = if (isBn) {
                            if (loaded > 0) "$loaded টি পুরনো বিল লোড হয়েছে" else "আর কোনো পুরনো বিল নেই"
                        } else {
                            if (loaded > 0) "Loaded $loaded older bills" else "No more older bills found"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to load older bills", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onOpenGallaRegister = {
                showDailySummary = false
                showGallaDialog = true
            },
            onDismissRequest = { showDailySummary = false }
        )
    }

    if (showGallaDialog) {
        GallaRegisterDialog(
            viewModel = viewModel,
            staffId = billStaffId,
            staffName = billStaffName,
            onDismissRequest = { showGallaDialog = false }
        )
    }

    if (showMoneyOverviewDialog) {
        MoneyOverviewDialog(
            viewModel = viewModel,
            liveGallaSummary = liveGallaSummary,
            onOpenGallaRegister = {
                showMoneyOverviewDialog = false
                showGallaDialog = true
            },
            onDismissRequest = { showMoneyOverviewDialog = false }
        )
    }

    // Full-Screen: Sales History Browser & Itemized Bill Details
    if (showSalesHistory) {
        SalesHistoryDialog(
            sales = sales,
            allSaleItems = allSaleItems,
            products = products,
            customers = customers,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            staffId = billStaffId,
            staffName = billStaffName,
            initialSaleId = null,
            canDeleteSales = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            canDeleteReturns = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            onDeleteSale = { saleId ->
                if (currentUser?.canDeleteSales != false) {
                    viewModel.deleteSale(saleId)
                    viewModel.logStaffActivity("Deleted sale #$saleId from Sales History", "OPERATIONS")
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "বিল মুছুন" else "Delete Sale") {
                        viewModel.deleteSale(saleId)
                        viewModel.logStaffActivity("Deleted sale #$saleId (Owner PIN override)", "OPERATIONS")
                    }
                }
            },
            onDismissDuplicate = { saleId ->
                viewModel.dismissDuplicateWarning(saleId)
                Toast.makeText(
                    context,
                    if (isBn) "ডুপ্লিকেট নয় হিসেবে চিহ্নিত হয়েছে" else "Marked as not a duplicate",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDeleteReturn = { returnId ->
                val doUndo = {
                    viewModel.deleteSaleReturn(returnId) {
                        Toast.makeText(
                            context,
                            if (isBn) "ভাউচার বাতিল হয়েছে এবং স্টক ও হিসাব পুনরুদ্ধার হয়েছে" else "Return voucher reversed & deleted",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                if (currentUser?.canDeleteSales != false) {
                    doUndo()
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "ফেরত ভাউচার বাতিল" else "Undo Return Voucher") {
                        doUndo()
                    }
                }
            },
            onProcessReturn = { saleReturn, returnItems ->
                viewModel.recordSaleReturn(saleReturn, returnItems)
            },
            onEnsureShareToken = { customerId, callback ->
                viewModel.ensureCustomerShareLink(customerId, regenerate = false) { res ->
                    callback(res.getOrNull()?.shareToken?.trim()?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) })
                }
            },
            isLoadingOlderHistory = isLoadingOlderSales,
            onLoadOlderHistory = {
                viewModel.loadOlderSalesHistory { res ->
                    res.onSuccess { loaded ->
                        val msg = if (isBn) {
                            if (loaded > 0) "$loaded টি পুরনো বিল লোড হয়েছে" else "আর কোনো পুরনো বিল নেই"
                        } else {
                            if (loaded > 0) "Loaded $loaded older bills" else "No more older bills found"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to load older bills", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismissRequest = { showSalesHistory = false }
        )
    }

    // Dialog: Returns & Exchanges
    if (showReturnsDialog) {
        ReturnsDialog(
            sales = sales,
            allSaleItems = allSaleItems,
            products = products,
            customers = customers,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            currentUser = currentUser,
            staffId = billStaffId,
            staffName = billStaffName,
            canDeleteReturn = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            onDeleteReturn = { returnId ->
                val doUndo = {
                    viewModel.deleteSaleReturn(returnId) {
                        Toast.makeText(
                            context,
                            if (isBn) "ভাউচার বাতিল হয়েছে এবং স্টক ও হিসাব পুনরুদ্ধার হয়েছে" else "Return voucher reversed & deleted",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                if (currentUser?.canDeleteSales != false) {
                    doUndo()
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "ফেরত ভাউচার বাতিল" else "Undo Return Voucher") {
                        doUndo()
                    }
                }
            },
            onProcessReturn = { saleReturn, returnItems ->
                viewModel.recordSaleReturn(saleReturn, returnItems) {
                    Toast.makeText(
                        context,
                        if (isBn) "ফেরত / পরিবর্তন সফলভাবে সংরক্ষিত হয়েছে" else "Return / exchange saved successfully",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismissRequest = { showReturnsDialog = false }
        )
    }

    // Dialog: Incoming Orders
    if (showOrdersDialog) {
        OrdersDialog(
            viewModel = viewModel,
            onDismissRequest = { showOrdersDialog = false }
        )
    }

    // Dialog: Unified Offers Hub & Coupons
    if (showOffersDialog) {
        UnifiedOffersHubDialog(
            rewardCoupons = rewardCoupons,
            onSaveCoupon = { coupon -> viewModel.saveRewardCoupon(coupon) },
            onDeleteCoupon = { couponId -> viewModel.deleteRewardCoupon(couponId) },
            onDismissRequest = { showOffersDialog = false }
        )
    }

    // Dialog: Smart Voice Billing 2.0
    if (showVoiceSearchDialog) {
        val canGiveDiscountPerm = currentUser?.canGiveDiscount != false
        val activeVoiceDiscountLabel = remember(discountInput, isPercentDiscount) {
            val dVal = discountInput.toDoubleOrNull() ?: 0.0
            when {
                dVal <= 0.0 -> ""
                isPercentDiscount -> "${PosCartLogic.formatCleanNumber(dVal)}%"
                else -> "₹${PosCartLogic.formatCleanNumber(dVal)}"
            }
        }
        VoiceSearchSheet(
            products = products,
            isGlobalWholesaleMode = isGlobalWholesaleMode,
            localeOption = voiceLocaleOption,
            autoAddSingleMatch = voiceAutoAddSingleMatch,
            continuousMode = voiceContinuousMode,
            soundFeedbackEnabled = voiceSoundFeedbackEnabled,
            spokenConfirmEnabled = voiceSpokenConfirmEnabled,
            aiBoostEnabled = voiceAiBoostEnabled,
            aiBoostState = voiceAiBoostState,
            cartItems = cartItems.toList(),
            selectedCustomerName = selectedCustomer?.name.orEmpty(),
            selectedPaymentMode = selectedPaymentMode,
            discountLabel = activeVoiceDiscountLabel,
            payableTotal = finalTotal,
            canGiveDiscount = canGiveDiscountPerm,
            isBn = isBn,
            onLocaleChange = { viewModel.setVoiceLocaleOption(it) },
            onToggleAutoAdd = { viewModel.setVoiceAutoAddSingleMatch(it) },
            onToggleContinuousMode = { viewModel.setVoiceContinuousMode(it) },
            onToggleSoundFeedback = { viewModel.setVoiceSoundFeedbackEnabled(it) },
            onToggleSpokenConfirm = { viewModel.setVoiceSpokenConfirmEnabled(it) },
            onToggleAiBoost = { viewModel.setVoiceAiBoostEnabled(it) },
            onTriggerAiBoost = { spoken, hypotheses, onResolved ->
                viewModel.resolveVoiceOrderWithAi(
                    spokenTranscript = spoken,
                    hypotheses = hypotheses,
                    isGlobalWholesaleMode = isGlobalWholesaleMode,
                    isBn = isBn,
                    onResolved = onResolved
                )
            },
            onTriggerAiBoostWithCommands = { spoken, hypotheses, onResolved ->
                viewModel.resolveVoiceOrderAndCommandsWithAi(
                    spokenTranscript = spoken,
                    hypotheses = hypotheses,
                    isGlobalWholesaleMode = isGlobalWholesaleMode,
                    isBn = isBn,
                    onResolved = onResolved
                )
            },
            onResetAiBoost = { viewModel.resetVoiceAiBoostState() },
            onCommitLinesToCart = { lines ->
                val batch = VoiceQueryParser.commitStagedLinesToCart(
                    cartItems = cartItems,
                    lines = lines,
                    isGlobalWholesaleMode = isGlobalWholesaleMode,
                    isBn = isBn
                )
                if (batch != null) {
                    posScope.launch {
                        snackbarHostState.showSnackbar(
                            message = if (isBn) batch.summaryBn else batch.summaryEn,
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                batch
            },
            onUndoCartBatch = { batch ->
                val reverted = VoiceQueryParser.undoVoiceCartBatch(cartItems, batch)
                if (reverted > 0) {
                    posScope.launch {
                        snackbarHostState.showSnackbar(
                            message = if (isBn) "শেষ ভয়েস অর্ডার বাতিল করা হয়েছে" else "Undid last voice order",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            },
            onExecuteBillCommand = { cmd ->
                when (cmd) {
                    is com.example.util.VoiceBillCommand.RemoveCartItem -> {
                        val target = if (cmd.removeLast || cmd.itemQuery.isBlank()) {
                            cartItems.lastOrNull()
                        } else {
                            com.example.util.VoiceBillCommandParser.matchCartItem(
                                itemQuery = cmd.itemQuery,
                                cartItems = cartItems,
                                learnedAliases = com.example.data.ai.VoiceAliasStore.aliases.value
                            )
                        }
                        if (target != null) {
                            cartItems.removeAll { it.id == target.id }
                            val label = if (isBn && target.product.nameBn.isNotBlank()) target.product.nameBn else target.product.nameEn.ifBlank { target.product.nameBn }
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = true,
                                message = if (isBn) "বিল থেকে সরানো হয়েছে: $label" else "Removed from bill: $label"
                            )
                        } else {
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = false,
                                message = if (isBn) "বিলে সেই পণ্যটি পাওয়া যায়নি" else "Couldn't find that item in the bill"
                            )
                        }
                    }

                    is com.example.util.VoiceBillCommand.UpdateCartItemQty -> {
                        val target = com.example.util.VoiceBillCommandParser.matchCartItem(
                            itemQuery = cmd.itemQuery,
                            cartItems = cartItems,
                            learnedAliases = com.example.data.ai.VoiceAliasStore.aliases.value
                        )
                        if (target != null) {
                            val idx = cartItems.indexOfFirst { it.id == target.id }
                            if (idx >= 0) {
                                val (resolvedQty, resolvedUnit) = VoiceQueryParser.resolveSuggestedQtyAndUnit(
                                    parsedQty = cmd.quantity,
                                    parsedUnit = cmd.unitHint,
                                    product = target.product
                                )
                                val effPrice = PosCartLogic.resolveEffectiveUnitPrice(
                                    product = target.product,
                                    unitType = resolvedUnit,
                                    isWholesale = isGlobalWholesaleMode
                                )
                                cartItems[idx] = target.copy(
                                    quantity = resolvedQty,
                                    unitType = resolvedUnit,
                                    unitPrice = effPrice,
                                    exactSubtotal = null
                                )
                                val label = if (isBn && target.product.nameBn.isNotBlank()) target.product.nameBn else target.product.nameEn.ifBlank { target.product.nameBn }
                                com.example.ui.components.VoiceCommandExecutionResult(
                                    success = true,
                                    message = if (isBn) {
                                        "$label আপডেট হয়েছে: ${PosCartLogic.formatCleanNumber(resolvedQty)} $resolvedUnit"
                                    } else {
                                        "Updated $label to ${PosCartLogic.formatCleanNumber(resolvedQty)} $resolvedUnit"
                                    }
                                )
                            } else {
                                com.example.ui.components.VoiceCommandExecutionResult(
                                    success = false,
                                    message = if (isBn) "বিলে সেই পণ্যটি পাওয়া যায়নি" else "Item not found in bill"
                                )
                            }
                        } else {
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = false,
                                message = if (isBn) "বিলে \"${cmd.itemQuery}\" পাওয়া যায়নি" else "Couldn't find \"${cmd.itemQuery}\" in bill"
                            )
                        }
                    }

                    is com.example.util.VoiceBillCommand.ApplyDiscount -> {
                        if (!canGiveDiscountPerm) {
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = false,
                                message = if (isBn) "আপনার ছাড় দেওয়ার অনুমতি নেই" else "Your role does not have discount permission"
                            )
                        } else if (cmd.value <= 0.0) {
                            discountInput = "0"
                            isPercentDiscount = false
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = true,
                                message = if (isBn) "ছাড় মুছে ফেলা হয়েছে" else "Discount cleared"
                            )
                        } else {
                            val clamped = if (cmd.isPercent) cmd.value.coerceIn(0.0, 100.0) else cmd.value.coerceIn(0.0, 100_000.0)
                            isPercentDiscount = cmd.isPercent
                            discountInput = PosCartLogic.formatCleanNumber(clamped)
                            val label = if (cmd.isPercent) "${PosCartLogic.formatCleanNumber(clamped)}%" else "₹${PosCartLogic.formatCleanNumber(clamped)}"
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = true,
                                message = if (isBn) "ছাড় প্রয়োগ হয়েছে: $label" else "Applied $label discount"
                            )
                        }
                    }

                    is com.example.util.VoiceBillCommand.SelectCustomer -> {
                        val matchedCustomer = com.example.util.VoiceBillCommandParser.matchCustomer(
                            customerQuery = cmd.customerQuery,
                            customers = customers
                        )
                        if (matchedCustomer != null) {
                            viewModel.onPosCustomerSelected(matchedCustomer)
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = true,
                                message = if (isBn) "কাস্টমার নির্বাচিত: ${matchedCustomer.name}" else "Selected customer: ${matchedCustomer.name}"
                            )
                        } else {
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = false,
                                message = if (isBn) "\"${cmd.customerQuery}\" নামে কোনো কাস্টমার মেলেনি" else "No customer found matching \"${cmd.customerQuery}\""
                            )
                        }
                    }

                    is com.example.util.VoiceBillCommand.SetPaymentMode -> {
                        val canonical = when (cmd.mode.uppercase(Locale.ROOT)) {
                            "UPI" -> PosCreditSaleLogic.PAYMENT_MODE_UPI
                            "CREDIT", "KHATA" -> PosCreditSaleLogic.PAYMENT_MODE_CREDIT
                            else -> PosCreditSaleLogic.PAYMENT_MODE_CASH
                        }
                        viewModel.onPosPaymentModeChanged(canonical)
                        val modeLabel = when (canonical) {
                            PosCreditSaleLogic.PAYMENT_MODE_UPI -> "UPI"
                            PosCreditSaleLogic.PAYMENT_MODE_CREDIT -> if (isBn) "খাতা (বাকি)" else "Khata (Credit)"
                            else -> if (isBn) "ক্যাশ" else "Cash"
                        }
                        com.example.ui.components.VoiceCommandExecutionResult(
                            success = true,
                            message = if (isBn) "পেমেন্ট মোড: $modeLabel" else "Payment mode set to $modeLabel"
                        )
                    }

                    com.example.util.VoiceBillCommand.HoldBill -> {
                        if (cartItems.isEmpty()) {
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = false,
                                message = if (isBn) "হোল্ড করার জন্য বিলে কোনো আইটেম নেই" else "No items in bill to hold"
                            )
                        } else {
                            onHoldBillAction()
                            com.example.ui.components.VoiceCommandExecutionResult(
                                success = true,
                                message = if (isBn) "বিল হোল্ড করা হয়েছে" else "Bill placed on hold"
                            )
                        }
                    }

                    com.example.util.VoiceBillCommand.RequestClearBill -> {
                        com.example.ui.components.VoiceCommandExecutionResult(
                            success = true,
                            message = "",
                            requiresClearConfirm = true
                        )
                    }

                    com.example.util.VoiceBillCommand.OpenCheckout -> {
                        com.example.ui.components.VoiceCommandExecutionResult(
                            success = true,
                            message = ""
                        )
                    }
                }
            },
            onConfirmClearBill = {
                viewModel.resetPosCheckoutId()
                cartItems.clear()
                discountInput = "0"
                isPercentDiscount = false
                viewModel.clearPosCoupon()
                viewModel.clearPosLoyaltyRedemption()
                viewModel.resetPosRoundOffToDefault()
            },
            onAdjustCartItemQty = { item, deltaSign ->
                val idx = cartItems.indexOfFirst { it.id == item.id }
                if (idx >= 0) {
                    val unitLower = item.unitType.trim().lowercase(Locale.ROOT)
                    val step = when (unitLower) {
                        "kg", "l", "ltr", "liter", "litre" -> 0.5
                        "gm", "g", "gram", "ml" -> 100.0
                        else -> 1.0
                    }
                    val nextQty = item.quantity + (deltaSign * step)
                    if (nextQty <= 0.001) {
                        cartItems.removeAt(idx)
                    } else {
                        cartItems[idx] = item.copy(quantity = nextQty, exactSubtotal = null)
                    }
                }
            },
            onRemoveCartItem = { item ->
                cartItems.removeAll { it.id == item.id }
            },
            onOpenViewBill = {
                viewModel.resetVoiceAiBoostState()
                selectedPosTab = 1
                showVoiceSearchDialog = false
            },
            onApplyAsSearchFilter = { queryText ->
                searchQuery = queryText
            },
            onDismissRequest = {
                viewModel.resetVoiceAiBoostState()
                showVoiceSearchDialog = false
            }
        )
    }

    // Dialog: POS Coupon & Loyalty Points Redemption
    if (showCouponLoyaltyDialog) {
        PosCouponAndLoyaltyDialog(
            eligibleBillAmount = afterBillDiscount,
            selectedCustomer = selectedCustomer,
            coupons = rewardCoupons,
            loyaltyConfig = loyaltyConfig,
            appliedCouponCode = appliedCouponCode,
            appliedCouponDiscount = effectiveCouponDiscount,
            redeemedPoints = redeemedLoyaltyPoints,
            loyaltyDiscountAmount = effectiveLoyaltyDiscount,
            isBn = isBn,
            onApplyCoupon = { code, eligible -> viewModel.applyPosCoupon(code, eligible) },
            onClearCoupon = { viewModel.clearPosCoupon() },
            onApplyLoyalty = { req, payable -> viewModel.applyPosLoyaltyRedemption(req, payable) },
            onClearLoyalty = { viewModel.clearPosLoyaltyRedemption() },
            onDismissRequest = { showCouponLoyaltyDialog = false }
        )
    }

    // Dialog: Offline Local Mode (matching Screenshot 22-04-26)
    if (showOfflineSyncDialog) {
        val cloudDiagnosticsState by viewModel.cloudDiagnosticsState.collectAsState()
        val isDirectionalSyncBusy by viewModel.isDirectionalCloudSyncRunning.collectAsState()
        val defaultDbMigrationProgress by viewModel.defaultDbMigrationProgress.collectAsState()
        val isExportingFullLocalDb by viewModel.isExportingFullLocalDb.collectAsState()
        OfflineLocalModeDialog(
            syncStatus = syncStatus,
            currentUser = currentUser,
            lastSyncTimestamp = lastSyncTime ?: 0L,
            onSyncNow = { viewModel.triggerManualSync() },
            onDismissRequest = { showOfflineSyncDialog = false },
            diagnosticsState = cloudDiagnosticsState,
            onVerifyCloud = { viewModel.verifyCloudServerCounts(force = true, bypassQuotaPause = true) },
            onResumeFromQuotaPause = { viewModel.resumeFromQuotaPauseAndSync() },
            onForceUploadToCloud = {
                viewModel.forceUploadLocalDataToCloud { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onPullFromCloud = {
                viewModel.pullAllDataFromCloud { res ->
                    val msg = res.fold(
                        onSuccess = { s ->
                            if (isBn) {
                                "ক্লাউড থেকে আনা হয়েছে: ${s.products} পণ্য, ${s.batches} ব্যাচ, ${s.customers} গ্রাহক, ${s.suppliers} মহাজন, ${s.sales} বিল, ${s.ledgers} খাতা এন্ট্রি"
                            } else {
                                "Pulled from cloud: ${s.products} products, ${s.batches} batches, ${s.customers} customers, ${s.suppliers} suppliers, ${s.sales} bills, ${s.ledgers} ledgers"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "ডাউনলোড ব্যর্থ হয়েছে" else "Pull from cloud failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isDirectionalSyncBusy = isDirectionalSyncBusy,
            defaultDbMigrationProgress = defaultDbMigrationProgress,
            onResumeDefaultDbMigration = {
                viewModel.startOrResumeDefaultDbMigrationUpload { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onTestDefaultDbWriteRead = {
                viewModel.testDefaultDbWriteAndRead { res ->
                    val msg = res.fold(
                        onSuccess = { probe ->
                            if (isBn) {
                                "${probe.databaseId} এ ১টি রাইট ও ১টি রিড সফল হয়েছে"
                            } else {
                                "1 write & 1 read succeeded on ${probe.databaseId}"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "পরীক্ষা ব্যর্থ হয়েছে" else "Preflight test failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onExportFullLocalDatabaseToUri = { uri ->
                viewModel.exportFullLocalDatabaseToUri(uri = uri) { res ->
                    val msg = res.fold(
                        onSuccess = { summary ->
                            if (isBn) {
                                "সম্পূর্ণ লোকাল ডাটাবেজ সেভ হয়েছে: ${summary.tableCount}টি টেবিল, ${summary.totalRecords}টি রেকর্ড"
                            } else {
                                "Full local database saved: ${summary.totalRecords} records across ${summary.tableCount} tables"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "এক্সপোর্ট ব্যর্থ হয়েছে" else "Full local DB export failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onCheckTabletStatus = {
                viewModel.checkTabletMigrationStatus { res ->
                    val msg = res.fold(
                        onSuccess = { unlocked ->
                            if (unlocked) {
                                if (isBn) "ট্যাবলেট মাইগ্রেশন নিশ্চিত হয়েছে! ফোন আনলক হয়েছে।" else "Tablet migration confirmed! Phone unlocked safely."
                            } else {
                                if (isBn) "ট্যাবলেট ফ্ল্যাগ এখনো পাওয়া যায়নি। ট্যাবলেটে Sync Now চাপুন অথবা ফোন আনলক করুন।" else "Tablet completion flag not found yet. Tap Sync Now on tablet or Unlock Phone."
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "স্ট্যাটাস যাচাই ব্যর্থ হয়েছে" else "Status check failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onUnlockPhoneAfterTabletMigration = {
                viewModel.unlockPhoneAfterTabletMigration { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "ফোন আনলক ব্যর্থ হয়েছে" else "Unlock failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isExportingLocalDb = isExportingFullLocalDb
        )
    }

    // Dialog: POS Expired Item Cashier Guard
    pendingExpiredGuard?.let { guard ->
        com.example.ui.components.PosExpiredItemWarningDialog(
            product = guard.product,
            batch = guard.batch,
            formattedExpiryDate = guard.parsedExpiry.formattedDate,
            daysOverdue = -(guard.parsedExpiry.daysRemaining),
            isBn = isBn,
            onCancelDontSell = {
                guard.onCancelRemove?.invoke()
                pendingExpiredGuard = null
            },
            onUpdateExpiry = {
                guard.onCancelRemove?.invoke()
                posQuickExpiryTarget = guard.product to guard.batch
                pendingExpiredGuard = null
            },
            onSellAnyway = {
                guard.onProceedAnyway()
                pendingExpiredGuard = null
            }
        )
    }

    // Dialog: Inline Quick Expiry Update from POS
    posQuickExpiryTarget?.let { (targetProd, targetBatch) ->
        com.example.ui.components.ExpiryQuickDateDialog(
            product = targetProd,
            batch = targetBatch,
            currentExpiryDate = targetBatch?.expiryDate?.ifBlank { targetProd.expiryDate } ?: targetProd.expiryDate,
            isBn = isBn,
            onSaveExpiry = { newDate ->
                viewModel.updateQuickExpiry(targetProd.id, targetBatch?.id, newDate) { res ->
                    val msg = if (res.isSuccess) {
                        if (isBn) "মেয়াদ আপডেট হয়েছে" else "Expiry date updated"
                    } else {
                        res.exceptionOrNull()?.message ?: "Failed to update expiry"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                posQuickExpiryTarget = null
            },
            onClearExpiry = {
                viewModel.updateQuickExpiry(targetProd.id, targetBatch?.id, "") { res ->
                    val msg = if (res.isSuccess) {
                        if (isBn) "মেয়াদের তারিখ মুছে ফেলা হয়েছে" else "Expiry date cleared"
                    } else {
                        res.exceptionOrNull()?.message ?: "Failed to clear expiry"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                posQuickExpiryTarget = null
            },
            onDismissRequest = { posQuickExpiryTarget = null }
        )
    }

    // Dialog: Held Bills
    if (showHeldBillsDialog) {
        val resumingHeldBillId by viewModel.heldBillResumeInFlightId.collectAsState()
        HeldBillsDialog(
            heldSales = heldSales,
            allSaleItems = allSaleItems,
            resumingBillId = resumingHeldBillId,
            onResumeBill = { sale, items ->
                viewModel.resumeHeldBill(
                    sale = sale,
                    fallbackItems = items,
                    isBn = isBn,
                    onClaimed = { claimedSale, claimedItems ->
                        cartItems.clear()
                        claimedItems.forEach { item ->
                            val prod = products.find { it.id == item.productId } ?: Product(
                                id = item.productId,
                                nameEn = item.productNameEn,
                                nameBn = item.productNameBn,
                                sellingPrice = item.unitPrice,
                                costPrice = item.costPrice
                            )
                            val resolvedCost = if (item.costPrice > 0.0) {
                                item.costPrice
                            } else {
                                SaleCostCalculator.resolveUnitCost(prod, item.unitType, item.variantBarcode)
                            }
                            val wsPrice = PosCartLogic.resolveWholesaleUnitPrice(prod, item.unitType)
                            val isWsApplied = item.variantBarcode.isBlank() && wsPrice != null &&
                                kotlin.math.abs(item.unitPrice - wsPrice) < 1e-4
                            cartItems.add(
                                CartItem(
                                    id = item.id,
                                    product = prod,
                                    unitType = item.unitType,
                                    quantity = item.quantity,
                                    unitPrice = item.unitPrice,
                                    costPrice = resolvedCost,
                                    mrp = item.mrp,
                                    variantBarcode = item.variantBarcode,
                                    isWholesaleApplied = isWsApplied,
                                    isBoxApplied = item.unitType.equals("box", ignoreCase = true) && prod.boxPrice > 0.0,
                                    isBulkApplied = PosCartLogic.isBulkTierUnit(prod, item.unitType)
                                )
                            )
                        }
                        val restoredCustomer = if (claimedSale.customerId.isNotBlank()) {
                            customers.find { it.id == claimedSale.customerId }
                        } else {
                            null
                        }
                        val restoredMode = PosCreditSaleLogic.extractHeldPaymentMode(claimedSale)
                        viewModel.onPosHeldBillRestored(restoredMode, restoredCustomer, heldSale = claimedSale)
                        if (claimedSale.discount > 0) {
                            val restoredPercent = claimedSale.discountType.equals(BillDiscountType.PERCENT.storageKey, ignoreCase = true)
                            isPercentDiscount = restoredPercent
                            val restoredVal = if (claimedSale.discountValue > 0.0) claimedSale.discountValue else claimedSale.discount
                            discountInput = BillDiscountCalculator.formatInputNumber(restoredVal)
                        } else {
                            discountInput = "0"
                            isPercentDiscount = false
                        }
                        showHeldBillsDialog = false
                        selectedPosTab = 1
                        if (PosCreditSaleLogic.isCreditMissingCustomer(restoredMode, restoredCustomer)) {
                            Toast.makeText(
                                context,
                                if (isBn) PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_BN
                                else PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN,
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                if (isBn) "হোল্ড বিল রিস্টোর করা হয়েছে" else "Held bill restored to cart",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onAlreadyResumed = { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    },
                    onError = { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                )
            },
            onDeleteHeldBill = { saleId ->
                viewModel.deleteHeldSale(saleId)
                Toast.makeText(context, if (isBn) "হোল্ড বিল ডিলিট করা হয়েছে" else "Held bill deleted", Toast.LENGTH_SHORT).show()
            },
            onDismissRequest = {
                if (resumingHeldBillId == null) {
                    showHeldBillsDialog = false
                }
            }
        )
    }

    // Dialog: Apply Bill Discount
    if (showDiscountDialog) {
        val cartTotalCost = cartItems.sumOf { it.totalCost }
        ApplyBillDiscountDialog(
            rawSubtotal = rawSubtotal,
            totalCost = cartTotalCost,
            initialDiscount = discountInput,
            initialIsPercent = isPercentDiscount,
            hasAppliedDiscount = calculatedDiscount > 0.0,
            roundOffMode = roundOffMode,
            isBn = isBn,
            onDismissRequest = { showDiscountDialog = false },
            onRemoveDiscount = {
                discountInput = "0"
                isPercentDiscount = false
                showDiscountDialog = false
            },
            onApply = { applied ->
                discountInput = BillDiscountCalculator.formatInputNumber(applied.value)
                isPercentDiscount = applied.isPercent
                val label = if (applied.isPercent) "${BillDiscountCalculator.formatInputNumber(applied.value)}%" else "₹${BillDiscountCalculator.formatInputNumber(applied.value)}"
                viewModel.logStaffActivity("Applied bill discount ($label) on cart", "OPERATIONS")
                showDiscountDialog = false
            }
        )
    }

    // Modal: Completed Receipt (Transaction Successful)
    val activeReceipt = completedSaleReceipt
    if (activeReceipt != null && activeReceipt.second.isNotEmpty()) {
        val (sale, items) = activeReceipt
        val customer = customers.find { it.id == sale.customerId }
        ReceiptModal(
            sale = sale,
            items = items,
            customerPhone = customer?.phone ?: "",
            customerBalance = com.example.util.BengaliReceiptTranslator.resolveBillSnapshotBalance(sale),
            customer = customer,
            onEnsureShareToken = { customerId, callback ->
                viewModel.ensureCustomerShareLink(customerId, regenerate = false) { res ->
                    callback(res.getOrNull()?.shareToken?.trim()?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) })
                }
            },
            onDismissRequest = { completedSaleReceipt = null }
        )
    }

    val activeEstimatePicker = estimatePrinterPickerData
    if (activeEstimatePicker != null && activeEstimatePicker.second.isNotEmpty()) {
        val (estSale, estItems) = activeEstimatePicker
        BluetoothPrinterDialog(
            sale = estSale,
            items = estItems,
            onDismissRequest = { estimatePrinterPickerData = null },
            customerRunningBalance = estSale.previousBalance.takeIf { it > 0.005 },
            initialIsBengali = StorePreferences.isReceiptBengali(context),
            isEstimate = true
        )
    }

    // Dialog: Insufficient Stock confirmation on Pay
    if (insufficientStockLines.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { insufficientStockLines = emptyList() },
            modifier = Modifier.testTag("pos_insufficient_stock_dialog"),
            title = {
                Text(
                    text = if (isBn) "মজুদ অপর্যাপ্ত" else "Insufficient stock",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isBn) {
                            "নিম্নলিখিত পণ্যের মজুদ প্রয়োজনের তুলনায় কম। তবুও বিল সম্পন্ন করতে চান?"
                        } else {
                            "The following items need more stock than available. Continue completing the sale?"
                        },
                        fontSize = 13.sp,
                        color = appColors.textSecondary
                    )
                    insufficientStockLines.forEach { line ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = line.productName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = appColors.dangerAccent
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isBn) "আছে: ${line.availableText}" else "Available: ${line.availableText}",
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = if (isBn) "প্রয়োজন: ${line.neededText}" else "Needed: ${line.neededText}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { insufficientStockLines = emptyList() },
                    modifier = Modifier.testTag("pos_insufficient_stock_cancel")
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    enabled = !isCompletingSale,
                    onClick = {
                        insufficientStockLines = emptyList()
                        executeCompleteSale(false)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("pos_insufficient_stock_confirm")
                ) {
                    Text(if (isBn) "তবুও নিশ্চিত করুন" else "Continue", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Dialog: Customer Credit Limit Exceeded warning
    val creditLimitWarn = pendingCreditLimitWarning
    if (creditLimitWarn != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissPosCreditLimitWarning() },
            modifier = Modifier.testTag("pos_credit_limit_warning_dialog"),
            title = {
                Text(
                    text = if (isBn) "ক্রেডিট লিমিট অতিক্রম করেছে" else "Credit Limit Exceeded",
                    fontWeight = FontWeight.Bold,
                    color = appColors.dangerAccent
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) {
                            "${creditLimitWarn.customer.name}-এর নতুন বাকি তার নির্ধারিত ক্রেডিট লিমিট অতিক্রম করছে।"
                        } else {
                            "This credit sale pushes ${creditLimitWarn.customer.name}'s Khata balance above their credit limit."
                        },
                        fontSize = 13.5.sp,
                        color = appColors.textSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightRedTint,
                        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (isBn) "বর্তমান বাকি:" else "Current Balance:", fontSize = 12.5.sp, color = appColors.textSecondary)
                                Text("₹${"%.2f".format(creditLimitWarn.currentBalance)}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = appColors.textPrimary)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (isBn) "এই বিলের বাকি:" else "New Bill Due:", fontSize = 12.5.sp, color = appColors.textSecondary)
                                Text("₹${"%.2f".format(creditLimitWarn.newDue)}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = appColors.dangerAccent)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (isBn) "মোট বাকি হবে:" else "Projected Balance:", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                Text("₹${"%.2f".format(creditLimitWarn.projectedBalance)}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = appColors.dangerAccent)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (isBn) "ক্রেডিট লিমিট:" else "Credit Limit:", fontSize = 12.5.sp, color = appColors.textSecondary)
                                Text("₹${"%.2f".format(creditLimitWarn.creditLimit)}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissPosCreditLimitWarning() },
                    modifier = Modifier.testTag("pos_credit_limit_cancel")
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    enabled = !isCompletingSale,
                    onClick = {
                        viewModel.dismissPosCreditLimitWarning()
                        executeCompleteSale(true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
                    modifier = Modifier.testTag("pos_credit_limit_override_confirm")
                ) {
                    Text(if (isBn) "তবুও বাকি দিন" else "Allow & Save", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

private data class PendingExpiredPosGuard(
    val product: Product,
    val batch: com.example.data.model.ProductBatch?,
    val parsedExpiry: com.example.util.ParsedExpiry,
    val onProceedAnyway: () -> Unit,
    val onCancelRemove: (() -> Unit)? = null
)

@Composable
private fun PosProductsGridPane(
    viewModel: StoreViewModel,
    hasAnyCatalogProducts: Boolean,
    filteredModels: List<PosProductUiModel>,
    cartItems: SnapshotStateList<CartItem>,
    selectedCategory: String,
    searchQuery: String,
    pinnedQuickProductIds: Set<String>,
    isBn: Boolean,
    isTablet: Boolean,
    isExpanded: Boolean,
    isGlobalWholesaleMode: Boolean,
    guardExpiredBeforeAdd: (Product, () -> Unit) -> Unit,
    onOpenVariantSelector: (Product) -> Unit,
    onOpenQuantityDialog: (Product, CartItem?) -> Unit,
    onPreviewProductPhoto: (Product) -> Unit,
    collapsibleToolsHeaderContent: @Composable () -> Unit,
    pinnedSearchAndCategoriesContent: @Composable () -> Unit
) {
    val initialBookmark = remember(viewModel) { viewModel.posCatalogScrollBookmark }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialBookmark.firstVisibleItemIndex.coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = initialBookmark.firstVisibleItemScrollOffset.coerceAtLeast(0)
    )
    val headerScrollState = remember(viewModel) {
        object {
            var maxHeightPx: Float = 0f
            var offsetPx by mutableFloatStateOf(initialBookmark.headerOffsetPx.coerceAtMost(0f))
        }
    }
    val latestFilteredModels by rememberUpdatedState(filteredModels)
    var hasRestoredForLoadedCatalog by remember(viewModel) {
        mutableStateOf(filteredModels.isNotEmpty())
    }

    val headerNestedScrollConnection = remember(viewModel, headerScrollState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                val maxH = headerScrollState.maxHeightPx
                if (delta < 0f && maxH > 0f && headerScrollState.offsetPx > -maxH) {
                    val prev = headerScrollState.offsetPx
                    val next = (prev + delta).coerceIn(-maxH, 0f)
                    headerScrollState.offsetPx = next
                    viewModel.posCatalogScrollBookmark = viewModel.posCatalogScrollBookmark.copy(
                        headerOffsetPx = next
                    )
                    return Offset(0f, next - prev)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val delta = available.y
                val maxH = headerScrollState.maxHeightPx
                if (delta > 0f && maxH > 0f && headerScrollState.offsetPx < 0f) {
                    val prev = headerScrollState.offsetPx
                    val next = (prev + delta).coerceIn(-maxH, 0f)
                    headerScrollState.offsetPx = next
                    viewModel.posCatalogScrollBookmark = viewModel.posCatalogScrollBookmark.copy(
                        headerOffsetPx = next
                    )
                    return Offset(0f, next - prev)
                }
                return Offset.Zero
            }
        }
    }

    // Only reset scroll position / expand header when the user genuinely changes category or search.
    // Cart additions, recompositions, and returning from another bottom tab NEVER trigger a reset.
    LaunchedEffect(selectedCategory, searchQuery) {
        val currentBookmark = viewModel.posCatalogScrollBookmark
        val transition = PosCatalogScrollPolicy.evaluateTransition(
            bookmark = currentBookmark,
            selectedCategory = selectedCategory,
            searchQuery = searchQuery,
            filteredCount = latestFilteredModels.size
        )
        viewModel.posCatalogScrollBookmark = transition.updatedBookmark
        if (transition.shouldResetHeader) {
            headerScrollState.offsetPx = 0f
        }
        if (transition.shouldScrollToTop) {
            gridState.scrollToItem(0)
        }
    }

    // Restore bookmark once when products finish loading after returning from another tab,
    // or expand a collapsed header if the filtered list shrinks to a handful of items.
    LaunchedEffect(filteredModels.size) {
        val size = filteredModels.size
        if (size <= 0) return@LaunchedEffect

        if (!hasRestoredForLoadedCatalog) {
            val saved = viewModel.posCatalogScrollBookmark
            val clampedIdx = PosCatalogScrollPolicy.clampFirstVisibleIndex(saved.firstVisibleItemIndex, size)
            val clampedOff = PosCatalogScrollPolicy.clampScrollOffset(
                saved.firstVisibleItemScrollOffset,
                clampedIdx,
                saved.firstVisibleItemIndex
            )
            if (clampedIdx > 0 || clampedOff > 0) {
                gridState.scrollToItem(clampedIdx, clampedOff)
            }
            headerScrollState.offsetPx = saved.headerOffsetPx.coerceAtMost(0f)
            hasRestoredForLoadedCatalog = true
        } else if (gridState.firstVisibleItemIndex >= size) {
            val clampedIdx = PosCatalogScrollPolicy.clampFirstVisibleIndex(gridState.firstVisibleItemIndex, size)
            gridState.scrollToItem(clampedIdx, 0)
            viewModel.posCatalogScrollBookmark = viewModel.posCatalogScrollBookmark.copy(
                firstVisibleItemIndex = clampedIdx,
                firstVisibleItemScrollOffset = 0
            )
        }

        if (size <= PosCatalogScrollPolicy.SHORT_RESULTS_HEADER_EXPAND_THRESHOLD && headerScrollState.offsetPx < 0f) {
            headerScrollState.offsetPx = 0f
            viewModel.posCatalogScrollBookmark = viewModel.posCatalogScrollBookmark.copy(headerOffsetPx = 0f)
        }
    }

    // Persist exact scroll position continuously while scrolling (only when catalog is populated)
    LaunchedEffect(gridState, viewModel) {
        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collect { (firstIdx, firstOffset) ->
                if (latestFilteredModels.isNotEmpty() && hasRestoredForLoadedCatalog) {
                    viewModel.posCatalogScrollBookmark = viewModel.posCatalogScrollBookmark.copy(
                        firstVisibleItemIndex = firstIdx,
                        firstVisibleItemScrollOffset = firstOffset
                    )
                }
            }
    }

    // Flush final scroll + header bookmark right before leaving composition (e.g. tab switch)
    DisposableEffect(viewModel, gridState, headerScrollState) {
        onDispose {
            if (latestFilteredModels.isNotEmpty() && hasRestoredForLoadedCatalog) {
                viewModel.posCatalogScrollBookmark = viewModel.posCatalogScrollBookmark.copy(
                    firstVisibleItemIndex = gridState.firstVisibleItemIndex,
                    firstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset,
                    headerOffsetPx = headerScrollState.offsetPx.coerceAtMost(0f)
                )
            }
        }
    }

    LaunchedEffect(gridState, filteredModels) {
        if (filteredModels.isEmpty()) return@LaunchedEffect
        snapshotFlow { gridState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstIdx ->
                val start = firstIdx.coerceAtLeast(0)
                val end = (start + 28).coerceAtMost(filteredModels.size)
                if (start < end) {
                    val uris = ArrayList<String>(end - start)
                    for (i in start until end) {
                        val uri = filteredModels[i].product.imageUri
                        if (uri.isNotBlank()) uris.add(uri)
                    }
                    if (uris.isNotEmpty()) {
                        PhotoCompressor.prewarmThumbnailCache(
                            imageUris = uris,
                            maxDimensionPx = 128,
                            preferRgb565 = true
                        )
                    }
                }
            }
    }

    val primaryCartItemByProductId by remember(cartItems) {
        derivedStateOf {
            val map = HashMap<String, CartItem>(cartItems.size)
            for (item in cartItems) {
                if (PosCartLogic.isFreeGiftLine(item)) continue
                val pid = item.product.id
                if (item.variantBarcode.isBlank()) {
                    map[pid] = item
                } else if (!map.containsKey(pid)) {
                    map[pid] = item
                }
            }
            map
        }
    }
    val cartBadgeInfoByProductId by remember(primaryCartItemByProductId) {
        derivedStateOf {
            val source = primaryCartItemByProductId
            val map = HashMap<String, PosCardCartBadgeState>(source.size)
            for ((pid, item) in source) {
                if (item.quantity > 0.0) {
                    val qtyFmt = formatPosStockValue(item.quantity)
                    map[pid] = PosCardCartBadgeState(
                        inBillBannerText = "In Bill: $qtyFmt ${item.unitType}",
                        qtyDisplayText = qtyFmt
                    )
                }
            }
            map
        }
    }
    val hasCartItems by remember(cartItems) {
        derivedStateOf { cartItems.isNotEmpty() }
    }
    val standardCartProductIds by remember(cartItems) {
        derivedStateOf {
            val set = HashSet<String>(cartItems.size)
            for (item in cartItems) {
                if (item.variantBarcode.isBlank() && !PosCartLogic.isFreeGiftLine(item)) {
                    set.add(item.product.id)
                }
            }
            set
        }
    }

    val latestIsWholesale by rememberUpdatedState(isGlobalWholesaleMode)
    val latestGuardExpired by rememberUpdatedState(guardExpiredBeforeAdd)
    val latestOpenVariantSelector by rememberUpdatedState(onOpenVariantSelector)
    val latestOpenQuantityDialog by rememberUpdatedState(onOpenQuantityDialog)
    val latestPreviewPhoto by rememberUpdatedState(onPreviewProductPhoto)

    val dispatchTapOutcomeForProduct: (Product, CartItem?, PosCardTapOutcome) -> Unit = remember(cartItems) {
        { product, cartItem, outcome ->
            latestGuardExpired(product) {
                when (outcome) {
                    PosCardTapOutcome.INCREMENT_EXISTING -> {
                        val existingIdx = cartItems.indexOfFirst {
                            it.product.id == product.id &&
                                it.variantBarcode.isBlank() &&
                                !PosCartLogic.isFreeGiftLine(it)
                        }
                        if (existingIdx >= 0) {
                            val existing = cartItems[existingIdx]
                            cartItems[existingIdx] = existing.copy(
                                quantity = PosCartLogic.nextIncrementQty(existing.quantity, existing.unitType)
                            )
                        }
                    }
                    PosCardTapOutcome.OPEN_VARIANT_SELECTOR -> {
                        latestOpenVariantSelector(product)
                    }
                    PosCardTapOutcome.OPEN_QUANTITY_POPUP -> {
                        latestOpenQuantityDialog(product, cartItem)
                    }
                    PosCardTapOutcome.QUICK_ADD_ONE -> {
                        val quickUnit = PosCartLogic.resolveQuickAddUnit(product)
                        PosCartLogic.addOrMergeItem(
                            cartItems = cartItems,
                            product = product,
                            unitType = quickUnit,
                            quantity = 1.0,
                            isGlobalWholesaleMode = latestIsWholesale
                        )
                    }
                }
            }
        }
    }

    val onTogglePinStable: (PosProductUiModel) -> Unit = remember(viewModel) {
        { model -> viewModel.togglePinnedQuickProduct(model.product.id) }
    }
    val onPhotoClickStable: (PosProductUiModel) -> Unit = remember {
        { model -> latestPreviewPhoto(model.product) }
    }
    val onCardClickStable: (PosProductUiModel) -> Unit = remember(dispatchTapOutcomeForProduct) {
        { model ->
            val cartItem = primaryCartItemByProductId[model.product.id]
            val isInBill = cartItem != null && cartItem.quantity > 0.0
            val outcome = PosCartLogic.resolveProductCardOutcome(
                product = model.product,
                hasVariants = model.variants.isNotEmpty(),
                isAlreadyInCart = isInBill
            )
            dispatchTapOutcomeForProduct(model.product, cartItem, outcome)
        }
    }
    val onAddClickStable: (PosProductUiModel) -> Unit = remember(dispatchTapOutcomeForProduct) {
        { model ->
            val cartItem = primaryCartItemByProductId[model.product.id]
            val hasStandardLine = model.product.id in standardCartProductIds
            val outcome = PosCartLogic.resolveAddButtonOutcome(
                product = model.product,
                hasVariants = model.variants.isNotEmpty(),
                isAlreadyInCart = hasStandardLine
            )
            dispatchTapOutcomeForProduct(model.product, cartItem, outcome)
        }
    }
    val onIncrementStable: (PosProductUiModel) -> Unit = remember(cartItems) {
        { model ->
            val targetId = primaryCartItemByProductId[model.product.id]?.id
            val idx = if (targetId != null) {
                cartItems.indexOfFirst { it.id == targetId }
            } else {
                cartItems.indexOfFirst {
                    it.product.id == model.product.id &&
                        it.variantBarcode.isBlank() &&
                        !PosCartLogic.isFreeGiftLine(it)
                }
            }
            if (idx >= 0) {
                val item = cartItems[idx]
                cartItems[idx] = item.copy(
                    quantity = PosCartLogic.nextIncrementQty(item.quantity, item.unitType),
                    exactSubtotal = null
                )
            }
        }
    }
    val onDecrementStable: (PosProductUiModel) -> Unit = remember(cartItems) {
        { model ->
            val targetId = primaryCartItemByProductId[model.product.id]?.id
            val idx = if (targetId != null) {
                cartItems.indexOfFirst { it.id == targetId }
            } else {
                cartItems.indexOfFirst {
                    it.product.id == model.product.id &&
                        it.variantBarcode.isBlank() &&
                        !PosCartLogic.isFreeGiftLine(it)
                }
            }
            if (idx >= 0) {
                val item = cartItems[idx]
                val nextQty = PosCartLogic.nextDecrementQty(item.quantity, item.unitType)
                if (nextQty <= 1e-6) {
                    cartItems.removeAt(idx)
                } else {
                    cartItems[idx] = item.copy(quantity = nextQty, exactSubtotal = null)
                }
            }
        }
    }
    val onSelectChipStable: (PosProductUiModel, Int) -> Unit = remember(cartItems) {
        { model, chipListIdx ->
            val chip = model.preformattedChips.getOrNull(chipListIdx)
            if (chip != null) {
                if (chip.isBulk) {
                    val tier = model.visibleBulkTiers.getOrNull(chip.sourceIndex)
                    if (tier != null) {
                        val tierUnit = PosCartLogic.resolveSelectableUnitForBulkTier(model.product, tier)
                        val resolvedCost = if (tier.costPrice > 0.0) {
                            tier.costPrice
                        } else {
                            SaleCostCalculator.resolveUnitCost(model.product, tierUnit, tier.barcode)
                        }
                        PosCartLogic.addOrMergeItem(
                            cartItems = cartItems,
                            product = model.product,
                            unitType = tierUnit,
                            quantity = 1.0,
                            variantUnitPrice = tier.unitPrice,
                            costPriceOverride = resolvedCost,
                            mrpOverride = tier.mrp.takeIf { it > 0.0 },
                            variantBarcode = tier.barcode,
                            isGlobalWholesaleMode = latestIsWholesale
                        )
                    }
                } else {
                    val variant = model.variants.getOrNull(chip.sourceIndex)
                    if (variant != null) {
                        val variantUnit = variant.name.ifBlank {
                            variant.unitLabel.ifBlank { model.product.unitType }
                        }
                        PosCartLogic.addOrMergeItem(
                            cartItems = cartItems,
                            product = model.product,
                            unitType = variantUnit,
                            quantity = 1.0,
                            variantUnitPrice = variant.unitPrice,
                            costPriceOverride = variant.costPrice,
                            mrpOverride = variant.mrp,
                            variantBarcode = variant.barcode,
                            isGlobalWholesaleMode = latestIsWholesale
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(headerNestedScrollConnection)
    ) {
        // Top utility actions, Today's Sales banner, and Quick-Pin strip scroll smoothly out of view
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val maxH = placeable.height.toFloat()
                    headerScrollState.maxHeightPx = maxH
                    val clampedOffset = PosCatalogScrollPolicy.clampHeaderOffset(headerScrollState.offsetPx, maxH)
                    val visibleHeight = (placeable.height + clampedOffset.roundToInt()).coerceIn(0, placeable.height)
                    layout(placeable.width, visibleHeight) {
                        placeable.placeRelative(0, clampedOffset.roundToInt())
                    }
                }
        ) {
            collapsibleToolsHeaderContent()
        }

        // Search bar + Voice + Scan + Category chips remain pinned at the top while scrolling
        pinnedSearchAndCategoriesContent()

        val density = LocalDensity.current
        var gridContainerWidthDp by remember { mutableIntStateOf(0) }
        val gridColumnCount = when {
            isExpanded -> 5
            isTablet && gridContainerWidthDp >= 560 -> 3
            else -> 2
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { intSize ->
                    val widthDp = with(density) { intSize.width.toDp().value.toInt() }
                    if (widthDp != gridContainerWidthDp) {
                        gridContainerWidthDp = widthDp
                    }
                }
        ) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(gridColumnCount),
                contentPadding = PaddingValues(
                    start = if (isExpanded) 8.dp else 10.dp,
                    end = if (isExpanded) 8.dp else 10.dp,
                    top = 6.dp,
                    bottom = if (!isExpanded && hasCartItems) 84.dp else 16.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(if (isExpanded) 6.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (isExpanded) 6.dp else 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (filteredModels.isEmpty()) {
                    item(key = "pos_empty_products", span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Inventory2,
                                    contentDescription = null,
                                    tint = Color.Gray,
                                    modifier = Modifier.size(54.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = if (isBn) "কোনো পণ্য পাওয়া যায়নি" else "No items found",
                                    color = Color.Gray,
                                    fontSize = adaptiveBodySize(14.sp, 15.sp),
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (!hasAnyCatalogProducts) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isBn) "স্টক ট্যাব থেকে আপনার পণ্য যোগ করুন" else "Add products from the Stock tab to start billing",
                                        color = Color.Gray.copy(alpha = 0.8f),
                                        fontSize = adaptiveBodySize(12.sp, 13.sp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredModels,
                        key = { it.product.id },
                        contentType = { "pos_product_card" }
                    ) { model ->
                        val badgeState = cartBadgeInfoByProductId[model.product.id]
                        PosProductGridCard(
                            model = model,
                            cartBadgeState = badgeState,
                            isBn = isBn,
                            isCompactFiveCol = isExpanded,
                            isPinned = model.product.id in pinnedQuickProductIds,
                            onTogglePin = onTogglePinStable,
                            onCardClick = onCardClickStable,
                            onAddClick = onAddClickStable,
                            onPhotoClick = onPhotoClickStable,
                            onIncrement = onIncrementStable,
                            onDecrement = onDecrementStable,
                            onSelectChip = onSelectChipStable
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PosProductGridCard(
    model: PosProductUiModel,
    cartBadgeState: PosCardCartBadgeState?,
    isBn: Boolean,
    isCompactFiveCol: Boolean = false,
    isPinned: Boolean = false,
    onTogglePin: (PosProductUiModel) -> Unit,
    onCardClick: (PosProductUiModel) -> Unit,
    onAddClick: (PosProductUiModel) -> Unit,
    onPhotoClick: (PosProductUiModel) -> Unit,
    onIncrement: (PosProductUiModel) -> Unit,
    onDecrement: (PosProductUiModel) -> Unit,
    onSelectChip: (PosProductUiModel, Int) -> Unit
) {
    val product = model.product
    val hasPhoto = product.imageUri.isNotBlank()
    val variants = model.variants
    val expiryBadge = model.expiryBadge

    val appColors = MaterialTheme.appColors
    val isInCart = cartBadgeState != null
    val isOutOfStock = model.isOutOfStock
    val isLowStock = model.isLowStock

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCardClick(model) }
            .testTag("pos_product_${product.id}"),
        shape = PosCardShape,
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = if (isInCart) BorderStroke(1.5.dp, appColors.successGreen)
        else BorderStroke(1.dp, appColors.cardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (cartBadgeState != null) {
                Surface(
                    color = PosSuccessGreen,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = cartBadgeState.inBillBannerText,
                            color = Color.White,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(if (isCompactFiveCol) 6.dp else 7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isCompactFiveCol) 36.dp else 38.dp)
                            .clip(PosThumbShape)
                            .background(appColors.elevatedSurface)
                            .then(
                                if (hasPhoto) {
                                    Modifier
                                        .clickable { onPhotoClick(model) }
                                        .testTag("pos_product_photo_${product.id}")
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasPhoto) {
                            com.example.ui.components.SafeBase64OrAsyncImage(
                                imageData = product.imageUri,
                                contentDescription = product.nameEn,
                                contentScale = ContentScale.Crop,
                                maxDimensionPx = 128,
                                preferRgb565 = true,
                                modifier = Modifier.fillMaxSize(),
                                fallbackContent = {
                                    Icon(
                                        imageVector = Icons.Default.Inventory2,
                                        contentDescription = null,
                                        tint = appColors.textMuted,
                                        modifier = Modifier.size(if (isCompactFiveCol) 18.dp else 20.dp)
                                    )
                                }
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Inventory2,
                                contentDescription = null,
                                tint = appColors.textMuted,
                                modifier = Modifier.size(if (isCompactFiveCol) 18.dp else 20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = model.primaryName,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isCompactFiveCol) 11.5.sp else 12.5.sp,
                            lineHeight = if (isCompactFiveCol) 13.5.sp else 14.5.sp,
                            color = appColors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (model.secondaryName.isNotBlank() && model.secondaryName != model.primaryName) {
                            Text(
                                text = model.secondaryName,
                                fontSize = if (isCompactFiveCol) 9.5.sp else 10.sp,
                                lineHeight = 11.5.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { onTogglePin(model) }
                            .testTag("pos_pin_toggle_${product.id}")
                    ) {
                        Icon(
                            imageVector = if (isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) {
                                if (isBn) "পিন সরান" else "Unpin quick item"
                            } else {
                                if (isBn) "পিন করুন" else "Pin to quick strip"
                            },
                            tint = if (isPinned) appColors.warningAccent else appColors.textMuted,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                val expiryLabel = if (isBn) model.expiryChipLabelBn else model.expiryChipLabelEn
                if (isLowStock || variants.isNotEmpty() || expiryLabel != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (expiryLabel != null && expiryBadge != null) {
                            val isExpired = expiryBadge.urgency == com.example.util.ExpiryUrgency.EXPIRED
                            val chipBg = if (isExpired) Color(0xFFDC2626) else appColors.lightGoldTint
                            val chipText = if (isExpired) Color.White else appColors.warningAccent
                            Surface(
                                shape = PosBadgeShape,
                                color = chipBg,
                                border = if (isExpired) null else BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = expiryLabel,
                                    color = chipText,
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (isLowStock) {
                            Surface(
                                shape = PosBadgeShape,
                                color = appColors.lightRedTint,
                                border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "Low",
                                    color = appColors.dangerAccent,
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (variants.isNotEmpty()) {
                            Surface(
                                shape = PosBadgeShape,
                                color = appColors.elevatedSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Text(
                                    text = "${variants.size} Var${if (variants.size > 1) "s" else ""}",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = model.formattedRetailPrice,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isCompactFiveCol) 11.5.sp else 12.5.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val secOrBoxLine = model.formattedBoxLine ?: model.formattedSecondaryLine
                val extraSecondaryLine = if (model.formattedBoxLine != null) model.formattedSecondaryLine else null
                if (extraSecondaryLine != null) {
                    Text(
                        text = extraSecondaryLine,
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.tierAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (secOrBoxLine != null || model.formattedWholesaleLine != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (secOrBoxLine != null) {
                            Text(
                                text = secOrBoxLine,
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.tierAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (model.formattedWholesaleLine != null) {
                            Text(
                                text = model.formattedWholesaleLine,
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.successGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val chips = model.preformattedChips
                if (chips.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    val maxChips = if (isCompactFiveCol) 2 else 3
                    val shownLimit = minOf(maxChips, chips.size)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (idx in 0 until shownLimit) {
                            val chip = chips[idx]
                            val tagPrefix = if (chip.isBulk) "pos_bulk_chip" else "pos_variant_chip"
                            Surface(
                                shape = PosChipShape,
                                color = if (chip.isBulk) appColors.bottomBarSelectedPill else appColors.elevatedSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (chip.isBulk) appColors.tierAccent.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clickable { onSelectChip(model, idx) }
                                    .testTag("${tagPrefix}_${product.id}_${chip.sourceIndex}")
                            ) {
                                Text(
                                    text = chip.label,
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (chip.isBulk) appColors.tierAccent else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                        val remaining = chips.size - shownLimit
                        if (remaining > 0) {
                            Surface(
                                shape = PosChipShape,
                                color = appColors.elevatedSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier.clickable { onCardClick(model) }
                            ) {
                                Text(
                                    text = "+$remaining",
                                    fontSize = 8.5.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Compact bottom row: stock text on left + action (+ Add or inline stepper) on right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val showStockDangerHighlight = (isOutOfStock && !product.lowStockDismissed) || isLowStock
                    Text(
                        text = model.formattedStock,
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp,
                        color = if (showStockDangerHighlight) appColors.dangerAccent else appColors.textSecondary,
                        fontWeight = if (showStockDangerHighlight) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (cartBadgeState != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = appColors.lightRedTint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clickable { onDecrement(model) }
                                    .testTag("pos_dec_${product.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Remove,
                                        contentDescription = "Decrease quantity",
                                        tint = appColors.dangerAccent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = PosQtyPillShape,
                                color = appColors.lightGreenTint,
                                border = BorderStroke(1.dp, appColors.selectedQuickCashBg)
                            ) {
                                Text(
                                    text = cartBadgeState.qtyDisplayText,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.successGreen,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp)
                                )
                            }

                            Surface(
                                shape = CircleShape,
                                color = PosSuccessGreen,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clickable { onIncrement(model) }
                                    .testTag("pos_inc_${product.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Increase quantity",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = PosAddBtnShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { onAddClick(model) }
                                .testTag("pos_add_${product.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = if (isBn) "যোগ" else "Add",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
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
private fun BarcodeVariantSelectorDialog(
    product: Product,
    variants: List<BarcodeVariant>,
    isBn: Boolean,
    onDismissRequest: () -> Unit,
    onSelectVariant: (unitType: String, unitPrice: Double, costPrice: Double, mrp: Double, variantBarcode: String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .padding(16.dp),
                shape = RoundedCornerShape(20.dp),
                color = appColors.cardSurface,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val displayName = if (isBn && product.nameBn.isNotBlank()) product.nameBn else product.nameEn
                            Text(
                                text = displayName.ifBlank { product.nameBn },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isBn) {
                                    "ভেরিয়েন্ট নির্বাচন করুন • মজুদ: ${formatPosStockValue(product.currentStock)} ${product.unitType}"
                                } else {
                                    "Select Variant • Stock: ${formatPosStockValue(product.currentStock)} ${product.unitType}"
                                },
                                fontSize = adaptiveBodySize(12.sp, 14.sp),
                                color = appColors.textSecondary
                            )
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.size(if (isTablet) 48.dp else 36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = appColors.textSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val bulkTiers = remember(product.bulkUnitType, product.bulkQuantity, product.bulkPrice, product.barcodeVariantsJson) {
                        ProductVariantParser.parseBulkTiers(product)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (product.sellingPrice > 0.0) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.elevatedSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectVariant(
                                            product.unitType,
                                            product.sellingPrice,
                                            product.costPrice,
                                            product.mrp,
                                            ""
                                        )
                                    }
                                    .testTag("variant_option_standard")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isBn) "সাধারণ (${product.unitType})" else "Standard (${product.unitType})",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = adaptiveBodySize(14.sp),
                                            color = appColors.textPrimary
                                        )
                                        if (product.barcode.isNotBlank()) {
                                            Text(
                                                text = product.barcode,
                                                fontSize = 12.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "₹${"%.2f".format(product.sellingPrice)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (product.mrp > product.sellingPrice) {
                                            Text(
                                                text = "MRP ₹${"%.2f".format(product.mrp)}",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary,
                                                textDecoration = TextDecoration.LineThrough
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (bulkTiers.isNotEmpty()) {
                            Text(
                                text = if (isBn) "প্যাক ও বাল্ক টায়ার" else "Bulk & Pack Tiers",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.tierAccent,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            bulkTiers.forEachIndexed { idx, tier ->
                                val tierUnitKey = PosCartLogic.resolveSelectableUnitForBulkTier(product, tier)
                                val tierTitle = tier.name.ifBlank {
                                    ProductVariantParser.formatBulkTierUnitKey(tier, product.unitType)
                                }
                                val deductText = ProductVariantParser.formatStockMultiplierLabel(
                                    packQty = tier.effectivePackQty(),
                                    baseUnit = product.unitType,
                                    isBn = isBn
                                )
                                val resolvedTierCost = if (tier.costPrice > 0.0) {
                                    tier.costPrice
                                } else {
                                    SaleCostCalculator.resolveUnitCost(product, tierUnitKey, tier.barcode)
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.bottomBarSelectedPill.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, appColors.tierAccent.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectVariant(
                                                tierUnitKey,
                                                tier.unitPrice,
                                                resolvedTierCost,
                                                tier.mrp,
                                                tier.barcode
                                            )
                                        }
                                        .testTag("bulk_tier_option_$idx")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tierTitle,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = adaptiveBodySize(14.sp),
                                                color = appColors.textPrimary
                                            )
                                            Text(
                                                text = deductText,
                                                fontSize = 11.5.sp,
                                                color = appColors.tierAccent,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (tier.barcode.isNotBlank()) {
                                                Text(
                                                    text = tier.barcode,
                                                    fontSize = 11.5.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "₹${"%.2f".format(tier.unitPrice)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = appColors.tierAccent
                                            )
                                            if (tier.mrp > tier.unitPrice && tier.unitPrice > 0.0) {
                                                Text(
                                                    text = "MRP ₹${"%.2f".format(tier.mrp)}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary,
                                                    textDecoration = TextDecoration.LineThrough
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (variants.isNotEmpty()) {
                            Text(
                                text = if (isBn) "বারকোড ভেরিয়েন্ট" else "Barcode Variants",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        variants.forEachIndexed { index, variant ->
                            val variantLabel = variant.name.ifBlank {
                                variant.unitLabel.ifBlank {
                                    if (isBn) "ভেরিয়েন্ট ${index + 1}" else "Variant ${index + 1}"
                                }
                            }
                            val deductText = ProductVariantParser.formatStockMultiplierLabel(
                                packQty = if (variant.packQty > 0.0) variant.packQty else 1.0,
                                baseUnit = product.unitType,
                                isBn = isBn
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.elevatedSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectVariant(
                                            variantLabel,
                                            variant.unitPrice,
                                            variant.costPrice,
                                            variant.mrp,
                                            variant.barcode
                                        )
                                    }
                                    .testTag("variant_option_$index")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = variantLabel,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = adaptiveBodySize(14.sp),
                                                color = appColors.textPrimary
                                            )
                                            if (variant.unitLabel.isNotBlank() && !variant.unitLabel.equals(variantLabel, ignoreCase = true)) {
                                                Surface(
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = appColors.cardSurface,
                                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                                ) {
                                                    Text(
                                                        text = variant.unitLabel,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = appColors.textSecondary,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = deductText,
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (variant.barcode.isNotBlank()) {
                                            Text(
                                                text = variant.barcode,
                                                fontSize = 11.5.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "₹${"%.2f".format(variant.unitPrice)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (variant.mrp > variant.unitPrice && variant.unitPrice > 0.0) {
                                            Text(
                                                text = "MRP ₹${"%.2f".format(variant.mrp)}",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary,
                                                textDecoration = TextDecoration.LineThrough
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    TextButton(
                        onClick = onDismissRequest,
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PosCartView(
    cartItems: List<CartItem>,
    customers: List<Customer>,
    currentUser: com.example.data.auth.AuthUser?,
    selectedCustomer: Customer?,
    selectedCustomerPreviousDue: Double = 0.0,
    selectedPaymentMode: String,
    cashReceivedInput: String?,
    splitCashInput: String,
    splitUpiInput: String,
    discountInput: String,
    roundOffResult: RoundOffResult,
    depositExtraToKhata: Boolean = true,
    rawSubtotal: Double,
    calculatedDiscount: Double,
    appliedCouponCode: String = "",
    appliedCouponDiscount: Double = 0.0,
    redeemedLoyaltyPoints: Double = 0.0,
    loyaltyDiscountAmount: Double = 0.0,
    customerHasPriorBills: Boolean = false,
    finalTotal: Double,
    effectiveCashReceived: Double,
    isBn: Boolean,
    isTablet: Boolean = false,
    isEmbeddedRightPane: Boolean = false,
    isCompletingSale: Boolean = false,
    isPrintingEstimate: Boolean = false,
    highlightCustomerError: Boolean = false,
    onBackToProducts: () -> Unit,
    onScanBarcode: () -> Unit = {},
    onSelectPaymentMode: (String) -> Unit,
    onCashReceivedChange: (String?) -> Unit,
    onSplitInputsChange: (String, String) -> Unit,
    onToggleDepositExtraToKhata: (Boolean) -> Unit = {},
    onOpenCashCalculator: () -> Unit,
    onOpenSelectCustomer: () -> Unit,
    onClearCustomer: () -> Unit,
    onOpenAddCustomer: () -> Unit,
    onOpenDiscountDialog: () -> Unit,
    onClearDiscount: () -> Unit,
    onSelectRoundOffMode: (RoundOffMode) -> Unit,
    onUpdateItemQty: (String, Double) -> Unit,
    onTapItemQuantity: (CartItem) -> Unit,
    onToggleWholesale: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearCart: () -> Unit,
    onOpenCouponLoyalty: () -> Unit = {},
    onRepeatLastBill: () -> Unit = {},
    onHoldBill: () -> Unit,
    onCompleteSale: () -> Unit,
    onPrintEstimate: () -> Unit = {}
) {
    val appColors = MaterialTheme.appColors
    val savingsBreakdown = remember(
        cartItems.toList(),
        calculatedDiscount,
        appliedCouponDiscount,
        loyaltyDiscountAmount,
        roundOffResult
    ) {
        PosSavingsCalculator.calculate(
            cartItems = cartItems,
            calculatedDiscount = calculatedDiscount + appliedCouponDiscount + loyaltyDiscountAmount,
            roundOffResult = roundOffResult
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {

        // Header: ← Current Bill N     [Hold] [Scan] [+ Add] (Scan shown on mobile only)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .then(if (!isEmbeddedRightPane) Modifier.clickable { onBackToProducts() } else Modifier)
            ) {
                if (!isEmbeddedRightPane) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (isBn) "বর্তমান বিল" else "Current Bill",
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isTablet) 16.sp else 15.sp,
                    color = appColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = CircleShape,
                    color = appColors.elevatedSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier.size(22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${cartItems.size}",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                val canPrintEstimate = cartItems.isNotEmpty() && !isPrintingEstimate && !isCompletingSale
                Surface(
                    onClick = onPrintEstimate,
                    enabled = canPrintEstimate,
                    shape = RoundedCornerShape(8.dp),
                    color = if (canPrintEstimate) appColors.cardSurface else appColors.elevatedSurface.copy(alpha = 0.6f),
                    border = BorderStroke(
                        1.dp,
                        if (canPrintEstimate) MaterialTheme.colorScheme.primary else appColors.cardBorder
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("pos_print_bill_button")
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (isEmbeddedRightPane) 10.dp else 8.dp,
                            vertical = if (isTablet) 7.dp else 6.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (isPrintingEstimate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = if (isBn) "বিল প্রিন্ট করুন" else "Print Bill",
                                tint = if (canPrintEstimate) MaterialTheme.colorScheme.primary else appColors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (isEmbeddedRightPane) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = when {
                                    isPrintingEstimate -> if (isBn) "প্রিন্ট..." else "Printing..."
                                    isBn -> "প্রিন্ট বিল"
                                    else -> "Print Bill"
                                },
                                color = if (canPrintEstimate) MaterialTheme.colorScheme.primary else appColors.textMuted,
                                fontSize = if (isTablet) 13.sp else 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (cartItems.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.lightGoldTint,
                        border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .size(if (isTablet) 40.dp else 34.dp)
                            .clickable(enabled = !isCompletingSale) { onHoldBill() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Pause,
                                contentDescription = "Hold Bill",
                                tint = appColors.warningAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (!isEmbeddedRightPane) {
                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        onClick = onScanBarcode,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pos_cart_scan_barcode_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = if (isBn) "বারকোড স্ক্যান করুন" else "Scan barcode",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "স্ক্যান" else "Scan",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onBackToProducts() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "আইটেম যোগ" else "+ Add", color = MaterialTheme.colorScheme.primary, fontSize = if (isTablet) 13.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }

        if (isEmbeddedRightPane && cartItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.ShoppingBag,
                        contentDescription = null,
                        tint = appColors.textMuted,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isBn) "বিলে কোনো আইটেম নেই" else "Bill is empty",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = appColors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isBn) "বাম দিক থেকে পণ্যে ট্যাপ করুন বা স্ক্যান করুন" else "Tap any product on the left or scan barcode to add items.",
                        fontSize = 13.sp,
                        color = appColors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {

            // Cart Items List
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(cartItems, key = { _, item -> item.id }) { _, item ->
                    val effectiveMrp = when {
                        item.mrp > item.unitPrice -> item.mrp
                        item.unitType == item.product.secondaryUnitType && item.product.boxMrp > item.unitPrice -> item.product.boxMrp
                        item.product.mrp > item.unitPrice -> item.product.mrp
                        else -> 0.0
                    }
                    val rowSavings = if (effectiveMrp > item.unitPrice) {
                        (effectiveMrp - item.unitPrice) * item.quantity
                    } else 0.0

                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cart_row_${item.id}")
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Photo Thumbnail
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(appColors.elevatedSurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.product.imageUri.isNotBlank()) {
                                        com.example.ui.components.SafeBase64OrAsyncImage(
                                            imageData = item.product.imageUri,
                                            contentDescription = item.product.nameEn,
                                            contentScale = ContentScale.Crop,
                                            maxDimensionPx = 160,
                                            preferRgb565 = true,
                                            modifier = Modifier.fillMaxSize(),
                                            fallbackContent = {
                                                Icon(imageVector = Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted, modifier = Modifier.size(20.dp))
                                            }
                                        )
                                    } else {
                                        Icon(imageVector = Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted, modifier = Modifier.size(20.dp))
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    val displayName = if (isBn && item.product.nameBn.isNotBlank()) {
                                        item.product.nameBn
                                    } else {
                                        item.product.nameEn.ifBlank { item.product.nameBn }
                                    }
                                    Text(
                                        text = displayName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = appColors.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Rate: ₹${formatPosStockValue(item.unitPrice)}/${item.unitType}",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                        if (effectiveMrp > item.unitPrice) {
                                            Text(
                                                text = "₹${formatPosStockValue(effectiveMrp)}",
                                                fontSize = 11.sp,
                                                color = appColors.textMuted,
                                                textDecoration = TextDecoration.LineThrough
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = appColors.lightGreenTint
                                            ) {
                                                Text(
                                                    text = "Save ₹${formatPosStockValue(rowSavings)}",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.successGreen,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                Text(
                                    text = "₹${"%.2f".format(item.subtotal)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Wholesale Chip (only when product has a wholesale price) & Inline Stepper + Delete Icon
                            // On narrow screens, place Wholesale chip on its own line so − [qty unit] + never clips.
                            val showWholesaleChip = item.product.wholesalePrice > 0.0 &&
                                item.variantBarcode.isBlank() &&
                                !PosCartLogic.isFreeGiftLine(item)
                            val isItemWholesale = item.isWholesaleApplied
                            val qtyLabel = "${PosCartLogic.formatCleanNumber(item.quantity)} ${item.unitType.trim().ifBlank { "piece" }}"

                            val wholesaleChipContent: @Composable () -> Unit = {
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (isItemWholesale) appColors.lightGreenTint else appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, if (isItemWholesale) appColors.successGreen else appColors.cardBorder),
                                    modifier = Modifier
                                        .clickable { onToggleWholesale(item.id) }
                                        .testTag("cart_wholesale_chip_${item.id}")
                                ) {
                                    Text(
                                        text = if (isItemWholesale) "✓ Wholesale" else "Wholesale",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = if (isItemWholesale) appColors.successGreen else appColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            val stepperAndDeleteContent: @Composable () -> Unit = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = appColors.lightRedTint,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clickable {
                                                onUpdateItemQty(
                                                    item.id,
                                                    PosCartLogic.nextDecrementQty(
                                                        currentQty = item.quantity,
                                                        unitType = item.unitType,
                                                        isFixedPackVariant = item.variantBarcode.isNotBlank()
                                                    )
                                                )
                                            }
                                            .testTag("cart_qty_dec_${item.id}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Remove,
                                                contentDescription = "Decrease quantity",
                                                tint = appColors.dangerAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.elevatedSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .widthIn(min = 80.dp)
                                            .heightIn(min = 36.dp)
                                            .clickable { onTapItemQuantity(item) }
                                            .testTag("cart_qty_box_${item.id}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = qtyLabel,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = CircleShape,
                                        color = PosSuccessGreen,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clickable {
                                                onUpdateItemQty(
                                                    item.id,
                                                    PosCartLogic.nextIncrementQty(
                                                        currentQty = item.quantity,
                                                        unitType = item.unitType,
                                                        isFixedPackVariant = item.variantBarcode.isNotBlank()
                                                    )
                                                )
                                            }
                                            .testTag("cart_qty_inc_${item.id}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Increase quantity",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = CircleShape,
                                        color = appColors.lightRedTint,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clickable { onRemoveItem(item.id) }
                                            .testTag("cart_qty_delete_${item.id}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete",
                                                tint = appColors.dangerAccent,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val stackWholesaleChip = showWholesaleChip && maxWidth < 380.dp
                                if (stackWholesaleChip) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        wholesaleChipContent()
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            stepperAndDeleteContent()
                                        }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (showWholesaleChip) {
                                                wholesaleChipContent()
                                                Spacer(modifier = Modifier.width(8.dp))
                                            } else {
                                                Spacer(modifier = Modifier.width(1.dp))
                                            }
                                            stepperAndDeleteContent()
                                        }
                                    }
                                }

                                if (!PosCartLogic.isFreeGiftLine(item)) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        listOf(1.0, 2.0, 5.0).forEachIndexed { stepIdx, step ->
                                            if (stepIdx > 0) Spacer(modifier = Modifier.width(5.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = appColors.elevatedSurface,
                                                border = BorderStroke(1.dp, appColors.cardBorder),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable {
                                                        onUpdateItemQty(item.id, item.quantity + step)
                                                    }
                                                    .testTag("cart_quick_step_${step.toInt()}_${item.id}")
                                            ) {
                                                Text(
                                                    text = "+${step.toInt()}",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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

        // Bottom Payment Section
        Surface(
            color = appColors.cardSurface,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {

                // Payment Mode Buttons: Built-in (Cash, UPI, Split, Credit) + Custom Modes from Settings
                val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
                val visiblePaymentModes = remember(storeInfoState.paymentModes) {
                    com.example.data.model.PaymentModeRegistry.visibleModes(storeInfoState.paymentModes)
                }

                PosCheckoutPaymentModeBar(
                    visiblePaymentModes = visiblePaymentModes,
                    selectedPaymentMode = selectedPaymentMode,
                    isBn = isBn,
                    onSelectPaymentMode = onSelectPaymentMode
                )

                val isCreditMode = selectedPaymentMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true)
                val isSplitMode = selectedPaymentMode.equals(PosCreditSaleLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)
                val creditOrange = Color(0xFFEA580C)
                val due = (finalTotal - effectiveCashReceived).coerceAtLeast(0.0)
                val excess = (effectiveCashReceived - finalTotal).coerceAtLeast(0.0)
                val hasDue = due > 0.005
                val hasExcess = excess > 0.005
                val khataBreakdown = PosKhataBreakdownCalculator.calculate(
                    previousDue = selectedCustomerPreviousDue,
                    netPayable = finalTotal,
                    paidNow = effectiveCashReceived,
                    depositExtraToKhata = depositExtraToKhata
                )

                PosSplitPaymentStrip(
                    visible = isSplitMode,
                    netPayable = finalTotal,
                    splitCashInput = splitCashInput,
                    splitUpiInput = splitUpiInput,
                    isBn = isBn,
                    onSplitInputsChange = onSplitInputsChange
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (isCreditMode) {
                    Text(
                        text = if (isBn) "নগদ জমা / ডাউন পেমেন্ট" else "Down Payment / Cash Paid",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textSecondary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                PosRecvAndCustomerRow(
                    isCreditMode = isCreditMode,
                    isSplitMode = isSplitMode,
                    effectiveCashReceived = effectiveCashReceived,
                    finalTotal = finalTotal,
                    selectedCustomer = selectedCustomer,
                    selectedCustomerPreviousDue = selectedCustomerPreviousDue,
                    khataBreakdown = khataBreakdown,
                    depositExtraToKhata = depositExtraToKhata,
                    highlightCustomerError = highlightCustomerError,
                    isBn = isBn,
                    onOpenCashCalculator = onOpenCashCalculator,
                    onOpenSelectCustomer = onOpenSelectCustomer,
                    onClearCustomer = onClearCustomer,
                    onOpenAddCustomer = onOpenAddCustomer
                )

                // Live compact Khata Summary breakdown directly under Customer/Paid row
                // Shown whenever a customer is selected across ALL payment tabs (Cash, UPI, Split, Credit).
                if (selectedCustomer != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    PosKhataSummaryCard(
                        breakdown = khataBreakdown,
                        isBn = isBn,
                        onToggleDepositExtraToKhata = onToggleDepositExtraToKhata
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                PosSmartQuickCashRow(
                    finalTotal = finalTotal,
                    effectiveCashReceived = effectiveCashReceived,
                    splitCashAmount = splitCashInput.toDoubleOrNull() ?: 0.0,
                    isCreditMode = isCreditMode,
                    isSplitMode = isSplitMode,
                    isBn = isBn,
                    onSelectChipAmount = { amount, isExact ->
                        val formatted = if (amount % 1.0 == 0.0) {
                            "${amount.toInt()}"
                        } else {
                            String.format(Locale.US, "%.2f", amount)
                        }
                        if (isSplitMode) {
                            val remainingUpi = SplitPaymentLogic.suggestComplementaryUpi(formatted, finalTotal)
                            onSplitInputsChange(formatted, SplitPaymentLogic.formatSplitInputValue(remainingUpi))
                        } else if (!isCreditMode && isExact) {
                            onCashReceivedChange(null)
                        } else {
                            onCashReceivedChange(formatted)
                        }
                    }
                )

                PosCouponLoyaltyAndRepeatRow(
                    selectedCustomer = selectedCustomer,
                    customerHasPriorBills = customerHasPriorBills,
                    appliedCouponCode = appliedCouponCode,
                    appliedCouponDiscount = appliedCouponDiscount,
                    redeemedPoints = redeemedLoyaltyPoints,
                    loyaltyDiscountAmount = loyaltyDiscountAmount,
                    isBn = isBn,
                    onOpenCouponLoyalty = onOpenCouponLoyalty,
                    onRepeatLastBill = onRepeatLastBill
                )

                Spacer(modifier = Modifier.height(6.dp))

                PosDiscountRoundOffSavingsRow(
                    calculatedDiscount = calculatedDiscount,
                    roundOffResult = roundOffResult,
                    savingsBreakdown = savingsBreakdown,
                    rawSubtotal = rawSubtotal,
                    isBn = isBn,
                    onOpenDiscountDialog = onOpenDiscountDialog,
                    onClearDiscount = onClearDiscount,
                    onSelectRoundOffMode = onSelectRoundOffMode,
                    formatStockValue = { formatPosStockValue(it) }
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Net Payable Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "মোট প্রদেয়:" else "Net Payable:",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = "₹${"%.2f".format(finalTotal)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Walk-in settlement banners (for selected customers, PosKhataSummaryCard above shows
                // the complete live breakdown + inline "To Khata / Return Cash" toggle compactly)
                if (selectedCustomer == null && hasExcess) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGreenTint,
                        border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pos_change_to_return_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Payments,
                                    contentDescription = null,
                                    tint = appColors.successGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) {
                                        "ফেরত দিতে হবে: ₹${"%.2f".format(excess)}"
                                    } else {
                                        "Change to Return: ₹${"%.2f".format(excess)}"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.successGreen
                                )
                            }
                            Text(
                                text = "₹${"%.2f".format(excess)}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = appColors.successGreen
                            )
                        }
                    }
                } else if (selectedCustomer == null && hasDue) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightRedTint,
                        border = BorderStroke(
                            1.dp,
                            (if (isCreditMode) creditOrange else appColors.dangerAccent).copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenSelectCustomer() }
                            .testTag("pos_balance_due_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Payments,
                                    contentDescription = null,
                                    tint = if (isCreditMode) creditOrange else appColors.dangerAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) {
                                        "বাকি থাকবে → গ্রাহকের খাতা নির্বাচন করুন"
                                    } else {
                                        "Balance Due → Tap to link Customer Khata"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (isCreditMode) creditOrange else appColors.dangerAccent
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "₹${"%.2f".format(due)}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = if (isCreditMode) creditOrange else appColors.dangerAccent
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Two Bottom Actions: Cancel & Primary ✓ ₹amount Pay / Credit Sale / Pay + Khata
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isCompletingSale,
                        onClick = onClearCart,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, appColors.dangerAccent),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "বাতিল" else "Cancel",
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isTablet) 14.sp else 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        enabled = !isCompletingSale,
                        onClick = onCompleteSale,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = when {
                                isCreditMode -> creditOrange
                                hasDue && selectedCustomer != null -> creditOrange
                                else -> MaterialTheme.colorScheme.primary
                            },
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1.8f)
                            .heightIn(min = 48.dp)
                            .testTag("pos_pay_button")
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when {
                                    isCompletingSale -> if (isBn) "সংরক্ষণ হচ্ছে..." else "Saving..."
                                    isCreditMode -> "✓ ₹${"%.2f".format(finalTotal)} Credit Sale"
                                    isSplitMode && hasDue && selectedCustomer != null ->
                                        "✓ ₹${"%.2f".format(finalTotal)} Split + Khata"
                                    hasDue && selectedCustomer != null ->
                                        "✓ ₹${"%.2f".format(finalTotal)} Pay + Khata"
                                    isSplitMode ->
                                        "✓ ₹${"%.2f".format(finalTotal)} Split Pay"
                                    else -> "✓ ₹${"%.2f".format(finalTotal)} Pay"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isTablet) 14.sp else 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if ((isCreditMode || hasDue) && !isCompletingSale && selectedCustomer != null) {
                                Text(
                                    text = PosKhataBreakdownCalculator.formatCreditButtonDueSubLine(
                                        newTotalDue = khataBreakdown.newTotalDue,
                                        isBn = isBn
                                    ),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("pos_credit_button_due_subline")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
