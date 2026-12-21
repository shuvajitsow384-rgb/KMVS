package com.example.util

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PosCatalogIndexHelperTest {

    @Test
    fun buildUiModel_precomputesVariantsBulkExpiryAndFormattedStrings() {
        val product = Product(
            id = "p_tea",
            nameEn = "Tata Tea Gold",
            nameBn = "টাটা চা গোল্ড",
            unitType = "piece",
            costPrice = 80.0,
            sellingPrice = 100.0,
            currentStock = 12.0,
            lowStockThreshold = 5.0,
            secondaryUnitType = "Packet",
            secondaryUnitRatio = 4.0,
            wholesalePrice = 92.0,
            piecesPerBox = 24,
            boxPrice = 2160.0,
            barcodeVariantsJson = """
                [
                  {"barcode":"111","name":"500g","unitPrice":240.0,"packQty":2.0,"tierType":"VARIANT"},
                  {"barcode":"222","name":"Case","unitPrice":900.0,"packQty":10.0,"unitLabel":"Case","tierType":"BULK"}
                ]
            """.trimIndent()
        )
        val batches = listOf(
            ProductBatch(
                id = "b1",
                productId = "p_tea",
                quantity = 5.0,
                expiryDate = "2020-01-01"
            )
        )

        val model = PosCatalogIndexHelper.buildUiModel(product, batches)

        assertEquals("টাটা চা গোল্ড", model.primaryName)
        assertEquals("Tata Tea Gold", model.secondaryName)
        assertEquals("ট", model.sectionLetter)
        assertEquals(1, model.variants.size)
        assertEquals("500g", model.variants.first().name)
        assertEquals(1, model.visibleBulkTiers.size)
        assertEquals("Case", model.visibleBulkTiers.first().unitLabel)
        assertEquals(2, model.preformattedChips.size)
        assertTrue(model.preformattedChips[0].isBulk)
        assertTrue(!model.preformattedChips[1].isBulk)
        assertNotNull(model.expiryBadge)
        assertEquals(ExpiryUrgency.EXPIRED, model.expiryBadge!!.urgency)
        assertEquals("EXPIRED", model.expiryChipLabelEn)
        assertEquals("মেয়াদোত্তীর্ণ", model.expiryChipLabelBn)
        assertEquals("₹100.00 / piece", model.formattedRetailPrice)
        assertTrue(model.formattedSecondaryLine!!.contains("Packet"))
        assertTrue(model.formattedBoxLine!!.contains("2160"))
        assertEquals("WS: ₹92", model.formattedWholesaleLine)
        assertTrue(model.formattedStock.startsWith("Stock: 12 pieces"))
    }

    @Test
    fun buildIncrementalModelMap_reusesUnchangedModelsAndUpdatesChangedOnes() {
        val p1 = Product(id = "p1", nameEn = "Alpha", sellingPrice = 10.0, currentStock = 5.0)
        val p2 = Product(id = "p2", nameEn = "Beta", sellingPrice = 20.0, currentStock = 8.0)

        val firstMap = PosCatalogIndexHelper.buildIncrementalModelMap(
            products = listOf(p1, p2),
            batchesByProduct = emptyMap(),
            previousMap = emptyMap()
        )

        val p2Updated = p2.copy(currentStock = 7.0)
        val secondMap = PosCatalogIndexHelper.buildIncrementalModelMap(
            products = listOf(p1, p2Updated),
            batchesByProduct = emptyMap(),
            previousMap = firstMap
        )

        assertSame(firstMap["p1"], secondMap["p1"])
        assertEquals("Stock: 7 pieces", secondMap["p2"]!!.formattedStock)
    }

    @Test
    fun resolveSectionLetterAndAnchors_handlesBengaliEnglishAndDigits() {
        val models = listOf(
            PosCatalogIndexHelper.buildUiModel(Product(id = "1", nameBn = "অ্যাস্ট্রেলা", nameEn = "Astrella"), emptyList()),
            PosCatalogIndexHelper.buildUiModel(Product(id = "2", nameBn = "আমুল", nameEn = "Amul"), emptyList()),
            PosCatalogIndexHelper.buildUiModel(Product(id = "3", nameBn = "আমুল বাটার", nameEn = "Amul Butter"), emptyList()),
            PosCatalogIndexHelper.buildUiModel(Product(id = "4", nameBn = "জয়গুরু", nameEn = "Joyguru"), emptyList()),
            PosCatalogIndexHelper.buildUiModel(Product(id = "5", nameBn = "", nameEn = "Maggi"), emptyList()),
            PosCatalogIndexHelper.buildUiModel(Product(id = "6", nameBn = "7 Up", nameEn = "7 Up"), emptyList())
        )

        val anchors = PosCatalogIndexHelper.buildLetterAnchors(models)
        assertEquals(listOf("অ", "আ", "জ", "M", "#"), anchors.map { it.letter })
        assertEquals(listOf(0, 1, 3, 4, 5), anchors.map { it.firstProductIndex })
    }

    @Test
    fun computeLast30DaysSoldQtyMap_filtersOldDeletedAndHeldSales() {
        val now = 1_750_000_000_000L
        val within5Days = now - 5L * 24 * 60 * 60 * 1000
        val olderThan30Days = now - 35L * 24 * 60 * 60 * 1000

        val sales = listOf(
            com.example.data.model.Sale(id = "s_valid_1", datetime = within5Days, paymentMode = "Cash"),
            com.example.data.model.Sale(id = "s_valid_2", datetime = now - 1000L, paymentMode = "UPI"),
            com.example.data.model.Sale(id = "s_deleted", datetime = within5Days, isDeleted = true),
            com.example.data.model.Sale(id = "s_held", datetime = within5Days, isHeld = true),
            com.example.data.model.Sale(id = "s_hold_mode", datetime = within5Days, paymentMode = "HOLD"),
            com.example.data.model.Sale(id = "s_old", datetime = olderThan30Days, paymentMode = "Cash")
        )
        val items = listOf(
            com.example.data.model.SaleItem(id = "i1", saleId = "s_valid_1", productId = "p1", quantity = 3.0),
            com.example.data.model.SaleItem(id = "i2", saleId = "s_valid_2", productId = "p1", quantity = 4.0),
            com.example.data.model.SaleItem(id = "i3", saleId = "s_valid_1", productId = "p2", quantity = 2.0),
            com.example.data.model.SaleItem(id = "i4", saleId = "s_deleted", productId = "p2", quantity = 50.0),
            com.example.data.model.SaleItem(id = "i5", saleId = "s_held", productId = "p2", quantity = 40.0),
            com.example.data.model.SaleItem(id = "i6", saleId = "s_hold_mode", productId = "p2", quantity = 30.0),
            com.example.data.model.SaleItem(id = "i7", saleId = "s_old", productId = "p3", quantity = 99.0)
        )

        val soldMap = PosCatalogIndexHelper.computeLast30DaysSoldQtyMap(
            sales = sales,
            allSaleItems = items,
            nowMillis = now
        )
        assertEquals(7.0, soldMap["p1"] ?: 0.0, 1e-6)
        assertEquals(2.0, soldMap["p2"] ?: 0.0, 1e-6)
        assertEquals(0.0, soldMap["p3"] ?: 0.0, 1e-6)
    }

    @Test
    fun resolveQuickAddProducts_putsPinnedFirstAndFillsUpToTenByMostSold() {
        val products = (1..14).map { idx ->
            Product(id = "p$idx", nameEn = "Product $idx", sellingPrice = idx * 5.0)
        }
        val soldMap = mapOf(
            "p12" to 45.0,
            "p9" to 38.0,
            "p4" to 25.0,
            "p2" to 19.0,
            "p14" to 12.0,
            "p7" to 10.0,
            "p6" to 8.0,
            "p11" to 7.0,
            "p10" to 6.0,
            "p8" to 5.0,
            "p1" to 4.0
        )

        val quickAdd = PosCatalogIndexHelper.resolveQuickAddProducts(
            products = products,
            pinnedQuickProductIds = listOf("p3", "p12"),
            soldQtyLast30Days = soldMap,
            maxItems = 10
        )

        assertEquals(10, quickAdd.size)
        // Manually pinned stay first without duplication
        assertEquals("p3", quickAdd[0].id)
        assertEquals("p12", quickAdd[1].id)
        // Remaining 8 sorted by most sold descending
        assertEquals("p9", quickAdd[2].id)
        assertEquals("p4", quickAdd[3].id)
        assertEquals("p2", quickAdd[4].id)
        assertEquals("p14", quickAdd[5].id)
        assertEquals(10, quickAdd.map { it.id }.distinct().size)
    }
}
