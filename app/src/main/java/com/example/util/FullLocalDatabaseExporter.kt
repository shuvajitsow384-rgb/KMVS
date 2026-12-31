package com.example.util

import android.content.Context
import android.net.Uri
import android.util.JsonWriter
import com.example.data.ai.VoiceAliasStore
import com.example.data.database.AppDatabase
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
import com.example.data.store.StoreInfoManager
import com.example.ui.screens.StorePreferences
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FullLocalExportSummary(
    val totalRecords: Int,
    val tableCount: Int,
    val tableCounts: Map<String, Int>,
    val exportedAtMs: Long
)

/**
 * Streams a complete, offline-safe JSON backup of all 30 local Room tables plus store settings,
 * categories, payment modes, and learned voice aliases directly to an external file URI (via Android SAF).
 * Uses zero Firestore calls and never modifies `needsSync` or migration flags.
 */
object FullLocalDatabaseExporter {

    fun suggestedFileName(storeName: String, nowMs: Long = System.currentTimeMillis()): String {
        val safeStore = storeName
            .trim()
            .ifBlank { "AmarDukan" }
            .replace(Regex("[^a-zA-Z0-9_-]+"), "_")
            .trim('_')
            .ifBlank { "AmarDukan" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
        return "${safeStore}_full_local_db_$stamp.json"
    }

    suspend fun exportToUri(
        context: Context,
        database: AppDatabase,
        uri: Uri,
        storeName: String
    ): FullLocalExportSummary {
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IllegalStateException("Unable to open destination file for writing.")
        return stream.use { out ->
            exportToStream(context = context, database = database, outputStream = out, storeName = storeName)
        }
    }

    suspend fun exportToStream(
        context: Context,
        database: AppDatabase,
        outputStream: OutputStream,
        storeName: String
    ): FullLocalExportSummary {
        val now = System.currentTimeMillis()
        val products = database.productDao().getAllProductsSync()
        val productBatches = database.productBatchDao().getAllBatchesSync()
        val customers = database.customerDao().getAllCustomersSync()
        val suppliers = database.supplierDao().getAllSuppliersSync()
        val sales = database.saleDao().getAllSalesSync() + database.saleDao().getAllHeldSalesSync()
        val saleItems = database.saleItemDao().getAllSaleItemsSync()
        val saleReturns = database.saleReturnDao().getAllReturnsSync()
        val returnItems = database.returnItemDao().getAllReturnItemsSync()
        val stockOutEntries = database.stockOutDao().getAllStockOutSync()
        val purchases = database.purchaseDao().getAllPurchasesSync()
        val purchaseItems = database.purchaseItemDao().getAllPurchaseItemsSync()
        val ledgerEntries = database.ledgerDao().getAllLedgerEntriesSync()
        val expenses = database.expenseDao().getAllExpensesSync()
        val employees = database.employeeDao().getAllEmployeesSync()
        val employeeAttendances = database.employeeAttendanceDao().getAllAttendanceSync()
        val salaryDao = database.employeeSalaryDao()
        val employeeSalaryDues = salaryDao.getAllSalaryDuesSync()
        val employeeSalaryPayments = salaryDao.getAllSalaryPaymentsSync()
        val employeeAdvances = salaryDao.getAllAdvancesSync()
        val offers = database.offerDao().getAllOffersSync()
        val paymentClaims = database.paymentClaimDao().getAllClaimsSync()
        val cashClosings = database.cashRegisterClosingDao().getAllClosingsSync()
        val cashMovements = database.cashDrawerMovementDao().getAllMovementsSync()
        val cashLedger = database.cashLedgerDao().getAllEntriesSync()
        val cashBalances = database.cashBalancesDao().getMainBalancesSync()
        val rewardCoupons = database.rewardCouponDao().getAllCouponsSync()
        val loyaltyTransactions = database.loyaltyTransactionDao().getAllLoyaltyTransactionsSync()
        val stockTransfers = database.stockTransferDao().getAllTransfersSync()
        val shop2Payments = database.shop2PaymentDao().getAllPaymentsSync()
        val shop2Shortages = database.shop2ShortageDao().getAllShortagesSync()
        val shop2Charges = database.shop2ChargeDao().getAllChargesSync()

        val info = StoreInfoManager.state.value
        val categories = info.productCategories.ifEmpty { StorePreferences.getProductCategories(context) }
        VoiceAliasStore.init(context)
        val voiceAliases = VoiceAliasStore.aliases.value.values.toList()

        val distinctSales = sales.distinctBy { it.id }

        val counts = linkedMapOf(
            "products" to products.size,
            "product_batches" to productBatches.size,
            "customers" to customers.size,
            "suppliers" to suppliers.size,
            "sales" to distinctSales.size,
            "sale_items" to saleItems.size,
            "sale_returns" to saleReturns.size,
            "return_items" to returnItems.size,
            "stock_out_entries" to stockOutEntries.size,
            "purchases" to purchases.size,
            "purchase_items" to purchaseItems.size,
            "ledger_entries" to ledgerEntries.size,
            "expenses" to expenses.size,
            "employees" to employees.size,
            "employee_attendance" to employeeAttendances.size,
            "employee_salary_dues" to employeeSalaryDues.size,
            "employee_salary_payments" to employeeSalaryPayments.size,
            "employee_advances" to employeeAdvances.size,
            "offers" to offers.size,
            "payment_claims" to paymentClaims.size,
            "cash_register_closings" to cashClosings.size,
            "cash_drawer_movements" to cashMovements.size,
            "cash_ledger" to cashLedger.size,
            "cash_balances" to if (cashBalances != null) 1 else 0,
            "reward_coupons" to rewardCoupons.size,
            "loyalty_transactions" to loyaltyTransactions.size,
            "stock_transfers" to stockTransfers.size,
            "shop2_payments" to shop2Payments.size,
            "shop2_shortage_items" to shop2Shortages.size,
            "shop2_charges" to shop2Charges.size
        )

        BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8)).use { bw ->
            JsonWriter(bw).use { w ->
                w.setIndent("  ")
                w.beginObject()
                w.name("formatVersion").value(3)
                w.name("exportType").value("FULL_LOCAL_DATABASE")
                w.name("exportedAt").value(now)
                w.name("exportedDate").value(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now)))
                w.name("storeName").value(storeName)
                w.name("deviceRole").value(DeviceRoleHelper.deviceRoleLabel(context))
                w.name("activeDatabaseId").value(StorePreferences.getActiveFirestoreDatabaseId(context).orEmpty())

