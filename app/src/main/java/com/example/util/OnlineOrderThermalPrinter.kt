package com.example.util

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import com.example.data.store.StoreInfoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

/**
 * Dedicated thermal receipt & packing-slip renderer and Bluetooth printer for Online Orders.
 * Prints a full bilingual customer bill with Pickup/Delivery banner, time slot, customer phone,
 * delivery address, pen-friendly packing checkboxes, discounts/totals, dynamic UPI payment QR
 * (or PAID stamp when settled), and a crisp Code 128 short-suffix barcode for counter lookup.
 */
object OnlineOrderThermalPrinter {

    const val ONLINE_ORDER_TRACK_BASE_URL = "https://kmvs-49221.web.app/shop/track.html"
    const val SETTLED_BADGE_TEXT = "PAID"
    const val UPI_QR_DELIVERY_NOTE = "Final amount may change at delivery"

    data class OnlineOrderSlipItem(
        val bilingualName: String,
        val qtyAndRateLeft: String,
        val lineTotalRight: String
    )

    data class OnlineOrderSlipDocument(
        val shopName: String,
        val addressLine: String?,
        val phoneLine: String?,
        val isDelivery: Boolean,
        val fulfillmentBanner: String,
        val orderNumberDisplay: String,
        val statusLabel: String,
        val dateTimeLine: String,
        val timeSlotLine: String?,
        val customerNameLine: String,
        val customerPhoneLine: String?,
        val deliveryAddressLine: String?,
        val customerNoteLine: String?,
        val items: List<OnlineOrderSlipItem>,
        val preNetTotals: List<ThermalPrintingService.ThermalTotalRow>,
        val netTotalRow: ThermalPrintingService.ThermalTotalRow,
        val paymentStatusLine: String,
        val itemsCountLine: String,
        val isSettled: Boolean,
        val settledStampText: String?,
        val upiQrUrl: String?,
        val upiQrAmountRupees: Long?,
        val upiQrCaption: String?,
        val upiQrNote: String?,
        val barcodePayload: String,
        val barcodeHumanReadableText: String,
        val footerLine: String
    )

    /**
     * Returns true when the order payment is already settled (`PAID` or `SETTLED`).
     */
    fun isOrderSettled(order: OnlineOrder): Boolean {
        return order.paymentStatus.trim().uppercase(Locale.US) in setOf("PAID", "SETTLED")
    }

    /**
     * Converts a rupee Double to exact integer paise via [BigDecimal] (HALF_UP).
     */
    fun payableDoubleToPaise(amount: Double): Long {
        if (!amount.isFinite() || amount <= 0.0) return 0L
        return BigDecimal.valueOf(amount)
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
    }

    /**
     * Rounds integer paise to the nearest whole rupee using pure integer math (HALF_UP: >= 50p rounds up).
     * Never uses Double arithmetic for rounding.
     */
    fun roundPaiseToNearestRupee(paise: Long): Long {
        if (paise <= 0L) return 0L
        return (paise + 50L) / 100L
    }

    /**
     * Computes the order's payable amount in integer paise without floating-point rounding drift.
     */
    fun computeOrderPayablePaise(order: OnlineOrder): Long {
        val totalPaise = payableDoubleToPaise(order.totalAmount)
        val discountPaise = payableDoubleToPaise(order.discountAmount).coerceAtLeast(0L)
        val finalPaise = payableDoubleToPaise(order.finalTotal)

        val resolved = if (discountPaise > 0L) {
            val expected = (totalPaise - discountPaise).coerceAtLeast(0L)
            if (finalPaise >= 0L && abs(expected - finalPaise) <= 5L) finalPaise else expected
        } else {
            if (finalPaise > 0L) finalPaise else totalPaise
        }
        if (resolved > 0L) return resolved

        return order.items.sumOf { item ->
            val subPaise = payableDoubleToPaise(item.subtotal)
            if (subPaise > 0L) subPaise else payableDoubleToPaise(item.unitPrice * item.quantity)
        }
    }

    /**
     * Extracts the short alphanumeric order suffix used for the Code 128 barcode
     * (e.g. `"#KM-261207-EPBP2"` -> `"EPBP2"`).
     */
    fun extractOrderShortSuffix(orderNumber: String, fallbackId: String = ""): String {
        val raw = orderNumber.trim().removePrefix("#").trim().ifBlank {
            fallbackId.trim().removePrefix("#").trim()
        }
        if (raw.isBlank()) return ""
        val afterHyphen = raw.substringAfterLast('-', missingDelimiterValue = raw).trim()
        val sanitized = afterHyphen.replace(Regex("[^A-Za-z0-9]"), "").uppercase(Locale.US)
        return sanitized.ifBlank {
            raw.replace(Regex("[^A-Za-z0-9]"), "").uppercase(Locale.US).takeLast(8)
        }
    }

