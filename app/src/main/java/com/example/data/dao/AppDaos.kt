package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.CashBalancesEntity
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.Offer
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.RewardCoupon
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockOutEntry
import com.example.data.model.StockTransfer
import com.example.data.model.Supplier
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products WHERE isDeleted = 0 ORDER BY nameEn ASC")
    fun getAllProducts(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getProductById(id: String): Product?

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductByIdIncludingDeleted(id: String): Product?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND isDeleted = 0 LIMIT 1")
    suspend fun getProductByBarcode(barcode: String): Product?

    @Query("SELECT * FROM products WHERE isDeleted = 0 AND lowStockDismissed = 0 AND currentStock <= lowStockThreshold ORDER BY currentStock ASC")
    fun getLowStockProducts(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getProductsNeedingSync(): List<Product>

    @Query("SELECT * FROM products WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedProductsNeedingSync(): List<Product>

    @Query("SELECT id FROM products WHERE isDeleted = 1")
    suspend fun getDeletedProductIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM products WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(products: List<Product>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: Product)

    @Update
    suspend fun updateProduct(product: Product)

    @Query("UPDATE products SET isDeleted = 1, deletedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteProduct(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProductById(id: String)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProductFromSync(id: String)

    @Query("SELECT COUNT(*) FROM products WHERE isDeleted = 0")
    suspend fun getProductCount(): Int

    @Query("SELECT * FROM products WHERE isDeleted = 0")
    suspend fun getAllProductsSync(): List<Product>

    @Query("SELECT * FROM products WHERE id IN (:ids) AND isDeleted = 0")
    suspend fun getProductsByIds(ids: List<String>): List<Product>

    @Query("SELECT id FROM products WHERE isDeleted = 0 AND LENGTH(imageUri) > :maxChars")
    suspend fun getProductIdsWithOversizedImage(maxChars: Int): List<String>

    @Query("SELECT imageUri FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductImageUriById(id: String): String?

    @Query("UPDATE products SET imageUri = :newImageUri WHERE id = :id")
    suspend fun updateProductImageUri(id: String, newImageUri: String)

    @Query("UPDATE products SET imageUri = '' WHERE LENGTH(imageUri) > :hardLimitChars")
    suspend fun clearCorruptOversizedProductImages(hardLimitChars: Int): Int

    @Query("SELECT id FROM products WHERE isDeleted = 0 AND needsSync = 0")
    suspend fun getSyncedProductIds(): List<String>

    @Query("DELETE FROM products WHERE id IN (:ids)")
    suspend fun deleteProductsByIds(ids: List<String>)

    @Query("DELETE FROM products WHERE id IN (:ids)")
    suspend fun deleteProductsByIdsFromSync(ids: List<String>)

    @Query("UPDATE products SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllProductsNeedsSync(): Int

    @Query("DELETE FROM products")
    suspend fun deleteAllProducts()
}

@Dao
interface ProductBatchDao {
    @Query("SELECT * FROM product_batches ORDER BY expiryDate ASC")
    fun getAllBatches(): Flow<List<ProductBatch>>

    @Query("SELECT * FROM product_batches ORDER BY expiryDate ASC")
    suspend fun getAllBatchesSync(): List<ProductBatch>

    @Query("SELECT * FROM product_batches WHERE productId = :productId ORDER BY expiryDate ASC")
    fun getBatchesForProduct(productId: String): Flow<List<ProductBatch>>

    @Query("SELECT * FROM product_batches WHERE productId = :productId ORDER BY expiryDate ASC")
    suspend fun getBatchesForProductSync(productId: String): List<ProductBatch>

    @Query("SELECT * FROM product_batches WHERE id = :id LIMIT 1")
    suspend fun getBatchById(id: String): ProductBatch?

    @Query("SELECT * FROM product_batches WHERE needsSync = 1")
    suspend fun getBatchesNeedingSync(): List<ProductBatch>

    @Query("SELECT COUNT(*) FROM product_batches WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(batch: ProductBatch)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatches(batches: List<ProductBatch>)

    @Query("DELETE FROM product_batches WHERE id = :id")
    suspend fun deleteBatchById(id: String)

    @Query("DELETE FROM product_batches WHERE productId = :productId")
    suspend fun deleteBatchesForProduct(productId: String)

    @Query("SELECT COUNT(*) FROM product_batches")
    suspend fun getBatchCount(): Int

    @Query("SELECT id FROM product_batches WHERE needsSync = 0")
    suspend fun getSyncedBatchIds(): List<String>

    @Query("DELETE FROM product_batches WHERE id IN (:ids)")
    suspend fun deleteBatchesByIds(ids: List<String>)

    @Query("UPDATE product_batches SET needsSync = 1")
    suspend fun markAllBatchesNeedsSync(): Int

    @Query("SELECT * FROM product_batches WHERE productId IN (:productIds)")
    suspend fun getBatchesForProducts(productIds: List<String>): List<ProductBatch>

    @Query("SELECT * FROM product_batches WHERE id LIKE :idPrefix || '%'")
    suspend fun getBatchesByIdPrefix(idPrefix: String): List<ProductBatch>

    @Query("DELETE FROM product_batches")
    suspend fun deleteAllBatches()
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE isDeleted = 0 ORDER BY name ASC")
    fun getAllCustomers(): Flow<List<Customer>>

    @Query("SELECT * FROM customers WHERE isDeleted = 0 ORDER BY name ASC")
    suspend fun getAllCustomersSync(): List<Customer>

    @Query("SELECT * FROM customers WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getCustomerById(id: String): Customer?

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerByIdIncludingDeleted(id: String): Customer?

    @Query("SELECT * FROM customers WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getCustomersNeedingSync(): List<Customer>

    @Query("SELECT * FROM customers WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedCustomersNeedingSync(): List<Customer>

    @Query("SELECT id FROM customers WHERE isDeleted = 1")
    suspend fun getDeletedCustomerIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM customers WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: Customer)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomers(customers: List<Customer>)

    @Query("UPDATE customers SET isDeleted = 1, deletedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteCustomer(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun deleteCustomerById(id: String)

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun deleteCustomerFromSync(id: String)

    @Query("SELECT * FROM customers WHERE shareToken = :token AND isDeleted = 0 LIMIT 1")
    suspend fun getCustomerByShareToken(token: String): Customer?

    @Query("SELECT COUNT(*) FROM customers WHERE isDeleted = 0")
    suspend fun getCustomerCount(): Int

    @Query("SELECT id FROM customers WHERE isDeleted = 0 AND needsSync = 0")
    suspend fun getSyncedCustomerIds(): List<String>

    @Query("DELETE FROM customers WHERE id IN (:ids)")
    suspend fun deleteCustomersByIds(ids: List<String>)

    @Query("DELETE FROM customers WHERE id IN (:ids)")
    suspend fun deleteCustomersByIdsFromSync(ids: List<String>)

    @Query("UPDATE customers SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllCustomersNeedsSync(): Int

    @Query("UPDATE customers SET dontSendSms = :dontSendSms WHERE id = :id")
    suspend fun updateCustomerDontSendSms(id: String, dontSendSms: Boolean)

    @Query("DELETE FROM customers")
    suspend fun deleteAllCustomers()
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun getAllSuppliers(): Flow<List<Supplier>>

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    suspend fun getAllSuppliersSync(): List<Supplier>

    @Query("SELECT * FROM suppliers WHERE id = :id LIMIT 1")
    suspend fun getSupplierById(id: String): Supplier?

    @Query("SELECT * FROM suppliers WHERE needsSync = 1")
    suspend fun getSuppliersNeedingSync(): List<Supplier>

    @Query("SELECT COUNT(*) FROM suppliers WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplier(supplier: Supplier)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuppliers(suppliers: List<Supplier>)

    @Query("DELETE FROM suppliers WHERE id = :id")
    suspend fun deleteSupplierById(id: String)

    @Query("SELECT id FROM suppliers WHERE needsSync = 0")
    suspend fun getSyncedSupplierIds(): List<String>

    @Query("DELETE FROM suppliers WHERE id IN (:ids)")
    suspend fun deleteSuppliersByIds(ids: List<String>)

    @Query("UPDATE suppliers SET needsSync = 1")
    suspend fun markAllSuppliersNeedsSync(): Int

    @Query("DELETE FROM suppliers")
    suspend fun deleteAllSuppliers()
}

@Dao
interface SaleDao {
    @Query("SELECT * FROM sales WHERE isDeleted = 0 ORDER BY datetime DESC")
    fun getAllSales(): Flow<List<Sale>>

    @Query("SELECT * FROM sales WHERE isDeleted = 0 ORDER BY datetime DESC")
    suspend fun getAllSalesSync(): List<Sale>

    @Query("SELECT * FROM sales WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getSaleById(id: String): Sale?

    @Query("SELECT * FROM sales WHERE id = :id LIMIT 1")
    suspend fun getSaleByIdIncludingDeleted(id: String): Sale?

    @Query("SELECT * FROM sales WHERE isDeleted = 0 AND (isHeld = 1 OR paymentMode = 'HOLD') ORDER BY datetime DESC")
    fun getHeldSales(): Flow<List<Sale>>

    @Query("SELECT * FROM sales WHERE isDeleted = 0 AND (isHeld = 1 OR paymentMode = 'HOLD') ORDER BY datetime DESC")
    suspend fun getAllHeldSalesSync(): List<Sale>

    @Query("SELECT * FROM sales WHERE isDeleted = 0 AND needsSync = 1 AND isHeld = 0 AND paymentMode != 'HOLD'")
    suspend fun getCompletedSalesNeedingSync(): List<Sale>

    @Query("SELECT * FROM sales WHERE isDeleted = 0 AND (isHeld = 1 OR paymentMode = 'HOLD') AND needsSync = 1")
    suspend fun getHeldSalesNeedingSync(): List<Sale>

    @Query("SELECT * FROM sales WHERE isDeleted = 1 AND needsSync = 1 ORDER BY deletedAt ASC")
    suspend fun getDeletedSalesNeedingSync(): List<Sale>

    @Query("SELECT id FROM sales WHERE isDeleted = 1")
    suspend fun getDeletedSaleIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM sales WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSale(sale: Sale)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSales(sales: List<Sale>)

    @Query("UPDATE sales SET isDeleted = 1, deletedAt = :deletedAt, needsSync = 1 WHERE id = :saleId")
    suspend fun softDeleteSale(saleId: String, deletedAt: Long)

    @Query("DELETE FROM sales WHERE id = :id")
    suspend fun deleteSaleById(id: String)

    /**
     * Hard-deletes a local sale row strictly from cloud sync confirmation or a remote
     * REMOVED / isDeleted = true event. Never marks needsSync = 1 or triggers re-upload.
     */
    @Query("DELETE FROM sales WHERE id = :id")
    suspend fun deleteSaleFromSync(id: String)

    /**
     * Batch hard-delete of local sale rows strictly from cloud sync reconciliation.
     * Never marks needsSync = 1 or triggers re-upload.
     */
    @Query("DELETE FROM sales WHERE id IN (:ids)")
    suspend fun deleteSalesByIdsFromSync(ids: List<String>)

    @Query("SELECT COUNT(*) FROM sales WHERE isDeleted = 0 AND isHeld = 0 AND paymentMode != 'HOLD'")
    suspend fun getSaleCount(): Int

    @Query("SELECT id FROM sales WHERE isDeleted = 0 AND needsSync = 0 AND isHeld = 0 AND paymentMode != 'HOLD'")
    suspend fun getSyncedNonHeldSaleIds(): List<String>

    @Query("SELECT id FROM sales WHERE isDeleted = 0 AND needsSync = 0 AND isHeld = 0 AND paymentMode != 'HOLD' AND datetime >= :sinceMillis")
    suspend fun getSyncedNonHeldSaleIdsSince(sinceMillis: Long): List<String>

    @Query("SELECT id FROM sales WHERE isDeleted = 0 AND (isHeld = 1 OR paymentMode = 'HOLD') AND needsSync = 0")
    suspend fun getSyncedHeldSaleIds(): List<String>

    @Query("SELECT id FROM sales WHERE isDeleted = 0 AND (isHeld = 1 OR paymentMode = 'HOLD')")
    suspend fun getHeldSaleIdsSync(): List<String>

    @Query("DELETE FROM sales WHERE id IN (:ids)")
    suspend fun deleteSalesByIds(ids: List<String>)

    @Query("UPDATE sales SET needsSync = 1 WHERE isDeleted = 0 AND isHeld = 0 AND paymentMode != 'HOLD'")
    suspend fun markAllNonHeldSalesNeedsSync(): Int

    @Query("UPDATE sales SET needsSync = 1 WHERE isDeleted = 0 AND (isHeld = 1 OR paymentMode = 'HOLD')")
    suspend fun markAllHeldSalesNeedsSync(): Int

    @Query("SELECT * FROM sales WHERE isDeleted = 0 AND isHeld = 0 AND paymentMode != 'HOLD' AND datetime >= :startMs AND datetime < :endMs ORDER BY datetime DESC")
    suspend fun getCompletedSalesBetweenSync(startMs: Long, endMs: Long): List<Sale>

    @Query("UPDATE sales SET publicBillToken = :token, billLinkSharedAtMs = :sharedAtMs, needsSync = 1 WHERE id = :saleId")
    suspend fun updatePublicBillMetadata(saleId: String, token: String, sharedAtMs: Long)

    @Query("UPDATE sales SET billLinkSharedAtMs = :sharedAtMs, needsSync = 1 WHERE id = :saleId")
    suspend fun updateBillLinkSharedAt(saleId: String, sharedAtMs: Long)

    @Query("UPDATE sales SET duplicateDismissed = :dismissed, needsSync = 1 WHERE id = :saleId")
    suspend fun updateDuplicateDismissed(saleId: String, dismissed: Boolean = true)

    @Query("UPDATE sales SET needsSync = 0 WHERE id = :saleId")
    suspend fun markSaleSynced(saleId: String)

    @Query("DELETE FROM sales")
    suspend fun deleteAllSales()
}

@Dao
interface SaleItemDao {
    @Query("SELECT * FROM sale_items WHERE saleId = :saleId AND NOT EXISTS (SELECT 1 FROM sales s WHERE s.id = sale_items.saleId AND s.isDeleted = 1)")
    fun getItemsForSale(saleId: String): Flow<List<SaleItem>>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId AND NOT EXISTS (SELECT 1 FROM sales s WHERE s.id = sale_items.saleId AND s.isDeleted = 1)")
    suspend fun getItemsForSaleSync(saleId: String): List<SaleItem>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getItemsForSaleIncludingDeletedSync(saleId: String): List<SaleItem>

    @Query("SELECT * FROM sale_items WHERE NOT EXISTS (SELECT 1 FROM sales s WHERE s.id = sale_items.saleId AND s.isDeleted = 1)")
    fun getAllSaleItems(): Flow<List<SaleItem>>

    @Query("SELECT * FROM sale_items WHERE saleId IN (:saleIds) AND NOT EXISTS (SELECT 1 FROM sales s WHERE s.id = sale_items.saleId AND s.isDeleted = 1)")
    suspend fun getItemsForSaleIdsSync(saleIds: List<String>): List<SaleItem>

    @Query("SELECT * FROM sale_items WHERE NOT EXISTS (SELECT 1 FROM sales s WHERE s.id = sale_items.saleId AND s.isDeleted = 1)")
    suspend fun getAllSaleItemsSync(): List<SaleItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaleItems(items: List<SaleItem>)

    @Query("DELETE FROM sale_items WHERE saleId = :saleId")
    suspend fun deleteItemsForSale(saleId: String)

    /**
     * Removes local sale items strictly from cloud sync confirmation or remote deletion.
     * Never triggers re-upload.
     */
    @Query("DELETE FROM sale_items WHERE saleId = :saleId")
    suspend fun deleteItemsForSaleFromSync(saleId: String)

    @Query("DELETE FROM sale_items WHERE id IN (:ids)")
    suspend fun deleteSaleItemsByIds(ids: List<String>)

    @Query("DELETE FROM sale_items")
    suspend fun deleteAllSaleItems()
}

@Dao
interface SaleReturnDao {
    @Query("SELECT * FROM sale_returns ORDER BY datetime DESC")
    fun getAllReturns(): Flow<List<SaleReturn>>

    @Query("SELECT * FROM sale_returns ORDER BY datetime DESC")
    suspend fun getAllReturnsSync(): List<SaleReturn>

    @Query("SELECT * FROM sale_returns WHERE id = :id LIMIT 1")
    suspend fun getReturnById(id: String): SaleReturn?

    @Query("SELECT * FROM sale_returns WHERE needsSync = 1")
    suspend fun getReturnsNeedingSync(): List<SaleReturn>

    @Query("SELECT COUNT(*) FROM sale_returns WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReturn(saleReturn: SaleReturn)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReturns(returns: List<SaleReturn>)

    @Query("DELETE FROM sale_returns WHERE id = :id")
    suspend fun deleteReturnById(id: String)

    @Query("SELECT id FROM sale_returns WHERE needsSync = 0")
    suspend fun getSyncedReturnIds(): List<String>

    @Query("SELECT id FROM sale_returns WHERE needsSync = 0 AND datetime >= :sinceMillis")
    suspend fun getSyncedReturnIdsSince(sinceMillis: Long): List<String>

    @Query("DELETE FROM sale_returns WHERE id IN (:ids)")
    suspend fun deleteReturnsByIds(ids: List<String>)

    @Query("UPDATE sale_returns SET needsSync = 1")
    suspend fun markAllReturnsNeedsSync(): Int

    @Query("DELETE FROM sale_returns")
    suspend fun deleteAllReturns()
}

@Dao
interface ReturnItemDao {
    @Query("SELECT * FROM return_items")
    fun getAllReturnItems(): Flow<List<ReturnItem>>

    @Query("SELECT * FROM return_items")
    suspend fun getAllReturnItemsSync(): List<ReturnItem>

    @Query("SELECT * FROM return_items WHERE returnId = :returnId")
    fun getItemsForReturn(returnId: String): Flow<List<ReturnItem>>

    @Query("SELECT * FROM return_items WHERE returnId = :returnId")
    suspend fun getItemsForReturnSync(returnId: String): List<ReturnItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReturnItems(items: List<ReturnItem>)

    @Query("DELETE FROM return_items WHERE returnId = :returnId")
    suspend fun deleteItemsForReturn(returnId: String)

    @Query("DELETE FROM return_items WHERE id IN (:ids)")
    suspend fun deleteReturnItemsByIds(ids: List<String>)

    @Query("DELETE FROM return_items")
    suspend fun deleteAllReturnItems()
}

@Dao
interface StockOutDao {
    @Query("SELECT * FROM stock_out_entries ORDER BY datetime DESC")
    fun getAllStockOutEntries(): Flow<List<StockOutEntry>>

    @Query("SELECT * FROM stock_out_entries ORDER BY datetime DESC")
    suspend fun getAllStockOutSync(): List<StockOutEntry>

    @Query("SELECT * FROM stock_out_entries WHERE id = :id LIMIT 1")
    suspend fun getStockOutById(id: String): StockOutEntry?

    @Query("SELECT * FROM stock_out_entries WHERE needsSync = 1")
    suspend fun getStockOutNeedingSync(): List<StockOutEntry>

    @Query("SELECT COUNT(*) FROM stock_out_entries WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockOut(entry: StockOutEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockOuts(entries: List<StockOutEntry>)

    @Query("DELETE FROM stock_out_entries WHERE id = :id")
    suspend fun deleteStockOutById(id: String)

    @Query("SELECT id FROM stock_out_entries WHERE needsSync = 0")
    suspend fun getSyncedStockOutIds(): List<String>

    @Query("SELECT id FROM stock_out_entries WHERE needsSync = 0 AND datetime >= :sinceMillis")
    suspend fun getSyncedStockOutIdsSince(sinceMillis: Long): List<String>

    @Query("DELETE FROM stock_out_entries WHERE id IN (:ids)")
    suspend fun deleteStockOutsByIds(ids: List<String>)

    @Query("UPDATE stock_out_entries SET needsSync = 1")
    suspend fun markAllStockOutsNeedsSync(): Int

    @Query("DELETE FROM stock_out_entries")
    suspend fun deleteAllStockOuts()
}

@Dao
interface PurchaseDao {
    @Query("SELECT * FROM purchases ORDER BY datetime DESC")
    fun getAllPurchases(): Flow<List<Purchase>>

    @Query("SELECT * FROM purchases ORDER BY datetime DESC")
    suspend fun getAllPurchasesSync(): List<Purchase>

    @Query("SELECT id FROM purchases")
    suspend fun getAllPurchaseIdsSync(): List<String>

    @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
    suspend fun getPurchaseById(id: String): Purchase?

    @Query("SELECT * FROM purchases WHERE supplierId = :supplierId ORDER BY datetime DESC")
    fun getPurchasesForSupplier(supplierId: String): Flow<List<Purchase>>

    @Query("SELECT * FROM purchases WHERE needsSync = 1")
    suspend fun getPurchasesNeedingSync(): List<Purchase>

    @Query("SELECT COUNT(*) FROM purchases WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchase(purchase: Purchase)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchases(purchases: List<Purchase>)

    @Query("DELETE FROM purchases WHERE id = :id")
    suspend fun deletePurchaseById(id: String)

    @Query("SELECT id FROM purchases WHERE needsSync = 0")
    suspend fun getSyncedPurchaseIds(): List<String>

    @Query("SELECT id FROM purchases WHERE needsSync = 0 AND datetime >= :sinceMillis")
    suspend fun getSyncedPurchaseIdsSince(sinceMillis: Long): List<String>

    @Query("DELETE FROM purchases WHERE id IN (:ids)")
    suspend fun deletePurchasesByIds(ids: List<String>)

    @Query("UPDATE purchases SET billPhotosJson = '[]' WHERE LENGTH(billPhotosJson) > :hardLimitChars")
    suspend fun clearCorruptOversizedPurchasePhotos(hardLimitChars: Int): Int

    @Query("UPDATE purchases SET needsSync = 1")
    suspend fun markAllPurchasesNeedsSync(): Int

    @Query("DELETE FROM purchases")
    suspend fun deleteAllPurchases()
}

@Dao
interface PurchaseItemDao {
    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    fun getItemsForPurchase(purchaseId: String): Flow<List<PurchaseItem>>

    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getItemsForPurchaseSync(purchaseId: String): List<PurchaseItem>

    @Query("SELECT * FROM purchase_items")
    fun getAllPurchaseItems(): Flow<List<PurchaseItem>>

    @Query("SELECT * FROM purchase_items")
    suspend fun getAllPurchaseItemsSync(): List<PurchaseItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseItems(items: List<PurchaseItem>)

    @Query("DELETE FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun deleteItemsForPurchase(purchaseId: String)

    @Query("DELETE FROM purchase_items WHERE id IN (:ids)")
    suspend fun deletePurchaseItemsByIds(ids: List<String>)

    @Query("DELETE FROM purchase_items")
    suspend fun deleteAllPurchaseItems()
}

@Dao
interface LedgerDao {
    @Query("SELECT * FROM ledger_entries WHERE isDeleted = 0 ORDER BY datetime DESC")
    fun getAllLedgerEntries(): Flow<List<LedgerEntry>>

    @Query("SELECT * FROM ledger_entries WHERE partyId = :partyId AND isDeleted = 0 ORDER BY datetime DESC")
    fun getEntriesForParty(partyId: String): Flow<List<LedgerEntry>>

    @Query("SELECT * FROM ledger_entries WHERE partyId = :partyId AND isDeleted = 0 ORDER BY datetime ASC")
    suspend fun getEntriesForPartySync(partyId: String): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries WHERE partyId = :partyId ORDER BY datetime ASC")
    suspend fun getAllEntriesForPartyIncludingDeletedSync(partyId: String): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries WHERE isDeleted = 0 ORDER BY datetime ASC")
    suspend fun getAllLedgerEntriesSync(): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getLedgerEntriesNeedingSync(): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedLedgerEntriesNeedingSync(): List<LedgerEntry>

    @Query("SELECT id FROM ledger_entries WHERE isDeleted = 1")
    suspend fun getDeletedLedgerEntryIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM ledger_entries WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLedgerEntry(entry: LedgerEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLedgerEntries(entries: List<LedgerEntry>)

    @Query("SELECT * FROM ledger_entries WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getLedgerEntryById(id: String): LedgerEntry?

    @Query("SELECT * FROM ledger_entries WHERE id = :id LIMIT 1")
    suspend fun getLedgerEntryByIdIncludingDeleted(id: String): LedgerEntry?

    @Query("SELECT * FROM ledger_entries WHERE referenceId = :referenceId AND isDeleted = 0")
    suspend fun getEntriesByReferenceId(referenceId: String): List<LedgerEntry>

    @Query("UPDATE ledger_entries SET isDeleted = 1, deletedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteLedgerEntry(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("UPDATE ledger_entries SET isDeleted = 1, deletedAt = :deletedAt, needsSync = 1 WHERE referenceId = :referenceId")
    suspend fun softDeleteLedgerEntriesByReferenceId(referenceId: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM ledger_entries WHERE referenceId = :referenceId")
    suspend fun deleteEntriesByReferenceId(referenceId: String)

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteLedgerEntryById(id: String)

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteLedgerEntryFromSync(id: String)

    @Query("SELECT id FROM ledger_entries WHERE isDeleted = 0 AND needsSync = 0")
    suspend fun getSyncedLedgerEntryIds(): List<String>

    @Query("SELECT id FROM ledger_entries WHERE isDeleted = 0 AND needsSync = 0 AND datetime >= :sinceMillis")
    suspend fun getSyncedLedgerEntryIdsSince(sinceMillis: Long): List<String>

    @Query("DELETE FROM ledger_entries WHERE id IN (:ids)")
    suspend fun deleteLedgerEntriesByIds(ids: List<String>)

    @Query("DELETE FROM ledger_entries WHERE id IN (:ids)")
    suspend fun deleteLedgerEntriesByIdsFromSync(ids: List<String>)

    @Query("UPDATE ledger_entries SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllLedgerEntriesNeedsSync(): Int

    @Query("UPDATE ledger_entries SET smsStatus = :status, smsSentAt = :sentAt WHERE id = :id")
    suspend fun updateLedgerEntrySmsStatus(id: String, status: String, sentAt: Long)

    @Query("UPDATE ledger_entries SET smsStatus = :status, smsError = :error, smsSentAt = :sentAt WHERE id = :id")
    suspend fun updateLedgerEntrySmsResult(id: String, status: String, error: String, sentAt: Long)

    @Query("UPDATE ledger_entries SET smsStatus = :status, smsError = :error, smsSentAt = :sentAt WHERE id IN (:ids)")
    suspend fun updateLedgerEntriesSmsResult(ids: List<String>, status: String, error: String, sentAt: Long)

    @Query("UPDATE ledger_entries SET smsRetryCount = :retryCount WHERE id IN (:ids)")
    suspend fun updateLedgerEntriesSmsRetryCount(ids: List<String>, retryCount: Int)

    @Query("SELECT * FROM ledger_entries WHERE isDeleted = 0 AND (partyType = 'CUSTOMER' OR partyType = '') AND UPPER(smsStatus) = 'FAILED' ORDER BY datetime DESC")
    suspend fun getFailedSmsLedgerEntriesSync(): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries WHERE isDeleted = 0 AND partyId = :customerId AND (partyType = 'CUSTOMER' OR partyType = '') AND UPPER(smsStatus) = 'FAILED' ORDER BY datetime DESC")
    suspend fun getFailedSmsLedgerEntriesForCustomerSync(customerId: String): List<LedgerEntry>

    @Query("DELETE FROM ledger_entries")
    suspend fun deleteAllLedgerEntries()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY date DESC")
    fun getAllExpenses(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses ORDER BY date DESC")
    suspend fun getAllExpensesSync(): List<Expense>

    @Query("SELECT * FROM expenses WHERE id = :id LIMIT 1")
    suspend fun getExpenseById(id: String): Expense?

    @Query("SELECT * FROM expenses WHERE stockMovementId = :stockMovementId LIMIT 1")
    suspend fun getExpenseByStockMovementId(stockMovementId: String): Expense?

    @Query("SELECT * FROM expenses WHERE needsSync = 1")
    suspend fun getExpensesNeedingSync(): List<Expense>

    @Query("SELECT COUNT(*) FROM expenses WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: Expense)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpenses(expenses: List<Expense>)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpenseById(id: String)

    @Query("SELECT id FROM expenses WHERE needsSync = 0")
    suspend fun getSyncedExpenseIds(): List<String>

    @Query("DELETE FROM expenses WHERE id IN (:ids)")
    suspend fun deleteExpensesByIds(ids: List<String>)

    @Query("UPDATE expenses SET billPhotoUri = '' WHERE LENGTH(billPhotoUri) > :hardLimitChars")
    suspend fun clearCorruptOversizedExpensePhotos(hardLimitChars: Int): Int

    @Query("UPDATE expenses SET needsSync = 1")
    suspend fun markAllExpensesNeedsSync(): Int

    @Query("DELETE FROM expenses")
    suspend fun deleteAllExpenses()
}

@Dao
interface EmployeeDao {
    @Query("SELECT * FROM employees WHERE isActive = 1 ORDER BY name ASC")
    fun getActiveEmployees(): Flow<List<Employee>>

    @Query("SELECT * FROM employees ORDER BY name ASC")
    fun getAllEmployees(): Flow<List<Employee>>

    @Query("SELECT * FROM employees ORDER BY name ASC")
    suspend fun getAllEmployeesSync(): List<Employee>

    @Query("SELECT * FROM employees WHERE pin = :pin AND isActive = 1 LIMIT 1")
    suspend fun getEmployeeByPin(pin: String): Employee?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmployee(employee: Employee)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmployees(employees: List<Employee>)

    @Query("DELETE FROM employees WHERE id = :id")
    suspend fun deleteEmployeeById(id: String)

    @Query("SELECT * FROM employees WHERE needsSync = 1")
    suspend fun getEmployeesNeedingSync(): List<Employee>

    @Query("SELECT COUNT(*) FROM employees WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Query("UPDATE employees SET needsSync = 1")
    suspend fun markAllEmployeesNeedsSync(): Int
}

@Dao
interface EmployeeAttendanceDao {
    @Query("SELECT * FROM employee_attendance ORDER BY date DESC")
    fun getAllAttendance(): Flow<List<EmployeeAttendance>>

    @Query("SELECT * FROM employee_attendance ORDER BY date DESC")
    suspend fun getAllAttendanceSync(): List<EmployeeAttendance>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttendance(attendance: EmployeeAttendance)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttendances(entries: List<EmployeeAttendance>)

    @Query("SELECT * FROM employee_attendance WHERE needsSync = 1")
    suspend fun getAttendanceNeedingSync(): List<EmployeeAttendance>

    @Query("SELECT COUNT(*) FROM employee_attendance WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Query("UPDATE employee_attendance SET needsSync = 1")
    suspend fun markAllAttendanceNeedsSync(): Int
}

@Dao
interface EmployeeSalaryDao {
    @Query("SELECT * FROM employee_salary_dues ORDER BY calculatedDate DESC")
    fun getAllSalaryDues(): Flow<List<EmployeeSalaryDue>>

    @Query("SELECT * FROM employee_salary_dues ORDER BY calculatedDate DESC")
    suspend fun getAllSalaryDuesSync(): List<EmployeeSalaryDue>

    @Query("SELECT * FROM employee_salary_payments ORDER BY paymentDate DESC")
    fun getAllSalaryPayments(): Flow<List<EmployeeSalaryPayment>>

    @Query("SELECT * FROM employee_salary_payments ORDER BY paymentDate DESC")
    suspend fun getAllSalaryPaymentsSync(): List<EmployeeSalaryPayment>

    @Query("SELECT * FROM employee_advances ORDER BY date DESC")
    fun getAllAdvances(): Flow<List<EmployeeAdvance>>

    @Query("SELECT * FROM employee_advances ORDER BY date DESC")
    suspend fun getAllAdvancesSync(): List<EmployeeAdvance>

    @Query("SELECT * FROM employee_advances WHERE employeeId = :employeeId AND status = 'PENDING'")
    suspend fun getPendingAdvancesForEmployeeSync(employeeId: String): List<EmployeeAdvance>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSalaryDue(due: EmployeeSalaryDue)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSalaryDues(dues: List<EmployeeSalaryDue>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSalaryPayment(payment: EmployeeSalaryPayment)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSalaryPayments(payments: List<EmployeeSalaryPayment>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdvance(advance: EmployeeAdvance)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdvances(advances: List<EmployeeAdvance>)

    @Query("SELECT * FROM employee_salary_dues WHERE needsSync = 1")
    suspend fun getSalaryDuesNeedingSync(): List<EmployeeSalaryDue>

    @Query("SELECT COUNT(*) FROM employee_salary_dues WHERE needsSync = 1")
    suspend fun countSalaryDuesPendingSync(): Int

    @Query("UPDATE employee_salary_dues SET needsSync = 1")
    suspend fun markAllSalaryDuesNeedsSync(): Int

    @Query("SELECT * FROM employee_salary_payments WHERE needsSync = 1")
    suspend fun getSalaryPaymentsNeedingSync(): List<EmployeeSalaryPayment>

    @Query("SELECT COUNT(*) FROM employee_salary_payments WHERE needsSync = 1")
    suspend fun countSalaryPaymentsPendingSync(): Int

    @Query("UPDATE employee_salary_payments SET needsSync = 1")
    suspend fun markAllSalaryPaymentsNeedsSync(): Int

    @Query("SELECT * FROM employee_advances WHERE needsSync = 1")
    suspend fun getAdvancesNeedingSync(): List<EmployeeAdvance>

    @Query("SELECT COUNT(*) FROM employee_advances WHERE needsSync = 1")
    suspend fun countAdvancesPendingSync(): Int

    @Query("UPDATE employee_advances SET needsSync = 1")
    suspend fun markAllAdvancesNeedsSync(): Int
}

@Dao
interface OfferDao {
    @Query("SELECT * FROM offers WHERE isActive = 1")
    fun getActiveOffers(): Flow<List<Offer>>

    @Query("SELECT * FROM offers ORDER BY createdAt DESC")
    suspend fun getAllOffersSync(): List<Offer>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOffer(offer: Offer)

    @Query("DELETE FROM offers")
    suspend fun deleteAllOffers()
}

@Dao
interface PaymentClaimDao {
    @Query("SELECT * FROM payment_claims ORDER BY timestamp DESC")
    fun getAllClaims(): Flow<List<PaymentClaim>>

    @Query("SELECT * FROM payment_claims ORDER BY timestamp DESC")
    suspend fun getAllClaimsSync(): List<PaymentClaim>

    @Query("SELECT * FROM payment_claims WHERE customerId = :customerId ORDER BY timestamp DESC")
    fun getClaimsForCustomer(customerId: String): Flow<List<PaymentClaim>>

    @Query("SELECT * FROM payment_claims WHERE id = :id LIMIT 1")
    suspend fun getClaimById(id: String): PaymentClaim?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClaim(claim: PaymentClaim)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClaims(claims: List<PaymentClaim>)

    @Update
    suspend fun updateClaim(claim: PaymentClaim)

    @Query("DELETE FROM payment_claims WHERE id = :id")
    suspend fun deleteClaimById(id: String)

    @Query("SELECT id FROM payment_claims")
    suspend fun getAllClaimIds(): List<String>

    @Query("DELETE FROM payment_claims WHERE id IN (:ids)")
    suspend fun deleteClaimsByIds(ids: List<String>)

    @Query("UPDATE payment_claims SET screenshotUrl = '', screenshotData = '' WHERE LENGTH(screenshotUrl) > :hardLimitChars OR LENGTH(screenshotData) > :hardLimitChars")
    suspend fun clearCorruptOversizedClaimPhotos(hardLimitChars: Int): Int

    @Query("DELETE FROM payment_claims")
    suspend fun deleteAllClaims()
}

@Dao
interface CashRegisterClosingDao {
    @Query("SELECT * FROM cash_register_closings WHERE isDeleted = 0 ORDER BY closedAt DESC")
    fun getAllClosings(): Flow<List<CashRegisterClosing>>

    @Query("SELECT * FROM cash_register_closings WHERE isDeleted = 0 ORDER BY closedAt DESC")
    suspend fun getAllClosingsSync(): List<CashRegisterClosing>

    @Query("SELECT * FROM cash_register_closings WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getClosingById(id: String): CashRegisterClosing?

    @Query("SELECT * FROM cash_register_closings WHERE id = :id LIMIT 1")
    suspend fun getClosingByIdIncludingDeleted(id: String): CashRegisterClosing?

    @Query("SELECT * FROM cash_register_closings WHERE isDeleted = 0 ORDER BY closedAt DESC LIMIT 1")
    suspend fun getLatestClosingSync(): CashRegisterClosing?

    @Query("SELECT * FROM cash_register_closings WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getClosingsNeedingSync(): List<CashRegisterClosing>

    @Query("SELECT * FROM cash_register_closings WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedClosingsNeedingSync(): List<CashRegisterClosing>

    @Query("SELECT id FROM cash_register_closings WHERE isDeleted = 1")
    suspend fun getDeletedClosingIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM cash_register_closings WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClosing(closing: CashRegisterClosing)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClosings(closings: List<CashRegisterClosing>)

    @Query("UPDATE cash_register_closings SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteClosing(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM cash_register_closings WHERE id = :id")
    suspend fun deleteClosingFromSync(id: String)

    @Query("DELETE FROM cash_register_closings WHERE id IN (:ids)")
    suspend fun deleteClosingsByIdsFromSync(ids: List<String>)

    @Query("UPDATE cash_register_closings SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllClosingsNeedsSync(): Int

    @Query("DELETE FROM cash_register_closings")
    suspend fun deleteAllClosings()
}

@Dao
interface CashDrawerMovementDao {
    @Query("SELECT * FROM cash_drawer_movements WHERE isDeleted = 0 ORDER BY datetime DESC")
    fun getAllMovements(): Flow<List<CashDrawerMovement>>

    @Query("SELECT * FROM cash_drawer_movements WHERE isDeleted = 0 ORDER BY datetime DESC")
    suspend fun getAllMovementsSync(): List<CashDrawerMovement>

    @Query("SELECT * FROM cash_drawer_movements WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getMovementById(id: String): CashDrawerMovement?

    @Query("SELECT * FROM cash_drawer_movements WHERE id = :id LIMIT 1")
    suspend fun getMovementByIdIncludingDeleted(id: String): CashDrawerMovement?

    @Query("SELECT * FROM cash_drawer_movements WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getMovementsNeedingSync(): List<CashDrawerMovement>

    @Query("SELECT * FROM cash_drawer_movements WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedMovementsNeedingSync(): List<CashDrawerMovement>

    @Query("SELECT id FROM cash_drawer_movements WHERE isDeleted = 1")
    suspend fun getDeletedMovementIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM cash_drawer_movements WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMovement(movement: CashDrawerMovement)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMovements(movements: List<CashDrawerMovement>)

    @Query("UPDATE cash_drawer_movements SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteMovement(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM cash_drawer_movements WHERE id = :id")
    suspend fun deleteMovementFromSync(id: String)

    @Query("DELETE FROM cash_drawer_movements WHERE id IN (:ids)")
    suspend fun deleteMovementsByIdsFromSync(ids: List<String>)

    @Query("UPDATE cash_drawer_movements SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllMovementsNeedsSync(): Int

    @Query("DELETE FROM cash_drawer_movements")
    suspend fun deleteAllMovements()
}

@Dao
interface RewardCouponDao {
    @Query("SELECT * FROM reward_coupons WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun getAllCoupons(): Flow<List<RewardCoupon>>

    @Query("SELECT * FROM reward_coupons WHERE isDeleted = 0 ORDER BY createdAt DESC")
    suspend fun getAllCouponsSync(): List<RewardCoupon>

    @Query("SELECT * FROM reward_coupons WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getCouponById(id: String): RewardCoupon?

    @Query("SELECT * FROM reward_coupons WHERE id = :id LIMIT 1")
    suspend fun getCouponByIdIncludingDeleted(id: String): RewardCoupon?

    @Query("SELECT * FROM reward_coupons WHERE UPPER(code) = UPPER(:code) AND isDeleted = 0 LIMIT 1")
    suspend fun getCouponByCode(code: String): RewardCoupon?

    @Query("SELECT * FROM reward_coupons WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getCouponsNeedingSync(): List<RewardCoupon>

    @Query("SELECT * FROM reward_coupons WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedCouponsNeedingSync(): List<RewardCoupon>

    @Query("SELECT id FROM reward_coupons WHERE isDeleted = 1")
    suspend fun getDeletedCouponIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM reward_coupons WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoupon(coupon: RewardCoupon)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoupons(coupons: List<RewardCoupon>)

    @Query("UPDATE reward_coupons SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteCoupon(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM reward_coupons WHERE id = :id")
    suspend fun deleteCouponFromSync(id: String)

    @Query("DELETE FROM reward_coupons WHERE id IN (:ids)")
    suspend fun deleteCouponsByIdsFromSync(ids: List<String>)

    @Query("UPDATE reward_coupons SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllCouponsNeedsSync(): Int

    @Query("DELETE FROM reward_coupons")
    suspend fun deleteAllCoupons()
}

@Dao
interface LoyaltyTransactionDao {
    @Query("SELECT * FROM loyalty_transactions WHERE isDeleted = 0 ORDER BY datetime DESC")
    fun getAllLoyaltyTransactions(): Flow<List<LoyaltyTransaction>>

    @Query("SELECT * FROM loyalty_transactions WHERE isDeleted = 0 ORDER BY datetime DESC")
    suspend fun getAllLoyaltyTransactionsSync(): List<LoyaltyTransaction>

    @Query("SELECT * FROM loyalty_transactions WHERE customerId = :customerId AND isDeleted = 0 ORDER BY datetime DESC")
    fun getLoyaltyTransactionsForCustomer(customerId: String): Flow<List<LoyaltyTransaction>>

    @Query("SELECT * FROM loyalty_transactions WHERE customerId = :customerId AND isDeleted = 0 ORDER BY datetime DESC")
    suspend fun getLoyaltyTransactionsForCustomerSync(customerId: String): List<LoyaltyTransaction>

    @Query("SELECT * FROM loyalty_transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionByIdIncludingDeleted(id: String): LoyaltyTransaction?

    @Query("SELECT * FROM loyalty_transactions WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getLoyaltyTransactionsNeedingSync(): List<LoyaltyTransaction>

    @Query("SELECT * FROM loyalty_transactions WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedLoyaltyTransactionsNeedingSync(): List<LoyaltyTransaction>

    @Query("SELECT id FROM loyalty_transactions WHERE isDeleted = 1")
    suspend fun getDeletedLoyaltyTransactionIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM loyalty_transactions WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(tx: LoyaltyTransaction)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(txs: List<LoyaltyTransaction>)

    @Query("UPDATE loyalty_transactions SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteTransaction(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM loyalty_transactions WHERE id = :id")
    suspend fun deleteTransactionFromSync(id: String)

    @Query("DELETE FROM loyalty_transactions WHERE id IN (:ids)")
    suspend fun deleteTransactionsByIdsFromSync(ids: List<String>)

    @Query("UPDATE loyalty_transactions SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllLoyaltyTransactionsNeedsSync(): Int

    @Query("DELETE FROM loyalty_transactions")
    suspend fun deleteAllLoyaltyTransactions()
}

@Dao
interface CashLedgerDao {
    @Query("SELECT * FROM cash_ledger WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun getAllEntries(): Flow<List<CashLedgerEntry>>

    @Query("SELECT * FROM cash_ledger WHERE isDeleted = 0 AND shiftId = :shiftId ORDER BY createdAt DESC")
    fun getEntriesForShift(shiftId: String): Flow<List<CashLedgerEntry>>

    @Query("SELECT * FROM cash_ledger WHERE isDeleted = 0 AND pocket = :pocket ORDER BY createdAt DESC")
    fun getEntriesForPocket(pocket: String): Flow<List<CashLedgerEntry>>

    @Query("SELECT * FROM cash_ledger WHERE isDeleted = 0 AND pocket = 'DRAWER' AND shiftId = :shiftId AND type != 'CLOSING_TO_RESERVE' ORDER BY createdAt DESC")
    suspend fun getDrawerEntriesForShiftSync(shiftId: String): List<CashLedgerEntry>

    @Query("SELECT * FROM cash_ledger WHERE isDeleted = 0 ORDER BY createdAt DESC")
    suspend fun getAllEntriesSync(): List<CashLedgerEntry>

    @Query("SELECT * FROM cash_ledger WHERE id = :id LIMIT 1")
    suspend fun getEntryByIdIncludingDeleted(id: String): CashLedgerEntry?

    @Query("SELECT * FROM cash_ledger WHERE sourceRef = :sourceRef AND isDeleted = 0")
    suspend fun getEntriesBySourceRefSync(sourceRef: String): List<CashLedgerEntry>

    @Query("SELECT * FROM cash_ledger WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getEntriesNeedingSync(): List<CashLedgerEntry>

    @Query("SELECT * FROM cash_ledger WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedEntriesNeedingSync(): List<CashLedgerEntry>

    @Query("SELECT id FROM cash_ledger WHERE isDeleted = 1")
    suspend fun getDeletedEntryIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM cash_ledger WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: CashLedgerEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<CashLedgerEntry>)

    @Query("UPDATE cash_ledger SET isDeleted = 1, deletedAt = :deletedAt, updatedAt = :deletedAt, needsSync = 1 WHERE id = :id")
    suspend fun softDeleteEntry(id: String, deletedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM cash_ledger WHERE id = :id")
    suspend fun deleteEntryFromSync(id: String)

    @Query("DELETE FROM cash_ledger WHERE id IN (:ids)")
    suspend fun deleteEntriesByIdsFromSync(ids: List<String>)

    @Query("UPDATE cash_ledger SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllEntriesNeedsSync(): Int

    @Query("DELETE FROM cash_ledger")
    suspend fun deleteAllEntries()
}

@Dao
interface CashBalancesDao {
    @Query("SELECT * FROM cash_balances WHERE id = 'main' LIMIT 1")
    fun observeMainBalances(): Flow<CashBalancesEntity?>

    @Query("SELECT * FROM cash_balances WHERE id = 'main' LIMIT 1")
    suspend fun getMainBalancesSync(): CashBalancesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMainBalances(balances: CashBalancesEntity)

    @Query("UPDATE cash_balances SET needsSync = 1 WHERE id = 'main'")
    suspend fun markMainBalancesNeedsSync(): Int

    @Query("DELETE FROM cash_balances")
    suspend fun deleteAllBalances()
}

@Dao
interface StockTransferDao {
    @Query("SELECT * FROM stock_transfers WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun getAllTransfers(): Flow<List<StockTransfer>>

    @Query("SELECT * FROM stock_transfers WHERE isDeleted = 0 ORDER BY createdAt DESC")
    suspend fun getAllTransfersSync(): List<StockTransfer>

    @Query("SELECT * FROM stock_transfers WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getTransferById(id: String): StockTransfer?

    @Query("SELECT * FROM stock_transfers WHERE id = :id LIMIT 1")
    suspend fun getTransferByIdIncludingDeleted(id: String): StockTransfer?

    @Query("SELECT * FROM stock_transfers WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getTransfersNeedingSync(): List<StockTransfer>

    @Query("SELECT * FROM stock_transfers WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedTransfersNeedingSync(): List<StockTransfer>

    @Query("SELECT id FROM stock_transfers WHERE isDeleted = 1")
    suspend fun getDeletedTransferIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM stock_transfers WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfer(transfer: StockTransfer)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfers(transfers: List<StockTransfer>)

    @Query("DELETE FROM stock_transfers WHERE id = :id")
    suspend fun deleteTransferFromSync(id: String)

    @Query("DELETE FROM stock_transfers WHERE id IN (:ids)")
    suspend fun deleteTransfersByIdsFromSync(ids: List<String>)

    @Query("UPDATE stock_transfers SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllTransfersNeedsSync(): Int

    @Query("DELETE FROM stock_transfers")
    suspend fun deleteAllTransfers()
}

@Dao
interface Shop2PaymentDao {
    @Query("SELECT * FROM shop2_payments WHERE isDeleted = 0 ORDER BY datetime DESC")
    fun getAllPayments(): Flow<List<Shop2Payment>>

    @Query("SELECT * FROM shop2_payments WHERE isDeleted = 0 ORDER BY datetime DESC")
    suspend fun getAllPaymentsSync(): List<Shop2Payment>

    @Query("SELECT * FROM shop2_payments WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getPaymentById(id: String): Shop2Payment?

    @Query("SELECT * FROM shop2_payments WHERE id = :id LIMIT 1")
    suspend fun getPaymentByIdIncludingDeleted(id: String): Shop2Payment?

    @Query("SELECT * FROM shop2_payments WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getPaymentsNeedingSync(): List<Shop2Payment>

    @Query("SELECT * FROM shop2_payments WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedPaymentsNeedingSync(): List<Shop2Payment>

    @Query("SELECT id FROM shop2_payments WHERE isDeleted = 1")
    suspend fun getDeletedPaymentIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM shop2_payments WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: Shop2Payment)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayments(payments: List<Shop2Payment>)

    @Query("DELETE FROM shop2_payments WHERE id = :id")
    suspend fun deletePaymentFromSync(id: String)

    @Query("DELETE FROM shop2_payments WHERE id IN (:ids)")
    suspend fun deletePaymentsByIdsFromSync(ids: List<String>)

    @Query("UPDATE shop2_payments SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllPaymentsNeedsSync(): Int

    @Query("DELETE FROM shop2_payments")
    suspend fun deleteAllPayments()
}

@Dao
interface Shop2ShortageDao {
    @Query("SELECT * FROM shop2_shortage_items WHERE isDeleted = 0 ORDER BY createdAt DESC")
    fun getAllShortages(): Flow<List<Shop2ShortageItem>>

    @Query("SELECT * FROM shop2_shortage_items WHERE isDeleted = 0 ORDER BY createdAt DESC")
    suspend fun getAllShortagesSync(): List<Shop2ShortageItem>

    @Query("SELECT * FROM shop2_shortage_items WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getShortageById(id: String): Shop2ShortageItem?

    @Query("SELECT * FROM shop2_shortage_items WHERE id = :id LIMIT 1")
    suspend fun getShortageByIdIncludingDeleted(id: String): Shop2ShortageItem?

    @Query("SELECT * FROM shop2_shortage_items WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getShortagesNeedingSync(): List<Shop2ShortageItem>

    @Query("SELECT * FROM shop2_shortage_items WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedShortagesNeedingSync(): List<Shop2ShortageItem>

    @Query("SELECT id FROM shop2_shortage_items WHERE isDeleted = 1")
    suspend fun getDeletedShortageIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM shop2_shortage_items WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShortage(item: Shop2ShortageItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShortages(items: List<Shop2ShortageItem>)

    @Query("DELETE FROM shop2_shortage_items WHERE id = :id")
    suspend fun deleteShortageFromSync(id: String)

    @Query("DELETE FROM shop2_shortage_items WHERE id IN (:ids)")
    suspend fun deleteShortagesByIdsFromSync(ids: List<String>)

    @Query("UPDATE shop2_shortage_items SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllShortagesNeedsSync(): Int

    @Query("DELETE FROM shop2_shortage_items")
    suspend fun deleteAllShortages()
}

@Dao
interface Shop2ChargeDao {
    @Query("SELECT * FROM shop2_charges WHERE isDeleted = 0 ORDER BY datetime DESC")
    fun getAllCharges(): Flow<List<Shop2Charge>>

    @Query("SELECT * FROM shop2_charges WHERE isDeleted = 0 ORDER BY datetime DESC")
    suspend fun getAllChargesSync(): List<Shop2Charge>

    @Query("SELECT * FROM shop2_charges WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getChargeById(id: String): Shop2Charge?

    @Query("SELECT * FROM shop2_charges WHERE id = :id LIMIT 1")
    suspend fun getChargeByIdIncludingDeleted(id: String): Shop2Charge?

    @Query("SELECT * FROM shop2_charges WHERE isDeleted = 0 AND needsSync = 1")
    suspend fun getChargesNeedingSync(): List<Shop2Charge>

    @Query("SELECT * FROM shop2_charges WHERE isDeleted = 1 AND needsSync = 1")
    suspend fun getDeletedChargesNeedingSync(): List<Shop2Charge>

    @Query("SELECT id FROM shop2_charges WHERE isDeleted = 1")
    suspend fun getDeletedChargeIdsSync(): List<String>

    @Query("SELECT COUNT(*) FROM shop2_charges WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCharge(charge: Shop2Charge)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCharges(charges: List<Shop2Charge>)

    @Query("DELETE FROM shop2_charges WHERE id = :id")
    suspend fun deleteChargeFromSync(id: String)

    @Query("DELETE FROM shop2_charges WHERE id IN (:ids)")
    suspend fun deleteChargesByIdsFromSync(ids: List<String>)

    @Query("UPDATE shop2_charges SET needsSync = 1 WHERE isDeleted = 0")
    suspend fun markAllChargesNeedsSync(): Int

    @Query("DELETE FROM shop2_charges")
    suspend fun deleteAllCharges()
}


