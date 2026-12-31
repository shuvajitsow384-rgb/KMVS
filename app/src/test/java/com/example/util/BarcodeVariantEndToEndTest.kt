package com.example.util

import com.example.data.model.Product
import com.example.ui.components.BarcodeVariant
import com.example.ui.model.CartItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeVariantEndToEndTest {

    private fun sampleCakePacketProduct(
        variantsJson: String = "[]"
    ): Product = Product(
        id = "prod_cake_packet",
        nameEn = "CAKE (PACKET)",
        unitType = "piece",
        sellingPrice = 5.0,
        costPrice = 4.0,
        mrp = 5.0,
        currentStock = 20.0,
        barcode = "8901110000001",
        secondaryUnitType = "packet",
        secondaryUnitRatio = 8.0,
        boxPrice = 38.0,
        barcodeVariantsJson = variantsJson
    )

    @Test
    fun `computeBasePackQty converts gm to kg, ml to litre, dozen to pieces, and secondary packet ratio`() {
        val kgSugar = Product(
            id = "p_sugar",
            nameEn = "Sugar",
            unitType = "kg",
            sellingPrice = 48.0,
            costPrice = 42.0
        )
        assertEquals(0.5, BarcodeVariantPrintHelper.computeBasePackQty(500.0, "gm", kgSugar), 1e-6)
        assertEquals(0.25, BarcodeVariantPrintHelper.computeBasePackQty(250.0, "gram", kgSugar), 1e-6)

        val litreOil = Product(
            id = "p_oil",
            nameEn = "Mustard Oil",
            unitType = "litre",
            sellingPrice = 150.0,
            costPrice = 130.0
        )
        assertEquals(0.5, BarcodeVariantPrintHelper.computeBasePackQty(500.0, "ml", litreOil), 1e-6)

        val pieceEgg = Product(
            id = "p_egg",
            nameEn = "Egg",
            unitType = "piece",
            sellingPrice = 7.0,
            costPrice = 6.0
        )
        assertEquals(12.0, BarcodeVariantPrintHelper.computeBasePackQty(1.0, "dozen", pieceEgg), 1e-6)

        val cakePacket = sampleCakePacketProduct()
        assertEquals(8.0, BarcodeVariantPrintHelper.computeBasePackQty(1.0, "packet", cakePacket), 1e-6)
        assertEquals(8.0, BarcodeVariantPrintHelper.resolveEffectiveBulkQuantity(cakePacket), 1e-6)
        assertFalse(BarcodeVariantPrintHelper.hasDistinctBulkConfig(cakePacket))
    }

    @Test
    fun `repairAndDeduplicateVariants upgrades legacy Box entries, restores packQty and scales cost`() {
        val product = sampleCakePacketProduct()
        val legacyBox = BarcodeVariant(
            barcode = "8908801372999",
            name = "Box (8 piece)",
            unitPrice = 38.0,
            costPrice = 4.0, // legacy single-piece cost instead of 8 * 4 = 32
            mrp = 40.0,
            packQty = 1.0,
            unitLabel = "",
            tierType = ProductVariantParser.TIER_TYPE_VARIANT,
            isPrimaryBulk = false
        )
        val duplicateBox = legacyBox.copy()
        val packetVar = BarcodeVariant(
            barcode = "8908801372512",
            name = "packet",
            unitPrice = 38.0,
            costPrice = 4.0,
            mrp = 40.0,
            packQty = 1.0,
            unitLabel = "",
            tierType = ProductVariantParser.TIER_TYPE_SECONDARY,
            isPrimaryBulk = false
        )

        val repaired = BarcodeVariantPrintHelper.repairAndDeduplicateVariants(
            product = product,
            variants = listOf(legacyBox, duplicateBox, packetVar)
        )

        assertEquals(2, repaired.size)
        val repairedBox = repaired.first { it.barcode == "8908801372999" }
        assertEquals(ProductVariantParser.TIER_TYPE_BULK, repairedBox.tierType)
        assertTrue(repairedBox.isPrimaryBulk)
        assertEquals(8.0, repairedBox.packQty, 1e-6)
        assertEquals(32.0, repairedBox.costPrice, 1e-6)

        val repairedPacket = repaired.first { it.barcode == "8908801372512" }
        assertEquals(ProductVariantParser.TIER_TYPE_SECONDARY, repairedPacket.tierType)
        assertEquals(8.0, repairedPacket.packQty, 1e-6)
        assertEquals(32.0, repairedPacket.costPrice, 1e-6)

        // Ensure ProductVariantParser.parseBarcodeVariants also resolves legacy packQty + scaled cost
        val legacyProduct = product.copy(
            barcodeVariantsJson = """[{"barcode":"8901234567890","name":"500 gram","unitPrice":24.0,"costPrice":42.0,"packQty":1.0}]""",
            unitType = "kg",
            costPrice = 42.0,
            sellingPrice = 48.0
        )
        val parsed = ProductVariantParser.parseBarcodeVariants(legacyProduct)
        assertEquals(1, parsed.size)
        assertEquals(0.5, parsed[0].packQty, 1e-6)
        assertEquals(21.0, parsed[0].costPrice, 1e-6)
    }

    @Test
    fun `tapping or creating a packet variant auto-creates linked Box_Bulk cleanly and is idempotent`() {
        val product = sampleCakePacketProduct()
        val packet = BarcodeVariant(
            barcode = "8908801372512",
            name = "packet",
            unitPrice = 38.0,
            costPrice = 32.0,
            mrp = 40.0,
            packQty = 8.0,
            unitLabel = "packet",
            tierType = ProductVariantParser.TIER_TYPE_SECONDARY,
            isPrimaryBulk = false
        )

        val (afterFirstSync, linkedBox) = BarcodeVariantPrintHelper.ensureLinkedBoxBulkForPacket(
            product = product,
            currentVariants = listOf(packet),
            packetVariant = packet,
            existingProducts = listOf(product)
        )

        assertEquals(2, afterFirstSync.size)
        assertEquals(ProductVariantParser.TIER_TYPE_BULK, linkedBox.tierType)
        assertTrue(linkedBox.isPrimaryBulk)
        assertEquals(8.0, linkedBox.packQty, 1e-6)
        assertEquals(32.0, linkedBox.costPrice, 1e-6)
        assertEquals(38.0, linkedBox.unitPrice, 1e-6)
        assertTrue(linkedBox.barcode.isNotBlank())
        assertNotEquals(packet.barcode, linkedBox.barcode)
        assertTrue(BarcodeVariantPrintHelper.shouldShowBoxBulkChip(product, afterFirstSync))

        // Re-tapping packet must NOT duplicate Box/Bulk and must preserve existing Box barcode
        val (afterSecondSync, secondBox) = BarcodeVariantPrintHelper.ensureLinkedBoxBulkForPacket(
            product = product,
            currentVariants = afterFirstSync,
            packetVariant = packet,
            existingProducts = listOf(product)
        )
        assertEquals(2, afterSecondSync.size)
        assertEquals(linkedBox.barcode, secondBox.barcode)

        // Bulk print list returns only unique non-blank barcodes
        val printable = BarcodeVariantPrintHelper.collectPrintableVariants(
            afterSecondSync + secondBox.copy(name = "Duplicate Copy") + BarcodeVariant(barcode = "", name = "Blank", unitPrice = 0.0)
        )
        assertEquals(2, printable.size)
    }

    @Test
    fun `findBarcodeConflict detects collisions and generateDistinctBarcode avoids all used codes`() {
        val otherProduct = Product(
            id = "p_other",
            nameEn = "Marie Biscuit",
            barcode = "8909990001111",
            barcodeVariantsJson = """[{"barcode":"8909990002222","name":"Pack","unitPrice":20.0}]"""
        )
        val cake = sampleCakePacketProduct()
        val variants = listOf(
            BarcodeVariant(barcode = "8908801372512", name = "packet", unitPrice = 38.0),
            BarcodeVariant(barcode = "8908801372529", name = "Box (8 piece)", unitPrice = 38.0, tierType = ProductVariantParser.TIER_TYPE_BULK)
        )

        // Blank, primary barcode, peer variant barcode, and other-product barcodes all rejected
        assertNotNull(BarcodeVariantPrintHelper.findBarcodeConflict("   ", cake, variants, listOf(cake, otherProduct)))
        assertNotNull(BarcodeVariantPrintHelper.findBarcodeConflict(cake.barcode, cake, variants, listOf(cake, otherProduct)))
        assertNotNull(BarcodeVariantPrintHelper.findBarcodeConflict("8908801372529", cake, variants, listOf(cake, otherProduct), excludeVariantIndex = 0))
        assertNotNull(BarcodeVariantPrintHelper.findBarcodeConflict("8909990001111", cake, variants, listOf(cake, otherProduct)))
        assertNotNull(BarcodeVariantPrintHelper.findBarcodeConflict("8909990002222", cake, variants, listOf(cake, otherProduct)))

        // Editing index 0 with its own unchanged barcode is allowed
        assertNull(BarcodeVariantPrintHelper.findBarcodeConflict("8908801372512", cake, variants, listOf(cake, otherProduct), excludeVariantIndex = 0))

        // Generated distinct barcode does not collide with primary, variants, extraExcluded, or other products
        val generated = BarcodeVariantPrintHelper.generateDistinctBarcode(
            product = cake,
            currentVariants = variants,
            existingProducts = listOf(cake, otherProduct),
            extraExcluded = setOf("8907770003333")
        )
        assertTrue(generated.isNotBlank())
        assertNull(BarcodeVariantPrintHelper.findBarcodeConflict(generated, cake, variants, listOf(cake, otherProduct)))
    }

    @Test
    fun `POS scan resolves variants accurately, enforces pack stock, merges scans, and steps fixed packs by 1`() {
        val variantsJson = ProductVariantParser.serializeRawRecords(
            listOf(
                ProductVariantRecord(
                    barcode = "8908801372512",
                    name = "packet",
                    unitPrice = 38.0,
                    costPrice = 4.0, // intentional legacy unscaled cost -> must resolve to 32.0
                    mrp = 40.0,
                    packQty = 8.0,
                    unitLabel = "packet",
                    tierType = ProductVariantParser.TIER_TYPE_SECONDARY
                ),
                ProductVariantRecord(
                    barcode = "8908801372529",
                    name = "Box (8 piece)",
                    unitPrice = 38.0,
                    costPrice = 4.0, // intentional legacy unscaled cost -> must resolve to 32.0
                    mrp = 40.0,
                    packQty = 8.0,
                    unitLabel = "box",
                    tierType = ProductVariantParser.TIER_TYPE_BULK,
                    isPrimaryBulk = true
                ),
                ProductVariantRecord(
                    barcode = "8908801372536",
                    name = "Mini 500 gram",
                    unitPrice = 19.0,
                    costPrice = 16.0,
                    mrp = 20.0,
                    packQty = 4.0,
                    unitLabel = "gram",
                    tierType = ProductVariantParser.TIER_TYPE_VARIANT
                )
            )
        )
        val cake = sampleCakePacketProduct(variantsJson = variantsJson).copy(currentStock = 18.0)
        val catalog = listOf(cake)
        val cart = mutableListOf<CartItem>()

        // 1. Secondary packet scan deducts 8 pieces and computes scaled cost 32.0
        val packetMatch = HardwareScannerManager.findProductByBarcode(catalog, "8908801372512")
        assertNotNull(packetMatch)
        assertEquals(38.0, packetMatch!!.unitPrice, 1e-6)
        assertEquals(32.0, packetMatch.costPrice, 1e-6)

        val scan1 = BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8908801372512", false, false)
        assertTrue(scan1 is PosScanResolution.AddedToCart)
        assertEquals(8.0, PosCartLogic.toBaseMultiplier(cake, (scan1 as PosScanResolution.AddedToCart).cartItem.unitType, scan1.cartItem.variantBarcode), 1e-6)
        assertEquals(32.0, SaleCostCalculator.resolveUnitCost(cake, scan1.cartItem.unitType, scan1.cartItem.variantBarcode), 1e-6)

        // 2. Bulk box scan adds second line (8 pieces, scaled cost 32.0 -> 16/18 base pieces used)
        val scan2 = BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8908801372529", false, false)
        assertTrue(scan2 is PosScanResolution.AddedToCart)
        val bulkItem = (scan2 as PosScanResolution.AddedToCart).cartItem
        assertEquals(32.0, bulkItem.costPrice, 1e-6)
        assertEquals(8.0, PosCartLogic.toBaseMultiplier(cake, bulkItem.unitType, bulkItem.variantBarcode), 1e-6)

        // 3. Scanning custom 4-piece pack now exceeds remaining 2 pieces -> OutOfStock!
        val scan3Blocked = BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8908801372536", false, false)
        assertTrue(scan3Blocked is PosScanResolution.OutOfStock)

        // 4. Primary single retail scan still fits (16 + 1 = 17 <= 18) and repeat retail scan merges to qty 2 (18/18)
        assertTrue(BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, cake.barcode, false, false) is PosScanResolution.AddedToCart)
        assertTrue(BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, cake.barcode, false, false) is PosScanResolution.AddedToCart)
        assertEquals(2.0, cart.first { it.variantBarcode.isBlank() }.quantity, 1e-6)
        assertTrue(BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, cake.barcode, false, false) is PosScanResolution.OutOfStock)

        // 5. Fixed-pack variant stepper increments/decrements by 1 pack even if unitLabel is "gram"
        assertEquals(2.0, PosCartLogic.nextIncrementQty(1.0, "gram", isFixedPackVariant = true), 1e-6)
        assertEquals(1.0, PosCartLogic.nextDecrementQty(2.0, "gram", isFixedPackVariant = true), 1e-6)
        assertEquals(0.0, PosCartLogic.nextDecrementQty(1.0, "gram", isFixedPackVariant = true), 1e-6)
    }

    @Test
    fun `formatStickerQuantity and resolveStickerTag render accurate pack labels`() {
        val cake = sampleCakePacketProduct()
        val box = BarcodeVariant(
            barcode = "8908801372529",
            name = "Box (8 piece)",
            unitPrice = 38.0,
            packQty = 8.0,
            unitLabel = "box",
            tierType = ProductVariantParser.TIER_TYPE_BULK,
            isPrimaryBulk = true
        )
        val packet = BarcodeVariant(
            barcode = "8908801372512",
            name = "packet",
            unitPrice = 38.0,
            packQty = 8.0,
            unitLabel = "packet",
            tierType = ProductVariantParser.TIER_TYPE_SECONDARY
        )
        val halfKg = BarcodeVariant(
            barcode = "8901234000012",
            name = "500 gm",
            unitPrice = 24.0,
            packQty = 0.5,
            unitLabel = "gm",
            tierType = ProductVariantParser.TIER_TYPE_VARIANT
        )

        assertEquals("8 piece", BarcodeVariantPrintHelper.formatStickerQuantity(box, cake.unitType))
        assertEquals("8 piece", BarcodeVariantPrintHelper.formatStickerQuantity(packet, cake.unitType))
        assertEquals("500 gm", BarcodeVariantPrintHelper.formatStickerQuantity(halfKg, "kg"))

        assertEquals("BULK BOX", BarcodeVariantPrintHelper.resolveStickerTag(box, cake))
        assertEquals("PACKET", BarcodeVariantPrintHelper.resolveStickerTag(packet, cake))
        assertEquals("VARIANT", BarcodeVariantPrintHelper.resolveStickerTag(halfKg, cake))
    }
}