    /**
     * Builds the scannable Order QR URL compatible with both customer phone cameras
     * (opens live order tracker) and the in-app Incoming Orders QR scanner (`?order=...`).
     */
    fun buildOrderTrackingUrl(order: OnlineOrder): String {
        val rawToken = order.orderNumber.trim().removePrefix("#").ifBlank { order.id.trim() }
        val encoded = try {
            URLEncoder.encode(rawToken, "UTF-8")
        } catch (_: Exception) {
            rawToken
        }
        return "$ONLINE_ORDER_TRACK_BASE_URL?order=$encoded"
    }

    /**
     * Formats a bilingual item name combining English and Bengali without duplication.
     */
    fun formatBilingualItemName(nameEn: String, nameBn: String): String {
        val en = nameEn.trim()
        val bn = nameBn.trim()
        return when {
            en.isNotBlank() && bn.isNotBlank() && !en.equals(bn, ignoreCase = true) -> "$en ($bn)"
            en.isNotBlank() -> en
            bn.isNotBlank() -> bn
            else -> "Item"
        }
    }

    private fun formatQuantityClean(qty: Double): String {
        return if (qty % 1.0 == 0.0) {
            qty.toInt().toString()
        } else {
            String.format(Locale.US, "%.3f", qty).trimEnd('0').trimEnd('.')
        }
    }

    private fun formatOrderStatusLabel(rawStatus: String, isBengali: Boolean): String {
        return when (rawStatus.trim().uppercase(Locale.US)) {
            "CANCELLED" -> if (isBengali) "বাতিল" else "Cancelled"
            "REJECTED" -> if (isBengali) "প্রত্যাখ্যাত" else "Rejected"
            "COMPLETED" -> if (isBengali) "সম্পন্ন" else "Completed"
            "DELIVERED" -> if (isBengali) "ডেলিভারড" else "Delivered"
            "ACCEPTED", "CONFIRMED" -> if (isBengali) "গৃহীত" else "Accepted"
            "PREPARING", "PACKING" -> if (isBengali) "প্রস্তুত হচ্ছে" else "Preparing"
            "READY", "READY_FOR_PICKUP" -> if (isBengali) "রেডি" else "Ready"
            "OUT_FOR_DELIVERY" -> if (isBengali) "ডেলিভারিতে" else "Out for Delivery"
            else -> if (isBengali) "অপেক্ষারত" else "Pending"
        }
    }

