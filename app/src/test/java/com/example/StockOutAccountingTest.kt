package com.example

import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.util.ExpenseDateUtils
import com.example.util.StockOutAccountingHelper
import com.example.util.StockOutReasonType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StockOutAccountingTest {

    private val sugarKg = Product(
        id = "p_sugar",
        nameEn = "Loose Sugar",
        unitType = "kg",
        costPrice = 40.0,
        sellingPrice = 48.0,
        currentStock = 12.5
    )

    private val biscuitPiece = Product(
        id = "p_biscuit",
        nameEn = "Parle-G",
        unitType = "packet",
        costPrice = 8.0,
        sellingPrice = 10.0,
        currentStock = 20.0
    )

    @Test
    fun decimalUnitsAllowedOnlyForKgGLMl() {
        assertTrue(StockOutAccountingHelper.allowsDecimalQuantity("kg"))
        assertTrue(StockOutAccountingHelper.allowsDecimalQuantity("KG"))
        assertTrue(StockOutAccountingHelper.allowsDecimalQuantity("g"))
        assertTrue(StockOutAccountingHelper.allowsDecimalQuantity("gm"))
        assertTrue(StockOutAccountingHelper.allowsDecimalQuantity("L"))
        assertTrue(StockOutAccountingHelper.allowsDecimalQuantity("ml"))

        assertFalse(StockOutAccountingHelper.allowsDecimalQuantity("piece"))
        assertFalse(StockOutAccountingHelper.allowsDecimalQuantity("packet"))
        assertFalse(StockOutAccountingHelper.allowsDecimalQuantity("bottle"))
        assertFalse(StockOutAccountingHelper.allowsDecimalQuantity("box"))
    }

    @Test
    fun quantityValidationBlocksDecimalsForNonWeightUnitsAndCapsAtStock() {
        // Decimal allowed for kg
        val validKg = StockOutAccountingHelper.validateStockOutQuantity("2.5", 12.5, "kg")
        assertTrue(validKg.isValid)
        assertEquals(2.5, validKg.quantity!!, 0.001)
        assertNull(validKg.errorMessage)

        // Decimal rejected for packet
        val invalidPacketDecimal = StockOutAccountingHelper.validateStockOutQuantity("1.5", 20.0, "packet")
        assertFalse(invalidPacketDecimal.isValid)
        assertNotNull(invalidPacketDecimal.errorMessage)

        // Sanitizer strips decimal point for packet
        assertEquals("15", StockOutAccountingHelper.sanitizeQuantityInput("1.5", "packet"))
        assertEquals("1.5", StockOutAccountingHelper.sanitizeQuantityInput("1.5", "kg"))

        // Exceeding stock shows "Only X in stock"
        val exceedsStock = StockOutAccountingHelper.validateStockOutQuantity("25", 20.0, "packet")
        assertFalse(exceedsStock.isValid)
        assertEquals("Only 20 in stock", exceedsStock.errorMessage)

        val exceedsDecimalStock = StockOutAccountingHelper.validateStockOutQuantity("13.0", 12.5, "kg")
        assertFalse(exceedsDecimalStock.isValid)
        assertEquals("Only 12.5 in stock", exceedsDecimalStock.errorMessage)

        // Zero or blank is invalid
        assertFalse(StockOutAccountingHelper.validateStockOutQuantity("0", 20.0, "packet").isValid)
        assertFalse(StockOutAccountingHelper.validateStockOutQuantity("", 20.0, "packet").isValid)
    }

    @Test
    fun lossValueStrictlyUsesCostPriceNotSellingPrice() {
        // 2.5 kg * ₹40 cost = ₹100 (NOT 2.5 * ₹48 = ₹120)
        assertEquals(100.0, StockOutAccountingHelper.calculateLossValue(2.5, sugarKg.costPrice), 0.001)

        // Even when costPrice is 0.0, loss value must remain 0.0 (never fallback to sellingPrice)
        val zeroCostProduct = biscuitPiece.copy(costPrice = 0.0, sellingPrice = 15.0)
        val plan = StockOutAccountingHelper.buildStockOutPlan(
            product = zeroCostProduct,
            quantity = 3.0,
            reasonType = StockOutReasonType.DAMAGED
        )
        assertEquals(0.0, plan.stockOutEntry.costValue, 0.001)
        assertEquals(0.0, plan.linkedExpense?.amount ?: -1.0, 0.001)
    }

    @Test
    fun damagedExpiredWastageCreateLinkedStockLossExpense() {
        val reasons = listOf(
            StockOutReasonType.DAMAGED to "Damaged",
            StockOutReasonType.EXPIRED to "Expired",
            StockOutReasonType.WASTAGE to "Wastage"
        )
        for ((reasonType, expectedSubReason) in reasons) {
            val plan = StockOutAccountingHelper.buildStockOutPlan(
                product = sugarKg,
                quantity = 2.5,
                reasonType = reasonType,
                notes = "Wet sack",
                stockMovementId = "mov_${reasonType.id}"
            )

            // Stock reduced accurately
            assertEquals(10.0, plan.updatedProduct.currentStock, 0.001)

            // Stock movement linked
            assertEquals("mov_${reasonType.id}", plan.stockOutEntry.id)
            assertEquals(100.0, plan.stockOutEntry.costValue, 0.001)
            assertTrue(plan.stockOutEntry.countAsExpense)

            // Expense entry created & linked by stockMovementId
            val exp = plan.linkedExpense
            assertNotNull(exp)
            assertEquals("Stock Loss", exp!!.category)
            assertEquals(expectedSubReason, exp.subReason)
            assertEquals(100.0, exp.amount, 0.001)
            assertEquals("mov_${reasonType.id}", exp.stockMovementId)
            assertTrue(exp.note.contains("Wet sack"))
            assertTrue(exp.note.contains("Loose Sugar"))
            assertTrue(exp.note.contains("2.5 kg"))
            assertTrue(ExpenseDateUtils.isStockLossExpense(exp))
            assertFalse(ExpenseDateUtils.isPersonalUseExpense(exp))
            assertTrue(StockOutAccountingHelper.isAutoGeneratedStockOutExpense(exp))
        }
    }

    @Test
    fun personalUseCreatesOwnersDrawingAtCostPrice() {
        val plan = StockOutAccountingHelper.buildStockOutPlan(
            product = biscuitPiece,
            quantity = 4.0,
            reasonType = StockOutReasonType.PERSONAL,
            notes = "Taken home",
            stockMovementId = "mov_personal_1"
        )

        assertEquals(16.0, plan.updatedProduct.currentStock, 0.001)
        assertFalse(plan.stockOutEntry.countAsExpense)

        val exp = plan.linkedExpense
        assertNotNull(exp)
        assertEquals("Owner's Drawing", exp!!.category)
        assertEquals("Personal Use", exp.subReason)
        assertEquals(32.0, exp.amount, 0.001) // 4 * ₹8 cost (NOT 4 * ₹10 selling)
        assertEquals("mov_personal_1", exp.stockMovementId)
        assertTrue(ExpenseDateUtils.isPersonalUseExpense(exp))
        assertFalse(ExpenseDateUtils.isStockLossExpense(exp))
        assertTrue(StockOutAccountingHelper.isAutoGeneratedStockOutExpense(exp))
    }

    @Test
    fun otherReasonRespectsCountAsShopExpenseToggle() {
        // Default ON -> creates Stock Loss expense
        val planOn = StockOutAccountingHelper.buildStockOutPlan(
            product = biscuitPiece,
            quantity = 2.0,
            reasonType = StockOutReasonType.OTHER,
            countAsShopExpenseForOther = true,
            notes = "Promo sample",
            stockMovementId = "mov_other_on"
        )
        assertEquals(18.0, planOn.updatedProduct.currentStock, 0.001)
        assertTrue(planOn.stockOutEntry.countAsExpense)
        assertNotNull(planOn.linkedExpense)
        assertEquals("Stock Loss", planOn.linkedExpense!!.category)
        assertEquals("Other", planOn.linkedExpense!!.subReason)
        assertEquals(16.0, planOn.linkedExpense!!.amount, 0.001)

        // Toggle OFF -> only reduces stock, NO expense created
        val planOff = StockOutAccountingHelper.buildStockOutPlan(
            product = biscuitPiece,
            quantity = 3.0,
            reasonType = StockOutReasonType.OTHER,
            countAsShopExpenseForOther = false,
            notes = "Audit recount",
            stockMovementId = "mov_other_off"
        )
        assertEquals(17.0, planOff.updatedProduct.currentStock, 0.001)
        assertFalse(planOff.stockOutEntry.countAsExpense)
        assertEquals("", planOff.stockOutEntry.linkedExpenseId)
        assertNull(planOff.linkedExpense)
    }

    @Test
    fun autoGeneratedExpenseDetectionDistinguishesManualExpenses() {
        val manual = Expense(id = "manual_1", category = "ELECTRICITY", amount = 250.0)
        val autoLinked = Expense(id = "e_auto", category = "Stock Loss", amount = 50.0, stockMovementId = "mov_1")
        val legacyPrefix = Expense(id = "stockout_old1", category = "PERSONAL_USE", amount = 40.0)

        assertFalse(StockOutAccountingHelper.isAutoGeneratedStockOutExpense(manual))
        assertTrue(StockOutAccountingHelper.isAutoGeneratedStockOutExpense(autoLinked))
        assertTrue(StockOutAccountingHelper.isAutoGeneratedStockOutExpense(legacyPrefix))
    }

    @Test
    fun shopExpenseUseCreatesShopUseExpenseAndStableReason() {
        val packProduct = Product(
            id = "p_silkcut",
            nameEn = "SilkCut",
            unitType = "piece",
            piecesPerBox = 10,
            secondaryUnitType = "pack",
            secondaryUnitRatio = 10.0,
            costPrice = 15.0,
            sellingPrice = 20.0,
            currentStock = 170.0
        )

        val plan = StockOutAccountingHelper.buildStockOutPlan(
            product = packProduct,
            quantity = 2.0,
            reasonType = StockOutReasonType.SHOP_EXPENSE,
            notes = "",
            stockMovementId = "mov_shop_1"
        )

        // Base-unit stock deduction untouched (170 - 2 = 168, never divided by packSize)
        assertEquals(168.0, plan.updatedProduct.currentStock, 0.001)
        assertEquals(2.0, plan.stockOutEntry.quantity, 0.001)
        assertEquals("piece", plan.stockOutEntry.unitType)

        // Stable cross-device sync reason value
        assertEquals("SHOP_EXPENSE", plan.stockOutEntry.reason)
        assertEquals(30.0, plan.stockOutEntry.costValue, 0.001) // 2 * ₹15 cost (NOT ₹20 sell)
        assertTrue(plan.stockOutEntry.countAsExpense)

        // Auto-logged Shop Use expense
        val exp = plan.linkedExpense
        assertNotNull(exp)
        assertEquals("Shop Use", exp!!.category)
        assertEquals("Shop Expense Use", exp.subReason)
        assertEquals(30.0, exp.amount, 0.001)
        assertEquals("Stock-OUT: SilkCut × 2", exp.note)
        assertEquals("mov_shop_1", exp.stockMovementId)
        assertTrue(ExpenseDateUtils.isShopUseExpense(exp))
        assertFalse(ExpenseDateUtils.isPersonalUseExpense(exp))
        assertFalse(ExpenseDateUtils.isStockLossExpense(exp))
        assertTrue(StockOutAccountingHelper.isAutoGeneratedStockOutExpense(exp))
    }

    @Test
    fun shopExpenseReasonParsingBackwardsCompatible() {
        assertEquals(StockOutReasonType.SHOP_EXPENSE, StockOutReasonType.fromIdOrLabel("SHOP_EXPENSE"))
        assertEquals(StockOutReasonType.SHOP_EXPENSE, StockOutReasonType.fromIdOrLabel("Shop Expense Use"))
        assertEquals(StockOutReasonType.SHOP_EXPENSE, StockOutReasonType.fromIdOrLabel("দোকান খরচ"))
        assertEquals(StockOutReasonType.DAMAGED, StockOutReasonType.fromIdOrLabel("Damaged"))
        assertEquals(StockOutReasonType.PERSONAL, StockOutReasonType.fromIdOrLabel("Personal Use"))
        assertNull(StockOutReasonType.fromIdOrLabel("Legacy Custom Reason"))
    }
}
