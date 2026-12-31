package com.example.util

import com.example.data.firestore.FirestoreDocMappers
import com.example.data.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowStockAlertPolicyTest {

    private fun sampleProduct(
        id: String,
        nameEn: String = "Product $id",
        currentStock: Double,
        lowStockThreshold: Double = 5.0,
        costPrice: Double = 20.0,
        lowStockDismissed: Boolean = false,
        isDeleted: Boolean = false
    ) = Product(
        id = id,
        nameEn = nameEn,
        currentStock = currentStock,
        lowStockThreshold = lowStockThreshold,
        costPrice = costPrice,
        lowStockDismissed = lowStockDismissed,
        isDeleted = isDeleted
    )

    @Test
    fun partitionForReorderHub_excludesDismissedFromActiveBucketsAndListsThemInDismissed() {
        val products = listOf(
            sampleProduct(id = "oos_active", currentStock = 0.0, lowStockDismissed = false),
            sampleProduct(id = "low_active", currentStock = 3.0, lowStockDismissed = false),
            sampleProduct(id = "oos_dismissed", currentStock = 0.0, lowStockDismissed = true),
            sampleProduct(id = "low_dismissed", currentStock = 2.0, lowStockDismissed = true),
            sampleProduct(id = "healthy", currentStock = 12.0, lowStockDismissed = false),
            sampleProduct(id = "deleted_low", currentStock = 0.0, lowStockDismissed = false, isDeleted = true)
        )

        val buckets = LowStockAlertPolicy.partitionForReorderHub(products)

        assertEquals(listOf("oos_active", "low_active"), buckets.activeAll.map { it.id })
        assertEquals(listOf("oos_active"), buckets.activeOutOfStock.map { it.id })
        assertEquals(listOf("low_active"), buckets.activeLowStock.map { it.id })
        assertEquals(listOf("oos_dismissed", "low_dismissed"), buckets.dismissed.map { it.id })
    }

    @Test
    fun poTargetsAndCost_excludeDismissedItemsEvenIfSelected() {
        val oosActive = sampleProduct(id = "p1", currentStock = 0.0, costPrice = 50.0, lowStockThreshold = 5.0)
        val lowDismissed = sampleProduct(id = "p2", currentStock = 1.0, costPrice = 100.0, lowStockThreshold = 5.0, lowStockDismissed = true)
        val quantities = mapOf("p1" to 4.0, "p2" to 10.0)

        val targets = LowStockAlertPolicy.resolvePoTargetProducts(
            activeProducts = listOf(oosActive, lowDismissed),
            selectedIds = listOf("p1", "p2")
        )
        val totalCost = LowStockAlertPolicy.computeEstimatedOrderCost(
            products = listOf(oosActive, lowDismissed),
            orderQuantities = quantities
        )

        assertEquals(listOf("p1"), targets.map { it.id })
        assertEquals(200.0, totalCost, 0.001)
    }

    @Test
    fun resolveDismissedAfterStockOrThreshold_autoClearsOnlyWhenAboveThreshold() {
        // Restocking strictly above threshold clears dismiss
        assertFalse(
            LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                existingDismissed = true,
                newStock = 6.0,
                threshold = 5.0
            )
        )
        // Partial restock still at/below threshold keeps dismiss
        assertTrue(
            LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                existingDismissed = true,
                newStock = 5.0,
                threshold = 5.0
            )
        )
        assertTrue(
            LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                existingDismissed = true,
                newStock = 2.0,
                threshold = 5.0
            )
        )
        // Threshold lowered below current stock also clears dismiss
        assertFalse(
            LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                existingDismissed = true,
                newStock = 3.0,
                threshold = 2.0
            )
        )
        // Non-dismissed stays non-dismissed
        assertFalse(
            LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                existingDismissed = false,
                newStock = 0.0,
                threshold = 5.0
            )
        )
    }

    @Test
    fun firestoreMapper_parsesLowStockDismissedWithSafeFalseDefault() {
        val legacyProduct = FirestoreDocMappers.mapToProduct(
            rawId = "prod_legacy",
            data = mapOf("nameEn" to "Soap", "currentStock" to 1.0, "lowStockThreshold" to 5.0)
        )!!
        val dismissedProduct = FirestoreDocMappers.mapToProduct(
            rawId = "prod_dismissed",
            data = mapOf("nameEn" to "Brush", "currentStock" to 0.0, "lowStockDismissed" to true)
        )!!

        assertFalse(legacyProduct.lowStockDismissed)
        assertTrue(dismissedProduct.lowStockDismissed)
    }

    @Test
    fun onlineCatalogClassifier_ignoresDismissToggleOnly() {
        val base = sampleProduct(id = "p1", currentStock = 2.0, lowStockDismissed = false)
        val dismissed = base.copy(lowStockDismissed = true)

        assertEquals(
            CatalogMutationType.NONE,
            OnlineCatalogPublisher.classifyProductMutation(base, dismissed)
        )
    }

    @Test
    fun posCatalogIndex_hidesLowAlertForDismissedWhileKeepingRealStockVisible() {
        val dismissedOos = sampleProduct(id = "p_oos", currentStock = 0.0, lowStockDismissed = true)
        val dismissedLow = sampleProduct(id = "p_low", currentStock = 2.0, lowStockDismissed = true)
        val activeLow = sampleProduct(id = "p_act", currentStock = 2.0, lowStockDismissed = false)

        val oosUi = PosCatalogIndexHelper.buildUiModel(dismissedOos, emptyList())
        val dismissedLowUi = PosCatalogIndexHelper.buildUiModel(dismissedLow, emptyList())
        val activeLowUi = PosCatalogIndexHelper.buildUiModel(activeLow, emptyList())

        assertTrue(oosUi.isOutOfStock)
        assertFalse(oosUi.isLowStock)
        assertEquals("0", oosUi.stockBadgeCountText)

        assertFalse(dismissedLowUi.isLowStock)
        assertEquals("2", dismissedLowUi.stockBadgeCountText)

        assertTrue(activeLowUi.isLowStock)
    }

    @Test
    fun pnlSnapshot_excludesDismissedProductsFromLowStockMetrics() {
        val products = listOf(
            sampleProduct(id = "p_active", nameEn = "Sugar", currentStock = 1.0, lowStockThreshold = 5.0, costPrice = 40.0, lowStockDismissed = false),
            sampleProduct(id = "p_dismissed", nameEn = "Old Toy", currentStock = 0.0, lowStockThreshold = 5.0, costPrice = 100.0, lowStockDismissed = true)
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = emptyList(),
            allSaleItems = emptyList(),
            products = products,
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList()
        )

        assertEquals(1, snapshot.lowStockTotalCount)
        assertEquals(0, snapshot.outOfStockCount)
        assertEquals(1, snapshot.lowStockPreviewNames.size)
        assertTrue(snapshot.lowStockPreviewNames.first().contains("Sugar"))
    }
}
