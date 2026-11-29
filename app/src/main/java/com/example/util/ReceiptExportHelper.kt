package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.store.StoreInfoManager
import com.example.ui.screens.StorePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Generates crisp receipt PNG images and PDF files for WhatsApp / Share Sheet export,
 * and launches external UPI payment apps from generated UPI payment links.
 */
object ReceiptExportHelper {

    private const val EXPORT_SUBDIR = "receipt_exports"

    private fun ensureExportDir(context: Context): File {
        val dir = File(context.cacheDir, EXPORT_SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        // Keep cache tidy by pruning files older than 24h
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
        return dir
    }

    private fun toFileProviderUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    suspend fun generateReceiptPdfUri(
        context: Context,
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean,
        customerRunningBalance: Double?
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val billTag = BengaliReceiptTranslator.formatBillNumber(sale.id).removePrefix("#")
            val exportFile = File(ensureExportDir(context), "Bill_${billTag}.pdf")
            val pdf = ReceiptPrinter.buildReceiptPdfDocument(
                context = context,
                sale = sale,
                items = items,
                isBengali = isBengali,
                customerRunningBalance = customerRunningBalance
            )
            try {
                FileOutputStream(exportFile).use { out ->
                    pdf.writeTo(out)
                }
            } finally {
                pdf.close()
            }
            toFileProviderUri(context, exportFile)
        }
    }

    suspend fun generateReceiptPngUri(
        context: Context,
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean,
        customerRunningBalance: Double?
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val billTag = BengaliReceiptTranslator.formatBillNumber(sale.id).removePrefix("#")
            val exportFile = File(ensureExportDir(context), "Bill_${billTag}.png")
            val bitmap = renderCrispPaperReceiptBitmap(
                context = context,
                sale = sale,
                items = items,
                isBengali = isBengali,
                customerRunningBalance = customerRunningBalance
            )
            try {
                FileOutputStream(exportFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } finally {
                bitmap.recycle()
            }
            toFileProviderUri(context, exportFile)
        }
    }

