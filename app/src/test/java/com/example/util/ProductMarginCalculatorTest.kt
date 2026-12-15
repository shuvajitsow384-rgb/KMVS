package com.example.util

import com.example.data.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductMarginCalculatorTest {

    @Test
    fun `piece item Yippeei Noodles cost 4_55 sell 5_00 computes plus 9_0 percent margin`() {
        val yippeei = Product(
            id = "p_yippeei",
            nameEn = "Yippeei Noodles",
            unitType = "piece",
            costPrice = 4.55,
            sellingPrice = 5.00,
            currentStock = 24.0
        )

        val result = ProductMarginCalculator.calculateProductMargin(yippeei, logNegative = true)
        assertNotNull(result)
        assertEquals(4.55, result!!.normalizedCostPerBaseUnit, 0.001)
        assertEquals(5.00, result.normalizedPricePerBaseUnit, 0.001)
        assertEquals(0.45, result.profitPerBaseUnit, 0.001)
        assertEquals(9.0, result.marginPercent, 0.01)
    }

    @Test
    fun `packet item normalizes packet cost and piece selling price to the same unit`() {
        // Product stocked in pieces: cost entered per packet (₹91 / 20 pcs = ₹4.55/pc), sold per piece at ₹5.00
        val packetToPieceProduct = Product(
            id = "p_noodles_pack",
            nameEn = "Noodle Pack",
            unitType = "piece",
            secondaryUnitType = "packet",
            secondaryUnitRatio = 20.0,
            costPrice = 4.55,
            sellingPrice = 5.00
        )

        val sameUnit = ProductMarginCalculator.calculateProductMargin(
            product = packetToPieceProduct,
            costPriceOverride = 91.0,
            costUnit = "packet",
            sellingPriceOverride = 5.00,
            priceUnit = "piece"
        )
        assertNotNull(sameUnit)
        assertEquals(4.55, sameUnit!!.normalizedCostPerBaseUnit, 0.001)
        assertEquals(5.00, sameUnit.normalizedPricePerBaseUnit, 0.001)
        assertEquals(9.0, sameUnit.marginPercent, 0.01)

        // Reverse: product stocked in packets (₹100/pkt cost, ₹125/pkt sell -> 20% margin)
        val packetProduct = Product(
            id = "p_biscuit",
            nameEn = "Biscuit Box",
            unitType = "packet",
            secondaryUnitType = "piece",
            secondaryUnitRatio = 10.0,
            costPrice = 100.0,
            sellingPrice = 125.0
        )
        val packetRes = ProductMarginCalculator.calculateProductMargin(packetProduct)
        assertNotNull(packetRes)
        assertEquals(20.0, packetRes!!.marginPercent, 0.01)

        // Selling single pieces of that packet at ₹12.50/piece should match 20.0%
        val pieceSellRes = ProductMarginCalculator.calculateProductMargin(
            product = packetProduct,
            sellingPriceOverride = 12.50,
            priceUnit = "piece",
            costPriceOverride = 100.0,
            costUnit = "packet"
        )
        assertNotNull(pieceSellRes)
        assertEquals(20.0, pieceSellRes!!.marginPercent, 0.01)
    }

    @Test
    fun `kg item computes margin directly and normalizes gram pricing against kg cost`() {
        val rice = Product(
            id = "p_rice",
            nameEn = "Basmati Rice",
            unitType = "kg",
            costPrice = 68.0,
            sellingPrice = 80.0
        )

        val kgRes = ProductMarginCalculator.calculateProductMargin(rice)
        assertNotNull(kgRes)
        assertEquals(15.0, kgRes!!.marginPercent, 0.01)

        // ₹40 for 500g = ₹80/kg -> same 15.0% margin against ₹68/kg cost
        val halfKgPriceRes = ProductMarginCalculator.calculateProductMargin(
            product = rice,
            sellingPriceOverride = 40.0,
            priceUnit = "g",
            pricePackSize = 0.5
        )
        assertNotNull(halfKgPriceRes)
        assertEquals(80.0, halfKgPriceRes!!.normalizedPricePerBaseUnit, 0.01)
        assertEquals(15.0, halfKgPriceRes.marginPercent, 0.01)
    }

    @Test
    fun `item with no cost price returns null instead of 100 percent`() {
        val noCost = Product(
            id = "p_nocost",
            nameEn = "Loose Spice",
            unitType = "piece",
            costPrice = 0.0,
            sellingPrice = 25.0
        )
        assertNull(ProductMarginCalculator.calculateProductMargin(noCost))
        assertNull(ProductMarginCalculator.calculateMarginPercent(cost = 0.0, price = 25.0))
        assertNull(ProductMarginCalculator.calculateMarginPercent(cost = -5.0, price = 25.0))
    }

    @Test
    fun `negative margin item computes accurately without crashing on Log`() {
        val lossItem = Product(
            id = "p_loss",
            nameEn = "Loss Leader Oil",
            unitType = "L",
            costPrice = 120.0,
            sellingPrice = 100.0
        )
        val res = ProductMarginCalculator.calculateProductMargin(lossItem, logNegative = true)
        assertNotNull(res)
        assertTrue(res!!.marginPercent < 0.0)
        assertEquals(-20.0, res.marginPercent, 0.01)
    }
}