                w.name("databaseCounts").beginObject()
                counts.forEach { (k, v) -> w.name(k).value(v.toLong()) }
                w.endObject()

                w.name("productCategories").beginArray()
                categories.forEach { w.value(it) }
                w.endArray()

                writeStoreSettings(w, context, info)
                writeVoiceAliases(w, voiceAliases)

                writeProducts(w, products)
                writeProductBatches(w, productBatches)
                writeCustomers(w, customers)
                writeSuppliers(w, suppliers)
                writeSales(w, distinctSales)
                writeSaleItems(w, saleItems)
                writeSaleReturns(w, saleReturns)
                writeReturnItems(w, returnItems)
                writeStockOutEntries(w, stockOutEntries)
                writePurchases(w, purchases)
                writePurchaseItems(w, purchaseItems)
                writeLedgerEntries(w, ledgerEntries)
                writeExpenses(w, expenses)
                writeEmployees(w, employees)
                writeEmployeeAttendance(w, employeeAttendances)
                writeEmployeeSalaryDues(w, employeeSalaryDues)
                writeEmployeeSalaryPayments(w, employeeSalaryPayments)
                writeEmployeeAdvances(w, employeeAdvances)
                writeOffers(w, offers)
                writePaymentClaims(w, paymentClaims)
                writeCashClosings(w, cashClosings)
                writeCashMovements(w, cashMovements)
                writeCashLedger(w, cashLedger)
                writeCashBalances(w, cashBalances)
                writeRewardCoupons(w, rewardCoupons)
                writeLoyaltyTransactions(w, loyaltyTransactions)
                writeStockTransfers(w, stockTransfers)
                writeShop2Payments(w, shop2Payments)
                writeShop2Shortages(w, shop2Shortages)
                writeShop2Charges(w, shop2Charges)

