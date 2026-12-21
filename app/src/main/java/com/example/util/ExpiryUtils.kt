package com.example.util

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class ExpiryUrgency {
    EXPIRED,
    EXPIRING_SOON,
    SAFE,
    INVALID_OR_NONE
}

data class ParsedExpiry(
    val timestampMillis: Long,
    val daysRemaining: Int,
    val urgency: ExpiryUrgency,
    val formattedDate: String
)

data class ExpiryAlertItem(
    val id: String,
    val product: Product,
    val batch: ProductBatch?,
    val rawExpiryDate: String,
    val formattedDate: String,
    val daysRemaining: Int?,
    val urgency: ExpiryUrgency,
    val quantity: Double,
    val costValue: Double,
    val retailValue: Double,
    val isSoldOut: Boolean = quantity <= 0.0005,
    val hasStockDrift: Boolean = false,
    val actualProductStock: Double = product.currentStock.coerceAtLeast(0.0)
)

data class ExpirySummarySnapshot(
    val activeItems: List<ExpiryAlertItem>,
    val expiredItems: List<ExpiryAlertItem>,
    val soonItems: List<ExpiryAlertItem>,
    val soldOutItems: List<ExpiryAlertItem>,
    val driftedProductsCount: Int,
    val expiredRiskValue: Double,
    val soonRiskValue: Double
) {
    val activeAlertItems: List<ExpiryAlertItem>
        get() = expiredItems + soonItems
    val totalActiveTracked: Int
        get() = activeItems.size
    val totalIssueCount: Int
        get() = expiredItems.size + soonItems.size
}

object ExpiryUtils {
    private const val MILLIS_PER_DAY = 86_400_000L
    private const val STOCK_EPSILON = 0.0005

    private val fullDatePatterns = listOf(
        "yyyy-MM-dd",
        "dd/MM/yyyy",
        "dd-MM-yyyy",
        "yyyy/MM/dd",
        "d/M/yyyy",
        "d-M-yyyy",
        "dd MMM yyyy",
        "dd-MMM-yyyy",
        "dd.MM.yyyy",
        "yyyy.MM.dd",
        "dd/MM/yy",
        "dd-MM-yy"
    )

    private val monthYearPatterns = listOf(
        "MM/yyyy",
        "M/yyyy",
        "MM-yyyy",
        "yyyy-MM",
        "MMM yyyy",
        "MMM-yyyy",
        "MM/yy",
        "MM-yy"
    )

