package com.example.util

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.PurchaseItem
import com.example.data.model.SaleItem
import com.example.data.model.StockOutEntry
import java.util.Locale
import kotlin.math.roundToLong

data class ProductRecoveryReport(
    val totalProductsScanned: Int = 0,
    val repairedProductsCount: Int = 0,
    val namesRecovered: Int = 0,
    val stockRecovered: Int = 0,
    val costsRecovered: Int = 0,
    val pricesRecovered: Int = 0,
    val catalogEnriched: Int = 0,
    val repairedProducts: List<Product> = emptyList()
) {
    fun toSummaryText(isBn: Boolean = false): String {
        if (repairedProductsCount == 0) {
            return if (isBn) "সব পণ্যের নাম, দাম ও স্টক ইতোমধ্যে সঠিক আছে।" else "All products already have names, prices, and stock."
        }
        return if (isBn) {
            "$repairedProductsCount টি পণ্য মেরামত হয়েছে (নাম: $namesRecovered, স্টক: $stockRecovered, ক্রয়মূল্য: $costsRecovered, বিক্রয়মূল্য: $pricesRecovered)"
        } else {
            "Repaired $repairedProductsCount products (names: $namesRecovered, stock: $stockRecovered, cost: $costsRecovered, price: $pricesRecovered)"
        }
    }
}

/**
 * Pure Kotlin deterministic recovery engine that repairs blank product names and zeroed
 * `currentStock` / `costPrice` / `sellingPrice` values using `public_catalog`, `product_batches`,
 * `purchase_items`, `sale_items`, `stock_out_entries`, and secondary unit box pricing.
 */
object ProductRecoveryEngine {

    fun enrichBundle(
        bundle: FullStoreTransferBundle,
        publicCatalogEntries: List<Product> = emptyList()
    ): Pair<FullStoreTransferBundle, ProductRecoveryReport> {
        val report = reconcileProducts(
            products = bundle.products,
            batches = bundle.productBatches,
            purchaseItems = bundle.purchaseItems,
            saleItems = bundle.saleItems,
            stockOutEntries = bundle.stockOutEntries,
            publicCatalogEntries = publicCatalogEntries,
            markNeedsSync = true
        )
        if (report.repairedProductsCount == 0) {
            return bundle to report
        }
        val repairedById = report.repairedProducts.associateBy { it.id }
        val updatedList = bundle.products.map { orig -> repairedById[orig.id] ?: orig }
        val updatedCats = CategoryPolicy.deduplicateCaseInsensitive(
            bundle.productCategories + updatedList.mapNotNull { it.category.trim().takeIf { c -> c.isNotEmpty() } }
        )
        return bundle.copy(
            products = updatedList,
            productCategories = updatedCats,
            recoveryNote = report.toSummaryText(isBn = false)
        ) to report
    }

    fun previewRecoverableCount(
        products: List<Product>,
        batches: List<ProductBatch>,
        purchaseItems: List<PurchaseItem> = emptyList(),
        saleItems: List<SaleItem> = emptyList(),
        stockOutEntries: List<StockOutEntry> = emptyList(),
        publicCatalogEntries: List<Product> = emptyList()
    ): Int {
        if (products.isEmpty()) return 0
        return reconcileProducts(
            products = products,
            batches = batches,
            purchaseItems = purchaseItems,
            saleItems = saleItems,
            stockOutEntries = stockOutEntries,
            publicCatalogEntries = publicCatalogEntries,
            markNeedsSync = false
        ).repairedProductsCount
    }

