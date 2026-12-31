package com.example.util

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round

object StockTransferStatus {
    const val IN_TRANSIT = "IN_TRANSIT"
    const val RECEIVED = "RECEIVED"
    const val CANCELLED = "CANCELLED"
}

object Shop2PaymentMode {
    const val CASH = "CASH"
    const val UPI = "UPI"
}

object Shop2PaymentKind {
    const val AT_RECEIVE = "AT_RECEIVE"
    const val ADVANCE = "ADVANCE"
    const val DUE_SETTLEMENT = "DUE_SETTLEMENT"
}

enum class Shop2ReceivePaymentOption(val key: String) {
    CASH("CASH"),
    UPI("UPI"),
    CREDIT("CREDIT"),
    PART_CASH("PART_CASH"),
    PART_UPI("PART_UPI"),
    ADVANCE_ONLY("ADVANCE")
}

object Shop2ShortageResolution {
    const val PENDING = "PENDING"
    const val WRITTEN_OFF = "WRITTEN_OFF"
    const val RETURNED_TO_STOCK = "RETURNED_TO_STOCK"
}

object Shop2ChargeKind {
    const val OPENING_DUE = "OPENING_DUE"
    const val CASH_GIVEN = "CASH_GIVEN"
}

object Shop2ChargeSource {
    const val NONE = "NONE"
    const val DRAWER = "DRAWER"
    const val BANK = "BANK"
    const val RESERVE = "RESERVE"
    const val OUTSIDE = "OUTSIDE"
}

enum class Shop2DateFilter {
    ALL,
    TODAY,
    LAST_7_DAYS,
    LAST_30_DAYS,
    CUSTOM
}

enum class Shop2HistoryEntryType {
    TRANSFER_SENT,
    TRANSFER_RECEIVED,
    TRANSFER_CANCELLED,
    PAYMENT_IN,
    OPENING_DUE,
    CASH_GIVEN,
    SHORTAGE_RESOLVED
}

data class Shop2HistoryEntry(
    val id: String,
    val type: Shop2HistoryEntryType,
    val timestampMs: Long,
    val title: String,
    val subtitle: String,
    val note: String = "",
    val signedDueDelta: Double = 0.0,
    val cashEffectLabel: String = "",
    val statusBadge: String = "",
    val isInactiveOrReversed: Boolean = false,
    val runningBalanceAfter: Double? = null,
    val sourceTransfer: StockTransfer? = null,
    val sourcePayment: Shop2Payment? = null,
    val sourceCharge: Shop2Charge? = null,
    val sourceShortage: Shop2ShortageItem? = null
)

data class StockTransferItemLine(
    val lineId: String = UUID.randomUUID().toString(),
    val productId: String = "",
    val productName: String = "",
    val unitType: String = "pcs",
    val baseUnitType: String = "",
    val unitMultiplier: Double = 1.0,
    val sentQty: Double = 0.0,
    val receivedQty: Double = 0.0,
    val shortQty: Double = 0.0,
    val baseSentQty: Double = 0.0,
    val baseReceivedQty: Double = 0.0,
    val baseShortQty: Double = 0.0,
    val unitPrice: Double = 0.0,
    val sentTotal: Double = 0.0,
    val receivedTotal: Double = 0.0,
    val shortTotal: Double = 0.0
) {
    fun effectiveBaseUnitType(): String =
        baseUnitType.trim().ifBlank { unitType.trim().ifBlank { "pcs" } }

    fun effectiveUnitMultiplier(): Double =
        if (unitMultiplier.isFinite() && unitMultiplier > 0.0) unitMultiplier else 1.0

    fun isMultiUnitLine(): Boolean {
        val m = effectiveUnitMultiplier()
        return abs(m - 1.0) > 1e-4 && !unitType.trim().equals(effectiveBaseUnitType(), ignoreCase = true)
    }

    fun effectiveBaseSentQty(): Double =
        if (baseSentQty > 0.0) baseSentQty else StockTransferEngine.calculateBaseQty(sentQty, effectiveUnitMultiplier())

    fun effectiveBaseReceivedQty(): Double =
        if (baseReceivedQty > 0.0 || receivedQty <= 1e-6) {
            baseReceivedQty.coerceAtLeast(0.0)
        } else {
            StockTransferEngine.calculateBaseQty(receivedQty, effectiveUnitMultiplier())
        }

    fun effectiveBaseShortQty(): Double =
        if (baseShortQty > 0.0 || shortQty <= 1e-6) {
            baseShortQty.coerceAtLeast(0.0)
        } else {
            StockTransferEngine.calculateBaseQty(shortQty, effectiveUnitMultiplier())
        }
}

data class Shop2AccountSummary(
    val totalSentValue: Double = 0.0,
    val totalReceivedCharged: Double = 0.0,
    val totalOpeningDue: Double = 0.0,
    val totalMoneyGiven: Double = 0.0,
    val totalPaidCash: Double = 0.0,
    val totalPaidUpi: Double = 0.0,
    val totalValidPayments: Double = 0.0,
    /**
     * Positive = Shop 2 owes Main Shop (`dueAmount`).
     * Negative = Shop 2 has advance credit (`advanceLeft`).
     */
    val netBalance: Double = 0.0,
    val inTransitCount: Int = 0,
    val inTransitValue: Double = 0.0,
    val receivedCount: Int = 0,
    val cancelledCount: Int = 0,
    val pendingShortagesCount: Int = 0,
    val pendingShortageValue: Double = 0.0
) {
    val dueAmount: Double
        get() = if (netBalance > 0.005) BillDiscountCalculator.round2(netBalance) else 0.0

    val advanceLeft: Double
        get() = if (netBalance < -0.005) BillDiscountCalculator.round2(-netBalance) else 0.0

    val isSettled: Boolean
        get() = abs(netBalance) <= 0.005
}

data class AdvanceFirstSettlementPlan(
    val billTotal: Double,
    val advanceAvailable: Double,
    val advanceApplied: Double,
    val remainingPayable: Double,
    val cashPaid: Double,
    val upiPaid: Double,
    val creditDue: Double,
    val paymentChoiceKey: String,
    val isValid: Boolean,
    val errorMessage: String? = null
)

data class ReceiveTransferDraftResult(
    val finalizedLines: List<StockTransferItemLine>,
    val receivedTotalAmount: Double,
    val shortTotalAmount: Double,
    val shortages: List<Shop2ShortageItem>,
    val isValid: Boolean,
    val errorMessage: String? = null
)

object StockTransferEngine {

    private const val QTY_EPS = 1e-6
    const val MAX_UNIT_PRICE_DECIMALS = 9
    const val THERMAL_NARROW_UNIT_PRICE_DECIMALS = 4

    fun roundQty(value: Double): Double {
        val r = round(value.coerceAtLeast(0.0) * 1000.0) / 1000.0
        return if (r < 0.0005) 0.0 else r
    }

    fun roundMoney(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val rounded = BigDecimal(java.lang.Double.toString(value))
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
        return if (abs(rounded) < 1e-9) 0.0 else rounded
    }

    fun preserveUnitPrice(value: Double): Double {
        if (!value.isFinite() || value <= 0.0) return 0.0
        val bd = BigDecimal(java.lang.Double.toString(value))
        val bounded = if (bd.scale() > MAX_UNIT_PRICE_DECIMALS) {
            bd.setScale(MAX_UNIT_PRICE_DECIMALS, RoundingMode.HALF_UP)
        } else {
            bd
        }
        val cleaned = bounded.stripTrailingZeros().toDouble()
        return if (cleaned <= 0.0 || abs(cleaned) < 1e-12) 0.0 else cleaned
    }

    fun preserveMultiplier(value: Double): Double {
        if (!value.isFinite() || value <= 0.0) return 1.0
        val bd = BigDecimal(java.lang.Double.toString(value))
        val bounded = if (bd.scale() > 6) bd.setScale(6, RoundingMode.HALF_UP) else bd
        val cleaned = bounded.stripTrailingZeros().toDouble()
        return if (!cleaned.isFinite() || cleaned <= 0.0) 1.0 else cleaned
    }

