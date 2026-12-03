package com.example.util

import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
import com.example.data.model.Supplier
import com.example.utils.LedgerCalculator
import java.util.Locale

enum class MergeConflictPolicy {
    /** Keeps existing store records intact, only enriching blank fields on matches, and adds new records. */
    KEEP_EXISTING,

    /** Updates matched existing records with incoming values and adds new records. */
    OVERWRITE_MATCHES
}

data class TransferScopeSelection(
    val includeInventory: Boolean = true,
    val includeCustomersKhata: Boolean = true,
    val includeSuppliersPurchasesExpenses: Boolean = true,
    val includeSalesHistoryLedger: Boolean = true
) {
    val hasAnySelected: Boolean
        get() = includeInventory ||
            includeCustomersKhata ||
            includeSuppliersPurchasesExpenses ||
            includeSalesHistoryLedger
}

data class FullStoreTransferBundle(
    val sourceLabel: String = "",
    val exportedAtMs: Long = System.currentTimeMillis(),
    val formatVersion: Int = 2,
    val products: List<Product> = emptyList(),
    val productBatches: List<ProductBatch> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val purchaseItems: List<PurchaseItem> = emptyList(),
    val sales: List<Sale> = emptyList(),
    val saleItems: List<SaleItem> = emptyList(),
    val saleReturns: List<SaleReturn> = emptyList(),
    val returnItems: List<ReturnItem> = emptyList(),
    val stockOutEntries: List<StockOutEntry> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val productCategories: List<String> = emptyList(),
    val sampleProductFieldKeys: List<String> = emptyList(),
    val recoveryNote: String = ""
) {
    val totalRecordsCount: Int
        get() = products.size +
            productBatches.size +
            customers.size +
            ledgerEntries.size +
            suppliers.size +
            purchases.size +
            purchaseItems.size +
            sales.size +
            saleItems.size +
            saleReturns.size +
            returnItems.size +
            stockOutEntries.size +
            expenses.size
}

data class ExistingStoreSnapshot(
    val products: List<Product> = emptyList(),
    val productBatches: List<ProductBatch> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val purchaseItems: List<PurchaseItem> = emptyList(),
    val sales: List<Sale> = emptyList(),
    val saleItems: List<SaleItem> = emptyList(),
    val saleReturns: List<SaleReturn> = emptyList(),
    val returnItems: List<ReturnItem> = emptyList(),
    val stockOutEntries: List<StockOutEntry> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val productCategories: List<String> = emptyList()
)

data class MergeEntityStats(
    val added: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0
) {
    val totalProcessed: Int get() = added + updated + skipped
}

data class MergeSummaryReport(
    val sourceLabel: String = "",
    val policy: MergeConflictPolicy = MergeConflictPolicy.KEEP_EXISTING,
    val products: MergeEntityStats = MergeEntityStats(),
    val batches: MergeEntityStats = MergeEntityStats(),
    val customers: MergeEntityStats = MergeEntityStats(),
    val ledgerEntries: MergeEntityStats = MergeEntityStats(),
    val suppliers: MergeEntityStats = MergeEntityStats(),
    val purchases: MergeEntityStats = MergeEntityStats(),
    val expenses: MergeEntityStats = MergeEntityStats(),
    val stockOutEntries: MergeEntityStats = MergeEntityStats(),
    val sales: MergeEntityStats = MergeEntityStats(),
    val saleReturns: MergeEntityStats = MergeEntityStats(),
    val newCategoriesAdded: List<String> = emptyList(),
    val cloudDocsUploaded: Int = 0,
    val cloudDocsTotal: Int = 0,
    val cloudSyncSucceeded: Boolean = false,
    val cloudTimedOut: Boolean = false,
    val cloudDeferredByUser: Boolean = false,
    val cloudStatusNote: String? = null
) {
    val totalAdded: Int
        get() = products.added + batches.added + customers.added + ledgerEntries.added +
            suppliers.added + purchases.added + expenses.added + stockOutEntries.added +
            sales.added + saleReturns.added

    val totalUpdated: Int
        get() = products.updated + batches.updated + customers.updated + ledgerEntries.updated +
            suppliers.updated + purchases.updated + expenses.updated + stockOutEntries.updated +
            sales.updated + saleReturns.updated

    val totalSkipped: Int
        get() = products.skipped + batches.skipped + customers.skipped + ledgerEntries.skipped +
            suppliers.skipped + purchases.skipped + expenses.skipped + stockOutEntries.skipped +
            sales.skipped + saleReturns.skipped
}

