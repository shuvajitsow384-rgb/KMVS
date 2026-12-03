package com.example.util

import com.example.data.model.Customer
import com.example.data.model.Product
import com.example.data.model.Supplier
import java.util.Locale

/**
 * Multi-format offline transfer importer supporting Amar Dukan Backup JSON (v1/v2) as well as
 * CSV / TSV tables exported or copied from an open legacy Amar Dukan app on the phone.
 */
object CsvTransferImporter {

    fun parseAuto(rawText: String): Result<FullStoreTransferBundle> {
        val trimmed = rawText.trim().removePrefix("\uFEFF")
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("The selected file or pasted text is empty."))
        }
        val parsed = if (trimmed.startsWith("{")) {
            BackupExporter.parseFullTransferJson(trimmed)
        } else {
            parseCsvOrTsv(trimmed)
        }
        return parsed.map { bundle ->
            ProductRecoveryEngine.enrichBundle(bundle).first
        }
    }

    fun parseCsvOrTsv(rawText: String): Result<FullStoreTransferBundle> {
        val cleaned = rawText.trim().removePrefix("\uFEFF")
        val lines = splitCsvRecords(cleaned).filter { it.isNotBlank() }
        if (lines.size < 2) {
            return Result.failure(
                IllegalArgumentException(
                    "Need a header row plus at least one data row. Paste valid Amar Dukan JSON or CSV/TSV rows."
                )
            )
        }

        val delimiter = detectDelimiter(lines.first())
        val rawHeaders = parseCsvRow(lines.first(), delimiter)
        val headers = rawHeaders.map { normalizeHeader(it) }

        val rows = lines.drop(1).map { rowText ->
            val cells = parseCsvRow(rowText, delimiter)
            headers.indices.associate { idx ->
                headers[idx] to cells.getOrElse(idx) { "" }.trim()
            }
        }.filter { rowMap -> rowMap.values.any { it.isNotBlank() } }

        if (rows.isEmpty()) {
            return Result.failure(IllegalArgumentException("No non-empty data rows were found in the CSV/TSV input."))
        }

        return when (detectEntityKind(headers)) {
            EntityKind.PRODUCT -> buildProductBundle(rows)
            EntityKind.SUPPLIER -> buildSupplierBundle(rows)
            EntityKind.CUSTOMER -> buildCustomerBundle(rows)
            EntityKind.UNKNOWN -> Result.failure(
                IllegalArgumentException(
                    "Could not detect table columns. Include headers such as 'name,sellingPrice,currentStock,barcode' (Products) or 'name,phone,balance' (Customers/Suppliers), or import a .json backup."
                )
            )
        }
    }

    private enum class EntityKind { PRODUCT, CUSTOMER, SUPPLIER, UNKNOWN }

    private fun detectEntityKind(headers: List<String>): EntityKind {
        val set = headers.toSet()
        val hasProductCue = set.any {
            it in setOf(
                "sellingprice", "price", "mrp", "costprice", "cost",
                "currentstock", "stock", "qty", "quantity", "barcode",
                "unittype", "unit", "category", "wholesaleprice", "expirydate"
            )
        }
        val hasSupplierCue = set.any {
            it in setOf("gstin", "gst", "supplier", "suppliername", "vendor", "vendorname")
        }
        val hasCustomerCue = set.any {
            it in setOf(
                "phone", "mobile", "phonenumber", "contact",
                "balance", "due", "duebalance", "khata", "creditlimit", "customername", "customer"
            )
        }
        val hasName = set.any {
            it in setOf(
                "name", "nameen", "productname", "product", "item", "itemname",
                "title", "customername", "customer", "suppliername", "supplier", "partyname"
            )
        }
        if (!hasName) return EntityKind.UNKNOWN
        return when {
            hasProductCue -> EntityKind.PRODUCT
            hasSupplierCue -> EntityKind.SUPPLIER
            hasCustomerCue -> EntityKind.CUSTOMER
            else -> EntityKind.UNKNOWN
        }
    }

    private fun buildProductBundle(rows: List<Map<String, String>>): Result<FullStoreTransferBundle> {
        val products = mutableListOf<Product>()
        val categories = mutableListOf<String>()

        rows.forEachIndexed { idx, row ->
            val nameEn = firstNonBlank(row, "nameen", "name", "productname", "product", "itemname", "item", "title")
            val nameBn = firstNonBlank(row, "namebn", "bengaliname", "bname")
            if (nameEn.isBlank() && nameBn.isBlank()) return@forEachIndexed

            val category = firstNonBlank(row, "category", "cat", "group")
            val unitType = firstNonBlank(row, "unittype", "unit", "uom").ifBlank { "piece" }
            val barcode = firstNonBlank(row, "barcode", "sku", "code")
            val sellingPrice = parseDouble(firstNonBlank(row, "sellingprice", "price", "rate", "saleprice"))
            val costPrice = parseDouble(firstNonBlank(row, "costprice", "cost", "purchaseprice", "buyprice"))
            val mrp = parseDouble(firstNonBlank(row, "mrp"))
            val currentStock = parseDouble(firstNonBlank(row, "currentstock", "stock", "qty", "quantity"))
            val lowThreshold = parseDouble(firstNonBlank(row, "lowstockthreshold", "minstock"), defaultVal = 5.0)
            val wholesalePrice = parseDouble(firstNonBlank(row, "wholesaleprice"))
            val expiryDate = firstNonBlank(row, "expirydate", "expiry", "exp")
            val existingId = firstNonBlank(row, "id", "productid")

            val resolvedId = existingId.ifBlank {
                stableId("csv_prod", "$nameEn|$unitType|$barcode|$idx")
            }

            if (category.isNotBlank()) categories.add(category)
            products.add(
                Product(
                    id = resolvedId,
                    nameEn = nameEn.ifBlank { nameBn },
                    nameBn = nameBn,
                    category = category,
                    unitType = unitType,
                    costPrice = costPrice,
                    sellingPrice = sellingPrice,
                    currentStock = currentStock,
                    lowStockThreshold = lowThreshold,
                    barcode = barcode,
                    mrp = mrp,
                    wholesalePrice = wholesalePrice,
                    expiryDate = expiryDate,
                    needsSync = true
                )
            )
        }

        if (products.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid product rows found in the CSV/TSV data."))
        }

        return Result.success(
            FullStoreTransferBundle(
                sourceLabel = "Offline CSV/Text Import (Products)",
                exportedAtMs = System.currentTimeMillis(),
                formatVersion = 2,
                products = products,
                productCategories = CategoryPolicy.deduplicateCaseInsensitive(categories)
            )
        )
    }

    private fun buildCustomerBundle(rows: List<Map<String, String>>): Result<FullStoreTransferBundle> {
        val customers = mutableListOf<Customer>()
        rows.forEachIndexed { idx, row ->
            val name = firstNonBlank(row, "name", "customername", "customer", "partyname")
            if (name.isBlank()) return@forEachIndexed
            val phone = firstNonBlank(row, "phone", "mobile", "phonenumber", "contact")
            val balance = parseDouble(firstNonBlank(row, "balance", "duebalance", "due", "khata", "amount"))
            val creditLimit = parseDouble(firstNonBlank(row, "creditlimit", "limit"), defaultVal = 5000.0)
            val existingId = firstNonBlank(row, "id", "customerid")

            customers.add(
                Customer(
                    id = existingId.ifBlank { stableId("csv_cust", "$name|$phone|$idx") },
                    name = name,
                    phone = phone,
                    balance = balance,
                    creditLimit = creditLimit,
                    needsSync = true
                )
            )
        }
        if (customers.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid customer rows found in the CSV/TSV data."))
        }
        return Result.success(
            FullStoreTransferBundle(
                sourceLabel = "Offline CSV/Text Import (Customers)",
                exportedAtMs = System.currentTimeMillis(),
                formatVersion = 2,
                customers = customers
            )
        )
    }

    private fun buildSupplierBundle(rows: List<Map<String, String>>): Result<FullStoreTransferBundle> {
        val suppliers = mutableListOf<Supplier>()
        rows.forEachIndexed { idx, row ->
            val name = firstNonBlank(row, "name", "suppliername", "supplier", "vendorname", "vendor", "partyname")
            if (name.isBlank()) return@forEachIndexed
            val phone = firstNonBlank(row, "phone", "mobile", "phonenumber", "contact")
            val balance = parseDouble(firstNonBlank(row, "balance", "duebalance", "due", "payable"))
            val address = firstNonBlank(row, "address", "location")
            val gstin = firstNonBlank(row, "gstin", "gst")
            val notes = firstNonBlank(row, "notes", "note")
            val existingId = firstNonBlank(row, "id", "supplierid")

            suppliers.add(
                Supplier(
                    id = existingId.ifBlank { stableId("csv_supp", "$name|$phone|$idx") },
                    name = name,
                    phone = phone,
                    balance = balance,
                    address = address,
                    gstin = gstin,
                    notes = notes,
                    needsSync = true
                )
            )
        }
        if (suppliers.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid supplier rows found in the CSV/TSV data."))
        }
        return Result.success(
            FullStoreTransferBundle(
                sourceLabel = "Offline CSV/Text Import (Suppliers)",
                exportedAtMs = System.currentTimeMillis(),
                formatVersion = 2,
                suppliers = suppliers
            )
        )
    }

    private fun firstNonBlank(row: Map<String, String>, vararg keys: String): String {
        for (k in keys) {
            val v = row[k]?.trim()
            if (!v.isNullOrEmpty()) return v
        }
        return ""
    }

    private fun parseDouble(raw: String, defaultVal: Double = 0.0): Double {
        if (raw.isBlank()) return defaultVal
        val cleaned = raw.replace("₹", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace(",", "")
            .trim()
        return cleaned.toDoubleOrNull() ?: defaultVal
    }

    private fun normalizeHeader(raw: String): String =
        raw.trim()
            .removePrefix("\uFEFF")
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "")

    private fun detectDelimiter(headerLine: String): Char {
        val tabCount = headerLine.count { it == '\t' }
        val commaCount = headerLine.count { it == ',' }
        val semiCount = headerLine.count { it == ';' }
        return when {
            tabCount >= commaCount && tabCount >= semiCount && tabCount > 0 -> '\t'
            semiCount > commaCount && semiCount > 0 -> ';'
            else -> ','
        }
    }

    private fun splitCsvRecords(text: String): List<String> {
        val records = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' -> {
                    current.append(ch)
                    if (inQuotes && i + 1 < text.length && text[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') {
                        i++
                    }
                    records.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
            i++
        }
        if (current.isNotEmpty()) {
            records.add(current.toString())
        }
        return records
    }

    private fun parseCsvRow(line: String, delimiter: Char): List<String> {
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    cells.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
            i++
        }
        cells.add(current.toString())
        return cells
    }

    private fun stableId(prefix: String, seed: String): String {
        val positiveHash = seed.lowercase(Locale.US).hashCode().toLong() and 0xFFFFFFFFL
        return "${prefix}_${positiveHash.toString(16)}"
    }
}
