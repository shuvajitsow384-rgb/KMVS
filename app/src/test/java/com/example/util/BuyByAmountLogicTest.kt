package com.example.util

import com.example.data.model.Product
import com.example.ui.model.CartItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuyByAmountLogicTest {

    private fun sampleCigarette(): Product = Product(
        id = "prod_gold_flake",
        nameEn = "Gold Flake Cigarette",
        unitType = "piece",
        sellingPrice = 11.0,
        costPrice = 9.0,
        secondaryUnitType = "packet",
        secondaryUnitRatio = 10.0,
        boxPrice = 95.0,
        currentStock = 67.0
    )

    private fun sampleRice(): Product = Product(
        id = "prod_rice",
        nameEn = "Miniket Rice",
        unitType = "kg",
        sellingPrice = 60.0,
        costPrice = 50.0,
        currentStock = 25.0
    )

    @Test
    fun discretePiece_roundsDownToWholeUnits_andCalculatesChange() {
        val result = PosCartLogic.computeBuyByAmount(
            targetAmount = 200.0,
            unitPrice = 11.0,
            unitType = "piece"
        )
        assertNotNull(result)
        result!!
        assertEquals(18.0, result.quantity, 0.0001)
        assertEquals(198.0, result.actualPrice, 0.0001)
        assertEquals(200.0, result.targetAmount, 0.0001)
        assertEquals(2.0, result.changeAmount, 0.0001)
        assertEquals(0.0, result.shortfallAmount, 0.0001)
        assertTrue(result.isDiscreteUnit)
        assertFalse(result.isAutoMinUnit)
        assertNull(result.exactSubtotalToStore)
    }

    @Test
    fun discretePiece_exactMultiple_hasZeroChange() {
        val result = PosCartLogic.computeBuyByAmount(
            targetAmount = 110.0,
            unitPrice = 11.0,
            unitType = "piece"
        )
        assertNotNull(result)
        result!!
        assertEquals(10.0, result.quantity, 0.0001)
        assertEquals(110.0, result.actualPrice, 0.0001)
        assertEquals(0.0, result.changeAmount, 0.0001)
        assertEquals(0.0, result.shortfallAmount, 0.0001)
        assertTrue(result.isDiscreteUnit)
        assertFalse(result.isAutoMinUnit)
        assertNull(result.exactSubtotalToStore)
    }

    @Test
    fun discretePiece_belowOneUnitPrice_autoSelectsMinimumOneUnit() {
        val result = PosCartLogic.computeBuyByAmount(
            targetAmount = 5.0,
            unitPrice = 11.0,
            unitType = "piece"
        )
        assertNotNull(result)
        result!!
        assertEquals(1.0, result.quantity, 0.0001)
        assertEquals(11.0, result.actualPrice, 0.0001)
        assertEquals(5.0, result.targetAmount, 0.0001)
        assertEquals(0.0, result.changeAmount, 0.0001)
        assertEquals(6.0, result.shortfallAmount, 0.0001)
        assertTrue(result.isDiscreteUnit)
        assertTrue(result.isAutoMinUnit)
        assertNull(result.exactSubtotalToStore)
    }

    @Test
    fun discretePacket_multiUnitSwitch_recalculatesWholePacksAndChange() {
        val result = PosCartLogic.computeBuyByAmount(
            targetAmount = 200.0,
            unitPrice = 95.0,
            unitType = "packet"
        )
        assertNotNull(result)
        result!!
        assertEquals(2.0, result.quantity, 0.0001)
        assertEquals(190.0, result.actualPrice, 0.0001)
        assertEquals(10.0, result.changeAmount, 0.0001)
        assertEquals(0.0, result.shortfallAmount, 0.0001)
        assertTrue(result.isDiscreteUnit)
        assertFalse(result.isAutoMinUnit)
        assertNull(result.exactSubtotalToStore)
    }

    @Test
    fun looseKg_keepsExactRupeeAmountAndFractionalWeight() {
        val result = PosCartLogic.computeBuyByAmount(
            targetAmount = 200.0,
            unitPrice = 60.0,
            unitType = "kg"
        )
        assertNotNull(result)
        result!!
        assertEquals(200.0 / 60.0, result.quantity, 0.00001)
        assertEquals(200.0, result.actualPrice, 0.0001)
        assertEquals(0.0, result.changeAmount, 0.0001)
        assertEquals(0.0, result.shortfallAmount, 0.0001)
        assertFalse(result.isDiscreteUnit)
        assertFalse(result.isAutoMinUnit)
        assertEquals(200.0, result.exactSubtotalToStore!!, 0.0001)
    }

    @Test
    fun looseKg_smallAmountBelowKgRate_stillKeepsExactRupeeAmount() {
        val result = PosCartLogic.computeBuyByAmount(
            targetAmount = 15.0,
            unitPrice = 60.0,
            unitType = "kg"
        )
        assertNotNull(result)
        result!!
        assertEquals(0.25, result.quantity, 0.0001)
        assertEquals(15.0, result.actualPrice, 0.0001)
        assertFalse(result.isDiscreteUnit)
        assertFalse(result.isAutoMinUnit)
        assertEquals(15.0, result.exactSubtotalToStore!!, 0.0001)
    }

    @Test
    fun invalidInputs_returnNull() {
        assertNull(PosCartLogic.computeBuyByAmount(0.0, 11.0, "piece"))
        assertNull(PosCartLogic.computeBuyByAmount(-50.0, 11.0, "piece"))
        assertNull(PosCartLogic.computeBuyByAmount(200.0, 0.0, "piece"))
        assertNull(PosCartLogic.computeBuyByAmount(Double.NaN, 11.0, "kg"))
        assertNull(PosCartLogic.computeBuyByAmount(Double.POSITIVE_INFINITY, 11.0, "kg"))
    }

    @Test
    fun formatReadableWeightOrVolume_formatsWeightsAndVolumesCleanly() {
        assertEquals("3 kg 333 g", PosCartLogic.formatReadableWeightOrVolume(200.0 / 60.0, "kg"))
        assertEquals("500 g", PosCartLogic.formatReadableWeightOrVolume(0.5, "kg"))
        assertEquals("2 kg", PosCartLogic.formatReadableWeightOrVolume(2.0, "kg"))
        assertEquals("1 L 250 ml", PosCartLogic.formatReadableWeightOrVolume(1.25, "ltr"))
        assertEquals("250 ml", PosCartLogic.formatReadableWeightOrVolume(0.25, "liter"))
        assertEquals("500 g", PosCartLogic.formatReadableWeightOrVolume(500.0, "gm"))
        assertEquals("1 kg 500 g", PosCartLogic.formatReadableWeightOrVolume(1500.0, "gm"))
        assertEquals("750 ml", PosCartLogic.formatReadableWeightOrVolume(750.0, "ml"))
        assertEquals("1 L 500 ml", PosCartLogic.formatReadableWeightOrVolume(1500.0, "ml"))
        assertNull(PosCartLogic.formatReadableWeightOrVolume(18.0, "piece"))
        assertNull(PosCartLogic.formatReadableWeightOrVolume(2.0, "packet"))
    }

    @Test
    fun addOrMergeItem_guardsDiscreteUnitAgainstFractionalExactSubtotal() {
        val cart = mutableListOf<CartItem>()
        val product = sampleCigarette()

        val first = PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = product,
            unitType = "piece",
            quantity = 18.182,
            exactSubtotal = 200.0
        )
        assertEquals(18.0, first.quantity, 0.0001)
        assertNull(first.exactSubtotal)
        assertEquals(198.0, first.subtotal, 0.0001)

        val merged = PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = product,
            unitType = "piece",
            quantity = 4.545,
            exactSubtotal = 50.0
        )
        assertEquals(22.0, merged.quantity, 0.0001)
        assertNull(merged.exactSubtotal)
        assertEquals(242.0, merged.subtotal, 0.0001)
    }

    @Test
    fun addOrMergeItem_looseWeightPreservesExactSubtotalWithoutDrift() {
        val cart = mutableListOf<CartItem>()
        val product = sampleRice()

        val first = PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = product,
            unitType = "kg",
            quantity = 200.0 / 60.0,
            exactSubtotal = 200.0
        )
        assertEquals(200.0 / 60.0, first.quantity, 0.00001)
        assertEquals(200.0, first.exactSubtotal!!, 0.0001)
        assertEquals(200.0, first.subtotal, 0.0001)

        val merged = PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = product,
            unitType = "kg",
            quantity = 50.0 / 60.0,
            exactSubtotal = 50.0
        )
        assertEquals(250.0 / 60.0, merged.quantity, 0.00001)
        assertEquals(250.0, merged.exactSubtotal!!, 0.0001)
        assertEquals(250.0, merged.subtotal, 0.0001)
    }
}