    fun shareFileToWhatsApp(
        context: Context,
        uri: Uri,
        mimeType: String,
        caption: String,
        chooserTitle: String
    ) {
        val targetPackage = resolveInstalledWhatsAppPackage(context)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            if (caption.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, caption)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (targetPackage != null) {
                setPackage(targetPackage)
            }
        }
        try {
            if (targetPackage != null) {
                context.startActivity(sendIntent)
            } else {
                val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(chooser)
            }
        } catch (_: Exception) {
            val fallback = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                chooserTitle
            )
            try {
                context.startActivity(fallback)
            } catch (e: Exception) {
                Toast.makeText(context, "Could not share receipt: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun resolveInstalledWhatsAppPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val installed = runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
                true
            }.getOrDefault(false)
            if (installed) return pkg
        }
        return null
    }

    private fun renderCrispPaperReceiptBitmap(
        context: Context,
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean,
        customerRunningBalance: Double?
    ): Bitmap {
        val width = 820
        val outerPad = 36f
        val innerMargin = 44f
        val contentLeft = outerPad + innerMargin
        val contentRight = width - outerPad - innerMargin
        val contentWidth = (contentRight - contentLeft).toInt()

        val storeProfile = StoreInfoManager.getReceiptStoreProfile(context)
        val headerLines = BengaliReceiptTranslator.resolveHeaderLines(storeProfile, isBengali)
        val totals = BengaliReceiptTranslator.calculateTotals(sale, items, customerRunningBalance)
        val billNo = BengaliReceiptTranslator.formatBillNumber(sale.id)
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

        val dateStr = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US).format(Date(sale.datetime))
        val custName = if (sale.customerName.isNotBlank()) sale.customerName else BengaliReceiptTranslator.walkInCustomer(isBengali)

        // Precompute item StaticLayouts so long Bengali/English product names wrap cleanly
        val itemNamePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemNameWidth = (contentWidth * 0.44f).toInt()
        val itemLayouts = items.map { item ->
            val name = BengaliReceiptTranslator.getItemName(item, isBengali)
            StaticLayout.Builder.obtain(name, 0, name.length, itemNamePaint, itemNameWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2)
                .build()
        }

        val summaryRows = buildList {
            add(Triple(BengaliReceiptTranslator.subtotalLabel(isBengali), BengaliReceiptTranslator.formatCurrency(totals.subtotal, isBengali), false))
            if (abs(totals.discount) > 0.005) {
                add(Triple(BengaliReceiptTranslator.discountLabel(sale, isBengali), BengaliReceiptTranslator.formatDiscount(totals.discount, isBengali), false))
            }
            if (abs(totals.roundOff) > 0.005) {
                add(Triple(BengaliReceiptTranslator.roundOffLabel(isBengali), BengaliReceiptTranslator.formatSignedCurrency(totals.roundOff, isBengali), false))
            }
            add(Triple(BengaliReceiptTranslator.netTotalLabel(isBengali), BengaliReceiptTranslator.formatCurrency(totals.netTotal, isBengali), true))
            if (!totals.isCreditOrDue || totals.received > 0.005) {
                add(Triple(BengaliReceiptTranslator.cashReceivedLabel(isBengali), BengaliReceiptTranslator.formatCurrency(totals.received, isBengali), false))
            }
            if (totals.isCreditOrDue) {
                add(Triple(BengaliReceiptTranslator.dueAmountLabel(isBengali), BengaliReceiptTranslator.formatCurrency(totals.due, isBengali), true))
                if (abs(totals.previousDue) > 0.005) {
                    add(Triple(BengaliReceiptTranslator.previousDueLabel(isBengali), BengaliReceiptTranslator.formatCurrency(totals.previousDue, isBengali), false))
                }
                add(Triple(BengaliReceiptTranslator.totalDueLabel(isBengali), BengaliReceiptTranslator.formatCurrency(totals.totalDue, isBengali), true))
            } else if (totals.change > 0.005) {
                add(Triple(BengaliReceiptTranslator.changeLabel(isBengali), BengaliReceiptTranslator.formatCurrency(totals.change, isBengali), false))
            }
            add(Triple(BengaliReceiptTranslator.paymentModeLabel(isBengali), BengaliReceiptTranslator.translatePaymentMode(sale.paymentMode, isBengali), false))
        }

        val itemsBlockHeight = itemLayouts.sumOf { maxOf(it.height, 34) + 18 }
        val headerBlockHeight = 46 + (headerLines.size - 1) * 30 + 36
        val qrBlockHeight = if (upiQrBlock != null) 380 else 0
        val totalHeight = outerPad.toInt() * 2 +
            44 + // serrated top + pad
            headerBlockHeight +
            106 + // bill no + customer + dividers
            46 + // table header
            itemsBlockHeight +
            summaryRows.size * 38 + 44 +
            qrBlockHeight +
            76 // footer + serrated bottom

        val bitmap = Bitmap.createBitmap(width, maxOf(totalHeight, 620), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#F5F3EF"))

        val cardTop = outerPad
        val cardBottom = bitmap.height - outerPad
        val cardLeft = outerPad
        val cardRight = width - outerPad
        val toothW = 20f
        val toothH = 11f

        // Crisp paper silhouette with serrated top and bottom edges
        val paperPath = Path().apply {
            moveTo(cardLeft, cardTop + toothH)
            var x = cardLeft
            while (x < cardRight - 0.5f) {
                val next = minOf(x + toothW, cardRight)
                val mid = (x + next) / 2f
                lineTo(mid, cardTop)
                lineTo(next, cardTop + toothH)
                x = next
            }
            lineTo(cardRight, cardBottom - toothH)
            x = cardRight
            while (x > cardLeft + 0.5f) {
                val prev = maxOf(x - toothW, cardLeft)
                val mid = (x + prev) / 2f
                lineTo(mid, cardBottom)
                lineTo(prev, cardBottom - toothH)
                x = prev
            }
            close()
        }
        canvas.drawPath(paperPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        })
        canvas.drawPath(paperPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        })

        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
        }

        var y = cardTop + toothH + 46f

        // Store Header
        headerLines.forEachIndexed { idx, line ->
            textPaint.textAlign = Paint.Align.CENTER
            if (idx == 0) {
                textPaint.textSize = 34f
                textPaint.color = Color.parseColor("#0F172A")
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText(line, width / 2f, y, textPaint)
                y += 38f
            } else {
                textPaint.textSize = 22f
                textPaint.color = Color.parseColor("#475569")
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                canvas.drawText(line, width / 2f, y, textPaint)
                y += 28f
            }
        }

        y += 8f
        canvas.drawLine(contentLeft, y, contentRight, y, dashPaint)
        y += 34f

        // Bill No & Date
        textPaint.textSize = 23f
        textPaint.color = Color.parseColor("#0F172A")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("${BengaliReceiptTranslator.billNoLabel(isBengali)} $billNo", contentLeft, y, textPaint)

        textPaint.textSize = 21f
        textPaint.color = Color.parseColor("#475569")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(dateStr, contentRight, y, textPaint)
        y += 32f

        // Customer Name
        textPaint.textSize = 22f
        textPaint.color = Color.parseColor("#1E293B")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("${BengaliReceiptTranslator.customerLabel(isBengali)} $custName", contentLeft, y, textPaint)
        y += 22f

        canvas.drawLine(contentLeft, y, contentRight, y, dashPaint)
        y += 32f

        // Table Header
        val colQtyRight = contentLeft + contentWidth * 0.64f
        val colRateRight = contentLeft + contentWidth * 0.81f
        textPaint.textSize = 21f
        textPaint.color = Color.parseColor("#475569")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(BengaliReceiptTranslator.itemCol(isBengali), contentLeft, y, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(BengaliReceiptTranslator.qtyCol(isBengali), colQtyRight, y, textPaint)
        canvas.drawText(BengaliReceiptTranslator.rateCol(isBengali), colRateRight, y, textPaint)
        canvas.drawText(BengaliReceiptTranslator.totalCol(isBengali), contentRight, y, textPaint)
        y += 16f
        canvas.drawLine(contentLeft, y, contentRight, y, Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 2f
        })
        y += 26f

        // Item Rows
        items.forEachIndexed { idx, item ->
            val layout = itemLayouts[idx]
            canvas.save()
            canvas.translate(contentLeft, y - 20f)
            layout.draw(canvas)
            canvas.restore()

            textPaint.textSize = 22f
            textPaint.color = Color.parseColor("#334155")
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(
                BengaliReceiptTranslator.formatQuantityWithUnit(item.quantity, item.unitType, isBengali),
                colQtyRight,
                y,
                textPaint
            )
            canvas.drawText(
                BengaliReceiptTranslator.formatCurrency(item.unitPrice, isBengali),
                colRateRight,
                y,
                textPaint
            )
            textPaint.color = Color.parseColor("#0F172A")
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(
                BengaliReceiptTranslator.formatCurrency(item.subtotal, isBengali),
                contentRight,
                y,
                textPaint
            )
            y += maxOf(layout.height, 34) + 18f
        }

        y += 4f
        canvas.drawLine(contentLeft, y, contentRight, y, dashPaint)
        y += 32f

        // Decluttered Totals
        summaryRows.forEach { (label, value, bold) ->
            val isDueLabel = label.contains("Due", ignoreCase = true) || label.contains("বকেয়া") || label.contains("বকেয়া")
            textPaint.textSize = if (bold) 25f else 22f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            textPaint.color = if (bold) Color.parseColor("#0F172A") else Color.parseColor("#475569")
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(label, contentLeft, y, textPaint)

            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.color = when {
                isDueLabel && bold -> Color.parseColor("#B91C1C")
                else -> Color.parseColor("#0F172A")
            }
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(value, contentRight, y, textPaint)
            y += 38f
        }

        y += 6f
        canvas.drawLine(contentLeft, y, contentRight, y, dashPaint)
        y += 30f

        // QR Code Section with Pay amount badge
        if (upiQrBlock != null) {
            val badgeRect = RectF(width / 2f - 170f, y - 24f, width / 2f + 170f, y + 20f)
            canvas.drawRoundRect(badgeRect, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#DCFCE7")
            })
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = 26f
            textPaint.color = Color.parseColor("#166534")
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(upiQrBlock.payAmountLine, width / 2f, y + 7f, textPaint)
            y += 46f

            textPaint.textSize = 21f
            textPaint.color = Color.parseColor("#334155")
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(upiQrBlock.caption, width / 2f, y, textPaint)
            y += 18f

            val qrBmp = QrCodeGenerator.generateBitmap(
                text = upiQrBlock.upiUrl,
                pixelSize = 230,
                quietZone = 4,
                minCellPx = 3
            )
            canvas.drawBitmap(qrBmp, (width - qrBmp.width) / 2f, y, Paint().apply {
                isAntiAlias = false
                isFilterBitmap = false
            })
            y += qrBmp.height + 28f
            qrBmp.recycle()

            textPaint.textSize = 20f
            textPaint.color = Color.parseColor("#475569")
            canvas.drawText(upiQrBlock.upiIdLine, width / 2f, y, textPaint)
            y += 28f

            canvas.drawLine(contentLeft, y, contentRight, y, dashPaint)
            y += 32f
        }

        // Thank-you Footer
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 22f
        textPaint.color = Color.parseColor("#475569")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        canvas.drawText(BengaliReceiptTranslator.footerMessage(isBengali), width / 2f, y, textPaint)

        return bitmap
    }
}