    fun reconcileProducts(
        products: List<Product>,
        batches: List<ProductBatch>,
        purchaseItems: List<PurchaseItem>,
        saleItems: List<SaleItem>,
        stockOutEntries: List<StockOutEntry> = emptyList(),
        publicCatalogEntries: List<Product> = emptyList(),
        markNeedsSync: Boolean = true
    ): ProductRecoveryReport {
        if (products.isEmpty()) return ProductRecoveryReport()

        val catalogById = publicCatalogEntries
            .filter { it.id.isNotBlank() }
            .associateBy { it.id }
        val catalogByBarcode = publicCatalogEntries
            .filter { it.barcode.isNotBlank() }
            .associateBy { it.barcode.trim().lowercase(Locale.ROOT) }

        val batchesByProd = batches.groupBy { it.productId.trim() }
        val purchByProd = purchaseItems.groupBy { it.productId.trim() }
        val salesByProd = saleItems.groupBy { it.productId.trim() }
        val stockOutByProd = stockOutEntries.groupBy { it.productId.trim() }

        var namesRecovered = 0
        var stockRecovered = 0
        var costsRecovered = 0
        var pricesRecovered = 0
        var catalogEnriched = 0
        val repaired = mutableListOf<Product>()

        for (prod in products) {
            val id = prod.id.trim()
            val barcodeKey = prod.barcode.trim().lowercase(Locale.ROOT)
            val catMatch = catalogById[id]
                ?: barcodeKey.takeIf { it.isNotBlank() }?.let { catalogByBarcode[it] }

            val prodBatches = batchesByProd[id].orEmpty()
            val prodPurch = purchByProd[id].orEmpty()
            val prodSales = salesByProd[id].orEmpty()
            val prodStockOuts = stockOutByProd[id].orEmpty()

            var next = prod
            var usedCatalog = false

            // 1. Public Catalog backfill
            if (catMatch != null) {
                val withCat = next.copy(
                    nameEn = next.nameEn.ifBlank { catMatch.nameEn },
                    nameBn = next.nameBn.ifBlank { catMatch.nameBn },
                    category = next.category.ifBlank { catMatch.category },
                    unitType = if (next.unitType.isBlank() || next.unitType == "piece") {
                        catMatch.unitType.ifBlank { next.unitType }
                    } else next.unitType,
                    sellingPrice = if (next.sellingPrice <= 0.0 && catMatch.sellingPrice > 0.0) catMatch.sellingPrice else next.sellingPrice,
                    mrp = if (next.mrp <= 0.0 && catMatch.mrp > 0.0) catMatch.mrp else next.mrp,
                    imageUri = next.imageUri.ifBlank { catMatch.imageUri },
                    secondaryUnitType = next.secondaryUnitType.ifBlank { catMatch.secondaryUnitType },
                    secondaryUnitRatio = if (next.secondaryUnitRatio <= 0.0 && catMatch.secondaryUnitRatio > 0.0) catMatch.secondaryUnitRatio else next.secondaryUnitRatio,
                    boxPrice = if (next.boxPrice <= 0.0 && catMatch.boxPrice > 0.0) catMatch.boxPrice else next.boxPrice
                )
                if (withCat != next) {
                    usedCatalog = true
                    next = withCat
                }
            }

            // 2. Recover blank Name
            if (next.nameEn.isBlank()) {
                val recoveredNameEn = prodSales.lastOrNull { it.productNameEn.isNotBlank() }?.productNameEn?.trim()
                    ?: prodPurch.lastOrNull { it.productName.isNotBlank() }?.productName?.trim()
                    ?: prodStockOuts.lastOrNull { it.productName.isNotBlank() }?.productName?.trim()
                    ?: next.nameBn.trim().takeIf { it.isNotBlank() }
                    ?: next.barcode.trim().takeIf { it.isNotBlank() }?.let { code ->
                        val catPrefix = next.category.trim().takeIf { it.isNotBlank() && !it.equals("General", ignoreCase = true) }
                        if (catPrefix != null) "$catPrefix (${code.takeLast(6)})" else "Item ${code.takeLast(6)}"
                    }
                    ?: prodBatches.firstOrNull { it.batchNumber.isNotBlank() }?.batchNumber?.let { "Item ($it)" }
                    ?: ""
                val recoveredNameBn = if (next.nameBn.isBlank()) {
                    prodSales.lastOrNull { it.productNameBn.isNotBlank() }?.productNameBn?.trim().orEmpty()
                } else next.nameBn
                if (recoveredNameEn.isNotBlank() || recoveredNameBn != next.nameBn) {
                    next = next.copy(
                        nameEn = next.nameEn.ifBlank { recoveredNameEn },
                        nameBn = recoveredNameBn
                    )
                }
            }

            // 3. Recover 0.0 Current Stock from positive-qty active batches
            if (next.currentStock <= 0.0 && prodBatches.isNotEmpty()) {
                val positiveBatchStock = prodBatches
                    .filter { it.quantity > 0.0 }
                    .sumOf { it.quantity }
                if (positiveBatchStock > 0.0) {
                    next = next.copy(currentStock = round3(positiveBatchStock))
                }
            }

            // 4. Recover 0.0 Cost Price from direct records: batches -> purchase_items -> sale_items -> stock_out_entries -> wholesalePrice
            if (next.costPrice <= 0.0) {
                val activeBatchCosts = prodBatches.filter { it.quantity > 0.0 && it.costPrice > 0.0 }
                val weightedBatchCost = if (activeBatchCosts.isNotEmpty()) {
                    val totalQty = activeBatchCosts.sumOf { it.quantity }
                    if (totalQty > 0.0) {
                        activeBatchCosts.sumOf { it.costPrice * it.quantity } / totalQty
                    } else 0.0
                } else {
                    prodBatches.lastOrNull { it.costPrice > 0.0 }?.costPrice ?: 0.0
                }
                val wholesaleCostFallback = next.wholesalePrice.takeIf { ws ->
                    ws > 0.0 && (next.sellingPrice <= 0.0 || ws < next.sellingPrice)
                }
                val recoveredCost = when {
                    weightedBatchCost > 0.0 -> weightedBatchCost
                    else -> prodPurch.lastOrNull { it.unitCost > 0.0 }?.unitCost
                        ?: prodSales.lastOrNull { it.costPrice > 0.0 }?.costPrice
                        ?: prodStockOuts.lastOrNull { it.costPrice > 0.0 }?.costPrice
                        ?: wholesaleCostFallback
                        ?: 0.0
                }
                if (recoveredCost > 0.0) {
                    next = next.copy(costPrice = round2(recoveredCost))
                }
            }

            // 5. Recover 0.0 Selling Price from batches -> sale_items -> MRP -> boxPrice / ratio -> bulkPrice / bulkQuantity -> wholesalePrice -> costPrice markup
            if (next.sellingPrice <= 0.0) {
                val batchSell = prodBatches.lastOrNull { it.quantity > 0.0 && it.sellingPrice > 0.0 }?.sellingPrice
                    ?: prodBatches.lastOrNull { it.sellingPrice > 0.0 }?.sellingPrice
                val saleSell = prodSales.lastOrNull { it.unitPrice > 0.0 }?.unitPrice
                val mrpFallback = next.mrp.takeIf { it > 0.0 }
                val boxDerivedSell = when {
                    next.boxPrice > 0.0 && next.secondaryUnitRatio > 0.0 -> next.boxPrice / next.secondaryUnitRatio
                    next.boxPrice > 0.0 && next.piecesPerBox > 0 -> next.boxPrice / next.piecesPerBox
                    else -> null
                }
                val bulkDerivedSell = if (next.bulkPrice > 0.0 && next.bulkQuantity > 0.0) {
                    next.bulkPrice / next.bulkQuantity
                } else null
                val wholesaleSellFallback = next.wholesalePrice.takeIf { it > 0.0 }
                val costMarkupFallback = next.costPrice.takeIf { it > 0.0 }?.let { it * DEFAULT_SELLING_MARKUP_MULTIPLIER }
                val recoveredSell = batchSell
                    ?: saleSell
                    ?: mrpFallback
                    ?: boxDerivedSell
                    ?: bulkDerivedSell
                    ?: wholesaleSellFallback
                    ?: costMarkupFallback
                    ?: 0.0
                if (recoveredSell > 0.0) {
                    next = next.copy(sellingPrice = round2(recoveredSell))
                }
            }

            // 6. Margin fallback for still-missing 0.0 Cost Price when batches/purchases are empty
            if (next.costPrice <= 0.0) {
                val marginFallbackCost = when {
                    next.sellingPrice > 0.0 -> next.sellingPrice * DEFAULT_COST_FROM_SELLING_RATIO
                    next.mrp > 0.0 -> next.mrp * DEFAULT_COST_FROM_MRP_RATIO
                    else -> 0.0
                }
                if (marginFallbackCost > 0.0) {
                    next = next.copy(costPrice = round2(marginFallbackCost))
                }
            }

            if (next != prod) {
                if (usedCatalog) catalogEnriched++
                if (prod.nameEn.isBlank() && next.nameEn.isNotBlank()) namesRecovered++
                if (prod.currentStock <= 0.0 && next.currentStock > 0.0) stockRecovered++
                if (prod.costPrice <= 0.0 && next.costPrice > 0.0) costsRecovered++
                if (prod.sellingPrice <= 0.0 && next.sellingPrice > 0.0) pricesRecovered++
                repaired.add(if (markNeedsSync) next.copy(needsSync = true) else next)
            }
        }

        return ProductRecoveryReport(
            totalProductsScanned = products.size,
            repairedProductsCount = repaired.size,
            namesRecovered = namesRecovered,
            stockRecovered = stockRecovered,
            costsRecovered = costsRecovered,
            pricesRecovered = pricesRecovered,
            catalogEnriched = catalogEnriched,
            repairedProducts = repaired
        )
    }

    private const val DEFAULT_SELLING_MARKUP_MULTIPLIER = 1.15
    private const val DEFAULT_COST_FROM_SELLING_RATIO = 0.85
    private const val DEFAULT_COST_FROM_MRP_RATIO = 0.80

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
    private fun round3(value: Double): Double = (value * 1000.0).roundToLong() / 1000.0
}