    /**
     * Pure Kotlin builder for an online-order thermal & PDF slip so all fields are unit-testable.
     */
    fun buildOnlineOrderSlipDocument(
        order: OnlineOrder,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        isBengali: Boolean = false,
        configuredModes: List<PaymentModeOption> = StoreInfoManager.currentPaymentModes
    ): OnlineOrderSlipDocument {
        require(order.items.isNotEmpty()) { "Cannot print an online order with no items" }

        val shopName = BengaliReceiptTranslator.resolveStoreName(storeProfile, isBengali)
        val addressLine = storeProfile.address.trim().takeIf { it.isNotBlank() }
        val phoneLine = BengaliReceiptTranslator.formatPhoneLine(storeProfile.phone, isBengali)
            .takeIf { it.isNotBlank() }

        val isDelivery = order.orderType.trim().uppercase(Locale.US).contains("DELIV")
        val fulfillmentBanner = if (isDelivery) {
            if (isBengali) "DELIVERY  •  ডেলিভারি" else "DELIVERY ORDER"
        } else {
            if (isBengali) "PICKUP  •  পিকআপ" else "PICKUP ORDER"
        }

        val cleanOrderNum = order.orderNumber.trim().removePrefix("#").ifBlank { order.id.trim() }
        val orderNumberDisplay = "#$cleanOrderNum"
        val statusLabel = formatOrderStatusLabel(order.status, isBengali)

        val timestamp = if (order.createdAt > 0L) order.createdAt else System.currentTimeMillis()
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
        val dateTimeLine = fmt.format(Date(timestamp))

        val timeSlotLine = order.deliveryTimeSlot.trim().takeIf { it.isNotBlank() }?.let { slot ->
            if (isBengali) "স্লট: $slot" else "Slot: $slot"
        }

        val customerName = order.customerName.trim().ifBlank {
            BengaliReceiptTranslator.walkInCustomer(isBengali)
        }
        val customerNameLine = if (isBengali) "গ্রাহক: $customerName" else "Customer: $customerName"

        val customerPhoneLine = order.customerPhone.trim().takeIf { it.isNotBlank() }?.let { ph ->
            if (isBengali) "ফোন: $ph" else "Phone: $ph"
        }

        val deliveryAddressLine = order.deliveryAddress.trim().takeIf { it.isNotBlank() }?.let { addr ->
            if (isBengali) "ঠিকানা: $addr" else "Address: $addr"
        }

        val customerNoteLine = order.note.trim().takeIf { it.isNotBlank() }?.let { note ->
            if (isBengali) "নোট: $note" else "Note: $note"
        }

        val items = order.items.map { item ->
            val lineTotal = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
            val qtyStr = formatQuantityClean(item.quantity)
            val unitStr = item.unitType.trim().ifBlank { "pc" }
            val rateStr = String.format(Locale.US, "₹%.2f", item.unitPrice)
            val totalStr = String.format(Locale.US, "₹%.2f", lineTotal)
            OnlineOrderSlipItem(
                bilingualName = formatBilingualItemName(item.nameEn, item.nameBn),
                qtyAndRateLeft = "$qtyStr $unitStr × $rateStr",
                lineTotalRight = totalStr
            )
        }

        val rawSubtotal = if (order.totalAmount > 0.0) {
            order.totalAmount
        } else {
            order.items.sumOf { if (it.subtotal > 0.0) it.subtotal else it.unitPrice * it.quantity }
        }
        val discountAmt = order.discountAmount.coerceAtLeast(0.0)
        val deliveryChargeAmt = CompleteOrderCheckoutLogic.paiseToRupees(order.deliveryChargePaise.coerceAtLeast(0L))
        val finalTotal = order.effectiveFinalTotal
        val expectedNet = (rawSubtotal - discountAmt + deliveryChargeAmt).coerceAtLeast(0.0)
        val roundOff = if (order.roundOffPaise != 0L) {
            CompleteOrderCheckoutLogic.paiseToRupees(order.roundOffPaise)
        } else {
            round((finalTotal - expectedNet) * 100.0) / 100.0
        }

        val preNetTotals = buildList {
            add(
                ThermalPrintingService.ThermalTotalRow(
                    label = if (isBengali) "উপ-মোট" else "Subtotal",
                    value = String.format(Locale.US, "₹%.2f", rawSubtotal)
                )
            )
            if (order.hasDiscount) {
                val discLabel = if (order.discountType.equals("PERCENT", ignoreCase = true) && order.discountValue > 0.0) {
                    val pct = BillDiscountCalculator.formatInputNumber(order.discountValue)
                    if (isBengali) "ছাড় ($pct%)" else "Discount ($pct%)"
                } else {
                    if (isBengali) "ছাড়" else "Discount"
                }
                add(
                    ThermalPrintingService.ThermalTotalRow(
                        label = discLabel,
                        value = String.format(Locale.US, "-₹%.2f", discountAmt)
                    )
                )
            }
            if (order.deliveryChargePaise > 0L) {
                add(
                    ThermalPrintingService.ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalDeliveryChargeLabel(isBengali),
                        value = String.format(Locale.US, "₹%.2f", deliveryChargeAmt)
                    )
                )
            }
            if (abs(roundOff) > 0.005) {
                val sign = if (roundOff >= 0) "+" else "-"
                add(
                    ThermalPrintingService.ThermalTotalRow(
                        label = if (isBengali) "রাউন্ড অফ" else "Round off",
                        value = "$sign₹${String.format(Locale.US, "%.2f", abs(roundOff))}"
                    )
                )
            }
        }

        val netTotalRow = ThermalPrintingService.ThermalTotalRow(
            label = if (isBengali) "মোট মূল্য" else "NET TOTAL",
            value = String.format(Locale.US, "₹%.2f", finalTotal),
            isBold = true
        )

        val isSettled = isOrderSettled(order)
        val isCreditOrder = order.paymentStatus.trim().equals("CREDIT", ignoreCase = true) ||
            PaymentModeRegistry.isCreditMode(order.paymentMode)
        val modeLabel = PaymentModeRegistry.resolveDisplayLabel(
            rawMode = order.paymentMode,
            isBn = isBengali,
            configuredModes = configuredModes
        )
        val paymentStatusLine = when {
            isSettled -> if (isBengali) "পেমেন্ট: পরিশোধিত ($modeLabel)" else "Payment: Paid ($modeLabel)"
            isCreditOrder -> if (isBengali) "পেমেন্ট: বাকি (খাতা)" else "Payment: Credit (Khata)"
            order.prefersKhataCredit -> if (isBengali) "পেমেন্ট: বাকি (খাতা অনুরোধ)" else "Payment: Pending (Khata Req.)"
            else -> if (isBengali) "পেমেন্ট: বাকি আছে" else "Payment: Payment Pending"
        }

        val itemsCountLine = if (isBengali) {
            "মোট পণ্য: ${order.items.size} টি"
        } else {
            "Total Items: ${order.items.size}"
        }

        // Dynamic UPI payment QR (or "PAID" stamp with no QR if already settled).
        // Payable amount is rounded to the nearest whole rupee using integer paise math (no Double).
        val payablePaise = computeOrderPayablePaise(order)
        val roundedPayableRupees = roundPaiseToNearestRupee(payablePaise)
        val upiStoreName = storeProfile.storeName.trim().ifBlank { shopName }
        val upiQrUrl = if (!isSettled && roundedPayableRupees > 0L) {
            UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl(
                upiVpa = storeProfile.upiVpa,
                storeName = upiStoreName,
                amountPaise = roundedPayableRupees * 100L,
                billNo = cleanOrderNum,
                customNote = "Order $cleanOrderNum"
            )
        } else {
            null
        }
        val upiQrCaption = if (upiQrUrl != null) {
            if (isBengali) {
                "পে করতে স্ক্যান করুন ₹$roundedPayableRupees"
            } else {
                "Scan to pay Rs $roundedPayableRupees"
            }
        } else {
            null
        }
        val upiQrNote = if (upiQrUrl != null) UPI_QR_DELIVERY_NOTE else null
        val settledStampText = if (isSettled) SETTLED_BADGE_TEXT else null

