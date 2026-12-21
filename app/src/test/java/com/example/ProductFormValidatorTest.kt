package com.example

import com.example.data.model.Product
import com.example.util.ExpiryUrgency
import com.example.util.FormSectionTarget
import com.example.util.ProductFormErrorField
import com.example.util.ProductFormValidator
import com.example.util.VariantInputSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ProductFormValidatorTest {

    @Test
    fun `calculatePricingMetrics computes profit margin and below-cost alert`() {
        val healthy = ProductFormValidator.calculatePricingMetrics(
            sellingPrice = 100.0,
            costPrice = 75.0,
            mrp = 120.0
        )
        assertEquals(25.0, healthy.profitAmount, 0.001)
        assertEquals(25.0, healthy.marginPercent, 0.001)
        assertEquals(16.666, healthy.discountFromMrpPercent, 0.01)
        assertFalse(healthy.isSellingBelowCost)
        assertFalse(healthy.isSellingAboveMrp)

        val loss = ProductFormValidator.calculatePricingMetrics(
            sellingPrice = 90.0,
            costPrice = 100.0,
            mrp = 85.0
        )
        assertEquals(-10.0, loss.profitAmount, 0.001)
        assertTrue(loss.isSellingBelowCost)
        assertTrue(loss.isSellingAboveMrp)
    }

    @Test
    fun `calculateTierRates computes box per-piece and bulk per-unit rates`() {
        val rates = ProductFormValidator.calculateTierRates(
            sellingPrice = 10.0,
            costPrice = 7.0,
            piecesPerBox = 12,
            boxPrice = 108.0,
            bulkQuantity = 20.0,
            bulkPrice = 170.0,
            wholesalePrice = 8.5
        )
        assertEquals(9.0, rates.boxPerPieceRate!!, 0.001)
        assertEquals(10.0, rates.boxDiscountVsRetailPercent!!, 0.001)
        assertEquals(8.5, rates.bulkPerUnitRate!!, 0.001)
        assertEquals(15.0, rates.bulkDiscountVsRetailPercent!!, 0.001)
        assertEquals(15.0, rates.wholesaleDiscountVsRetailPercent!!, 0.001)
        assertEquals(1.5, rates.wholesaleProfitPerUnit!!, 0.001)
    }

    @Test
    fun `findBarcodeConflicts catches catalog duplicates variant duplicates and self-matches`() {
        val existing = listOf(
            Product(
                id = "p1",
                nameEn = "Amul Milk",
                barcode = "8901234567890",
                barcodeVariantsJson = """[{"barcode":"8901111111111","name":"1L Pack","unitPrice":60.0}]"""
            ),
            Product(
                id = "p2",
                nameEn = "Maggi",
                barcode = "8909999999999"
            )
        )

        // Editing p2 with its own barcode is allowed, while matching p1's variant barcode is flagged
        val conflicts = ProductFormValidator.findBarcodeConflicts(
            mainBarcode = "8901111111111",
            variantBarcodes = listOf("8909999999999", "8902222222222", "8902222222222"),
            existingProducts = existing,
            editingProductId = "p2",
            isBengali = false
        )
        assertNotNull(conflicts.mainConflictMessage)
        assertTrue(conflicts.mainConflictMessage!!.contains("Amul Milk"))
        // Variant 0 matches p2's own main barcode -> allowed because p2 is editingProductId, wait mainBarcode was changed to 8901111111111
        assertNull(conflicts.variantConflictMessages[0])
        assertNotNull(conflicts.variantConflictMessages[1])
        assertNotNull(conflicts.variantConflictMessages[2])
    }

    @Test
    fun `generateUniqueBarcode returns valid 13-digit EAN avoiding collisions`() {
        val existing = listOf(
            Product(id = "p1", nameEn = "Item", barcode = "8901234567893")
        )
        val generated = ProductFormValidator.generateUniqueBarcode(
            existingProducts = existing,
            extraExcluded = setOf("8901234567893")
        )
        assertEquals(13, generated.length)
        assertTrue(generated.all { it.isDigit() })
        assertTrue(generated.startsWith("890"))
        val expectedCheck = ProductFormValidator.computeEan13CheckDigit(generated.substring(0, 12))
        assertEquals(expectedCheck, generated.last() - '0')
    }

    @Test
    fun `validateProductForm directs More Details errors to MORE_DETAILS section`() {
        val result = ProductFormValidator.validateProductForm(
            nameEn = "Tea Pack",
            nameBn = "",
            sellingPriceText = "50",
            costPriceText = "40",
            mrpText = "55",
            currentStockText = "10",
            lowStockThresholdText = "2",
            expiryDateText = "2027-06-30",
            secondaryUnitRatioText = "10",
            wholesaleMinQtyText = "5",
            wholesalePriceText = "45",
            piecesPerBoxText = "12",
            boxPriceText = "540",
            boxMrpText = "600",
            bulkQuantityText = "24",
            bulkPriceText = "1000",
            isOnlineVisible = true,
            onlineMinOrderQtyText = "10",
            onlineMaxOrderQtyText = "5",
            mainBarcode = "8900000000017",
            variants = emptyList<VariantInputSnapshot>(),
            existingProducts = emptyList(),
            editingProductId = null,
            isBengali = false
        )
        assertFalse(result.isValid)
        assertEquals(FormSectionTarget.MORE_DETAILS, result.targetSection)
    }

    @Test
    fun `utcPickerMillisToIsoDate and expiryStringToUtcPickerMillis roundtrip accurately`() {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2027, Calendar.NOVEMBER, 15, 0, 0, 0)
        }
        val iso = ProductFormValidator.utcPickerMillisToIsoDate(utcCal.timeInMillis)
        assertEquals("2027-11-15", iso)
        val backMillis = ProductFormValidator.expiryStringToUtcPickerMillis(iso)
        assertNotNull(backMillis)
        assertEquals("2027-11-15", ProductFormValidator.utcPickerMillisToIsoDate(backMillis!!))
    }

    @Test
    fun `pluralizeUnit handles countable units and invariant abbreviations`() {
        assertEquals("bottles", ProductFormValidator.pluralizeUnit("bottle"))
        assertEquals("bottle", ProductFormValidator.pluralizeUnit("bottle", 1.0))
        assertEquals("pieces", ProductFormValidator.pluralizeUnit("piece"))
        assertEquals("boxes", ProductFormValidator.pluralizeUnit("box"))
        assertEquals("packets", ProductFormValidator.pluralizeUnit("packet"))
        assertEquals("kg", ProductFormValidator.pluralizeUnit("kg"))
        assertEquals("gm", ProductFormValidator.pluralizeUnit("gm"))
        assertEquals("ml", ProductFormValidator.pluralizeUnit("ml"))
        assertEquals("pcs", ProductFormValidator.pluralizeUnit("pcs"))
    }

    @Test
    fun `calculateTierRates computes secondary pack per-unit rate and flags rate higher than single unit`() {
        val cheaperPack = ProductFormValidator.calculateTierRates(
            sellingPrice = 10.0,
            costPrice = 8.0,
            piecesPerBox = 0,
            boxPrice = 0.0,
            bulkQuantity = 0.0,
            bulkPrice = 0.0,
            wholesalePrice = 0.0,
            secondaryUnitRatio = 10.0,
            secondaryPackPrice = 95.0
        )
        assertEquals(9.5, cheaperPack.secondaryPerUnitRate!!, 0.001)
        assertEquals(5.0, cheaperPack.secondaryDiscountVsRetailPercent!!, 0.001)
        assertFalse(cheaperPack.isSecondaryPackRateHigherThanRetail)

        val pricierPack = ProductFormValidator.calculateTierRates(
            sellingPrice = 10.0,
            costPrice = 8.0,
            piecesPerBox = 0,
            boxPrice = 0.0,
            bulkQuantity = 0.0,
            bulkPrice = 0.0,
            wholesalePrice = 0.0,
            secondaryUnitRatio = 10.0,
            secondaryPackPrice = 110.0
        )
        assertEquals(11.0, pricierPack.secondaryPerUnitRate!!, 0.001)
        assertNull(pricierPack.secondaryDiscountVsRetailPercent)
        assertTrue(pricierPack.isSecondaryPackRateHigherThanRetail)
    }

    @Test
    fun `secondary pack price maps cleanly to Product boxPrice without changing schema`() {
        val goldFlake = Product(
            id = "gf",
            nameEn = "Gold Flake",
            unitType = "piece",
            sellingPrice = 10.0,
            secondaryUnitType = "packet",
            secondaryUnitRatio = 10.0,
            piecesPerBox = 0,
            boxPrice = 95.0,
            boxMrp = 0.0
        )
        val (secPrice, boxPrice) = ProductFormValidator.resolveInitialSecondaryAndBoxPrices(goldFlake)
        assertEquals("95", secPrice)
        assertEquals("", boxPrice)
        assertEquals(95.0, ProductFormValidator.resolveSavedBoxPrice(0.0, 0, 95.0), 0.001)

        val boxItem = Product(
            id = "bx",
            nameEn = "Soap Case",
            unitType = "piece",
            sellingPrice = 30.0,
            piecesPerBox = 12,
            boxPrice = 330.0,
            boxMrp = 360.0
        )
        val (secPrice2, boxPrice2) = ProductFormValidator.resolveInitialSecondaryAndBoxPrices(boxItem)
        assertEquals("", secPrice2)
        assertEquals("330", boxPrice2)
        assertEquals(330.0, ProductFormValidator.resolveSavedBoxPrice(330.0, 12, 0.0), 0.001)
    }

    @Test
    fun `collapsed section summary formatters output concise one-line summaries`() {
        assertEquals(
            "packet = 10 pieces, ₹95",
            ProductFormValidator.formatSecondarySummary("packet", "10", "95", "piece", false)
        )
        assertEquals(
            "Not configured",
            ProductFormValidator.formatSecondarySummary("", "", "", "piece", false)
        )
        assertEquals(
            "₹138/bottle",
            ProductFormValidator.formatWholesaleSummary("10", "138", "bottle", false)
        )
        assertEquals(
            "box = 12 pieces, ₹108 (₹9.00/piece)",
            ProductFormValidator.formatBoxSummary("12", "108", "120", "piece", false)
        )
        assertEquals(
            "carton = 24 bottles, ₹2400",
            ProductFormValidator.formatBulkSummary("carton", "24", "2400", "bottle", false)
        )
        assertEquals(
            "Hidden (OFF)",
            ProductFormValidator.formatOnlineSummary(false, "1", "50", "piece", false)
        )
        assertEquals(
            "Visible • Order 1–12 bottles",
            ProductFormValidator.formatOnlineSummary(true, "1", "12", "bottle", false)
        )
        assertEquals(
            "1 variant: Masala 50g",
            ProductFormValidator.formatVariantsSummary(listOf("Masala 50g"), false)
        )
    }

    @Test
    fun `validateMoreDetailsFields enforces wholesale price less than selling without requiring min qty`() {
        val invalid = ProductFormValidator.validateMoreDetailsFields(
            unitType = "bottle",
            sellingPrice = 100.0,
            currentStock = 20.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "1",
            wholesalePriceText = "100",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "20",
            variants = emptyList()
        )
        assertTrue(invalid.hasWholesaleError)
        assertNull(invalid.wholesaleMinQtyError)
        assertNotNull(invalid.wholesalePriceError)

        // Min Qty = 1 or blank with valid Wholesale Price < Selling Price is completely valid
        val validWithLegacyMinQty1 = ProductFormValidator.validateMoreDetailsFields(
            unitType = "kg",
            sellingPrice = 250.0,
            currentStock = 20.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "1",
            wholesalePriceText = "240",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "Tin",
            bulkQuantityText = "15",
            bulkPriceText = "2480",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "20",
            variants = emptyList()
        )
        assertFalse(validWithLegacyMinQty1.hasAnyError)
    }

    @Test
    fun `validateMoreDetailsFields enforces min qty 2 for secondary and box positive bulk qty and box MRP at least box price`() {
        val invalid = ProductFormValidator.validateMoreDetailsFields(
            unitType = "piece",
            sellingPrice = 10.0,
            currentStock = 50.0,
            secondaryUnitType = "packet",
            secondaryUnitRatioText = "1",
            secondaryPackPriceText = "9",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "1",
            boxPriceText = "100",
            boxMrpText = "90",
            bulkUnitType = "carton",
            bulkQuantityText = "0",
            bulkPriceText = "500",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "50",
            variants = emptyList()
        )
        assertNotNull(invalid.secondaryRatioError)
        assertNotNull(invalid.piecesPerBoxError)
        assertNotNull(invalid.boxMrpError)
        assertNotNull(invalid.bulkQtyError)
        assertTrue(invalid.hasAnyError)
    }

    @Test
    fun `validateMoreDetailsFields allows fractional bulk qty like 0_5 kg packet and multiple bulk tiers`() {
        val valid = ProductFormValidator.validateMoreDetailsFields(
            unitType = "kg",
            sellingPrice = 120.0,
            currentStock = 50.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "packet",
            bulkQuantityText = "0.5",
            bulkPriceText = "55",
            bulkMrpText = "60",
            bulkBarcodeText = "8901234567890",
            extraBulkTiers = listOf(
                com.example.util.BulkTierInputSnapshot(
                    unitType = "bag",
                    quantityText = "5",
                    priceText = "520",
                    mrpText = "560",
                    barcode = "8901234567891"
                )
            ),
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "50",
            variants = listOf(
                VariantInputSnapshot(
                    barcode = "8901234567892",
                    name = "250g Pouch",
                    sellingPriceText = "32",
                    costPriceText = "24",
                    mrpText = "35",
                    packQtyText = "0.25",
                    unitLabel = "pouch"
                )
            )
        )
        assertFalse(valid.hasAnyError)
        assertNull(valid.bulkQtyError)
        assertNull(valid.bulkMrpError)
    }

    @Test
    fun `validateMoreDetailsFields flags bulk MRP below bulk price and invalid variant packQty`() {
        val invalid = ProductFormValidator.validateMoreDetailsFields(
            unitType = "kg",
            sellingPrice = 120.0,
            currentStock = 50.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "packet",
            bulkQuantityText = "0.5",
            bulkPriceText = "55",
            bulkMrpText = "50",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "50",
            variants = listOf(
                VariantInputSnapshot(
                    barcode = "8901112223334",
                    name = "Bad Variant",
                    sellingPriceText = "30",
                    costPriceText = "",
                    mrpText = "",
                    packQtyText = "0",
                    unitLabel = "pouch"
                )
            )
        )
        assertNotNull(invalid.bulkMrpError)
        assertNotNull(invalid.variantPackQtyErrors[0])
        assertTrue(invalid.hasAnyError)
    }

    @Test
    fun `validateMoreDetailsFields requires companion fields when any field in a tier is filled`() {
        val partial = ProductFormValidator.validateMoreDetailsFields(
            unitType = "piece",
            sellingPrice = 20.0,
            currentStock = 30.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "95",
            wholesaleMinQtyText = "5",
            wholesalePriceText = "",
            piecesPerBoxText = "12",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "",
            bulkQuantityText = "",
            bulkPriceText = "1000",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "30",
            variants = emptyList()
        )
        assertNotNull(partial.secondaryUnitError)
        assertNotNull(partial.secondaryRatioError)
        assertNull(partial.wholesalePriceError)
        assertNotNull(partial.boxPriceError)
        assertNotNull(partial.bulkUnitError)
        assertNotNull(partial.bulkQtyError)
    }

    @Test
    fun `validateMoreDetailsFields rejects duplicate unit names across packaging sections`() {
        val dupPrimarySecondary = ProductFormValidator.validateMoreDetailsFields(
            unitType = "packet",
            sellingPrice = 14.0,
            currentStock = 40.0,
            secondaryUnitType = "Packet",
            secondaryUnitRatioText = "4",
            secondaryPackPriceText = "52",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "packet",
            bulkQuantityText = "24",
            bulkPriceText = "300",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "40",
            variants = emptyList()
        )
        assertNotNull(dupPrimarySecondary.secondaryUnitError)
        assertNotNull(dupPrimarySecondary.bulkUnitError)

        val dupBox = ProductFormValidator.validateMoreDetailsFields(
            unitType = "piece",
            sellingPrice = 10.0,
            currentStock = 40.0,
            secondaryUnitType = "box",
            secondaryUnitRatioText = "10",
            secondaryPackPriceText = "95",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "12",
            boxPriceText = "110",
            boxMrpText = "120",
            bulkUnitType = "Box",
            bulkQuantityText = "24",
            bulkPriceText = "200",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "40",
            variants = emptyList()
        )
        assertNotNull(dupBox.secondaryUnitError)
        assertNotNull(dupBox.bulkUnitError)
    }

    @Test
    fun `clampOnlineMaxOrderQty clamps values exceeding current stock`() {
        val clamped = ProductFormValidator.clampOnlineMaxOrderQty("50", currentStock = 12.0)
        assertTrue(clamped.wasClamped)
        assertEquals("12", clamped.clampedText)
        assertEquals(12.0, clamped.clampedValue, 0.001)

        val withinStock = ProductFormValidator.clampOnlineMaxOrderQty("8", currentStock = 12.0)
        assertFalse(withinStock.wasClamped)
        assertEquals("8", withinStock.clampedText)
        assertEquals(8.0, withinStock.clampedValue, 0.001)

        val zeroStock = ProductFormValidator.clampOnlineMaxOrderQty("5", currentStock = 0.0)
        assertTrue(zeroStock.wasClamped)
        assertEquals("0", zeroStock.clampedText)
        assertEquals(0.0, zeroStock.clampedValue, 0.001)
    }

    @Test
    fun `validateMoreDetailsFields rejects online max order exceeding stock and min exceeding max`() {
        val exceedsStock = ProductFormValidator.validateMoreDetailsFields(
            unitType = "bottle",
            sellingPrice = 20.0,
            currentStock = 8.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = true,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "12",
            variants = emptyList()
        )
        assertTrue(exceedsStock.hasOnlineError)
        assertNotNull(exceedsStock.onlineMaxOrderError)

        val minGreaterThanMax = ProductFormValidator.validateMoreDetailsFields(
            unitType = "bottle",
            sellingPrice = 20.0,
            currentStock = 8.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = true,
            onlineMinOrderQtyText = "10",
            onlineMaxOrderQtyText = "8",
            variants = emptyList()
        )
        assertTrue(minGreaterThanMax.hasOnlineError)
        assertNotNull(minGreaterThanMax.onlineMinOrderError)

        // When online store is OFF, online limits do not block save
        val hiddenOnline = ProductFormValidator.validateMoreDetailsFields(
            unitType = "bottle",
            sellingPrice = 20.0,
            currentStock = 0.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "50",
            variants = emptyList()
        )
        assertFalse(hiddenOnline.hasOnlineError)
        assertFalse(hiddenOnline.hasAnyError)
    }

    @Test
    fun `validateProductForm blocks save on invalid More Details tiers and passes when all tiers are valid`() {
        val blocked = ProductFormValidator.validateProductForm(
            nameEn = "Gold Flake",
            nameBn = "",
            sellingPriceText = "10",
            costPriceText = "8",
            mrpText = "10",
            currentStockText = "60",
            lowStockThresholdText = "5",
            expiryDateText = "",
            secondaryUnitRatioText = "10",
            wholesaleMinQtyText = "10",
            wholesalePriceText = "10", // invalid: must be < sellingPrice (10)
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "50",
            mainBarcode = "",
            variants = emptyList(),
            existingProducts = emptyList(),
            editingProductId = null,
            isBengali = false,
            unitType = "piece",
            secondaryUnitType = "packet",
            secondaryPackPriceText = "95",
            bulkUnitType = ""
        )
        assertFalse(blocked.isValid)
        assertEquals(FormSectionTarget.MORE_DETAILS, blocked.targetSection)
        assertNotNull(blocked.moreDetailsErrors.wholesalePriceError)

        val valid = ProductFormValidator.validateProductForm(
            nameEn = "Gold Flake",
            nameBn = "",
            sellingPriceText = "10",
            costPriceText = "8",
            mrpText = "10",
            currentStockText = "60",
            lowStockThresholdText = "5",
            expiryDateText = "",
            secondaryUnitRatioText = "10",
            wholesaleMinQtyText = "10",
            wholesalePriceText = "9",
            piecesPerBoxText = "12",
            boxPriceText = "110",
            boxMrpText = "120",
            bulkQuantityText = "24",
            bulkPriceText = "210",
            isOnlineVisible = true,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "60",
            mainBarcode = "",
            variants = listOf(
                VariantInputSnapshot(
                    name = "Kings",
                    barcode = "8900000000024",
                    sellingPriceText = "15",
                    costPriceText = "12",
                    mrpText = "15"
                )
            ),
            existingProducts = emptyList(),
            editingProductId = null,
            isBengali = false,
            unitType = "piece",
            secondaryUnitType = "packet",
            secondaryPackPriceText = "95",
            bulkUnitType = "carton"
        )
        assertTrue(valid.isValid)
        assertFalse(valid.moreDetailsErrors.hasAnyError)
    }

    @Test
    fun `validateMoreDetailsFields rejects box tier when primary unit is already box`() {
        val conflict = ProductFormValidator.validateMoreDetailsFields(
            unitType = "box",
            sellingPrice = 100.0,
            currentStock = 20.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "12",
            boxPriceText = "1100",
            boxMrpText = "1200",
            bulkUnitType = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "20",
            variants = emptyList()
        )
        assertTrue(conflict.hasBoxError)
        assertNotNull(conflict.boxUnitConflictError)
    }

    @Test
    fun `packaging chip options include packet pouch jar bottle in Bulk and exclude box`() {
        val secondary = ProductFormValidator.SECONDARY_UNIT_OPTIONS.map { it.lowercase() }.toSet()
        val bulk = ProductFormValidator.BULK_UNIT_OPTIONS.map { it.lowercase() }.toSet()
        assertTrue(bulk.contains("packet"))
        assertTrue(bulk.contains("pouch"))
        assertTrue(bulk.contains("jar"))
        assertTrue(bulk.contains("bottle"))
        assertFalse(secondary.contains("box"))
        assertFalse(bulk.contains("box"))
    }

    @Test
    fun `calculatePricingMetrics computes customerSavingsAmount and flags both below-cost and above-MRP`() {
        val discounted = ProductFormValidator.calculatePricingMetrics(
            sellingPrice = 90.0,
            costPrice = 70.0,
            mrp = 100.0
        )
        assertEquals(20.0, discounted.profitAmount, 0.001)
        assertEquals(10.0, discounted.customerSavingsAmount, 0.001)
        assertEquals(10.0, discounted.discountFromMrpPercent, 0.001)
        assertFalse(discounted.isSellingBelowCost)
        assertFalse(discounted.isSellingAboveMrp)

        val aboveMrp = ProductFormValidator.calculatePricingMetrics(
            sellingPrice = 105.0,
            costPrice = 110.0,
            mrp = 100.0
        )
        assertEquals(0.0, aboveMrp.customerSavingsAmount, 0.001)
        assertTrue(aboveMrp.isSellingBelowCost)
        assertTrue(aboveMrp.isSellingAboveMrp)
    }

    @Test
    fun `calculateTierRates flags box and bulk rates higher than single-unit selling price`() {
        val pricierTiers = ProductFormValidator.calculateTierRates(
            sellingPrice = 10.0,
            costPrice = 8.0,
            piecesPerBox = 12,
            boxPrice = 132.0, // 11.0 per piece > 10.0
            bulkQuantity = 20.0,
            bulkPrice = 220.0, // 11.0 per piece > 10.0
            wholesalePrice = 9.0
        )
        assertEquals(11.0, pricierTiers.boxPerPieceRate!!, 0.001)
        assertTrue(pricierTiers.isBoxRateHigherThanRetail)
        assertEquals(11.0, pricierTiers.bulkPerUnitRate!!, 0.001)
        assertTrue(pricierTiers.isBulkRateHigherThanRetail)

        val cheaperTiers = ProductFormValidator.calculateTierRates(
            sellingPrice = 10.0,
            costPrice = 8.0,
            piecesPerBox = 12,
            boxPrice = 108.0, // 9.0 per piece
            bulkQuantity = 20.0,
            bulkPrice = 170.0, // 8.5 per piece
            wholesalePrice = 9.0
        )
        assertFalse(cheaperTiers.isBoxRateHigherThanRetail)
        assertFalse(cheaperTiers.isBulkRateHigherThanRetail)
    }

    @Test
    fun `formatExpiryCountdown formats days remaining today and expired dates`() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = baseCal.timeInMillis

        val in10Days = ProductFormValidator.formatExpiryCountdown("2026-11-20", isBn = false, nowMillis = now)
        assertNotNull(in10Days)
        assertEquals("Expires in 10 days", in10Days!!.text)
        assertEquals(ExpiryUrgency.EXPIRING_SOON, in10Days.urgency)

        val in1Day = ProductFormValidator.formatExpiryCountdown("2026-11-11", isBn = false, nowMillis = now)
        assertEquals("Expires in 1 day", in1Day!!.text)

        val today = ProductFormValidator.formatExpiryCountdown("2026-11-10", isBn = false, nowMillis = now)
        assertEquals("Expires today", today!!.text)

        val expired = ProductFormValidator.formatExpiryCountdown("2026-11-07", isBn = false, nowMillis = now)
        assertEquals("Expired 3 days ago", expired!!.text)
        assertEquals(ExpiryUrgency.EXPIRED, expired.urgency)

        assertNull(ProductFormValidator.formatExpiryCountdown("", isBn = false, nowMillis = now))
        assertNull(ProductFormValidator.formatExpiryCountdown("invalid-date", isBn = false, nowMillis = now))
    }

    @Test
    fun `validateProductForm identifies exact firstErrorField for scroll-to-first-error`() {
        val missingName = ProductFormValidator.validateProductForm(
            nameEn = "",
            nameBn = "",
            sellingPriceText = "50",
            costPriceText = "40",
            mrpText = "55",
            currentStockText = "10",
            lowStockThresholdText = "5",
            expiryDateText = "",
            secondaryUnitRatioText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "50",
            mainBarcode = "",
            variants = emptyList(),
            existingProducts = emptyList(),
            editingProductId = null,
            isBengali = false
        )
        assertFalse(missingName.isValid)
        assertEquals(ProductFormErrorField.NAME_EN, missingName.firstErrorField)
        assertNotNull(missingName.quickAddErrors.nameEnError)

        val invalidBox = ProductFormValidator.validateProductForm(
            nameEn = "Soap",
            nameBn = "",
            sellingPriceText = "30",
            costPriceText = "22",
            mrpText = "35",
            currentStockText = "50",
            lowStockThresholdText = "5",
            expiryDateText = "",
            secondaryUnitRatioText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "12",
            boxPriceText = "300",
            boxMrpText = "250", // invalid: boxMrp < boxPrice
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = false,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "50",
            mainBarcode = "",
            variants = emptyList(),
            existingProducts = emptyList(),
            editingProductId = null,
            isBengali = false
        )
        assertFalse(invalidBox.isValid)
        assertEquals(FormSectionTarget.MORE_DETAILS, invalidBox.targetSection)
        assertEquals(ProductFormErrorField.MORE_BOX, invalidBox.firstErrorField)
    }

    @Test
    fun `resolveInitialOnlineMaxOrder matches stock for new products and preserves lower custom caps`() {
        val newProduct = ProductFormValidator.resolveInitialOnlineMaxOrder(initialProduct = null, isEditMode = false)
        assertEquals("0", newProduct.maxOrderText)
        assertTrue(newProduct.isAutoSynced)
        assertFalse(newProduct.wasClamped)

        val legacyHighCap = Product(id = "p1", nameEn = "Rice", currentStock = 25.0, onlineMaxOrderQty = 50.0)
        val resolvedHigh = ProductFormValidator.resolveInitialOnlineMaxOrder(legacyHighCap, isEditMode = true)
        assertEquals("25", resolvedHigh.maxOrderText)
        assertTrue(resolvedHigh.isAutoSynced)

        val stuckZeroCap = Product(id = "p2", nameEn = "Oil", currentStock = 25.0, onlineMaxOrderQty = 0.0)
        val resolvedZero = ProductFormValidator.resolveInitialOnlineMaxOrder(stuckZeroCap, isEditMode = true)
        assertEquals("25", resolvedZero.maxOrderText)
        assertTrue(resolvedZero.isAutoSynced)

        val customLowerCap = Product(id = "p3", nameEn = "Sugar", currentStock = 25.0, onlineMaxOrderQty = 8.0)
        val resolvedCustom = ProductFormValidator.resolveInitialOnlineMaxOrder(customLowerCap, isEditMode = true)
        assertEquals("8", resolvedCustom.maxOrderText)
        assertFalse(resolvedCustom.isAutoSynced)
    }

    @Test
    fun `syncOnlineMaxOrderWithStock updates with stock and allows zero when stock is zero`() {
        val restocked = ProductFormValidator.syncOnlineMaxOrderWithStock("0", currentStock = 20.0, isAutoSynced = true)
        assertEquals("20", restocked.maxOrderText)
        assertTrue(restocked.isAutoSynced)
        assertFalse(restocked.wasClamped)

        val increased = ProductFormValidator.syncOnlineMaxOrderWithStock("20", currentStock = 50.0, isAutoSynced = true)
        assertEquals("50", increased.maxOrderText)
        assertTrue(increased.isAutoSynced)

        val customPreserved = ProductFormValidator.syncOnlineMaxOrderWithStock("5", currentStock = 50.0, isAutoSynced = false)
        assertEquals("5", customPreserved.maxOrderText)
        assertFalse(customPreserved.isAutoSynced)
        assertFalse(customPreserved.wasClamped)

        val customClampedOnStockDrop = ProductFormValidator.syncOnlineMaxOrderWithStock("5", currentStock = 3.0, isAutoSynced = false)
        assertEquals("3", customClampedOnStockDrop.maxOrderText)
        assertTrue(customClampedOnStockDrop.isAutoSynced)
        assertTrue(customClampedOnStockDrop.wasClamped)

        val droppedToZero = ProductFormValidator.syncOnlineMaxOrderWithStock("20", currentStock = 0.0, isAutoSynced = true)
        assertEquals("0", droppedToZero.maxOrderText)
        assertTrue(droppedToZero.isAutoSynced)

        val zeroStockOnlineValid = ProductFormValidator.validateMoreDetailsFields(
            unitType = "piece",
            sellingPrice = 20.0,
            currentStock = 0.0,
            secondaryUnitType = "",
            secondaryUnitRatioText = "",
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = "",
            boxPriceText = "",
            boxMrpText = "",
            bulkUnitType = "",
            bulkQuantityText = "",
            bulkPriceText = "",
            isOnlineVisible = true,
            onlineMinOrderQtyText = "1",
            onlineMaxOrderQtyText = "0",
            variants = emptyList()
        )
        assertFalse(zeroStockOnlineValid.hasOnlineError)
        assertFalse(zeroStockOnlineValid.hasAnyError)
    }

    @Test
    fun secondaryBarcodeDetectsInternalAndExternalConflicts() {
        val otherJson = com.example.util.ProductVariantParser.serializeToJson(
            variants = emptyList(),
            bulkTiers = emptyList(),
            baseUnit = "piece",
            productCostPrice = 5.0,
            secondaryTier = com.example.util.ProductVariantRecord(
                barcode = "8909999999991",
                name = "packet",
                unitPrice = 50.0,
                packQty = 10.0,
                unitLabel = "packet",
                tierType = com.example.util.ProductVariantParser.TIER_TYPE_SECONDARY
            )
        )
        val otherProduct = Product(
            id = "other_1",
            nameEn = "Other Biscuit",
            unitType = "piece",
            sellingPrice = 6.0,
            barcode = "8909999999990",
            barcodeVariantsJson = otherJson
        )

        // External conflict against another product's secondary barcode
        val externalConflict = ProductFormValidator.findBarcodeConflicts(
            mainBarcode = "8901111111111",
            variantBarcodes = emptyList(),
            existingProducts = listOf(otherProduct),
            editingProductId = "cur_1",
            secondaryBarcode = "8909999999991"
        )
        assertTrue(externalConflict.hasAnyConflict)
        assertTrue(externalConflict.secondaryConflictMessage != null)

        // Internal conflict against main barcode
        val internalMainConflict = ProductFormValidator.findBarcodeConflicts(
            mainBarcode = "8901111111111",
            variantBarcodes = emptyList(),
            existingProducts = emptyList(),
            editingProductId = "cur_1",
            secondaryBarcode = "8901111111111"
        )
        assertTrue(internalMainConflict.hasAnyConflict)
        assertTrue(internalMainConflict.secondaryConflictMessage != null)

        // Internal conflict against primary bulk barcode
        val internalBulkConflict = ProductFormValidator.findBarcodeConflicts(
            mainBarcode = "8901111111111",
            variantBarcodes = emptyList(),
            existingProducts = emptyList(),
            editingProductId = "cur_1",
            primaryBulkBarcode = "8902222222222",
            secondaryBarcode = "8902222222222"
        )
        assertTrue(internalBulkConflict.hasAnyConflict)
        assertTrue(internalBulkConflict.secondaryConflictMessage != null)
        assertTrue(internalBulkConflict.primaryBulkConflictMessage != null)

        // Distinct barcode has no conflict
        val clean = ProductFormValidator.findBarcodeConflicts(
            mainBarcode = "8901111111111",
            variantBarcodes = listOf("8903333333333"),
            existingProducts = listOf(otherProduct),
            editingProductId = "cur_1",
            primaryBulkBarcode = "8902222222222",
            secondaryBarcode = "8904444444444"
        )
        assertFalse(clean.hasAnyConflict)
    }
}