data class MergeExecutionPlan(
    val productsToUpsert: List<Product>,
    val batchesToUpsert: List<ProductBatch>,
    val customersToUpsert: List<Customer>,
    val ledgerEntriesToUpsert: List<LedgerEntry>,
    val suppliersToUpsert: List<Supplier>,
    val purchasesToUpsert: List<Purchase>,
    val purchaseItemsToUpsert: List<PurchaseItem>,
    val salesToUpsert: List<Sale>,
    val saleItemsToUpsert: List<SaleItem>,
    val saleReturnsToUpsert: List<SaleReturn>,
    val returnItemsToUpsert: List<ReturnItem>,
    val stockOutToUpsert: List<StockOutEntry>,
    val expensesToUpsert: List<Expense>,
    val mergedCategories: List<String>,
    val categoriesChanged: Boolean,
    val summary: MergeSummaryReport
)

/**
 * Pure Kotlin deterministic merge & foreign-key reconciliation engine for transferring
 * data from a previous Amar Dukan store into the current store without duplicates.
 */
object StoreMergeEngine {

    fun normalizePhoneKey(rawPhone: String): String {
        val digits = rawPhone.filter(Char::isDigit)
        return when {
            digits.length >= 10 -> digits.takeLast(10)
            digits.length >= 7 -> digits
            else -> ""
        }
    }

    fun normalizeProductNameKey(nameEn: String, unitType: String): String {
        val cleanName = nameEn.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
        if (cleanName.isBlank()) return ""
        val cleanUnit = unitType.trim().ifBlank { "piece" }.lowercase(Locale.ROOT)
        return "$cleanName|$cleanUnit"
    }

