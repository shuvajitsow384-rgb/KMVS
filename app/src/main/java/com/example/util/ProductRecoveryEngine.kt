package com.example.util

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.PurchaseItem
import com.example.data.model.SaleItem
import com.example.data.model.StockOutEntry
import java.util.Locale
import kotlin.math.roundToLong

enum class RecoveryIssueType {
    MISSING_NAME,
    ZERO_STOCK_WITH_BATCH,
    MISSING_COST,
    MISSING_SELLING_PRICE,
    CATALOG_METADATA
}

data class ProductRecoveryCandidate(
    val originalProduct: Product,
    val proposedProduct: Product,
    val safeFixProduct: Product,
    val issues: List<RecoveryIssueType>,
    val issueSignature: String,
    val activeBatchCount: Int,
    val activeBatchTotalQty: Double,
    val displayName: String,
    val isDismissed: Boolean = false
) {
    val productId: String get() = originalProduct.id
    val hasZeroStockWithBatch: Boolean get() = RecoveryIssueType.ZERO_STOCK_WITH_BATCH in issues
    val hasSafeMetadataFix: Boolean
        get() = issues.any { it != RecoveryIssueType.ZERO_STOCK_WITH_BATCH }
    val hasOnlyStockMismatch: Boolean
        get() = hasZeroStockWithBatch && !hasSafeMetadataFix
}

data class ProductRecoveryInspection(
    val totalProductsScanned: Int = 0,
    val activeCandidates: List<ProductRecoveryCandidate> = emptyList(),
    val dismissedCandidates: List<ProductRecoveryCandidate> = emptyList()
) {
    val activeCount: Int get() = activeCandidates.size
    val dismissedCount: Int get() = dismissedCandidates.size
    val safeFixableCount: Int get() = activeCandidates.count { it.hasSafeMetadataFix }
    val stockMismatchCount: Int get() = activeCandidates.count { it.hasZeroStockWithBatch }
}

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
 * Pure Kotlin deterministic recovery engine that inspects and repairs blank product names,
 * missing `costPrice` / `sellingPrice` values, catalog metadata, and zero-stock vs active-batch
 * mismatches using `public_catalog`, `product_batches`, `purchase_items`, `sale_items`,
 * `stock_out_entries`, and secondary unit box pricing.
 */
object ProductRecoveryEngine {

