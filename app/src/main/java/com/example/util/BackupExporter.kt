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
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RestoredBackupData(
    val products: List<Product>,
    val customers: List<Customer>,
    val suppliers: List<Supplier>,
    val expenses: List<Expense>,
    val employees: List<Employee>,
    val productBatches: List<ProductBatch> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val purchaseItems: List<PurchaseItem> = emptyList(),
    val sales: List<Sale> = emptyList(),
    val saleItems: List<SaleItem> = emptyList(),
    val salesReturns: List<SaleReturn> = emptyList(),
    val returnItems: List<ReturnItem> = emptyList(),
    val stockOutEntries: List<StockOutEntry> = emptyList(),
    val productCategories: List<String> = emptyList()
)

object BackupExporter {

    private const val MAX_FIRESTORE_CHUNK_CHARS = 650_000

    fun compressJsonToGzipBase64Chunks(jsonText: String): List<String> {
        val bytes = jsonText.toByteArray(Charsets.UTF_8)
        val bos = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(bos).use { gzip ->
            gzip.write(bytes)
        }
        val base64 = java.util.Base64.getEncoder().encodeToString(bos.toByteArray())
        if (base64.length <= MAX_FIRESTORE_CHUNK_CHARS) {
            return listOf(base64)
        }
        return base64.chunked(MAX_FIRESTORE_CHUNK_CHARS)
    }

