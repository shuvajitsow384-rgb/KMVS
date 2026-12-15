package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import com.example.data.model.OnlineOrder
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.screens.StorePreferences
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReceiptPrinter {

    /**
     * Shares formatted text receipt using Android Share Intent.
     */
    fun shareReceiptIntent(context: Context, receiptText: String, subject: String = "Sales Receipt") {
        if (receiptText.isBlank()) return
        try {
            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, receiptText)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                type = "text/plain"
            }
            val shareIntent = Intent.createChooser(sendIntent, "Share Receipt Via")
            context.startActivity(shareIntent)
        } catch (e: Exception) {
            Toast.makeText(context, "Could not open share chooser: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareViaGenericIntent(context: Context, text: String, title: String = "Share Invoice") {
        shareReceiptIntent(context, text, title)
    }

    fun shareViaWhatsApp(context: Context, phone: String, message: String, isBn: Boolean = true) {
        if (message.isBlank()) return
        if (phone.isBlank()) {
            shareReceiptIntent(context, message, "Receipt Invoice")
            return
        }
        CustomerNotificationService.send(
            context = context,
            message = message,
            rawPhone = phone,
            channel = NotificationChannel.WHATSAPP,
            isBn = isBn,
            label = "ReceiptWhatsApp"
        )
    }

    /**
     * Prints receipt PDF via Android System PrintManager.
     * Guards against empty bills and uses ONLY the saved store_settings profile with no GST lines.
     */
    fun printReceipt(
        context: Context,
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean = false,
        customerRunningBalance: Double? = null
    ) {
        if (items.isEmpty()) {
            Toast.makeText(
                context,
                if (isBengali) "খালি বিল প্রিন্ট করা যাবে না" else "Cannot print an empty bill",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Printing service not available on this device", Toast.LENGTH_SHORT).show()
            return
        }

        val billNo = BengaliReceiptTranslator.formatBillNumber(sale.id)
        val jobName = "Receipt_${billNo.removePrefix("#")}"

        val printAdapter = object : PrintDocumentAdapter() {

            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }

                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()

                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: android.os.ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) return

                val pdf = buildReceiptPdfDocument(
                    context = context,
                    sale = sale,
                    items = items,
                    isBengali = isBengali,
                    customerRunningBalance = customerRunningBalance
                )

                try {
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        pdf.writeTo(output)
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                } finally {
                    pdf.close()
                }
            }
        }

        printManager.print(jobName, printAdapter, PrintAttributes.Builder().build())
    }

    /**
     * Builds a single-page PdfDocument for printing or file export (WhatsApp/Share),
     * including customer due balance and dynamic UPI QR block when configured.
     */
    fun buildReceiptPdfDocument(
        context: Context,
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean = false,
        customerRunningBalance: Double? = null
    ): PdfDocument {
        val billNo = BengaliReceiptTranslator.formatBillNumber(sale.id)
        val storeProfile = com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context)
        val headerLines = BengaliReceiptTranslator.resolveHeaderLines(storeProfile, isBengali)
        val totals = BengaliReceiptTranslator.calculateTotals(sale, items, customerRunningBalance)
        val includeUpiQr = StorePreferences.isPrintDynamicUpiQrEnabled(context)
        val upiPayeeName = storeProfile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val upiQrBlock = ThermalPrintingService.buildUpiQrBlock(
            sale = sale,
            totals = totals,
            shopName = upiPayeeName,
            billNo = billNo,
            isBengali = isBengali,
            storeProfile = storeProfile,
            includeUpiQr = includeUpiQr
        )

        val pdf = PdfDocument()
        val pageWidth = 595
        val qrExtraHeight = if (upiQrBlock != null) 245 else 0
        val pageHeight = maxOf(842, 430 + items.size * 24 + qrExtraHeight)
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 13f
            isAntiAlias = true
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        var y = 42f
        val margin = 32f
        val rightEdge = pageWidth - margin

        // 1. Header (saved store profile only, skipping empty lines)
        headerLines.forEachIndexed { idx, line ->
            paint.textAlign = Paint.Align.CENTER
            if (idx == 0) {
                paint.textSize = 20f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText(line, pageWidth / 2f, y, paint)
                y += 24f
            } else {
                paint.textSize = 12f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                canvas.drawText(line, pageWidth / 2f, y, paint)
                y += 18f
            }
        }

        y += 4f
        paint.strokeWidth = 1f
        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 22f

        // 2. Bill number and date & time
        val dateFormat = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US)
        val dateStr = dateFormat.format(Date(sale.datetime))
        paint.textSize = 12.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("${BengaliReceiptTranslator.billNoLabel(isBengali)} $billNo", margin, y, paint)

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("${BengaliReceiptTranslator.dateLabel(isBengali)} $dateStr", rightEdge, y, paint)
        y += 20f

        // 3. Customer name
        val custName = if (sale.customerName.isNotBlank()) sale.customerName else BengaliReceiptTranslator.walkInCustomer(isBengali)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("${BengaliReceiptTranslator.customerLabel(isBengali)} $custName", margin, y, paint)
        y += 16f

        val onlineOrderLabel = OnlineOrderSaleHelper.extractOnlineOrderLabel(sale)
        if (onlineOrderLabel != null) {
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(onlineOrderLabel, margin, y, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            y += 16f
        }

        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 20f

        // 4. Items table: name, quantity with unit, rate, total
        val colItem = margin
        val colQty = 285f
        val colRate = 455f
        val colTotal = rightEdge

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 12.5f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(BengaliReceiptTranslator.itemCol(isBengali), colItem, y, paint)
        canvas.drawText(BengaliReceiptTranslator.qtyCol(isBengali), colQty, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(BengaliReceiptTranslator.rateCol(isBengali), colRate, y, paint)
        canvas.drawText(BengaliReceiptTranslator.totalCol(isBengali), colTotal, y, paint)
        y += 12f
        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 20f

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textSize = 12f
        for (item in items) {
            val name = BengaliReceiptTranslator.getItemName(item, isBengali)
            val cleanName = if (name.length > 32) name.take(30) + ".." else name
            val qtyWithUnit = BengaliReceiptTranslator.formatQuantityWithUnit(item.quantity, item.unitType, isBengali)
            val rateStr = BengaliReceiptTranslator.formatCurrency(item.unitPrice, isBengali)
            val totalStr = BengaliReceiptTranslator.formatCurrency(item.subtotal, isBengali)

            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(cleanName, colItem, y, paint)
            canvas.drawText(qtyWithUnit, colQty, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(rateStr, colRate, y, paint)
            canvas.drawText(totalStr, colTotal, y, paint)
            y += 20f
        }

        y += 4f
        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 22f

        // 5. Summary Totals (hiding zero-value optional rows)
        val summaryLabelX = 330f

        fun drawSummaryRow(label: String, value: String, bold: Boolean = false, size: Float = 12.5f) {
            paint.textSize = size
            paint.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(label, summaryLabelX, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(value, rightEdge, y, paint)
            y += if (bold) 24f else 20f
        }

        drawSummaryRow(
            BengaliReceiptTranslator.subtotalLabel(isBengali),
            BengaliReceiptTranslator.formatCurrency(totals.subtotal, isBengali)
        )
        if (kotlin.math.abs(totals.discount) > 0.005) {
            drawSummaryRow(
                BengaliReceiptTranslator.discountLabel(sale, isBengali),
                BengaliReceiptTranslator.formatDiscount(totals.discount, isBengali)
            )
        }
        if (totals.couponDiscount > 0.005) {
            drawSummaryRow(
                BengaliReceiptTranslator.couponDiscountLabel(totals.couponCode, isBengali),
                BengaliReceiptTranslator.formatDiscount(totals.couponDiscount, isBengali)
            )
        }
        if (totals.loyaltyDiscount > 0.005) {
            drawSummaryRow(
                BengaliReceiptTranslator.loyaltyDiscountLabel(totals.loyaltyPointsRedeemed, isBengali),
                BengaliReceiptTranslator.formatDiscount(totals.loyaltyDiscount, isBengali)
            )
        }
        if (totals.deliveryCharge > 0.005) {
            drawSummaryRow(
                BengaliReceiptTranslator.deliveryChargeLabel(isBengali),
                BengaliReceiptTranslator.formatCurrency(totals.deliveryCharge, isBengali)
            )
        }
        if (kotlin.math.abs(totals.roundOff) > 0.005) {
            drawSummaryRow(
                BengaliReceiptTranslator.roundOffLabel(isBengali),
                BengaliReceiptTranslator.formatSignedCurrency(totals.roundOff, isBengali)
            )
        }
        drawSummaryRow(
            BengaliReceiptTranslator.netTotalLabel(isBengali),
            BengaliReceiptTranslator.formatCurrency(totals.netTotal, isBengali),
            bold = true,
            size = 14.5f
        )
        if (totals.showKhataBlock) {
            drawSummaryRow(
                BengaliReceiptTranslator.paymentModeLabel(isBengali),
                BengaliReceiptTranslator.translateSalePaymentMode(sale, isBengali)
            )
            BengaliReceiptTranslator.buildKhataReceiptRows(
                totals = totals,
                isBengali = isBengali,
                withColon = true
            ).forEach { row ->
                drawSummaryRow(row.label, row.value, bold = row.isBold)
            }
        } else {
            drawSummaryRow(
                BengaliReceiptTranslator.cashReceivedLabel(isBengali),
                BengaliReceiptTranslator.formatCurrency(totals.received, isBengali)
            )
            if (totals.change > 0.005) {
                drawSummaryRow(
                    BengaliReceiptTranslator.changeLabel(isBengali),
                    BengaliReceiptTranslator.formatCurrency(totals.change, isBengali)
                )
            }
            drawSummaryRow(
                BengaliReceiptTranslator.paymentModeLabel(isBengali),
                BengaliReceiptTranslator.translateSalePaymentMode(sale, isBengali)
            )
        }

        y += 8f
        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 22f

        // 6. Dynamic UPI QR Code (with prominent Pay amount callout)
        if (upiQrBlock != null) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 14.5f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(upiQrBlock.payAmountLine, pageWidth / 2f, y, paint)
            y += 18f

            paint.textSize = 12f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(upiQrBlock.caption, pageWidth / 2f, y, paint)
            y += 12f

            val qrBmp = QrCodeGenerator.generateBitmap(
                text = upiQrBlock.upiUrl,
                pixelSize = 160,
                quietZone = 4,
                minCellPx = 2
            )
            val qrLeft = (pageWidth - qrBmp.width) / 2f
            val qrPaint = Paint().apply {
                isAntiAlias = false
                isFilterBitmap = false
            }
            canvas.drawBitmap(qrBmp, qrLeft, y, qrPaint)
            y += qrBmp.height + 16f
            qrBmp.recycle()

            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 11.5f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(upiQrBlock.upiIdLine, pageWidth / 2f, y, paint)
            y += 14f
            canvas.drawLine(margin, y, rightEdge, y, paint)
            y += 20f
        }

        // 7. Loyalty earned & Thank-you line
        if (totals.loyaltyPointsEarned > 0.0) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 11.5f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(
                "★ ${BengaliReceiptTranslator.loyaltyEarnedLine(totals.loyaltyPointsEarned, isBengali)}",
                pageWidth / 2f,
                y,
                paint
            )
            y += 18f
        }
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        canvas.drawText(BengaliReceiptTranslator.footerMessage(isBengali), pageWidth / 2f, y, paint)

        pdf.finishPage(page)
        return pdf
    }

    /**
     * Prints a dedicated Online Order PDF slip (full customer bill + packing checkboxes +
     * Pickup/Delivery banner + time slot + phone/address + scannable Order QR) via Android PrintManager.
     */
    fun printOnlineOrderPdf(
        context: Context,
        order: OnlineOrder,
        isBengali: Boolean = false
    ) {
        if (order.items.isEmpty()) {
            Toast.makeText(
                context,
                if (isBengali) "খালি অর্ডার প্রিন্ট করা যাবে না" else "Cannot print an empty order",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(
                context,
                if (isBengali) "এই ডিভাইসে প্রিন্ট সার্ভিস উপলব্ধ নয়" else "Printing service not available on this device",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val cleanOrderNo = order.orderNumber.trim().removePrefix("#").ifBlank { order.id }
        val jobName = "OnlineOrder_$cleanOrderNo"

        val printAdapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: android.os.ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) return
                val pdf = buildOnlineOrderPdfDocument(
                    context = context,
                    order = order,
                    isBengali = isBengali
                )
                try {
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        pdf.writeTo(output)
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                } finally {
                    pdf.close()
                }
            }
        }

        printManager.print(jobName, printAdapter, PrintAttributes.Builder().build())
    }

    /**
     * Builds a single-page PdfDocument for an Online Order using the shared OnlineOrderSlipDocument
     * layout so PDF fallback prints match thermal slips (banner, checkboxes, bilingual items, QR).
     */
    fun buildOnlineOrderPdfDocument(
        context: Context,
        order: OnlineOrder,
        isBengali: Boolean = false
    ): PdfDocument {
        val storeProfile = com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context)
        val doc = OnlineOrderThermalPrinter.buildOnlineOrderSlipDocument(
            order = order,
            storeProfile = storeProfile,
            isBengali = isBengali
        )

        val pageWidth = 595
        val margin = 36f
        val rightEdge = pageWidth - margin
        val usableWidth = rightEdge - margin
        val centerX = pageWidth / 2f

        val normalTf = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val boldTf = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val italicTf = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)

        val paint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = true
            textSize = 12.5f
            typeface = normalTf
        }
        val boxStrokePaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            isAntiAlias = true
        }
        val bannerBgPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val bannerTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 14f
            typeface = boldTf
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }

        fun wrapText(text: String, textSize: Float, bold: Boolean, maxW: Float): List<String> {
            val clean = text.trim()
            if (clean.isEmpty()) return emptyList()
            paint.textSize = textSize
            paint.typeface = if (bold) boldTf else normalTf
            if (paint.measureText(clean) <= maxW) return listOf(clean)
            val lines = mutableListOf<String>()
            var current = StringBuilder()
            for (word in clean.split(Regex("\\s+"))) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxW) {
                    current = StringBuilder(candidate)
                } else {
                    if (current.isNotEmpty()) lines.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) lines.add(current.toString())
            return lines
        }

        val checkboxSize = 13f
        val checkboxGap = 9f
        val itemTextX = margin + checkboxSize + checkboxGap
        val itemNameColMaxW = (rightEdge - itemTextX - 115f).coerceAtLeast(180f)

        val wrappedAddress = doc.deliveryAddressLine?.let { wrapText(it, 12f, false, usableWidth) }.orEmpty()
        val wrappedNote = doc.customerNoteLine?.let { wrapText(it, 12f, false, usableWidth) }.orEmpty()
        val wrappedSlot = doc.timeSlotLine?.let { wrapText(it, 12.5f, true, usableWidth) }.orEmpty()
        val wrappedItems = doc.items.map { item ->
            item to wrapText(item.bilingualName, 12.5f, true, itemNameColMaxW)
        }

        val qrSizePx = 156
        val barcodeEstimatePx = if (doc.barcodePayload.isNotBlank()) 90 else 0
        val estimatedItemsHeight = wrappedItems.sumOf { (_, lines) -> lines.size * 18 + 24 }
        val estimatedMetaHeight = 140 + (wrappedSlot.size + wrappedAddress.size + wrappedNote.size) * 18
        val estimatedTotalsAndQrHeight = 180 + doc.preNetTotals.size * 22 + qrSizePx + barcodeEstimatePx + 100
        val pageHeight = maxOf(842, estimatedMetaHeight + estimatedItemsHeight + estimatedTotalsAndQrHeight)

        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        var y = 40f

        // 1. Store header
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 20f
        paint.typeface = boldTf
        canvas.drawText(doc.shopName, centerX, y, paint)
        y += 22f

        paint.textSize = 11.5f
        paint.typeface = normalTf
        doc.addressLine?.let {
            canvas.drawText(it, centerX, y, paint)
            y += 16f
        }
        doc.phoneLine?.let {
            canvas.drawText(it, centerX, y, paint)
            y += 16f
        }

        // 2. Bold Fulfillment Banner (PICKUP / DELIVERY)
        y += 6f
        val bannerHeight = 28f
        canvas.drawRoundRect(RectF(margin, y, rightEdge, y + bannerHeight), 4f, 4f, bannerBgPaint)
        canvas.drawText(doc.fulfillmentBanner, centerX, y + 19f, bannerTextPaint)
        y += bannerHeight + 20f

        // 3. Order meta block
        paint.textSize = 13.5f
        paint.typeface = boldTf
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(doc.orderNumberDisplay, margin, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(doc.statusLabel, rightEdge, y, paint)
        y += 18f

        paint.textSize = 12f
        paint.typeface = normalTf
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(doc.dateTimeLine, margin, y, paint)
        y += 18f

        paint.textSize = 12.5f
        paint.typeface = boldTf
        wrappedSlot.forEach { line ->
            canvas.drawText(line, margin, y, paint)
            y += 18f
        }
        canvas.drawText(doc.customerNameLine, margin, y, paint)
        y += 18f

        doc.customerPhoneLine?.let { phone ->
            canvas.drawText(phone, margin, y, paint)
            y += 18f
        }

        paint.textSize = 12f
        paint.typeface = normalTf
        wrappedAddress.forEach { line ->
            canvas.drawText(line, margin, y, paint)
            y += 17f
        }
        wrappedNote.forEach { line ->
            canvas.drawText(line, margin, y, paint)
            y += 17f
        }

        y += 4f
        paint.strokeWidth = 1.2f
        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 20f

        // 4. Items Header
        paint.textSize = 12f
        paint.typeface = boldTf
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(if (isBengali) "[ ] পণ্য ও প্যাকিং তালিকা" else "[ ] Item & Packing Checklist", margin, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(if (isBengali) "মূল্য" else "Amount", rightEdge, y, paint)
        y += 10f
        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 18f

        // 5. Bilingual Items with Packing Checkboxes
        wrappedItems.forEach { (item, nameLines) ->
            val boxTop = y - 11f
            canvas.drawRect(RectF(margin, boxTop, margin + checkboxSize, boxTop + checkboxSize), boxStrokePaint)

            paint.textSize = 12.5f
            paint.typeface = boldTf
            paint.textAlign = Paint.Align.LEFT
            nameLines.forEach { line ->
                canvas.drawText(line, itemTextX, y, paint)
                y += 17f
            }

            paint.textSize = 11.5f
            paint.typeface = normalTf
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(item.qtyAndRateLeft, itemTextX, y, paint)

            paint.typeface = boldTf
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(item.lineTotalRight, rightEdge, y, paint)
            y += 20f
        }

        paint.strokeWidth = 1.2f
        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 20f

        // 6. Totals & Payment Status
        val summaryLabelX = 320f
        doc.preNetTotals.forEach { row ->
            paint.textSize = 12.5f
            paint.typeface = normalTf
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(row.label, summaryLabelX, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(row.value, rightEdge, y, paint)
            y += 20f
        }

        paint.textSize = 15f
        paint.typeface = boldTf
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(doc.netTotalRow.label, summaryLabelX, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(doc.netTotalRow.value, rightEdge, y, paint)
        y += 22f

        paint.textSize = 12f
        paint.typeface = boldTf
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(doc.paymentStatusLine, margin, y, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(doc.itemsCountLine, rightEdge, y, paint)
        y += 16f

        canvas.drawLine(margin, y, rightEdge, y, paint)
        y += 20f

        // 7. Dynamic UPI Payment QR (or PAID stamp when already settled)
        val sharpPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
        }
        if (doc.isSettled && !doc.settledStampText.isNullOrBlank()) {
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 20f
            paint.typeface = boldTf
            val stampW = paint.measureText(doc.settledStampText) + 32f
            val stampH = 30f
            val stampTop = y - 6f
            canvas.drawRect(RectF(centerX - stampW / 2f, stampTop, centerX + stampW / 2f, stampTop + stampH), boxStrokePaint)
            canvas.drawText(doc.settledStampText, centerX, stampTop + 22f, paint)
            y = stampTop + stampH + 16f
        } else if (!doc.upiQrUrl.isNullOrBlank()) {
            doc.upiQrCaption?.let { caption ->
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = 12.5f
                paint.typeface = boldTf
                canvas.drawText(caption, centerX, y, paint)
                y += 10f
            }

            val qrBmp = QrCodeGenerator.generateBitmap(
                text = doc.upiQrUrl,
                pixelSize = qrSizePx,
                quietZone = 4,
                minCellPx = 2
            )
            val qrLeft = (pageWidth - qrBmp.width) / 2f
            canvas.drawBitmap(qrBmp, qrLeft, y, sharpPaint)
            y += qrBmp.height + 16f
            qrBmp.recycle()

            doc.upiQrNote?.let { note ->
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = 11f
                paint.typeface = normalTf
                canvas.drawText(note, centerX, y, paint)
                y += 16f
            }
        }

        // 8. Code 128 Short-Suffix Barcode above the thank-you line
        if (doc.barcodePayload.isNotBlank()) {
            val bcBmp = Code128BarcodeGenerator.generateThermalBitmap(
                payload = doc.barcodePayload,
                maxWidthDots = (usableWidth).toInt(),
                preferredModuleWidthDots = Code128BarcodeGenerator.DEFAULT_MODULE_WIDTH_DOTS,
                barHeightDots = 56,
                quietZoneModules = Code128BarcodeGenerator.DEFAULT_QUIET_ZONE_MODULES
            )
            val bcLeft = (pageWidth - bcBmp.width) / 2f
            canvas.drawBitmap(bcBmp, bcLeft, y, sharpPaint)
            y += bcBmp.height + 14f
            bcBmp.recycle()

            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 12.5f
            paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            canvas.drawText(doc.barcodeHumanReadableText, centerX, y, paint)
            y += 18f
        }

        // 9. Footer (Thank-you line)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12f
        paint.typeface = italicTf
        canvas.drawText(doc.footerLine, centerX, y, paint)

        pdf.finishPage(page)
        return pdf
    }
}
