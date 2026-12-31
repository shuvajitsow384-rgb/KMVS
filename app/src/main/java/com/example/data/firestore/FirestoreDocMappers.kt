package com.example.data.firestore

import com.example.data.model.CashBalancesEntity
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.LoyaltyTransaction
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
import com.example.util.BillPhotoHelper
import com.example.util.StockTransferEngine
import com.example.util.StockTransferItemLine
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Shared Firestore DocumentSnapshot and REST Map -> Room entity mappers supporting both
 * canonical and legacy Amar Dukan field names/types.
 */
internal object FirestoreDocMappers {

    fun docToProduct(doc: DocumentSnapshot): Product? =
        doc.data?.let { mapToProduct(doc.id, it) }

    fun mapToProduct(rawId: String, data: Map<String, Any?>): Product? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        val nestedNameMap = data["name"] as? Map<*, *>
        val resolvedNameEn = firstNonBlankString(
            data["nameEn"],
            data["productNameEn"],
            data["productName"],
            data["title"],
            data["itemName"],
            data["name_en"],
            data["product_name"],
            data["englishName"],
            data["item_name"],
            nestedNameMap?.get("en"),
            nestedNameMap?.get("nameEn"),
            (data["name"] as? String)
        )
        val resolvedNameBn = firstNonBlankString(
            data["nameBn"],
            data["productNameBn"],
            data["name_bn"],
            data["bengaliName"],
            nestedNameMap?.get("bn"),
            nestedNameMap?.get("nameBn")
        )
        val resolvedUnit = firstNonBlankString(
            data["unitType"],
            data["unit"],
            data["uom"],
            data["baseUnit"]
        ).ifBlank { "piece" }

        val resolvedMrp = firstDouble(data, "mrp", "productMrp", "boxMrp") ?: 0.0
        val explicitSelling = firstDouble(
            data,
            "sellingPrice", "selling_price", "salePrice", "sale_price",
            "sellPrice", "sell_price", "price", "unitPrice", "unit_price",
            "retailPrice", "rate", "sp"
        ) ?: 0.0
        val resolvedSelling = if (explicitSelling > 0.0) explicitSelling else resolvedMrp

        val resolvedCost = firstDouble(
            data,
            "costPrice", "cost_price", "cost", "purchasePrice", "purchase_price",
            "buyPrice", "buy_price", "buyingPrice", "unitCost", "landingCost", "cp"
        ) ?: 0.0

        val resolvedStock = firstDouble(
            data,
            "currentStock", "current_stock", "stock", "stockQty", "stockQuantity",
            "quantity", "qty", "availableStock", "totalStock", "inStock", "openingStock"
        ) ?: 0.0

        return Product(
            id = id,
            nameEn = resolvedNameEn,
            nameBn = resolvedNameBn,
            category = firstNonBlankString(data["category"], data["cat"], data["group"]),
            unitType = resolvedUnit,
            costPrice = resolvedCost,
            sellingPrice = resolvedSelling,
            currentStock = resolvedStock,
            lowStockThreshold = firstDouble(data, "lowStockThreshold", "minStock", "reorderLevel") ?: 5.0,
            barcode = firstNonBlankString(data["barcode"], data["sku"], data["code"]),
            secondaryUnitType = firstNonBlankString(data["secondaryUnitType"], data["boxUnit"], data["packUnit"]),
            secondaryUnitRatio = firstDouble(data, "secondaryUnitRatio", "boxRatio", "packSize") ?: 0.0,
            imageUri = listOf("imageUri", "imageUrl", "photoUri", "photoUrl", "image", "thumbnailUrl")
                .firstNotNullOfOrNull { key ->
                    data[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                } ?: "",
            expiryDate = firstNonBlankString(data["expiryDate"], data["expiry"], data["expDate"]),
            wholesalePrice = firstDouble(data, "wholesalePrice", "wholesale_price") ?: 0.0,
            wholesaleMinQty = firstDouble(data, "wholesaleMinQty", "wholesale_min_qty") ?: 0.0,
            piecesPerBox = asInt(data["piecesPerBox"]) ?: 0,
            boxPrice = firstDouble(data, "boxPrice", "box_price") ?: 0.0,
            boxMrp = firstDouble(data, "boxMrp", "box_mrp") ?: 0.0,
            mrp = resolvedMrp,
            barcodeVariantsJson = data["barcodeVariantsJson"]?.toString()?.ifBlank { "[]" } ?: "[]",
            isOnlineVisible = asBoolean(data["isOnlineVisible"]) ?: asBoolean(data["visible"]) ?: true,
            onlineMinOrderQty = asDouble(data["onlineMinOrderQty"]) ?: 1.0,
            onlineMaxOrderQty = asDouble(data["onlineMaxOrderQty"]) ?: 50.0,
            bulkUnitType = data["bulkUnitType"]?.toString() ?: "",
            bulkQuantity = asDouble(data["bulkQuantity"]) ?: 0.0,
            bulkPrice = asDouble(data["bulkPrice"]) ?: 0.0,
            lowStockDismissed = asBoolean(data["lowStockDismissed"]) ?: false,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = true
        )
    }

    fun mapToPublicCatalogProduct(rawId: String, data: Map<String, Any?>): Product? {
        val base = mapToProduct(rawId, data) ?: return null
        val isEmptyCatalog = base.nameEn.isBlank() &&
            base.nameBn.isBlank() &&
            base.sellingPrice <= 0.0 &&
            base.imageUri.isBlank()
        return if (isEmptyCatalog) null else base
    }

    fun extractSampleProductFieldKeys(docs: List<Pair<String, Map<String, Any?>>>): List<String> {
        if (docs.isEmpty()) return emptyList()
        return docs.take(5)
            .flatMap { (_, fields) -> fields.keys }
            .distinct()
            .sorted()
    }

    fun docToBatch(doc: DocumentSnapshot): ProductBatch? =
        doc.data?.let { mapToBatch(doc.id, it) }