    fun decompressGzipBase64ChunksToJson(chunks: List<String>): String {
        val joined = chunks.joinToString("")
        val compressedBytes = java.util.Base64.getDecoder().decode(joined)
        return java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(compressedBytes))
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
    }

    fun buildFullBackupJson(
        storeName: String,
        products: List<Product>,
        customers: List<Customer>,
        suppliers: List<Supplier>,
        sales: List<Sale>,
        expenses: List<Expense>,
        employees: List<Employee>
    ): String {
        return buildFullBackupV2Json(
            storeName = storeName,
            bundle = FullStoreTransferBundle(
                sourceLabel = storeName.ifBlank { "Amar Dukan Store" },
                formatVersion = 2,
                products = products,
                customers = customers,
                suppliers = suppliers,
                sales = sales,
                expenses = expenses,
                employees = employees
            )
        )
    }

    fun buildFullBackupV2Json(
        storeName: String,
        bundle: FullStoreTransferBundle
    ): String {
        val now = System.currentTimeMillis()
        val root = JSONObject()
        root.put("formatVersion", 2)
        root.put("exportedAt", now)
        root.put("exportedDate", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now)))
        root.put("storeName", storeName)

        root.put("productCategories", JSONArray().apply {
            bundle.productCategories.forEach { put(it) }
        })

        root.put("products", JSONArray().apply {
            bundle.products.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("nameEn", p.nameEn)
                    put("nameBn", p.nameBn)
                    put("category", p.category)
                    put("unitType", p.unitType)
                    put("costPrice", p.costPrice)
                    put("sellingPrice", p.sellingPrice)
                    put("mrp", p.mrp)
                    put("currentStock", p.currentStock)
                    put("lowStockThreshold", p.lowStockThreshold)
                    put("barcode", p.barcode)
                    put("secondaryUnitType", p.secondaryUnitType)
                    put("secondaryUnitRatio", p.secondaryUnitRatio)
                    put("imageUri", p.imageUri)
                    put("expiryDate", p.expiryDate)
                    put("wholesalePrice", p.wholesalePrice)
                    put("wholesaleMinQty", p.wholesaleMinQty)
                    put("piecesPerBox", p.piecesPerBox)
                    put("boxPrice", p.boxPrice)
                    put("boxMrp", p.boxMrp)
                    put("barcodeVariantsJson", p.barcodeVariantsJson)
                    put("isOnlineVisible", p.isOnlineVisible)
                    put("onlineMinOrderQty", p.onlineMinOrderQty)
                    put("onlineMaxOrderQty", p.onlineMaxOrderQty)
                    put("bulkUnitType", p.bulkUnitType)
                    put("bulkQuantity", p.bulkQuantity)
                    put("bulkPrice", p.bulkPrice)
                    put("lowStockDismissed", p.lowStockDismissed)
                })
            }
        })

        root.put("productBatches", JSONArray().apply {
            bundle.productBatches.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("productId", b.productId)
                    put("batchNumber", b.batchNumber)
                    put("expiryDate", b.expiryDate)
                    put("costPrice", b.costPrice)
                    put("sellingPrice", b.sellingPrice)
                    put("quantity", b.quantity)
                    put("mfgDate", b.mfgDate)
                })
            }
        })

        root.put("customers", JSONArray().apply {
            bundle.customers.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("phone", c.phone)
                    put("balance", c.balance)
                    put("photoUri", c.photoUri)
                    put("creditLimit", c.creditLimit)
                    put("shareToken", c.shareToken)
                    put("interestExempt", c.interestExempt)
                    put("customInterestRate", c.customInterestRate)
                    put("customGracePeriodDays", c.customGracePeriodDays)
                })
            }
        })

        root.put("ledgerEntries", JSONArray().apply {
            bundle.ledgerEntries.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("partyType", l.partyType)
                    put("partyId", l.partyId)
                    put("partyName", l.partyName)
                    put("type", l.type)
                    put("amount", l.amount)
                    put("datetime", l.datetime)
                    put("note", l.note)
                    put("referenceId", l.referenceId)
                    put("dueDate", l.dueDate)
                    put("proofPhotoUri", l.proofPhotoUri)
                })
            }
        })

        root.put("suppliers", JSONArray().apply {
            bundle.suppliers.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("phone", s.phone)
                    put("balance", s.balance)
                    put("address", s.address)
                    put("gstin", s.gstin)
                    put("notes", s.notes)
                    put("photoUri", s.photoUri)
                })
            }
        })

        root.put("purchases", JSONArray().apply {
            bundle.purchases.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("datetime", p.datetime)
                    put("supplierId", p.supplierId)
                    put("supplierName", p.supplierName)
                    put("totalAmount", p.totalAmount)
                    put("amountPaid", p.amountPaid)
                    put("paidVia", p.paidVia)
                    put("dueAmount", p.dueAmount)
                    put("previousBalance", p.previousBalance)
                    put("paymentMode", p.paymentMode)
                    put("notes", p.notes)
                    put("billPhotosJson", p.billPhotosJson)
                })
            }
        })

        root.put("purchaseItems", JSONArray().apply {
            bundle.purchaseItems.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("purchaseId", item.purchaseId)
                    put("productId", item.productId)
                    put("productName", item.productName)
                    put("quantity", item.quantity)
                    put("unitCost", item.unitCost)
                    put("subtotal", item.subtotal)
                    put("batchNumber", item.batchNumber)
                    put("expiryDate", item.expiryDate)
                })
            }
        })

        val activeSales = bundle.sales.filter { !it.isDeleted }
        root.put("salesCount", activeSales.size)
        root.put("sales", JSONArray().apply {
            activeSales.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("datetime", s.datetime)
                    put("totalAmount", s.totalAmount)
                    put("discount", s.discount)
                    put("discountType", s.discountType)
                    put("discountValue", s.discountValue)
                    put("finalAmount", s.finalAmount)
                    put("paymentMode", s.paymentMode)
                    put("customerId", s.customerId)
                    put("customerName", s.customerName)
                    put("isHeld", s.isHeld)
                    put("notes", s.notes)
                    put("receivedAmount", s.receivedAmount)
                    put("dueAmount", s.dueAmount)
                    put("previousBalance", s.previousBalance)
                    put("khataDeposit", s.khataDeposit)
                    put("staffId", s.staffId)
                    put("staffName", s.staffName)
                    put("dueDate", s.dueDate)
                })
            }
        })

        root.put("saleItems", JSONArray().apply {
            bundle.saleItems.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("saleId", item.saleId)
                    put("productId", item.productId)
                    put("productNameEn", item.productNameEn)
                    put("productNameBn", item.productNameBn)
                    put("unitType", item.unitType)
                    put("quantity", item.quantity)
                    put("unitPrice", item.unitPrice)
                    put("costPrice", item.costPrice)
                    put("subtotal", item.subtotal)
                    put("totalCost", item.totalCost)
                    put("mrp", item.mrp)
                    put("variantBarcode", item.variantBarcode)
                    put("billDiscountShare", item.billDiscountShare)
                })
            }
        })

        root.put("saleReturns", JSONArray().apply {
            bundle.saleReturns.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("saleId", r.saleId)
                    put("voucherNumber", r.voucherNumber)
                    put("datetime", r.datetime)
                    put("customerId", r.customerId)
                    put("customerName", r.customerName)
                    put("totalRefundAmount", r.totalRefundAmount)
                    put("returnedAmount", r.returnedAmount)
                    put("exchangeAmount", r.exchangeAmount)
                    put("paymentMode", r.paymentMode)
                    put("type", r.type)
                    put("note", r.note)
                    put("staffId", r.staffId)
                    put("staffName", r.staffName)
                })
            }
        })

        root.put("returnItems", JSONArray().apply {
            bundle.returnItems.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("returnId", item.returnId)
                    put("productId", item.productId)
                    put("productNameEn", item.productNameEn)
                    put("productNameBn", item.productNameBn)
                    put("unitType", item.unitType)
                    put("quantity", item.quantity)
                    put("unitPrice", item.unitPrice)
                    put("subtotal", item.subtotal)
                    put("action", item.action)
                })
            }
        })

        root.put("stockOutEntries", JSONArray().apply {
            bundle.stockOutEntries.forEach { so ->
                put(JSONObject().apply {
                    put("id", so.id)
                    put("productId", so.productId)
                    put("productName", so.productName)
                    put("quantity", so.quantity)
                    put("unitType", so.unitType)
                    put("reason", so.reason)
                    put("datetime", so.datetime)
                    put("note", so.note)
                    put("staffId", so.staffId)
                    put("staffName", so.staffName)
                    put("costPrice", so.costPrice)
                    put("costValue", so.costValue)
                    put("countAsExpense", so.countAsExpense)
                    put("linkedExpenseId", so.linkedExpenseId)
                })
            }
        })

        root.put("expenses", JSONArray().apply {
            bundle.expenses.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id)
                    put("date", e.date)
                    put("category", e.category)
                    put("amount", e.amount)
                    put("note", e.note)
                    put("isRecurring", e.isRecurring)
                    put("billPhotoUri", e.billPhotoUri)
                    put("stockMovementId", e.stockMovementId)
                    put("subReason", e.subReason)
                    put("productId", e.productId)
                    put("productName", e.productName)
                    put("quantity", e.quantity)
                    put("unitType", e.unitType)
                    put("stockOutNotes", e.stockOutNotes)
                    put("paymentMode", e.paymentMode.ifBlank { "CASH" })
                })
            }
        })

        root.put("employees", JSONArray().apply {
            bundle.employees.forEach { emp ->
                put(JSONObject().apply {
                    put("id", emp.id)
                    put("name", emp.name)
                    put("email", emp.email)
                    put("phone", emp.phone)
                    put("pin", emp.pin)
                    put("role", emp.role)
                    put("baseSalary", emp.baseSalary)
                    put("canMakeSales", emp.canMakeSales)
                    put("canViewKhata", emp.canViewKhata)
                    put("canManageInventory", emp.canManageInventory)
                    put("canManageExpenses", emp.canManageExpenses)
                })
            }
        })

        return root.toString(2)
    }

    fun parseBackupJson(jsonText: String): Result<RestoredBackupData> {
        return parseFullTransferJson(jsonText).map { bundle ->
            RestoredBackupData(
                products = bundle.products,
                customers = bundle.customers,
                suppliers = bundle.suppliers,
                expenses = bundle.expenses,
                employees = bundle.employees,
                productBatches = bundle.productBatches,
                ledgerEntries = bundle.ledgerEntries,
                purchases = bundle.purchases,
                purchaseItems = bundle.purchaseItems,
                sales = bundle.sales,
                saleItems = bundle.saleItems,
                salesReturns = bundle.saleReturns,
                returnItems = bundle.returnItems,
                stockOutEntries = bundle.stockOutEntries,
                productCategories = bundle.productCategories
            )
        }
    }

    fun parseFullTransferJson(jsonText: String): Result<FullStoreTransferBundle> {
        return try {
            val root = JSONObject(jsonText)
            val formatVersion = root.optInt("formatVersion", 1)
            val storeName = root.optString("storeName", "Imported Backup").ifBlank { "Imported Backup" }
            val exportedAt = root.optLong("exportedAt", System.currentTimeMillis())

            val categories = mutableListOf<String>()
            (root.optJSONArray("productCategories") ?: root.optJSONArray("categories"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let { categories.add(it) }
                }
            }

            val products = mutableListOf<Product>()
            root.optJSONArray("products")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    products.add(
                        Product(
                            id = id,
                            nameEn = o.optString("nameEn").ifBlank { o.optString("name") },
                            nameBn = o.optString("nameBn"),
                            category = o.optString("category"),
                            unitType = o.optString("unitType", "piece").ifBlank { "piece" },
                            costPrice = o.optDouble("costPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            sellingPrice = o.optDouble("sellingPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            mrp = o.optDouble("mrp", 0.0).let { if (it.isNaN()) 0.0 else it },
                            currentStock = o.optDouble("currentStock", 0.0).let { if (it.isNaN()) 0.0 else it },
                            lowStockThreshold = o.optDouble("lowStockThreshold", 5.0).let { if (it.isNaN()) 5.0 else it },
                            barcode = o.optString("barcode"),
                            secondaryUnitType = o.optString("secondaryUnitType"),
                            secondaryUnitRatio = o.optDouble("secondaryUnitRatio", 0.0).let { if (it.isNaN()) 0.0 else it },
                            imageUri = o.optString("imageUri").ifBlank { o.optString("imageUrl") },
                            expiryDate = o.optString("expiryDate"),
                            wholesalePrice = o.optDouble("wholesalePrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            wholesaleMinQty = o.optDouble("wholesaleMinQty", 0.0).let { if (it.isNaN()) 0.0 else it },
                            piecesPerBox = o.optInt("piecesPerBox", 0),
                            boxPrice = o.optDouble("boxPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            boxMrp = o.optDouble("boxMrp", 0.0).let { if (it.isNaN()) 0.0 else it },
                            barcodeVariantsJson = o.optString("barcodeVariantsJson", "[]").ifBlank { "[]" },
                            isOnlineVisible = o.optBoolean("isOnlineVisible", true),
                            onlineMinOrderQty = o.optDouble("onlineMinOrderQty", 1.0).let { if (it.isNaN()) 1.0 else it },
                            onlineMaxOrderQty = o.optDouble("onlineMaxOrderQty", 50.0).let { if (it.isNaN()) 50.0 else it },
                            bulkUnitType = o.optString("bulkUnitType"),
                            bulkQuantity = o.optDouble("bulkQuantity", 0.0).let { if (it.isNaN()) 0.0 else it },
                            bulkPrice = o.optDouble("bulkPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            lowStockDismissed = o.optBoolean("lowStockDismissed", false),
                            needsSync = true
                        )
                    )
                }
            }

            val batches = mutableListOf<ProductBatch>()
            (root.optJSONArray("productBatches") ?: root.optJSONArray("product_batches"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    batches.add(
                        ProductBatch(
                            id = id,
                            productId = o.optString("productId"),
                            batchNumber = o.optString("batchNumber"),
                            expiryDate = o.optString("expiryDate"),
                            costPrice = o.optDouble("costPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            sellingPrice = o.optDouble("sellingPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            quantity = o.optDouble("quantity", 0.0).let { if (it.isNaN()) 0.0 else it },
                            mfgDate = o.optString("mfgDate"),
                            needsSync = true
                        )
                    )
                }
            }

            val customers = mutableListOf<Customer>()
            root.optJSONArray("customers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    customers.add(
                        Customer(
                            id = id,
                            name = o.optString("name"),
                            phone = o.optString("phone"),
                            balance = o.optDouble("balance", 0.0).let { if (it.isNaN()) 0.0 else it },
                            photoUri = o.optString("photoUri"),
                            creditLimit = o.optDouble("creditLimit", 5000.0).let { if (it.isNaN()) 5000.0 else it },
                            shareToken = o.optString("shareToken"),
                            interestExempt = o.optBoolean("interestExempt", false),
                            customInterestRate = o.optDouble("customInterestRate", 0.0).let { if (it.isNaN()) 0.0 else it },
                            customGracePeriodDays = o.optInt("customGracePeriodDays", 0),
                            needsSync = true
                        )
                    )
                }
            }

            val ledgerEntries = mutableListOf<LedgerEntry>()
            (root.optJSONArray("ledgerEntries") ?: root.optJSONArray("ledger_entries"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    ledgerEntries.add(
                        LedgerEntry(
                            id = id,
                            partyType = o.optString("partyType", "CUSTOMER").ifBlank { "CUSTOMER" },
                            partyId = o.optString("partyId"),
                            partyName = o.optString("partyName"),
                            type = o.optString("type", "DEBIT").ifBlank { "DEBIT" },
                            amount = o.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            datetime = o.optLong("datetime", System.currentTimeMillis()),
                            note = o.optString("note"),
                            referenceId = o.optString("referenceId"),
                            dueDate = o.optString("dueDate"),
                            proofPhotoUri = o.optString("proofPhotoUri"),
                            needsSync = true
                        )
                    )
                }
            }

            val suppliers = mutableListOf<Supplier>()
            root.optJSONArray("suppliers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    suppliers.add(
                        Supplier(
                            id = id,
                            name = o.optString("name"),
                            phone = o.optString("phone"),
                            balance = o.optDouble("balance", 0.0).let { if (it.isNaN()) 0.0 else it },
                            address = o.optString("address"),
                            gstin = o.optString("gstin"),
                            notes = o.optString("notes"),
                            photoUri = o.optString("photoUri"),
                            needsSync = true
                        )
                    )
                }
            }

            val purchases = mutableListOf<Purchase>()
            root.optJSONArray("purchases")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    purchases.add(
                        Purchase(
                            id = id,
                            datetime = o.optLong("datetime", System.currentTimeMillis()),
                            supplierId = o.optString("supplierId"),
                            supplierName = o.optString("supplierName"),
                            totalAmount = o.optDouble("totalAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            amountPaid = o.optDouble("amountPaid", 0.0).let { if (it.isNaN()) 0.0 else it },
                            paidVia = o.optString("paidVia", "CASH").ifBlank { "CASH" },
                            dueAmount = o.optDouble("dueAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            previousBalance = o.optDouble("previousBalance", 0.0).let { if (it.isNaN()) 0.0 else it },
                            paymentMode = o.optString("paymentMode", "CASH").ifBlank { "CASH" },
                            notes = o.optString("notes"),
                            billPhotosJson = o.optString("billPhotosJson"),
                            needsSync = true
                        )
                    )
                }
            }

            val purchaseItems = mutableListOf<PurchaseItem>()
            (root.optJSONArray("purchaseItems") ?: root.optJSONArray("purchase_items"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    purchaseItems.add(
                        PurchaseItem(
                            id = id,
                            purchaseId = o.optString("purchaseId"),
                            productId = o.optString("productId"),
                            productName = o.optString("productName"),
                            quantity = o.optDouble("quantity", 0.0).let { if (it.isNaN()) 0.0 else it },
                            unitCost = o.optDouble("unitCost", 0.0).let { if (it.isNaN()) 0.0 else it },
                            subtotal = o.optDouble("subtotal", 0.0).let { if (it.isNaN()) 0.0 else it },
                            batchNumber = o.optString("batchNumber"),
                            expiryDate = o.optString("expiryDate")
                        )
                    )
                }
            }

            val sales = mutableListOf<Sale>()
            val saleItems = mutableListOf<SaleItem>()
            root.optJSONArray("sales")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank() || o.optBoolean("isDeleted", false)) continue
                    sales.add(
                        Sale(
                            id = id,
                            datetime = o.optLong("datetime", System.currentTimeMillis()),
                            totalAmount = o.optDouble("totalAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            discount = o.optDouble("discount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            discountType = o.optString("discountType"),
                            discountValue = o.optDouble("discountValue", 0.0).let { if (it.isNaN()) 0.0 else it },
                            finalAmount = o.optDouble("finalAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            paymentMode = o.optString("paymentMode", "CASH").ifBlank { "CASH" },
                            customerId = o.optString("customerId"),
                            customerName = o.optString("customerName"),
                            isHeld = o.optBoolean("isHeld", false),
                            notes = o.optString("notes"),
                            receivedAmount = o.optDouble("receivedAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            dueAmount = o.optDouble("dueAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            previousBalance = o.optDouble("previousBalance", 0.0).let { if (it.isNaN()) 0.0 else it },
                            khataDeposit = o.optDouble("khataDeposit", 0.0).let { if (it.isNaN()) 0.0 else it },
                            staffId = o.optString("staffId"),
                            staffName = o.optString("staffName"),
                            dueDate = o.optString("dueDate"),
                            createdByDeviceId = o.optString("createdByDeviceId"),
                            createdByDeviceName = o.optString("createdByDeviceName"),
                            duplicateDismissed = o.optBoolean("duplicateDismissed", false),
                            needsSync = true
                        )
                    )
                    val embedded = o.optJSONArray("items") ?: o.optJSONArray("saleItems")
                    embedded?.let { embArr ->
                        for (j in 0 until embArr.length()) {
                            val itemObj = embArr.optJSONObject(j) ?: continue
                            parseSaleItemJson(itemObj, "${id}_item_$j", id)?.let { saleItems.add(it) }
                        }
                    }
                }
            }

            (root.optJSONArray("saleItems") ?: root.optJSONArray("sale_items"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    parseSaleItemJson(o, id, o.optString("saleId"))?.let { saleItems.add(it) }
                }
            }

            val saleReturns = mutableListOf<SaleReturn>()
            (root.optJSONArray("saleReturns") ?: root.optJSONArray("sales_returns"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    saleReturns.add(
                        SaleReturn(
                            id = id,
                            saleId = o.optString("saleId"),
                            voucherNumber = o.optString("voucherNumber").ifBlank { id },
                            datetime = o.optLong("datetime", System.currentTimeMillis()),
                            customerId = o.optString("customerId"),
                            customerName = o.optString("customerName"),
                            totalRefundAmount = o.optDouble("totalRefundAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            returnedAmount = o.optDouble("returnedAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            exchangeAmount = o.optDouble("exchangeAmount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            paymentMode = o.optString("paymentMode", "CASH").ifBlank { "CASH" },
                            type = o.optString("type", "RETURN").ifBlank { "RETURN" },
                            note = o.optString("note"),
                            staffId = o.optString("staffId"),
                            staffName = o.optString("staffName"),
                            needsSync = true
                        )
                    )
                }
            }

            val returnItems = mutableListOf<ReturnItem>()
            (root.optJSONArray("returnItems") ?: root.optJSONArray("return_items"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    returnItems.add(
                        ReturnItem(
                            id = id,
                            returnId = o.optString("returnId"),
                            productId = o.optString("productId"),
                            productNameEn = o.optString("productNameEn"),
                            productNameBn = o.optString("productNameBn"),
                            unitType = o.optString("unitType", "piece").ifBlank { "piece" },
                            quantity = o.optDouble("quantity", 1.0).let { if (it.isNaN()) 1.0 else it },
                            unitPrice = o.optDouble("unitPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            subtotal = o.optDouble("subtotal", 0.0).let { if (it.isNaN()) 0.0 else it },
                            action = o.optString("action", "refund").ifBlank { "refund" }
                        )
                    )
                }
            }

            val stockOutEntries = mutableListOf<StockOutEntry>()
            (root.optJSONArray("stockOutEntries") ?: root.optJSONArray("stock_out_entries"))?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    stockOutEntries.add(
                        StockOutEntry(
                            id = id,
                            productId = o.optString("productId"),
                            productName = o.optString("productName"),
                            quantity = o.optDouble("quantity", 0.0).let { if (it.isNaN()) 0.0 else it },
                            unitType = o.optString("unitType"),
                            reason = o.optString("reason", "Damaged").ifBlank { "Damaged" },
                            datetime = o.optLong("datetime", System.currentTimeMillis()),
                            note = o.optString("note"),
                            staffId = o.optString("staffId"),
                            staffName = o.optString("staffName"),
                            costPrice = o.optDouble("costPrice", 0.0).let { if (it.isNaN()) 0.0 else it },
                            costValue = o.optDouble("costValue", 0.0).let { if (it.isNaN()) 0.0 else it },
                            countAsExpense = o.optBoolean("countAsExpense", true),
                            linkedExpenseId = o.optString("linkedExpenseId"),
                            needsSync = true
                        )
                    )
                }
            }

            val expenses = mutableListOf<Expense>()
            root.optJSONArray("expenses")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    expenses.add(
                        Expense(
                            id = id,
                            date = o.optString("date"),
                            category = o.optString("category"),
                            amount = o.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it },
                            note = o.optString("note"),
                            isRecurring = o.optBoolean("isRecurring", false),
                            billPhotoUri = o.optString("billPhotoUri"),
                            stockMovementId = o.optString("stockMovementId"),
                            subReason = o.optString("subReason"),
                            productId = o.optString("productId"),
                            productName = o.optString("productName"),
                            quantity = o.optDouble("quantity", 0.0).let { if (it.isNaN()) 0.0 else it },
                            unitType = o.optString("unitType"),
                            stockOutNotes = o.optString("stockOutNotes"),
                            paymentMode = o.optString("paymentMode", "CASH").ifBlank { "CASH" },
                            needsSync = true
                        )
                    )
                }
            }

            val employees = mutableListOf<Employee>()
            root.optJSONArray("employees")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    employees.add(
                        Employee(
                            id = id,
                            name = o.optString("name"),
                            email = o.optString("email"),
                            phone = o.optString("phone"),
                            pin = o.optString("pin"),
                            role = o.optString("role", "EMPLOYEE"),
                            baseSalary = o.optDouble("baseSalary", 0.0).let { if (it.isNaN()) 0.0 else it },
                            canMakeSales = o.optBoolean("canMakeSales", true),
                            canViewKhata = o.optBoolean("canViewKhata", false),
                            canManageInventory = o.optBoolean("canManageInventory", false),
                            canManageExpenses = o.optBoolean("canManageExpenses", false),
                            isActive = true,
                            needsSync = true
                        )
                    )
                }
            }

            Result.success(
                FullStoreTransferBundle(
                    sourceLabel = storeName,
                    exportedAtMs = exportedAt,
                    formatVersion = formatVersion,
                    products = products,
                    productBatches = batches,
                    customers = customers,
                    ledgerEntries = ledgerEntries,
                    suppliers = suppliers,
                    purchases = purchases,
                    purchaseItems = purchaseItems,
                    sales = sales,
                    saleItems = saleItems.distinctBy { it.id },
                    saleReturns = saleReturns,
                    returnItems = returnItems,
                    stockOutEntries = stockOutEntries,
                    expenses = expenses,
                    employees = employees,
                    productCategories = CategoryPolicy.deduplicateCaseInsensitive(categories)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseSaleItemJson(
        o: JSONObject,
        fallbackId: String,
        fallbackSaleId: String
    ): SaleItem? {
        val saleId = o.optString("saleId").ifBlank { fallbackSaleId }
        if (saleId.isBlank()) return null
        val qty = o.optDouble("quantity", o.optDouble("qty", 1.0)).let { if (it.isNaN()) 1.0 else it }
        val unitPrice = o.optDouble("unitPrice", o.optDouble("price", 0.0)).let { if (it.isNaN()) 0.0 else it }
        val costPrice = o.optDouble("costPrice", 0.0).let { if (it.isNaN()) 0.0 else it }
        val rawSub = o.optDouble("subtotal", 0.0).let { if (it.isNaN()) 0.0 else it }
        val rawCost = o.optDouble("totalCost", 0.0).let { if (it.isNaN()) 0.0 else it }
        return SaleItem(
            id = o.optString("id").ifBlank { fallbackId },
            saleId = saleId,
            productId = o.optString("productId"),
            productNameEn = o.optString("productNameEn")
                .ifBlank { o.optString("nameEn") }
                .ifBlank { o.optString("name") },
            productNameBn = o.optString("productNameBn").ifBlank { o.optString("nameBn") },
            unitType = o.optString("unitType", o.optString("unit", "piece")).ifBlank { "piece" },
            quantity = qty,
            unitPrice = unitPrice,
            costPrice = costPrice,
            subtotal = if (rawSub > 0.0) rawSub else unitPrice * qty,
            totalCost = if (rawCost > 0.0) rawCost else costPrice * qty,
            mrp = o.optDouble("mrp", 0.0).let { if (it.isNaN()) 0.0 else it },
            variantBarcode = o.optString("variantBarcode"),
            billDiscountShare = o.optDouble("billDiscountShare", 0.0).let { if (it.isNaN()) 0.0 else it }
        )
    }

    fun buildInventoryCsv(products: List<Product>): String {
        val sb = StringBuilder()
        sb.appendLine("ID,Name (EN),Name (BN),Category,Unit,Cost Price,Selling Price,MRP,Current Stock,Low Stock Threshold,Barcode")
        products.forEach { p ->
            fun esc(s: String) = "\"${s.replace("\"", "\"\"")}\""
            sb.appendLine(
                "${esc(p.id)},${esc(p.nameEn)},${esc(p.nameBn)},${esc(p.category)},${esc(p.unitType)}," +
                    "${p.costPrice},${p.sellingPrice},${p.mrp},${p.currentStock},${p.lowStockThreshold},${esc(p.barcode)}"
            )
        }
        return sb.toString()
    }

    fun buildKhataCsv(customers: List<Customer>): String {
        val sb = StringBuilder()
        sb.appendLine("ID,Customer Name,Phone,Outstanding Balance,Credit Limit")
        customers.forEach { c ->
            fun esc(s: String) = "\"${s.replace("\"", "\"\"")}\""
            sb.appendLine("${esc(c.id)},${esc(c.name)},${esc(c.phone)},${c.balance},${c.creditLimit}")
        }
        return sb.toString()
    }
}
