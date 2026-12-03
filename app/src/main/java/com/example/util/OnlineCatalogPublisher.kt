package com.example.util

import com.example.data.model.Product
import java.util.Locale

data class PublishCatalogResult(
    val publishedCount: Int,
    val visibleCount: Int,
    val hiddenCount: Int,
    val batchesCommitted: Int,
    val publishedAtMs: Long,
    val photosSyncedCount: Int = 0,
    val photosUpgradedCount: Int = 0,
    val photosFailedCount: Int = 0,
    val cloudVerified: Boolean = false,
    val cloudTotalCount: Int = 0,
    val cloudVisibleCount: Int = 0,
    val cloudPhotoCount: Int = 0,
    val hiddenProductNames: List<String> = emptyList(),
    val unreadablePhotoProductNames: List<String> = emptyList()
)

enum class CatalogMutationType {
    NONE,
    STOCK_ONLY,
    FULL_METADATA
}

object OnlineCatalogPublisher {

    const val COLLECTION_PUBLIC_CATALOG = "public_catalog"
    const val BATCH_SIZE = 400
    const val STOCK_SYNC_THROTTLE_MS = 10L * 60L * 1000L // 10 minutes
    const val MAX_INLINE_IMAGE_CHARS = 350_000
    const val MAX_BATCH_PAYLOAD_BYTES = 2_500_000 // Safe margin under Firestore 10 MiB WriteBatch limit
    private const val BASE_DOC_OVERHEAD_BYTES = 1_024
    private val RASTER_DATA_IMAGE_REGEX =
        Regex(
            "^data:image/(jpeg|jpg|png|webp)(?:;[a-z0-9._=-]+)*;base64,([A-Za-z0-9+/=_-]+)$",
            RegexOption.IGNORE_CASE
        )
    private val RAW_BASE64_REGEX = Regex("^[A-Za-z0-9+/=_-]{64,}$")

    val ALLOWED_FIELDS: Set<String> = setOf(
        "id",
        "nameEn",
        "nameBn",
        "category",
        "unit",
        "price",
        "mrp",
        "packs",
        "imageUrl",
        "inStock",
        "availableQty",
        "minOrderQty",
        "maxOrderQty",
        "visible",
        "sortKey",
        "updatedAt"
    )

    val FORBIDDEN_FIELDS: Set<String> = setOf(
        "cost",
        "costPrice",
        "supplier",
        "supplierId",
        "supplierName",
        "profit",
        "batch",
        "batchNumber",
        "batches",
        "barcodeVariantsJson",
        "barcodeVariants",
        "barcode",
        "wholesalePrice",
        "wholesaleMinQty",
        "lowStockThreshold",
        "boxMrp",
        "needsSync"
    )

