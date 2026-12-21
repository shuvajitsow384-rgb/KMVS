package com.example.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Customer
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Product
import com.example.data.sync.SyncStatus
import com.example.ui.components.BarcodeVariant
import com.example.ui.components.PosCompactProductCard
import com.example.ui.components.PosHeaderActionCallbacks
import com.example.ui.components.PosHeaderMetricsState
import com.example.ui.components.PosPhoneBottomBillBar
import com.example.ui.components.PosStickyCategoryAndLayoutRow
import com.example.ui.components.PosTabletBillFooter
import com.example.ui.components.PosTabletLandscapeHeader
import com.example.ui.components.PosVariantBottomSheet
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AmarDukanTheme
import com.example.util.PosCatalogIndexHelper
import com.example.util.PosKhataBreakdownCalculator
import com.example.util.PosSavingsBreakdown
import com.example.util.PosSearchHelper
import com.example.util.RoundOffCalculator
import com.example.util.RoundOffMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PosScreenResponsiveUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val defaultModes = listOf(
        PaymentModeOption(PaymentModeRegistry.ID_CASH, "Cash", "নগদ", PaymentModeBehavior.CASH_LIKE, true, false, 0),
        PaymentModeOption(PaymentModeRegistry.ID_UPI, "UPI", "UPI", PaymentModeBehavior.UPI_LIKE, true, false, 1),
        PaymentModeOption(PaymentModeRegistry.ID_SPLIT, "Split", "স্প্লিট", PaymentModeBehavior.UPI_LIKE, true, false, 2),
        PaymentModeOption(PaymentModeRegistry.ID_CREDIT, "Credit", "বাকি", PaymentModeBehavior.CREDIT, true, false, 3)
    )

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun compactProductCard_showsDetailsStepperAndLongPressMenuWithoutBlockingZeroStock() {
        val productZeroStock = Product(
            id = "p_soap",
            nameEn = "Lifebuoy Soap",
            nameBn = "লাইফবয় সাবান",
            unitType = "piece",
            sellingPrice = 10.0,
            wholesalePrice = 9.0,
            currentStock = 0.0,
            lowStockThreshold = 5.0
        )
        val model = PosCatalogIndexHelper.buildUiModel(productZeroStock, emptyList())
        var addCount = 0
        var pinToggled = false
        var editOpened = false
        var stockOpened = false

        composeRule.setContent {
            AmarDukanTheme {
                var qty by remember { mutableStateOf<String?>(null) }
                Surface(modifier = Modifier.width(360.dp)) {
                    PosCompactProductCard(
                        model = model,
                        cartQtyText = qty,
                        isBn = false,
                        isPinned = false,
                        onCardTapAdd = {
                            addCount++
                            qty = "1"
                        },
                        onIncrement = {
                            addCount++
                            qty = "2"
                        },
                        onDecrement = { qty = null },
                        onLongPressQty = {},
                        onTogglePin = { pinToggled = true },
                        onEditProduct = { editOpened = true },
                        onViewStock = { stockOpened = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Compact horizontal card structure (56dp left thumb, text to the right, stock badge on right, no "+ Add" button)
        val cardNode = composeRule.onNodeWithTag("pos_product_p_soap")
        cardNode.assertIsDisplayed()
        val cardBounds = cardNode.getUnclippedBoundsInRoot()
        val thumbBounds = composeRule.onNodeWithTag("pos_product_thumb_p_soap", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val bnBounds = composeRule.onNodeWithText("লাইফবয় সাবান", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val stockBounds = composeRule.onNodeWithTag("pos_stock_badge_p_soap", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(56.dp, thumbBounds.height)
        assertTrue("Thumbnail should be to the left of primary name", thumbBounds.right <= bnBounds.left)
        assertTrue("Stock badge should be to the right of primary name", bnBounds.right <= stockBounds.left)
        // Robolectric headless fallback font measures each Text line at ~36dp, so 4 lines stay <= 175dp (no tall photo-above-text or +Add row)
        assertTrue("Expected compact horizontal card height <= 180.dp but was ${cardBounds.height}", cardBounds.height <= 180.dp)
        composeRule.onNodeWithText("+ Add").assertDoesNotExist()
        composeRule.onNodeWithText("লাইফবয় সাবান").assertIsDisplayed()
        composeRule.onNodeWithText("Lifebuoy Soap").assertIsDisplayed()
        composeRule.onNodeWithText("₹10 / piece").assertIsDisplayed()
        composeRule.onNodeWithText("WS: ₹9").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_stock_badge_p_soap", useUnmergedTree = true).assertIsDisplayed()

        // Tap card adds item even when stock is 0
        composeRule.onNodeWithTag("pos_product_p_soap").performClick()
        composeRule.waitForIdle()
        assertEquals(1, addCount)
        composeRule.onNodeWithTag("pos_inc_p_soap").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_dec_p_soap").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_qty_pill_p_soap").assertIsDisplayed()

        // Long press opens Pin / Edit / View stock menu
        composeRule.onNodeWithTag("pos_product_p_soap").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pos_menu_pin_p_soap").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_menu_edit_p_soap").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_menu_view_stock_p_soap").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_menu_pin_p_soap").performClick()
        composeRule.waitForIdle()
        assertTrue(pinToggled)
        assertFalse(editOpened)
        assertFalse(stockOpened)
    }

    @Test
    fun variantBottomSheet_displaysAndSelectsVariant() {
        val biscuit = Product(
            id = "p_bisc",
            nameEn = "Parle-G",
            nameBn = "পার্লে-জি",
            unitType = "piece",
            sellingPrice = 10.0,
            currentStock = 12.0
        )
        val variants = listOf(
            BarcodeVariant(barcode = "8901", name = "Family Pack", unitPrice = 25.0, packQty = 2.0)
        )
        var pickedUnit = ""
        var pickedPrice = 0.0

        composeRule.setContent {
            AmarDukanTheme {
                PosVariantBottomSheet(
                    product = biscuit,
                    variants = variants,
                    isBn = false,
                    onDismissRequest = {},
                    onSelectVariant = { unitType, unitPrice, _, _, _ ->
                        pickedUnit = unitType
                        pickedPrice = unitPrice
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pos_variant_bottom_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("variant_option_0").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("Family Pack", pickedUnit)
        assertEquals(25.0, pickedPrice, 1e-6)
    }

    @Test
    fun storePreferences_persistsGridViewPerPhoneAndTabletIndependently() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Defaults: false on phone, true on tablet
        assertFalse(StorePreferences.isPosGridView(context, isTablet = false))
        assertTrue(StorePreferences.isPosGridView(context, isTablet = true))

        StorePreferences.setPosGridView(context, isTablet = false, isGrid = true)
        assertTrue(StorePreferences.isPosGridView(context, isTablet = false))
        assertTrue(StorePreferences.isPosGridView(context, isTablet = true))

        StorePreferences.setPosGridView(context, isTablet = true, isGrid = false)
        assertTrue(StorePreferences.isPosGridView(context, isTablet = false))
        assertFalse(StorePreferences.isPosGridView(context, isTablet = true))
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp")
    fun phoneBottomBillBar_andCategoryRow_renderWithoutClipping() {
        var viewBillClicked = false
        var toggledGrid = false

        composeRule.setContent {
            AmarDukanTheme {
                Box(modifier = Modifier.size(width = 390.dp, height = 844.dp)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        PosStickyCategoryAndLayoutRow(
                            categories = listOf(
                                PosSearchHelper.CATEGORY_FREQUENT,
                                PosSearchHelper.CATEGORY_PINNED,
                                PosSearchHelper.CATEGORY_ALL,
                                "Staples"
                            ),
                            selectedCategory = PosSearchHelper.CATEGORY_ALL,
                            isGridView = false,
                            isBn = false,
                            onSelectCategory = {},
                            onToggleGridView = { toggledGrid = it }
                        )
                        PosPhoneBottomBillBar(
                            itemCount = 3,
                            totalAmount = 145.0,
                            isBn = false,
                            onViewBill = { viewBillClicked = true }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pos_category_chip_Frequent").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_category_chip_Pinned").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_view_mode_toggle").assertIsDisplayed().performClick()
        assertTrue(toggledGrid)

        composeRule.onNodeWithTag("floating_cart_banner").assertIsDisplayed()
        composeRule.onNodeWithText("3 items • ₹145").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_bottom_view_bill_button").assertIsDisplayed().performClick()
        assertTrue(viewBillClicked)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun tabletLandscapeHeader_staysSlimUnder25Percent() {
        val quickItems = listOf(
            Product(id = "q1", nameEn = "Sugar", sellingPrice = 44.0),
            Product(id = "q2", nameEn = "Tea", sellingPrice = 10.0)
        )
        composeRule.setContent {
            AmarDukanTheme {
                Box(modifier = Modifier.size(width = 860.dp, height = 700.dp)) {
                    PosTabletLandscapeHeader(
                        state = PosHeaderMetricsState(
                            isGlobalWholesaleMode = false,
                            gallaExpectedCash = 1200.0,
                            isGallaClosedToday = false,
                            pendingOnlineOrdersCount = 1,
                            heldCount = 2,
                            syncStatus = SyncStatus.LIVE_ACTIVE,
                            todaySalesTotal = 212.0,
                            todayProfit = 26.5,
                            todayBillCount = 8
                        ),
                        quickAddProducts = quickItems,
                        pinnedProductIds = listOf("q2"),
                        searchQuery = "",
                        categories = listOf(
                            PosSearchHelper.CATEGORY_FREQUENT,
                            PosSearchHelper.CATEGORY_PINNED,
                            PosSearchHelper.CATEGORY_ALL
                        ),
                        selectedCategory = PosSearchHelper.CATEGORY_ALL,
                        isGridView = true,
                        isBn = false,
                        callbacks = PosHeaderActionCallbacks(
                            onToggleWholesale = {},
                            onOpenGalla = {},
                            onOpenReturns = {},
                            onOpenOffers = {},
                            onOpenOrders = {},
                            onHeldClick = {},
                            onOpenHistory = {},
                            onOpenSync = {},
                            onOpenDailySummary = {}
                        ),
                        onQuickAddTap = {},
                        onSearchQueryChange = {},
                        onSearchSubmit = {},
                        onOpenVoiceSearch = {},
                        onOpenBarcodeScanner = {},
                        onSelectCategory = {},
                        onToggleGridView = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val headerNode = composeRule.onNodeWithTag("pos_tablet_header")
        headerNode.assertIsDisplayed()
        // Header must stay <= ~25% of 800dp screen height (200dp)
        val headerHeight = headerNode.getUnclippedBoundsInRoot().height
        assertTrue("Expected header height <= 190.dp but was $headerHeight", headerHeight <= 190.dp)
        composeRule.onNodeWithTag("pos_tablet_today_sales_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_category_chip_Frequent").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun tabletBillFooter_keepsPayVisibleWithCustomerAndMoreOptions() {
        val customer = Customer(id = "c1", name = "Ramesh Das", phone = "9876543210")
        val khata = PosKhataBreakdownCalculator.calculate(
            previousDue = 120.0,
            netPayable = 150.0,
            paidNow = 200.0,
            depositExtraToKhata = false
        )

        composeRule.setContent {
            AmarDukanTheme {
                // Constrain right-pane footer to ~36% of 700dp tablet height (252dp)
                Box(modifier = Modifier.size(width = 420.dp, height = 700.dp)) {
                    PosTabletBillFooter(
                        visiblePaymentModes = defaultModes,
                        selectedPaymentMode = PaymentModeRegistry.ID_CASH,
                        splitCashInput = "",
                        splitUpiInput = "",
                        effectiveCashReceived = 200.0,
                        finalTotal = 150.0,
                        rawSubtotal = 150.0,
                        calculatedDiscount = 0.0,
                        roundOffResult = RoundOffCalculator.calculate(150.0, RoundOffMode.OFF),
                        savingsBreakdown = PosSavingsBreakdown(0.0, 0.0, 0.0, 0.0, 0.0),
                        appliedCouponCode = "",
                        appliedCouponDiscount = 0.0,
                        redeemedLoyaltyPoints = 0.0,
                        loyaltyDiscountAmount = 0.0,
                        selectedCustomer = customer,
                        selectedCustomerPreviousDue = 120.0,
                        khataBreakdown = khata,
                        depositExtraToKhata = false,
                        customerHasPriorBills = true,
                        highlightCustomerError = false,
                        isCompletingSale = false,
                        isBn = false,
                        onSelectPaymentMode = {},
                        onCashReceivedChange = {},
                        onSplitInputsChange = { _, _ -> },
                        onToggleDepositExtraToKhata = {},
                        onOpenCashCalculator = {},
                        onOpenSelectCustomer = {},
                        onClearCustomer = {},
                        onOpenAddCustomer = {},
                        onOpenDiscountDialog = {},
                        onClearDiscount = {},
                        onSelectRoundOffMode = {},
                        onOpenCouponLoyalty = {},
                        onRepeatLastBill = {},
                        onClearCart = {},
                        onCompleteSale = {},
                        modifier = Modifier.heightIn(max = 252.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val footerNode = composeRule.onNodeWithTag("pos_tablet_bill_footer")
        footerNode.assertIsDisplayed()
        assertTrue(footerNode.getUnclippedBoundsInRoot().height <= 252.dp)
        composeRule.onNodeWithTag("pos_tablet_net_payable").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_change_to_return_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_cancel_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_pay_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_tablet_more_options_chip").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        // Pay button must remain pinned and visible even after scrolling inside upper options
        composeRule.onNodeWithTag("pos_pay_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pos_bill_more_options_dialog").assertIsDisplayed()
    }
}
