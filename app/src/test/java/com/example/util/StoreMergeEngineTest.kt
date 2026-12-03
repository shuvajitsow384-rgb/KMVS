package com.example.util

import com.example.data.firestore.LegacyFirebaseReader
import com.example.data.model.Customer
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreMergeEngineTest {

    @Test
    fun `keep existing deduplicates products by id, barcode, and name+unit while enriching blank fields`() {
        val existingProd1 = Product(
            id = "p_local_1",
            nameEn = "Parle-G Gold",
            nameBn = "",
            category = "Snacks",
            unitType = "piece",
            sellingPrice = 10.0,
            currentStock = 25.0,
            barcode = "8901719110016"
        )
        val existingProd2 = Product(
            id = "p_local_2",
            nameEn = "Mustard Oil",
            category = "Oil & Ghee",
            unitType = "liter",
            sellingPrice = 160.0,
            currentStock = 8.0,
            barcode = ""
        )

        val incoming = FullStoreTransferBundle(
            sourceLabel = "Old Firebase",
            products = listOf(
                // Same ID -> should enrich blank nameBn only
                Product(
                    id = "p_local_1",
                    nameEn = "Parle-G Gold",
                    nameBn = "পার্ল-জি গোল্ড",
                    category = "Snacks",
                    unitType = "piece",
                    sellingPrice = 12.0,
                    currentStock = 99.0,
                    barcode = "8901719110016"
                ),
                // Different ID, same name + unit -> deduplicated to p_local_2, enriches barcode
                Product(
                    id = "p_old_2",
                    nameEn = "  mustard   oil ",
                    category = "Oil & Ghee",
                    unitType = "Liter",
                    sellingPrice = 155.0,
                    barcode = "89000012345"
                ),
                // Different ID, same barcode as existingProd1 -> deduplicated to p_local_1
                Product(
                    id = "p_old_dup_barcode",
                    nameEn = "Parle G Duplicate",
                    unitType = "piece",
                    barcode = "8901719110016"
                ),
                // Brand new product
                Product(
                    id = "p_old_3",
                    nameEn = "Tata Salt",
                    category = "Pantry Essentials",
                    unitType = "kg",
                    sellingPrice = 28.0,
                    currentStock = 40.0
                )
            ),
            productCategories = listOf("Snacks", "Pantry Essentials")
        )

        val plan = StoreMergeEngine.buildMergePlan(
            existing = ExistingStoreSnapshot(
                products = listOf(existingProd1, existingProd2),
                productCategories = listOf("Snacks", "Oil & Ghee")
            ),
            incoming = incoming,
            scope = TransferScopeSelection(),
            policy = MergeConflictPolicy.KEEP_EXISTING
        )

        assertEquals(1, plan.summary.products.added)
        assertEquals(2, plan.summary.products.updated)
        assertEquals(1, plan.summary.products.skipped)

        val updatedP1 = plan.productsToUpsert.first { it.id == "p_local_1" }
        assertEquals(10.0, updatedP1.sellingPrice, 0.001)
        assertEquals(25.0, updatedP1.currentStock, 0.001)
        assertEquals("পার্ল-জি গোল্ড", updatedP1.nameBn)

        val updatedP2 = plan.productsToUpsert.first { it.id == "p_local_2" }
        assertEquals("89000012345", updatedP2.barcode)
        assertEquals(160.0, updatedP2.sellingPrice, 0.001)

        assertTrue(plan.productsToUpsert.any { it.id == "p_old_3" && it.needsSync })
        assertTrue(plan.categoriesChanged)
        assertEquals(listOf("Pantry Essentials"), plan.summary.newCategoriesAdded)
        assertEquals(listOf("Snacks", "Oil & Ghee", "Pantry Essentials"), plan.mergedCategories)
    }

    @Test
    fun `overwrite matches updates matched records while keeping image if incoming is blank`() {
        val existingProd = Product(
            id = "p1",
            nameEn = "Sugar",
            unitType = "kg",
            sellingPrice = 44.0,
            currentStock = 10.0,
            imageUri = "https://cdn.example/sugar.jpg"
        )
        val plan = StoreMergeEngine.buildMergePlan(
            existing = ExistingStoreSnapshot(products = listOf(existingProd)),
            incoming = FullStoreTransferBundle(
                products = listOf(
                    Product(
                        id = "p_old_sugar",
                        nameEn = "sugar",
                        unitType = "kg",
                        sellingPrice = 48.0,
                        currentStock = 30.0,
                        imageUri = ""
                    )
                )
            ),
            policy = MergeConflictPolicy.OVERWRITE_MATCHES
        )

        assertEquals(0, plan.summary.products.added)
        assertEquals(1, plan.summary.products.updated)
        val merged = plan.productsToUpsert.single()
        assertEquals("p1", merged.id)
        assertEquals(48.0, merged.sellingPrice, 0.001)
        assertEquals(30.0, merged.currentStock, 0.001)
        assertEquals("https://cdn.example/sugar.jpg", merged.imageUri)
    }

    @Test
    fun `customer and supplier phone deduplication remaps foreign keys and recalculates khata balances`() {
        val localCust = Customer(
            id = "cust_local",
            name = "Ramesh Das",
            phone = "+91 98765 43210",
            balance = 200.0,
            shareToken = "EXISTINGTOKEN"
        )
        val localSup = Supplier(
            id = "sup_local",
            name = "Metro Wholesale",
            phone = "9123456789",
            balance = 500.0
        )
        val existingLedger = listOf(
            LedgerEntry(
                id = "led_local_1",
                partyType = "CUSTOMER",
                partyId = "cust_local",
                partyName = "Ramesh Das",
                type = "SALE_CREDIT",
                amount = 200.0,
                datetime = 1000L
            ),
            LedgerEntry(
                id = "led_sup_local_1",
                partyType = "SUPPLIER",
                partyId = "sup_local",
                partyName = "Metro Wholesale",
                type = "PURCHASE_CREDIT",
                amount = 500.0,
                datetime = 1000L
            )
        )

        val incoming = FullStoreTransferBundle(
            products = listOf(
                Product(id = "prod_old", nameEn = "Atta", unitType = "kg", sellingPrice = 40.0)
            ),
            productBatches = listOf(
                ProductBatch(id = "b1", productId = "prod_old", batchNumber = "B101", quantity = 10.0)
            ),
            customers = listOf(
                // Matches cust_local by last 10 digits
                Customer(id = "cust_old", name = "Ramesh", phone = "09876543210", balance = 350.0),
                // New customer without shareToken -> auto-generated
                Customer(id = "cust_new", name = "Sita Devi", phone = "9988776655", balance = 150.0, shareToken = "")
            ),
            suppliers = listOf(
                Supplier(id = "sup_old", name = "Metro", phone = "+91-91234-56789", balance = 300.0)
            ),
            purchases = listOf(
                Purchase(id = "pur1", supplierId = "sup_old", supplierName = "Metro", totalAmount = 300.0)
            ),
            purchaseItems = listOf(
                PurchaseItem(id = "pi1", purchaseId = "pur1", productId = "prod_old", productName = "Atta", quantity = 5.0, unitCost = 30.0, subtotal = 150.0)
            ),
            sales = listOf(
                Sale(id = "s1", datetime = 2000L, totalAmount = 400.0, finalAmount = 400.0, customerId = "cust_old", customerName = "Ramesh")
            ),
            saleItems = listOf(
                SaleItem(id = "si1", saleId = "s1", productId = "prod_old", productNameEn = "Atta", quantity = 10.0, unitPrice = 40.0, subtotal = 400.0)
            ),
            saleReturns = listOf(
                SaleReturn(id = "ret1", saleId = "s1", voucherNumber = "R1", datetime = 2500L, customerId = "cust_old", customerName = "Ramesh", totalRefundAmount = 40.0)
            ),
            returnItems = listOf(
                ReturnItem(id = "ri1", returnId = "ret1", productId = "prod_old", productNameEn = "Atta", quantity = 1.0, unitPrice = 40.0, subtotal = 40.0)
            ),
            stockOutEntries = listOf(
                StockOutEntry(id = "so1", productId = "prod_old", productName = "Atta", quantity = 1.0, datetime = 2600L)
            ),
            expenses = listOf(
                Expense(id = "exp1", date = "2026-11-01", category = "Damage", amount = 30.0, productId = "prod_old")
            ),
            ledgerEntries = listOf(
                // Customer credit due +400, payment -50 -> total cust_local = 200 + 400 - 50 = 550
                LedgerEntry(id = "led_old_c1", partyType = "CUSTOMER", partyId = "cust_old", type = "SALE_CREDIT", amount = 400.0, datetime = 2000L),
                LedgerEntry(id = "led_old_c2", partyType = "CUSTOMER", partyId = "cust_old", type = "PAYMENT_RECEIVED", amount = 50.0, datetime = 2100L),
                // New customer due +150
                LedgerEntry(id = "led_new_c1", partyType = "CUSTOMER", partyId = "cust_new", type = "SALE_CREDIT", amount = 150.0, datetime = 2200L),
                // Supplier due +300 -> total sup_local = 500 + 300 = 800
                LedgerEntry(id = "led_old_s1", partyType = "SUPPLIER", partyId = "sup_old", type = "PURCHASE_CREDIT", amount = 300.0, datetime = 2300L)
            )
        )

        val plan = StoreMergeEngine.buildMergePlan(
            existing = ExistingStoreSnapshot(
                customers = listOf(localCust),
                suppliers = listOf(localSup),
                ledgerEntries = existingLedger
            ),
            incoming = incoming,
            scope = TransferScopeSelection(),
            policy = MergeConflictPolicy.KEEP_EXISTING
        )

        // Foreign keys remapped to local IDs
        assertEquals("cust_local", plan.salesToUpsert.single().customerId)
        assertEquals("cust_local", plan.saleReturnsToUpsert.single().customerId)
        assertEquals("sup_local", plan.purchasesToUpsert.single().supplierId)
        assertEquals("prod_old", plan.batchesToUpsert.single().productId)
        assertEquals("prod_old", plan.purchaseItemsToUpsert.single().productId)
        assertEquals("prod_old", plan.saleItemsToUpsert.single().productId)
        assertEquals("prod_old", plan.returnItemsToUpsert.single().productId)
        assertEquals("prod_old", plan.stockOutToUpsert.single().productId)
        assertEquals("prod_old", plan.expensesToUpsert.single().productId)

        // Ledger entries remapped and customer/supplier balances recalculated
        val rameshMerged = plan.customersToUpsert.first { it.id == "cust_local" }
        assertEquals(550.0, rameshMerged.balance, 0.001)
        assertEquals("EXISTINGTOKEN", rameshMerged.shareToken)

        val sitaMerged = plan.customersToUpsert.first { it.id == "cust_new" }
        assertEquals(150.0, sitaMerged.balance, 0.001)
        assertTrue(sitaMerged.shareToken.isNotBlank())

        val supMerged = plan.suppliersToUpsert.single { it.id == "sup_local" }
        assertEquals(800.0, supMerged.balance, 0.001)
    }

    @Test
    fun `backup exporter V2 JSON round-trip preserves all 15 collections and supports V1 fallback`() {
        val bundle = FullStoreTransferBundle(
            sourceLabel = "Old Shop",
            formatVersion = 2,
            products = listOf(Product(id = "p1", nameEn = "Rice", category = "Staples", sellingPrice = 60.0)),
            productBatches = listOf(ProductBatch(id = "b1", productId = "p1", batchNumber = "LOT-1", quantity = 15.0)),
            customers = listOf(Customer(id = "c1", name = "Amit", phone = "9876500001", balance = 120.0, shareToken = "TOK1")),
            ledgerEntries = listOf(LedgerEntry(id = "l1", partyType = "CUSTOMER", partyId = "c1", type = "DEBIT", amount = 120.0, datetime = 5000L)),
            suppliers = listOf(Supplier(id = "s1", name = "Agro", phone = "9876500002", balance = 300.0)),
            purchases = listOf(Purchase(id = "pu1", datetime = 4000L, supplierId = "s1", totalAmount = 300.0)),
            purchaseItems = listOf(PurchaseItem(id = "pui1", purchaseId = "pu1", productId = "p1", productName = "Rice", quantity = 6.0, unitCost = 50.0, subtotal = 300.0)),
            sales = listOf(Sale(id = "sa1", datetime = 6000L, totalAmount = 120.0, finalAmount = 120.0, customerId = "c1")),
            saleItems = listOf(SaleItem(id = "sai1", saleId = "sa1", productId = "p1", productNameEn = "Rice", quantity = 2.0, unitPrice = 60.0, subtotal = 120.0)),
            saleReturns = listOf(SaleReturn(id = "sr1", saleId = "sa1", voucherNumber = "V1", datetime = 7000L, customerId = "c1", totalRefundAmount = 60.0)),
            returnItems = listOf(ReturnItem(id = "ri1", returnId = "sr1", productId = "p1", productNameEn = "Rice", quantity = 1.0, unitPrice = 60.0, subtotal = 60.0)),
            stockOutEntries = listOf(StockOutEntry(id = "so1", productId = "p1", productName = "Rice", quantity = 0.5, datetime = 8000L)),
            expenses = listOf(Expense(id = "e1", date = "2026-11-20", category = "Rent", amount = 1500.0)),
            productCategories = listOf("Staples", "Bakery")
        )

        val json = BackupExporter.buildFullBackupV2Json("Old Shop", bundle)
        val parsed = BackupExporter.parseFullTransferJson(json).getOrThrow()

        assertEquals(2, parsed.formatVersion)
        assertEquals(1, parsed.products.size)
        assertEquals(1, parsed.productBatches.size)
        assertEquals(1, parsed.customers.size)
        assertEquals("TOK1", parsed.customers.single().shareToken)
        assertEquals(1, parsed.ledgerEntries.size)
        assertEquals(1, parsed.suppliers.size)
        assertEquals(1, parsed.purchases.size)
        assertEquals(1, parsed.purchaseItems.size)
        assertEquals(1, parsed.sales.size)
        assertEquals(1, parsed.saleItems.size)
        assertEquals(1, parsed.saleReturns.size)
        assertEquals(1, parsed.returnItems.size)
        assertEquals(1, parsed.stockOutEntries.size)
        assertEquals(1, parsed.expenses.size)
        assertEquals(listOf("Staples", "Bakery"), parsed.productCategories)

        // Legacy v1 compatibility via parseBackupJson
        val v1Compat = BackupExporter.parseBackupJson(json).getOrThrow()
        assertEquals(1, v1Compat.products.size)
        assertEquals(1, v1Compat.customers.size)
    }

    @Test
    fun `parseFullTransferJson extracts embedded sale items using qty and price aliases`() {
        val legacyJson = """
            {
              "formatVersion": 1,
              "storeName": "Legacy Shop",
              "sales": [
                {
                  "id": "sale_legacy_1",
                  "datetime": 1700000000000,
                  "finalAmount": 250.0,
                  "items": [
                    { "productId": "p_x", "name": "Biscuit", "qty": 5, "price": 50.0 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val bundle = BackupExporter.parseFullTransferJson(legacyJson).getOrThrow()
        assertEquals(1, bundle.sales.size)
        assertEquals(1, bundle.saleItems.size)
        val item = bundle.saleItems.single()
        assertEquals("sale_legacy_1", item.saleId)
        assertEquals("Biscuit", item.productNameEn)
        assertEquals(5.0, item.quantity, 0.001)
        assertEquals(50.0, item.unitPrice, 0.001)
        assertEquals(250.0, item.subtotal, 0.001)
    }

    @Test
    fun `legacy firebase google-services json parser extracts project, api key, app id and web client id`() {
        val sampleGoogleServices = """
            {
              "project_info": {
                "project_number": "1234567890",
                "project_id": "amar-dukan-old-prod"
              },
              "client": [
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:1234567890:android:abcdef123456"
                  },
                  "oauth_client": [
                    {
                      "client_id": "1234567890-android.apps.googleusercontent.com",
                      "client_type": 1
                    },
                    {
                      "client_id": "1234567890-webclient.apps.googleusercontent.com",
                      "client_type": 3
                    }
                  ],
                  "api_key": [
                    {
                      "current_key": "AIzaSyExampleKeyFromOldProject"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = LegacyFirebaseReader.parseGoogleServicesJson(sampleGoogleServices).getOrThrow()
        assertEquals("amar-dukan-old-prod", parsed.projectId)
        assertEquals("AIzaSyExampleKeyFromOldProject", parsed.apiKey)
        assertEquals("1:1234567890:android:abcdef123456", parsed.applicationId)
        assertEquals("1234567890-webclient.apps.googleusercontent.com", parsed.webClientId)
        assertTrue(parsed.isValidForConnect)

        val invalid = LegacyFirebaseReader.parseGoogleServicesJson("""{"project_info": {}}""")
        assertFalse(invalid.isSuccess)
    }
}
