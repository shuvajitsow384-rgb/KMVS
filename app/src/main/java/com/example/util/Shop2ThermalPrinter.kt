package com.example.util

import android.bluetooth.BluetoothDevice
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.StockTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

sealed interface Shop2PrintRequest {
    data class TransferSlip(val transfer: StockTransfer) : Shop2PrintRequest
    data class PaymentReceipt(val payment: Shop2Payment) : Shop2PrintRequest
    data class ChargeVoucher(val charge: Shop2Charge) : Shop2PrintRequest
    data class AccountStatement(
        val periodLabel: String,
        val searchQuery: String,
        val filteredEntries: List<Shop2HistoryEntry>
    ) : Shop2PrintRequest
}

/**
 * Renders 58mm (384px) and 80mm (576px) monochrome thermal bitmaps for Shop 2 Transfer Slips,
 * Payment Receipts, Opening Due / Cash Given Vouchers, and Filtered/Full Account Statements,
 * and streams them over Bluetooth via [ThermalPrintingService].
 */
object Shop2ThermalPrinter {

    private const val MAX_STATEMENT_ROWS = 40

    fun dialogTitle(request: Shop2PrintRequest, isAppBn: Boolean): String = when (request) {
        is Shop2PrintRequest.TransferSlip ->
            if (isAppBn) "ট্রান্সফার স্লিপ প্রিন্ট" else "Print Transfer Slip"
        is Shop2PrintRequest.PaymentReceipt ->
            if (isAppBn) "পেমেন্ট রসিদ প্রিন্ট" else "Print Payment Receipt"
        is Shop2PrintRequest.ChargeVoucher -> {
            val isOpening = request.charge.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true)
            if (isOpening) {
                if (isAppBn) "আগের বাকি স্লিপ প্রিন্ট" else "Print Opening Due Slip"
            } else {
                if (isAppBn) "টাকা দেওয়ার ভাউচার প্রিন্ট" else "Print Cash Given Slip"
            }
        }
        is Shop2PrintRequest.AccountStatement ->
            if (isAppBn) "দোকান ২ স্টেটমেন্ট প্রিন্ট" else "Print Shop 2 Statement"
    }

    fun requestSubtitle(request: Shop2PrintRequest, shop2Name: String, isAppBn: Boolean): String {
        val party = shop2Name.trim().ifBlank { if (isAppBn) "দোকান ২" else "Shop 2" }
        return when (request) {
            is Shop2PrintRequest.TransferSlip -> "$party • ${request.transfer.transferNumber}"
            is Shop2PrintRequest.PaymentReceipt -> "$party • ₹${StockTransferEngine.formatRupees(request.payment.amount)} (${request.payment.paymentMode})"
            is Shop2PrintRequest.ChargeVoucher -> "$party • ₹${StockTransferEngine.formatRupees(request.charge.amount)}"
            is Shop2PrintRequest.AccountStatement -> "$party • ${request.periodLabel}"
        }
    }

    fun dateFilterDisplayLabel(
        filter: Shop2DateFilter,
        customStartMs: Long?,
        customEndMs: Long?,
        isBn: Boolean
    ): String {
        return when (filter) {
            Shop2DateFilter.ALL -> if (isBn) "সব সময় (All Time)" else "All Time"
            Shop2DateFilter.TODAY -> if (isBn) "আজ (Today)" else "Today"
            Shop2DateFilter.LAST_7_DAYS -> if (isBn) "গত ৭ দিন (7 Days)" else "Last 7 Days"
            Shop2DateFilter.LAST_30_DAYS -> if (isBn) "গত ৩০ দিন (30 Days)" else "Last 30 Days"
            Shop2DateFilter.CUSTOM -> {
                val fmt = SimpleDateFormat("dd MMM yy", Locale.ENGLISH)
                if (customStartMs != null && customEndMs != null) {
                    "${fmt.format(Date(customStartMs))} - ${fmt.format(Date(customEndMs))}"
                } else {
                    if (isBn) "কাস্টম তারিখ" else "Custom Range"
                }
            }
        }
    }

    fun createBitmapForRequest(
        request: Shop2PrintRequest,
        summary: Shop2AccountSummary,
        shop2Name: String,
        shop2Phone: String,
        storeProfile: ReceiptStoreProfile,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        isBengali: Boolean = false,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        includeTearBarPreview: Boolean = false,
        previewFeedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM,
        nowMillis: Long = System.currentTimeMillis()
    ): Bitmap {
        return when (request) {
            is Shop2PrintRequest.TransferSlip -> createTransferSlipBitmap(
                transfer = request.transfer,
                summary = summary,
                shop2Name = shop2Name,
                shop2Phone = shop2Phone,
                storeProfile = storeProfile,
                width = width,
                isBengali = isBengali,
                darkness = darkness,
                includeTearBarPreview = includeTearBarPreview,
                previewFeedMm = previewFeedMm
            )
            is Shop2PrintRequest.PaymentReceipt -> createPaymentReceiptBitmap(
                payment = request.payment,
                summary = summary,
                shop2Name = shop2Name,
                shop2Phone = shop2Phone,
                storeProfile = storeProfile,
                width = width,
                isBengali = isBengali,
                darkness = darkness,
                includeTearBarPreview = includeTearBarPreview,
                previewFeedMm = previewFeedMm
            )
            is Shop2PrintRequest.ChargeVoucher -> createChargeVoucherBitmap(
                charge = request.charge,
                summary = summary,
                shop2Name = shop2Name,
                shop2Phone = shop2Phone,
                storeProfile = storeProfile,
                width = width,
                isBengali = isBengali,
                darkness = darkness,
                includeTearBarPreview = includeTearBarPreview,
                previewFeedMm = previewFeedMm
            )
            is Shop2PrintRequest.AccountStatement -> createAccountStatementBitmap(
                summary = summary,
                periodLabel = request.periodLabel,
                searchQuery = request.searchQuery,
                entries = request.filteredEntries,
                shop2Name = shop2Name,
                shop2Phone = shop2Phone,
                storeProfile = storeProfile,
                width = width,
                isBengali = isBengali,
                darkness = darkness,
                includeTearBarPreview = includeTearBarPreview,
                previewFeedMm = previewFeedMm,
                nowMillis = nowMillis
            )
        }
    }

    suspend fun printRequestOverBluetooth(
        device: BluetoothDevice,
        request: Shop2PrintRequest,
        summary: Shop2AccountSummary,
        shop2Name: String,
        shop2Phone: String,
        storeProfile: ReceiptStoreProfile,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        isBengali: Boolean = false,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        feedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: ThermalPrintingService.PaperFeedCommandMode = ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        speedMode: String = "SLOW"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val bitmap = try {
            createBitmapForRequest(
                request = request,
                summary = summary,
                shop2Name = shop2Name,
                shop2Phone = shop2Phone,
                storeProfile = storeProfile,
                width = width,
                isBengali = isBengali,
                darkness = darkness,
                includeTearBarPreview = false
            )
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        ThermalPrintingService.streamBitmapOverBluetooth(
            device = device,
            bitmap = bitmap,
            feedMm = feedMm,
            feedCommandMode = feedCommandMode,
            speedMode = speedMode,
            recycleInputBitmap = true
        )
    }

    // -------------------------------------------------------------------------
    // Transfer Slip
    // -------------------------------------------------------------------------

    fun createTransferSlipBitmap(
        transfer: StockTransfer,
        summary: Shop2AccountSummary,
        shop2Name: String,
        shop2Phone: String,
        storeProfile: ReceiptStoreProfile,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        isBengali: Boolean = false,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        includeTearBarPreview: Boolean = false,
        previewFeedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM
    ): Bitmap {
        val dateFmt = SimpleDateFormat("dd MMM yy, hh:mm a", Locale.ENGLISH)
        val lines = StockTransferEngine.itemsFromJson(transfer.itemsJson)
        val targetShop = shop2Name.trim().ifBlank { if (isBengali) "দোকান ২" else "Shop 2" }
        val cleanShop2Phone = shop2Phone.trim()
        val isReceived = transfer.status.equals(StockTransferStatus.RECEIVED, ignoreCase = true)
        val isCancelled = transfer.status.equals(StockTransferStatus.CANCELLED, ignoreCase = true)

        val statusLabel = when {
            isReceived -> if (isBengali) "গৃহীত (RECEIVED)" else "RECEIVED"
            isCancelled -> if (isBengali) "বাতিল (CANCELLED)" else "CANCELLED"
            else -> if (isBengali) "পথে আছে (IN TRANSIT)" else "IN TRANSIT"
        }

        return renderThermalCanvas(
            storeProfile = storeProfile,
            width = width,
            isBengali = isBengali,
            darkness = darkness,
            includeTearBarPreview = includeTearBarPreview,
            previewFeedMm = previewFeedMm
        ) { ctx ->
            val banner = if (isBengali) "স্টক ট্রান্সফার স্লিপ" else "STOCK TRANSFER SLIP"
            ctx.drawBanner(banner)
            ctx.drawDivider(thick = false)

            ctx.drawLeft(
                "${if (isBengali) "চালান:" else "Slip:"} ${transfer.transferNumber}",
                ctx.bodyBoldLeft
            )
            ctx.drawLeft(
                "${if (isBengali) "তারিখ:" else "Date:"} ${dateFmt.format(Date(transfer.createdAt))}",
                ctx.smallLeft
            )
            ctx.drawLeft(
                if (isBengali) "প্রেরক: মূল দোকান (Main Shop)" else "From: Main Shop",
                ctx.bodyBoldLeft
            )
            val partyLine = if (cleanShop2Phone.isNotBlank()) {
                "${if (isBengali) "প্রাপক:" else "To:"} $targetShop ($cleanShop2Phone)"
            } else {
                "${if (isBengali) "প্রাপক:" else "To:"} $targetShop"
            }
            ctx.drawLeft(partyLine, ctx.bodyBoldLeft)
            ctx.drawLeft(
                "${if (isBengali) "স্ট্যাটাস:" else "Status:"} $statusLabel",
                ctx.bodyBoldLeft
            )
            if (transfer.staffName.isNotBlank()) {
                ctx.drawLeft(
                    "${if (isBengali) "কর্মী:" else "By:"} ${transfer.staffName.trim()}",
                    ctx.smallLeft
                )
            }
            ctx.drawDivider(thick = true)

            if (lines.isEmpty()) {
                ctx.drawCentered(if (isBengali) "কোনো আইটেম নেই" else "No line items", ctx.bodyCenter)
            } else {
                ctx.drawLeftRight(
                    left = if (isBengali) "আইটেম (${lines.size}টি)" else "ITEMS (${lines.size})",
                    right = if (isBengali) "মোট" else "AMOUNT",
                    lp = ctx.bodyBoldLeft,
                    rp = ctx.bodyBoldRight
                )
                ctx.drawDivider(thick = false)

                lines.forEachIndexed { idx, item ->
                    ctx.drawLeft("${idx + 1}. ${item.productName}", ctx.itemNamePaint, extra = 3f)
                    val maxPriceDecimals = if (width == ThermalPrintingService.PaperWidth.WIDTH_58MM) {
                        StockTransferEngine.THERMAL_NARROW_UNIT_PRICE_DECIMALS
                    } else {
                        StockTransferEngine.MAX_UNIT_PRICE_DECIMALS
                    }
                    val unitPriceLabel = StockTransferEngine.formatUnitPrice(item.unitPrice, maxDecimals = maxPriceDecimals)
                    val baseShort = item.effectiveBaseShortQty()
                    val hasShort = isReceived && baseShort > 0.0005
                    val qtyDetail = if (hasShort) {
                        val sentStr = StockTransferEngine.formatLineQtyDisplay(
                            item.sentQty,
                            item,
                            useBaseQty = item.effectiveBaseSentQty()
                        )
                        val recStr = StockTransferEngine.formatLineQtyDisplay(
                            item.receivedQty,
                            item,
                            useBaseQty = item.effectiveBaseReceivedQty()
                        )
                        "S:$sentStr R:$recStr x ₹$unitPriceLabel"
                    } else {
                        val effQty = if (isReceived) item.receivedQty else item.sentQty
                        val effBase = if (isReceived) item.effectiveBaseReceivedQty() else item.effectiveBaseSentQty()
                        val effLabel = StockTransferEngine.formatLineQtyDisplay(effQty, item, useBaseQty = effBase)
                        "$effLabel x ₹$unitPriceLabel"
                    }
                    val lineAmt = if (isReceived) item.receivedTotal else item.sentTotal
                    ctx.drawLeftRight(
                        left = qtyDetail,
                        right = "₹${StockTransferEngine.formatRupees(lineAmt)}",
                        lp = ctx.smallLeft,
                        rp = ctx.bodyBoldRight,
                        extra = if (hasShort) 2f else if (idx < lines.lastIndex) 10f else 6f
                    )
                    if (hasShort) {
                        ctx.drawLeft(
                            StockTransferEngine.formatShortQtyLabel(item),
                            ctx.smallLeft,
                            extra = if (idx < lines.lastIndex) 10f else 6f
                        )
                    }
                }
            }

            ctx.drawDivider(thick = true)
            val totalsMatch = isReceived && abs(transfer.sentTotalAmount - transfer.receivedTotalAmount) < 0.005

            if (totalsMatch) {
                ctx.drawLeftRight(
                    left = if (isBengali) "ট্রান্সফার মোট" else "Transfer Total",
                    right = "₹${StockTransferEngine.formatRupees(transfer.receivedTotalAmount)}",
                    lp = ctx.heroLabelPaint,
                    rp = ctx.heroValuePaint,
                    extra = 6f
                )
            } else {
                ctx.drawLeftRight(
                    left = if (isBengali) "পাঠানো মূল্য" else "Sent Value",
                    right = "₹${StockTransferEngine.formatRupees(transfer.sentTotalAmount)}",
                    lp = ctx.bodyLeft,
                    rp = ctx.bodyBoldRight
                )
            }

            if (isReceived) {
                if (!totalsMatch) {
                    ctx.drawDivider(thick = false)
                    ctx.drawLeftRight(
                        left = if (isBengali) "গৃহীত বিল" else "CHARGED BILL",
                        right = "₹${StockTransferEngine.formatRupees(transfer.receivedTotalAmount)}",
                        lp = ctx.heroLabelPaint,
                        rp = ctx.heroValuePaint,
                        extra = 6f
                    )
                }
                if (transfer.shortTotalAmount > 0.005) {
                    ctx.drawLeftRight(
                        left = if (isBengali) "ঘাটতি / নষ্ট" else "Short / Damaged",
                        right = "₹${StockTransferEngine.formatRupees(transfer.shortTotalAmount)}",
                        lp = ctx.bodyLeft,
                        rp = ctx.bodyRight
                    )
                }
                if (transfer.advanceAppliedAmount > 0.005) {
                    ctx.drawLeftRight(
                        left = if (isBengali) "অগ্রিম সমন্বয়" else "Advance Applied",
                        right = "₹${StockTransferEngine.formatRupees(transfer.advanceAppliedAmount)}",
                        lp = ctx.bodyLeft,
                        rp = ctx.bodyRight
                    )
                }
                if (transfer.paidCashAmount > 0.005) {
                    ctx.drawLeftRight(
                        left = if (isBengali) "নগদ জমা" else "Paid Cash",
                        right = "₹${StockTransferEngine.formatRupees(transfer.paidCashAmount)}",
                        lp = ctx.bodyLeft,
                        rp = ctx.bodyRight
                    )
                }
                if (transfer.paidUpiAmount > 0.005) {
                    ctx.drawLeftRight(
                        left = if (isBengali) "UPI জমা" else "Paid UPI",
                        right = "₹${StockTransferEngine.formatRupees(transfer.paidUpiAmount)}",
                        lp = ctx.bodyLeft,
                        rp = ctx.bodyRight
                    )
                }
                if (transfer.creditDueAmount > 0.005) {
                    ctx.drawLeftRight(
                        left = if (isBengali) "বাকি (Credit)" else "Credit Due",
                        right = "₹${StockTransferEngine.formatRupees(transfer.creditDueAmount)}",
                        lp = ctx.bodyBoldLeft,
                        rp = ctx.bodyBoldRight
                    )
                }
            } else if (isCancelled && transfer.cancelReason.isNotBlank()) {
                ctx.drawLeft(
                    "${if (isBengali) "বাতিলের কারণ:" else "Cancel Reason:"} ${transfer.cancelReason.trim()}",
                    ctx.smallLeft
                )
            }

            if (transfer.note.isNotBlank()) {
                ctx.drawLeft("${if (isBengali) "নোট:" else "Note:"} ${transfer.note.trim()}", ctx.smallLeft)
            }

            ctx.drawAccountBalanceFooter(
                summary = summary,
                targetShop = targetShop,
                isBengali = isBengali,
                showTransferSignatures = true
            )
        }
    }

    // -------------------------------------------------------------------------
    // Payment Receipt (Money IN from Shop 2)
    // -------------------------------------------------------------------------

    fun createPaymentReceiptBitmap(
        payment: Shop2Payment,
        summary: Shop2AccountSummary,
        shop2Name: String,
        shop2Phone: String,
        storeProfile: ReceiptStoreProfile,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        isBengali: Boolean = false,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        includeTearBarPreview: Boolean = false,
        previewFeedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM
    ): Bitmap {
        val dateFmt = SimpleDateFormat("dd MMM yy, hh:mm a", Locale.ENGLISH)
        val targetShop = shop2Name.trim().ifBlank { if (isBengali) "দোকান ২" else "Shop 2" }
        val cleanPhone = shop2Phone.trim()
        val kindLabel = when (payment.paymentKind) {
            Shop2PaymentKind.AT_RECEIVE -> if (isBengali) "মাল রিসিভের সময়" else "At Receive"
            Shop2PaymentKind.ADVANCE -> if (isBengali) "অগ্রিম জমা" else "Advance In"
            else -> if (isBengali) "বাকি পরিশোধ" else "Due Settlement"
        }
        val pocketEffect = if (payment.paymentMode.equals(Shop2PaymentMode.CASH, ignoreCase = true)) {
            if (isBengali) "+গাল্লা ড্রয়ার" else "+Daily Galla Drawer"
        } else {
            if (isBengali) "+UPI / ব্যাংক" else "+UPI / Bank"
        }

        return renderThermalCanvas(
            storeProfile = storeProfile,
            width = width,
            isBengali = isBengali,
            darkness = darkness,
            includeTearBarPreview = includeTearBarPreview,
            previewFeedMm = previewFeedMm
        ) { ctx ->
            ctx.drawBanner(if (isBengali) "পেমেন্ট রসিদ (জমা)" else "PAYMENT RECEIPT")
            ctx.drawDivider(thick = false)

            ctx.drawLeftRight(
                left = if (isBengali) "তারিখ:" else "Date:",
                right = dateFmt.format(Date(payment.datetime)),
                lp = ctx.bodyBoldLeft,
                rp = ctx.smallRight
            )
            ctx.drawLeft(
                if (cleanPhone.isNotBlank()) {
                    "${if (isBengali) "প্রদানকারী:" else "From:"} $targetShop ($cleanPhone)"
                } else {
                    "${if (isBengali) "প্রদানকারী:" else "From:"} $targetShop"
                },
                ctx.bodyBoldLeft
            )
            ctx.drawLeftRight(
                left = if (isBengali) "ধরন:" else "Type:",
                right = kindLabel,
                lp = ctx.bodyLeft,
                rp = ctx.bodyBoldRight
            )
            ctx.drawLeftRight(
                left = if (isBengali) "মাধ্যম:" else "Mode:",
                right = "${payment.paymentMode} ($pocketEffect)",
                lp = ctx.bodyLeft,
                rp = ctx.bodyBoldRight
            )
            if (payment.transferNumber.isNotBlank()) {
                ctx.drawLeftRight(
                    left = if (isBengali) "চালান নং:" else "Transfer Ref:",
                    right = payment.transferNumber,
                    lp = ctx.bodyLeft,
                    rp = ctx.bodyRight
                )
            }
            if (payment.staffName.isNotBlank()) {
                ctx.drawLeft("${if (isBengali) "গ্রহণকারী:" else "Received By:"} ${payment.staffName}", ctx.smallLeft)
            }

            ctx.drawDivider(thick = true)
            ctx.drawLeftRight(
                left = if (isBengali) "জমা টাকা" else "RECEIVED",
                right = "₹${StockTransferEngine.formatRupees(payment.amount)}",
                lp = ctx.heroLabelPaint,
                rp = ctx.heroValuePaint,
                extra = 8f
            )
            if (payment.note.isNotBlank()) {
                ctx.drawLeft("${if (isBengali) "নোট:" else "Note:"} ${payment.note.trim()}", ctx.smallLeft)
            }

            ctx.drawAccountBalanceFooter(summary = summary, targetShop = targetShop, isBengali = isBengali)
        }
    }

    // -------------------------------------------------------------------------
    // Charge Voucher (Opening Due / Money Given OUT to Shop 2)
    // -------------------------------------------------------------------------

    fun createChargeVoucherBitmap(
        charge: Shop2Charge,
        summary: Shop2AccountSummary,
        shop2Name: String,
        shop2Phone: String,
        storeProfile: ReceiptStoreProfile,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        isBengali: Boolean = false,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        includeTearBarPreview: Boolean = false,
        previewFeedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM
    ): Bitmap {
        val dateFmt = SimpleDateFormat("dd MMM yy, hh:mm a", Locale.ENGLISH)
        val targetShop = shop2Name.trim().ifBlank { if (isBengali) "দোকান ২" else "Shop 2" }
        val cleanPhone = shop2Phone.trim()
        val isOpening = charge.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true)
        val sourceLabel = if (isOpening) {
            if (isBengali) "পুরনো বকেয়া হিসাব" else "Previous Balance Record"
        } else {
            StockTransferEngine.chargeSourceLabel(charge.sourcePocket, isBengali)
        }

        return renderThermalCanvas(
            storeProfile = storeProfile,
            width = width,
            isBengali = isBengali,
            darkness = darkness,
            includeTearBarPreview = includeTearBarPreview,
            previewFeedMm = previewFeedMm
        ) { ctx ->
            val banner = if (isOpening) {
                if (isBengali) "আগের বকেয়া স্লিপ" else "OPENING DUE SLIP"
            } else {
                if (isBengali) "নগদ টাকা দেওয়ার স্লিপ" else "CASH GIVEN VOUCHER"
            }
            ctx.drawBanner(banner)
            ctx.drawDivider(thick = false)

            ctx.drawLeftRight(
                left = if (isBengali) "তারিখ:" else "Date:",
                right = dateFmt.format(Date(charge.datetime)),
                lp = ctx.bodyBoldLeft,
                rp = ctx.smallRight
            )
            ctx.drawLeft(
                if (cleanPhone.isNotBlank()) {
                    "${if (isBengali) "হিসাব:" else "Party:"} $targetShop ($cleanPhone)"
                } else {
                    "${if (isBengali) "হিসাব:" else "Party:"} $targetShop"
                },
                ctx.bodyBoldLeft
            )
            ctx.drawLeftRight(
                left = if (isBengali) "উৎস:" else "Source:",
                right = sourceLabel,
                lp = ctx.bodyLeft,
                rp = ctx.bodyBoldRight
            )
            if (charge.staffName.isNotBlank()) {
                ctx.drawLeft("${if (isBengali) "লিখেছেন:" else "Recorded By:"} ${charge.staffName}", ctx.smallLeft)
            }

            ctx.drawDivider(thick = true)
            ctx.drawLeftRight(
                left = if (isOpening) {
                    if (isBengali) "আগের বাকি" else "OPENING DUE"
                } else {
                    if (isBengali) "দেওয়া টাকা" else "CASH GIVEN"
                },
                right = "₹${StockTransferEngine.formatRupees(charge.amount)}",
                lp = ctx.heroLabelPaint,
                rp = ctx.heroValuePaint,
                extra = 8f
            )
            if (charge.note.isNotBlank()) {
                ctx.drawLeft("${if (isBengali) "নোট:" else "Note:"} ${charge.note.trim()}", ctx.smallLeft)
            }

            ctx.drawAccountBalanceFooter(summary = summary, targetShop = targetShop, isBengali = isBengali)
        }
    }

    // -------------------------------------------------------------------------
    // Account Statement (Full or Active Date/Search Filtered)
    // -------------------------------------------------------------------------

    fun createAccountStatementBitmap(
        summary: Shop2AccountSummary,
        periodLabel: String,
        searchQuery: String,
        entries: List<Shop2HistoryEntry>,
        shop2Name: String,
        shop2Phone: String,
        storeProfile: ReceiptStoreProfile,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        isBengali: Boolean = false,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        includeTearBarPreview: Boolean = false,
        previewFeedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM,
        nowMillis: Long = System.currentTimeMillis()
    ): Bitmap {
        val genFmt = SimpleDateFormat("dd MMM yy, hh:mm a", Locale.ENGLISH)
        val rowDateFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
        val targetShop = shop2Name.trim().ifBlank { if (isBengali) "দোকান ২" else "Shop 2" }
        val cleanPhone = shop2Phone.trim()
        val printedEntries = entries.take(MAX_STATEMENT_ROWS)

        return renderThermalCanvas(
            storeProfile = storeProfile,
            width = width,
            isBengali = isBengali,
            darkness = darkness,
            includeTearBarPreview = includeTearBarPreview,
            previewFeedMm = previewFeedMm
        ) { ctx ->
            ctx.drawBanner(if (isBengali) "দোকান ২ অ্যাকাউন্ট স্টেটমেন্ট" else "SHOP 2 STATEMENT")
            ctx.drawDivider(thick = false)

            ctx.drawLeft(
                if (cleanPhone.isNotBlank()) {
                    "${if (isBengali) "অ্যাকাউন্ট:" else "Account:"} $targetShop ($cleanPhone)"
                } else {
                    "${if (isBengali) "অ্যাকাউন্ট:" else "Account:"} $targetShop"
                },
                ctx.bodyBoldLeft
            )
            ctx.drawLeft("${if (isBengali) "সময়কাল:" else "Period:"} $periodLabel", ctx.smallLeft)
            if (searchQuery.isNotBlank()) {
                ctx.drawLeft("${if (isBengali) "সার্চ:" else "Search:"} \"${searchQuery.trim()}\"", ctx.smallLeft)
            }
            ctx.drawLeft("${if (isBengali) "প্রিন্ট:" else "Printed:"} ${genFmt.format(Date(nowMillis))}", ctx.smallLeft)

            ctx.drawDivider(thick = false)
            ctx.drawLeftRight(
                left = if (isBengali) "মোট গৃহীত মাল" else "Goods Received",
                right = "₹${StockTransferEngine.formatRupees(summary.totalReceivedCharged)}",
                lp = ctx.bodyLeft,
                rp = ctx.bodyBoldRight
            )
            if (summary.totalOpeningDue > 0.005) {
                ctx.drawLeftRight(
                    left = if (isBengali) "আগের বকেয়া" else "Opening Due",
                    right = "₹${StockTransferEngine.formatRupees(summary.totalOpeningDue)}",
                    lp = ctx.bodyLeft,
                    rp = ctx.bodyBoldRight
                )
            }
            if (summary.totalMoneyGiven > 0.005) {
                ctx.drawLeftRight(
                    left = if (isBengali) "দেওয়া টাকা" else "Money Given Out",
                    right = "₹${StockTransferEngine.formatRupees(summary.totalMoneyGiven)}",
                    lp = ctx.bodyLeft,
                    rp = ctx.bodyBoldRight
                )
            }
            ctx.drawLeftRight(
                left = if (isBengali) "মোট জমা (Cash+UPI)" else "Total Paid In",
                right = "₹${StockTransferEngine.formatRupees(summary.totalValidPayments)}",
                lp = ctx.bodyLeft,
                rp = ctx.bodyBoldRight
            )
            ctx.drawLeft(
                "Cash ₹${StockTransferEngine.formatRupees(summary.totalPaidCash)} • UPI ₹${StockTransferEngine.formatRupees(summary.totalPaidUpi)}",
                ctx.smallLeft
            )
            if (summary.inTransitCount > 0) {
                ctx.drawLeftRight(
                    left = if (isBengali) "পথে আছে (${summary.inTransitCount})" else "In Transit (${summary.inTransitCount})",
                    right = "₹${StockTransferEngine.formatRupees(summary.inTransitValue)}",
                    lp = ctx.smallLeft,
                    rp = ctx.smallRight
                )
            }

            ctx.drawDivider(thick = true)

            if (printedEntries.isEmpty()) {
                ctx.drawCentered(
                    if (isBengali) "এই সময়কালে কোনো লেনদেন নেই" else "No matching history entries",
                    ctx.bodyCenter
                )
            } else {
                val countHeader = if (entries.size > MAX_STATEMENT_ROWS) {
                    if (isBengali) "শেষ $MAX_STATEMENT_ROWS/${entries.size}টি" else "LATEST $MAX_STATEMENT_ROWS OF ${entries.size}"
                } else {
                    if (isBengali) "লেনদেন (${entries.size}টি)" else "LEDGER (${entries.size})"
                }
                ctx.drawLeftRight(
                    left = countHeader,
                    right = if (isBengali) "টাকা" else "AMOUNT",
                    lp = ctx.bodyBoldLeft,
                    rp = ctx.bodyBoldRight
                )
                ctx.drawDivider(thick = false)

                printedEntries.forEachIndexed { idx, entry ->
                    val amountRight = when {
                        entry.isInactiveOrReversed -> entry.statusBadge
                        entry.signedDueDelta > 0.005 -> "+₹${StockTransferEngine.formatRupees(entry.signedDueDelta)}"
                        entry.signedDueDelta < -0.005 -> "-₹${StockTransferEngine.formatRupees(-entry.signedDueDelta)}"
                        else -> entry.statusBadge
                    }
                    ctx.drawLeftRight(
                        left = entry.title,
                        right = amountRight,
                        lp = ctx.bodyBoldLeft,
                        rp = ctx.bodyBoldRight,
                        extra = 2f
                    )
                    ctx.drawLeft(
                        "${rowDateFmt.format(Date(entry.timestampMs))} • ${entry.subtitle}",
                        ctx.smallLeft,
                        extra = 2f
                    )
                    if (entry.note.isNotBlank()) {
                        ctx.drawLeft(entry.note, ctx.smallLeft, extra = 2f)
                    }
                    val runBal = entry.runningBalanceAfter
                    val balRight = when {
                        runBal == null -> entry.cashEffectLabel
                        runBal > 0.005 -> "Bal: ₹${StockTransferEngine.formatRupees(runBal)} Due"
                        runBal < -0.005 -> "Bal: ₹${StockTransferEngine.formatRupees(-runBal)} Adv"
                        else -> "Bal: ₹0"
                    }
                    ctx.drawLeftRight(
                        left = entry.cashEffectLabel,
                        right = balRight,
                        lp = ctx.smallLeft,
                        rp = ctx.smallRight,
                        extra = 4f
                    )
                    if (idx < printedEntries.lastIndex) {
                        ctx.drawThinSep()
                    }
                }
            }

            ctx.drawAccountBalanceFooter(summary = summary, targetShop = targetShop, isBengali = isBengali)
        }
    }

    // -------------------------------------------------------------------------
    // Shared Two-Pass Thermal Canvas Renderer (Exact 384px / 576px 1-bit Bitmap)
    // -------------------------------------------------------------------------

    private class ThermalLayoutScope(
        private val canvas: Canvas?,
        val pageWidth: Int,
        val margin: Float,
        val usableWidth: Float,
        val rightEdge: Float,
        val spec: ThermalPrintingService.ThermalTypographySpec,
        val bodyLeft: Paint,
        val bodyBoldLeft: Paint,
        val bodyRight: Paint,
        val bodyBoldRight: Paint,
        val bodyCenter: Paint,
        val bodyBoldCenter: Paint,
        val itemNamePaint: Paint,
        val smallLeft: Paint,
        val smallRight: Paint,
        val heroLabelPaint: Paint,
        val heroValuePaint: Paint,
        val bannerPaint: Paint,
        private val dividerPaint: Paint,
        private val thinDividerPaint: Paint
    ) {
        var y: Float = 10f

        fun wrapLines(text: String, paint: Paint, maxW: Float): List<String> {
            val cleaned = text.trim()
            if (cleaned.isEmpty()) return emptyList()
            if (paint.measureText(cleaned) <= maxW) return listOf(cleaned)
            val out = mutableListOf<String>()
            val words = cleaned.split(Regex("\\s+"))
            var cur = StringBuilder()
            for (word in words) {
                val candidate = if (cur.isEmpty()) word else "$cur $word"
                if (paint.measureText(candidate) <= maxW) {
                    cur = StringBuilder(candidate)
                } else {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur = StringBuilder()
                    }
                    if (paint.measureText(word) <= maxW) {
                        cur.append(word)
                    } else {
                        var chunk = StringBuilder()
                        for (ch in word) {
                            if (paint.measureText("$chunk$ch") <= maxW || chunk.isEmpty()) {
                                chunk.append(ch)
                            } else {
                                out.add(chunk.toString())
                                chunk = StringBuilder().append(ch)
                            }
                        }
                        if (chunk.isNotEmpty()) cur = chunk
                    }
                }
            }
            if (cur.isNotEmpty()) out.add(cur.toString())
            return out
        }

        fun lineHeight(p: Paint, extra: Float = 5f): Float {
            val fm = p.fontMetrics
            return ceil((fm.descent - fm.ascent + extra).toDouble()).toFloat()
        }

        fun drawCentered(text: String, paint: Paint, extra: Float = 5f) {
            for (line in wrapLines(text, paint, usableWidth)) {
                val fm = paint.fontMetrics
                canvas?.drawText(line, pageWidth / 2f, y - fm.ascent, paint)
                y += lineHeight(paint, extra)
            }
        }

        fun drawBanner(text: String) {
            drawCentered(text, bannerPaint, extra = 5f)
        }

        fun drawLeft(text: String, paint: Paint, extra: Float = 4f) {
            for (line in wrapLines(text, paint, usableWidth)) {
                val fm = paint.fontMetrics
                canvas?.drawText(line, margin, y - fm.ascent, paint)
                y += lineHeight(paint, extra)
            }
        }

        fun drawLeftRight(
            left: String,
            right: String,
            lp: Paint,
            rp: Paint,
            extra: Float = 5f
        ) {
            val rw = rp.measureText(right)
            val maxLeftW = (usableWidth - rw - 10f).coerceAtLeast(80f)
            val leftLines = wrapLines(left, lp, maxLeftW).ifEmpty { listOf("") }
            val fmL = lp.fontMetrics
            val fmR = rp.fontMetrics
            val minAscent = minOf(fmL.ascent, fmR.ascent)
            val maxDescent = maxOf(fmL.descent, fmR.descent)
            val baseline = y - minAscent

            if (canvas != null) {
                canvas.drawText(leftLines.first(), margin, baseline, lp)
                canvas.drawText(right, rightEdge, baseline, rp)
            }
            y += ceil((maxDescent - minAscent + extra).toDouble()).toFloat()

            for (i in 1 until leftLines.size) {
                canvas?.drawText(leftLines[i], margin, y - fmL.ascent, lp)
                y += lineHeight(lp, extra)
            }
        }

        fun drawDivider(thick: Boolean = true, topPad: Float = 6f, bottomPad: Float = 8f) {
            y += topPad
            val p = if (thick) dividerPaint else thinDividerPaint
            canvas?.drawLine(margin, y, rightEdge, y, p)
            y += p.strokeWidth + bottomPad
        }

        fun drawThinSep() {
            y += 3f
            canvas?.drawLine(margin, y, rightEdge, y, thinDividerPaint)
            y += thinDividerPaint.strokeWidth + 5f
        }

        fun drawAccountBalanceFooter(
            summary: Shop2AccountSummary,
            targetShop: String,
            isBengali: Boolean,
            showTransferSignatures: Boolean = false
        ) {
            drawDivider(thick = true)
            val balLabel = when {
                summary.dueAmount > 0.005 ->
                    if (isBengali) "$targetShop মোট বাকি" else "$targetShop Net Due"
                summary.advanceLeft > 0.005 ->
                    if (isBengali) "$targetShop অগ্রিম" else "$targetShop Advance"
                else ->
                    if (isBengali) "হিসাব সমান" else "Account Balance"
            }
            val balValue = when {
                summary.dueAmount > 0.005 -> "₹${StockTransferEngine.formatRupees(summary.dueAmount)}"
                summary.advanceLeft > 0.005 -> "₹${StockTransferEngine.formatRupees(summary.advanceLeft)}"
                else -> "₹0"
            }
            drawLeftRight(
                left = balLabel,
                right = balValue,
                lp = heroLabelPaint,
                rp = heroValuePaint,
                extra = 6f
            )
            drawDivider(thick = false)
            if (showTransferSignatures) {
                y += 4f
                drawLeft(
                    if (isBengali) "পাঠিয়েছেন: ______" else "Sent by: ______",
                    bodyBoldLeft,
                    extra = 10f
                )
                drawLeft(
                    if (isBengali) "গ্রহণ করেছেন: ______" else "Received by: ______",
                    bodyBoldLeft,
                    extra = 6f
                )
            } else {
                drawCentered(
                    BengaliReceiptTranslator.thermalFooterMessage(isBengali),
                    bodyBoldCenter,
                    extra = 6f
                )
            }
            y += 10f
        }
    }

    private fun renderThermalCanvas(
        storeProfile: ReceiptStoreProfile,
        width: ThermalPrintingService.PaperWidth,
        isBengali: Boolean,
        darkness: ThermalPrintingService.PrintDarkness,
        includeTearBarPreview: Boolean,
        previewFeedMm: Int,
        bodyBuilder: (ThermalLayoutScope) -> Unit
    ): Bitmap {
        val spec = ThermalPrintingService.typographyFor(width)
        val pageWidth = spec.pageWidth
        val margin = spec.marginPx
        val usableWidth = spec.usableWidth
        val rightEdge = pageWidth - margin

        val regularTf = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val boldTf = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        fun makePaint(sizePx: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
            Paint().apply {
                color = Color.BLACK
                isAntiAlias = true
                textSize = sizePx
                typeface = if (bold) boldTf else regularTf
                textAlign = align
            }

        val shopPaint = makePaint(spec.shopNamePx, bold = true, align = Paint.Align.CENTER)
        val bodyLeft = makePaint(spec.bodyPx - 1f, bold = false, align = Paint.Align.LEFT)
        val bodyBoldLeft = makePaint(spec.bodyPx - 1f, bold = true, align = Paint.Align.LEFT)
        val bodyRight = makePaint(spec.bodyPx - 1f, bold = false, align = Paint.Align.RIGHT)
        val bodyBoldRight = makePaint(spec.bodyPx - 1f, bold = true, align = Paint.Align.RIGHT)
        val bodyCenter = makePaint(spec.bodyPx - 1f, bold = false, align = Paint.Align.CENTER)
        val bodyBoldCenter = makePaint(spec.bodyPx - 1f, bold = true, align = Paint.Align.CENTER)
        val itemNamePaint = makePaint(spec.itemNamePx, bold = true, align = Paint.Align.LEFT)
        val smallLeft = makePaint(maxOf(19f, spec.bodyPx - 4f), bold = false, align = Paint.Align.LEFT)
        val smallRight = makePaint(maxOf(19f, spec.bodyPx - 4f), bold = false, align = Paint.Align.RIGHT)
        val heroLabelPaint = makePaint(spec.bodyPx + 2f, bold = true, align = Paint.Align.LEFT)
        val heroValuePaint = makePaint(spec.netTotalPx - 4f, bold = true, align = Paint.Align.RIGHT)
        val bannerPaint = makePaint(spec.bodyPx + 2f, bold = true, align = Paint.Align.CENTER)
        val dividerPaint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = false
            strokeWidth = 3f
        }
        val thinDividerPaint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = false
            strokeWidth = 1.5f
        }

        val resolvedStoreName = BengaliReceiptTranslator.resolveStoreName(storeProfile, isBengali)
        val addressLine = storeProfile.address.trim().takeIf { it.isNotBlank() }
        val phoneLine = BengaliReceiptTranslator.formatPhoneLine(storeProfile.phone, isBengali)
            .takeIf { it.isNotBlank() }

        var titleTopY = 0
        var titleBottomY = 0

        fun runPass(canvas: Canvas?): Float {
            val scope = ThermalLayoutScope(
                canvas = canvas,
                pageWidth = pageWidth,
                margin = margin,
                usableWidth = usableWidth,
                rightEdge = rightEdge,
                spec = spec,
                bodyLeft = bodyLeft,
                bodyBoldLeft = bodyBoldLeft,
                bodyRight = bodyRight,
                bodyBoldRight = bodyBoldRight,
                bodyCenter = bodyCenter,
                bodyBoldCenter = bodyBoldCenter,
                itemNamePaint = itemNamePaint,
                smallLeft = smallLeft,
                smallRight = smallRight,
                heroLabelPaint = heroLabelPaint,
                heroValuePaint = heroValuePaint,
                bannerPaint = bannerPaint,
                dividerPaint = dividerPaint,
                thinDividerPaint = thinDividerPaint
            )

            // Store header
            titleTopY = scope.y.toInt().coerceAtLeast(0)
            scope.drawCentered(resolvedStoreName, shopPaint, extra = 5f)
            titleBottomY = ceil(scope.y.toDouble()).toInt().coerceAtLeast(titleTopY)
            addressLine?.let { scope.drawCentered(it, bodyCenter, extra = 3f) }
            phoneLine?.let { scope.drawCentered(it, bodyCenter, extra = 3f) }
            scope.drawDivider(thick = true)

            bodyBuilder(scope)

            if (includeTearBarPreview) {
                val previewDots = ThermalPrintingService.mmToDots(previewFeedMm.coerceIn(0, 35))
                val feedGap = (previewDots * 0.5f).coerceIn(22f, 130f)
                scope.y += feedGap
                if (canvas != null) {
                    var dx = margin
                    while (dx < rightEdge) {
                        canvas.drawLine(dx, scope.y, (dx + 10f).coerceAtMost(rightEdge), scope.y, thinDividerPaint)
                        dx += 18f
                    }
                }
                scope.y += 8f
                scope.drawCentered(
                    "-- TEAR / CUT (${previewFeedMm} mm / $previewDots dots) --",
                    makePaint(17f, bold = false, align = Paint.Align.CENTER),
                    extra = 6f
                )
            }

            return scope.y
        }

        val height = ceil(runPass(null).toDouble()).toInt().coerceAtLeast(160)
        val raw = Bitmap.createBitmap(pageWidth, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(raw)
        canvas.drawColor(Color.WHITE)
        runPass(canvas)

        val noThicken = if (titleBottomY > titleTopY) listOf(titleTopY until titleBottomY) else emptyList()
        val mono = ThermalPrintingService.applyHardThreshold(
            source = raw,
            darkness = darkness,
            noThickenRowRanges = noThicken
        )
        if (mono !== raw) {
            raw.recycle()
        }
        return mono
    }
}