    fun buildMergePlan(
        existing: ExistingStoreSnapshot,
        incoming: FullStoreTransferBundle,
        scope: TransferScopeSelection = TransferScopeSelection(),
        policy: MergeConflictPolicy = MergeConflictPolicy.KEEP_EXISTING
    ): MergeExecutionPlan {
        // 1. Products & Batches
        val existingProdById = existing.products.associateBy { it.id }.toMutableMap()
        val existingProdByBarcode = existing.products
            .filter { it.barcode.isNotBlank() }
            .associateBy { it.barcode.trim().lowercase(Locale.ROOT) }
            .toMutableMap()
        val existingProdByNameKey = existing.products
            .mapNotNull { prod ->
                val key = normalizeProductNameKey(prod.nameEn, prod.unitType)
                if (key.isNotBlank()) key to prod else null
            }
            .toMap()
            .toMutableMap()

        val productIdRemap = HashMap<String, String>()
        val productsToUpsert = ArrayList<Product>()
        var prodAdded = 0
        var prodUpdated = 0
        var prodSkipped = 0

        if (scope.includeInventory) {
            for (rawInc in incoming.products) {
                val incId = rawInc.id.trim()
                if (incId.isBlank()) continue
                val incBarcodeKey = rawInc.barcode.trim().lowercase(Locale.ROOT)
                val incNameKey = normalizeProductNameKey(rawInc.nameEn, rawInc.unitType)

                val matchedExisting = existingProdById[incId]
                    ?: incBarcodeKey.takeIf { it.isNotBlank() }?.let { existingProdByBarcode[it] }
                    ?: incNameKey.takeIf { it.isNotBlank() }?.let { existingProdByNameKey[it] }

                if (matchedExisting == null) {
                    val ready = rawInc.copy(id = incId, needsSync = true)
                    productsToUpsert.add(ready)
                    existingProdById[ready.id] = ready
                    if (incBarcodeKey.isNotBlank()) existingProdByBarcode[incBarcodeKey] = ready
                    if (incNameKey.isNotBlank()) existingProdByNameKey[incNameKey] = ready
                    productIdRemap[incId] = incId
                    prodAdded++
                } else {
                    productIdRemap[incId] = matchedExisting.id
                    if (policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                        val updated = rawInc.copy(
                            id = matchedExisting.id,
                            imageUri = rawInc.imageUri.ifBlank { matchedExisting.imageUri },
                            needsSync = true
                        )
                        productsToUpsert.add(updated)
                        existingProdById[updated.id] = updated
                        prodUpdated++
                    } else {
                        val enriched = enrichBlankProductFields(matchedExisting, rawInc)
                        if (enriched != matchedExisting) {
                            val syncedEnriched = enriched.copy(needsSync = true)
                            productsToUpsert.add(syncedEnriched)
                            existingProdById[syncedEnriched.id] = syncedEnriched
                            prodUpdated++
                        } else {
                            prodSkipped++
                        }
                    }
                }
            }
        }

        val existingBatchesById = existing.productBatches.associateBy { it.id }.toMutableMap()
        val batchesToUpsert = ArrayList<ProductBatch>()
        var batchAdded = 0
        var batchUpdated = 0
        var batchSkipped = 0
        if (scope.includeInventory) {
            for (rawBatch in incoming.productBatches) {
                val id = rawBatch.id.trim()
                if (id.isBlank()) continue
                val mappedProdId = productIdRemap[rawBatch.productId] ?: rawBatch.productId
                val normalized = rawBatch.copy(id = id, productId = mappedProdId, needsSync = true)
                val match = existingBatchesById[id]
                if (match == null) {
                    batchesToUpsert.add(normalized)
                    existingBatchesById[id] = normalized
                    batchAdded++
                } else if (policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                    batchesToUpsert.add(normalized)
                    existingBatchesById[id] = normalized
                    batchUpdated++
                } else {
                    batchSkipped++
                }
            }
        }

        // 2. Customers
        val existingCustById = existing.customers.associateBy { it.id }.toMutableMap()
        val existingCustByPhone = existing.customers
            .mapNotNull { cust ->
                val pk = normalizePhoneKey(cust.phone)
                if (pk.isNotBlank()) pk to cust else null
            }
            .toMap()
            .toMutableMap()

        val customerIdRemap = HashMap<String, String>()
        val draftCustomers = linkedMapOf<String, Customer>()
        val directlyMatchedOrAddedCustomerIds = HashSet<String>()
        var custAdded = 0
        var custUpdated = 0
        var custSkipped = 0

        if (scope.includeCustomersKhata) {
            for (rawCust in incoming.customers) {
                val incId = rawCust.id.trim()
                if (incId.isBlank()) continue
                val pk = normalizePhoneKey(rawCust.phone)
                val match = existingCustById[incId]
                    ?: pk.takeIf { it.isNotBlank() }?.let { existingCustByPhone[it] }

                if (match == null) {
                    val token = rawCust.shareToken.ifBlank { KhataLinkHelper.generateShareToken() }
                    val ready = rawCust.copy(id = incId, shareToken = token, needsSync = true)
                    draftCustomers[ready.id] = ready
                    existingCustById[ready.id] = ready
                    if (pk.isNotBlank()) existingCustByPhone[pk] = ready
                    customerIdRemap[incId] = ready.id
                    directlyMatchedOrAddedCustomerIds.add(ready.id)
                    custAdded++
                } else {
                    customerIdRemap[incId] = match.id
                    if (policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                        val token = rawCust.shareToken.ifBlank { match.shareToken.ifBlank { KhataLinkHelper.generateShareToken() } }
                        val updated = rawCust.copy(
                            id = match.id,
                            shareToken = token,
                            photoUri = rawCust.photoUri.ifBlank { match.photoUri },
                            needsSync = true
                        )
                        draftCustomers[updated.id] = updated
                        existingCustById[updated.id] = updated
                        directlyMatchedOrAddedCustomerIds.add(updated.id)
                        custUpdated++
                    } else {
                        val enriched = match.copy(
                            phone = match.phone.ifBlank { rawCust.phone },
                            photoUri = match.photoUri.ifBlank { rawCust.photoUri },
                            shareToken = match.shareToken.ifBlank { rawCust.shareToken.ifBlank { KhataLinkHelper.generateShareToken() } },
                            balance = if (match.balance == 0.0 && rawCust.balance != 0.0) rawCust.balance else match.balance
                        )
                        if (enriched != match) {
                            val synced = enriched.copy(needsSync = true)
                            draftCustomers[synced.id] = synced
                            existingCustById[synced.id] = synced
                            directlyMatchedOrAddedCustomerIds.add(synced.id)
                            custUpdated++
                        } else {
                            custSkipped++
                        }
                    }
                }
            }
        }

        // 3. Suppliers
        val existingSupById = existing.suppliers.associateBy { it.id }.toMutableMap()
        val existingSupByPhone = existing.suppliers
            .mapNotNull { sup ->
                val pk = normalizePhoneKey(sup.phone)
                if (pk.isNotBlank()) pk to sup else null
            }
            .toMap()
            .toMutableMap()

        val supplierIdRemap = HashMap<String, String>()
        val draftSuppliers = linkedMapOf<String, Supplier>()
        var supAdded = 0
        var supUpdated = 0
        var supSkipped = 0

        if (scope.includeSuppliersPurchasesExpenses) {
            for (rawSup in incoming.suppliers) {
                val incId = rawSup.id.trim()
                if (incId.isBlank()) continue
                val pk = normalizePhoneKey(rawSup.phone)
                val match = existingSupById[incId]
                    ?: pk.takeIf { it.isNotBlank() }?.let { existingSupByPhone[it] }

                if (match == null) {
                    val ready = rawSup.copy(id = incId, needsSync = true)
                    draftSuppliers[ready.id] = ready
                    existingSupById[ready.id] = ready
                    if (pk.isNotBlank()) existingSupByPhone[pk] = ready
                    supplierIdRemap[incId] = ready.id
                    supAdded++
                } else {
                    supplierIdRemap[incId] = match.id
                    if (policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                        val updated = rawSup.copy(
                            id = match.id,
                            photoUri = rawSup.photoUri.ifBlank { match.photoUri },
                            needsSync = true
                        )
                        draftSuppliers[updated.id] = updated
                        existingSupById[updated.id] = updated
                        supUpdated++
                    } else {
                        val enriched = match.copy(
                            phone = match.phone.ifBlank { rawSup.phone },
                            address = match.address.ifBlank { rawSup.address },
                            gstin = match.gstin.ifBlank { rawSup.gstin },
                            notes = match.notes.ifBlank { rawSup.notes },
                            photoUri = match.photoUri.ifBlank { rawSup.photoUri },
                            balance = if (match.balance == 0.0 && rawSup.balance != 0.0) rawSup.balance else match.balance
                        )
                        if (enriched != match) {
                            val synced = enriched.copy(needsSync = true)
                            draftSuppliers[synced.id] = synced
                            existingSupById[synced.id] = synced
                            supUpdated++
                        } else {
                            supSkipped++
                        }
                    }
                }
            }
        }

        // 4. Purchases & PurchaseItems + Expenses + StockOut
        val existingPurchasesById = existing.purchases.associateBy { it.id }.toMutableMap()
        val purchasesToUpsert = ArrayList<Purchase>()
        val purchaseItemsToUpsert = ArrayList<PurchaseItem>()
        val purchaseItemsByPurchaseId = incoming.purchaseItems.groupBy { it.purchaseId }
        var purchAdded = 0
        var purchUpdated = 0
        var purchSkipped = 0

        if (scope.includeSuppliersPurchasesExpenses) {
            for (rawPurch in incoming.purchases) {
                val id = rawPurch.id.trim()
                if (id.isBlank()) continue
                val mappedSupId = supplierIdRemap[rawPurch.supplierId] ?: rawPurch.supplierId
                val normalized = rawPurch.copy(id = id, supplierId = mappedSupId, needsSync = true)
                val match = existingPurchasesById[id]
                val shouldWrite = match == null || policy == MergeConflictPolicy.OVERWRITE_MATCHES
                if (shouldWrite) {
                    purchasesToUpsert.add(normalized)
                    existingPurchasesById[id] = normalized
                    purchaseItemsByPurchaseId[id].orEmpty().forEach { item ->
                        if (item.id.isNotBlank()) {
                            purchaseItemsToUpsert.add(
                                item.copy(
                                    purchaseId = id,
                                    productId = productIdRemap[item.productId] ?: item.productId
                                )
                            )
                        }
                    }
                    if (match == null) purchAdded++ else purchUpdated++
                } else {
                    purchSkipped++
                }
            }
            // Orphan purchase items if parent purchase wasn't in incoming list
            val processedPurchaseIds = incoming.purchases.map { it.id }.toSet()
            val existingPItemIds = existing.purchaseItems.map { it.id }.toMutableSet()
            for (item in incoming.purchaseItems) {
                if (item.id.isBlank() || item.purchaseId in processedPurchaseIds) continue
                if (item.id !in existingPItemIds || policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                    purchaseItemsToUpsert.add(
                        item.copy(productId = productIdRemap[item.productId] ?: item.productId)
                    )
                    existingPItemIds.add(item.id)
                }
            }
        }

        val existingExpensesById = existing.expenses.associateBy { it.id }.toMutableMap()
        val expensesToUpsert = ArrayList<Expense>()
        var expAdded = 0
        var expUpdated = 0
        var expSkipped = 0
        if (scope.includeSuppliersPurchasesExpenses) {
            for (rawExp in incoming.expenses) {
                val id = rawExp.id.trim()
                if (id.isBlank()) continue
                val normalized = rawExp.copy(
                    id = id,
                    productId = if (rawExp.productId.isNotBlank()) {
                        productIdRemap[rawExp.productId] ?: rawExp.productId
                    } else "",
                    needsSync = true
                )
                val match = existingExpensesById[id]
                if (match == null) {
                    expensesToUpsert.add(normalized)
                    existingExpensesById[id] = normalized
                    expAdded++
                } else if (policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                    expensesToUpsert.add(normalized)
                    existingExpensesById[id] = normalized
                    expUpdated++
                } else {
                    expSkipped++
                }
            }
        }

        val existingStockOutById = existing.stockOutEntries.associateBy { it.id }.toMutableMap()
        val stockOutToUpsert = ArrayList<StockOutEntry>()
        var stockOutAdded = 0
        var stockOutUpdated = 0
        var stockOutSkipped = 0
        if (scope.includeSuppliersPurchasesExpenses) {
            for (rawSo in incoming.stockOutEntries) {
                val id = rawSo.id.trim()
                if (id.isBlank()) continue
                val normalized = rawSo.copy(
                    id = id,
                    productId = productIdRemap[rawSo.productId] ?: rawSo.productId,
                    needsSync = true
                )
                val match = existingStockOutById[id]
                if (match == null) {
                    stockOutToUpsert.add(normalized)
                    existingStockOutById[id] = normalized
                    stockOutAdded++
                } else if (policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                    stockOutToUpsert.add(normalized)
                    existingStockOutById[id] = normalized
                    stockOutUpdated++
                } else {
                    stockOutSkipped++
                }
            }
        }

        // 5. Sales, SaleItems, SaleReturns, ReturnItems
        val existingSalesById = existing.sales.associateBy { it.id }.toMutableMap()
        val salesToUpsert = ArrayList<Sale>()
        val saleItemsToUpsert = ArrayList<SaleItem>()
        val incomingItemsBySaleId = incoming.saleItems.groupBy { it.saleId }
        var saleAdded = 0
        var saleUpdated = 0
        var saleSkipped = 0

        if (scope.includeSalesHistoryLedger) {
            for (rawSale in incoming.sales) {
                val id = rawSale.id.trim()
                if (id.isBlank()) continue
                val mappedCustId = if (rawSale.customerId.isNotBlank()) {
                    customerIdRemap[rawSale.customerId] ?: rawSale.customerId
                } else ""
                val normalized = rawSale.copy(id = id, customerId = mappedCustId, needsSync = true)
                val match = existingSalesById[id]
                val shouldWrite = match == null || policy == MergeConflictPolicy.OVERWRITE_MATCHES
                if (shouldWrite) {
                    salesToUpsert.add(normalized)
                    existingSalesById[id] = normalized
                    incomingItemsBySaleId[id].orEmpty().forEach { item ->
                        if (item.id.isNotBlank()) {
                            saleItemsToUpsert.add(
                                item.copy(
                                    saleId = id,
                                    productId = productIdRemap[item.productId] ?: item.productId
                                )
                            )
                        }
                    }
                    if (match == null) saleAdded++ else saleUpdated++
                } else {
                    saleSkipped++
                }
            }
            // Orphan sale items (if any)
            val processedSaleIds = incoming.sales.map { it.id }.toSet()
            val existingSaleItemIds = existing.saleItems.map { it.id }.toMutableSet()
            for (item in incoming.saleItems) {
                if (item.id.isBlank() || item.saleId in processedSaleIds) continue
                if (item.id !in existingSaleItemIds || policy == MergeConflictPolicy.OVERWRITE_MATCHES) {
                    saleItemsToUpsert.add(
                        item.copy(productId = productIdRemap[item.productId] ?: item.productId)
                    )
                    existingSaleItemIds.add(item.id)
                }
            }
        }

        val existingReturnsById = existing.saleReturns.associateBy { it.id }.toMutableMap()
        val saleReturnsToUpsert = ArrayList<SaleReturn>()
        val returnItemsToUpsert = ArrayList<ReturnItem>()
        val incomingItemsByReturnId = incoming.returnItems.groupBy { it.returnId }
        var returnAdded = 0
        var returnUpdated = 0
        var returnSkipped = 0

        if (scope.includeSalesHistoryLedger) {
            for (rawRet in incoming.saleReturns) {
                val id = rawRet.id.trim()
                if (id.isBlank()) continue
                val mappedCustId = if (rawRet.customerId.isNotBlank()) {
                    customerIdRemap[rawRet.customerId] ?: rawRet.customerId
                } else ""
                val normalized = rawRet.copy(id = id, customerId = mappedCustId, needsSync = true)
                val match = existingReturnsById[id]
                val shouldWrite = match == null || policy == MergeConflictPolicy.OVERWRITE_MATCHES
                if (shouldWrite) {
                    saleReturnsToUpsert.add(normalized)
                    existingReturnsById[id] = normalized
                    incomingItemsByReturnId[id].orEmpty().forEach { item ->
                        if (item.id.isNotBlank()) {
                            returnItemsToUpsert.add(
                                item.copy(
                                    returnId = id,
                                    productId = productIdRemap[item.productId] ?: item.productId
                                )
                            )
                        }
                    }
                    if (match == null) returnAdded++ else returnUpdated++
                } else {
                    returnSkipped++
                }
            }
        }

        // 6. Ledger Entries (include customer ledger entries if Sales+Ledger OR Customers+Khata selected;
        //    include supplier ledger entries if Suppliers/Purchases OR Sales+Ledger selected)
        val existingLedgerById = existing.ledgerEntries.associateBy { it.id }.toMutableMap()
        val ledgerToUpsert = ArrayList<LedgerEntry>()
        val touchedCustomerIds = HashSet<String>(directlyMatchedOrAddedCustomerIds)
        val touchedSupplierIds = HashSet<String>(draftSuppliers.keys)
        var ledgerAdded = 0
        var ledgerUpdated = 0
        var ledgerSkipped = 0

        for (rawEntry in incoming.ledgerEntries) {
            val id = rawEntry.id.trim()
            if (id.isBlank()) continue
            val isSupplierEntry = rawEntry.partyType.equals("SUPPLIER", ignoreCase = true)
            val shouldIncludeEntry = if (isSupplierEntry) {
                scope.includeSalesHistoryLedger || scope.includeSuppliersPurchasesExpenses
            } else {
                scope.includeSalesHistoryLedger || scope.includeCustomersKhata
            }
            if (!shouldIncludeEntry) continue

            val mappedPartyId = if (isSupplierEntry) {
                supplierIdRemap[rawEntry.partyId] ?: rawEntry.partyId
            } else {
                customerIdRemap[rawEntry.partyId] ?: rawEntry.partyId
            }
            val normalized = rawEntry.copy(id = id, partyId = mappedPartyId, needsSync = true)
            val match = existingLedgerById[id]
            val shouldWrite = match == null || policy == MergeConflictPolicy.OVERWRITE_MATCHES
            if (shouldWrite) {
                ledgerToUpsert.add(normalized)
                existingLedgerById[id] = normalized
                if (mappedPartyId.isNotBlank()) {
                    if (isSupplierEntry) touchedSupplierIds.add(mappedPartyId)
                    else touchedCustomerIds.add(mappedPartyId)
                }
                if (match == null) ledgerAdded++ else ledgerUpdated++
            } else {
                ledgerSkipped++
            }
        }

        // 7. Reconcile Customer & Supplier balances from combined ledger history
        val allCombinedLedger = existingLedgerById.values.toList()
        val finalCustomers = ArrayList<Customer>()
        for (custId in touchedCustomerIds) {
            val baseCust = draftCustomers[custId] ?: existingCustById[custId] ?: continue
            val custLedger = allCombinedLedger.filter {
                it.partyId == custId && (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
            }
            val finalCust = if (custLedger.isNotEmpty()) {
                val calcBal = LedgerCalculator.calculateCustomerBalance(custId, custLedger)
                baseCust.copy(balance = calcBal, needsSync = true)
            } else {
                baseCust.copy(needsSync = true)
            }
            finalCustomers.add(finalCust)
        }

        val finalSuppliers = ArrayList<Supplier>()
        for (supId in touchedSupplierIds) {
            val baseSup = draftSuppliers[supId] ?: existingSupById[supId] ?: continue
            val supLedger = allCombinedLedger.filter {
                it.partyId == supId && it.partyType.equals("SUPPLIER", ignoreCase = true)
            }
            val finalSup = if (supLedger.isNotEmpty()) {
                val calcBal = LedgerCalculator.calculateSupplierBalance(supId, supLedger)
                baseSup.copy(balance = calcBal, needsSync = true)
            } else {
                baseSup.copy(needsSync = true)
            }
            finalSuppliers.add(finalSup)
        }

        // 8. Category union merge
        val incomingCats = if (scope.includeInventory) {
            CategoryPolicy.deduplicateCaseInsensitive(
                incoming.productCategories + incoming.products.mapNotNull {
                    it.category.trim().takeIf { c -> c.isNotEmpty() }
                }
            )
        } else {
            emptyList()
        }
        val existingCatKeys = existing.productCategories.map { it.lowercase(Locale.ROOT) }.toSet()
        val newlyAddedCats = incomingCats.filter { it.lowercase(Locale.ROOT) !in existingCatKeys }
        val mergedCategories = CategoryPolicy.deduplicateCaseInsensitive(existing.productCategories + incomingCats)

        return MergeExecutionPlan(
            productsToUpsert = productsToUpsert,
            batchesToUpsert = batchesToUpsert,
            customersToUpsert = finalCustomers,
            ledgerEntriesToUpsert = ledgerToUpsert,
            suppliersToUpsert = finalSuppliers,
            purchasesToUpsert = purchasesToUpsert,
            purchaseItemsToUpsert = purchaseItemsToUpsert,
            salesToUpsert = salesToUpsert,
            saleItemsToUpsert = saleItemsToUpsert,
            saleReturnsToUpsert = saleReturnsToUpsert,
            returnItemsToUpsert = returnItemsToUpsert,
            stockOutToUpsert = stockOutToUpsert,
            expensesToUpsert = expensesToUpsert,
            mergedCategories = mergedCategories,
            categoriesChanged = newlyAddedCats.isNotEmpty(),
            summary = MergeSummaryReport(
                sourceLabel = incoming.sourceLabel,
                policy = policy,
                products = MergeEntityStats(prodAdded, prodUpdated, prodSkipped),
                batches = MergeEntityStats(batchAdded, batchUpdated, batchSkipped),
                customers = MergeEntityStats(custAdded, custUpdated, custSkipped),
                ledgerEntries = MergeEntityStats(ledgerAdded, ledgerUpdated, ledgerSkipped),
                suppliers = MergeEntityStats(supAdded, supUpdated, supSkipped),
                purchases = MergeEntityStats(purchAdded, purchUpdated, purchSkipped),
                expenses = MergeEntityStats(expAdded, expUpdated, expSkipped),
                stockOutEntries = MergeEntityStats(stockOutAdded, stockOutUpdated, stockOutSkipped),
                sales = MergeEntityStats(saleAdded, saleUpdated, saleSkipped),
                saleReturns = MergeEntityStats(returnAdded, returnUpdated, returnSkipped),
                newCategoriesAdded = newlyAddedCats
            )
        )
    }

    private fun enrichBlankProductFields(existing: Product, incoming: Product): Product {
        return existing.copy(
            nameEn = existing.nameEn.ifBlank { incoming.nameEn },
            nameBn = existing.nameBn.ifBlank { incoming.nameBn },
            category = existing.category.ifBlank { incoming.category },
            unitType = if ((existing.unitType.isBlank() || existing.unitType == "piece") && incoming.unitType.isNotBlank()) {
                incoming.unitType
            } else existing.unitType,
            costPrice = if (existing.costPrice <= 0.0 && incoming.costPrice > 0.0) incoming.costPrice else existing.costPrice,
            sellingPrice = if (existing.sellingPrice <= 0.0 && incoming.sellingPrice > 0.0) incoming.sellingPrice else existing.sellingPrice,
            currentStock = if (existing.currentStock <= 0.0 && incoming.currentStock > 0.0) incoming.currentStock else existing.currentStock,
            barcode = existing.barcode.ifBlank { incoming.barcode },
            secondaryUnitType = existing.secondaryUnitType.ifBlank { incoming.secondaryUnitType },
            secondaryUnitRatio = if (existing.secondaryUnitRatio <= 0.0 && incoming.secondaryUnitRatio > 0.0) incoming.secondaryUnitRatio else existing.secondaryUnitRatio,
            imageUri = existing.imageUri.ifBlank { incoming.imageUri },
            expiryDate = existing.expiryDate.ifBlank { incoming.expiryDate },
            wholesalePrice = if (existing.wholesalePrice <= 0.0 && incoming.wholesalePrice > 0.0) incoming.wholesalePrice else existing.wholesalePrice,
            wholesaleMinQty = if (existing.wholesaleMinQty <= 0.0 && incoming.wholesaleMinQty > 0.0) incoming.wholesaleMinQty else existing.wholesaleMinQty,
            piecesPerBox = if (existing.piecesPerBox <= 0 && incoming.piecesPerBox > 0) incoming.piecesPerBox else existing.piecesPerBox,
            boxPrice = if (existing.boxPrice <= 0.0 && incoming.boxPrice > 0.0) incoming.boxPrice else existing.boxPrice,
            boxMrp = if (existing.boxMrp <= 0.0 && incoming.boxMrp > 0.0) incoming.boxMrp else existing.boxMrp,
            mrp = if (existing.mrp <= 0.0 && incoming.mrp > 0.0) incoming.mrp else existing.mrp,
            barcodeVariantsJson = if (existing.barcodeVariantsJson == "[]" || existing.barcodeVariantsJson.isBlank()) {
                incoming.barcodeVariantsJson.ifBlank { "[]" }
            } else {
                existing.barcodeVariantsJson
            },
            bulkUnitType = existing.bulkUnitType.ifBlank { incoming.bulkUnitType },
            bulkQuantity = if (existing.bulkQuantity <= 0.0 && incoming.bulkQuantity > 0.0) incoming.bulkQuantity else existing.bulkQuantity,
            bulkPrice = if (existing.bulkPrice <= 0.0 && incoming.bulkPrice > 0.0) incoming.bulkPrice else existing.bulkPrice
        )
    }
}