    private fun <K, V> createJvmSafeLruMap(maxEntries: Int): MutableMap<K, V> {
        return object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > maxEntries
            }
        }
    }

    private val parsedExpiryCache = createJvmSafeLruMap<String, ParsedExpiry>(2048)
    private val unparseableDateCache = createJvmSafeLruMap<String, Boolean>(1024)

    fun parseExpiry(
        rawDate: String,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis()
    ): ParsedExpiry? {
        val trimmed = rawDate.trim()
        if (trimmed.isBlank()) return null

        synchronized(unparseableDateCache) {
            if (unparseableDateCache.get(trimmed) == true) return null
        }

        // Day bucket (~1 hour granularity around local noon) keeps cache accurate across midnight
        val hourBucket = nowMillis / 3_600_000L
        val cacheKey = "${trimmed}_${thresholdDays}_$hourBucket"
        synchronized(parsedExpiryCache) {
            parsedExpiryCache.get(cacheKey)?.let { return it }
        }

        val parsedCalendar = parseToNoonCalendar(trimmed)
        if (parsedCalendar == null) {
            synchronized(unparseableDateCache) {
                unparseableDateCache.put(trimmed, true)
            }
            return null
        }
        val todayNoon = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            normalizeToNoon(this)
        }

        val diffDays = ((parsedCalendar.timeInMillis - todayNoon.timeInMillis) / MILLIS_PER_DAY).toInt()
        val urgency = when {
            diffDays < 0 -> ExpiryUrgency.EXPIRED
            diffDays <= thresholdDays -> ExpiryUrgency.EXPIRING_SOON
            else -> ExpiryUrgency.SAFE
        }

        val displayFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val result = ParsedExpiry(
            timestampMillis = parsedCalendar.timeInMillis,
            daysRemaining = diffDays,
            urgency = urgency,
            formattedDate = displayFmt.format(parsedCalendar.time)
        )
        synchronized(parsedExpiryCache) {
            parsedExpiryCache.put(cacheKey, result)
        }
        return result
    }

    private fun parseToNoonCalendar(trimmed: String): Calendar? {
        for (pattern in fullDatePatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                    isLenient = false
                }
                val date = sdf.parse(trimmed) ?: continue
                return Calendar.getInstance().apply {
                    time = date
                    // Guard against 2-digit years parsing into 00xx
                    if (get(Calendar.YEAR) in 0..99) {
                        set(Calendar.YEAR, get(Calendar.YEAR) + 2000)
                    }
                    normalizeToNoon(this)
                }
            } catch (_: Exception) {
            }
        }

        for (pattern in monthYearPatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                    isLenient = false
                }
                val date = sdf.parse(trimmed) ?: continue
                return Calendar.getInstance().apply {
                    time = date
                    if (get(Calendar.YEAR) in 0..99) {
                        set(Calendar.YEAR, get(Calendar.YEAR) + 2000)
                    }
                    // Month-only expiry is valid through the last day of that month
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    normalizeToNoon(this)
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun normalizeToNoon(cal: Calendar) {
        cal.set(Calendar.HOUR_OF_DAY, 12)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
    }

    /**
     * Computes a yyyy-MM-dd ISO date offset from [nowMillis] for quick inline shelf-life presets.
     */
    fun computeRelativeIsoDate(
        daysToAdd: Int = 0,
        monthsToAdd: Int = 0,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            normalizeToNoon(this)
            if (monthsToAdd != 0) add(Calendar.MONTH, monthsToAdd)
            if (daysToAdd != 0) add(Calendar.DAY_OF_MONTH, daysToAdd)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    /**
     * Collects expiry alert items.
     * By default ([includeSoldOut] = false), 0-stock products with old expiry dates are excluded
     * from active alerts so sold-out items never create false warnings.
     * Pass [includeSoldOut] = true when populating the dedicated Sold-Out cleanup tab.
     */
    fun collectExpiryAlerts(
        products: List<Product>,
        batches: List<ProductBatch>,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis(),
        includeSoldOut: Boolean = false
    ): List<ExpiryAlertItem> {
        val batchesByProduct = batches.groupBy { it.productId }
        val alerts = mutableListOf<ExpiryAlertItem>()

        for (product in products) {
            val productBatches = batchesByProduct[product.id].orEmpty()
            val activeDatedBatches = productBatches
                .filter { it.quantity > STOCK_EPSILON && it.expiryDate.isNotBlank() }
            val actualStock = product.currentStock.coerceAtLeast(0.0)
            val totalActiveBatchQty = productBatches
                .filter { it.quantity > STOCK_EPSILON }
                .sumOf { it.quantity }
            val hasDrift = totalActiveBatchQty > actualStock + 0.001

            if (activeDatedBatches.isNotEmpty()) {
                for (batch in activeDatedBatches) {
                    val parsed = parseExpiry(batch.expiryDate, thresholdDays, nowMillis)
                    val qty = batch.quantity.coerceAtLeast(0.0)
                    val unitCost = if (batch.costPrice > 0) batch.costPrice else product.costPrice
                    val unitSell = if (batch.sellingPrice > 0) batch.sellingPrice else product.sellingPrice
                    alerts.add(
                        ExpiryAlertItem(
                            id = "batch_${batch.id}",
                            product = product,
                            batch = batch,
                            rawExpiryDate = batch.expiryDate.trim(),
                            formattedDate = parsed?.formattedDate ?: batch.expiryDate.trim(),
                            daysRemaining = parsed?.daysRemaining,
                            urgency = parsed?.urgency ?: ExpiryUrgency.INVALID_OR_NONE,
                            quantity = qty,
                            costValue = qty * unitCost,
                            retailValue = qty * unitSell,
                            isSoldOut = false,
                            hasStockDrift = hasDrift,
                            actualProductStock = actualStock
                        )
                    )
                }
            } else if (product.expiryDate.isNotBlank()) {
                val isSoldOut = actualStock <= STOCK_EPSILON
                if (isSoldOut && !includeSoldOut) continue

                val parsed = parseExpiry(product.expiryDate, thresholdDays, nowMillis)
                val qty = if (isSoldOut) 0.0 else actualStock
                alerts.add(
                    ExpiryAlertItem(
                        id = "prod_${product.id}",
                        product = product,
                        batch = null,
                        rawExpiryDate = product.expiryDate.trim(),
                        formattedDate = parsed?.formattedDate ?: product.expiryDate.trim(),
                        daysRemaining = parsed?.daysRemaining,
                        urgency = parsed?.urgency ?: ExpiryUrgency.INVALID_OR_NONE,
                        quantity = qty,
                        costValue = qty * product.costPrice,
                        retailValue = qty * product.sellingPrice,
                        isSoldOut = isSoldOut,
                        hasStockDrift = false,
                        actualProductStock = actualStock
                    )
                )
            }
        }

        return alerts.sortedWith(
            compareBy<ExpiryAlertItem> { it.isSoldOut }
                .thenBy { urgencyRank(it.urgency) }
                .thenBy { it.daysRemaining ?: Int.MAX_VALUE }
                .thenBy { it.product.nameEn.lowercase(Locale.getDefault()) }
        )
    }

    /**
     * Builds a complete, stock-aware summary separating active in-stock alerts from
     * zero-stock (sold-out) dated items and counting legacy drifted batches.
     */
    fun buildExpirySummary(
        products: List<Product>,
        batches: List<ProductBatch>,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis()
    ): ExpirySummarySnapshot {
        val all = collectExpiryAlerts(
            products = products,
            batches = batches,
            thresholdDays = thresholdDays,
            nowMillis = nowMillis,
            includeSoldOut = true
        )
        val activeItems = all.filterNot { it.isSoldOut }
        val soldOutItems = all.filter { it.isSoldOut }
        val expiredItems = activeItems.filter { it.urgency == ExpiryUrgency.EXPIRED }
        val soonItems = activeItems.filter { it.urgency == ExpiryUrgency.EXPIRING_SOON }
        val driftedProductsCount = ExpiryBatchFefoEngine
            .buildStuckBatchReconcilePlan(products, batches, nowMillis = nowMillis)
            .driftedProducts
            .size

        return ExpirySummarySnapshot(
            activeItems = activeItems,
            expiredItems = expiredItems,
            soonItems = soonItems,
            soldOutItems = soldOutItems,
            driftedProductsCount = driftedProductsCount,
            expiredRiskValue = expiredItems.sumOf { it.costValue },
            soonRiskValue = soonItems.sumOf { it.costValue }
        )
    }

    fun getProductExpiryBadge(
        product: Product,
        productBatches: List<ProductBatch>,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis(),
        onlyInStock: Boolean = true
    ): ParsedExpiry? {
        val batchDates = productBatches
            .filter { it.quantity > STOCK_EPSILON && it.expiryDate.isNotBlank() }
            .mapNotNull { parseExpiry(it.expiryDate, thresholdDays, nowMillis) }

        if (batchDates.isNotEmpty()) {
            return batchDates.minByOrNull { it.daysRemaining }
        }
        if (onlyInStock && product.currentStock <= STOCK_EPSILON) {
            return null
        }
        return parseExpiry(product.expiryDate, thresholdDays, nowMillis)
    }

    fun productHasExpiryData(
        product: Product,
        productBatches: List<ProductBatch>
    ): Boolean {
        return product.expiryDate.isNotBlank() ||
            productBatches.any { it.quantity > STOCK_EPSILON && it.expiryDate.isNotBlank() }
    }

    fun productHasUrgentExpiry(
        product: Product,
        productBatches: List<ProductBatch>,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val badge = getProductExpiryBadge(
            product = product,
            productBatches = productBatches,
            thresholdDays = thresholdDays,
            nowMillis = nowMillis,
            onlyInStock = true
        )
        return badge?.urgency == ExpiryUrgency.EXPIRED || badge?.urgency == ExpiryUrgency.EXPIRING_SOON
    }

    /**
     * Generates a clean, WhatsApp-friendly bilingual expiry report for store staff or owner review.
     */
    fun buildExpiryReportText(
        storeName: String,
        summary: ExpirySummarySnapshot,
        horizonDays: Int,
        isBn: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(nowMillis)
        val cleanStore = storeName.trim().ifBlank { "Kali Mata Variety Store" }
        val sb = StringBuilder()

        if (isBn) {
            sb.appendLine("📅 *মেয়াদ সতর্কতা রিপোর্ট — $cleanStore*")
            sb.appendLine("তারিখ: $dateStr")
            sb.appendLine("━━━━━━━━━━━━━━━━")
            sb.appendLine("• মেয়াদোত্তীর্ণ: ${summary.expiredItems.size} টি (ক্রয় মূল্য: ₹${"%.2f".format(summary.expiredRiskValue)})")
            sb.appendLine("• শীঘ্রই শেষ (≤${horizonDays}দিন): ${summary.soonItems.size} টি (ক্রয় মূল্য: ₹${"%.2f".format(summary.soonRiskValue)})")
            if (summary.soldOutItems.isNotEmpty()) {
                sb.appendLine("• স্টক শূন্য (পুরনো তারিখ): ${summary.soldOutItems.size} টি")
            }
        } else {
            sb.appendLine("📅 *Expiry Alert Report — $cleanStore*")
            sb.appendLine("Date: $dateStr")
            sb.appendLine("━━━━━━━━━━━━━━━━")
            sb.appendLine("• Expired: ${summary.expiredItems.size} items (Cost Risk: ₹${"%.2f".format(summary.expiredRiskValue)})")
            sb.appendLine("• Expiring Soon (≤${horizonDays}d): ${summary.soonItems.size} items (Cost Risk: ₹${"%.2f".format(summary.soonRiskValue)})")
            if (summary.soldOutItems.isNotEmpty()) {
                sb.appendLine("• Sold-Out (0 stock, old date): ${summary.soldOutItems.size} items")
            }
        }

        if (summary.expiredItems.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine(if (isBn) "🔴 *মেয়াদোত্তীর্ণ পণ্য:*" else "🔴 *EXPIRED ITEMS:*")
            summary.expiredItems.take(25).forEachIndexed { idx, item ->
                val name = if (isBn && item.product.nameBn.isNotBlank()) item.product.nameBn else item.product.nameEn
                val batchPart = item.batch?.batchNumber?.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
                val daysAgo = -(item.daysRemaining ?: 0)
                val qtyText = "${formatCompactQty(item.quantity)} ${item.product.unitType}"
                sb.appendLine("${idx + 1}. $name$batchPart — Exp: ${item.formattedDate} (${daysAgo}d ago) • $qtyText • ₹${"%.0f".format(item.costValue)}")
            }
            if (summary.expiredItems.size > 25) {
                sb.appendLine("... +${summary.expiredItems.size - 25} more")
            }
        }

        if (summary.soonItems.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine(if (isBn) "🟠 *শীঘ্রই মেয়াদ শেষ (≤${horizonDays} দিন):*" else "🟠 *EXPIRING SOON (≤${horizonDays}d):*")
            summary.soonItems.take(25).forEachIndexed { idx, item ->
                val name = if (isBn && item.product.nameBn.isNotBlank()) item.product.nameBn else item.product.nameEn
                val batchPart = item.batch?.batchNumber?.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
                val days = item.daysRemaining ?: 0
                val dayLabel = if (days == 0) {
                    if (isBn) "আজ শেষ" else "Today"
                } else {
                    if (isBn) "${days}দিন বাকি" else "${days}d left"
                }
                val qtyText = "${formatCompactQty(item.quantity)} ${item.product.unitType}"
                sb.appendLine("${idx + 1}. $name$batchPart — Exp: ${item.formattedDate} ($dayLabel) • $qtyText • ₹${"%.0f".format(item.costValue)}")
            }
            if (summary.soonItems.size > 25) {
                sb.appendLine("... +${summary.soonItems.size - 25} more")
            }
        }

        return sb.toString().trim()
    }

    private fun urgencyRank(urgency: ExpiryUrgency): Int {
        return when (urgency) {
            ExpiryUrgency.EXPIRED -> 0
            ExpiryUrgency.EXPIRING_SOON -> 1
            ExpiryUrgency.SAFE -> 2
            ExpiryUrgency.INVALID_OR_NONE -> 3
        }
    }

    fun formatCompactQty(qty: Double): String {
        val rounded = Math.round(qty * 100.0) / 100.0
        return if (rounded % 1.0 == 0.0) {
            rounded.toInt().toString()
        } else {
            rounded.toString()
        }
    }
}
