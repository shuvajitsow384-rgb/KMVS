package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Offer
import com.example.data.model.PaymentClaim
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
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY nameEn ASC")
    fun getAllProducts(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: String): Product?

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun getProductByBarcode(barcode: String): Product?

    @Query("SELECT * FROM products WHERE currentStock <= lowStockThreshold ORDER BY currentStock ASC")
    fun getLowStockProducts(): Flow<List<Product>>

    @Query("SELECT * FROM products WHERE needsSync = 1")
    suspend fun getProductsNeedingSync(): List<Product>

    @Query("SELECT COUNT(*) FROM products WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(products: List<Product>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: Product)

    @Update
    suspend fun updateProduct(product: Product)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProductById(id: String)

    @Query("SELECT COUNT(*) FROM products")
    suspend fun getProductCount(): Int

    @Query("SELECT * FROM products")
    suspend fun getAllProductsSync(): List<Product>

    @Query("SELECT * FROM products WHERE id IN (:ids)")
    suspend fun getProductsByIds(ids: List<String>): List<Product>

    @Query("SELECT id FROM products WHERE LENGTH(imageUri) > :maxChars")
    suspend fun getProductIdsWithOversizedImage(maxChars: Int): List<String>

    @Query("SELECT imageUri FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductImageUriById(id: String): String?

    @Query("UPDATE products SET imageUri = :newImageUri WHERE id = :id")
    suspend fun updateProductImageUri(id: String, newImageUri: String)

    @Query("UPDATE products SET imageUri = '' WHERE LENGTH(imageUri) > :hardLimitChars")
    suspend fun clearCorruptOversizedProductImages(hardLimitChars: Int): Int

    @Query("SELECT id FROM products WHERE needsSync = 0")
    suspend fun getSyncedProductIds(): List<String>

    @Query("DELETE FROM products WHERE id IN (:ids)")
    suspend fun deleteProductsByIds(ids: List<String>)

    @Query("UPDATE products SET needsSync = 1")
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

    @Query("DELETE FROM product_batches")
    suspend fun deleteAllBatches()
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun getAllCustomers(): Flow<List<Customer>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomersSync(): List<Customer>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerById(id: String): Customer?

    @Query("SELECT * FROM customers WHERE needsSync = 1")
    suspend fun getCustomersNeedingSync(): List<Customer>

    @Query("SELECT COUNT(*) FROM customers WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: Customer)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomers(customers: List<Customer>)

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun deleteCustomerById(id: String)

    @Query("SELECT * FROM customers WHERE shareToken = :token LIMIT 1")
    suspend fun getCustomerByShareToken(token: String): Customer?

    @Query("SELECT COUNT(*) FROM customers")
    suspend fun getCustomerCount(): Int

    @Query("SELECT id FROM customers WHERE needsSync = 0")
    suspend fun getSyncedCustomerIds(): List<String>

    @Query("DELETE FROM customers WHERE id IN (:ids)")
    suspend fun deleteCustomersByIds(ids: List<String>)

    @Query("UPDATE customers SET needsSync = 1")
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
    @Query("SELECT * FROM sales ORDER BY datetime DESC")
    fun getAllSales(): Flow<List<Sale>>

    @Query("SELECT * FROM sales ORDER BY datetime DESC")
    suspend fun getAllSalesSync(): List<Sale>

    @Query("SELECT * FROM sales WHERE id = :id LIMIT 1")
    suspend fun getSaleById(id: String): Sale?

    @Query("SELECT * FROM sales WHERE isHeld = 1 OR paymentMode = 'HOLD' ORDER BY datetime DESC")
    fun getHeldSales(): Flow<List<Sale>>

    @Query("SELECT * FROM sales WHERE needsSync = 1")
    suspend fun getSalesNeedingSync(): List<Sale>

    @Query("SELECT COUNT(*) FROM sales WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSale(sale: Sale)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSales(sales: List<Sale>)

    @Query("DELETE FROM sales WHERE id = :id")
    suspend fun deleteSaleById(id: String)

    @Query("SELECT COUNT(*) FROM sales WHERE isHeld = 0 AND paymentMode != 'HOLD'")
    suspend fun getSaleCount(): Int

    @Query("SELECT id FROM sales WHERE needsSync = 0 AND isHeld = 0 AND paymentMode != 'HOLD'")
    suspend fun getSyncedNonHeldSaleIds(): List<String>

    @Query("SELECT id FROM sales WHERE needsSync = 0 AND isHeld = 0 AND paymentMode != 'HOLD' AND datetime >= :sinceMillis")
    suspend fun getSyncedNonHeldSaleIdsSince(sinceMillis: Long): List<String>

    @Query("SELECT id FROM sales WHERE isHeld = 1 OR paymentMode = 'HOLD'")
    suspend fun getHeldSaleIdsSync(): List<String>

    @Query("DELETE FROM sales WHERE id IN (:ids)")
    suspend fun deleteSalesByIds(ids: List<String>)

    @Query("UPDATE sales SET needsSync = 1 WHERE isHeld = 0 AND paymentMode != 'HOLD'")
    suspend fun markAllNonHeldSalesNeedsSync(): Int

    @Query("SELECT * FROM sales WHERE isHeld = 0 AND paymentMode != 'HOLD' AND datetime >= :startMs AND datetime < :endMs ORDER BY datetime DESC")
    suspend fun getCompletedSalesBetweenSync(startMs: Long, endMs: Long): List<Sale>

    @Query("UPDATE sales SET publicBillToken = :token, billLinkSharedAtMs = :sharedAtMs, needsSync = 1 WHERE id = :saleId")
    suspend fun updatePublicBillMetadata(saleId: String, token: String, sharedAtMs: Long)

    @Query("UPDATE sales SET billLinkSharedAtMs = :sharedAtMs, needsSync = 1 WHERE id = :saleId")
    suspend fun updateBillLinkSharedAt(saleId: String, sharedAtMs: Long)

    @Query("DELETE FROM sales")
    suspend fun deleteAllSales()
}

@Dao
interface SaleItemDao {
    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    fun getItemsForSale(saleId: String): Flow<List<SaleItem>>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getItemsForSaleSync(saleId: String): List<SaleItem>

    @Query("SELECT * FROM sale_items")
    fun getAllSaleItems(): Flow<List<SaleItem>>

    @Query("SELECT * FROM sale_items WHERE saleId IN (:saleIds)")
    suspend fun getItemsForSaleIdsSync(saleIds: List<String>): List<SaleItem>

    @Query("SELECT * FROM sale_items")
    suspend fun getAllSaleItemsSync(): List<SaleItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaleItems(items: List<SaleItem>)

    @Query("DELETE FROM sale_items WHERE saleId = :saleId")
    suspend fun deleteItemsForSale(saleId: String)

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
    @Query("SELECT * FROM ledger_entries ORDER BY datetime DESC")
    fun getAllLedgerEntries(): Flow<List<LedgerEntry>>

    @Query("SELECT * FROM ledger_entries WHERE partyId = :partyId ORDER BY datetime DESC")
    fun getEntriesForParty(partyId: String): Flow<List<LedgerEntry>>

    @Query("SELECT * FROM ledger_entries WHERE partyId = :partyId ORDER BY datetime ASC")
    suspend fun getEntriesForPartySync(partyId: String): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries ORDER BY datetime ASC")
    suspend fun getAllLedgerEntriesSync(): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries WHERE needsSync = 1")
    suspend fun getLedgerEntriesNeedingSync(): List<LedgerEntry>

    @Query("SELECT COUNT(*) FROM ledger_entries WHERE needsSync = 1")
    suspend fun countPendingSync(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLedgerEntry(entry: LedgerEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLedgerEntries(entries: List<LedgerEntry>)

    @Query("SELECT * FROM ledger_entries WHERE id = :id LIMIT 1")
    suspend fun getLedgerEntryById(id: String): LedgerEntry?

    @Query("SELECT * FROM ledger_entries WHERE referenceId = :referenceId")
    suspend fun getEntriesByReferenceId(referenceId: String): List<LedgerEntry>

    @Query("DELETE FROM ledger_entries WHERE referenceId = :referenceId")
    suspend fun deleteEntriesByReferenceId(referenceId: String)

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteLedgerEntryById(id: String)

    @Query("SELECT id FROM ledger_entries WHERE needsSync = 0")
    suspend fun getSyncedLedgerEntryIds(): List<String>

    @Query("SELECT id FROM ledger_entries WHERE needsSync = 0 AND datetime >= :sinceMillis")
    suspend fun getSyncedLedgerEntryIdsSince(sinceMillis: Long): List<String>

    @Query("DELETE FROM ledger_entries WHERE id IN (:ids)")
    suspend fun deleteLedgerEntriesByIds(ids: List<String>)

    @Query("UPDATE ledger_entries SET needsSync = 1")
    suspend fun markAllLedgerEntriesNeedsSync(): Int

    @Query("UPDATE ledger_entries SET smsStatus = :status, smsSentAt = :sentAt WHERE id = :id")
    suspend fun updateLedgerEntrySmsStatus(id: String, status: String, sentAt: Long)

    @Query("UPDATE ledger_entries SET smsStatus = :status, smsError = :error, smsSentAt = :sentAt WHERE id = :id")
    suspend fun updateLedgerEntrySmsResult(id: String, status: String, error: String, sentAt: Long)

    @Query("UPDATE ledger_entries SET smsStatus = :status, smsError = :error, smsSentAt = :sentAt WHERE id IN (:ids)")
    suspend fun updateLedgerEntriesSmsResult(ids: List<String>, status: String, error: String, sentAt: Long)

    @Query("UPDATE ledger_entries SET smsRetryCount = :retryCount WHERE id IN (:ids)")
    suspend fun updateLedgerEntriesSmsRetryCount(ids: List<String>, retryCount: Int)

    @Query("SELECT * FROM ledger_entries WHERE (partyType = 'CUSTOMER' OR partyType = '') AND UPPER(smsStatus) = 'FAILED' ORDER BY datetime DESC")
    suspend fun getFailedSmsLedgerEntriesSync(): List<LedgerEntry>

    @Query("SELECT * FROM ledger_entries WHERE partyId = :customerId AND (partyType = 'CUSTOMER' OR partyType = '') AND UPPER(smsStatus) = 'FAILED' ORDER BY datetime DESC")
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
}

@Dao
interface EmployeeAttendanceDao {
    @Query("SELECT * FROM employee_attendance ORDER BY date DESC")
    fun getAllAttendance(): Flow<List<EmployeeAttendance>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttendance(attendance: EmployeeAttendance)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttendances(entries: List<EmployeeAttendance>)
}

@Dao
interface EmployeeSalaryDao {
    @Query("SELECT * FROM employee_salary_dues ORDER BY calculatedDate DESC")
    fun getAllSalaryDues(): Flow<List<EmployeeSalaryDue>>

    @Query("SELECT * FROM employee_salary_payments ORDER BY paymentDate DESC")
    fun getAllSalaryPayments(): Flow<List<EmployeeSalaryPayment>>

    @Query("SELECT * FROM employee_advances ORDER BY date DESC")
    fun getAllAdvances(): Flow<List<EmployeeAdvance>>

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
}

@Dao
interface OfferDao {
    @Query("SELECT * FROM offers WHERE isActive = 1")
    fun getActiveOffers(): Flow<List<Offer>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOffer(offer: Offer)

    @Query("DELETE FROM offers")
    suspend fun deleteAllOffers()
}

@Dao
interface PaymentClaimDao {
    @Query("SELECT * FROM payment_claims ORDER BY timestamp DESC")
    fun getAllClaims(): Flow<List<PaymentClaim>>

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
