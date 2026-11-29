package com.example.util

import android.content.Context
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
import com.example.data.model.ReturnItem
import com.example.data.model.SaleReturn
import com.example.data.store.StoreInfoManager
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object ReturnVoucherPrinter {

    fun formatVoucherText(
        context: Context,
        saleReturn: SaleReturn,
        items: List<ReturnItem>,
        isBn: Boolean = false
    ): String {
        val store = StoreInfoManager.getReceiptStoreProfile(context)
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(saleReturn.datetime))
        val voucherNo = saleReturn.voucherNumber.ifBlank { saleReturn.id }
        val refBill = BengaliReceiptTranslator.formatBillNumber(saleReturn.saleId)
        val returnedItems = items.filterNot { ReturnExchangeCalculator.isReplacementItem(it) }
        val replacementItems = items.filter { ReturnExchangeCalculator.isReplacementItem(it) }
        val isReplace = saleReturn.type.equals(ReturnExchangeCalculator.TYPE_REPLACE, ignoreCase = true) || replacementItems.isNotEmpty()

        val returnedTotal = if (returnedItems.isNotEmpty()) {
            ReturnExchangeCalculator.round2(returnedItems.sumOf { it.subtotal })
        } else {
            ReturnExchangeCalculator.round2(saleReturn.totalRefundAmount.coerceAtLeast(0.0))
        }
        val replacementTotal = ReturnExchangeCalculator.round2(replacementItems.sumOf { it.subtotal })
        val settlement = ReturnExchangeCalculator.calculateSettlement(returnedTotal, replacementTotal)

        return buildString {
            appendLine(store.storeName.ifBlank { "Kali Mata Variety Store" })
            if (store.address.isNotBlank()) appendLine(store.address)
            if (store.phone.isNotBlank()) appendLine("Ph: ${store.phone}")
            appendLine("------------------------------")
            appendLine(
                if (isReplace) {
                    if (isBn) "বদল / প্রতিস্থাপন ভাউচার" else "EXCHANGE / REPLACEMENT VOUCHER"
                } else {
                    if (isBn) "ফেরত ভাউচার" else "RETURN / REFUND VOUCHER"
                }
            )
            appendLine("Voucher #: $voucherNo")
            appendLine("Ref Bill : $refBill")
            appendLine("Date     : $dateStr")
            appendLine("Customer : ${saleReturn.customerName.ifBlank { "Walk-in Customer" }}")
            if (saleReturn.staffName.isNotBlank()) {
                appendLine("Staff    : ${saleReturn.staffName}")
            }
            appendLine("------------------------------")

            if (returnedItems.isNotEmpty()) {
                appendLine(if (isBn) "ফেরত আইটেম:" else "RETURNED ITEMS:")
                returnedItems.forEach { item ->
                    val name = if (isBn) item.productNameBn.ifBlank { item.productNameEn } else item.productNameEn.ifBlank { item.productNameBn }
                    val qtyLabel = ReturnExchangeCalculator.formatQuantity(item.quantity, item.unitType)
                    appendLine("• $name ($qtyLabel) = ₹${"%.2f".format(item.subtotal)}")
                }
                appendLine("Returned Value: ₹${"%.2f".format(returnedTotal)}")
            }

            if (replacementItems.isNotEmpty()) {
                appendLine("------------------------------")
                appendLine(if (isBn) "প্রতিস্থাপন আইটেম:" else "REPLACEMENT ITEMS:")
                replacementItems.forEach { item ->
                    val name = if (isBn) item.productNameBn.ifBlank { item.productNameEn } else item.productNameEn.ifBlank { item.productNameBn }
                    val qtyLabel = ReturnExchangeCalculator.formatQuantity(item.quantity, item.unitType)
                    appendLine("• $name ($qtyLabel) = ₹${"%.2f".format(item.subtotal)}")
                }
                appendLine("Replacement Value: ₹${"%.2f".format(replacementTotal)}")
            }

            appendLine("------------------------------")
            when {
                settlement.isCollectFromCustomer -> {
                    appendLine(
                        if (isBn) "অতিরিক্ত আদায়: ₹${"%.2f".format(settlement.netDelta)} (${saleReturn.paymentMode})"
                        else "Extra Collected: ₹${"%.2f".format(settlement.netDelta)} (${saleReturn.paymentMode})"
                    )
                }
                settlement.isRefundToCustomer -> {
                    appendLine(
                        if (isBn) "মোট ফেরত প্রদান: ₹${"%.2f".format(abs(settlement.netDelta))} (${saleReturn.paymentMode})"
                        else "Total Refunded: ₹${"%.2f".format(abs(settlement.netDelta))} (${saleReturn.paymentMode})"
                    )
                }
                else -> {
                    appendLine(if (isBn) "সমমূল্য বিনিময়: ₹0.00" else "Even Exchange: ₹0.00")
                }
            }
            if (saleReturn.note.isNotBlank()) {
                appendLine("Note: ${saleReturn.note}")
            }
            appendLine("------------------------------")
            appendLine(if (isBn) "ধন্যবাদ!" else "Thank you!")
        }
    }

    fun shareVoucherText(
        context: Context,
        saleReturn: SaleReturn,
        items: List<ReturnItem>,
        isBn: Boolean = false
    ) {
        val text = formatVoucherText(context, saleReturn, items, isBn)
        ReceiptPrinter.shareReceiptIntent(
            context = context,
            receiptText = text,
            subject = "Return Voucher #${saleReturn.voucherNumber.ifBlank { saleReturn.id }}"
        )
    }

    fun shareVoucherWhatsApp(
        context: Context,
        phone: String,
        saleReturn: SaleReturn,
        items: List<ReturnItem>,
        isBn: Boolean = false
    ) {
        val text = formatVoucherText(context, saleReturn, items, isBn)
        ReceiptPrinter.shareViaWhatsApp(context, phone, text)
    }

    fun printVoucherPdf(
        context: Context,
        saleReturn: SaleReturn,
        items: List<ReturnItem>,
        isBn: Boolean = false
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Printing service unavailable", Toast.LENGTH_SHORT).show()
            return
        }
        val voucherNo = saleReturn.voucherNumber.ifBlank { saleReturn.id }
        val jobName = "Voucher_${voucherNo.replace("[^A-Za-z0-9_-]".toRegex(), "")}"

        val adapter = object : PrintDocumentAdapter() {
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
                val pdf = buildVoucherPdfDocument(context, saleReturn, items, isBn)
                try {
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        pdf.writeTo(out)
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                } finally {
                    pdf.close()
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    fun buildVoucherPdfDocument(
        context: Context,
        saleReturn: SaleReturn,
        items: List<ReturnItem>,
        isBn: Boolean = false
    ): PdfDocument {
        val store = StoreInfoManager.getReceiptStoreProfile(context)
        val returnedItems = items.filterNot { ReturnExchangeCalculator.isReplacementItem(it) }
        val replacementItems = items.filter { ReturnExchangeCalculator.isReplacementItem(it) }
        val isReplace = saleReturn.type.equals(ReturnExchangeCalculator.TYPE_REPLACE, ignoreCase = true) || replacementItems.isNotEmpty()
        val returnedTotal = if (returnedItems.isNotEmpty()) {
            ReturnExchangeCalculator.round2(returnedItems.sumOf { it.subtotal })
        } else {
            ReturnExchangeCalculator.round2(saleReturn.totalRefundAmount.coerceAtLeast(0.0))
        }
        val replacementTotal = ReturnExchangeCalculator.round2(replacementItems.sumOf { it.subtotal })
        val settlement = ReturnExchangeCalculator.calculateSettlement(returnedTotal, replacementTotal)

        val pageWidth = 300
        val estimatedHeight = (360 + (returnedItems.size + replacementItems.size) * 28).coerceAtLeast(420)
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, estimatedHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val centerBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 9.5f
            textAlign = Paint.Align.CENTER
        }
        val leftText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 9.5f
            textAlign = Paint.Align.LEFT
        }
        val leftBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val rightBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        var y = 24f
        val margin = 14f
        val rightX = pageWidth - margin

        canvas.drawText(store.storeName.ifBlank { "Kali Mata Variety Store" }, pageWidth / 2f, y, centerBold)
        y += 14f
        if (store.address.isNotBlank()) {
            canvas.drawText(store.address.take(44), pageWidth / 2f, y, centerSub)
            y += 12f
        }
        if (store.phone.isNotBlank()) {
            canvas.drawText("Ph: ${store.phone}", pageWidth / 2f, y, centerSub)
            y += 14f
        }

        canvas.drawLine(margin, y, rightX, y, linePaint)
        y += 16f

        val headerTitle = if (isReplace) {
            if (isBn) "বদল / প্রতিস্থাপন ভাউচার" else "EXCHANGE VOUCHER"
        } else {
            if (isBn) "ফেরত ভাউচার" else "RETURN VOUCHER"
        }
        canvas.drawText(headerTitle, pageWidth / 2f, y, centerBold)
        y += 16f

        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(saleReturn.datetime))
        canvas.drawText("Voucher: #${saleReturn.voucherNumber.ifBlank { saleReturn.id }}", margin, y, leftBold)
        y += 13f
        canvas.drawText("Ref Bill: ${BengaliReceiptTranslator.formatBillNumber(saleReturn.saleId)}", margin, y, leftText)
        y += 13f
        canvas.drawText("Date: $dateStr", margin, y, leftText)
        y += 13f
        canvas.drawText("Customer: ${saleReturn.customerName.ifBlank { "Walk-in Customer" }}", margin, y, leftText)
        y += 13f
        if (saleReturn.staffName.isNotBlank()) {
            canvas.drawText("Staff: ${saleReturn.staffName}", margin, y, leftText)
            y += 13f
        }

        canvas.drawLine(margin, y, rightX, y, linePaint)
        y += 15f

        if (returnedItems.isNotEmpty()) {
            canvas.drawText(if (isBn) "ফেরত আইটেম" else "RETURNED ITEMS", margin, y, leftBold)
            y += 14f
            returnedItems.forEach { item ->
                val name = (if (isBn) item.productNameBn.ifBlank { item.productNameEn } else item.productNameEn).take(26)
                val qtyStr = ReturnExchangeCalculator.formatQuantity(item.quantity, item.unitType)
                canvas.drawText(name, margin, y, leftText)
                canvas.drawText("₹${"%.2f".format(item.subtotal)}", rightX, y, rightBold)
                y += 12f
                canvas.drawText("  $qtyStr @ ₹${"%.2f".format(item.unitPrice)}", margin, y, centerSub.apply { textAlign = Paint.Align.LEFT })
                centerSub.textAlign = Paint.Align.CENTER
                y += 14f
            }
        }

        if (replacementItems.isNotEmpty()) {
            canvas.drawLine(margin, y, rightX, y, linePaint)
            y += 14f
            canvas.drawText(if (isBn) "প্রতিস্থাপন আইটেম" else "REPLACEMENT ITEMS", margin, y, leftBold)
            y += 14f
            replacementItems.forEach { item ->
                val name = (if (isBn) item.productNameBn.ifBlank { item.productNameEn } else item.productNameEn).take(26)
                val qtyStr = ReturnExchangeCalculator.formatQuantity(item.quantity, item.unitType)
                canvas.drawText(name, margin, y, leftText)
                canvas.drawText("₹${"%.2f".format(item.subtotal)}", rightX, y, rightBold)
                y += 12f
                canvas.drawText("  $qtyStr @ ₹${"%.2f".format(item.unitPrice)}", margin, y, centerSub.apply { textAlign = Paint.Align.LEFT })
                centerSub.textAlign = Paint.Align.CENTER
                y += 14f
            }
        }

        canvas.drawLine(margin, y, rightX, y, linePaint)
        y += 16f

        canvas.drawText(if (isBn) "ফেরত মূল্য:" else "Returned Value:", margin, y, leftText)
        canvas.drawText("₹${"%.2f".format(returnedTotal)}", rightX, y, rightBold)
        y += 14f

        if (isReplace) {
            canvas.drawText(if (isBn) "প্রতিস্থাপন মূল্য:" else "Replacement Value:", margin, y, leftText)
            canvas.drawText("₹${"%.2f".format(replacementTotal)}", rightX, y, rightBold)
            y += 14f
        }

        val settleLabel = when {
            settlement.isCollectFromCustomer -> if (isBn) "অতিরিক্ত আদায় (${saleReturn.paymentMode})" else "Extra Collected (${saleReturn.paymentMode})"
            settlement.isRefundToCustomer -> if (isBn) "ফেরত প্রদান (${saleReturn.paymentMode})" else "Total Refunded (${saleReturn.paymentMode})"
            else -> if (isBn) "সমমূল্য বিনিময়" else "Even Exchange"
        }
        val settleAmount = when {
            settlement.isCollectFromCustomer -> "₹${"%.2f".format(settlement.netDelta)}"
            settlement.isRefundToCustomer -> "₹${"%.2f".format(abs(settlement.netDelta))}"
            else -> "₹0.00"
        }
        canvas.drawText(settleLabel, margin, y, leftBold)
        canvas.drawText(settleAmount, rightX, y, rightBold)
        y += 16f

        if (saleReturn.note.isNotBlank()) {
            canvas.drawText("Note: ${saleReturn.note.take(40)}", margin, y, leftText)
            y += 14f
        }

        canvas.drawLine(margin, y, rightX, y, linePaint)
        y += 16f
        canvas.drawText(if (isBn) "ধন্যবাদ!" else "Thank you for shopping with us!", pageWidth / 2f, y, centerSub)

        pdf.finishPage(page)
        return pdf
    }
}
