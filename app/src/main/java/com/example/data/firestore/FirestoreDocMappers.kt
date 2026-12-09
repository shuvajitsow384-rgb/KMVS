package com.example.data.firestore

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
import com.example.util.BillPhotoHelper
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
            needsSync = true
        )
    }

    fun docToPurchaseItem(doc: DocumentSnapshot): PurchaseItem? =
        doc.data?.let { mapToPurchaseItem(doc.id, it) }

    fun mapToPurchaseItem(rawId: String, data: Map<String, Any?>): PurchaseItem? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return PurchaseItem(
            id = id,
            purchaseId = data["purchaseId"]?.toString() ?: "",
            productId = data["productId"]?.toString() ?: "",
            productName = data["productName"]?.toString() ?: "",
            quantity = asDouble(data["quantity"]) ?: 0.0,
            unitCost = asDouble(data["unitCost"]) ?: 0.0,
            subtotal = asDouble(data["subtotal"]) ?: 0.0,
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
            needsSync = true
        )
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
            datetime = extractTimestampMillis(data["datetime"]) ?: System.currentTimeMillis(),
            customerId = data["customerId"] as? String ?: "",
            customerName = data["customerName"] as? String ?: "Walk-in Customer",
            totalRefundAmount = asDouble(data["totalRefundAmount"]) ?: 0.0,
            paymentMode = data["paymentMode"] as? String ?: "CASH",
            type = data["type"] as? String ?: "RETURN",
            note = data["note"] as? String ?: "",
            staffId = data["staffId"] as? String ?: "",
            staffName = data["staffName"] as? String ?: "",
            needsSync = true
        )
    }

    fun docToReturnItem(doc: DocumentSnapshot): ReturnItem? =
        doc.data?.let { mapToReturnItem(doc.id, it) }

    fun mapToReturnItem(rawId: String, data: Map<String, Any?>): ReturnItem? {
        val id = rawId.trim()
        if (id.isBlank()) return null

        return ReturnItem(
            id = (data["id"] as? String)?.ifBlank { id } ?: id,
            returnId = data["returnId"] as? String ?: "",
            productId = data["productId"] as? String ?: "",
            productNameEn = data["productNameEn"] as? String ?: "",
            productNameBn = data["productNameBn"] as? String ?: "",
            unitType = data["unitType"] as? String ?: "piece",
            quantity = asDouble(data["quantity"]) ?: 0.0,
            unitPrice = asDouble(data["unitPrice"]) ?: 0.0,
            subtotal = asDouble(data["subtotal"]) ?: 0.0,
            action = data["action"] as? String ?: "refund"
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
            needsSync = true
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
