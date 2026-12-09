package com.example.util

import com.example.data.model.Product
import com.example.ui.components.EditableBarcodeVariant
import com.example.ui.components.EditableBulkTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VariantPackSizeHelperTest {

    @Test
    fun `changing pack qty to 0_5 liter auto-scales sell and cost without false loss`() {
        val baseSell = 130.0
        val baseCost = 114.0
        val baseMrp = 140.0

        val initial = EditableBarcodeVariant.createNew(
            barcode = "8908998452226",
            baseUnit = "liter",
            baseSell = baseSell,
            baseCost = baseCost,
            baseMrp = baseMrp
        )
        assertEquals("130", initial.sellingPriceText)
        assertEquals("114", initial.costPriceText)
        assertEquals("140", initial.mrpText)

        val halfLiter = initial.onDisplayQtyChanged(
            newDisplayText = "0.5",
            baseUnit = "liter",
            baseSell = baseSell,
            baseCost = baseCost,
            baseMrp = baseMrp
        )
        assertEquals("0.5", halfLiter.packQtyText)
        assertEquals("65", halfLiter.sellingPriceText)
        assertEquals("57", halfLiter.costPriceText)
        assertEquals("70", halfLiter.mrpText)

        val metrics = ProductFormValidator.calculatePackProfitMetrics(
            packPrice = 65.0,
            packQuantity = 0.5,
            baseCostPrice = 57.0 / 0.5,
            retailSellingPrice = baseSell
        )!!
        assertFalse(metrics.isSellingBelowCost)
        assertEquals(8.0, metrics.packProfitAmount!!, 0.001)
        assertEquals(16.0, metrics.perUnitProfitAmount!!, 0.001)

        val descriptor = VariantPackSizeHelper.formatPackUnitDescriptor(0.5, "liter", "liter", isBn = false)
        assertEquals("0.5 liter pack", descriptor)

        val badge = ProductFormValidator.formatPackProfitBadgeText(
            metrics = metrics,
            packUnitLabel = descriptor,
            baseUnitLabel = "liter",
            isBn = false,
            isSingleBaseUnit = false,
            packQuantity = 0.5
        )
        assertTrue(badge.contains("Profit ₹8.00/0.5 liter pack"))
        assertTrue(badge.contains("₹16.00/liter"))
        assertFalse(badge.contains("Loss"))
    }

    @Test
    fun `formatPackProfitBadgeText never duplicates identical unit labels on fractional packs`() {
        val metrics = ProductFormValidator.calculatePackProfitMetrics(
            packPrice = 65.0,
            packQuantity = 0.5,
            baseCostPrice = 114.0,
            retailSellingPrice = 130.0
        )!!
        val badge = ProductFormValidator.formatPackProfitBadgeText(
            metrics = metrics,
            packUnitLabel = "liter",
            baseUnitLabel = "liter",
            isBn = false,
            isSingleBaseUnit = false,
            packQuantity = 0.5
        )
        assertTrue(badge.contains("/0.5 liter pack"))
        assertTrue(badge.contains("/liter"))
        assertFalse(badge.contains("/liter • ₹16.00/liter"))
    }

    @Test
    fun `sub-unit conversion handles ml to liter and gm to kg seamlessly`() {
        assertEquals(0.5, VariantPackSizeHelper.displayQtyToBasePackQty(500.0, "ml", "liter"), 1e-6)
        assertEquals(0.25, VariantPackSizeHelper.displayQtyToBasePackQty(250.0, "gm", "kg"), 1e-6)
        assertEquals(500.0, VariantPackSizeHelper.basePackQtyToDisplayQty(0.5, "ml", "liter"), 1e-6)
        assertEquals(250.0, VariantPackSizeHelper.basePackQtyToDisplayQty(0.25, "gm", "kg"), 1e-6)
        assertTrue(VariantPackSizeHelper.isSubUnitConverted("ml", "liter"))
        assertTrue(VariantPackSizeHelper.isSubUnitConverted("gm", "kg"))
        assertFalse(VariantPackSizeHelper.isSubUnitConverted("bottle", "liter"))

        // Switching unit chip from liter (0.5) -> ml displays 500 while preserving 0.5 base packQty
        val halfLiter = EditableBarcodeVariant.createNew("8900000000012", "liter", 130.0, 114.0, 0.0)
            .onDisplayQtyChanged("0.5", "liter", 130.0, 114.0, 0.0)
        val asMl = halfLiter.onUnitChanged("ml", "liter")
        assertEquals("ml", asMl.unitLabel)
        assertEquals("500", asMl.displayQtyText)
        assertEquals("0.5", asMl.packQtyText)

        // Typing 250 ml scales directly to 0.25 liter -> Sell ₹32.5, Cost ₹28.5
        val quarterMl = asMl.onDisplayQtyChanged("250", "liter", 130.0, 114.0, 0.0)
        assertEquals("0.25", quarterMl.packQtyText)
        assertEquals("32.5", quarterMl.sellingPriceText)
        assertEquals("28.5", quarterMl.costPriceText)
        assertEquals("₹ / 250 ml", VariantPackSizeHelper.formatPackPriceHelper(0.25, "ml", "liter"))
    }

    @Test
    fun `one-tap pack presets apply unit qty name and scaled prices atomically`() {
        val liquidPresets = VariantPackSizeHelper.variantPresetsForBaseUnit("liter")
        val preset500ml = liquidPresets.first { it.label == "500 ml" }

        val fresh = EditableBarcodeVariant.createNew("8900000000029", "liter", 130.0, 114.0, 140.0)
        val applied = fresh.applyPreset(preset500ml, "liter", 130.0, 114.0, 140.0)

        assertEquals("500 ml", applied.name)
        assertEquals("ml", applied.unitLabel)
        assertEquals("500", applied.displayQtyText)
        assertEquals("0.5", applied.packQtyText)
        assertEquals("65", applied.sellingPriceText)
        assertEquals("57", applied.costPriceText)
        assertEquals("70", applied.mrpText)

        // Bulk presets never collide with primary base unit
        val bulkLiquidPresets = VariantPackSizeHelper.bulkPresetsForBaseUnit("liter")
        assertTrue(bulkLiquidPresets.none { it.unitLabel.equals("liter", ignoreCase = true) })
        val bulkTier = EditableBulkTier().applyPreset(bulkLiquidPresets.first { it.label == "500 ml" }, 130.0, 140.0)
        assertEquals("0.5", bulkTier.quantityText)
        assertEquals("65", bulkTier.priceText)
        assertEquals("70", bulkTier.mrpText)
    }

    @Test
    fun `manual price override is preserved when pack qty changes until explicitly reset`() {
        val v = EditableBarcodeVariant.createNew("8900000000036", "liter", 130.0, 114.0, 0.0)
            .onDisplayQtyChanged("0.5", "liter", 130.0, 114.0, 0.0)
            .onSellingPriceChanged("70", 130.0) // custom bottle markup

        assertFalse(v.isSellAutoScaled)
        assertTrue(v.isCostAutoScaled)

        val resized = v.onDisplayQtyChanged("0.25", "liter", 130.0, 114.0, 0.0)
        assertEquals("70", resized.sellingPriceText) // manual sell preserved
        assertEquals("28.5", resized.costPriceText) // auto cost still scaled

        val reset = resized.resetPricesToScaled(130.0, 114.0, 0.0)
        assertEquals("32.5", reset.sellingPriceText)
        assertEquals("28.5", reset.costPriceText)
        assertTrue(reset.isSellAutoScaled)
    }

    @Test
    fun `repairUnscaledVariantCosts fixes petrol 0_5 liter bug and is strictly idempotent`() {
        val brokenJson = ProductVariantParser.serializeRawRecords(
            listOf(
                ProductVariantRecord(
                    barcode = "8908998452226",
                    name = "500 ml",
                    unitPrice = 65.0,
                    costPrice = 114.0, // unscaled 1-liter cost left on 0.5-liter pack
                    mrp = 0.0,
                    packQty = 0.5,
                    unitLabel = "liter",
                    tierType = ProductVariantParser.TIER_TYPE_VARIANT
                ),
                ProductVariantRecord(
                    barcode = "8908998452233",
                    name = "Custom Bottle",
                    unitPrice = 72.0,
                    costPrice = 60.0, // intentional custom cost != 114 -> must remain untouched
                    mrp = 75.0,
                    packQty = 0.5,
                    unitLabel = "bottle",
                    tierType = ProductVariantParser.TIER_TYPE_VARIANT
                )
            )
        )
        val petrol = Product(
            id = "petrol-1",
            nameEn = "Petrol",
            nameBn = "পেট্রোল",
            unitType = "liter",
            costPrice = 114.0,
            sellingPrice = 130.0,
            barcodeVariantsJson = brokenJson
        )

        val firstPass = VariantPackSizeHelper.repairUnscaledVariantCosts(listOf(petrol))
        assertTrue(firstPass.hasChanges)
        assertEquals(1, firstPass.repairedProducts.size)
        assertEquals(1, firstPass.repairedVariantCount)

        val repairedProduct = firstPass.repairedProducts.first()
        assertTrue(repairedProduct.needsSync)
        val repairedVariants = ProductVariantParser.parseBarcodeVariants(repairedProduct)
        assertEquals(2, repairedVariants.size)
        assertEquals(57.0, repairedVariants[0].costPrice, 0.001)
        assertEquals(65.0, repairedVariants[0].unitPrice, 0.001)
        assertEquals(60.0, repairedVariants[1].costPrice, 0.001) // custom cost preserved

        // Second pass must be a no-op (idempotent)
        val secondPass = VariantPackSizeHelper.repairUnscaledVariantCosts(listOf(repairedProduct))
        assertFalse(secondPass.hasChanges)
        assertEquals(0, secondPass.repairedVariantCount)
    }
}
