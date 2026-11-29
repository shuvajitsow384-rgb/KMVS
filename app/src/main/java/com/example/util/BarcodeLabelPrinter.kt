package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.data.model.Product
import java.io.FileOutputStream

object BarcodeLabelPrinter {

    /**
     * Generates a 1D Code128 / Barcode bitmap on Canvas.
     */
    fun generateBarcodeBitmap(code: String, width: Int = 400, height: Int = 120): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = false
        }

        // Pseudo-barcode pattern derived deterministically from characters in string
        val cleanCode = code.ifBlank { "00000000" }
        val barCount = 60
        val barWidth = width.toFloat() / (barCount * 1.5f)

        var currentX = 20f
        // Start guard pattern
        canvas.drawRect(currentX, 10f, currentX + barWidth * 2, height - 30f, paint)
        currentX += barWidth * 4

        for (i in 0 until barCount) {
            val charCode = cleanCode[i % cleanCode.length].code
            val isThick = ((charCode + i * 7) % 3) == 0
            val isGap = ((charCode + i * 3) % 2) == 0

            if (!isGap) {
                val w = if (isThick) barWidth * 2.2f else barWidth
                canvas.drawRect(currentX, 10f, currentX + w, height - 30f, paint)
            }
            currentX += if (isThick) barWidth * 2.5f else barWidth * 1.5f
            if (currentX > width - 30f) break
        }

        // End guard pattern
        canvas.drawRect(width - 25f, 10f, width - 20f, height - 30f, paint)

        // Draw human-readable text beneath barcode
        val textPaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 22f
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(cleanCode, width / 2f, height - 8f, textPaint)

        return bitmap
    }

    /**
     * Print barcode labels using system PrintManager.
     */
    fun printLabels(
        context: Context,
        product: Product,
        labelCount: Int = 24,
        isThermal: Boolean = false
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "AmarDukan_Barcode_${product.nameEn.ifBlank { product.nameBn }}"

        val printAdapter = object : PrintDocumentAdapter() {
            private var pdfDocument: PdfDocument? = null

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

                val pages = if (isThermal) labelCount else ((labelCount + 23) / 24)
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pages)
                    .build()

                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                pdfDocument = PdfDocument()

                val paint = Paint().apply { isAntiAlias = true }
                val titlePaint = Paint().apply {
                    color = Color.BLACK
                    textSize = 12f
                    isFakeBoldText = true
                    isAntiAlias = true
                }
                val pricePaint = Paint().apply {
                    color = Color.parseColor("#0F5132")
                    textSize = 13f
                    isFakeBoldText = true
                    isAntiAlias = true
                }
                val mrpPaint = Paint().apply {
                    color = Color.GRAY
                    textSize = 10f
                    isAntiAlias = true
                }

                val barcodeBitmap = generateBarcodeBitmap(product.barcode.ifBlank { product.id.take(8) })

                if (isThermal) {
                    // Thermal 50mm x 25mm label (approx 142 x 71 points)
                    for (i in 0 until labelCount) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback?.onWriteCancelled()
                            return
                        }
                        val pageInfo = PdfDocument.PageInfo.Builder(142, 71, i + 1).create()
                        val page = pdfDocument!!.startPage(pageInfo)
                        val canvas = page.canvas

                        canvas.drawText("Kali Mata Variety Store", 10f, 12f, Paint().apply { textSize = 7f; color = Color.DKGRAY })
                        canvas.drawText(product.nameEn.take(18), 10f, 22f, titlePaint)
                        canvas.drawBitmap(barcodeBitmap, null, Rect(10, 25, 132, 50), paint)
                        canvas.drawText("Price: Rs. ${product.sellingPrice}", 10f, 62f, pricePaint)
                        if (product.mrp > 0) {
                            canvas.drawText("MRP: Rs. ${product.mrp}", 85f, 62f, mrpPaint)
                        }

                        pdfDocument!!.finishPage(page)
                    }
                } else {
                    // A4 sheet: 3 columns x 8 rows = 24 labels per sheet (595 x 842 points)
                    val cols = 3
                    val rows = 8
                    val colWidth = 180
                    val rowHeight = 95
                    val startX = 30
                    val startY = 40

                    val totalPages = (labelCount + 23) / 24
                    var labelsDrawn = 0

                    for (p in 0 until totalPages) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback?.onWriteCancelled()
                            return
                        }
                        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, p + 1).create()
                        val page = pdfDocument!!.startPage(pageInfo)
                        val canvas = page.canvas

                        for (r in 0 until rows) {
                            for (c in 0 until cols) {
                                if (labelsDrawn >= labelCount) break

                                val x = startX + c * colWidth
                                val y = startY + r * rowHeight

                                // Draw label border
                                val borderPaint = Paint().apply {
                                    color = Color.LTGRAY
                                    style = Paint.Style.STROKE
                                    strokeWidth = 0.5f
                                }
                                canvas.drawRect(x.toFloat(), y.toFloat(), (x + colWidth - 10).toFloat(), (y + rowHeight - 8).toFloat(), borderPaint)

                                // Store brand & Product name
                                canvas.drawText("Kali Mata Variety", (x + 8).toFloat(), (y + 14).toFloat(), Paint().apply { textSize = 8f; color = Color.GRAY })
                                val displayName = if (product.nameEn.isNotBlank()) product.nameEn else product.nameBn
                                canvas.drawText(displayName.take(20), (x + 8).toFloat(), (y + 27).toFloat(), titlePaint)

                                // Barcode
                                canvas.drawBitmap(barcodeBitmap, null, Rect(x + 8, y + 30, x + colWidth - 18, y + 65), paint)

                                // Price and MRP
                                canvas.drawText("Rs. ${product.sellingPrice}", (x + 8).toFloat(), (y + 78).toFloat(), pricePaint)
                                if (product.mrp > 0) {
                                    canvas.drawText("MRP: Rs. ${product.mrp}", (x + 90).toFloat(), (y + 78).toFloat(), mrpPaint)
                                }

                                labelsDrawn++
                            }
                        }
                        pdfDocument!!.finishPage(page)
                    }
                }

                try {
                    val outputStream = FileOutputStream(destination?.fileDescriptor)
                    pdfDocument!!.writeTo(outputStream)
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                } finally {
                    pdfDocument?.close()
                }
            }
        }

        printManager.print(jobName, printAdapter, PrintAttributes.Builder().build())
    }
}
