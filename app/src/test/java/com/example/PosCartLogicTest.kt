package com.example

import com.example.data.model.Product
import com.example.ui.model.CartItem
import com.example.util.PosCardTapOutcome
import com.example.util.PosCartLogic
import com.example.util.SaleCostCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosCartLogicTest {

    @Test
    fun plainProductAndBoxQuickAddRules() {
        val plain = Product(id = "p1", nameEn = "Soap", unitType = "piece", sellingPrice = 30.0)
        assertFalse(PosCartLogic.shouldOpenQuantityPopup(plain))
        assertEquals("piece", PosCartLogic.resolveQuickAddUnit(plain))

        val boxBase = Product(id = "p2", nameEn = "Biscuit", unitType = "box", sellingPrice = 10.0, boxPrice = 200.0, piecesPerBox = 20)
        assertFalse(PosCartLogic.shouldOpenQuantityPopup(boxBase))
        assertEquals("piece", PosCartLogic.resolveQuickAddUnit(boxBase))

        val boxPriceOnly = Product(id = "p3", nameEn = "Pen", unitType = "pack", sellingPrice = 50.0, boxPrice = 450.0, piecesPerBox = 10)
        assertFalse(PosCartLogic.shouldOpenQuantityPopup(boxPriceOnly))
        assertEquals("piece", PosCartLogic.resolveQuickAddUnit(boxPriceOnly))

        val secondary = Product(id = "p4", nameEn = "Bidi", unitType = "piece", secondaryUnitType = "packet", secondaryUnitRatio = 20.0)
        assertTrue(PosCartLogic.shouldOpenQuantityPopup(secondary))

        val bulk = Product(id = "p5", nameEn = "Oil", unitType = "bottle", bulkUnitType = "carton", bulkQuantity = 12.0, bulkPrice = 1500.0)
        assertTrue(PosCartLogic.shouldOpenQuantityPopup(bulk))

        val weight = Product(id = "p6", nameEn = "Sugar", unitType = "kg", sellingPrice = 48.0)
        assertTrue(PosCartLogic.shouldOpenQuantityPopup(weight))
    }

    @Test
    fun gramAndMlStepperAndNormalUnitStepper() {
        assertEquals(2.0, PosCartLogic.nextIncrementQty(1.0, "piece"), 1e-6)
        assertEquals(0.0, PosCartLogic.nextDecrementQty(1.0, "piece"), 1e-6)
        assertEquals(1.0, PosCartLogic.nextDecrementQty(2.0, "kg"), 1e-6)

        // Gram steps: 100 below 1000, 250 at/above 1000
        assertEquals(200.0, PosCartLogic.nextIncrementQty(100.0, "g"), 1e-6)
        assertEquals(1000.0, PosCartLogic.nextIncrementQty(900.0, "g"), 1e-6)
        assertEquals(1250.0, PosCartLogic.nextIncrementQty(1000.0, "g"), 1e-6)
        assertEquals(1000.0, PosCartLogic.nextDecrementQty(1250.0, "g"), 1e-6)
        assertEquals(900.0, PosCartLogic.nextDecrementQty(1000.0, "g"), 1e-6)
        assertEquals(0.0, PosCartLogic.nextDecrementQty(100.0, "ml"), 1e-6)
    }

    @Test
    fun singleLineMergingAcrossUnitsAndRounding() {
        val bulkProduct = Product(
            id = "p_bulk",
            nameEn = "Noodles",
            unitType = "piece",
            sellingPrice = 15.0,
            costPrice = 12.0,
            bulkUnitType = "carton",
            bulkQuantity = 24.0,
            bulkPrice = 320.0
        )
        val cart = mutableListOf<CartItem>()
        // Line is in bulk unit (1 carton = 24 pcs); adding 24 pcs merges -> 2 cartons
        PosCartLogic.addOrMergeItem(cart, bulkProduct, "carton", 1.0)
        PosCartLogic.addOrMergeItem(cart, bulkProduct, "piece", 24.0)
        assertEquals(1, cart.size)
        assertEquals("carton", cart[0].unitType)
        assertEquals(2.0, cart[0].quantity, 1e-6)
        assertEquals(320.0, cart[0].unitPrice, 1e-6)

        // Weight merging: 500 g existing + 1 kg added -> 1500 g; or 1 kg + 500 g -> 1.5 kg
        val weightProduct = Product(
            id = "p_rice",
            nameEn = "Rice",
            unitType = "kg",
            sellingPrice = 60.0,
            costPrice = 50.0,
            secondaryUnitType = "g",
            secondaryUnitRatio = 1000.0
        )
        val weightCart = mutableListOf<CartItem>()
        PosCartLogic.addOrMergeItem(weightCart, weightProduct, "g", 500.0)
        PosCartLogic.addOrMergeItem(weightCart, weightProduct, "kg", 1.0)
        assertEquals(1, weightCart.size)
        assertEquals("g", weightCart[0].unitType)
        assertEquals(1500.0, weightCart[0].quantity, 1e-6)
        assertEquals(0.05, SaleCostCalculator.resolveUnitCost(weightProduct, "g"), 1e-6)

        val kgCart = mutableListOf<CartItem>()
        PosCartLogic.addOrMergeItem(kgCart, weightProduct, "kg", 1.0)
        PosCartLogic.addOrMergeItem(kgCart, weightProduct, "g", 250.0)
        assertEquals(1, kgCart.size)
        assertEquals("kg", kgCart[0].unitType)
        assertEquals(1.25, kgCart[0].quantity, 1e-6)
    }

    @Test
    fun barcodeVariantsAndFreeGiftsAreSeparateLines() {
        val prod = Product(id = "v1", nameEn = "Drink", unitType = "bottle", sellingPrice = 40.0, costPrice = 32.0)
        val cart = mutableListOf<CartItem>()
        PosCartLogic.addOrMergeItem(cart, prod, "bottle", 1.0)
        PosCartLogic.addOrMergeItem(cart, prod, "Can 300ml", 1.0, variantUnitPrice = 25.0, variantBarcode = "BAR_CAN")
        cart.add(CartItem(id = "free_gift_1", product = prod, unitType = "bottle", quantity = 1.0, unitPrice = 0.0, costPrice = 32.0))
        // Adding standard line again merges with first line only
        PosCartLogic.addOrMergeItem(cart, prod, "bottle", 2.0)

        assertEquals(3, cart.size)
        assertEquals(3.0, cart[0].quantity, 1e-6)
        assertEquals("BAR_CAN", cart[1].variantBarcode)
        assertEquals(0.0, cart[2].unitPrice, 1e-6)
    }

    @Test
    fun pricingAndWholesaleRules() {
        val prod = Product(
            id = "p_ws",
            nameEn = "Oil",
            unitType = "bottle",
            sellingPrice = 150.0,
            wholesalePrice = 135.0,
            wholesaleMinQty = 2.0,
            piecesPerBox = 10,
            boxPrice = 1400.0,
            bulkUnitType = "crate",
            bulkQuantity = 12.0,
            bulkPrice = 1620.0
        )
        assertEquals(150.0, PosCartLogic.resolveEffectiveUnitPrice(prod, "bottle", isWholesale = false), 1e-6)
        assertEquals(1400.0, PosCartLogic.resolveEffectiveUnitPrice(prod, "box", isWholesale = false), 1e-6)
        assertEquals(1620.0, PosCartLogic.resolveEffectiveUnitPrice(prod, "crate", isWholesale = false), 1e-6)

        assertEquals(135.0, PosCartLogic.resolveEffectiveUnitPrice(prod, "bottle", isWholesale = true), 1e-6)
        assertEquals(1350.0, PosCartLogic.resolveEffectiveUnitPrice(prod, "box", isWholesale = true), 1e-6)
        assertEquals(1620.0, PosCartLogic.resolveEffectiveUnitPrice(prod, "crate", isWholesale = true), 1e-6)

        val noWsProd = Product(id = "p_nows", nameEn = "Salt", unitType = "kg", sellingPrice = 28.0, wholesalePrice = 0.0)
        assertEquals(28.0, PosCartLogic.resolveEffectiveUnitPrice(noWsProd, "kg", isWholesale = true), 1e-6)
    }

    @Test
    fun insufficientStockCheckedAcrossLines() {
        val prod = Product(
            id = "p_stk",
            nameEn = "Biscuit",
            unitType = "piece",
            sellingPrice = 10.0,
            currentStock = 15.0,
            secondaryUnitType = "packet",
            secondaryUnitRatio = 10.0
        )
        val cart = listOf(
            CartItem(id = "c1", product = prod, unitType = "packet", quantity = 2.0, unitPrice = 95.0, costPrice = 80.0)
        )
        val shortages = PosCartLogic.findInsufficientStockLines(cart, mapOf(prod.id to prod))
        assertEquals(1, shortages.size)
        assertEquals("Biscuit", shortages[0].productName)
        assertEquals("15 piece", shortages[0].availableText)
        assertEquals("20 piece", shortages[0].neededText)
    }

    @Test
    fun addButtonQuickAddsSecondaryAndWeightProductsWhileCardTapOpensQuickPresets() {
        val cigarette = Product(
            id = "p_cig",
            nameEn = "Gold Flake Cigarette",
            unitType = "piece",
            sellingPrice = 10.0,
            secondaryUnitType = "packet",
            secondaryUnitRatio = 10.0,
            boxPrice = 95.0
        )
        val maggi = Product(
            id = "p_maggi",
            nameEn = "Maggi 2-Minute Noodles",
            unitType = "packet",
            sellingPrice = 14.0,
            secondaryUnitType = "multipack",
            secondaryUnitRatio = 4.0,
            boxPrice = 52.0
        )
        val rice = Product(
            id = "p_rice",
            nameEn = "Rice",
            unitType = "kg",
            sellingPrice = 60.0
        )
        val milk = Product(
            id = "p_milk",
            nameEn = "Amul Milk",
            unitType = "packet",
            sellingPrice = 27.0
        )

        // + Add button quick-adds 1 base unit for secondary-unit, weight, and plain products
        assertEquals(
            PosCardTapOutcome.QUICK_ADD_ONE,
            PosCartLogic.resolveAddButtonOutcome(cigarette, hasVariants = false, isAlreadyInCart = false)
        )
        assertEquals("piece", PosCartLogic.resolveQuickAddUnit(cigarette))

        assertEquals(
            PosCardTapOutcome.QUICK_ADD_ONE,
            PosCartLogic.resolveAddButtonOutcome(maggi, hasVariants = false, isAlreadyInCart = false)
        )
        assertEquals("packet", PosCartLogic.resolveQuickAddUnit(maggi))

        assertEquals(
            PosCardTapOutcome.QUICK_ADD_ONE,
            PosCartLogic.resolveAddButtonOutcome(rice, hasVariants = false, isAlreadyInCart = false)
        )
        assertEquals("kg", PosCartLogic.resolveQuickAddUnit(rice))

        // + Add opens Variant Selector only for barcode variant products
        assertEquals(
            PosCardTapOutcome.OPEN_VARIANT_SELECTOR,
            PosCartLogic.resolveAddButtonOutcome(milk, hasVariants = true, isAlreadyInCart = false)
        )

        // Card body tap opens Quick Presets for multi-unit / weight products even before adding
        assertEquals(
            PosCardTapOutcome.OPEN_QUANTITY_POPUP,
            PosCartLogic.resolveProductCardOutcome(cigarette, hasVariants = false, isAlreadyInCart = false)
        )
        assertEquals(
            PosCardTapOutcome.OPEN_QUANTITY_POPUP,
            PosCartLogic.resolveProductCardOutcome(maggi, hasVariants = false, isAlreadyInCart = false)
        )
        assertEquals(
            PosCardTapOutcome.OPEN_QUANTITY_POPUP,
            PosCartLogic.resolveProductCardOutcome(rice, hasVariants = false, isAlreadyInCart = false)
        )

        // Card body tap on plain product: quick-adds when not in cart, opens Quick Presets once in cart
        assertEquals(
            PosCardTapOutcome.QUICK_ADD_ONE,
            PosCartLogic.resolveProductCardOutcome(milk, hasVariants = false, isAlreadyInCart = false)
        )
        assertEquals(
            PosCardTapOutcome.OPEN_QUANTITY_POPUP,
            PosCartLogic.resolveProductCardOutcome(milk, hasVariants = false, isAlreadyInCart = true)
        )
    }

    @Test
    fun replaceCartLineByIdUpdatesSameLineWithoutDuplicates() {
        val bottle = Product(
            id = "p_drink",
            nameEn = "Thums Up",
            unitType = "bottle",
            sellingPrice = 40.0,
            costPrice = 32.0
        )
        val other = Product(
            id = "p_soap",
            nameEn = "Soap",
            unitType = "piece",
            sellingPrice = 30.0,
            costPrice = 24.0
        )
        val cart = mutableListOf<CartItem>()
        val firstLine = PosCartLogic.addOrMergeItem(cart, bottle, "bottle", 1.0)
        PosCartLogic.addOrMergeItem(cart, other, "piece", 2.0)

        val editedLine = firstLine.copy(quantity = 5.0)
        val replaced = PosCartLogic.replaceCartLineById(cart, firstLine.id, editedLine)

        assertTrue(replaced)
        assertEquals(2, cart.size)
        assertEquals(firstLine.id, cart[0].id)
        assertEquals(5.0, cart[0].quantity, 1e-6)
        assertEquals(other.id, cart[1].product.id)

        assertFalse(PosCartLogic.replaceCartLineById(cart, "missing_id", editedLine))
        assertEquals(2, cart.size)
    }
}
