package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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

    fun shareViaWhatsApp(context: Context, phone: String, message: String) {
        if (message.isBlank()) return
        try {
            val cleanPhone = phone.replace(Regex("[^0-9]"), "")
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = android.net.Uri.parse("https://api.whatsapp.com/send?phone=$cleanPhone&text=${java.net.URLEncoder.encode(message, "UTF-8")}")
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            shareReceiptIntent(context, message, "Receipt Invoice")
        }
    }

    fun shareViaSms(context: Context, phone: String, message: String) {
        if (message.isBlank()) return
        if (!CreditSmsManager.openSmsAppFallback(context, phone, message)) {
            shareReceiptIntent(context, message, "Receipt Invoice")
        }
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
        if (!totals.isCreditOrDue || totals.received > 0.005) {
            drawSummaryRow(
                BengaliReceiptTranslator.cashReceivedLabel(isBengali),
                BengaliReceiptTranslator.formatCurrency(totals.received, isBengali)
            )
        }
        if (totals.isCreditOrDue) {
            drawSummaryRow(
                BengaliReceiptTranslator.dueAmountLabel(isBengali),
                BengaliReceiptTranslator.formatCurrency(totals.due, isBengali),
                bold = true
            )
            if (kotlin.math.abs(totals.previousDue) > 0.005) {
                drawSummaryRow(
                    BengaliReceiptTranslator.previousDueLabel(isBengali),
                    BengaliReceiptTranslator.formatCurrency(totals.previousDue, isBengali),
                    bold = false
                )
            }
            drawSummaryRow(
                BengaliReceiptTranslator.totalDueLabel(isBengali),
                BengaliReceiptTranslator.formatCurrency(totals.totalDue, isBengali),
                bold = true
            )
        } else if (totals.change > 0.005) {
            drawSummaryRow(
                BengaliReceiptTranslator.changeLabel(isBengali),
                BengaliReceiptTranslator.formatCurrency(totals.change, isBengali)
            )
        }
        drawSummaryRow(
            BengaliReceiptTranslator.paymentModeLabel(isBengali),
            BengaliReceiptTranslator.translatePaymentMode(sale.paymentMode, isBengali)
        )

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

        // 7. Thank-you line
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 12f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        canvas.drawText(BengaliReceiptTranslator.footerMessage(isBengali), pageWidth / 2f, y, paint)

        pdf.finishPage(page)
        return pdf
    }
}