    fun sanitizeHttpsImageUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.startsWith("https://", ignoreCase = true)) return ""
        val afterScheme = trimmed.substring(8)
        if (afterScheme.isBlank() || afterScheme.startsWith("/")) return ""
        if (trimmed.any { it.isWhitespace() }) return ""
        val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.isBlank() || !host.contains('.')) return ""
        return "https://$afterScheme"
    }

    /**
     * Fast zero-allocation check for whether [rawUrl] is already a valid HTTPS image URL
     * or a clean raster Base64 data URL within [MAX_INLINE_IMAGE_CHARS].
     */
    fun isValidPublicImageUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val len = rawUrl.length
        if (len > MAX_INLINE_IMAGE_CHARS) return false
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_INLINE_IMAGE_CHARS) return false
        if (trimmed.startsWith("https://", ignoreCase = true)) {
            return sanitizeHttpsImageUrl(trimmed).isNotEmpty()
        }
        val base64MarkerIdx = findCleanRasterDataUrlPayloadStart(trimmed)
        if (base64MarkerIdx > 0) {
            if (base64MarkerIdx >= trimmed.length) return false
            for (i in base64MarkerIdx until trimmed.length) {
                if (!isBase64Char(trimmed[i])) return false
            }
            return true
        }
        return sanitizePublicImageUrl(trimmed).isNotEmpty()
    }

    private fun findCleanRasterDataUrlPayloadStart(s: String): Int {
        return when {
            s.startsWith("data:image/jpeg;base64,", ignoreCase = true) -> "data:image/jpeg;base64,".length
            s.startsWith("data:image/jpg;base64,", ignoreCase = true) -> "data:image/jpg;base64,".length
            s.startsWith("data:image/png;base64,", ignoreCase = true) -> "data:image/png;base64,".length
            s.startsWith("data:image/webp;base64,", ignoreCase = true) -> "data:image/webp;base64,".length
            else -> -1
        }
    }

    private fun isStandardBase64Char(c: Char): Boolean {
        return (c in 'A'..'Z') || (c in 'a'..'z') || (c in '0'..'9') || c == '+' || c == '/' || c == '='
    }

    private fun isBase64Char(c: Char): Boolean {
        return isStandardBase64Char(c) || c == '-' || c == '_' || c.isWhitespace()
    }

    /**
     * Allows either a valid HTTPS image URL or a compressed raster Base64 data URL
     * (`jpeg`, `jpg`, `png`, `webp`) produced by the app's PhotoCompressor.
     * Strictly rejects SVG data URLs, javascript:, http://, content://, file://, and oversized blobs.
     * Uses a zero-allocation fast path when [rawUrl] is already normalized.
     */
    fun sanitizePublicImageUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("https://", ignoreCase = true)) {
            return sanitizeHttpsImageUrl(trimmed)
        }
        if (trimmed.length > MAX_INLINE_IMAGE_CHARS + 1024) return ""

        // Fast zero-allocation path for already-clean data:image/(jpeg|png|webp);base64,... strings
        val cleanPayloadStart = when {
            trimmed.startsWith("data:image/jpeg;base64,") -> "data:image/jpeg;base64,".length
            trimmed.startsWith("data:image/png;base64,") -> "data:image/png;base64,".length
            trimmed.startsWith("data:image/webp;base64,") -> "data:image/webp;base64,".length
            else -> -1
        }
        if (cleanPayloadStart > 0 && trimmed.length <= MAX_INLINE_IMAGE_CHARS && trimmed.length > cleanPayloadStart) {
            var allCleanStandardBase64 = true
            for (i in cleanPayloadStart until trimmed.length) {
                if (!isStandardBase64Char(trimmed[i])) {
                    allCleanStandardBase64 = false
                    break
                }
            }
            if (allCleanStandardBase64) {
                return trimmed
            }
        }

        if (trimmed.startsWith("data:image/", ignoreCase = true)) {
            val compact = trimmed.filterNot { it.isWhitespace() }
            if (compact.length > MAX_INLINE_IMAGE_CHARS) return ""
            val match = RASTER_DATA_IMAGE_REGEX.matchEntire(compact) ?: return ""
            val rawMime = match.groupValues[1].lowercase(Locale.ROOT)
            val mime = if (rawMime == "jpg") "jpeg" else rawMime
            val payload = match.groupValues[2].replace('-', '+').replace('_', '/')
            if (payload.isEmpty()) return ""
            return "data:image/$mime;base64,$payload"
        }
        val compact = trimmed.filterNot { it.isWhitespace() }
        if (compact.length <= MAX_INLINE_IMAGE_CHARS && RAW_BASE64_REGEX.matches(compact)) {
            val normalized = compact.replace('-', '+').replace('_', '/')
            val inferredMime = when {
                normalized.startsWith("/9j/") -> "jpeg"
                normalized.startsWith("iVBOR") -> "png"
                normalized.startsWith("UklGR") -> "webp"
                else -> null
            }
            if (inferredMime != null) {
                return "data:image/$inferredMime;base64,$normalized"
            }
        }
        return ""
    }

    fun estimateCatalogPayloadBytes(product: Product): Int {
        return BASE_DOC_OVERHEAD_BYTES + sanitizePublicImageUrl(product.imageUri).length
    }

    fun computeVisible(
        product: Product,
        isActive: Boolean = true,
        isDeleted: Boolean = false
    ): Boolean = product.isOnlineVisible && isActive && !isDeleted

    fun computeAvailableQty(product: Product): Double {
        val stock = product.currentStock
        if (!stock.isFinite() || stock <= 0.0) return 0.0
        return PosCartLogic.roundClean(stock, 3)
    }

    fun computeMinOrderQty(product: Product): Double {
        val raw = product.onlineMinOrderQty
        return if (raw.isFinite() && raw > 0.0) PosCartLogic.roundClean(raw, 3) else 1.0
    }

    fun computeMaxOrderQty(product: Product, minOrderQty: Double = computeMinOrderQty(product)): Double {
        val raw = product.onlineMaxOrderQty
        val normalized = if (raw.isFinite() && raw > 0.0) PosCartLogic.roundClean(raw, 3) else 50.0
        return maxOf(minOrderQty, normalized)
    }

    fun buildSortKey(product: Product): String {
        val cat = product.category.trim().lowercase(Locale.ROOT).ifBlank { "zzz" }
        val name = product.nameEn.ifBlank { product.nameBn }.trim().lowercase(Locale.ROOT).ifBlank { "zzz" }
        val id = product.id.trim()
        return "$cat|$name|$id"
    }

    /**
     * Builds optional pack tiers (`{ unit, qty, price }`) from secondary / box / bulk tiers.
     * Never exposes cost, wholesale, or barcode-variant pricing.
     */
    fun extractPacks(product: Product): List<Map<String, Any>> {
        val baseUnit = product.unitType.trim().ifBlank { "piece" }
        val sellingPrice = if (product.sellingPrice.isFinite() && product.sellingPrice > 0.0) {
            product.sellingPrice
        } else 0.0

        val packs = mutableListOf<Map<String, Any>>()
        val seenUnits = mutableSetOf(baseUnit.lowercase(Locale.ROOT))

        fun addPack(unitRaw: String, qtyRaw: Double, priceRaw: Double) {
            val unit = unitRaw.trim()
            if (unit.isEmpty()) return
            val key = unit.lowercase(Locale.ROOT)
            if (!seenUnits.add(key)) return
            if (!qtyRaw.isFinite() || qtyRaw <= 0.0) return
            if (!priceRaw.isFinite() || priceRaw <= 0.0) return
            packs.add(
                mapOf(
                    "unit" to unit,
                    "qty" to PosCartLogic.roundClean(qtyRaw, 3),
                    "price" to BillDiscountCalculator.round2(priceRaw)
                )
            )
        }

        // 1. Secondary unit tier (e.g., packet=20pcs, pack=4pcs, multipack=4pkt, box=24pkt)
        val secUnit = product.secondaryUnitType.trim()
        if (secUnit.isNotEmpty() && !secUnit.equals(baseUnit, ignoreCase = true) && product.secondaryUnitRatio > 1.0) {
            val secPrice = when {
                product.boxPrice > 0.0 && (secUnit.equals("box", ignoreCase = true) || product.piecesPerBox <= 0) ->
                    product.boxPrice
                sellingPrice > 0.0 -> sellingPrice * product.secondaryUnitRatio
                else -> 0.0
            }
            addPack(secUnit, product.secondaryUnitRatio, secPrice)
        }

        // 2. Box packaging tier (e.g., piecesPerBox=12, boxPrice=110.0)
        if (product.piecesPerBox > 0 && product.boxPrice > 0.0) {
            addPack("box", product.piecesPerBox.toDouble(), product.boxPrice)
        }

        // 3. Primary bulk pricing tier (e.g., Packet=0.5, Dozen=12, Carton=50, Bag=25)
        val bulkUnit = product.bulkUnitType.trim()
        if (bulkUnit.isNotEmpty() && product.bulkQuantity > 0.0 && product.bulkPrice > 0.0) {
            addPack(bulkUnit, product.bulkQuantity, product.bulkPrice)
        }

        // 4. Additional bulk / pack tiers (public unit, qty, price only — never barcodes or private variants)
        for (tier in ProductVariantParser.parseExtraBulkTiers(product)) {
            val tierUnit = tier.unitLabel.trim().ifBlank { tier.name.trim() }
            val resolvedUnit = if (tierUnit.isNotEmpty() && !seenUnits.contains(tierUnit.lowercase(Locale.ROOT))) {
                tierUnit
            } else {
                ProductVariantParser.formatBulkTierUnitKey(tier, baseUnit)
            }
            addPack(resolvedUnit, tier.effectivePackQty(), tier.unitPrice)
        }

        return packs
    }

    /**
     * Converts a [Product] into the STRICT allowlisted `public_catalog/{productId}` document map.
     * NEVER includes cost, supplier, profit, batch, or barcode-variant data.
     */
    fun toPublicCatalogMap(
        product: Product,
        updatedAtValue: Any,
        isActive: Boolean = true,
        isDeleted: Boolean = false
    ): Map<String, Any> {
        val baseUnit = product.unitType.trim().ifBlank { "piece" }
        val safePrice = if (product.sellingPrice.isFinite() && product.sellingPrice > 0.0) {
            BillDiscountCalculator.round2(product.sellingPrice)
        } else 0.0
        val safeMrp = if (product.mrp.isFinite() && product.mrp > 0.0) {
            BillDiscountCalculator.round2(product.mrp)
        } else 0.0
        val availableQty = computeAvailableQty(product)
        val inStock = availableQty > 0.0
        val minOrderQty = computeMinOrderQty(product)
        val maxOrderQty = computeMaxOrderQty(product, minOrderQty)
        val visible = computeVisible(product, isActive = isActive, isDeleted = isDeleted)
        val packs = extractPacks(product)

        val map = linkedMapOf<String, Any>(
            "id" to product.id,
            "nameEn" to product.nameEn.trim(),
            "nameBn" to product.nameBn.trim(),
            "category" to product.category.trim(),
            "unit" to baseUnit,
            "price" to safePrice,
            "mrp" to safeMrp,
            "imageUrl" to sanitizePublicImageUrl(product.imageUri),
            "inStock" to inStock,
            "availableQty" to availableQty,
            "minOrderQty" to minOrderQty,
            "maxOrderQty" to maxOrderQty,
            "visible" to visible,
            "sortKey" to buildSortKey(product),
            "updatedAt" to updatedAtValue
        )
        if (packs.isNotEmpty()) {
            map["packs"] = packs
        }
        return map
    }

    /**
     * Classifies a [Product] mutation saved via `saveProduct` so internal-only edits (e.g., costPrice
     * or barcode variants) or stock-only edits do not trigger unnecessary full catalog writes.
     */
    fun classifyProductMutation(existing: Product?, updated: Product): CatalogMutationType {
        if (existing == null) return CatalogMutationType.FULL_METADATA

        val metadataChanged =
            existing.nameEn.trim() != updated.nameEn.trim() ||
                existing.nameBn.trim() != updated.nameBn.trim() ||
                existing.category.trim() != updated.category.trim() ||
                existing.unitType.trim() != updated.unitType.trim() ||
                existing.sellingPrice != updated.sellingPrice ||
                existing.mrp != updated.mrp ||
                existing.secondaryUnitType.trim() != updated.secondaryUnitType.trim() ||
                existing.secondaryUnitRatio != updated.secondaryUnitRatio ||
                existing.piecesPerBox != updated.piecesPerBox ||
                existing.boxPrice != updated.boxPrice ||
                existing.bulkUnitType.trim() != updated.bulkUnitType.trim() ||
                existing.bulkQuantity != updated.bulkQuantity ||
                existing.bulkPrice != updated.bulkPrice ||
                sanitizePublicImageUrl(existing.imageUri) != sanitizePublicImageUrl(updated.imageUri) ||
                existing.isOnlineVisible != updated.isOnlineVisible ||
                existing.onlineMinOrderQty != updated.onlineMinOrderQty ||
                existing.onlineMaxOrderQty != updated.onlineMaxOrderQty ||
                extractPacks(existing) != extractPacks(updated)

        if (metadataChanged) return CatalogMutationType.FULL_METADATA

        return if (computeAvailableQty(existing) != computeAvailableQty(updated)) {
            CatalogMutationType.STOCK_ONLY
        } else {
            CatalogMutationType.NONE
        }
    }

    /**
     * Quota-safe stock-change gate:
     * Updates `public_catalog` for a stock change ONLY when:
     * 1) `inStock` flipped (`old > 0` != `new > 0`), OR
     * 2) at least [minIntervalMs] (default 10 minutes) has elapsed since the product's last catalog sync.
     */
    fun shouldSyncStockToCatalog(
        productId: String,
        oldStock: Double,
        newStock: Double,
        nowMs: Long,
        lastSyncedAtMsMap: Map<String, Long>,
        minIntervalMs: Long = STOCK_SYNC_THROTTLE_MS
    ): Boolean {
        if (productId.isBlank()) return false
        val wasInStock = oldStock.isFinite() && oldStock > 0.0
        val isNowInStock = newStock.isFinite() && newStock > 0.0
        if (wasInStock != isNowInStock) return true

        val lastSynced = lastSyncedAtMsMap[productId] ?: return true
        return (nowMs - lastSynced) >= minIntervalMs
    }

    fun chunkProductsForBatch(
        products: List<Product>,
        batchSize: Int = BATCH_SIZE,
        maxPayloadBytes: Int = MAX_BATCH_PAYLOAD_BYTES
    ): List<List<Product>> {
        if (products.isEmpty()) return emptyList()
        val safeBatchSize = batchSize.coerceIn(1, BATCH_SIZE)
        val safeMaxBytes = maxPayloadBytes.coerceAtLeast(BASE_DOC_OVERHEAD_BYTES)
        val chunks = mutableListOf<List<Product>>()
        var current = mutableListOf<Product>()
        var currentBytes = 0

        for (product in products) {
            val itemBytes = estimateCatalogPayloadBytes(product)
            val exceedsCount = current.size >= safeBatchSize
            val exceedsBytes = current.isNotEmpty() && (currentBytes + itemBytes > safeMaxBytes)
            if (exceedsCount || exceedsBytes) {
                chunks.add(current)
                current = mutableListOf()
                currentBytes = 0
            }
            current.add(product)
            currentBytes += itemBytes
        }
        if (current.isNotEmpty()) {
            chunks.add(current)
        }
        return chunks
    }

    fun countVisibleProducts(products: List<Product>): Int =
        products.count { computeVisible(it) }

    fun hasAnyProductPhoto(product: Product): Boolean =
        product.imageUri.trim().isNotEmpty()

    fun hasWebReadyPhoto(product: Product): Boolean =
        isValidPublicImageUrl(product.imageUri)

    fun countProductsWithPhotos(products: List<Product>): Int =
        products.count { hasAnyProductPhoto(it) }

    fun countWebReadyPhotos(products: List<Product>): Int =
        products.count { hasWebReadyPhoto(it) }

    fun countPhotosNeedingUpgrade(products: List<Product>): Int =
        products.count { hasAnyProductPhoto(it) && !hasWebReadyPhoto(it) }

    fun formatPublishResultMessage(publishedCount: Int, isBn: Boolean): String {
        return if (isBn) {
            "${publishedCount}টি পণ্য প্রকাশ করা হয়েছে"
        } else {
            if (publishedCount == 1) "Published 1 product" else "Published $publishedCount products"
        }
    }

    fun findHiddenProductNames(products: List<Product>): List<String> =
        products.filter { !computeVisible(it) }
            .map { it.nameEn.ifBlank { it.nameBn }.ifBlank { it.id }.trim() }
            .filter { it.isNotEmpty() }

    fun formatPublishResultWithPhotosMessage(
        result: PublishCatalogResult,
        isBn: Boolean
    ): String {
        val base = formatPublishResultMessage(result.publishedCount, isBn)
        if (result.publishedCount <= 0) return base
        return if (isBn) {
            if (result.photosFailedCount > 0) {
                "$base • ${result.photosSyncedCount}টি ছবি সিঙ্ক (${result.photosFailedCount}টি অপাঠ্য)"
            } else {
                "$base • ${result.photosSyncedCount}টি ছবি সিঙ্ক হয়েছে"
            }
        } else {
            if (result.photosFailedCount > 0) {
                "$base • ${result.photosSyncedCount} with photos (${result.photosFailedCount} unreadable local)"
            } else {
                "$base • ${result.photosSyncedCount} with photos"
            }
        }
    }

    fun formatCloudVerifiedToastMessage(
        result: PublishCatalogResult,
        isBn: Boolean
    ): String {
        if (!result.cloudVerified) {
            return formatPublishResultWithPhotosMessage(result, isBn)
        }
        return if (isBn) {
            val base = "ক্লাউডে যাচাইকৃত: ${result.cloudVisibleCount}টি দৃশ্যমান • ${result.cloudPhotoCount}টি ছবি লাইভ"
            if (result.photosFailedCount > 0) "$base (${result.photosFailedCount}টি ছবি অপাঠ্য)" else base
        } else {
            val base = "Cloud live: ${result.cloudVisibleCount} visible • ${result.cloudPhotoCount} photos"
            if (result.photosFailedCount > 0) "$base (${result.photosFailedCount} unreadable)" else base
        }
    }
}
