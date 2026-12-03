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
    val retailValue: Double
)

object ExpiryUtils {
    private const val MILLIS_PER_DAY = 86_400_000L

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

    fun collectExpiryAlerts(
        products: List<Product>,
        batches: List<ProductBatch>,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis()
    ): List<ExpiryAlertItem> {
        val batchesByProduct = batches.groupBy { it.productId }
        val alerts = mutableListOf<ExpiryAlertItem>()

        for (product in products) {
            val activeDatedBatches = (batchesByProduct[product.id] ?: emptyList())
                .filter { it.quantity > 0.0 && it.expiryDate.isNotBlank() }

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
                            retailValue = qty * unitSell
                        )
                    )
                }
            } else if (product.expiryDate.isNotBlank()) {
                val parsed = parseExpiry(product.expiryDate, thresholdDays, nowMillis)
                val qty = product.currentStock.coerceAtLeast(0.0)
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
                        retailValue = qty * product.sellingPrice
                    )
                )
            }
        }

        return alerts.sortedWith(
            compareBy<ExpiryAlertItem> { urgencyRank(it.urgency) }
                .thenBy { it.daysRemaining ?: Int.MAX_VALUE }
                .thenBy { it.product.nameEn.lowercase(Locale.getDefault()) }
        )
    }

    fun getProductExpiryBadge(
        product: Product,
        productBatches: List<ProductBatch>,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis()
    ): ParsedExpiry? {
        val batchDates = productBatches
            .filter { it.quantity > 0.0 && it.expiryDate.isNotBlank() }
            .mapNotNull { parseExpiry(it.expiryDate, thresholdDays, nowMillis) }

        if (batchDates.isNotEmpty()) {
            return batchDates.minByOrNull { it.daysRemaining }
        }
        return parseExpiry(product.expiryDate, thresholdDays, nowMillis)
    }

    fun productHasExpiryData(
        product: Product,
        productBatches: List<ProductBatch>
    ): Boolean {
        return product.expiryDate.isNotBlank() ||
            productBatches.any { it.quantity > 0.0 && it.expiryDate.isNotBlank() }
    }

    fun productHasUrgentExpiry(
        product: Product,
        productBatches: List<ProductBatch>,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val badge = getProductExpiryBadge(product, productBatches, thresholdDays, nowMillis)
        return badge?.urgency == ExpiryUrgency.EXPIRED || badge?.urgency == ExpiryUrgency.EXPIRING_SOON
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
