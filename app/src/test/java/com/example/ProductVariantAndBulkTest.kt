package com.example

import com.example.data.model.Product
import com.example.ui.model.CartItem
import com.example.util.HardwareScannerManager
import com.example.util.OnlineCatalogPublisher
import com.example.util.PosCartLogic
import com.example.util.ProductVariantParser
import com.example.util.ProductVariantRecord
import com.example.util.SaleCostCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductVariantAndBulkTest {

    private fun buildRiceProduct(): Product {
        val variants = listOf(
            ProductVariantRecord(
                barcode = "890100000001",
                name = "250g Pouch",
                unitPrice = 32.0,
                costPrice = 0.0, // derived from costPrice * 0.25 = 20.0
                mrp = 35.0,
                packQty = 0.25,
                unitLabel = "pouch",
                tierType = ProductVariantParser.TIER_TYPE_VARIANT
            ),
            ProductVariantRecord(
                barcode = "890100000002",
                name = "Family Jar 2kg",
                unitPrice = 230.0,
                costPrice = 155.0, // explicit cost
                mrp = 250.0,
                packQty = 2.0,
                unitLabel = "jar",
                tierType = ProductVariantParser.TIER_TYPE_VARIANT
            )
        )
        val bulkTiers = listOf(
            ProductVariantRecord(
                barcode = "890200000001",
                name = "packet (0.5 kg)",
                unitPrice = 55.0,
                costPrice = 40.0,
                mrp = 60.0,
                packQty = 0.5,
                unitLabel = "packet",
                tierType = ProductVariantParser.TIER_TYPE_BULK,
                isPrimaryBulk = true
            ),
            ProductVariantRecord(
                barcode = "890200000002",
                name = "bag (5 kg)",
                unitPrice = 520.0,
                costPrice = 390.0,
                mrp = 560.0,
                packQty = 5.0,
                unitLabel = "bag",
                tierType = ProductVariantParser.TIER_TYPE_BULK,
                isPrimaryBulk = false
            )
        )
        val json = ProductVariantParser.serializeToJson(
            variants = variants,
            bulkTiers = bulkTiers,
            baseUnit = "kg",
            productCostPrice = 80.0
        )
        return Product(
            id = "prod_rice",
            nameEn = "Gobindobhog Rice",
            nameBn = "গোবিন্দভোগ চাল",
            category = "Rice",
            barcode = "8904030502584",
            unitType = "kg",
            sellingPrice = 120.0,
            costPrice = 80.0,
            mrp = 140.0,
            currentStock = 6.0,
            bulkUnitType = "packet",
            bulkQuantity = 0.5,
            bulkPrice = 55.0,
            barcodeVariantsJson = json
        )
    }

    @Test
    fun `ProductVariantParser round-trips barcode variants and multi-tier fractional bulk packs`() {
        val product = buildRiceProduct()

        val parsedVariants = ProductVariantParser.parseBarcodeVariants(product)
        assertEquals(2, parsedVariants.size)
        assertEquals("890100000001", parsedVariants[0].barcode)
        assertEquals(0.25, parsedVariants[0].packQty, 0.0001)
        assertEquals("pouch", parsedVariants[0].unitLabel)
        assertEquals(20.0, parsedVariants[0].costPrice, 0.0001)

        assertEquals("890100000002", parsedVariants[1].barcode)
        assertEquals(2.0, parsedVariants[1].packQty, 0.0001)
        assertEquals("jar", parsedVariants[1].unitLabel)
        assertEquals(155.0, parsedVariants[1].costPrice, 0.0001)

        val parsedBulkTiers = ProductVariantParser.parseBulkTiers(product)
        assertEquals(2, parsedBulkTiers.size)
        assertEquals("packet", parsedBulkTiers[0].unitLabel)
        assertEquals(0.5, parsedBulkTiers[0].packQty, 0.0001)
        assertEquals(55.0, parsedBulkTiers[0].unitPrice, 0.0001)
        assertEquals(60.0, parsedBulkTiers[0].mrp, 0.0001)
        assertEquals("890200000001", parsedBulkTiers[0].barcode)

        assertEquals("bag", parsedBulkTiers[1].unitLabel)
        assertEquals(5.0, parsedBulkTiers[1].packQty, 0.0001)
        assertEquals(520.0, parsedBulkTiers[1].unitPrice, 0.0001)
        assertEquals(560.0, parsedBulkTiers[1].mrp, 0.0001)
        assertEquals("890200000002", parsedBulkTiers[1].barcode)
    }

    @Test
    fun `PosCartLogic resolves fractional bulk pack extra bulk tier and variant stock multipliers`() {
        val product = buildRiceProduct()

        val selectable = PosCartLogic.getSelectableUnits(product)
        assertTrue(selectable.contains("kg"))
        assertTrue(selectable.contains("packet"))
        assertTrue(selectable.contains("bag"))

        // Fractional primary bulk tier: 0.5 kg packet = ₹55
        assertEquals(0.5, PosCartLogic.toBaseMultiplier(product, "packet"), 0.0001)
        assertEquals(55.0, PosCartLogic.resolveRetailUnitPrice(product, "packet"), 0.0001)

        // Extra bulk tier: 5 kg bag = ₹520
        assertEquals(5.0, PosCartLogic.toBaseMultiplier(product, "bag"), 0.0001)
        assertEquals(520.0, PosCartLogic.resolveRetailUnitPrice(product, "bag"), 0.0001)

        // Barcode variant multiplier via variantBarcode and via unit name
        assertEquals(0.25, PosCartLogic.toBaseMultiplier(product, "250g Pouch", "890100000001"), 0.0001)
        assertEquals(2.0, PosCartLogic.toBaseMultiplier(product, "Family Jar 2kg", "890100000002"), 0.0001)

        // Insufficient stock check uses variant packQty multiplier (4 * 2.0 kg = 8.0 kg > 6.0 kg available)
        val cart = mutableListOf<CartItem>()
        PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = product,
            unitType = "Family Jar 2kg",
            quantity = 4.0,
            variantUnitPrice = 230.0,
            costPriceOverride = 155.0,
            mrpOverride = 250.0,
            variantBarcode = "890100000002"
        )
        val shortages = PosCartLogic.findInsufficientStockLines(cart, mapOf(product.id to product))
        assertEquals(1, shortages.size)
        assertEquals("8 kg", shortages[0].neededText)
        assertEquals("6 kg", shortages[0].availableText)
    }

    @Test
    fun `SaleCostCalculator resolves variant derived cost explicit cost and bulk tier costs`() {
        val product = buildRiceProduct()

        // Derived variant cost: 80.0 * 0.25 = 20.0
        assertEquals(20.0, SaleCostCalculator.resolveUnitCost(product, "250g Pouch", "890100000001"), 0.0001)
        // Explicit variant cost: 155.0
        assertEquals(155.0, SaleCostCalculator.resolveUnitCost(product, "Family Jar 2kg", "890100000002"), 0.0001)
        // Primary fractional bulk tier cost: 40.0
        assertEquals(40.0, SaleCostCalculator.resolveUnitCost(product, "packet", "890200000001"), 0.0001)
        // Extra bulk tier cost: 390.0
        assertEquals(390.0, SaleCostCalculator.resolveUnitCost(product, "bag", "890200000002"), 0.0001)
    }

    @Test
    fun `HardwareScannerManager resolves both barcode variants and bulk tier barcodes`() {
        val product = buildRiceProduct()
        val products = listOf(product)

        val variantMatch = HardwareScannerManager.findProductByBarcode(products, "890100000001")
        assertNotNull(variantMatch)
        assertEquals("250g Pouch", variantMatch!!.unitType)
        assertEquals(32.0, variantMatch.unitPrice, 0.0001)
        assertEquals(20.0, variantMatch.costPrice, 0.0001)
        assertEquals(35.0, variantMatch.mrp, 0.0001)

        val bulkMatch = HardwareScannerManager.findProductByBarcode(products, "890200000002")
        assertNotNull(bulkMatch)
        assertEquals("bag", bulkMatch!!.unitType)
        assertEquals(520.0, bulkMatch.unitPrice, 0.0001)
        assertEquals(390.0, bulkMatch.costPrice, 0.0001)
        assertEquals(560.0, bulkMatch.mrp, 0.0001)
    }

    @Test
    fun `OnlineCatalogPublisher exports primary and extra bulk packs without leaking barcodes or private variants`() {
        val product = buildRiceProduct()
        val packs = OnlineCatalogPublisher.extractPacks(product)

        assertEquals(2, packs.size)
        assertEquals("packet", packs[0]["unit"])
        assertEquals(0.5, packs[0]["qty"] as Double, 0.0001)
        assertEquals(55.0, packs[0]["price"] as Double, 0.0001)

        assertEquals("bag", packs[1]["unit"])
        assertEquals(5.0, packs[1]["qty"] as Double, 0.0001)
        assertEquals(520.0, packs[1]["price"] as Double, 0.0001)

        // Ensure zero barcode leakage in public storefront packs
        packs.forEach { pack ->
            assertFalse(pack.containsKey("barcode"))
            assertFalse(pack.values.any { it.toString().contains("890") })
        }
    }

    @Test
    fun `secondary packaging barcode round-trips excluded from variants and bulk tiers`() {
        val secRecord = ProductVariantRecord(
            barcode = "8903000000099",
            name = "packet",
            unitPrice = 95.0,
            costPrice = 0.0,
            mrp = 0.0,
            packQty = 10.0,
            unitLabel = "packet",
            tierType = ProductVariantParser.TIER_TYPE_SECONDARY
        )
        val variantRecord = ProductVariantRecord(
            barcode = "8903000000011",
            name = "Single Jar",
            unitPrice = 12.0,
            costPrice = 8.0,
            mrp = 15.0,
            packQty = 1.0,
            unitLabel = "jar",
            tierType = ProductVariantParser.TIER_TYPE_VARIANT
        )
        val bulkRecord = ProductVariantRecord(
            barcode = "8903000000022",
            name = "carton",
            unitPrice = 900.0,
            costPrice = 0.0,
            mrp = 950.0,
            packQty = 100.0,
            unitLabel = "carton",
            tierType = ProductVariantParser.TIER_TYPE_BULK,
            isPrimaryBulk = true
        )
        val json = ProductVariantParser.serializeToJson(
            variants = listOf(variantRecord),
            bulkTiers = listOf(bulkRecord),
            baseUnit = "piece",
            productCostPrice = 7.0,
            secondaryTier = secRecord
        )
        val product = Product(
            id = "prod_biscuit",
            nameEn = "Biscuit",
            unitType = "piece",
            sellingPrice = 10.0,
            costPrice = 7.0,
            mrp = 11.0,
            currentStock = 25.0,
            secondaryUnitType = "packet",
            secondaryUnitRatio = 10.0,
            piecesPerBox = 0,
            boxPrice = 95.0,
            bulkUnitType = "carton",
            bulkQuantity = 100.0,
            bulkPrice = 900.0,
            barcode = "8903000000001",
            barcodeVariantsJson = json
        )

        assertEquals("8903000000099", ProductVariantParser.parseSecondaryBarcode(product))
        val parsedSec = ProductVariantParser.parseSecondaryPackagingRecord(product)
        assertNotNull(parsedSec)
        assertTrue(parsedSec!!.isSecondaryTier)
        assertEquals(95.0, ProductVariantParser.resolveSecondaryPackPrice(product, parsedSec.unitPrice), 0.0001)

        // Excluded from generic barcode variants and bulk tiers
        val variants = ProductVariantParser.parseBarcodeVariants(product)
        assertEquals(1, variants.size)
        assertEquals("8903000000011", variants[0].barcode)

        val bulkTiers = ProductVariantParser.parseBulkTiers(product)
        assertEquals(1, bulkTiers.size)
        assertEquals("8903000000022", bulkTiers[0].barcode)
    }

    @Test
    fun `scanning secondary packaging barcode matches live pack price ratio and deducts pack stock in POS cart`() {
        val secRecord = ProductVariantRecord(
            barcode = "8903000000099",
            name = "packet",
            unitPrice = 90.0, // stale record price — live product.boxPrice (95) should win
            costPrice = 0.0,
            mrp = 0.0,
            packQty = 8.0, // stale record ratio — live product.secondaryUnitRatio (10) should win
            unitLabel = "packet",
            tierType = ProductVariantParser.TIER_TYPE_SECONDARY
        )
        val json = ProductVariantParser.serializeToJson(
            variants = emptyList(),
            bulkTiers = emptyList(),
            baseUnit = "piece",
            productCostPrice = 7.0,
            secondaryTier = secRecord
        )
        val product = Product(
            id = "prod_biscuit",
            nameEn = "Biscuit",
            unitType = "piece",
            sellingPrice = 10.0,
            costPrice = 7.0,
            mrp = 11.0,
            currentStock = 25.0,
            secondaryUnitType = "packet",
            secondaryUnitRatio = 10.0,
            piecesPerBox = 0,
            boxPrice = 95.0,
            barcode = "8903000000001",
            barcodeVariantsJson = json
        )

        val match = HardwareScannerManager.findProductByBarcode(listOf(product), "8903000000099")
        assertNotNull(match)
        assertEquals("packet", match!!.unitType)
        assertEquals(95.0, match.unitPrice, 0.0001)
        assertEquals(70.0, match.costPrice, 0.0001)
        assertEquals(110.0, match.mrp, 0.0001)
        assertEquals("8903000000099", match.variantBarcode)

        // Add once, then scan again to confirm merge & stock deduction
        val cart = mutableListOf<CartItem>()
        PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = product,
            unitType = match.unitType,
            quantity = 1.0,
            variantUnitPrice = match.unitPrice,
            costPriceOverride = match.costPrice,
            mrpOverride = match.mrp,
            variantBarcode = match.variantBarcode
        )
        assertEquals(1, cart.size)
        assertEquals(95.0, cart[0].subtotal, 0.0001)
        assertEquals(10.0, PosCartLogic.toBaseMultiplier(product, match.unitType, match.variantBarcode), 0.0001)

        PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = product,
            unitType = match.unitType,
            quantity = 1.0,
            variantUnitPrice = match.unitPrice,
            costPriceOverride = match.costPrice,
            mrpOverride = match.mrp,
            variantBarcode = match.variantBarcode
        )
        assertEquals(1, cart.size)
        assertEquals(2.0, cart[0].quantity, 0.0001)
        assertEquals(190.0, cart[0].subtotal, 0.0001)

        // Verify PurchaseBillHelper pre-fills pack quantity override
        val draft = com.example.util.PurchaseBillHelper.applySelectedProductToDraft(
            draft = com.example.util.SupplierPurchaseBillDraftState(),
            product = product,
            initialQtyOverride = 10.0
        )
        assertEquals("10", draft.itemQtyInput)
    }
}