    private const val STOCK_EPSILON = 0.001
    private const val VALUE_EPSILON = 0.0005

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
        publicCatalogEntries: List<Product> = emptyList(),
        dismissedSignatures: Map<String, String> = emptyMap()
    ): Int {
        if (products.isEmpty()) return 0
        return inspectCandidates(
            products = products,
            batches = batches,
            purchaseItems = purchaseItems,
            saleItems = saleItems,
            stockOutEntries = stockOutEntries,
            publicCatalogEntries = publicCatalogEntries,
            dismissedSignatures = dismissedSignatures
        ).activeCount
    }

    fun inspectCandidates(
        products: List<Product>,
        batches: List<ProductBatch>,
        purchaseItems: List<PurchaseItem> = emptyList(),
        saleItems: List<SaleItem> = emptyList(),
        stockOutEntries: List<StockOutEntry> = emptyList(),
        publicCatalogEntries: List<Product> = emptyList(),
        dismissedSignatures: Map<String, String> = emptyMap()
    ): ProductRecoveryInspection {
        if (products.isEmpty()) return ProductRecoveryInspection()

        val catalogById = publicCatalogEntries
            .filter { it.id.isNotBlank() }
            .associateBy { it.id.trim() }
        val catalogByBarcode = publicCatalogEntries
            .filter { it.barcode.isNotBlank() }
            .associateBy { it.barcode.trim().lowercase(Locale.ROOT) }

        val batchesByProd = batches.groupBy { it.productId.trim() }
        val purchByProd = purchaseItems.groupBy { it.productId.trim() }
        val salesByProd = saleItems.groupBy { it.productId.trim() }
        val stockOutByProd = stockOutEntries.groupBy { it.productId.trim() }

        val active = mutableListOf<ProductRecoveryCandidate>()
        val dismissed = mutableListOf<ProductRecoveryCandidate>()

        for (prod in products) {
            if (prod.isDeleted) continue
            val candidate = evaluateProductCandidate(
                prod = prod,
                catalogById = catalogById,
                catalogByBarcode = catalogByBarcode,
                prodBatches = batchesByProd[prod.id.trim()].orEmpty(),
                prodPurch = purchByProd[prod.id.trim()].orEmpty(),
                prodSales = salesByProd[prod.id.trim()].orEmpty(),
                prodStockOuts = stockOutByProd[prod.id.trim()].orEmpty()
            ) ?: continue

            val dismissedSig = dismissedSignatures[prod.id.trim()]
            if (dismissedSig != null && dismissedSig == candidate.issueSignature) {
                dismissed.add(candidate.copy(isDismissed = true))
            } else {
                active.add(candidate.copy(isDismissed = false))
            }
        }

        return ProductRecoveryInspection(
            totalProductsScanned = products.size,
            activeCandidates = active,
            dismissedCandidates = dismissed
        )
    }

    fun reconcileProducts(
        products: List<Product>,
        batches: List<ProductBatch>,
        purchaseItems: List<PurchaseItem>,
        saleItems: List<SaleItem>,
        stockOutEntries: List<StockOutEntry> = emptyList(),
        publicCatalogEntries: List<Product> = emptyList(),
        markNeedsSync: Boolean = true,
        includeStockFromBatches: Boolean = true,
        dismissedSignatures: Map<String, String> = emptyMap()
    ): ProductRecoveryReport {
        if (products.isEmpty()) return ProductRecoveryReport()

        val inspection = inspectCandidates(
            products = products,
            batches = batches,
            purchaseItems = purchaseItems,
            saleItems = saleItems,
            stockOutEntries = stockOutEntries,
            publicCatalogEntries = publicCatalogEntries,
            dismissedSignatures = dismissedSignatures
        )

        var namesRecovered = 0
        var stockRecovered = 0
        var costsRecovered = 0
        var pricesRecovered = 0
        var catalogEnriched = 0
        val repaired = mutableListOf<Product>()

        for (candidate in inspection.activeCandidates) {
            val prod = candidate.originalProduct
            val next = if (includeStockFromBatches) candidate.proposedProduct else candidate.safeFixProduct
            if (next != prod) {
                if (RecoveryIssueType.CATALOG_METADATA in candidate.issues) catalogEnriched++
                if (prod.nameEn.isBlank() && next.nameEn.isNotBlank()) namesRecovered++
                if (prod.currentStock <= VALUE_EPSILON && next.currentStock >= STOCK_EPSILON) stockRecovered++
                if (prod.costPrice <= VALUE_EPSILON && next.costPrice >= STOCK_EPSILON) costsRecovered++
                if (prod.sellingPrice <= VALUE_EPSILON && next.sellingPrice >= STOCK_EPSILON) pricesRecovered++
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

    private fun evaluateProductCandidate(
        prod: Product,
        catalogById: Map<String, Product>,
        catalogByBarcode: Map<String, Product>,
        prodBatches: List<ProductBatch>,
        prodPurch: List<PurchaseItem>,
        prodSales: List<SaleItem>,
        prodStockOuts: List<StockOutEntry>
    ): ProductRecoveryCandidate? {
        val id = prod.id.trim()
        val barcodeKey = prod.barcode.trim().lowercase(Locale.ROOT)
        val catMatch = catalogById[id]
            ?: barcodeKey.takeIf { it.isNotBlank() }?.let { catalogByBarcode[it] }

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
                sellingPrice = if (next.sellingPrice <= VALUE_EPSILON && catMatch.sellingPrice > VALUE_EPSILON) catMatch.sellingPrice else next.sellingPrice,
                mrp = if (next.mrp <= VALUE_EPSILON && catMatch.mrp > VALUE_EPSILON) catMatch.mrp else next.mrp,
                imageUri = next.imageUri.ifBlank { catMatch.imageUri },
                secondaryUnitType = next.secondaryUnitType.ifBlank { catMatch.secondaryUnitType },
                secondaryUnitRatio = if (next.secondaryUnitRatio <= VALUE_EPSILON && catMatch.secondaryUnitRatio > VALUE_EPSILON) catMatch.secondaryUnitRatio else next.secondaryUnitRatio,
                boxPrice = if (next.boxPrice <= VALUE_EPSILON && catMatch.boxPrice > VALUE_EPSILON) catMatch.boxPrice else next.boxPrice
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

        // Capture safeFixProduct BEFORE modifying currentStock from batches
        val activePositiveBatches = prodBatches.filter { it.quantity >= STOCK_EPSILON }
        val activeBatchTotalQty = round3(activePositiveBatches.sumOf { it.quantity })

        val costAndPriceStepStart = next
        val nextWithoutStock = applyCostAndSellingRecovery(
            base = costAndPriceStepStart,
            prodBatches = prodBatches,
            prodPurch = prodPurch,
            prodSales = prodSales,
            prodStockOuts = prodStockOuts
        )

        // 3. Detect / propose recovery for 0.0 Current Stock from positive-qty active batches
        var recoveredStockValue = nextWithoutStock.currentStock
        val hasZeroStockWithBatch = prod.currentStock <= VALUE_EPSILON && activeBatchTotalQty >= STOCK_EPSILON
        if (hasZeroStockWithBatch) {
            recoveredStockValue = activeBatchTotalQty
        }

        val fullProposed = nextWithoutStock.copy(currentStock = recoveredStockValue)

        val issues = buildList {
            if (prod.nameEn.isBlank() && fullProposed.nameEn.isNotBlank()) add(RecoveryIssueType.MISSING_NAME)
            if (hasZeroStockWithBatch) add(RecoveryIssueType.ZERO_STOCK_WITH_BATCH)
            if (prod.costPrice <= VALUE_EPSILON && fullProposed.costPrice >= STOCK_EPSILON) add(RecoveryIssueType.MISSING_COST)
            if (prod.sellingPrice <= VALUE_EPSILON && fullProposed.sellingPrice >= STOCK_EPSILON) add(RecoveryIssueType.MISSING_SELLING_PRICE)
            if (usedCatalog &&
                prod.nameEn.isNotBlank() &&
                !(prod.sellingPrice <= VALUE_EPSILON && fullProposed.sellingPrice >= STOCK_EPSILON)
            ) {
                add(RecoveryIssueType.CATALOG_METADATA)
            }
        }

        if (issues.isEmpty() && fullProposed == prod) return null

        val resolvedIssues = if (issues.isNotEmpty()) issues else listOf(RecoveryIssueType.CATALOG_METADATA)
        val signature = buildString {
            append(resolvedIssues.joinToString(",") { it.name })
            if (hasZeroStockWithBatch) {
                append("|batch=")
                append(round3(activeBatchTotalQty))
            }
        }

        val displayName = fullProposed.nameEn
            .ifBlank { fullProposed.nameBn }
            .ifBlank { prod.barcode.takeIf { it.isNotBlank() }?.let { "Barcode $it" } ?: "Unnamed Product (${prod.id.takeLast(6)})" }

        return ProductRecoveryCandidate(
            originalProduct = prod,
            proposedProduct = fullProposed,
            safeFixProduct = nextWithoutStock,
            issues = resolvedIssues,
            issueSignature = signature,
            activeBatchCount = activePositiveBatches.size,
            activeBatchTotalQty = activeBatchTotalQty,
            displayName = displayName
        )
    }

    private fun applyCostAndSellingRecovery(
        base: Product,
        prodBatches: List<ProductBatch>,
        prodPurch: List<PurchaseItem>,
        prodSales: List<SaleItem>,
        prodStockOuts: List<StockOutEntry>
    ): Product {
        var next = base

        // 4. Recover 0.0 Cost Price from direct records: batches -> purchase_items -> sale_items -> stock_out_entries -> wholesalePrice
        if (next.costPrice <= VALUE_EPSILON) {
            val activeBatchCosts = prodBatches.filter { it.quantity >= STOCK_EPSILON && it.costPrice > VALUE_EPSILON }
            val weightedBatchCost = if (activeBatchCosts.isNotEmpty()) {
                val totalQty = activeBatchCosts.sumOf { it.quantity }
                if (totalQty >= STOCK_EPSILON) {
                    activeBatchCosts.sumOf { it.costPrice * it.quantity } / totalQty
                } else 0.0
            } else {
                prodBatches.lastOrNull { it.costPrice > VALUE_EPSILON }?.costPrice ?: 0.0
            }
            val wholesaleCostFallback = next.wholesalePrice.takeIf { ws ->
                ws > VALUE_EPSILON && (next.sellingPrice <= VALUE_EPSILON || ws < next.sellingPrice)
            }
            val recoveredCost = when {
                weightedBatchCost > VALUE_EPSILON -> weightedBatchCost
                else -> prodPurch.lastOrNull { it.unitCost > VALUE_EPSILON }?.unitCost
                    ?: prodSales.lastOrNull { it.costPrice > VALUE_EPSILON }?.costPrice
                    ?: prodStockOuts.lastOrNull { it.costPrice > VALUE_EPSILON }?.costPrice
                    ?: wholesaleCostFallback
                    ?: 0.0
            }
            if (recoveredCost > VALUE_EPSILON) {
                val rounded = round2(recoveredCost)
                if (rounded > VALUE_EPSILON) {
                    next = next.copy(costPrice = rounded)
                }
            }
        }

        // 5. Recover 0.0 Selling Price from batches -> sale_items -> MRP -> boxPrice / ratio -> bulkPrice / bulkQuantity -> wholesalePrice -> costPrice markup
        if (next.sellingPrice <= VALUE_EPSILON) {
            val batchSell = prodBatches.lastOrNull { it.quantity >= STOCK_EPSILON && it.sellingPrice > VALUE_EPSILON }?.sellingPrice
                ?: prodBatches.lastOrNull { it.sellingPrice > VALUE_EPSILON }?.sellingPrice
            val saleSell = prodSales.lastOrNull { it.unitPrice > VALUE_EPSILON }?.unitPrice
            val mrpFallback = next.mrp.takeIf { it > VALUE_EPSILON }
            val boxDerivedSell = when {
                next.boxPrice > VALUE_EPSILON && next.secondaryUnitRatio > VALUE_EPSILON -> next.boxPrice / next.secondaryUnitRatio
                next.boxPrice > VALUE_EPSILON && next.piecesPerBox > 0 -> next.boxPrice / next.piecesPerBox
                else -> null
            }
            val bulkDerivedSell = if (next.bulkPrice > VALUE_EPSILON && next.bulkQuantity > VALUE_EPSILON) {
                next.bulkPrice / next.bulkQuantity
            } else null
            val wholesaleSellFallback = next.wholesalePrice.takeIf { it > VALUE_EPSILON }
            val costMarkupFallback = next.costPrice.takeIf { it > VALUE_EPSILON }?.let { it * DEFAULT_SELLING_MARKUP_MULTIPLIER }
            val recoveredSell = batchSell
                ?: saleSell
                ?: mrpFallback
                ?: boxDerivedSell
                ?: bulkDerivedSell
                ?: wholesaleSellFallback
                ?: costMarkupFallback
                ?: 0.0
            if (recoveredSell > VALUE_EPSILON) {
                val rounded = round2(recoveredSell)
                if (rounded > VALUE_EPSILON) {
                    next = next.copy(sellingPrice = rounded)
                }
            }
        }

        // 6. Margin fallback for still-missing 0.0 Cost Price when batches/purchases are empty
        if (next.costPrice <= VALUE_EPSILON) {
            val marginFallbackCost = when {
                next.sellingPrice > VALUE_EPSILON -> next.sellingPrice * DEFAULT_COST_FROM_SELLING_RATIO
                next.mrp > VALUE_EPSILON -> next.mrp * DEFAULT_COST_FROM_MRP_RATIO
                else -> 0.0
            }
            if (marginFallbackCost > VALUE_EPSILON) {
                val rounded = round2(marginFallbackCost)
                if (rounded > VALUE_EPSILON) {
                    next = next.copy(costPrice = rounded)
                }
            }
        }

        return next
    }

    private const val DEFAULT_SELLING_MARKUP_MULTIPLIER = 1.15
    private const val DEFAULT_COST_FROM_SELLING_RATIO = 0.85
    private const val DEFAULT_COST_FROM_MRP_RATIO = 0.80

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
    private fun round3(value: Double): Double = (value * 1000.0).roundToLong() / 1000.0
}
