package com.example.util

import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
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

data class StockTransferItemLine(
    val lineId: String = UUID.randomUUID().toString(),
    val productId: String = "",
    val productName: String = "",
    val unitType: String = "pcs",
    val sentQty: Double = 0.0,
    val receivedQty: Double = 0.0,
    val shortQty: Double = 0.0,
    val unitPrice: Double = 0.0,
    val sentTotal: Double = 0.0,
    val receivedTotal: Double = 0.0,
    val shortTotal: Double = 0.0
)

data class Shop2AccountSummary(
    val totalSentValue: Double = 0.0,
    val totalReceivedCharged: Double = 0.0,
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

    fun roundQty(value: Double): Double {
        val r = round(value.coerceAtLeast(0.0) * 1000.0) / 1000.0
        return if (r < 0.0005) 0.0 else r
    }

    fun roundMoney(value: Double): Double = BillDiscountCalculator.round2(value)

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

    fun shortageIdForLine(transferId: String, lineId: String): String =
        "short_${transferId.trim()}_${lineId.trim()}"

    fun itemsToJson(items: List<StockTransferItemLine>): String {
        val arr = JSONArray()
        for (line in items) {
            val obj = JSONObject()
            obj.put("lineId", line.lineId)
            obj.put("productId", line.productId)
            obj.put("productName", line.productName)
            obj.put("unitType", line.unitType)
            obj.put("sentQty", roundQty(line.sentQty))
            obj.put("receivedQty", roundQty(line.receivedQty))
            obj.put("shortQty", roundQty(line.shortQty))
            obj.put("unitPrice", roundMoney(line.unitPrice))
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
                val sentQty = roundQty(obj.optDouble("sentQty", 0.0))
                val receivedQty = roundQty(obj.optDouble("receivedQty", sentQty))
                val unitPrice = roundMoney(obj.optDouble("unitPrice", 0.0).coerceAtLeast(0.0))
                val shortQty = roundQty((obj.optDouble("shortQty", sentQty - receivedQty)).coerceAtLeast(0.0))
                val sentTotal = roundMoney(obj.optDouble("sentTotal", sentQty * unitPrice))
                val receivedTotal = roundMoney(obj.optDouble("receivedTotal", receivedQty * unitPrice))
                val shortTotal = roundMoney(obj.optDouble("shortTotal", shortQty * unitPrice))
                out += StockTransferItemLine(
                    lineId = lineId,
                    productId = productId,
                    productName = productName,
                    unitType = unitType,
                    sentQty = sentQty,
                    receivedQty = receivedQty,
                    shortQty = shortQty,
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
            if (!StockOutAccountingHelper.allowsDecimalQuantity(product.unitType) &&
                abs(qty - qty.toLong()) > 1e-4
            ) {
                return "Whole numbers only for ${line.productName} (${product.unitType})."
            }
            if (line.unitPrice < 0.0) {
                return "Unit price for ${line.productName} cannot be negative."
            }
            requestedByProduct[line.productId] = roundQty((requestedByProduct[line.productId] ?: 0.0) + qty)
        }
        for ((productId, totalReq) in requestedByProduct) {
            val product = productsById[productId] ?: continue
            val available = roundQty(product.currentStock.coerceAtLeast(0.0))
            if (totalReq > available + 1e-4) {
                val pName = product.nameEn.ifBlank { product.nameBn }.ifBlank { "Product" }
                return "Insufficient stock for $pName (requested ${StockOutAccountingHelper.formatCleanQty(totalReq)}, available ${StockOutAccountingHelper.formatCleanQty(available)})."
            }
        }
        return null
    }

    fun computeShop2AccountSummary(
        transfers: List<StockTransfer>,
        payments: List<Shop2Payment>,
        shortages: List<Shop2ShortageItem>
    ): Shop2AccountSummary {
        val activeTransfers = transfers.filter { !it.isDeleted }.distinctBy { it.id }
        val activePayments = payments.filter { !it.isDeleted && !it.isReversed }.distinctBy { it.id }
        val activeShortages = shortages.filter { !it.isDeleted }.distinctBy { it.id }

        val inTransit = activeTransfers.filter { it.status.equals(StockTransferStatus.IN_TRANSIT, ignoreCase = true) }
        val received = activeTransfers.filter { it.status.equals(StockTransferStatus.RECEIVED, ignoreCase = true) }
        val cancelled = activeTransfers.filter { it.status.equals(StockTransferStatus.CANCELLED, ignoreCase = true) }

        val totalSentValue = roundMoney(inTransit.sumOf { it.sentTotalAmount } + received.sumOf { it.sentTotalAmount })
        val totalReceivedCharged = roundMoney(received.sumOf { it.receivedTotalAmount.coerceAtLeast(0.0) })
        val totalPaidCash = roundMoney(
            activePayments.filter { it.paymentMode.equals(Shop2PaymentMode.CASH, ignoreCase = true) }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val totalPaidUpi = roundMoney(
            activePayments.filter { it.paymentMode.equals(Shop2PaymentMode.UPI, ignoreCase = true) }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )
        val totalValidPayments = roundMoney(totalPaidCash + totalPaidUpi)
        val netBalance = roundMoney(totalReceivedCharged - totalValidPayments)

        val pendingShorts = activeShortages.filter {
            it.resolutionStatus.equals(Shop2ShortageResolution.PENDING, ignoreCase = true) && it.shortQty > 0.0005
        }

        return Shop2AccountSummary(
            totalSentValue = totalSentValue,
            totalReceivedCharged = totalReceivedCharged,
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
        nowMs: Long = System.currentTimeMillis()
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
                    errorMessage = "Received quantity for ${line.productName} cannot exceed sent quantity (${StockOutAccountingHelper.formatCleanQty(line.sentQty)})."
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

            val clampedRec = min(recQty, line.sentQty)
            val shortQty = roundQty((line.sentQty - clampedRec).coerceAtLeast(0.0))
            val sentTotal = roundMoney(line.sentQty * line.unitPrice)
            val recTotal = roundMoney(clampedRec * line.unitPrice)
            val shortTotal = roundMoney((sentTotal - recTotal).coerceAtLeast(0.0))

            receivedSum += recTotal
            shortSum += shortTotal

            finalized += line.copy(
                receivedQty = clampedRec,
                shortQty = shortQty,
                sentTotal = sentTotal,
                receivedTotal = recTotal,
                shortTotal = shortTotal
            )

            if (shortQty > 0.0005) {
                shortages += Shop2ShortageItem(
                    id = shortageIdForLine(transfer.id, line.lineId),
                    transferId = transfer.id,
                    transferNumber = transfer.transferNumber,
                    productId = line.productId,
                    productName = line.productName,
                    unitType = line.unitType,
                    sentQty = line.sentQty,
                    receivedQty = clampedRec,
                    shortQty = shortQty,
                    unitPrice = line.unitPrice,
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

    fun formatWhatsAppStatement(
        storeName: String,
        summary: Shop2AccountSummary,
        transfers: List<StockTransfer>,
        payments: List<Shop2Payment>,
        shortages: List<Shop2ShortageItem>,
        isBn: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val shopTitle = storeName.trim().ifBlank { "Main Shop" }
        val dateFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("*$shopTitle → Shop 2*")
        sb.appendLine(if (isBn) "দোকান ২ স্টক ট্রান্সফার ও অ্যাকাউন্ট স্টেটমেন্ট" else "Shop 2 Stock Transfer & Account Statement")
        sb.appendLine("${if (isBn) "তারিখ:" else "Date:"} ${dateFmt.format(Date(nowMs))}")
        sb.appendLine("--------------------------------")
        when {
            summary.dueAmount > 0.005 ->
                sb.appendLine("*${if (isBn) "মোট বাকি (Due):" else "Net Due from Shop 2:"} ₹${formatRupees(summary.dueAmount)}*")
            summary.advanceLeft > 0.005 ->
                sb.appendLine("*${if (isBn) "অগ্রিম জমা (Advance Left):" else "Advance Left:"} ₹${formatRupees(summary.advanceLeft)}*")
            else ->
                sb.appendLine("*${if (isBn) "অ্যাকাউন্ট হিসাব:" else "Account Balance:"} Settled (₹0)*")
        }
        sb.appendLine("${if (isBn) "মোট গৃহীত মাল:" else "Total Goods Received:"} ₹${formatRupees(summary.totalReceivedCharged)}")
        sb.appendLine("${if (isBn) "মোট পেমেন্ট:" else "Total Paid:"} ₹${formatRupees(summary.totalValidPayments)} (Cash ₹${formatRupees(summary.totalPaidCash)} | UPI ₹${formatRupees(summary.totalPaidUpi)})")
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
                sb.appendLine("• ${t.transferNumber} (${dateFmt.format(Date(t.createdAt))}) — $statusLabel [${lines.size} items]")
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