    fun calculateBaseQty(qty: Double, multiplier: Double): Double {
        if (!qty.isFinite() || qty <= 0.0) return 0.0
        val safeMult = preserveMultiplier(multiplier)
        val prod = BigDecimal(java.lang.Double.toString(qty))
            .multiply(BigDecimal(java.lang.Double.toString(safeMult)))
            .setScale(3, RoundingMode.HALF_UP)
            .toDouble()
        return if (prod < 0.0005) 0.0 else prod
    }

    fun resolveUnitMultiplier(product: Product, unitType: String): Double {
        return preserveMultiplier(PosCartLogic.toBaseMultiplier(product, unitType))
    }

    fun resolveTransferUnitCost(product: Product, unitType: String): Double {
        val baseCost = product.costPrice.coerceAtLeast(0.0)
        if (!baseCost.isFinite() || baseCost <= 0.0) return 0.0
        val mult = resolveUnitMultiplier(product, unitType)
        val raw = BigDecimal(java.lang.Double.toString(baseCost))
            .multiply(BigDecimal(java.lang.Double.toString(mult)))
        val bounded = if (raw.scale() > MAX_UNIT_PRICE_DECIMALS) {
            raw.setScale(MAX_UNIT_PRICE_DECIMALS, RoundingMode.HALF_UP)
        } else {
            raw
        }
        val cleaned = bounded.stripTrailingZeros().toDouble()
        return if (cleaned <= 0.0 || abs(cleaned) < 1e-12) 0.0 else cleaned
    }

    fun resolveBaseUnitPrice(unitPrice: Double, unitMultiplier: Double): Double {
        if (!unitPrice.isFinite() || unitPrice <= 0.0) return 0.0
        val safeMult = preserveMultiplier(unitMultiplier)
        if (abs(safeMult - 1.0) <= 1e-4) return preserveUnitPrice(unitPrice)
        val divided = BigDecimal(java.lang.Double.toString(unitPrice))
            .divide(BigDecimal(java.lang.Double.toString(safeMult)), MAX_UNIT_PRICE_DECIMALS, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toDouble()
        return if (divided <= 0.0 || abs(divided) < 1e-12) 0.0 else divided
    }

    fun calculateLineTotal(qty: Double, unitPrice: Double): Double {
        if (!qty.isFinite() || !unitPrice.isFinite()) return 0.0
        val safeQty = qty.coerceAtLeast(0.0)
        val safePrice = unitPrice.coerceAtLeast(0.0)
        if (safeQty == 0.0 || safePrice == 0.0) return 0.0
        val total = BigDecimal(java.lang.Double.toString(safeQty))
            .multiply(BigDecimal(java.lang.Double.toString(safePrice)))
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
        return if (abs(total) < 1e-9) 0.0 else total
    }

    fun calculateLineTotalFromBaseQty(baseQty: Double, unitMultiplier: Double, unitPrice: Double): Double {
        if (!baseQty.isFinite() || !unitPrice.isFinite()) return 0.0
        val safeBase = baseQty.coerceAtLeast(0.0)
        val safePrice = unitPrice.coerceAtLeast(0.0)
        if (safeBase == 0.0 || safePrice == 0.0) return 0.0
        val safeMult = preserveMultiplier(unitMultiplier)
        if (abs(safeMult - 1.0) <= 1e-4) {
            return calculateLineTotal(safeBase, safePrice)
        }
        val total = BigDecimal(java.lang.Double.toString(safeBase))
            .multiply(BigDecimal(java.lang.Double.toString(safePrice)))
            .divide(BigDecimal(java.lang.Double.toString(safeMult)), 2, RoundingMode.HALF_UP)
            .toDouble()
        return if (abs(total) < 1e-9) 0.0 else total
    }

    fun shortBaseUnitLabel(baseUnitType: String): String {
        val clean = baseUnitType.trim().ifBlank { "pcs" }
        return if (clean.equals("piece", ignoreCase = true) || clean.equals("pieces", ignoreCase = true)) {
            "pcs"
        } else {
            clean
        }
    }

    fun formatQtyWithBase(
        qty: Double,
        unitType: String,
        unitMultiplier: Double = 1.0,
        baseUnitType: String = "",
        explicitBaseQty: Double? = null
    ): String {
        val cleanUnit = unitType.trim().ifBlank { "pcs" }
        val mult = preserveMultiplier(unitMultiplier)
        val cleanBase = baseUnitType.trim().ifBlank { cleanUnit }
        val baseShort = shortBaseUnitLabel(cleanBase)
        val baseQty = roundQty(explicitBaseQty ?: calculateBaseQty(qty, mult))
        if (abs(mult - 1.0) <= 1e-4 || cleanUnit.equals(cleanBase, ignoreCase = true)) {
            return "${StockOutAccountingHelper.formatCleanQty(qty)} $cleanUnit"
        }
        if (mult > 1.0 + 1e-4 && !StockOutAccountingHelper.allowsDecimalQuantity(cleanUnit)) {
            val wholePacks = kotlin.math.floor((baseQty + 1e-4) / mult).toLong().coerceAtLeast(0L)
            val remBase = roundQty((baseQty - wholePacks * mult).coerceAtLeast(0.0))
            val baseTotalStr = StockOutAccountingHelper.formatCleanQty(baseQty)
            return when {
                wholePacks > 0L && remBase <= 0.0005 -> "$wholePacks $cleanUnit ($baseTotalStr $baseShort)"
                wholePacks > 0L -> "$wholePacks $cleanUnit + ${StockOutAccountingHelper.formatCleanQty(remBase)} $baseShort ($baseTotalStr $baseShort)"
                else -> "$baseTotalStr $baseShort"
            }
        }
        val unitQtyStr = StockOutAccountingHelper.formatCleanQty(qty)
        val baseQtyStr = StockOutAccountingHelper.formatCleanQty(baseQty)
        return "$unitQtyStr $cleanUnit ($baseQtyStr $baseShort)"
    }

    fun formatLineQtyDisplay(
        qty: Double,
        line: StockTransferItemLine,
        useBaseQty: Double? = null
    ): String = formatQtyWithBase(
        qty = qty,
        unitType = line.unitType,
        unitMultiplier = line.effectiveUnitMultiplier(),
        baseUnitType = line.effectiveBaseUnitType(),
        explicitBaseQty = useBaseQty
    )

    fun formatShortQtyLabel(line: StockTransferItemLine): String {
        val baseShort = line.effectiveBaseShortQty()
        if (!line.isMultiUnitLine()) {
            return "${StockOutAccountingHelper.formatCleanQty(line.shortQty)} ${line.unitType} short"
        }
        val text = formatQtyWithBase(
            qty = line.shortQty,
            unitType = line.unitType,
            unitMultiplier = line.effectiveUnitMultiplier(),
            baseUnitType = line.effectiveBaseUnitType(),
            explicitBaseQty = baseShort
        )
        return "$text short"
    }

    fun formatUnitPrice(value: Double, maxDecimals: Int = MAX_UNIT_PRICE_DECIMALS): String {
        if (!value.isFinite() || value <= 0.0) return "0.00"
        val safeMax = maxDecimals.coerceIn(2, MAX_UNIT_PRICE_DECIMALS)
        val bd = BigDecimal(java.lang.Double.toString(value))
        val bounded = if (bd.scale() > safeMax) {
            bd.setScale(safeMax, RoundingMode.HALF_UP)
        } else {
            bd
        }
        val stripped = bounded.stripTrailingZeros()
        val finalBd = if (stripped.scale() < 2) {
            stripped.setScale(2, RoundingMode.UNNECESSARY)
        } else {
            stripped
        }
        return finalBd.toPlainString()
    }

    fun formatRupees(amount: Double): String {
        val rounded = roundMoney(amount)
        return if (abs(rounded - rounded.toLong().toDouble()) < 0.005) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", rounded)
        }
    }

