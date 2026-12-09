package com.example.util

import com.example.data.model.OnlineOrder
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

sealed class OrderScanResolution {
    data object EmptyInput : OrderScanResolution()
    data class OpenCompleteDialog(val order: OnlineOrder) : OrderScanResolution()
    data class MultipleMatches(val token: String, val candidates: List<OnlineOrder>) : OrderScanResolution()
    data class AlreadyCompleted(val order: OnlineOrder) : OrderScanResolution()
    data class AlreadyCancelled(val order: OnlineOrder) : OrderScanResolution()
    data class NotFound(val token: String) : OrderScanResolution()
}

/**
 * Pure-Kotlin resolver for Delivery Slip scans (Code 128 short suffix, full order number,
 * and legacy order-tracking QR URLs) on the Incoming Orders screen.
 *
 * Resolution rules:
 * 1. Exact order number match first (or exact order ID for legacy fallback QR payloads).
 * 2. Suffix match among non-completed / non-cancelled orders.
 *    - If several non-completed orders match the suffix, returns [OrderScanResolution.MultipleMatches]
 *      so the UI shows a picker.
 * 3. If no open order matches, checks COMPLETED / CANCELLED orders by suffix so the user gets
 *    a clear rejection message instead of silently failing or opening the completion dialog.
 * 4. A scan NEVER completes an order on its own — valid matches return [OrderScanResolution.OpenCompleteDialog].
 */
object OnlineOrderScanResolver {

    private val COMPLETED_STATUSES = setOf("COMPLETED", "DELIVERED")
    private val CANCELLED_STATUSES = setOf("CANCELLED", "REJECTED")

    fun isOrderCompleted(order: OnlineOrder): Boolean =
        order.normalizedStatus in COMPLETED_STATUSES

    fun isOrderCancelled(order: OnlineOrder): Boolean =
        order.normalizedStatus in CANCELLED_STATUSES

    fun isOrderClosed(order: OnlineOrder): Boolean =
        isOrderCompleted(order) || isOrderCancelled(order)

    /**
     * Extracts the normalized order lookup token from:
     * - New Code 128 short suffix (e.g. `"EPBP2"`)
     * - Full order number with or without `#` (e.g. `"#KM-261207-EPBP2"` or `"KM-261207-EPBP2"`)
     * - Legacy order-tracking QR URL (e.g. `"https://kmvs-49221.web.app/shop/track.html?order=KM-261207-EPBP2"`)
     */
    fun extractScanToken(rawCode: String): String {
        val trimmed = rawCode.trim()
        if (trimmed.isEmpty()) return ""

        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            val extractedFromUrl = extractTokenFromHttpUrl(trimmed)
            if (extractedFromUrl.isNotBlank()) {
                return extractedFromUrl.removePrefix("#").trim()
            }
        }

        if (trimmed.startsWith("ORDER:", ignoreCase = true)) {
            return trimmed.substringAfter(':').trim().removePrefix("#").trim()
        }