    fun mapToBatch(rawId: String, data: Map<String, Any?>): ProductBatch? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return ProductBatch(
            id = id,
            productId = firstNonBlankString(data["productId"], data["product_id"]),
            batchNumber = firstNonBlankString(data["batchNumber"], data["batchNo"], data["batch_number"]),
            expiryDate = firstNonBlankString(data["expiryDate"], data["expiry"], data["expDate"]),
            costPrice = firstDouble(data, "costPrice", "cost_price", "cost", "purchasePrice", "buyPrice") ?: 0.0,
            sellingPrice = firstDouble(data, "sellingPrice", "selling_price", "salePrice", "price", "mrp") ?: 0.0,
            quantity = firstDouble(data, "quantity", "qty", "stock", "availableQty", "currentStock") ?: 0.0,
            mfgDate = firstNonBlankString(data["mfgDate"], data["mfg_date"]),
            needsSync = true
        )
    }

    fun docToCustomer(doc: DocumentSnapshot): Customer? =
        doc.data?.let { mapToCustomer(doc.id, it) }

    fun mapToCustomer(rawId: String, data: Map<String, Any?>): Customer? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return Customer(
            id = id,
            name = data["name"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["customerName"]?.toString()
                ?: "",
            phone = data["phone"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["mobile"]?.toString()
                ?: "",
            balance = asDouble(data["balance"]) ?: asDouble(data["dueBalance"]) ?: 0.0,
            photoUri = data["photoUri"]?.toString() ?: "",
            creditLimit = asDouble(data["creditLimit"]) ?: 5000.0,
            shareToken = data["shareToken"]?.toString() ?: "",
            interestExempt = asBoolean(data["interestExempt"]) ?: false,
            customInterestRate = asDouble(data["customInterestRate"]) ?: 0.0,
            customGracePeriodDays = asInt(data["customGracePeriodDays"]) ?: 0,
            loyaltyPoints = asDouble(data["loyaltyPoints"]) ?: 0.0,
            lifetimeLoyaltyPoints = asDouble(data["lifetimeLoyaltyPoints"]) ?: 0.0,
            lastPurchaseAt = extractTimestampMillis(data["lastPurchaseAt"]) ?: 0L,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = true
        )
    }

    fun docToSupplier(doc: DocumentSnapshot): Supplier? =
        doc.data?.let { mapToSupplier(doc.id, it) }

    fun mapToSupplier(rawId: String, data: Map<String, Any?>): Supplier? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return Supplier(
            id = id,
            name = data["name"]?.toString() ?: "",
            phone = data["phone"]?.toString() ?: "",
            balance = asDouble(data["balance"]) ?: 0.0,
            address = data["address"]?.toString() ?: "",
            gstin = data["gstin"]?.toString() ?: "",
            notes = data["notes"]?.toString() ?: "",
            photoUri = data["photoUri"]?.toString() ?: "",
            needsSync = true
        )
    }

    fun docToPurchase(doc: DocumentSnapshot): Purchase? =
        doc.data?.let { mapToPurchase(doc.id, it) }

    fun mapToPurchase(rawId: String, data: Map<String, Any?>): Purchase? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        val rawPhotosList = (data["billPhotos"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?: emptyList()
        val billPhotosJson = if (rawPhotosList.isNotEmpty()) {
            BillPhotoHelper.encodePhotosToJson(rawPhotosList)
        } else {
            data["billPhotosJson"]?.toString()?.trim().orEmpty()
        }

        return Purchase(
            id = id,
            datetime = extractTimestampMillis(data["datetime"])
                ?: extractTimestampMillis(data["timestamp"])
                ?: System.currentTimeMillis(),
            supplierId = data["supplierId"]?.toString() ?: "",
            supplierName = data["supplierName"]?.toString() ?: "",
            totalAmount = asDouble(data["totalAmount"]) ?: 0.0,
            amountPaid = asDouble(data["amountPaid"]) ?: 0.0,
            paidVia = data["paidVia"]?.toString() ?: "CASH",
            dueAmount = asDouble(data["dueAmount"]) ?: 0.0,
            previousBalance = asDouble(data["previousBalance"]) ?: 0.0,
            paymentMode = data["paymentMode"]?.toString() ?: "CASH",
            notes = data["notes"]?.toString() ?: "",
            billPhotosJson = billPhotosJson,
            cashPocket = data["cashPocket"]?.toString()?.trim().orEmpty(),
            needsSync = true
        )
    }

    fun docToPurchaseItem(doc: DocumentSnapshot): PurchaseItem? =
        doc.data?.let { mapToPurchaseItem(doc.id, it) }

    fun extractEmbeddedPurchaseItems(doc: DocumentSnapshot, purchaseId: String): List<PurchaseItem> =
        extractEmbeddedPurchaseItemsFromMap(doc.data, purchaseId)

    fun extractEmbeddedPurchaseItemsFromMap(data: Map<String, Any?>?, purchaseId: String): List<PurchaseItem> {
        val rawItems = (data?.get("items") as? List<*>)
            ?: (data?.get("purchaseItems") as? List<*>)
            ?: return emptyList()
        return rawItems.mapIndexedNotNull { idx, raw ->
            val rawMap = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            val typedMap = rawMap.entries.associate { (k, v) -> k.toString() to v }
            mapToPurchaseItem(
                fallbackId = "${purchaseId}_pi_$idx",
                fallbackPurchaseId = purchaseId,
                data = typedMap
            )
        }
    }

    fun mapToPurchaseItem(rawId: String, data: Map<String, Any?>): PurchaseItem? =
        mapToPurchaseItem(
            fallbackId = rawId,
            fallbackPurchaseId = data["purchaseId"]?.toString() ?: "",
            data = data
        )

    fun mapToPurchaseItem(
        fallbackId: String,
        fallbackPurchaseId: String,
        data: Map<String, Any?>
    ): PurchaseItem? {
        val id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: fallbackId.trim()
        if (id.isBlank()) return null
        val resolvedPurchaseId = (data["purchaseId"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: fallbackPurchaseId.trim()
        val qty = asDouble(data["quantity"]) ?: asDouble(data["qty"]) ?: 0.0
        val unitCost = asDouble(data["unitCost"]) ?: asDouble(data["costPrice"]) ?: asDouble(data["rate"]) ?: 0.0
        val rawSubtotal = asDouble(data["subtotal"])
        val subtotal = when {
            rawSubtotal != null -> rawSubtotal
            qty > 0.0 && unitCost > 0.0 -> com.example.util.PurchaseBillHelper.computeLineSubtotal(qty, unitCost)
            else -> 0.0
        }

        return PurchaseItem(
            id = id,
            purchaseId = resolvedPurchaseId,
            productId = data["productId"]?.toString() ?: "",
            productName = data["productName"]?.toString()
                ?: data["nameEn"]?.toString()
                ?: data["name"]?.toString()
                ?: "",
            quantity = qty,
            unitCost = unitCost,
            subtotal = subtotal,
            batchNumber = data["batchNumber"]?.toString() ?: "",
            expiryDate = data["expiryDate"]?.toString() ?: ""
        )
    }

    fun docToSale(doc: DocumentSnapshot): Sale? =
        doc.data?.let { mapToSale(doc.id, it) }

    fun mapToSale(rawId: String, data: Map<String, Any?>): Sale? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return Sale(
            id = id,
            datetime = extractTimestampMillis(data["datetime"])
                ?: extractTimestampMillis(data["timestamp"])
                ?: System.currentTimeMillis(),
            totalAmount = asDouble(data["totalAmount"]) ?: 0.0,
            discount = asDouble(data["discount"]) ?: 0.0,
            discountType = data["discountType"]?.toString() ?: "",
            discountValue = asDouble(data["discountValue"]) ?: 0.0,
            finalAmount = asDouble(data["finalAmount"])
                ?: asDouble(data["totalAmount"])
                ?: 0.0,
            paymentMode = data["paymentMode"]?.toString()?.ifBlank { "CASH" } ?: "CASH",
            customerId = data["customerId"]?.toString() ?: "",
            customerName = data["customerName"]?.toString() ?: "",
            isHeld = asBoolean(data["isHeld"]) ?: false,
            notes = data["notes"]?.toString() ?: "",
            receivedAmount = asDouble(data["receivedAmount"]) ?: 0.0,
            dueAmount = asDouble(data["dueAmount"]) ?: 0.0,
            previousBalance = asDouble(data["previousBalance"]) ?: 0.0,
            khataDeposit = asDouble(data["khataDeposit"]) ?: 0.0,
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            dueDate = data["dueDate"]?.toString() ?: "",
            roundOffPaise = (data["roundOffPaise"] as? Number)?.toLong() ?: 0L,
            discountReason = data["discountReason"]?.toString() ?: "",
            discountApprovedBy = data["discountApprovedBy"]?.toString()
                ?: data["approvedBy"]?.toString()
                ?: "",
            utrLast4 = data["utrLast4"]?.toString() ?: "",
            deliveryChargePaise = (data["deliveryChargePaise"] as? Number)?.toLong() ?: 0L,
            deliveryChargeWaiveReason = data["deliveryChargeWaiveReason"]?.toString() ?: "",
            discountPaise = (data["discountPaise"] as? Number)?.toLong()
                ?: com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(asDouble(data["discount"]) ?: 0.0),
            discountPercent = asDouble(data["discountPercent"]) ?: 0.0,
            approvedBy = data["approvedBy"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["discountApprovedBy"]?.toString()?.takeIf { it.isNotBlank() },
            publicBillToken = data["publicBillToken"]?.toString() ?: "",
            billLinkSharedAtMs = (data["billLinkSharedAtMs"] as? Number)?.toLong() ?: 0L,
            heldByDeviceId = data["heldByDeviceId"]?.toString() ?: "",
            heldByDeviceName = data["heldByDeviceName"]?.toString() ?: "",
            createdByDeviceId = data["createdByDeviceId"]?.toString() ?: "",
            createdByDeviceName = data["createdByDeviceName"]?.toString() ?: "",
            duplicateDismissed = asBoolean(data["duplicateDismissed"]) ?: false,
            loyaltyPointsEarned = asDouble(data["loyaltyPointsEarned"]) ?: 0.0,
            loyaltyPointsRedeemed = asDouble(data["loyaltyPointsRedeemed"]) ?: 0.0,
            loyaltyDiscountAmount = asDouble(data["loyaltyDiscountAmount"]) ?: 0.0,
            appliedCouponCode = data["appliedCouponCode"]?.toString() ?: "",
            couponDiscountAmount = asDouble(data["couponDiscountAmount"]) ?: 0.0,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = true
        )
    }

    fun docToHeldBillWithItems(doc: DocumentSnapshot): Pair<Sale, List<SaleItem>>? =
        doc.data?.let { mapToHeldBillWithItems(doc.id, it) }

    fun mapToHeldBillWithItems(rawId: String, data: Map<String, Any?>): Pair<Sale, List<SaleItem>>? {
        val id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: rawId.trim()
        if (id.isBlank()) return null

        val sale = Sale(
            id = id,
            datetime = extractTimestampMillis(data["datetime"])
                ?: extractTimestampMillis(data["timestamp"])
                ?: System.currentTimeMillis(),
            totalAmount = asDouble(data["totalAmount"]) ?: 0.0,
            discount = asDouble(data["discount"]) ?: 0.0,
            discountType = data["discountType"]?.toString() ?: "",
            discountValue = asDouble(data["discountValue"]) ?: 0.0,
            finalAmount = asDouble(data["finalAmount"])
                ?: asDouble(data["totalAmount"])
                ?: 0.0,
            paymentMode = "HOLD",
            customerId = data["customerId"]?.toString() ?: "",
            customerName = data["customerName"]?.toString() ?: "",
            isHeld = true,
            notes = data["notes"]?.toString() ?: "",
            receivedAmount = 0.0,
            dueAmount = 0.0,
            previousBalance = asDouble(data["previousBalance"]) ?: 0.0,
            khataDeposit = 0.0,
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            dueDate = "",
            roundOffPaise = (data["roundOffPaise"] as? Number)?.toLong() ?: 0L,
            discountPaise = (data["discountPaise"] as? Number)?.toLong()
                ?: com.example.util.CompleteOrderCheckoutLogic.rupeesToPaise(asDouble(data["discount"]) ?: 0.0),
            discountPercent = asDouble(data["discountPercent"]) ?: 0.0,
            heldByDeviceId = data["heldByDeviceId"]?.toString() ?: "",
            heldByDeviceName = data["heldByDeviceName"]?.toString() ?: "",
            needsSync = false
        )
        val items = extractEmbeddedSaleItemsFromMap(data, id)
        return sale to items
    }

    fun docToSaleItem(doc: DocumentSnapshot): SaleItem? {
        val data = doc.data ?: return null
        return mapToSaleItem(
            fallbackId = doc.id,
            fallbackSaleId = data["saleId"]?.toString() ?: "",
            data = data
        )
    }

    fun extractEmbeddedSaleItems(doc: DocumentSnapshot, saleId: String): List<SaleItem> =
        extractEmbeddedSaleItemsFromMap(doc.data, saleId)

    fun extractEmbeddedSaleItemsFromMap(data: Map<String, Any?>?, saleId: String): List<SaleItem> {
        val rawItems = (data?.get("items") as? List<*>)
            ?: (data?.get("saleItems") as? List<*>)
            ?: return emptyList()
        return rawItems.mapIndexedNotNull { idx, raw ->
            val rawMap = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            val typedMap = rawMap.entries.associate { (k, v) -> k.toString() to v }
            mapToSaleItem(
                fallbackId = "${saleId}_item_$idx",
                fallbackSaleId = saleId,
                data = typedMap
            )
        }
    }

    fun mapToSaleItem(
        fallbackId: String,
        fallbackSaleId: String,
        data: Map<String, Any?>
    ): SaleItem? {
        val saleId = (data["saleId"]?.toString()?.takeIf { it.isNotBlank() }) ?: fallbackSaleId
        if (saleId.isBlank()) return null

        val qty = asDouble(data["quantity"]) ?: asDouble(data["qty"]) ?: 1.0
        val unitPrice = asDouble(data["unitPrice"]) ?: asDouble(data["price"]) ?: 0.0
        val costPrice = asDouble(data["costPrice"]) ?: 0.0
        val rawSubtotal = asDouble(data["subtotal"]) ?: 0.0
        val rawTotalCost = asDouble(data["totalCost"]) ?: 0.0

        return SaleItem(
            id = (data["id"]?.toString()?.takeIf { it.isNotBlank() }) ?: fallbackId,
            saleId = saleId,
            productId = data["productId"]?.toString() ?: "",
            productNameEn = data["productNameEn"]?.toString()
                ?: data["nameEn"]?.toString()
                ?: data["name"]?.toString()
                ?: "",
            productNameBn = data["productNameBn"]?.toString()
                ?: data["nameBn"]?.toString()
                ?: "",
            unitType = data["unitType"]?.toString()?.takeIf { it.isNotBlank() }
                ?: data["unit"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "piece",
            quantity = qty,
            unitPrice = unitPrice,
            costPrice = costPrice,
            subtotal = if (rawSubtotal > 0.0) rawSubtotal else unitPrice * qty,
            totalCost = if (rawTotalCost > 0.0) rawTotalCost else costPrice * qty,
            mrp = asDouble(data["mrp"]) ?: 0.0,
            variantBarcode = data["variantBarcode"]?.toString() ?: "",
            billDiscountShare = asDouble(data["billDiscountShare"]) ?: 0.0
        )
    }

    fun docToSaleReturn(doc: DocumentSnapshot): SaleReturn? =
        doc.data?.let { mapToSaleReturn(doc.id, it) }

    fun mapToSaleReturn(rawId: String, data: Map<String, Any?>): SaleReturn? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return SaleReturn(
            id = (data["id"] as? String)?.ifBlank { id } ?: id,
            saleId = data["saleId"] as? String ?: "",
            voucherNumber = (data["voucherNumber"] as? String)?.ifBlank { id } ?: id,
            datetime = extractTimestampMillis(data["datetime"])
                ?: extractTimestampMillis(data["timestamp"])
                ?: System.currentTimeMillis(),
            customerId = data["customerId"] as? String ?: "",
            customerName = data["customerName"] as? String ?: "Walk-in Customer",
            totalRefundAmount = asDouble(data["totalRefundAmount"]) ?: 0.0,
            returnedAmount = asDouble(data["returnedAmount"]) ?: 0.0,
            exchangeAmount = asDouble(data["exchangeAmount"]) ?: 0.0,
            paymentMode = data["paymentMode"] as? String ?: "CASH",
            type = data["type"] as? String ?: "RETURN",
            note = data["note"] as? String ?: "",
            staffId = data["staffId"] as? String ?: "",
            staffName = data["staffName"] as? String ?: "",
            needsSync = true
        )
    }

    fun docToReturnItem(doc: DocumentSnapshot): ReturnItem? {
        val data = doc.data ?: return null
        return mapToReturnItem(
            fallbackId = doc.id,
            fallbackReturnId = data["returnId"]?.toString() ?: "",
            data = data
        )
    }

    fun extractEmbeddedReturnItems(doc: DocumentSnapshot, returnId: String): List<ReturnItem> =
        extractEmbeddedReturnItemsFromMap(doc.data, returnId)

    fun extractEmbeddedReturnItemsFromMap(data: Map<String, Any?>?, returnId: String): List<ReturnItem> {
        val rawItems = (data?.get("items") as? List<*>)
            ?: (data?.get("returnItems") as? List<*>)
            ?: return emptyList()
        return rawItems.mapIndexedNotNull { idx, raw ->
            val rawMap = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            val typedMap = rawMap.entries.associate { (k, v) -> k.toString() to v }
            mapToReturnItem(
                fallbackId = "${returnId}_ri_$idx",
                fallbackReturnId = returnId,
                data = typedMap
            )
        }
    }

    fun mapToReturnItem(rawId: String, data: Map<String, Any?>): ReturnItem? =
        mapToReturnItem(
            fallbackId = rawId,
            fallbackReturnId = data["returnId"]?.toString() ?: "",
            data = data
        )

    fun mapToReturnItem(
        fallbackId: String,
        fallbackReturnId: String,
        data: Map<String, Any?>
    ): ReturnItem? {
        val id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: fallbackId.trim()
        if (id.isBlank()) return null
        val resolvedReturnId = (data["returnId"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: fallbackReturnId.trim()
        val qty = asDouble(data["quantity"]) ?: asDouble(data["qty"]) ?: 0.0
        val unitPrice = asDouble(data["unitPrice"]) ?: asDouble(data["price"]) ?: 0.0
        val rawSubtotal = asDouble(data["subtotal"]) ?: 0.0

        return ReturnItem(
            id = id,
            returnId = resolvedReturnId,
            productId = data["productId"]?.toString() ?: "",
            productNameEn = data["productNameEn"]?.toString() ?: data["nameEn"]?.toString() ?: "",
            productNameBn = data["productNameBn"]?.toString() ?: data["nameBn"]?.toString() ?: "",
            unitType = data["unitType"]?.toString()?.takeIf { it.isNotBlank() } ?: "piece",
            quantity = qty,
            unitPrice = unitPrice,
            subtotal = if (rawSubtotal > 0.0 || qty <= 0.0) rawSubtotal else unitPrice * qty,
            action = data["action"]?.toString()?.ifBlank { "refund" } ?: "refund"
        )
    }

    fun docToStockOut(doc: DocumentSnapshot): StockOutEntry? =
        doc.data?.let { mapToStockOut(doc.id, it) }

    fun mapToStockOut(rawId: String, data: Map<String, Any?>): StockOutEntry? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        val qty = asDouble(data["quantity"]) ?: asDouble(data["qty"]) ?: 0.0
        val costPrice = asDouble(data["costPrice"]) ?: 0.0
        val costValue = asDouble(data["costValue"]) ?: (costPrice * qty)
        val dt = extractTimestampMillis(data["datetime"])
            ?: extractTimestampMillis(data["timestamp"])
            ?: System.currentTimeMillis()
        return StockOutEntry(
            id = id,
            productId = data["productId"]?.toString() ?: "",
            productName = data["productName"]?.toString() ?: "",
            quantity = qty,
            unitType = data["unitType"]?.toString() ?: "",
            reason = data["reason"]?.toString() ?: "Damaged",
            datetime = dt,
            note = data["note"]?.toString() ?: data["notes"]?.toString() ?: "",
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            costPrice = costPrice,
            costValue = costValue,
            countAsExpense = asBoolean(data["countAsExpense"]) ?: true,
            linkedExpenseId = data["linkedExpenseId"]?.toString() ?: "",
            needsSync = true
        )
    }

    fun docToExpense(doc: DocumentSnapshot): Expense? =
        doc.data?.let { mapToExpense(doc.id, it) }

    fun mapToExpense(rawId: String, data: Map<String, Any?>): Expense? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        val photo = data["billPhotoUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["receiptUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["photoUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["imageUri"]?.toString()?.takeIf { it.isNotBlank() }
            ?: ""

        return Expense(
            id = id,
            date = data["date"]?.toString() ?: "",
            category = data["category"]?.toString() ?: "",
            amount = asDouble(data["amount"]) ?: 0.0,
            note = data["note"]?.toString() ?: "",
            isRecurring = asBoolean(data["isRecurring"]) ?: false,
            billPhotoUri = photo,
            stockMovementId = data["stockMovementId"]?.toString() ?: "",
            subReason = data["subReason"]?.toString() ?: "",
            productId = data["productId"]?.toString() ?: "",
            productName = data["productName"]?.toString() ?: "",
            quantity = asDouble(data["quantity"]) ?: asDouble(data["qty"]) ?: 0.0,
            unitType = data["unitType"]?.toString() ?: "",
            stockOutNotes = data["stockOutNotes"]?.toString() ?: "",
            paymentMode = data["paymentMode"]?.toString()?.trim()?.ifBlank { "CASH" } ?: "CASH",
            needsSync = true
        )
    }

    fun docToLedgerEntry(doc: DocumentSnapshot): LedgerEntry? =
        doc.data?.let { mapToLedgerEntry(doc.id, it) }

    fun mapToLedgerEntry(rawId: String, data: Map<String, Any?>): LedgerEntry? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return LedgerEntry(
            id = id,
            partyType = data["partyType"]?.toString()?.ifBlank { "CUSTOMER" } ?: "CUSTOMER",
            partyId = data["partyId"]?.toString() ?: "",
            partyName = data["partyName"]?.toString() ?: "",
            type = data["type"]?.toString()?.ifBlank { "DEBIT" } ?: "DEBIT",
            amount = asDouble(data["amount"]) ?: 0.0,
            datetime = extractTimestampMillis(data["datetime"])
                ?: extractTimestampMillis(data["timestamp"])
                ?: System.currentTimeMillis(),
            note = data["note"]?.toString() ?: "",
            referenceId = data["referenceId"]?.toString() ?: "",
            dueDate = data["dueDate"]?.toString() ?: "",
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = true,
            cashSource = data["cashSource"]?.toString()?.trim()?.uppercase(Locale.ROOT).orEmpty(),
            proofPhotoUri = data["proofPhotoUri"]?.toString().orEmpty()
        )
    }

    fun docToCashRegisterClosing(doc: DocumentSnapshot): CashRegisterClosing? =
        doc.data?.let { mapToCashRegisterClosing(doc.id, it) }

    fun mapToCashRegisterClosing(rawId: String, data: Map<String, Any?>): CashRegisterClosing? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: now
        return CashRegisterClosing(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            shiftDate = data["shiftDate"]?.toString() ?: "",
            openedAt = extractTimestampMillis(data["openedAt"]) ?: 0L,
            closedAt = extractTimestampMillis(data["closedAt"]) ?: now,
            openingFloat = asDouble(data["openingFloat"]) ?: 0.0,
            expectedCash = asDouble(data["expectedCash"]) ?: 0.0,
            countedCash = asDouble(data["countedCash"]) ?: 0.0,
            variance = asDouble(data["variance"]) ?: 0.0,
            cashSalesTotal = asDouble(data["cashSalesTotal"]) ?: 0.0,
            upiSalesTotal = asDouble(data["upiSalesTotal"]) ?: 0.0,
            creditSalesTotal = asDouble(data["creditSalesTotal"]) ?: 0.0,
            khataCashCollected = asDouble(data["khataCashCollected"]) ?: 0.0,
            cashRefundsTotal = asDouble(data["cashRefundsTotal"]) ?: 0.0,
            cashExpensesTotal = asDouble(data["cashExpensesTotal"]) ?: 0.0,
            cashPurchasesTotal = asDouble(data["cashPurchasesTotal"]) ?: 0.0,
            cashPayrollTotal = asDouble(data["cashPayrollTotal"]) ?: 0.0,
            cashAddedTotal = asDouble(data["cashAddedTotal"]) ?: 0.0,
            cashDroppedTotal = asDouble(data["cashDroppedTotal"]) ?: 0.0,
            retainedFloatForNextDay = asDouble(data["retainedFloatForNextDay"]) ?: 0.0,
            handedOverAmount = asDouble(data["handedOverAmount"]) ?: 0.0,
            customerAdvanceCashTotal = asDouble(data["customerAdvanceCashTotal"]) ?: 0.0,
            supplierRefundCashTotal = asDouble(data["supplierRefundCashTotal"]) ?: 0.0,
            udharGivenTotal = asDouble(data["udharGivenTotal"]) ?: 0.0,
            advanceReturnedTotal = asDouble(data["advanceReturnedTotal"]) ?: 0.0,
            personalWithdrawalTotal = asDouble(data["personalWithdrawalTotal"]) ?: 0.0,
            bankDepositTotal = asDouble(data["bankDepositTotal"]) ?: 0.0,
            upiExpensesTotal = asDouble(data["upiExpensesTotal"]) ?: 0.0,
            upiPurchasesTotal = asDouble(data["upiPurchasesTotal"]) ?: 0.0,
            denominationsJson = data["denominationsJson"]?.toString() ?: "{}",
            closedByStaffId = data["closedByStaffId"]?.toString() ?: "",
            closedByStaffName = data["closedByStaffName"]?.toString() ?: "",
            deviceId = data["deviceId"]?.toString() ?: "",
            deviceName = data["deviceName"]?.toString() ?: "",
            notes = data["notes"]?.toString() ?: "",
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false,
            shiftId = data["shiftId"]?.toString() ?: "",
            movedToReserveAmount = asDouble(data["movedToReserveAmount"]) ?: 0.0,
            varianceReason = data["varianceReason"]?.toString() ?: "",
            explainedDifferenceAmount = asDouble(data["explainedDifferenceAmount"]) ?: 0.0,
            manualCreditGoodsTotal = asDouble(data["manualCreditGoodsTotal"]) ?: 0.0,
            shop2CashOutTotal = asDouble(data["shop2CashOutTotal"]) ?: 0.0
        )
    }

    fun docToCashDrawerMovement(doc: DocumentSnapshot): CashDrawerMovement? =
        doc.data?.let { mapToCashDrawerMovement(doc.id, it) }

    fun mapToCashDrawerMovement(rawId: String, data: Map<String, Any?>): CashDrawerMovement? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: now
        return CashDrawerMovement(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            datetime = extractTimestampMillis(data["datetime"]) ?: now,
            type = data["type"]?.toString()?.ifBlank { "BANK_DEPOSIT" } ?: "BANK_DEPOSIT",
            amount = asDouble(data["amount"]) ?: 0.0,
            note = data["note"]?.toString() ?: "",
            customerId = data["customerId"]?.toString() ?: "",
            customerName = data["customerName"]?.toString() ?: "",
            linkedLedgerId = data["linkedLedgerId"]?.toString() ?: "",
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            deviceId = data["deviceId"]?.toString() ?: "",
            deviceName = data["deviceName"]?.toString() ?: "",
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false,
            pocket = data["pocket"]?.toString()?.trim()?.ifBlank { "DRAWER" } ?: "DRAWER",
            targetPocket = data["targetPocket"]?.toString()?.trim() ?: "",
            shiftId = data["shiftId"]?.toString()?.trim() ?: "",
            sourceRef = data["sourceRef"]?.toString()?.trim() ?: ""
        )
    }

    fun docToCashLedgerEntry(doc: DocumentSnapshot): CashLedgerEntry? =
        doc.data?.let { mapToCashLedgerEntry(doc.id, it) }

    fun mapToCashLedgerEntry(rawId: String, data: Map<String, Any?>): CashLedgerEntry? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val createdAt = extractTimestampMillis(data["createdAt"]) ?: now
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: createdAt
        return CashLedgerEntry(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            pocket = data["pocket"]?.toString()?.trim()?.uppercase(Locale.ROOT)?.ifBlank { "DRAWER" } ?: "DRAWER",
            direction = data["direction"]?.toString()?.trim()?.uppercase(Locale.ROOT)?.ifBlank { "IN" } ?: "IN",
            amount = asDouble(data["amount"]) ?: 0.0,
            type = data["type"]?.toString()?.trim() ?: "",
            note = data["note"]?.toString() ?: "",
            shiftId = data["shiftId"]?.toString()?.trim() ?: "",
            createdAt = createdAt,
            createdByName = data["createdByName"]?.toString() ?: "",
            sourceRef = data["sourceRef"]?.toString() ?: "",
            pendingBalanceDelta = 0.0,
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false
        )
    }

    fun docToCashBalances(doc: DocumentSnapshot): CashBalancesEntity? {
        val data = doc.data ?: return null
        return mapToCashBalances(doc.id, data)
    }

    fun mapToCashBalances(rawId: String, data: Map<String, Any?>): CashBalancesEntity? {
        val id = rawId.trim().ifBlank { "main" }
        return CashBalancesEntity(
            id = id,
            reserveBalance = asDouble(data["reserveBalance"]) ?: 0.0,
            bankBalance = asDouble(data["bankBalance"]) ?: 0.0,
            reserveOpeningSet = asBoolean(data["reserveOpeningSet"]) ?: false,
            bankOpeningSet = asBoolean(data["bankOpeningSet"]) ?: false,
            updatedAt = extractTimestampMillis(data["updatedAt"]) ?: 0L,
            updatedByName = data["updatedByName"]?.toString() ?: "",
            needsSync = false
        )
    }

    fun docToRewardCoupon(doc: DocumentSnapshot): RewardCoupon? =
        doc.data?.let { mapToRewardCoupon(doc.id, it) }

    fun mapToRewardCoupon(rawId: String, data: Map<String, Any?>): RewardCoupon? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: now
        return RewardCoupon(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            code = data["code"]?.toString() ?: "",
            titleEn = data["titleEn"]?.toString() ?: "",
            titleBn = data["titleBn"]?.toString() ?: "",
            discountType = data["discountType"]?.toString()?.ifBlank { "FLAT" } ?: "FLAT",
            discountValue = asDouble(data["discountValue"]) ?: 0.0,
            minBillAmount = asDouble(data["minBillAmount"]) ?: 0.0,
            maxDiscountAmount = asDouble(data["maxDiscountAmount"]) ?: 0.0,
            maxTotalUses = asInt(data["maxTotalUses"]) ?: 0,
            usedCount = asInt(data["usedCount"]) ?: 0,
            expiryTimestamp = extractTimestampMillis(data["expiryTimestamp"]) ?: 0L,
            isActive = asBoolean(data["isActive"]) ?: true,
            createdAt = extractTimestampMillis(data["createdAt"]) ?: now,
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false
        )
    }

    fun docToLoyaltyTransaction(doc: DocumentSnapshot): LoyaltyTransaction? =
        doc.data?.let { mapToLoyaltyTransaction(doc.id, it) }

    fun mapToLoyaltyTransaction(rawId: String, data: Map<String, Any?>): LoyaltyTransaction? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: now
        return LoyaltyTransaction(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            customerId = data["customerId"]?.toString() ?: "",
            customerName = data["customerName"]?.toString() ?: "",
            saleId = data["saleId"]?.toString() ?: "",
            type = data["type"]?.toString()?.ifBlank { "EARN" } ?: "EARN",
            pointsDelta = asDouble(data["pointsDelta"]) ?: 0.0,
            rupeeValue = asDouble(data["rupeeValue"]) ?: 0.0,
            datetime = extractTimestampMillis(data["datetime"]) ?: now,
            note = data["note"]?.toString() ?: "",
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false
        )
    }

    fun docToStockTransfer(doc: DocumentSnapshot): StockTransfer? =
        doc.data?.let { mapToStockTransfer(doc.id, it) }

    fun mapToStockTransfer(rawId: String, data: Map<String, Any?>): StockTransfer? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val createdAt = extractTimestampMillis(data["createdAt"]) ?: now
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: createdAt
        val rawItems = data["items"] as? List<*>
        val parsedLines = if (rawItems != null) {
            rawItems.mapIndexedNotNull { idx, rawItem ->
                val map = rawItem as? Map<*, *> ?: return@mapIndexedNotNull null
                val productId = map["productId"]?.toString()?.trim().orEmpty()
                val productName = map["productName"]?.toString()?.trim().orEmpty()
                if (productId.isBlank() && productName.isBlank()) return@mapIndexedNotNull null
                val sentQty = StockTransferEngine.roundQty(asDouble(map["sentQty"]) ?: 0.0)
                val unitPrice = StockTransferEngine.preserveUnitPrice(asDouble(map["unitPrice"]) ?: 0.0)
                val receivedQty = StockTransferEngine.roundQty(asDouble(map["receivedQty"]) ?: sentQty)
                val shortQty = StockTransferEngine.roundQty(
                    (asDouble(map["shortQty"]) ?: (sentQty - receivedQty)).coerceAtLeast(0.0)
                )
                val unitType = map["unitType"]?.toString()?.trim()?.ifBlank { "pcs" } ?: "pcs"
                val baseUnitType = map["baseUnitType"]?.toString()?.trim()?.ifBlank { unitType } ?: unitType
                val unitMultiplier = StockTransferEngine.preserveMultiplier(asDouble(map["unitMultiplier"]) ?: 1.0)
                val baseSentQty = asDouble(map["baseSentQty"])?.let { StockTransferEngine.roundQty(it) }
                    ?: StockTransferEngine.calculateBaseQty(sentQty, unitMultiplier)
                val baseReceivedQty = asDouble(map["baseReceivedQty"])?.let { StockTransferEngine.roundQty(it) }
                    ?: StockTransferEngine.calculateBaseQty(receivedQty, unitMultiplier)
                val baseShortQty = asDouble(map["baseShortQty"])?.let { StockTransferEngine.roundQty(it) }
                    ?: StockTransferEngine.calculateBaseQty(shortQty, unitMultiplier)
                StockTransferItemLine(
                    lineId = map["lineId"]?.toString()?.trim()?.ifBlank { "line_$idx" } ?: "line_$idx",
                    productId = productId,
                    productName = productName,
                    unitType = unitType,
                    baseUnitType = baseUnitType,
                    unitMultiplier = unitMultiplier,
                    sentQty = sentQty,
                    receivedQty = receivedQty,
                    shortQty = shortQty,
                    baseSentQty = baseSentQty,
                    baseReceivedQty = baseReceivedQty,
                    baseShortQty = baseShortQty,
                    unitPrice = unitPrice,
                    sentTotal = asDouble(map["sentTotal"])?.let { StockTransferEngine.roundMoney(it) }
                        ?: StockTransferEngine.calculateLineTotal(sentQty, unitPrice),
                    receivedTotal = asDouble(map["receivedTotal"])?.let { StockTransferEngine.roundMoney(it) }
                        ?: StockTransferEngine.calculateLineTotalFromBaseQty(baseReceivedQty, unitMultiplier, unitPrice),
                    shortTotal = asDouble(map["shortTotal"])?.let { StockTransferEngine.roundMoney(it) }
                        ?: StockTransferEngine.calculateLineTotalFromBaseQty(baseShortQty, unitMultiplier, unitPrice)
                )
            }
        } else {
            emptyList()
        }
        val resolvedItemsJson = when {
            parsedLines.isNotEmpty() -> StockTransferEngine.itemsToJson(parsedLines)
            else -> data["itemsJson"]?.toString()?.takeIf { it.isNotBlank() } ?: "[]"
        }
        return StockTransfer(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            transferNumber = data["transferNumber"]?.toString()?.trim() ?: "",
            status = data["status"]?.toString()?.trim()?.ifBlank { "IN_TRANSIT" } ?: "IN_TRANSIT",
            itemsJson = resolvedItemsJson,
            sentTotalAmount = asDouble(data["sentTotalAmount"]) ?: 0.0,
            receivedTotalAmount = asDouble(data["receivedTotalAmount"]) ?: 0.0,
            shortTotalAmount = asDouble(data["shortTotalAmount"]) ?: 0.0,
            advanceAppliedAmount = asDouble(data["advanceAppliedAmount"]) ?: 0.0,
            paidCashAmount = asDouble(data["paidCashAmount"]) ?: 0.0,
            paidUpiAmount = asDouble(data["paidUpiAmount"]) ?: 0.0,
            creditDueAmount = asDouble(data["creditDueAmount"]) ?: 0.0,
            paymentChoice = data["paymentChoice"]?.toString()?.trim() ?: "",
            note = data["note"]?.toString() ?: "",
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            createdAt = createdAt,
            receivedAt = extractTimestampMillis(data["receivedAt"]) ?: 0L,
            cancelledAt = extractTimestampMillis(data["cancelledAt"]) ?: 0L,
            cancelReason = data["cancelReason"]?.toString() ?: "",
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false
        )
    }

    fun docToShop2Payment(doc: DocumentSnapshot): Shop2Payment? =
        doc.data?.let { mapToShop2Payment(doc.id, it) }

    fun mapToShop2Payment(rawId: String, data: Map<String, Any?>): Shop2Payment? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val datetime = extractTimestampMillis(data["datetime"]) ?: now
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: datetime
        return Shop2Payment(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            amount = asDouble(data["amount"]) ?: 0.0,
            paymentMode = data["paymentMode"]?.toString()?.trim()?.ifBlank { "CASH" } ?: "CASH",
            paymentKind = data["paymentKind"]?.toString()?.trim()?.ifBlank { "ADVANCE" } ?: "ADVANCE",
            transferId = data["transferId"]?.toString()?.trim() ?: "",
            transferNumber = data["transferNumber"]?.toString()?.trim() ?: "",
            gallaMovementId = data["gallaMovementId"]?.toString()?.trim() ?: "",
            cashLedgerId = data["cashLedgerId"]?.toString()?.trim() ?: "",
            shiftId = data["shiftId"]?.toString()?.trim() ?: "",
            note = data["note"]?.toString() ?: "",
            staffId = data["staffId"]?.toString() ?: "",
            staffName = data["staffName"]?.toString() ?: "",
            datetime = datetime,
            isReversed = asBoolean(data["isReversed"]) ?: false,
            reversedAt = extractTimestampMillis(data["reversedAt"]) ?: 0L,
            reverseReason = data["reverseReason"]?.toString() ?: "",
            reversedByName = data["reversedByName"]?.toString() ?: "",
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false
        )
    }

    fun docToShop2ShortageItem(doc: DocumentSnapshot): Shop2ShortageItem? =
        doc.data?.let { mapToShop2ShortageItem(doc.id, it) }

    fun mapToShop2ShortageItem(rawId: String, data: Map<String, Any?>): Shop2ShortageItem? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val createdAt = extractTimestampMillis(data["createdAt"]) ?: now
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: createdAt
        return Shop2ShortageItem(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            transferId = data["transferId"]?.toString()?.trim() ?: "",
            transferNumber = data["transferNumber"]?.toString()?.trim() ?: "",
            productId = data["productId"]?.toString()?.trim() ?: "",
            productName = data["productName"]?.toString() ?: "",
            unitType = data["unitType"]?.toString()?.trim()?.ifBlank { "pcs" } ?: "pcs",
            sentQty = asDouble(data["sentQty"]) ?: 0.0,
            receivedQty = asDouble(data["receivedQty"]) ?: 0.0,
            shortQty = asDouble(data["shortQty"]) ?: 0.0,
            unitPrice = asDouble(data["unitPrice"]) ?: 0.0,
            lossAmount = asDouble(data["lossAmount"]) ?: 0.0,
            resolutionStatus = data["resolutionStatus"]?.toString()?.trim()?.ifBlank { "PENDING" } ?: "PENDING",
            resolutionNote = data["resolutionNote"]?.toString() ?: "",
            linkedStockOutId = data["linkedStockOutId"]?.toString()?.trim() ?: "",
            resolvedAt = extractTimestampMillis(data["resolvedAt"]) ?: 0L,
            resolvedByName = data["resolvedByName"]?.toString() ?: "",
            createdAt = createdAt,
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false
        )
    }

    fun docToShop2Charge(doc: DocumentSnapshot): Shop2Charge? =
        doc.data?.let { mapToShop2Charge(doc.id, it) }

    fun mapToShop2Charge(rawId: String, data: Map<String, Any?>): Shop2Charge? {
        val id = rawId.trim()
        if (id.isBlank()) return null
        val now = System.currentTimeMillis()
        val datetime = extractTimestampMillis(data["datetime"]) ?: now
        val updatedAt = extractTimestampMillis(data["updatedAt"]) ?: datetime
        return Shop2Charge(
            id = (data["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() }) ?: id,
            amount = asDouble(data["amount"]) ?: 0.0,
            entryKind = data["entryKind"]?.toString()?.trim()?.ifBlank { "CASH_GIVEN" } ?: "CASH_GIVEN",
            sourcePocket = data["sourcePocket"]?.toString()?.trim()?.ifBlank { "NONE" } ?: "NONE",
            gallaMovementId = data["gallaMovementId"]?.toString()?.trim() ?: "",
            cashLedgerId = data["cashLedgerId"]?.toString()?.trim() ?: "",
            shiftId = data["shiftId"]?.toString()?.trim() ?: "",
            note = data["note"]?.toString() ?: "",
            staffId = firstNonBlankString(data["staffId"], data["createdById"]),
            staffName = firstNonBlankString(data["staffName"], data["createdByName"]),
            datetime = datetime,
            isReversed = asBoolean(data["isReversed"]) ?: false,
            reversedAt = extractTimestampMillis(data["reversedAt"]) ?: 0L,
            reverseReason = data["reverseReason"]?.toString() ?: "",
            reversedByName = data["reversedByName"]?.toString() ?: "",
            updatedAt = updatedAt,
            isDeleted = asBoolean(data["isDeleted"]) ?: false,
            deletedAt = extractTimestampMillis(data["deletedAt"]) ?: 0L,
            needsSync = false
        )
    }

    private fun firstNonBlankString(vararg candidates: Any?): String {
        for (raw in candidates) {
            val s = (raw as? String)?.trim()
            if (!s.isNullOrBlank()) return s
        }
        return ""
    }

    private fun firstDouble(data: Map<String, Any?>, vararg keys: String): Double? {
        for (key in keys) {
            val parsed = asDouble(data[key])
            if (parsed != null) return parsed
        }
        return null
    }

    private fun cleanNumericText(raw: String): String =
        raw.trim()
            .replace("₹", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace(",", "")
            .trim()

    private fun asDouble(raw: Any?): Double? = when (raw) {
        is Number -> raw.toDouble()
        is String -> cleanNumericText(raw).toDoubleOrNull()
        else -> null
    }

    private fun asInt(raw: Any?): Int? = when (raw) {
        is Number -> raw.toInt()
        is String -> cleanNumericText(raw).toDoubleOrNull()?.toInt()
        else -> null
    }

    private fun asBoolean(raw: Any?): Boolean? = when (raw) {
        is Boolean -> raw
        is String -> raw.trim().lowercase(Locale.US).let {
            when (it) {
                "true" -> true
                "false" -> false
                else -> null
            }
        }
        else -> null
    }

    fun extractUpdatedAtMillis(doc: DocumentSnapshot): Long {
        val raw = doc.data?.get("updatedAt") ?: doc.get("updatedAt")
        return extractTimestampMillis(raw) ?: 0L
    }

    fun extractTimestampMillis(raw: Any?): Long? {
        return when (raw) {
            is Number -> raw.toLong()
            is Timestamp -> raw.toDate().time
            is Date -> raw.time
            is String -> {
                val trimmed = raw.trim()
                trimmed.toLongOrNull() ?: parseIsoOrDateString(trimmed)
            }
            else -> null
        }
    }

    private fun parseIsoOrDateString(input: String): Long? {
        // Normalize RFC 3339 fractional seconds (up to 9 digits from Firestore REST) to 3 millis digits
        val normalizedUtc = normalizeUtcIsoTimestamp(input)
        val utcPatterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in utcPatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(normalizedUtc)?.time
                if (parsed != null) return parsed
            } catch (_: Exception) {
            }
        }

        val localPatterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd"
        )
        for (pattern in localPatterns) {
            try {
                val parsed = SimpleDateFormat(pattern, Locale.US).parse(input)?.time
                if (parsed != null) return parsed
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun normalizeUtcIsoTimestamp(input: String): String {
        if (!input.endsWith("Z")) return input
        val dotIdx = input.indexOf('.')
        if (dotIdx == -1) return input
        val zIdx = input.length - 1
        if (zIdx <= dotIdx) return input
        val frac = input.substring(dotIdx + 1, zIdx)
        val millis = frac.take(3).padEnd(3, '0')
        return input.substring(0, dotIdx + 1) + millis + "Z"
    }
}