    fun generateTransferNumber(nowMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyMMdd-HHmm", Locale.US).format(Date(nowMs))
        val suffix = UUID.randomUUID().toString().take(4).uppercase(Locale.US)
        return "ST-$stamp-$suffix"
    }

    fun gallaMovementIdForPayment(paymentId: String): String =
        "shop2_mv_${paymentId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")}"

    fun gallaMovementIdForCharge(chargeId: String): String =
        "shop2_out_mv_${chargeId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")}"

    fun shortageIdForLine(transferId: String, lineId: String): String =
        "short_${transferId.trim()}_${lineId.trim()}"

    fun normalizeWhatsAppPhone(raw: String?): String {
        val digits = raw.orEmpty().filter { it.isDigit() }
        if (digits.isBlank()) return ""
        return when {
            digits.length == 10 && digits.firstOrNull() in '6'..'9' -> "91$digits"
            digits.length == 11 && digits.startsWith("0") && digits[1] in '6'..'9' -> "91${digits.drop(1)}"
            digits.length in 10..15 -> digits
            else -> ""
        }
    }

    fun startOfDayMillis(timestampMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestampMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun endOfDayMillis(timestampMs: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestampMs
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun matchesDateRange(
        timestampMs: Long,
        filter: Shop2DateFilter,
        customStartMs: Long? = null,
        customEndMs: Long? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val todayStart = startOfDayMillis(nowMs)
        return when (filter) {
            Shop2DateFilter.ALL -> true
            Shop2DateFilter.TODAY -> timestampMs >= todayStart && timestampMs <= endOfDayMillis(nowMs)
            Shop2DateFilter.LAST_7_DAYS -> timestampMs >= (todayStart - 6L * 86_400_000L)
            Shop2DateFilter.LAST_30_DAYS -> timestampMs >= (todayStart - 29L * 86_400_000L)
            Shop2DateFilter.CUSTOM -> {
                val startBound = customStartMs?.let { startOfDayMillis(it) } ?: Long.MIN_VALUE
                val endBound = customEndMs?.let { endOfDayMillis(it) } ?: Long.MAX_VALUE
                val low = minOf(startBound, endBound)
                val high = maxOf(startBound, endBound)
                timestampMs in low..high
            }
        }
    }

    fun itemsToJson(items: List<StockTransferItemLine>): String {
        val arr = JSONArray()
        for (line in items) {
            val obj = JSONObject()
            val mult = preserveMultiplier(line.effectiveUnitMultiplier())
            val baseUnit = line.effectiveBaseUnitType()
            obj.put("lineId", line.lineId)
            obj.put("productId", line.productId)
            obj.put("productName", line.productName)
            obj.put("unitType", line.unitType)
            obj.put("baseUnitType", baseUnit)
            obj.put("unitMultiplier", mult)
            obj.put("sentQty", roundQty(line.sentQty))
            obj.put("receivedQty", roundQty(line.receivedQty))
            obj.put("shortQty", roundQty(line.shortQty))
            obj.put("baseSentQty", roundQty(line.effectiveBaseSentQty()))
            obj.put("baseReceivedQty", roundQty(line.effectiveBaseReceivedQty()))
            obj.put("baseShortQty", roundQty(line.effectiveBaseShortQty()))
            obj.put("unitPrice", preserveUnitPrice(line.unitPrice))
            obj.put("sentTotal", roundMoney(line.sentTotal))
            obj.put("receivedTotal", roundMoney(line.receivedTotal))
            obj.put("shortTotal", roundMoney(line.shortTotal))
            arr.put(obj)
        }
        return arr.toString()
    }

    fun itemsFromJson(raw: String?): List<StockTransferItemLine> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw.trim())
            val out = ArrayList<StockTransferItemLine>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lineId = obj.optString("lineId").trim().ifBlank { "line_$i" }
                val productId = obj.optString("productId").trim()
                val productName = obj.optString("productName").trim()
                val unitType = obj.optString("unitType").trim().ifBlank { "pcs" }
                val baseUnitType = obj.optString("baseUnitType").trim().ifBlank { unitType }
                val unitMultiplier = preserveMultiplier(obj.optDouble("unitMultiplier", 1.0))
                val sentQty = roundQty(obj.optDouble("sentQty", 0.0))
                val receivedQty = roundQty(obj.optDouble("receivedQty", sentQty))
                val unitPrice = preserveUnitPrice(obj.optDouble("unitPrice", 0.0).coerceAtLeast(0.0))
                val shortQty = roundQty((obj.optDouble("shortQty", sentQty - receivedQty)).coerceAtLeast(0.0))
                val baseSentQty = if (obj.has("baseSentQty") && !obj.isNull("baseSentQty")) {
                    roundQty(obj.optDouble("baseSentQty", 0.0))
                } else {
                    calculateBaseQty(sentQty, unitMultiplier)
                }
                val baseReceivedQty = if (obj.has("baseReceivedQty") && !obj.isNull("baseReceivedQty")) {
                    roundQty(obj.optDouble("baseReceivedQty", 0.0))
                } else {
                    calculateBaseQty(receivedQty, unitMultiplier)
                }
                val baseShortQty = if (obj.has("baseShortQty") && !obj.isNull("baseShortQty")) {
                    roundQty(obj.optDouble("baseShortQty", 0.0))
                } else {
                    calculateBaseQty(shortQty, unitMultiplier)
                }
                val sentTotal = if (obj.has("sentTotal") && !obj.isNull("sentTotal")) {
                    roundMoney(obj.optDouble("sentTotal", 0.0))
                } else {
                    calculateLineTotal(sentQty, unitPrice)
                }
                val receivedTotal = if (obj.has("receivedTotal") && !obj.isNull("receivedTotal")) {
                    roundMoney(obj.optDouble("receivedTotal", 0.0))
                } else {
                    calculateLineTotalFromBaseQty(baseReceivedQty, unitMultiplier, unitPrice)
                }
                val shortTotal = if (obj.has("shortTotal") && !obj.isNull("shortTotal")) {
                    roundMoney(obj.optDouble("shortTotal", 0.0))
                } else {
                    calculateLineTotalFromBaseQty(baseShortQty, unitMultiplier, unitPrice)
                }
                out += StockTransferItemLine(
                    lineId = lineId,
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
                    sentTotal = sentTotal,
                    receivedTotal = receivedTotal,
                    shortTotal = shortTotal
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun validateDraftLinesAgainstStock(
        draftLines: List<StockTransferItemLine>,
        productsById: Map<String, Product>
    ): String? {
        if (draftLines.isEmpty()) return "Add at least one item to transfer."
        val requestedByProduct = linkedMapOf<String, Double>()
        for (line in draftLines) {
            if (line.productId.isBlank()) return "Invalid product selected."
            val product = productsById[line.productId]
                ?: return "Product '${line.productName}' was not found."
            val qty = roundQty(line.sentQty)
            if (qty <= QTY_EPS) {
                return "Quantity for ${line.productName} must be greater than 0."
            }
            val effectiveUnit = line.unitType.trim().ifBlank { product.unitType.ifBlank { "pcs" } }
            val multiplier = preserveMultiplier(
                if (abs(line.unitMultiplier - 1.0) > 1e-4) line.unitMultiplier
                else resolveUnitMultiplier(product, effectiveUnit)
            )
            if (!StockOutAccountingHelper.allowsDecimalQuantity(effectiveUnit) &&
                abs(qty - qty.toLong()) > 1e-4
            ) {
                return "Whole numbers only for ${line.productName} ($effectiveUnit)."
            }
            val baseReq = calculateBaseQty(qty, multiplier)
            if (!StockOutAccountingHelper.allowsDecimalQuantity(product.unitType) &&
                abs(baseReq - baseReq.toLong()) > 1e-4
            ) {
                return "Whole ${product.unitType} required for ${line.productName}."
            }
            if (line.unitPrice < 0.0) {
                return "Unit price for ${line.productName} cannot be negative."
            }
            requestedByProduct[line.productId] = roundQty((requestedByProduct[line.productId] ?: 0.0) + baseReq)
        }
        for ((productId, totalReq) in requestedByProduct) {
            val product = productsById[productId] ?: continue
            val available = roundQty(product.currentStock.coerceAtLeast(0.0))
            if (totalReq > available + 1e-4) {
                val pName = product.nameEn.ifBlank { product.nameBn }.ifBlank { "Product" }
                val baseLabel = shortBaseUnitLabel(product.unitType)
                return "Insufficient stock for $pName (requested ${StockOutAccountingHelper.formatCleanQty(totalReq)} $baseLabel, available ${StockOutAccountingHelper.formatCleanQty(available)} $baseLabel)."
            }
        }
        return null
    }

    fun computeShop2AccountSummary(
        transfers: List<StockTransfer>,
        payments: List<Shop2Payment>,
        shortages: List<Shop2ShortageItem>,
        charges: List<Shop2Charge> = emptyList()
    ): Shop2AccountSummary {
        val activeTransfers = transfers.filter { !it.isDeleted }.distinctBy { it.id }
        val activePayments = payments.filter { !it.isDeleted && !it.isReversed }.distinctBy { it.id }
        val activeShortages = shortages.filter { !it.isDeleted }.distinctBy { it.id }
        val activeCharges = charges.filter { !it.isDeleted && !it.isReversed }.distinctBy { it.id }

        val inTransit = activeTransfers.filter { it.status.equals(StockTransferStatus.IN_TRANSIT, ignoreCase = true) }
        val received = activeTransfers.filter { it.status.equals(StockTransferStatus.RECEIVED, ignoreCase = true) }
        val cancelled = activeTransfers.filter { it.status.equals(StockTransferStatus.CANCELLED, ignoreCase = true) }

        val totalSentValue = roundMoney(inTransit.sumOf { it.sentTotalAmount } + received.sumOf { it.sentTotalAmount })
        val totalReceivedCharged = roundMoney(received.sumOf { it.receivedTotalAmount.coerceAtLeast(0.0) })
        val totalOpeningDue = roundMoney(
            activeCharges.filter { it.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true) }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val totalMoneyGiven = roundMoney(
            activeCharges.filter { it.entryKind.equals(Shop2ChargeKind.CASH_GIVEN, ignoreCase = true) }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val totalPaidCash = roundMoney(
            activePayments.filter { it.paymentMode.equals(Shop2PaymentMode.CASH, ignoreCase = true) }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val totalPaidUpi = roundMoney(
            activePayments.filter { it.paymentMode.equals(Shop2PaymentMode.UPI, ignoreCase = true) }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val totalValidPayments = roundMoney(totalPaidCash + totalPaidUpi)
        val netBalance = roundMoney(totalOpeningDue + totalReceivedCharged + totalMoneyGiven - totalValidPayments)

        val pendingShorts = activeShortages.filter {
            it.resolutionStatus.equals(Shop2ShortageResolution.PENDING, ignoreCase = true) && it.shortQty > 0.0005
        }

        return Shop2AccountSummary(
            totalSentValue = totalSentValue,
            totalReceivedCharged = totalReceivedCharged,
            totalOpeningDue = totalOpeningDue,
            totalMoneyGiven = totalMoneyGiven,
            totalPaidCash = totalPaidCash,
            totalPaidUpi = totalPaidUpi,
            totalValidPayments = totalValidPayments,
            netBalance = netBalance,
            inTransitCount = inTransit.size,
            inTransitValue = roundMoney(inTransit.sumOf { it.sentTotalAmount.coerceAtLeast(0.0) }),
            receivedCount = received.size,
            cancelledCount = cancelled.size,
            pendingShortagesCount = pendingShorts.size,
            pendingShortageValue = roundMoney(pendingShorts.sumOf { it.lossAmount.coerceAtLeast(0.0) })
        )
    }

    /**
     * Finalizes received quantities & generates Short/Damaged records for any shortfall.
     * Enforces `0 <= receivedQty <= sentQty` on every item line.
     */
    fun buildReceiveDraftResult(
        transfer: StockTransfer,
        receivedQtyByLineId: Map<String, Double>,
        nowMs: Long = System.currentTimeMillis(),
        receivedBaseQtyByLineId: Map<String, Double> = emptyMap()
    ): ReceiveTransferDraftResult {
        val sourceLines = itemsFromJson(transfer.itemsJson)
        if (sourceLines.isEmpty()) {
            return ReceiveTransferDraftResult(
                finalizedLines = emptyList(),
                receivedTotalAmount = 0.0,
                shortTotalAmount = 0.0,
                shortages = emptyList(),
                isValid = false,
                errorMessage = "Transfer has no items."
            )
        }

        val finalized = ArrayList<StockTransferItemLine>(sourceLines.size)
        val shortages = mutableListOf<Shop2ShortageItem>()
        var receivedSum = 0.0
        var shortSum = 0.0

        for (line in sourceLines) {
            val multiplier = line.effectiveUnitMultiplier()
            val baseUnit = line.effectiveBaseUnitType()
            val baseSentQty = line.effectiveBaseSentQty()
            val hasExplicitBase = receivedBaseQtyByLineId.containsKey(line.lineId)

            val clampedUnitRec: Double
            val unitShortQty: Double
            val clampedBaseRec: Double
            val baseShortQty: Double
            val sentTotal = calculateLineTotal(line.sentQty, line.unitPrice)
            val recTotal: Double

            if (hasExplicitBase) {
                val rawBaseRec = receivedBaseQtyByLineId[line.lineId] ?: baseSentQty
                val recBaseQty = roundQty(rawBaseRec)
                if (rawBaseRec < -0.0001) {
                    return ReceiveTransferDraftResult(
                        finalizedLines = emptyList(),
                        receivedTotalAmount = 0.0,
                        shortTotalAmount = 0.0,
                        shortages = emptyList(),
                        isValid = false,
                        errorMessage = "Received quantity for ${line.productName} cannot be negative."
                    )
                }
                if (recBaseQty > baseSentQty + 1e-4) {
                    return ReceiveTransferDraftResult(
                        finalizedLines = emptyList(),
                        receivedTotalAmount = 0.0,
                        shortTotalAmount = 0.0,
                        shortages = emptyList(),
                        isValid = false,
                        errorMessage = "Received quantity for ${line.productName} cannot exceed sent quantity (${formatLineQtyDisplay(line.sentQty, line)})."
                    )
                }
                if (!StockOutAccountingHelper.allowsDecimalQuantity(baseUnit) &&
                    abs(recBaseQty - recBaseQty.toLong()) > 1e-4
                ) {
                    return ReceiveTransferDraftResult(
                        finalizedLines = emptyList(),
                        receivedTotalAmount = 0.0,
                        shortTotalAmount = 0.0,
                        shortages = emptyList(),
                        isValid = false,
                        errorMessage = "Whole numbers only for ${line.productName} ($baseUnit)."
                    )
                }

                clampedBaseRec = min(recBaseQty, baseSentQty)
                baseShortQty = roundQty((baseSentQty - clampedBaseRec).coerceAtLeast(0.0))
                clampedUnitRec = if (abs(multiplier - 1.0) <= 1e-4) {
                    clampedBaseRec
                } else {
                    roundQty(clampedBaseRec / multiplier)
                }
                unitShortQty = if (abs(multiplier - 1.0) <= 1e-4) {
                    baseShortQty
                } else {
                    roundQty((line.sentQty - clampedUnitRec).coerceAtLeast(0.0))
                }
                recTotal = calculateLineTotalFromBaseQty(clampedBaseRec, multiplier, line.unitPrice)
            } else {
                val rawRec = receivedQtyByLineId[line.lineId] ?: line.sentQty
                val recQty = roundQty(rawRec)
                if (rawRec < -0.0001) {
                    return ReceiveTransferDraftResult(
                        finalizedLines = emptyList(),
                        receivedTotalAmount = 0.0,
                        shortTotalAmount = 0.0,
                        shortages = emptyList(),
                        isValid = false,
                        errorMessage = "Received quantity for ${line.productName} cannot be negative."
                    )
                }
                if (recQty > line.sentQty + 1e-4) {
                    return ReceiveTransferDraftResult(
                        finalizedLines = emptyList(),
                        receivedTotalAmount = 0.0,
                        shortTotalAmount = 0.0,
                        shortages = emptyList(),
                        isValid = false,
                        errorMessage = "Received quantity for ${line.productName} cannot exceed sent quantity (${formatLineQtyDisplay(line.sentQty, line)})."
                    )
                }
                if (!StockOutAccountingHelper.allowsDecimalQuantity(line.unitType) &&
                    abs(recQty - recQty.toLong()) > 1e-4
                ) {
                    return ReceiveTransferDraftResult(
                        finalizedLines = emptyList(),
                        receivedTotalAmount = 0.0,
                        shortTotalAmount = 0.0,
                        shortages = emptyList(),
                        isValid = false,
                        errorMessage = "Whole numbers only for ${line.productName} (${line.unitType})."
                    )
                }

                clampedUnitRec = min(recQty, line.sentQty)
                unitShortQty = roundQty((line.sentQty - clampedUnitRec).coerceAtLeast(0.0))
                clampedBaseRec = calculateBaseQty(clampedUnitRec, multiplier)
                baseShortQty = roundQty((baseSentQty - clampedBaseRec).coerceAtLeast(0.0))
                recTotal = calculateLineTotal(clampedUnitRec, line.unitPrice)
            }

            val shortTotal = roundMoney((sentTotal - recTotal).coerceAtLeast(0.0))
            receivedSum += recTotal
            shortSum += shortTotal

            finalized += line.copy(
                baseUnitType = baseUnit,
                unitMultiplier = multiplier,
                receivedQty = clampedUnitRec,
                shortQty = unitShortQty,
                baseSentQty = baseSentQty,
                baseReceivedQty = clampedBaseRec,
                baseShortQty = baseShortQty,
                sentTotal = sentTotal,
                receivedTotal = recTotal,
                shortTotal = shortTotal
            )

            if (baseShortQty > 0.0005) {
                val baseUnitPrice = resolveBaseUnitPrice(line.unitPrice, multiplier)
                shortages += Shop2ShortageItem(
                    id = shortageIdForLine(transfer.id, line.lineId),
                    transferId = transfer.id,
                    transferNumber = transfer.transferNumber,
                    productId = line.productId,
                    productName = line.productName,
                    unitType = baseUnit,
                    sentQty = baseSentQty,
                    receivedQty = clampedBaseRec,
                    shortQty = baseShortQty,
                    unitPrice = baseUnitPrice,
                    lossAmount = shortTotal,
                    resolutionStatus = Shop2ShortageResolution.PENDING,
                    resolutionNote = "",
                    linkedStockOutId = "",
                    resolvedAt = 0L,
                    resolvedByName = "",
                    createdAt = nowMs,
                    updatedAt = nowMs,
                    isDeleted = false,
                    deletedAt = 0L,
                    needsSync = true
                )
            }
        }

        return ReceiveTransferDraftResult(
            finalizedLines = finalized,
            receivedTotalAmount = roundMoney(receivedSum),
            shortTotalAmount = roundMoney(shortSum),
            shortages = shortages,
            isValid = true
        )
    }

    /**
     * Automatically consumes Shop 2's pre-existing [advanceAvailable] FIRST before charging Cash/UPI or leaving Credit Due.
     */
    fun computeAdvanceFirstSettlement(
        billTotal: Double,
        advanceAvailable: Double,
        option: Shop2ReceivePaymentOption,
        partPayAmountInput: Double = 0.0
    ): AdvanceFirstSettlementPlan {
        val safeBill = roundMoney(billTotal.coerceAtLeast(0.0))
        val safeAdvance = roundMoney(advanceAvailable.coerceAtLeast(0.0))
        val advanceApplied = roundMoney(min(safeBill, safeAdvance))
        val remaining = roundMoney((safeBill - advanceApplied).coerceAtLeast(0.0))

        if (remaining <= 0.005) {
            return AdvanceFirstSettlementPlan(
                billTotal = safeBill,
                advanceAvailable = safeAdvance,
                advanceApplied = advanceApplied,
                remainingPayable = 0.0,
                cashPaid = 0.0,
                upiPaid = 0.0,
                creditDue = 0.0,
                paymentChoiceKey = Shop2ReceivePaymentOption.ADVANCE_ONLY.key,
                isValid = true
            )
        }

        return when (option) {
            Shop2ReceivePaymentOption.ADVANCE_ONLY -> AdvanceFirstSettlementPlan(
                billTotal = safeBill,
                advanceAvailable = safeAdvance,
                advanceApplied = advanceApplied,
                remainingPayable = remaining,
                cashPaid = 0.0,
                upiPaid = 0.0,
                creditDue = remaining,
                paymentChoiceKey = Shop2ReceivePaymentOption.CREDIT.key,
                isValid = true
            )
            Shop2ReceivePaymentOption.CASH -> AdvanceFirstSettlementPlan(
                billTotal = safeBill,
                advanceAvailable = safeAdvance,
                advanceApplied = advanceApplied,
                remainingPayable = remaining,
                cashPaid = remaining,
                upiPaid = 0.0,
                creditDue = 0.0,
                paymentChoiceKey = option.key,
                isValid = true
            )
            Shop2ReceivePaymentOption.UPI -> AdvanceFirstSettlementPlan(
                billTotal = safeBill,
                advanceAvailable = safeAdvance,
                advanceApplied = advanceApplied,
                remainingPayable = remaining,
                cashPaid = 0.0,
                upiPaid = remaining,
                creditDue = 0.0,
                paymentChoiceKey = option.key,
                isValid = true
            )
            Shop2ReceivePaymentOption.CREDIT -> AdvanceFirstSettlementPlan(
                billTotal = safeBill,
                advanceAvailable = safeAdvance,
                advanceApplied = advanceApplied,
                remainingPayable = remaining,
                cashPaid = 0.0,
                upiPaid = 0.0,
                creditDue = remaining,
                paymentChoiceKey = option.key,
                isValid = true
            )
            Shop2ReceivePaymentOption.PART_CASH,
            Shop2ReceivePaymentOption.PART_UPI -> {
                val safePart = roundMoney(partPayAmountInput)
                if (safePart <= 0.005) {
                    return AdvanceFirstSettlementPlan(
                        billTotal = safeBill,
                        advanceAvailable = safeAdvance,
                        advanceApplied = advanceApplied,
                        remainingPayable = remaining,
                        cashPaid = 0.0,
                        upiPaid = 0.0,
                        creditDue = remaining,
                        paymentChoiceKey = option.key,
                        isValid = false,
                        errorMessage = "Enter a part payment amount greater than ₹0."
                    )
                }
                if (safePart > remaining + 0.005) {
                    return AdvanceFirstSettlementPlan(
                        billTotal = safeBill,
                        advanceAvailable = safeAdvance,
                        advanceApplied = advanceApplied,
                        remainingPayable = remaining,
                        cashPaid = 0.0,
                        upiPaid = 0.0,
                        creditDue = remaining,
                        paymentChoiceKey = option.key,
                        isValid = false,
                        errorMessage = "Part payment cannot exceed remaining payable ₹${formatRupees(remaining)}."
                    )
                }
                val creditPart = roundMoney((remaining - safePart).coerceAtLeast(0.0))
                val cashPart = if (option == Shop2ReceivePaymentOption.PART_CASH) safePart else 0.0
                val upiPart = if (option == Shop2ReceivePaymentOption.PART_UPI) safePart else 0.0
                AdvanceFirstSettlementPlan(
                    billTotal = safeBill,
                    advanceAvailable = safeAdvance,
                    advanceApplied = advanceApplied,
                    remainingPayable = remaining,
                    cashPaid = cashPart,
                    upiPaid = upiPart,
                    creditDue = creditPart,
                    paymentChoiceKey = option.key,
                    isValid = true
                )
            }
        }
    }

    /**
     * Restores [restoreQty] back into existing [batches] when a transfer is cancelled before receiving
     * or a Short/Damaged item is returned to stock. Adds qty back to the earliest dated (or first) batch.
     */
    fun restoreToBatches(
        batches: List<ProductBatch>,
        restoreQty: Double
    ): List<ProductBatch> {
        val cleanQty = roundQty(restoreQty)
        if (cleanQty <= 0.0005 || batches.isEmpty()) return emptyList()
        val ordered = ExpiryBatchFefoEngine.sortBatchesFefo(batches)
        val target = ordered.firstOrNull() ?: return emptyList()
        return listOf(
            target.copy(
                quantity = roundQty(target.quantity + cleanQty),
                needsSync = true
            )
        )
    }

    fun chargeSourceLabel(sourcePocket: String, isBn: Boolean): String {
        return when (sourcePocket.trim().uppercase(Locale.ROOT)) {
            Shop2ChargeSource.DRAWER -> if (isBn) "দৈনিক গাল্লা ড্রয়ার" else "Daily Galla Drawer"
            Shop2ChargeSource.BANK -> if (isBn) "UPI / ব্যাংক" else "UPI / Bank"
            Shop2ChargeSource.RESERVE -> if (isBn) "ক্যাশ রিজার্ভ" else "Cash Reserve"
            Shop2ChargeSource.OUTSIDE -> if (isBn) "বাইরের / ব্যক্তিগত টাকা" else "Outside / Personal"
            else -> if (isBn) "আগের হিসাব" else "Opening Ledger"
        }
    }

    fun buildShop2HistoryTimeline(
        transfers: List<StockTransfer>,
        payments: List<Shop2Payment>,
        shortages: List<Shop2ShortageItem>,
        charges: List<Shop2Charge>,
        shop2Name: String = "Shop 2",
        isBn: Boolean = false
    ): List<Shop2HistoryEntry> {
        val targetShop = shop2Name.trim().ifBlank { if (isBn) "দোকান ২" else "Shop 2" }
        val entries = mutableListOf<Shop2HistoryEntry>()

        for (t in transfers.filter { !it.isDeleted }.distinctBy { it.id }) {
            val lines = itemsFromJson(t.itemsJson)
            val countWord = if (lines.size == 1) {
                if (isBn) "১টি আইটেম" else "1 item"
            } else {
                if (isBn) "${lines.size}টি আইটেম" else "${lines.size} items"
            }
            when (t.status.uppercase(Locale.ROOT)) {
                StockTransferStatus.RECEIVED -> {
                    val eventTs = t.receivedAt.takeIf { it > 0L } ?: t.createdAt
                    val shortPart = if (t.shortTotalAmount > 0.005) {
                        " • Short ₹${formatRupees(t.shortTotalAmount)}"
                    } else ""
                    entries += Shop2HistoryEntry(
                        id = "hist_tr_${t.id}",
                        type = Shop2HistoryEntryType.TRANSFER_RECEIVED,
                        timestampMs = eventTs,
                        title = if (isBn) "স্টক গৃহীত • ${t.transferNumber}" else "Stock Received • ${t.transferNumber}",
                        subtitle = "$countWord • ${t.staffName.ifBlank { targetShop }}$shortPart",
                        note = t.note.trim(),
                        signedDueDelta = roundMoney(t.receivedTotalAmount.coerceAtLeast(0.0)),
                        cashEffectLabel = if (t.shortTotalAmount > 0.005) "Short deducted" else "Inventory → $targetShop",
                        statusBadge = if (isBn) "গৃহীত" else "RECEIVED",
                        isInactiveOrReversed = false,
                        sourceTransfer = t
                    )
                }
                StockTransferStatus.CANCELLED -> {
                    val eventTs = t.cancelledAt.takeIf { it > 0L } ?: t.updatedAt.takeIf { it > 0L } ?: t.createdAt
                    entries += Shop2HistoryEntry(
                        id = "hist_tr_${t.id}",
                        type = Shop2HistoryEntryType.TRANSFER_CANCELLED,
                        timestampMs = eventTs,
                        title = if (isBn) "ট্রান্সফার বাতিল • ${t.transferNumber}" else "Transfer Cancelled • ${t.transferNumber}",
                        subtitle = "$countWord • Sent ₹${formatRupees(t.sentTotalAmount)} (Returned to stock)",
                        note = t.cancelReason.ifBlank { t.note }.trim(),
                        signedDueDelta = 0.0,
                        cashEffectLabel = if (isBn) "স্টক ফেরত" else "Stock Restored",
                        statusBadge = if (isBn) "বাতিল" else "CANCELLED",
                        isInactiveOrReversed = true,
                        sourceTransfer = t
                    )
                }
                else -> {
                    entries += Shop2HistoryEntry(
                        id = "hist_tr_${t.id}",
                        type = Shop2HistoryEntryType.TRANSFER_SENT,
                        timestampMs = t.createdAt,
                        title = if (isBn) "পথে আছে (In Transit) • ${t.transferNumber}" else "Stock Sent (In Transit) • ${t.transferNumber}",
                        subtitle = "$countWord • Value ₹${formatRupees(t.sentTotalAmount)} (Pending receive)",
                        note = t.note.trim(),
                        signedDueDelta = 0.0,
                        cashEffectLabel = if (isBn) "রিসিভ বাকি" else "Awaiting Receive",
                        statusBadge = if (isBn) "পথে" else "IN TRANSIT",
                        isInactiveOrReversed = false,
                        sourceTransfer = t
                    )
                }
            }
        }

        for (p in payments.filter { !it.isDeleted }.distinctBy { it.id }) {
            val isCash = p.paymentMode.equals(Shop2PaymentMode.CASH, ignoreCase = true)
            val kindText = when (p.paymentKind) {
                Shop2PaymentKind.AT_RECEIVE -> if (isBn) "রিসিভের সময়" else "At Receive"
                Shop2PaymentKind.ADVANCE -> if (isBn) "অগ্রিম জমা" else "Advance In"
                else -> if (isBn) "বাকি পরিশোধ" else "Due Settlement"
            }
            val refText = p.transferNumber.trim().takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            val pocketLabel = if (isCash) {
                if (isBn) "+গাল্লা ড্রয়ার" else "+Galla Drawer"
            } else {
                if (isBn) "+ব্যাংক/UPI" else "+Bank / UPI"
            }
            entries += Shop2HistoryEntry(
                id = "hist_pay_${p.id}",
                type = Shop2HistoryEntryType.PAYMENT_IN,
                timestampMs = p.datetime,
                title = if (isBn) "$targetShop পেমেন্ট ($kindText)" else "Payment from $targetShop ($kindText)",
                subtitle = "${p.paymentMode}$refText • ${p.staffName.ifBlank { "Staff" }}",
                note = if (p.isReversed) "Reversed: ${p.reverseReason}".trim() else p.note.trim(),
                signedDueDelta = if (p.isReversed) 0.0 else -roundMoney(p.amount.coerceAtLeast(0.0)),
                cashEffectLabel = if (p.isReversed) (if (isBn) "বাতিল" else "Reversed") else pocketLabel,
                statusBadge = if (p.isReversed) (if (isBn) "রিভার্সড" else "REVERSED") else p.paymentMode,
                isInactiveOrReversed = p.isReversed,
                sourcePayment = p
            )
        }

        for (c in charges.filter { !it.isDeleted }.distinctBy { it.id }) {
            val isOpening = c.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true)
            val pocketLabel = chargeSourceLabel(c.sourcePocket, isBn)
            val cashTag = when (c.sourcePocket.trim().uppercase(Locale.ROOT)) {
                Shop2ChargeSource.DRAWER -> if (isBn) "-গাল্লা ড্রয়ার" else "-Galla Drawer"
                Shop2ChargeSource.BANK -> if (isBn) "-UPI/ব্যাংক" else "-Bank / UPI"
                Shop2ChargeSource.RESERVE -> if (isBn) "-ক্যাশ রিজার্ভ" else "-Cash Reserve"
                Shop2ChargeSource.OUTSIDE -> if (isBn) "বাইরের নগদ" else "Outside Cash"
                else -> if (isBn) "নগদ পরিবর্তন নেই" else "No Cash Change"
            }
            entries += Shop2HistoryEntry(
                id = "hist_chg_${c.id}",
                type = if (isOpening) Shop2HistoryEntryType.OPENING_DUE else Shop2HistoryEntryType.CASH_GIVEN,
                timestampMs = c.datetime,
                title = if (isOpening) {
                    if (isBn) "আগের বকেয়া (Opening Due)" else "Previous / Opening Due"
                } else {
                    if (isBn) "$targetShop-কে টাকা দেওয়া" else "Money Given to $targetShop"
                },
                subtitle = if (isOpening) {
                    "${c.staffName.ifBlank { "Owner" }} • Opening Balance"
                } else {
                    "$pocketLabel • ${c.staffName.ifBlank { "Staff" }}"
                },
                note = if (c.isReversed) "Reversed: ${c.reverseReason}".trim() else c.note.trim(),
                signedDueDelta = if (c.isReversed) 0.0 else roundMoney(c.amount.coerceAtLeast(0.0)),
                cashEffectLabel = if (c.isReversed) (if (isBn) "রিভার্সড" else "Reversed") else cashTag,
                statusBadge = if (c.isReversed) {
                    if (isBn) "রিভার্সড" else "REVERSED"
                } else if (isOpening) {
                    if (isBn) "আগের বাকি" else "OPENING DUE"
                } else {
                    pocketLabel
                },
                isInactiveOrReversed = c.isReversed,
                sourceCharge = c
            )
        }

        for (s in shortages.filter {
            !it.isDeleted && !it.resolutionStatus.equals(Shop2ShortageResolution.PENDING, ignoreCase = true)
        }.distinctBy { it.id }) {
            val eventTs = s.resolvedAt.takeIf { it > 0L } ?: s.updatedAt.takeIf { it > 0L } ?: s.createdAt
            val isReturned = s.resolutionStatus.equals(Shop2ShortageResolution.RETURNED_TO_STOCK, ignoreCase = true)
            entries += Shop2HistoryEntry(
                id = "hist_sh_${s.id}",
                type = Shop2HistoryEntryType.SHORTAGE_RESOLVED,
                timestampMs = eventTs,
                title = if (isBn) "ঘাটতি/নষ্ট সমাধান • ${s.productName}" else "Short/Dmg Resolved • ${s.productName}",
                subtitle = "${s.transferNumber} • ${StockOutAccountingHelper.formatCleanQty(s.shortQty)} ${s.unitType} (₹${formatRupees(s.lossAmount)})",
                note = s.resolutionNote.trim(),
                signedDueDelta = 0.0,
                cashEffectLabel = if (isReturned) {
                    if (isBn) "স্টকে ফেরত" else "Returned to Stock"
                } else {
                    if (isBn) "ক্ষতি লেখা হয়েছে" else "Written Off"
                },
                statusBadge = if (isReturned) {
                    if (isBn) "স্টকে ফেরত" else "RETURNED"
                } else {
                    if (isBn) "ক্ষতি (P&L)" else "WRITTEN OFF"
                },
                isInactiveOrReversed = false,
                sourceShortage = s
            )
        }

        val chrono = entries.sortedWith(compareBy<Shop2HistoryEntry> { it.timestampMs }.thenBy { it.id })
        var runningBalance = 0.0
        val withBalance = chrono.map { entry ->
            val affectsBalance = !entry.isInactiveOrReversed && (
                entry.type == Shop2HistoryEntryType.TRANSFER_RECEIVED ||
                    entry.type == Shop2HistoryEntryType.PAYMENT_IN ||
                    entry.type == Shop2HistoryEntryType.OPENING_DUE ||
                    entry.type == Shop2HistoryEntryType.CASH_GIVEN
                )
            if (affectsBalance) {
                runningBalance = roundMoney(runningBalance + entry.signedDueDelta)
                entry.copy(runningBalanceAfter = runningBalance)
            } else {
                entry.copy(runningBalanceAfter = null)
            }
        }
        return withBalance.sortedWith(compareByDescending<Shop2HistoryEntry> { it.timestampMs }.thenByDescending { it.id })
    }

    fun formatSingleTransferSlip(
        storeName: String,
        shop2Name: String,
        transfer: StockTransfer,
        accountSummary: Shop2AccountSummary? = null,
        isBn: Boolean = false
    ): String {
        val mainShop = storeName.trim().ifBlank { "Main Shop" }
        val targetShop = shop2Name.trim().ifBlank { "Shop 2" }
        val dateFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
        val lines = itemsFromJson(transfer.itemsJson)
        val sb = StringBuilder()
        sb.appendLine("*$mainShop → $targetShop*")
        sb.appendLine(if (isBn) "স্টক ট্রান্সফার স্লিপ" else "Stock Transfer Slip")
        sb.appendLine("${if (isBn) "চালান নং:" else "Transfer No:"} *${transfer.transferNumber}*")
        sb.appendLine("${if (isBn) "তারিখ:" else "Date:"} ${dateFmt.format(Date(transfer.createdAt))}")
        val statusText = when (transfer.status.uppercase(Locale.ROOT)) {
            StockTransferStatus.RECEIVED -> if (isBn) "গৃহীত (Received)" else "RECEIVED"
            StockTransferStatus.CANCELLED -> if (isBn) "বাতিল (Cancelled)" else "CANCELLED"
            else -> if (isBn) "পথে আছে (In Transit)" else "IN TRANSIT"
        }
        sb.appendLine("${if (isBn) "স্ট্যাটাস:" else "Status:"} $statusText")
        sb.appendLine("--------------------------------")
        lines.forEachIndexed { idx, line ->
            val isRec = transfer.status.equals(StockTransferStatus.RECEIVED, ignoreCase = true)
            if (isRec && line.effectiveBaseShortQty() > 0.0005) {
                val sentStr = formatLineQtyDisplay(line.sentQty, line, useBaseQty = line.effectiveBaseSentQty())
                val recStr = formatLineQtyDisplay(line.receivedQty, line, useBaseQty = line.effectiveBaseReceivedQty())
                val shortStr = formatShortQtyLabel(line)
                sb.appendLine("${idx + 1}. ${line.productName}")
                sb.appendLine("   Sent $sentStr • Rec $recStr ($shortStr) × ₹${formatUnitPrice(line.unitPrice)} = ₹${formatRupees(line.receivedTotal)}")
            } else {
                val qtyStr = if (isRec) {
                    formatLineQtyDisplay(line.receivedQty, line, useBaseQty = line.effectiveBaseReceivedQty())
                } else {
                    formatLineQtyDisplay(line.sentQty, line, useBaseQty = line.effectiveBaseSentQty())
                }
                val lineTot = if (isRec) line.receivedTotal else line.sentTotal
                sb.appendLine("${idx + 1}. ${line.productName} — $qtyStr × ₹${formatUnitPrice(line.unitPrice)} = ₹${formatRupees(lineTot)}")
            }
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("${if (isBn) "পাঠানো মোট:" else "Sent Value:"} ₹${formatRupees(transfer.sentTotalAmount)}")
        if (transfer.status.equals(StockTransferStatus.RECEIVED, ignoreCase = true)) {
            sb.appendLine("*${if (isBn) "গৃহীত বিল:" else "Received Bill:"} ₹${formatRupees(transfer.receivedTotalAmount)}*")
            if (transfer.shortTotalAmount > 0.005) {
                sb.appendLine("${if (isBn) "ঘাটতি/নষ্ট:" else "Short/Damaged:"} ₹${formatRupees(transfer.shortTotalAmount)}")
            }
            if (transfer.advanceAppliedAmount > 0.005) {
                sb.appendLine("${if (isBn) "অগ্রিম সমন্বয়:" else "Advance Applied:"} ₹${formatRupees(transfer.advanceAppliedAmount)}")
            }
            if (transfer.paidCashAmount > 0.005) {
                sb.appendLine("${if (isBn) "নগদ জমা:" else "Paid Cash:"} ₹${formatRupees(transfer.paidCashAmount)}")
            }
            if (transfer.paidUpiAmount > 0.005) {
                sb.appendLine("${if (isBn) "UPI জমা:" else "Paid UPI:"} ₹${formatRupees(transfer.paidUpiAmount)}")
            }
            if (transfer.creditDueAmount > 0.005) {
                sb.appendLine("${if (isBn) "বাকি (Credit):" else "Credit Due:"} ₹${formatRupees(transfer.creditDueAmount)}")
            }
        }
        if (transfer.note.isNotBlank()) {
            sb.appendLine("${if (isBn) "নোট:" else "Note:"} ${transfer.note.trim()}")
        }
        if (accountSummary != null) {
            sb.appendLine("--------------------------------")
            when {
                accountSummary.dueAmount > 0.005 ->
                    sb.appendLine("*${if (isBn) "মোট বাকি ($targetShop):" else "Current Net Due ($targetShop):"} ₹${formatRupees(accountSummary.dueAmount)}*")
                accountSummary.advanceLeft > 0.005 ->
                    sb.appendLine("*${if (isBn) "অগ্রিম জমা:" else "Advance Left:"} ₹${formatRupees(accountSummary.advanceLeft)}*")
                else ->
                    sb.appendLine("*${if (isBn) "হিসাব:" else "Account Balance:"} Settled (₹0)*")
            }
        }
        return sb.toString().trimEnd()
    }

    fun formatWhatsAppStatement(
        storeName: String,
        summary: Shop2AccountSummary,
        transfers: List<StockTransfer>,
        payments: List<Shop2Payment>,
        shortages: List<Shop2ShortageItem>,
        isBn: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        charges: List<Shop2Charge> = emptyList(),
        shop2Name: String = "Shop 2"
    ): String {
        val shopTitle = storeName.trim().ifBlank { "Main Shop" }
        val targetShop = shop2Name.trim().ifBlank { "Shop 2" }
        val dateFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("*$shopTitle → $targetShop*")
        sb.appendLine(if (isBn) "$targetShop স্টক ট্রান্সফার ও অ্যাকাউন্ট স্টেটমেন্ট" else "$targetShop Stock Transfer & Account Statement")
        sb.appendLine("${if (isBn) "তারিখ:" else "Date:"} ${dateFmt.format(Date(nowMs))}")
        sb.appendLine("--------------------------------")
        when {
            summary.dueAmount > 0.005 ->
                sb.appendLine("*${if (isBn) "মোট বাকি (Due):" else "Net Due from $targetShop:"} ₹${formatRupees(summary.dueAmount)}*")
            summary.advanceLeft > 0.005 ->
                sb.appendLine("*${if (isBn) "অগ্রিম জমা (Advance Left):" else "Advance Left:"} ₹${formatRupees(summary.advanceLeft)}*")
            else ->
                sb.appendLine("*${if (isBn) "অ্যাকাউন্ট হিসাব:" else "Account Balance:"} Settled (₹0)*")
        }
        if (summary.totalOpeningDue > 0.005) {
            sb.appendLine("${if (isBn) "আগের বকেয়া (Opening Due):" else "Opening Due:"} ₹${formatRupees(summary.totalOpeningDue)}")
        }
        sb.appendLine("${if (isBn) "মোট গৃহীত মাল:" else "Total Goods Received:"} ₹${formatRupees(summary.totalReceivedCharged)}")
        if (summary.totalMoneyGiven > 0.005) {
            sb.appendLine("${if (isBn) "$targetShop-কে দেওয়া টাকা:" else "Money Given Out:"} ₹${formatRupees(summary.totalMoneyGiven)}")
        }
        sb.appendLine("${if (isBn) "মোট পেমেন্ট (জমা):" else "Total Paid In:"} ₹${formatRupees(summary.totalValidPayments)} (Cash ₹${formatRupees(summary.totalPaidCash)} | UPI ₹${formatRupees(summary.totalPaidUpi)})")
        if (summary.inTransitCount > 0) {
            sb.appendLine("${if (isBn) "পথে আছে (In Transit):" else "In Transit:"} ${summary.inTransitCount} (₹${formatRupees(summary.inTransitValue)})")
        }
        if (summary.pendingShortagesCount > 0) {
            sb.appendLine("${if (isBn) "ঘাটতি/নষ্ট অপেক্ষমাণ:" else "Pending Short/Damaged:"} ${summary.pendingShortagesCount} items (₹${formatRupees(summary.pendingShortageValue)})")
        }

        val recentTransfers = transfers
            .filter { !it.isDeleted && it.status != StockTransferStatus.CANCELLED }
            .sortedByDescending { it.createdAt }
            .take(8)
        if (recentTransfers.isNotEmpty()) {
            sb.appendLine("--------------------------------")
            sb.appendLine(if (isBn) "*সাম্প্রতিক ট্রান্সফার:*" else "*Recent Transfers:*")
            for (t in recentTransfers) {
                val lines = itemsFromJson(t.itemsJson)
                val statusLabel = when (t.status) {
                    StockTransferStatus.RECEIVED -> "Received ₹${formatRupees(t.receivedTotalAmount)}"
                    StockTransferStatus.IN_TRANSIT -> "In Transit ₹${formatRupees(t.sentTotalAmount)}"
                    else -> t.status
                }
                val itemUnit = if (lines.size == 1) "item" else "items"
                sb.appendLine("• ${t.transferNumber} (${dateFmt.format(Date(t.createdAt))}) — $statusLabel [${lines.size} $itemUnit]")
            }
        }

        val recentCharges = charges
            .filter { !it.isDeleted && !it.isReversed }
            .sortedByDescending { it.datetime }
            .take(6)
        if (recentCharges.isNotEmpty()) {
            sb.appendLine("--------------------------------")
            sb.appendLine(if (isBn) "*আগের বকেয়া ও টাকা দেওয়া:*" else "*Opening Due & Cash Given:*")
            for (c in recentCharges) {
                val kind = if (c.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true)) {
                    "Opening Due"
                } else {
                    "Cash Given (${chargeSourceLabel(c.sourcePocket, isBn)})"
                }
                val notePart = c.note.trim().takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                sb.appendLine("• ₹${formatRupees(c.amount)} [$kind] — ${dateFmt.format(Date(c.datetime))}$notePart")
            }
        }

        val recentPayments = payments
            .filter { !it.isDeleted && !it.isReversed }
            .sortedByDescending { it.datetime }
            .take(8)
        if (recentPayments.isNotEmpty()) {
            sb.appendLine("--------------------------------")
            sb.appendLine(if (isBn) "*সাম্প্রতিক পেমেন্ট:*" else "*Recent Payments:*")
            for (p in recentPayments) {
                val notePart = p.note.trim().takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                sb.appendLine("• ₹${formatRupees(p.amount)} [${p.paymentMode}] — ${dateFmt.format(Date(p.datetime))}$notePart")
            }
        }

        val pendingList = shortages.filter {
            !it.isDeleted && it.resolutionStatus == Shop2ShortageResolution.PENDING
        }.take(6)
        if (pendingList.isNotEmpty()) {
            sb.appendLine("--------------------------------")
            sb.appendLine(if (isBn) "*অপেক্ষমাণ ঘাটতি/নষ্ট:*" else "*Pending Short/Damaged:*")
            for (s in pendingList) {
                sb.appendLine("• ${s.productName}: ${StockOutAccountingHelper.formatCleanQty(s.shortQty)} ${s.unitType} (₹${formatRupees(s.lossAmount)})")
            }
        }

        return sb.toString().trimEnd()
    }
}