                w.endObject()
                w.flush()
            }
        }

        val totalRecords = counts.values.sum()
        return FullLocalExportSummary(
            totalRecords = totalRecords,
            tableCount = counts.size,
            tableCounts = counts,
            exportedAtMs = now
        )
    }

    private fun writeStoreSettings(
        w: JsonWriter,
        context: Context,
        info: com.example.data.store.StoreInfoState
    ) {
        w.name("storeSettings").beginObject()
        w.name("storeName").value(info.storeName.ifBlank { StorePreferences.getStoreName(context) })
        w.name("storeNameBn").value(info.storeNameBn)
        w.name("address").value(info.address.ifBlank { StorePreferences.getAddress(context) })
        w.name("phone").value(info.phone.ifBlank { StorePreferences.getPhone(context) })
        w.name("proprietor").value(StorePreferences.getProprietor(context))
        w.name("upiVpa").value(info.upiVpa)
        w.name("categoriesCustomized").value(info.categoriesCustomized)
        w.name("shop2Name").value(info.shop2Name)
        w.name("shop2Phone").value(info.shop2Phone)
        w.name("onlineOrderingEnabled").value(StorePreferences.isOnlineOrderingEnabled(context))
        w.name("homeDeliveryEnabled").value(StorePreferences.isHomeDeliveryEnabled(context))
        w.name("deliveryChargeEnabled").value(StorePreferences.isDeliveryChargeEnabled(context))
        w.name("deliveryChargePaise").value(StorePreferences.getDeliveryChargePaise(context))
        w.name("freeDeliveryAbovePaise").value(StorePreferences.getFreeDeliveryAbovePaise(context))
        w.name("reviewedOldSupplierRefundIds").beginArray()
        info.reviewedOldSupplierRefundIds.forEach { w.value(it) }
        w.endArray()
        w.name("paymentModes").beginArray()
        info.paymentModes.forEach { mode ->
            w.beginObject()
            w.name("id").value(mode.id)
            w.name("nameEn").value(mode.nameEn)
            w.name("nameBn").value(mode.nameBn)
            w.name("behavior").value(mode.behavior.name)
            w.name("isBuiltIn").value(mode.isBuiltIn)
            w.name("isHidden").value(mode.isHidden)
            w.name("sortOrder").value(mode.sortOrder.toLong())
            w.endObject()
        }
        w.endArray()
        w.endObject()
    }

    private fun writeVoiceAliases(w: JsonWriter, aliases: List<com.example.data.ai.VoiceAliasEntry>) {
        w.name("voiceAliases").beginArray()
        aliases.forEach { a ->
            w.beginObject()
            w.name("id").value(a.id)
            w.name("phraseNormalized").value(a.phraseNormalized)
            w.name("displayPhrase").value(a.displayPhrase)
            w.name("productId").value(a.productId)
            w.name("productName").value(a.productName)
            w.name("useCount").value(a.useCount.toLong())
            w.name("updatedAtMs").value(a.updatedAtMs)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeProducts(w: JsonWriter, rows: List<Product>) {
        w.name("products").beginArray()
        rows.forEach { p ->
            w.beginObject()
            w.name("id").value(p.id)
            w.name("nameEn").value(p.nameEn)
            w.name("nameBn").value(p.nameBn)
            w.name("category").value(p.category)
            w.name("unitType").value(p.unitType)
            w.name("costPrice").value(p.costPrice)
            w.name("sellingPrice").value(p.sellingPrice)
            w.name("currentStock").value(p.currentStock)
            w.name("lowStockThreshold").value(p.lowStockThreshold)
            w.name("barcode").value(p.barcode)
            w.name("secondaryUnitType").value(p.secondaryUnitType)
            w.name("secondaryUnitRatio").value(p.secondaryUnitRatio)
            w.name("imageUri").value(p.imageUri)
            w.name("expiryDate").value(p.expiryDate)
            w.name("wholesalePrice").value(p.wholesalePrice)
            w.name("wholesaleMinQty").value(p.wholesaleMinQty)
            w.name("piecesPerBox").value(p.piecesPerBox.toLong())
            w.name("boxPrice").value(p.boxPrice)
            w.name("boxMrp").value(p.boxMrp)
            w.name("mrp").value(p.mrp)
            w.name("barcodeVariantsJson").value(p.barcodeVariantsJson)
            w.name("isOnlineVisible").value(p.isOnlineVisible)
            w.name("onlineMinOrderQty").value(p.onlineMinOrderQty)
            w.name("onlineMaxOrderQty").value(p.onlineMaxOrderQty)
            w.name("bulkUnitType").value(p.bulkUnitType)
            w.name("bulkQuantity").value(p.bulkQuantity)
            w.name("bulkPrice").value(p.bulkPrice)
            w.name("lowStockDismissed").value(p.lowStockDismissed)
            w.name("isDeleted").value(p.isDeleted)
            w.name("deletedAt").value(p.deletedAt)
            w.name("needsSync").value(p.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeProductBatches(w: JsonWriter, rows: List<ProductBatch>) {
        w.name("productBatches").beginArray()
        rows.forEach { b ->
            w.beginObject()
            w.name("id").value(b.id)
            w.name("productId").value(b.productId)
            w.name("batchNumber").value(b.batchNumber)
            w.name("expiryDate").value(b.expiryDate)
            w.name("costPrice").value(b.costPrice)
            w.name("sellingPrice").value(b.sellingPrice)
            w.name("quantity").value(b.quantity)
            w.name("mfgDate").value(b.mfgDate)
            w.name("needsSync").value(b.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeCustomers(w: JsonWriter, rows: List<Customer>) {
        w.name("customers").beginArray()
        rows.forEach { c ->
            w.beginObject()
            w.name("id").value(c.id)
            w.name("name").value(c.name)
            w.name("phone").value(c.phone)
            w.name("balance").value(c.balance)
            w.name("photoUri").value(c.photoUri)
            w.name("creditLimit").value(c.creditLimit)
            w.name("shareToken").value(c.shareToken)
            w.name("interestExempt").value(c.interestExempt)
            w.name("customInterestRate").value(c.customInterestRate)
            w.name("customGracePeriodDays").value(c.customGracePeriodDays.toLong())
            w.name("dontSendSms").value(c.dontSendSms)
            w.name("loyaltyPoints").value(c.loyaltyPoints)
            w.name("lifetimeLoyaltyPoints").value(c.lifetimeLoyaltyPoints)
            w.name("lastPurchaseAt").value(c.lastPurchaseAt)
            w.name("isDeleted").value(c.isDeleted)
            w.name("deletedAt").value(c.deletedAt)
            w.name("needsSync").value(c.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeSuppliers(w: JsonWriter, rows: List<Supplier>) {
        w.name("suppliers").beginArray()
        rows.forEach { s ->
            w.beginObject()
            w.name("id").value(s.id)
            w.name("name").value(s.name)
            w.name("phone").value(s.phone)
            w.name("balance").value(s.balance)
            w.name("address").value(s.address)
            w.name("gstin").value(s.gstin)
            w.name("notes").value(s.notes)
            w.name("photoUri").value(s.photoUri)
            w.name("needsSync").value(s.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeSales(w: JsonWriter, rows: List<Sale>) {
        w.name("sales").beginArray()
        rows.forEach { s ->
            w.beginObject()
            w.name("id").value(s.id)
            w.name("datetime").value(s.datetime)
            w.name("totalAmount").value(s.totalAmount)
            w.name("discount").value(s.discount)
            w.name("discountType").value(s.discountType)
            w.name("discountValue").value(s.discountValue)
            w.name("finalAmount").value(s.finalAmount)
            w.name("paymentMode").value(s.paymentMode)
            w.name("customerId").value(s.customerId)
            w.name("customerName").value(s.customerName)
            w.name("isHeld").value(s.isHeld)
            w.name("notes").value(s.notes)
            w.name("receivedAmount").value(s.receivedAmount)
            w.name("dueAmount").value(s.dueAmount)
            w.name("previousBalance").value(s.previousBalance)
            w.name("khataDeposit").value(s.khataDeposit)
            w.name("staffId").value(s.staffId)
            w.name("staffName").value(s.staffName)
            w.name("dueDate").value(s.dueDate)
            w.name("roundOffPaise").value(s.roundOffPaise)
            w.name("discountReason").value(s.discountReason)
            w.name("discountApprovedBy").value(s.discountApprovedBy)
            w.name("utrLast4").value(s.utrLast4)
            w.name("deliveryChargePaise").value(s.deliveryChargePaise)
            w.name("deliveryChargeWaiveReason").value(s.deliveryChargeWaiveReason)
            w.name("discountPaise").value(s.discountPaise)
            w.name("discountPercent").value(s.discountPercent)
            if (s.approvedBy != null) w.name("approvedBy").value(s.approvedBy) else w.name("approvedBy").nullValue()
            w.name("publicBillToken").value(s.publicBillToken)
            w.name("billLinkSharedAtMs").value(s.billLinkSharedAtMs)
            w.name("heldByDeviceId").value(s.heldByDeviceId)
            w.name("heldByDeviceName").value(s.heldByDeviceName)
            w.name("createdByDeviceId").value(s.createdByDeviceId)
            w.name("createdByDeviceName").value(s.createdByDeviceName)
            w.name("duplicateDismissed").value(s.duplicateDismissed)
            w.name("loyaltyPointsEarned").value(s.loyaltyPointsEarned)
            w.name("loyaltyPointsRedeemed").value(s.loyaltyPointsRedeemed)
            w.name("loyaltyDiscountAmount").value(s.loyaltyDiscountAmount)
            w.name("appliedCouponCode").value(s.appliedCouponCode)
            w.name("couponDiscountAmount").value(s.couponDiscountAmount)
            w.name("isDeleted").value(s.isDeleted)
            w.name("deletedAt").value(s.deletedAt)
            w.name("needsSync").value(s.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeSaleItems(w: JsonWriter, rows: List<SaleItem>) {
        w.name("saleItems").beginArray()
        rows.forEach { it ->
            w.beginObject()
            w.name("id").value(it.id)
            w.name("saleId").value(it.saleId)
            w.name("productId").value(it.productId)
            w.name("productNameEn").value(it.productNameEn)
            w.name("productNameBn").value(it.productNameBn)
            w.name("unitType").value(it.unitType)
            w.name("quantity").value(it.quantity)
            w.name("unitPrice").value(it.unitPrice)
            w.name("costPrice").value(it.costPrice)
            w.name("subtotal").value(it.subtotal)
            w.name("totalCost").value(it.totalCost)
            w.name("mrp").value(it.mrp)
            w.name("variantBarcode").value(it.variantBarcode)
            w.name("billDiscountShare").value(it.billDiscountShare)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeSaleReturns(w: JsonWriter, rows: List<SaleReturn>) {
        w.name("salesReturns").beginArray()
        rows.forEach { r ->
            w.beginObject()
            w.name("id").value(r.id)
            w.name("saleId").value(r.saleId)
            w.name("voucherNumber").value(r.voucherNumber)
            w.name("datetime").value(r.datetime)
            w.name("customerId").value(r.customerId)
            w.name("customerName").value(r.customerName)
            w.name("totalRefundAmount").value(r.totalRefundAmount)
            w.name("returnedAmount").value(r.returnedAmount)
            w.name("exchangeAmount").value(r.exchangeAmount)
            w.name("paymentMode").value(r.paymentMode)
            w.name("type").value(r.type)
            w.name("note").value(r.note)
            w.name("staffId").value(r.staffId)
            w.name("staffName").value(r.staffName)
            w.name("needsSync").value(r.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeReturnItems(w: JsonWriter, rows: List<ReturnItem>) {
        w.name("returnItems").beginArray()
        rows.forEach { ri ->
            w.beginObject()
            w.name("id").value(ri.id)
            w.name("returnId").value(ri.returnId)
            w.name("productId").value(ri.productId)
            w.name("productNameEn").value(ri.productNameEn)
            w.name("productNameBn").value(ri.productNameBn)
            w.name("unitType").value(ri.unitType)
            w.name("quantity").value(ri.quantity)
            w.name("unitPrice").value(ri.unitPrice)
            w.name("subtotal").value(ri.subtotal)
            w.name("action").value(ri.action)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeStockOutEntries(w: JsonWriter, rows: List<StockOutEntry>) {
        w.name("stockOutEntries").beginArray()
        rows.forEach { s ->
            w.beginObject()
            w.name("id").value(s.id)
            w.name("productId").value(s.productId)
            w.name("productName").value(s.productName)
            w.name("quantity").value(s.quantity)
            w.name("unitType").value(s.unitType)
            w.name("reason").value(s.reason)
            w.name("datetime").value(s.datetime)
            w.name("note").value(s.note)
            w.name("staffId").value(s.staffId)
            w.name("staffName").value(s.staffName)
            w.name("costPrice").value(s.costPrice)
            w.name("costValue").value(s.costValue)
            w.name("countAsExpense").value(s.countAsExpense)
            w.name("linkedExpenseId").value(s.linkedExpenseId)
            w.name("needsSync").value(s.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writePurchases(w: JsonWriter, rows: List<Purchase>) {
        w.name("purchases").beginArray()
        rows.forEach { p ->
            w.beginObject()
            w.name("id").value(p.id)
            w.name("datetime").value(p.datetime)
            w.name("supplierId").value(p.supplierId)
            w.name("supplierName").value(p.supplierName)
            w.name("totalAmount").value(p.totalAmount)
            w.name("amountPaid").value(p.amountPaid)
            w.name("paidVia").value(p.paidVia)
            w.name("dueAmount").value(p.dueAmount)
            w.name("previousBalance").value(p.previousBalance)
            w.name("paymentMode").value(p.paymentMode)
            w.name("notes").value(p.notes)
            w.name("billPhotosJson").value(p.billPhotosJson)
            w.name("cashPocket").value(p.cashPocket)
            w.name("needsSync").value(p.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writePurchaseItems(w: JsonWriter, rows: List<PurchaseItem>) {
        w.name("purchaseItems").beginArray()
        rows.forEach { pi ->
            w.beginObject()
            w.name("id").value(pi.id)
            w.name("purchaseId").value(pi.purchaseId)
            w.name("productId").value(pi.productId)
            w.name("productName").value(pi.productName)
            w.name("quantity").value(pi.quantity)
            w.name("unitCost").value(pi.unitCost)
            w.name("subtotal").value(pi.subtotal)
            w.name("batchNumber").value(pi.batchNumber)
            w.name("expiryDate").value(pi.expiryDate)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeLedgerEntries(w: JsonWriter, rows: List<LedgerEntry>) {
        w.name("ledgerEntries").beginArray()
        rows.forEach { l ->
            w.beginObject()
            w.name("id").value(l.id)
            w.name("partyType").value(l.partyType)
            w.name("partyId").value(l.partyId)
            w.name("partyName").value(l.partyName)
            w.name("type").value(l.type)
            w.name("amount").value(l.amount)
            w.name("datetime").value(l.datetime)
            w.name("note").value(l.note)
            w.name("referenceId").value(l.referenceId)
            w.name("dueDate").value(l.dueDate)
            w.name("smsStatus").value(l.smsStatus)
            w.name("smsSentAt").value(l.smsSentAt)
            w.name("smsError").value(l.smsError)
            w.name("smsRetryCount").value(l.smsRetryCount.toLong())
            w.name("isDeleted").value(l.isDeleted)
            w.name("deletedAt").value(l.deletedAt)
            w.name("needsSync").value(l.needsSync)
            w.name("cashSource").value(l.cashSource)
            w.name("proofPhotoUri").value(l.proofPhotoUri)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeExpenses(w: JsonWriter, rows: List<Expense>) {
        w.name("expenses").beginArray()
        rows.forEach { e ->
            w.beginObject()
            w.name("id").value(e.id)
            w.name("date").value(e.date)
            w.name("category").value(e.category)
            w.name("amount").value(e.amount)
            w.name("note").value(e.note)
            w.name("isRecurring").value(e.isRecurring)
            w.name("billPhotoUri").value(e.billPhotoUri)
            w.name("stockMovementId").value(e.stockMovementId)
            w.name("subReason").value(e.subReason)
            w.name("productId").value(e.productId)
            w.name("productName").value(e.productName)
            w.name("quantity").value(e.quantity)
            w.name("unitType").value(e.unitType)
            w.name("stockOutNotes").value(e.stockOutNotes)
            w.name("paymentMode").value(e.paymentMode)
            w.name("needsSync").value(e.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeEmployees(w: JsonWriter, rows: List<Employee>) {
        w.name("employees").beginArray()
        rows.forEach { emp ->
            w.beginObject()
            w.name("id").value(emp.id)
            w.name("name").value(emp.name)
            w.name("email").value(emp.email)
            w.name("phone").value(emp.phone)
            w.name("pin").value(emp.pin)
            w.name("role").value(emp.role)
            w.name("designation").value(emp.designation)
            w.name("salaryType").value(emp.salaryType)
            w.name("baseSalary").value(emp.baseSalary)
            w.name("joiningDate").value(emp.joiningDate)
            w.name("address").value(emp.address)
            w.name("emergencyContact").value(emp.emergencyContact)
            w.name("notes").value(emp.notes)
            w.name("canMakeSales").value(emp.canMakeSales)
            w.name("canViewCostPrice").value(emp.canViewCostPrice)
            w.name("canManageInventory").value(emp.canManageInventory)
            w.name("canViewKhata").value(emp.canViewKhata)
            w.name("canManageExpenses").value(emp.canManageExpenses)
            w.name("canViewReports").value(emp.canViewReports)
            w.name("canAccessSettings").value(emp.canAccessSettings)
            w.name("canGiveDiscount").value(emp.canGiveDiscount)
            w.name("canDeleteSales").value(emp.canDeleteSales)
            w.name("isActive").value(emp.isActive)
            w.name("createdAt").value(emp.createdAt)
            w.name("needsSync").value(emp.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeEmployeeAttendance(w: JsonWriter, rows: List<EmployeeAttendance>) {
        w.name("employeeAttendances").beginArray()
        rows.forEach { att ->
            w.beginObject()
            w.name("id").value(att.id)
            w.name("employeeId").value(att.employeeId)
            w.name("employeeName").value(att.employeeName)
            w.name("date").value(att.date)
            w.name("status").value(att.status)
            w.name("checkInTime").value(att.checkInTime)
            w.name("checkOutTime").value(att.checkOutTime)
            w.name("note").value(att.note)
            w.name("needsSync").value(att.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeEmployeeSalaryDues(w: JsonWriter, rows: List<EmployeeSalaryDue>) {
        w.name("employeeSalaryDues").beginArray()
        rows.forEach { d ->
            w.beginObject()
            w.name("id").value(d.id)
            w.name("employeeId").value(d.employeeId)
            w.name("employeeName").value(d.employeeName)
            w.name("monthYear").value(d.monthYear)
            w.name("amount").value(d.amount)
            w.name("calculatedDate").value(d.calculatedDate)
            w.name("status").value(d.status)
            w.name("needsSync").value(d.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeEmployeeSalaryPayments(w: JsonWriter, rows: List<EmployeeSalaryPayment>) {
        w.name("employeeSalaryPayments").beginArray()
        rows.forEach { p ->
            w.beginObject()
            w.name("id").value(p.id)
            w.name("employeeId").value(p.employeeId)
            w.name("employeeName").value(p.employeeName)
            w.name("amount").value(p.amount)
            w.name("paymentDate").value(p.paymentDate)
            w.name("paymentMode").value(p.paymentMode)
            w.name("note").value(p.note)
            w.name("needsSync").value(p.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeEmployeeAdvances(w: JsonWriter, rows: List<EmployeeAdvance>) {
        w.name("employeeAdvances").beginArray()
        rows.forEach { a ->
            w.beginObject()
            w.name("id").value(a.id)
            w.name("employeeId").value(a.employeeId)
            w.name("employeeName").value(a.employeeName)
            w.name("amount").value(a.amount)
            w.name("date").value(a.date)
            w.name("note").value(a.note)
            w.name("status").value(a.status)
            w.name("needsSync").value(a.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeOffers(w: JsonWriter, rows: List<Offer>) {
        w.name("offers").beginArray()
        rows.forEach { o ->
            w.beginObject()
            w.name("id").value(o.id)
            w.name("name").value(o.name)
            w.name("type").value(o.type)
            w.name("applicableProductIds").value(o.applicableProductIds)
            w.name("discountValue").value(o.discountValue)
            w.name("buyQty").value(o.buyQty)
            w.name("getQty").value(o.getQty)
            w.name("getDiscountPercent").value(o.getDiscountPercent)
            w.name("comboPrice").value(o.comboPrice)
            w.name("comboProductsJson").value(o.comboProductsJson)
            w.name("startDate").value(o.startDate)
            w.name("endDate").value(o.endDate)
            w.name("isActive").value(o.isActive)
            w.name("createdAt").value(o.createdAt)
            w.name("updatedAt").value(o.updatedAt)
            w.name("minSpendAmount").value(o.minSpendAmount)
            w.name("freeProductId").value(o.freeProductId)
            w.name("freeProductQty").value(o.freeProductQty)
            w.name("freeProductUnit").value(o.freeProductUnit)
            w.endObject()
        }
        w.endArray()
    }

    private fun writePaymentClaims(w: JsonWriter, rows: List<PaymentClaim>) {
        w.name("paymentClaims").beginArray()
        rows.forEach { c ->
            w.beginObject()
            w.name("id").value(c.id)
            w.name("customerId").value(c.customerId)
            w.name("customerName").value(c.customerName)
            w.name("customerPhone").value(c.customerPhone)
            w.name("shareToken").value(c.shareToken)
            w.name("claimedAmount").value(c.claimedAmount)
            w.name("dueBalanceAtClaim").value(c.dueBalanceAtClaim)
            w.name("timestamp").value(c.timestamp)
            w.name("status").value(c.status)
            w.name("note").value(c.note)
            w.name("rejectionReason").value(c.rejectionReason)
            w.name("confirmedAt").value(c.confirmedAt)
            w.name("confirmedBy").value(c.confirmedBy)
            w.name("rejectedAt").value(c.rejectedAt)
            w.name("rejectedBy").value(c.rejectedBy)
            w.name("screenshotData").value(c.screenshotData)
            w.name("screenshotUrl").value(c.screenshotUrl)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeCashClosings(w: JsonWriter, rows: List<CashRegisterClosing>) {
        w.name("cashRegisterClosings").beginArray()
        rows.forEach { c ->
            w.beginObject()
            w.name("id").value(c.id)
            w.name("shiftDate").value(c.shiftDate)
            w.name("openedAt").value(c.openedAt)
            w.name("closedAt").value(c.closedAt)
            w.name("openingFloat").value(c.openingFloat)
            w.name("expectedCash").value(c.expectedCash)
            w.name("countedCash").value(c.countedCash)
            w.name("variance").value(c.variance)
            w.name("cashSalesTotal").value(c.cashSalesTotal)
            w.name("upiSalesTotal").value(c.upiSalesTotal)
            w.name("creditSalesTotal").value(c.creditSalesTotal)
            w.name("khataCashCollected").value(c.khataCashCollected)
            w.name("cashRefundsTotal").value(c.cashRefundsTotal)
            w.name("cashExpensesTotal").value(c.cashExpensesTotal)
            w.name("cashPurchasesTotal").value(c.cashPurchasesTotal)
            w.name("cashPayrollTotal").value(c.cashPayrollTotal)
            w.name("cashAddedTotal").value(c.cashAddedTotal)
            w.name("cashDroppedTotal").value(c.cashDroppedTotal)
            w.name("retainedFloatForNextDay").value(c.retainedFloatForNextDay)
            w.name("handedOverAmount").value(c.handedOverAmount)
            w.name("customerAdvanceCashTotal").value(c.customerAdvanceCashTotal)
            w.name("supplierRefundCashTotal").value(c.supplierRefundCashTotal)
            w.name("udharGivenTotal").value(c.udharGivenTotal)
            w.name("advanceReturnedTotal").value(c.advanceReturnedTotal)
            w.name("personalWithdrawalTotal").value(c.personalWithdrawalTotal)
            w.name("bankDepositTotal").value(c.bankDepositTotal)
            w.name("upiExpensesTotal").value(c.upiExpensesTotal)
            w.name("upiPurchasesTotal").value(c.upiPurchasesTotal)
            w.name("denominationsJson").value(c.denominationsJson)
            w.name("closedByStaffId").value(c.closedByStaffId)
            w.name("closedByStaffName").value(c.closedByStaffName)
            w.name("deviceId").value(c.deviceId)
            w.name("deviceName").value(c.deviceName)
            w.name("notes").value(c.notes)
            w.name("updatedAt").value(c.updatedAt)
            w.name("isDeleted").value(c.isDeleted)
            w.name("deletedAt").value(c.deletedAt)
            w.name("needsSync").value(c.needsSync)
            w.name("shiftId").value(c.shiftId)
            w.name("movedToReserveAmount").value(c.movedToReserveAmount)
            w.name("varianceReason").value(c.varianceReason)
            w.name("explainedDifferenceAmount").value(c.explainedDifferenceAmount)
            w.name("manualCreditGoodsTotal").value(c.manualCreditGoodsTotal)
            w.name("shop2CashOutTotal").value(c.shop2CashOutTotal)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeCashMovements(w: JsonWriter, rows: List<CashDrawerMovement>) {
        w.name("cashDrawerMovements").beginArray()
        rows.forEach { m ->
            w.beginObject()
            w.name("id").value(m.id)
            w.name("datetime").value(m.datetime)
            w.name("type").value(m.type)
            w.name("amount").value(m.amount)
            w.name("note").value(m.note)
            w.name("customerId").value(m.customerId)
            w.name("customerName").value(m.customerName)
            w.name("linkedLedgerId").value(m.linkedLedgerId)
            w.name("staffId").value(m.staffId)
            w.name("staffName").value(m.staffName)
            w.name("deviceId").value(m.deviceId)
            w.name("deviceName").value(m.deviceName)
            w.name("updatedAt").value(m.updatedAt)
            w.name("isDeleted").value(m.isDeleted)
            w.name("deletedAt").value(m.deletedAt)
            w.name("needsSync").value(m.needsSync)
            w.name("pocket").value(m.pocket)
            w.name("targetPocket").value(m.targetPocket)
            w.name("shiftId").value(m.shiftId)
            w.name("sourceRef").value(m.sourceRef)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeCashLedger(w: JsonWriter, rows: List<CashLedgerEntry>) {
        w.name("cashLedger").beginArray()
        rows.forEach { e ->
            w.beginObject()
            w.name("id").value(e.id)
            w.name("pocket").value(e.pocket)
            w.name("direction").value(e.direction)
            w.name("amount").value(e.amount)
            w.name("type").value(e.type)
            w.name("note").value(e.note)
            w.name("shiftId").value(e.shiftId)
            w.name("createdAt").value(e.createdAt)
            w.name("createdByName").value(e.createdByName)
            w.name("sourceRef").value(e.sourceRef)
            w.name("pendingBalanceDelta").value(e.pendingBalanceDelta)
            w.name("updatedAt").value(e.updatedAt)
            w.name("isDeleted").value(e.isDeleted)
            w.name("deletedAt").value(e.deletedAt)
            w.name("needsSync").value(e.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeCashBalances(w: JsonWriter, balances: CashBalancesEntity?) {
        w.name("cashBalances")
        if (balances == null) {
            w.nullValue()
            return
        }
        w.beginObject()
        w.name("id").value(balances.id)
        w.name("reserveBalance").value(balances.reserveBalance)
        w.name("bankBalance").value(balances.bankBalance)
        w.name("reserveOpeningSet").value(balances.reserveOpeningSet)
        w.name("bankOpeningSet").value(balances.bankOpeningSet)
        w.name("updatedAt").value(balances.updatedAt)
        w.name("updatedByName").value(balances.updatedByName)
        w.name("needsSync").value(balances.needsSync)
        w.endObject()
    }

    private fun writeRewardCoupons(w: JsonWriter, rows: List<RewardCoupon>) {
        w.name("rewardCoupons").beginArray()
        rows.forEach { c ->
            w.beginObject()
            w.name("id").value(c.id)
            w.name("code").value(c.code)
            w.name("titleEn").value(c.titleEn)
            w.name("titleBn").value(c.titleBn)
            w.name("discountType").value(c.discountType)
            w.name("discountValue").value(c.discountValue)
            w.name("minBillAmount").value(c.minBillAmount)
            w.name("maxDiscountAmount").value(c.maxDiscountAmount)
            w.name("maxTotalUses").value(c.maxTotalUses.toLong())
            w.name("usedCount").value(c.usedCount.toLong())
            w.name("expiryTimestamp").value(c.expiryTimestamp)
            w.name("isActive").value(c.isActive)
            w.name("createdAt").value(c.createdAt)
            w.name("updatedAt").value(c.updatedAt)
            w.name("isDeleted").value(c.isDeleted)
            w.name("deletedAt").value(c.deletedAt)
            w.name("needsSync").value(c.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeLoyaltyTransactions(w: JsonWriter, rows: List<LoyaltyTransaction>) {
        w.name("loyaltyTransactions").beginArray()
        rows.forEach { t ->
            w.beginObject()
            w.name("id").value(t.id)
            w.name("customerId").value(t.customerId)
            w.name("customerName").value(t.customerName)
            w.name("saleId").value(t.saleId)
            w.name("type").value(t.type)
            w.name("pointsDelta").value(t.pointsDelta)
            w.name("rupeeValue").value(t.rupeeValue)
            w.name("datetime").value(t.datetime)
            w.name("note").value(t.note)
            w.name("staffId").value(t.staffId)
            w.name("staffName").value(t.staffName)
            w.name("updatedAt").value(t.updatedAt)
            w.name("isDeleted").value(t.isDeleted)
            w.name("deletedAt").value(t.deletedAt)
            w.name("needsSync").value(t.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeStockTransfers(w: JsonWriter, rows: List<StockTransfer>) {
        w.name("stockTransfers").beginArray()
        rows.forEach { t ->
            w.beginObject()
            w.name("id").value(t.id)
            w.name("transferNumber").value(t.transferNumber)
            w.name("status").value(t.status)
            w.name("itemsJson").value(t.itemsJson)
            w.name("sentTotalAmount").value(t.sentTotalAmount)
            w.name("receivedTotalAmount").value(t.receivedTotalAmount)
            w.name("shortTotalAmount").value(t.shortTotalAmount)
            w.name("advanceAppliedAmount").value(t.advanceAppliedAmount)
            w.name("paidCashAmount").value(t.paidCashAmount)
            w.name("paidUpiAmount").value(t.paidUpiAmount)
            w.name("creditDueAmount").value(t.creditDueAmount)
            w.name("paymentChoice").value(t.paymentChoice)
            w.name("note").value(t.note)
            w.name("staffId").value(t.staffId)
            w.name("staffName").value(t.staffName)
            w.name("createdAt").value(t.createdAt)
            w.name("receivedAt").value(t.receivedAt)
            w.name("cancelledAt").value(t.cancelledAt)
            w.name("cancelReason").value(t.cancelReason)
            w.name("updatedAt").value(t.updatedAt)
            w.name("isDeleted").value(t.isDeleted)
            w.name("deletedAt").value(t.deletedAt)
            w.name("needsSync").value(t.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeShop2Payments(w: JsonWriter, rows: List<Shop2Payment>) {
        w.name("shop2Payments").beginArray()
        rows.forEach { p ->
            w.beginObject()
            w.name("id").value(p.id)
            w.name("amount").value(p.amount)
            w.name("paymentMode").value(p.paymentMode)
            w.name("paymentKind").value(p.paymentKind)
            w.name("transferId").value(p.transferId)
            w.name("transferNumber").value(p.transferNumber)
            w.name("gallaMovementId").value(p.gallaMovementId)
            w.name("cashLedgerId").value(p.cashLedgerId)
            w.name("shiftId").value(p.shiftId)
            w.name("note").value(p.note)
            w.name("staffId").value(p.staffId)
            w.name("staffName").value(p.staffName)
            w.name("datetime").value(p.datetime)
            w.name("isReversed").value(p.isReversed)
            w.name("reversedAt").value(p.reversedAt)
            w.name("reverseReason").value(p.reverseReason)
            w.name("reversedByName").value(p.reversedByName)
            w.name("updatedAt").value(p.updatedAt)
            w.name("isDeleted").value(p.isDeleted)
            w.name("deletedAt").value(p.deletedAt)
            w.name("needsSync").value(p.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeShop2Shortages(w: JsonWriter, rows: List<Shop2ShortageItem>) {
        w.name("shop2ShortageItems").beginArray()
        rows.forEach { s ->
            w.beginObject()
            w.name("id").value(s.id)
            w.name("transferId").value(s.transferId)
            w.name("transferNumber").value(s.transferNumber)
            w.name("productId").value(s.productId)
            w.name("productName").value(s.productName)
            w.name("unitType").value(s.unitType)
            w.name("sentQty").value(s.sentQty)
            w.name("receivedQty").value(s.receivedQty)
            w.name("shortQty").value(s.shortQty)
            w.name("unitPrice").value(s.unitPrice)
            w.name("lossAmount").value(s.lossAmount)
            w.name("resolutionStatus").value(s.resolutionStatus)
            w.name("resolutionNote").value(s.resolutionNote)
            w.name("linkedStockOutId").value(s.linkedStockOutId)
            w.name("resolvedAt").value(s.resolvedAt)
            w.name("resolvedByName").value(s.resolvedByName)
            w.name("createdAt").value(s.createdAt)
            w.name("updatedAt").value(s.updatedAt)
            w.name("isDeleted").value(s.isDeleted)
            w.name("deletedAt").value(s.deletedAt)
            w.name("needsSync").value(s.needsSync)
            w.endObject()
        }
        w.endArray()
    }

    private fun writeShop2Charges(w: JsonWriter, rows: List<Shop2Charge>) {
        w.name("shop2Charges").beginArray()
        rows.forEach { c ->
            w.beginObject()
            w.name("id").value(c.id)
            w.name("entryKind").value(c.entryKind)
            w.name("sourcePocket").value(c.sourcePocket)
            w.name("amount").value(c.amount)
            w.name("datetime").value(c.datetime)
            w.name("note").value(c.note)
            w.name("gallaMovementId").value(c.gallaMovementId)
            w.name("cashLedgerId").value(c.cashLedgerId)
            w.name("shiftId").value(c.shiftId)
            w.name("staffId").value(c.staffId)
            w.name("staffName").value(c.staffName)
            w.name("isReversed").value(c.isReversed)
            w.name("reversedAt").value(c.reversedAt)
            w.name("reverseReason").value(c.reverseReason)
            w.name("reversedByName").value(c.reversedByName)
            w.name("updatedAt").value(c.updatedAt)
            w.name("isDeleted").value(c.isDeleted)
            w.name("deletedAt").value(c.deletedAt)
            w.name("needsSync").value(c.needsSync)
            w.endObject()
        }
        w.endArray()
    }
}