        val barcodePayload = extractOrderShortSuffix(order.orderNumber, order.id)
        val footerLine = BengaliReceiptTranslator.thermalFooterMessage(isBengali)

        return OnlineOrderSlipDocument(
            shopName = shopName,
            addressLine = addressLine,
            phoneLine = phoneLine,
            isDelivery = isDelivery,
            fulfillmentBanner = fulfillmentBanner,
            orderNumberDisplay = orderNumberDisplay,
            statusLabel = statusLabel,
            dateTimeLine = dateTimeLine,
            timeSlotLine = timeSlotLine,
            customerNameLine = customerNameLine,
            customerPhoneLine = customerPhoneLine,
            deliveryAddressLine = deliveryAddressLine,
            customerNoteLine = customerNoteLine,
            items = items,
            preNetTotals = preNetTotals,
            netTotalRow = netTotalRow,
            paymentStatusLine = paymentStatusLine,
            itemsCountLine = itemsCountLine,
            isSettled = isSettled,
            settledStampText = settledStampText,
            upiQrUrl = upiQrUrl,
            upiQrAmountRupees = if (upiQrUrl != null) roundedPayableRupees else null,
            upiQrCaption = upiQrCaption,
            upiQrNote = upiQrNote,
            barcodePayload = barcodePayload,
            barcodeHumanReadableText = barcodePayload,
            footerLine = footerLine
        )
    }

    /**
     * Resolves the best paired Bluetooth printer for one-tap direct printing:
     * 1. Saved default printer MAC address (if paired).
     * 2. If no default is saved yet and exactly ONE likely thermal printer is paired, returns it.
     * 3. Otherwise returns null so the caller can open the quick printer picker.
     */
    @SuppressLint("MissingPermission")
    fun resolvePreferredThermalPrinter(
        pairedDevices: List<BluetoothDevice>,
        savedPrinterAddress: String
    ): BluetoothDevice? {
        val cleanSaved = savedPrinterAddress.trim()
        if (cleanSaved.isNotBlank()) {
            val exact = pairedDevices.firstOrNull { it.address.equals(cleanSaved, ignoreCase = true) }
            if (exact != null) return exact
        }
        val likelyPrinters = pairedDevices.filter { ThermalPrintingService.isLikelyPrinter(it) }
        return if (cleanSaved.isBlank() && likelyPrinters.size == 1) {
            likelyPrinters.first()
        } else {
            null
        }
    }

    /**
     * Renders an Online Order thermal bill + packing slip as a crisp 1-bit monochrome Bitmap
     * at exact native printer width (384 dots for 58 mm, 576 dots for 80 mm).
     */
    fun createOnlineOrderBitmap(
        order: OnlineOrder,
        width: ThermalPrintingService.PaperWidth,
        isBengali: Boolean,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM
    ): Bitmap {
        val doc = buildOnlineOrderSlipDocument(
            order = order,
            storeProfile = storeProfile,
            isBengali = isBengali
        )
        return renderOnlineOrderBitmap(doc = doc, width = width, darkness = darkness)
    }

    private fun renderOnlineOrderBitmap(
        doc: OnlineOrderSlipDocument,
        width: ThermalPrintingService.PaperWidth,
        darkness: ThermalPrintingService.PrintDarkness
    ): Bitmap {
        val spec = ThermalPrintingService.typographyFor(width)
        val pageWidth = spec.pageWidth
        val margin = spec.marginPx
        val usableWidth = spec.usableWidth
        val rightEdge = pageWidth - margin
        val centerX = pageWidth / 2f

        val regularTf = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val boldTf = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        fun makePaint(
            sizePx: Float,
            bold: Boolean = false,
            align: Paint.Align = Paint.Align.LEFT,
            colorInt: Int = Color.BLACK
        ): Paint = Paint().apply {
            color = colorInt
            isAntiAlias = true
            textSize = sizePx
            typeface = if (bold) boldTf else regularTf
            textAlign = align
        }

        fun wrapLines(text: String, paint: Paint, maxWidth: Float): List<String> {
            val clean = text.trim()
            if (clean.isEmpty()) return emptyList()
            if (paint.measureText(clean) <= maxWidth) return listOf(clean)

            val result = mutableListOf<String>()
            val words = clean.split(Regex("\\s+"))
            var current = StringBuilder()

            fun flushCurrent() {
                if (current.isNotEmpty()) {
                    result.add(current.toString())
                    current = StringBuilder()
                }
            }

            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = StringBuilder(candidate)
                } else {
                    flushCurrent()
                    if (paint.measureText(word) <= maxWidth) {
                        current = StringBuilder(word)
                    } else {
                        var part = StringBuilder()
                        for (ch in word) {
                            val next = part.toString() + ch
                            if (paint.measureText(next) <= maxWidth || part.isEmpty()) {
                                part.append(ch)
                            } else {
                                result.add(part.toString())
                                part = StringBuilder().append(ch)
                            }
                        }
                        if (part.isNotEmpty()) current = part
                    }
                }
            }
            flushCurrent()
            return result
        }

        val shopPaint = makePaint(spec.shopNamePx, bold = true, align = Paint.Align.CENTER)
        val bannerTextPaint = makePaint(spec.itemNamePx, bold = true, align = Paint.Align.CENTER, colorInt = Color.WHITE)
        val bannerBgPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        val bodyCenterPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.CENTER)
        val bodyBoldCenterPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.CENTER)
        val bodyLeftPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.LEFT)
        val bodyBoldLeftPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.LEFT)
        val bodyRightPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.RIGHT)
        val bodyBoldRightPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.RIGHT)
        val itemNamePaint = makePaint(spec.itemNamePx, bold = true, align = Paint.Align.LEFT)
        val netTotalLeftPaint = makePaint(spec.netTotalPx, bold = true, align = Paint.Align.LEFT)
        val netTotalRightPaint = makePaint(spec.netTotalPx, bold = true, align = Paint.Align.RIGHT)

        val checkboxStrokePaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) 3.5f else 3f
            isAntiAlias = false
        }
        val dividerPaint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = false
            strokeWidth = 3f
        }
        val thinDividerPaint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = false
            strokeWidth = 2f
        }
        val qrBitmapPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            isDither = false
        }

        fun lineHeight(p: Paint, extra: Float = 6f): Float {
            val fm = p.fontMetrics
            return ceil((fm.descent - fm.ascent + extra).toDouble()).toFloat()
        }

        // Fit store name cleanly on 1 line when possible, else wrap max 2 lines
        val cleanShopName = doc.shopName.trim()
        val shopMinPx = if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) 40f else 34f
        var fittedShopPx = spec.shopNamePx
        shopPaint.textSize = fittedShopPx
        while (fittedShopPx > shopMinPx && shopPaint.measureText(cleanShopName) > usableWidth) {
            fittedShopPx -= 2f
            shopPaint.textSize = fittedShopPx
        }
        val shopNameLines = if (shopPaint.measureText(cleanShopName) <= usableWidth) {
            listOf(cleanShopName)
        } else {
            wrapLines(cleanShopName, shopPaint, usableWidth).take(2)
        }

        val storeAddressLines = doc.addressLine?.let { wrapLines(it, bodyCenterPaint, usableWidth) }.orEmpty()
        val timeSlotLines = doc.timeSlotLine?.let { wrapLines(it, bodyBoldLeftPaint, usableWidth) }.orEmpty()
        val customerNameLines = wrapLines(doc.customerNameLine, bodyBoldLeftPaint, usableWidth)
        val customerPhoneLines = doc.customerPhoneLine?.let { wrapLines(it, bodyBoldLeftPaint, usableWidth) }.orEmpty()
        val deliveryAddrLines = doc.deliveryAddressLine?.let { wrapLines(it, bodyLeftPaint, usableWidth) }.orEmpty()
        val noteLines = doc.customerNoteLine?.let { wrapLines(it, bodyLeftPaint, usableWidth) }.orEmpty()
        val paymentLines = wrapLines(doc.paymentStatusLine, bodyBoldLeftPaint, usableWidth)

        // Packing checkbox geometry
        val checkboxSize = if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) 26f else 22f
        val checkboxGap = if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) 12f else 10f
        val itemTextLeft = margin + checkboxSize + checkboxGap
        val itemNameMaxWidth = (rightEdge - itemTextLeft).coerceAtLeast(100f)

        val wrappedItems = doc.items.map { item ->
            item to wrapLines(item.bilingualName, itemNamePaint, itemNameMaxWidth)
        }

        val qrMaxWidthDots = if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) {
            340
        } else {
            260
        }
        val qrBitmap: Bitmap? = doc.upiQrUrl?.let { upiUrl ->
            QrCodeGenerator.generateBitmapForThermalWidth(
                text = upiUrl,
                maxWidthDots = qrMaxWidthDots,
                quietZone = 4
            )
        }
        val qrCaptionLines = doc.upiQrCaption?.let { wrapLines(it, bodyBoldCenterPaint, usableWidth) }.orEmpty()
        val qrNotePaint = makePaint((spec.bodyPx * 0.85f).coerceAtLeast(18f), bold = false, align = Paint.Align.CENTER)
        val qrNoteLines = doc.upiQrNote?.let { wrapLines(it, qrNotePaint, usableWidth) }.orEmpty()
        val paidStampPaint = makePaint(spec.netTotalPx, bold = true, align = Paint.Align.CENTER)
        val paidStampBorderPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) 4f else 3.5f
            isAntiAlias = false
        }

        val barcodeBitmap: Bitmap? = doc.barcodePayload.takeIf { it.isNotBlank() }?.let { payload ->
            Code128BarcodeGenerator.generateThermalBitmap(
                payload = payload,
                maxWidthDots = pageWidth,
                preferredModuleWidthDots = Code128BarcodeGenerator.DEFAULT_MODULE_WIDTH_DOTS,
                barHeightDots = Code128BarcodeGenerator.DEFAULT_BAR_HEIGHT_DOTS,
                quietZoneModules = Code128BarcodeGenerator.DEFAULT_QUIET_ZONE_MODULES
            )
        }
        val barcodeTextPaint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = true
            textSize = spec.bodyPx
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val footerLines = wrapLines(doc.footerLine, bodyBoldCenterPaint, usableWidth)

        var titleTopY = 0
        var titleBottomY = 0
        var bannerTopY = -1
        var bannerBottomY = -1
        var paidStampTopY = -1
        var paidStampBottomY = -1
        var qrTopY = -1
        var qrBottomY = -1
        var barcodeTopY = -1
        var barcodeBottomY = -1

        fun layoutSlip(canvas: Canvas?): Float {
            var y = 8f

            fun drawCentered(text: String, paint: Paint, extraSpacing: Float = 6f, forceSingleLine: Boolean = false) {
                val fm = paint.fontMetrics
                val baseline = y - fm.ascent
                if (canvas != null) {
                    val savedScale = paint.textScaleX
                    if (forceSingleLine) {
                        val w = paint.measureText(text)
                        if (w > usableWidth && w > 0f) {
                            paint.textScaleX = (usableWidth / w).coerceAtLeast(0.68f)
                        }
                    }
                    canvas.drawText(text, centerX, baseline, paint)
                    paint.textScaleX = savedScale
                }
                y += lineHeight(paint, extraSpacing)
            }

            fun drawLeft(text: String, paint: Paint, xStart: Float = margin, extraSpacing: Float = 6f) {
                val fm = paint.fontMetrics
                val baseline = y - fm.ascent
                val avail = (rightEdge - xStart).coerceAtLeast(80f)
                if (canvas != null) {
                    val savedScale = paint.textScaleX
                    val w = paint.measureText(text)
                    if (w > avail && w > 0f) {
                        paint.textScaleX = (avail / w).coerceAtLeast(0.70f)
                    }
                    canvas.drawText(text, xStart, baseline, paint)
                    paint.textScaleX = savedScale
                }
                y += lineHeight(paint, extraSpacing)
            }

            fun drawLeftRight(
                leftText: String,
                rightText: String,
                leftPaint: Paint,
                rightPaint: Paint,
                xStart: Float = margin,
                extraSpacing: Float = 8f
            ) {
                val fmLeft = leftPaint.fontMetrics
                val fmRight = rightPaint.fontMetrics
                val minAscent = minOf(fmLeft.ascent, fmRight.ascent)
                val maxDescent = maxOf(fmLeft.descent, fmRight.descent)
                val baseline = y - minAscent
                val avail = (rightEdge - xStart).coerceAtLeast(100f)
                if (canvas != null) {
                    val savedL = leftPaint.textScaleX
                    val savedR = rightPaint.textScaleX
                    val lw = leftPaint.measureText(leftText)
                    val rw = rightPaint.measureText(rightText)
                    val needed = lw + rw + 12f
                    if (needed > avail && needed > 0f) {
                        val scale = (avail / needed).coerceAtLeast(0.65f)
                        leftPaint.textScaleX = scale
                        rightPaint.textScaleX = scale
                    }
                    canvas.drawText(leftText, xStart, baseline, leftPaint)
                    canvas.drawText(rightText, rightEdge, baseline, rightPaint)
                    leftPaint.textScaleX = savedL
                    rightPaint.textScaleX = savedR
                }
                y += ceil((maxDescent - minAscent + extraSpacing).toDouble()).toFloat()
            }

            fun drawDivider(thick: Boolean = true, topPad: Float = 8f, bottomPad: Float = 10f) {
                y += topPad
                val p = if (thick) dividerPaint else thinDividerPaint
                canvas?.drawLine(margin, y, rightEdge, y, p)
                y += p.strokeWidth + bottomPad
            }

            // 1. Store Header
            titleTopY = y.toInt().coerceAtLeast(0)
            shopNameLines.forEach { drawCentered(it, shopPaint, extraSpacing = 6f) }
            titleBottomY = ceil(y.toDouble()).toInt().coerceAtLeast(titleTopY)
            storeAddressLines.forEach { drawCentered(it, bodyCenterPaint, extraSpacing = 4f) }
            doc.phoneLine?.let { drawCentered(it, bodyCenterPaint, extraSpacing = 4f, forceSingleLine = true) }

            y += 6f

            // 2. Inverted Bold Fulfillment Banner (PICKUP / DELIVERY)
            val fmBanner = bannerTextPaint.fontMetrics
            val bannerTextHeight = ceil((fmBanner.descent - fmBanner.ascent).toDouble()).toFloat()
            val bannerPadV = 8f
            val bannerHeight = bannerTextHeight + bannerPadV * 2f
            bannerTopY = y.toInt().coerceAtLeast(0)
            if (canvas != null) {
                val rect = RectF(margin, y, rightEdge, y + bannerHeight)
                canvas.drawRect(rect, bannerBgPaint)
                val savedScale = bannerTextPaint.textScaleX
                val maxBannerW = usableWidth - 16f
                val tw = bannerTextPaint.measureText(doc.fulfillmentBanner)
                if (tw > maxBannerW && tw > 0f) {
                    bannerTextPaint.textScaleX = (maxBannerW / tw).coerceAtLeast(0.68f)
                }
                val baseline = y + bannerPadV - fmBanner.ascent
                canvas.drawText(doc.fulfillmentBanner, centerX, baseline, bannerTextPaint)
                bannerTextPaint.textScaleX = savedScale
            }
            y += bannerHeight + 10f
            bannerBottomY = ceil(y.toDouble()).toInt()

            // 3. Order Number, Status, Timestamp, Slot, Customer, Phone, Delivery Address, Note
            drawLeftRight(
                leftText = doc.orderNumberDisplay,
                rightText = doc.statusLabel,
                leftPaint = bodyBoldLeftPaint,
                rightPaint = bodyBoldRightPaint,
                extraSpacing = 4f
            )
            drawLeft(doc.dateTimeLine, bodyLeftPaint, extraSpacing = 4f)
            timeSlotLines.forEach { drawLeft(it, bodyBoldLeftPaint, extraSpacing = 4f) }
            customerNameLines.forEach { drawLeft(it, bodyBoldLeftPaint, extraSpacing = 4f) }
            customerPhoneLines.forEach { drawLeft(it, bodyBoldLeftPaint, extraSpacing = 4f) }
            deliveryAddrLines.forEach { drawLeft(it, bodyLeftPaint, extraSpacing = 4f) }
            noteLines.forEach { drawLeft(it, bodyLeftPaint, extraSpacing = 4f) }

            drawDivider(thick = true, topPad = 8f, bottomPad = 12f)

            // 4. Bilingual Itemized List with Drawn [ ] Packing Checkboxes
            wrappedItems.forEachIndexed { idx, (item, nameLines) ->
                val firstLineTop = y
                val firstLineH = lineHeight(itemNamePaint, extra = 2f)
                if (canvas != null) {
                    val boxTop = firstLineTop + ((firstLineH - checkboxSize) / 2f).coerceAtLeast(0f)
                    val boxRect = RectF(margin, boxTop, margin + checkboxSize, boxTop + checkboxSize)
                    canvas.drawRect(boxRect, checkboxStrokePaint)
                }
                nameLines.forEach { line ->
                    drawLeft(line, itemNamePaint, xStart = itemTextLeft, extraSpacing = 3f)
                }
                drawLeftRight(
                    leftText = item.qtyAndRateLeft,
                    rightText = item.lineTotalRight,
                    leftPaint = bodyLeftPaint,
                    rightPaint = bodyBoldRightPaint,
                    xStart = itemTextLeft,
                    extraSpacing = if (idx < wrappedItems.lastIndex) 12f else 6f
                )
            }

            drawDivider(thick = true, topPad = 8f, bottomPad = 10f)

            // 5. Totals & Payment Breakdown
            doc.preNetTotals.forEach { row ->
                drawLeftRight(
                    leftText = row.label,
                    rightText = row.value,
                    leftPaint = bodyLeftPaint,
                    rightPaint = bodyRightPaint,
                    extraSpacing = 6f
                )
            }

            drawDivider(thick = true, topPad = 6f, bottomPad = 10f)

            drawLeftRight(
                leftText = doc.netTotalRow.label,
                rightText = doc.netTotalRow.value,
                leftPaint = netTotalLeftPaint,
                rightPaint = netTotalRightPaint,
                extraSpacing = 8f
            )

            drawDivider(thick = false, topPad = 6f, bottomPad = 8f)

            paymentLines.forEach { drawLeft(it, bodyBoldLeftPaint, extraSpacing = 4f) }
            drawCentered(doc.itemsCountLine, bodyBoldCenterPaint, extraSpacing = 6f)

            drawDivider(thick = false, topPad = 4f, bottomPad = 8f)

            // 6. Dynamic UPI Payment QR (or "PAID" stamp with no QR if already settled)
            //    Stamped directly AFTER binarization (isQrCode = true: zero dilation, zero threshold change)
            if (doc.isSettled && !doc.settledStampText.isNullOrBlank()) {
                val fmPaid = paidStampPaint.fontMetrics
                val paidTextH = ceil((fmPaid.descent - fmPaid.ascent).toDouble()).toFloat()
                val padH = 26f
                val padV = 10f
                val boxW = (paidStampPaint.measureText(doc.settledStampText) + padH * 2f).coerceAtMost(usableWidth)
                val boxH = paidTextH + padV * 2f
                paidStampTopY = y.toInt().coerceAtLeast(0)
                if (canvas != null) {
                    val left = centerX - boxW / 2f
                    canvas.drawRect(RectF(left, y, left + boxW, y + boxH), paidStampBorderPaint)
                    val baseline = y + padV - fmPaid.ascent
                    canvas.drawText(doc.settledStampText, centerX, baseline, paidStampPaint)
                }
                y += boxH + 10f
                paidStampBottomY = ceil(y.toDouble()).toInt()
            } else if (qrBitmap != null) {
                qrCaptionLines.forEach { drawCentered(it, bodyBoldCenterPaint, extraSpacing = 4f) }
                y += 4f
                val qrDrawTop = ceil(y.toDouble()).toInt()
                qrTopY = qrDrawTop
                y = (qrDrawTop + qrBitmap.height).toFloat() + 6f
                qrBottomY = qrDrawTop + qrBitmap.height
                qrNoteLines.forEach { drawCentered(it, qrNotePaint, extraSpacing = 4f) }
                y += 4f
            }

            // 7. Code 128 Short-Suffix Barcode above the thank-you line
            //    Bypasses dilation and threshold changes (same as QR) so bars stay crisp
            if (barcodeBitmap != null) {
                drawDivider(thick = false, topPad = 4f, bottomPad = 10f)
                val bcDrawTop = ceil(y.toDouble()).toInt()
                barcodeTopY = bcDrawTop
                y = (bcDrawTop + barcodeBitmap.height).toFloat() + 6f
                barcodeBottomY = bcDrawTop + barcodeBitmap.height
                drawCentered(
                    text = doc.barcodeHumanReadableText,
                    paint = barcodeTextPaint,
                    extraSpacing = 6f,
                    forceSingleLine = true
                )
            }

            // 8. Store Footer (Thank-you line)
            y += 4f
            footerLines.forEach { drawCentered(it, bodyBoldCenterPaint, extraSpacing = 6f) }
            y += 12f // Extra cushion for Bengali lower matras

            return y
        }

        val exactHeight = ceil(layoutSlip(canvas = null).toDouble()).toInt().coerceAtLeast(160)
        val rawBitmap = Bitmap.createBitmap(pageWidth, exactHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(rawBitmap)
        canvas.drawColor(Color.WHITE)
        layoutSlip(canvas = canvas)

        // Protect title, inverted banner, PAID stamp, QR band, and Code 128 barcode band from dilation/thickening
        val noThickenRanges = buildList {
            if (titleBottomY > titleTopY) add(titleTopY until titleBottomY)
            if (bannerTopY >= 0 && bannerBottomY > bannerTopY) add(bannerTopY until bannerBottomY)
            if (paidStampTopY >= 0 && paidStampBottomY > paidStampTopY) add(paidStampTopY until paidStampBottomY)
            if (qrTopY >= 0 && qrBottomY > qrTopY) add(qrTopY until qrBottomY)
            if (barcodeTopY >= 0 && barcodeBottomY > barcodeTopY) add(barcodeTopY until barcodeBottomY)
        }
        val monoBitmap = ThermalPrintingService.applyHardThreshold(
            source = rawBitmap,
            darkness = darkness,
            noThickenRowRanges = noThickenRanges
        )
        val monoCanvas = Canvas(monoBitmap)
        if (qrBitmap != null && qrTopY >= 0 && qrBottomY > qrTopY) {
            val qrLeft = ((pageWidth - qrBitmap.width) / 2).coerceAtLeast(0)
            monoCanvas.drawBitmap(qrBitmap, qrLeft.toFloat(), qrTopY.toFloat(), qrBitmapPaint)
        }
        if (barcodeBitmap != null && barcodeTopY >= 0 && barcodeBottomY > barcodeTopY) {
            val barcodeLeft = ((pageWidth - barcodeBitmap.width) / 2).coerceAtLeast(0)
            monoCanvas.drawBitmap(barcodeBitmap, barcodeLeft.toFloat(), barcodeTopY.toFloat(), qrBitmapPaint)
        }
        qrBitmap?.recycle()
        barcodeBitmap?.recycle()
        if (monoBitmap !== rawBitmap) {
            rawBitmap.recycle()
        }
        return monoBitmap
    }

    /**
     * Streams the rendered Online Order thermal bill & packing slip over Bluetooth RFCOMM
     * using the store's configured paper width, darkness, speed, and tear-bar footer feed.
     */
    @SuppressLint("MissingPermission")
    suspend fun printOnlineOrderOverBluetooth(
        device: BluetoothDevice,
        order: OnlineOrder,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        isBengali: Boolean = true,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        feedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: ThermalPrintingService.PaperFeedCommandMode = ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        speedMode: String = "SLOW"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (order.items.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Cannot print an empty order"))
        }

        val bitmap = try {
            createOnlineOrderBitmap(
                order = order,
                width = width,
                isBengali = isBengali,
                storeProfile = storeProfile,
                darkness = darkness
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
}