        return trimmed.removePrefix("#").trim()
    }

    private fun extractTokenFromHttpUrl(rawUrl: String): String {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return ""
        val rawQuery = uri.rawQuery.orEmpty()
        if (rawQuery.isNotBlank()) {
            val params = LinkedHashMap<String, String>()
            for (pair in rawQuery.split('&')) {
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val key = decodeUrlComponent(pair.substring(0, eq)).lowercase(Locale.US)
                    val value = decodeUrlComponent(pair.substring(eq + 1)).trim()
                    if (value.isNotBlank()) {
                        params[key] = value
                    }
                }
            }
            val preferred = params["order"] ?: params["orderid"] ?: params["id"]
            if (!preferred.isNullOrBlank()) return preferred
        }
        val pathSegment = uri.rawPath
            ?.split('/')
            ?.lastOrNull { it.isNotBlank() && !it.endsWith(".html", ignoreCase = true) }
            ?.let { decodeUrlComponent(it).trim() }
            .orEmpty()
        return pathSegment
    }

    private fun decodeUrlComponent(value: String): String {
        return try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: Exception) {
            value
        }
    }

    private fun cleanOrderNumber(order: OnlineOrder): String =
        order.orderNumber.trim().removePrefix("#").trim()

    private fun matchesSuffix(order: OnlineOrder, rawToken: String, cleanSuffix: String): Boolean {
        val suffix = OnlineOrderThermalPrinter.extractOrderShortSuffix(order.orderNumber, order.id)
        if (cleanSuffix.isNotBlank() && suffix.equals(cleanSuffix, ignoreCase = true)) {
            return true
        }
        val orderNo = cleanOrderNumber(order)
        return orderNo.endsWith("-$rawToken", ignoreCase = true)
    }

    fun resolveScannedOrder(
        rawScan: String,
        orders: List<OnlineOrder>
    ): OrderScanResolution {
        val token = extractScanToken(rawScan)
        if (token.isBlank()) return OrderScanResolution.EmptyInput

        // 1. Exact order number match first (then exact order.id fallback for legacy QR payloads)
        val exactByNumber = orders.filter { cleanOrderNumber(it).equals(token, ignoreCase = true) }
        val exactMatches = exactByNumber.ifEmpty {
            orders.filter { it.id.trim().equals(token, ignoreCase = true) }
        }
        if (exactMatches.isNotEmpty()) {
            return resolveMatchedGroup(token, exactMatches)
        }

        // 2. Suffix match among non-completed (open/active) orders
        val cleanSuffix = token.replace(Regex("[^A-Za-z0-9]"), "").uppercase(Locale.US)
        val openSuffixMatches = orders.filter { !isOrderClosed(it) && matchesSuffix(it, token, cleanSuffix) }
        if (openSuffixMatches.size == 1) {
            return OrderScanResolution.OpenCompleteDialog(openSuffixMatches.first())
        }
        if (openSuffixMatches.size > 1) {
            val sorted = openSuffixMatches.sortedByDescending { maxOf(it.updatedAt, it.createdAt) }
            return OrderScanResolution.MultipleMatches(token = token, candidates = sorted)
        }

        // 3. No active order matched — check completed/cancelled orders by suffix for clear rejection
        val closedSuffixMatches = orders
            .filter { isOrderClosed(it) && matchesSuffix(it, token, cleanSuffix) }
            .sortedByDescending { maxOf(it.updatedAt, it.createdAt) }
        if (closedSuffixMatches.isNotEmpty()) {
            val closed = closedSuffixMatches.first()
            return if (isOrderCompleted(closed)) {
                OrderScanResolution.AlreadyCompleted(closed)
            } else {
                OrderScanResolution.AlreadyCancelled(closed)
            }
        }

        return OrderScanResolution.NotFound(token)
    }

    private fun resolveMatchedGroup(token: String, matches: List<OnlineOrder>): OrderScanResolution {
        if (matches.size == 1) {
            val single = matches.first()
            return when {
                isOrderCompleted(single) -> OrderScanResolution.AlreadyCompleted(single)
                isOrderCancelled(single) -> OrderScanResolution.AlreadyCancelled(single)
                else -> OrderScanResolution.OpenCompleteDialog(single)
            }
        }
        val openMatches = matches.filter { !isOrderClosed(it) }
        return when {
            openMatches.size == 1 -> OrderScanResolution.OpenCompleteDialog(openMatches.first())
            openMatches.size > 1 -> OrderScanResolution.MultipleMatches(
                token = token,
                candidates = openMatches.sortedByDescending { maxOf(it.updatedAt, it.createdAt) }
            )
            else -> {
                val latest = matches.maxByOrNull { maxOf(it.updatedAt, it.createdAt) } ?: matches.first()
                if (isOrderCompleted(latest)) {
                    OrderScanResolution.AlreadyCompleted(latest)
                } else {
                    OrderScanResolution.AlreadyCancelled(latest)
                }
            }
        }
    }
}
