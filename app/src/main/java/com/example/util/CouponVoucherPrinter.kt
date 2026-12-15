package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.RewardCoupon
import com.example.data.store.StoreInfoManager
import com.example.ui.screens.StorePreferences
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CouponLanguageMode {
    BILINGUAL,
    BN,
    EN
}

enum class CouponCodeStyle {
    QR,
    BARCODE
}

data class CouponVoucherCopy(
    val title: String,
    val discountOffer: String,
    val code: String,
    val minBillText: String?,
    val expiryText: String?,
    val storeName: String,
    val storePhone: String
)

object CouponVoucherPrinter {

    fun formatVoucherCopy(
        coupon: RewardCoupon,
        storeName: String,
        storePhone: String,
        mode: CouponLanguageMode,
        isBnContext: Boolean
    ): CouponVoucherCopy {
        val useBn = when (mode) {
            CouponLanguageMode.BN -> true
            CouponLanguageMode.EN -> false
            CouponLanguageMode.BILINGUAL -> isBnContext
        }

        val discountStr = if (coupon.discountType.equals(LoyaltyCouponCalculator.COUPON_PERCENT, ignoreCase = true)) {
            val pct = BillDiscountCalculator.formatInputNumber(coupon.discountValue)
            val maxCap = if (coupon.maxDiscountAmount > 0.0) {
                " (max ₹${PosKhataBreakdownCalculator.formatAmount(coupon.maxDiscountAmount)})"
            } else ""
            if (useBn) "$pct% ছাড়$maxCap" else "$pct% OFF$maxCap"
        } else {
            val amt = PosKhataBreakdownCalculator.formatAmount(coupon.discountValue)
            if (useBn) "₹$amt ছাড়" else "₹$amt OFF"
        }

        val titleStr = if (useBn && coupon.titleBn.isNotBlank()) {
            coupon.titleBn
        } else if (!useBn && coupon.titleEn.isNotBlank()) {
            coupon.titleEn
        } else {
            coupon.titleEn.ifBlank { coupon.titleBn }
        }.ifBlank { if (useBn) "রিওয়ার্ড প্রোমো কুপন" else "Special Promo Coupon" }

        val minBillStr = if (coupon.minBillAmount > 0.0) {
            val minAmt = PosKhataBreakdownCalculator.formatAmount(coupon.minBillAmount)
            if (useBn) "ন্যূনতম বিল: ₹$minAmt" else "Min Bill: ₹$minAmt"
        } else null

        val expiryStr = if (coupon.expiryTimestamp > 0L) {
            val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(coupon.expiryTimestamp))
            if (useBn) "মেয়াদ শেষ: $dateStr" else "Valid till: $dateStr"
        } else null

        return CouponVoucherCopy(
            title = titleStr,
            discountOffer = discountStr,
            code = coupon.code.trim().uppercase(),
            minBillText = minBillStr,
            expiryText = expiryStr,
            storeName = storeName.ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
            storePhone = storePhone
        )
    }

    /**
     * Renders a standalone thermal voucher slip bitmap matched to 384px (58mm) or 576px (80mm).
     */
    fun renderThermalVoucherBitmap(
        copy: CouponVoucherCopy,
        codeStyle: CouponCodeStyle,
        pageWidth: Int = 384
    ): Bitmap {
        val margin = 16f
        val contentWidth = pageWidth - (margin * 2f)
        val paint = Paint().apply { isAntiAlias = true }

        // Measure layout height
        var estHeight = 220f
        if (copy.minBillText != null) estHeight += 24f
        if (copy.expiryText != null) estHeight += 24f
        estHeight += if (codeStyle == CouponCodeStyle.QR) 140f else 64f

        val bmp = Bitmap.createBitmap(pageWidth, estHeight.toInt().coerceAtLeast(320), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        var y = 20f

        // Store Header
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 15f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.BLACK
        canvas.drawText(copy.storeName, pageWidth / 2f, y, paint)
        y += 18f

        if (copy.storePhone.isNotBlank()) {
            paint.textSize = 11f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("Ph: ${copy.storePhone}", pageWidth / 2f, y, paint)
            y += 16f
        }

        // Perforated Border Top
        paint.textSize = 10f
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        canvas.drawText("- - - - - - - - - - - - - - - - - - - - - - - - -", pageWidth / 2f, y, paint)
        y += 18f

        // Voucher Title & Discount
        paint.textSize = 12.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(copy.title, pageWidth / 2f, y, paint)
        y += 24f

        // Highlighted Discount Badge Box
        val badgeTop = y
        y += 34f
        val badgePaint = Paint().apply {
            color = Color.rgb(240, 240, 240)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(margin + 12f, badgeTop, pageWidth - margin - 12f, y, 8f, 8f, badgePaint)

        paint.textSize = 18f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.color = Color.rgb(20, 20, 20)
        canvas.drawText(copy.discountOffer, pageWidth / 2f, badgeTop + 23f, paint)
        y += 14f

        // Coupon Code Box
        val codeTop = y
        y += 42f
        val codeBorderPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(margin + 30f, codeTop, pageWidth - margin - 30f, y, 6f, 6f, codeBorderPaint)

        paint.textSize = 16f
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.color = Color.BLACK
        canvas.drawText(copy.code, pageWidth / 2f, codeTop + 27f, paint)
        y += 16f

        // Terms (Min bill & expiry)
        paint.textSize = 11f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        if (copy.minBillText != null) {
            canvas.drawText(copy.minBillText, pageWidth / 2f, y, paint)
            y += 16f
        }
        if (copy.expiryText != null) {
            canvas.drawText(copy.expiryText, pageWidth / 2f, y, paint)
            y += 16f
        }

        y += 6f

        // Scannable Code (QR or Barcode)
        if (codeStyle == CouponCodeStyle.QR) {
            val qrBmp = QrCodeGenerator.generateBitmap(
                text = copy.code,
                pixelSize = 110,
                quietZone = 2,
                minCellPx = 2
            )
            val qrLeft = (pageWidth - qrBmp.width) / 2f
            canvas.drawBitmap(qrBmp, qrLeft, y, null)
        } else {
            val barcodeBmp = Code128BarcodeGenerator.generateThermalBitmap(
                payload = copy.code,
                maxWidthDots = contentWidth.toInt().coerceAtMost(300),
                preferredModuleWidthDots = 2,
                barHeightDots = 50,
                quietZoneModules = 4
            )
            val barLeft = (pageWidth - barcodeBmp.width) / 2f
            canvas.drawBitmap(barcodeBmp, barLeft, y, null)
        }

        return bmp
    }

    /**
     * Prints standalone thermal voucher(s) via Bluetooth printer.
     */
    fun printThermalVoucher(
        context: Context,
        copy: CouponVoucherCopy,
        codeStyle: CouponCodeStyle,
        copies: Int
    ) {
        val printerName = StorePreferences.getDefaultPrinterName(context)
        val printerAddress = StorePreferences.getDefaultPrinterAddress(context)
        if (printerName.isBlank() || printerAddress.isBlank()) {
            Toast.makeText(
                context,
                "No default thermal printer configured. Please pair printer in Settings first.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val pageWidth = 384 // 58mm standard width
        val bmp = renderThermalVoucherBitmap(copy, codeStyle, pageWidth)
        val bluetoothAdapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        val device = bluetoothAdapter?.getRemoteDevice(printerAddress)
        if (device == null) {
            Toast.makeText(context, "Bluetooth device not found for address: $printerAddress", Toast.LENGTH_LONG).show()
            return
        }

        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            var successCount = 0
            var lastError: String? = null
            for (i in 0 until copies) {
                val printBmp = renderThermalVoucherBitmap(copy, codeStyle, pageWidth)
                val result = ThermalPrintingService.streamBitmapOverBluetooth(
                    device = device,
                    bitmap = printBmp,
                    feedMm = 20,
                    feedCommandMode = ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
                    speedMode = "SLOW",
                    recycleInputBitmap = true
                )
                if (result.isSuccess) {
                    successCount++
                } else {
                    lastError = result.exceptionOrNull()?.message
                }
            }
            if (successCount > 0) {
                Toast.makeText(context, "Printed $successCount/$copies voucher(s) successfully!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Print failed: ${lastError ?: "Unknown error"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * Generates a WhatsApp / shareable PNG card and opens Android share intent.
     */
    fun shareCouponWhatsApp(context: Context, copy: CouponVoucherCopy) {
        try {
            val width = 1080
            val height = 1350
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.rgb(247, 245, 252)) // Rich light purple-slate background

            val paint = Paint().apply { isAntiAlias = true }

            // Outer decorative card frame
            val framePaint = Paint().apply {
                color = Color.rgb(109, 40, 217) // Deep Purple
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(60f, 60f, width - 60f, height - 60f, 36f, 36f, framePaint)

            val innerPaint = Paint().apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(76f, 76f, width - 76f, height - 76f, 28f, 28f, innerPaint)

            var y = 160f

            // Store Name
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 38f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.rgb(74, 22, 128)
            canvas.drawText(copy.storeName, width / 2f, y, paint)
            y += 50f

            // Subtitle
            paint.textSize = 26f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.color = Color.rgb(100, 116, 139)
            canvas.drawText("SPECIAL PROMO VOUCHER / বিশেষ কুপন", width / 2f, y, paint)
            y += 90f

            // Title
            paint.textSize = 42f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.rgb(30, 41, 59)
            canvas.drawText(copy.title, width / 2f, y, paint)
            y += 90f

            // Discount Banner Box
            val bannerRect = android.graphics.RectF(140f, y, width - 140f, y + 200f)
            val bannerPaint = Paint().apply {
                color = Color.rgb(238, 242, 255)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(bannerRect, 20f, 20f, bannerPaint)

            paint.textSize = 64f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.rgb(109, 40, 217)
            canvas.drawText(copy.discountOffer, width / 2f, y + 125f, paint)
            y += 240f

            // Code Label
            paint.textSize = 24f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.rgb(100, 116, 139)
            canvas.drawText("USE COUPON CODE AT COUNTER:", width / 2f, y, paint)
            y += 65f

            // Code Box
            val codeRect = android.graphics.RectF(200f, y, width - 200f, y + 130f)
            val codeBg = Paint().apply {
                color = Color.rgb(15, 23, 42)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(codeRect, 16f, 16f, codeBg)

            paint.textSize = 52f
            paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            paint.color = Color.WHITE
            canvas.drawText(copy.code, width / 2f, y + 85f, paint)
            y += 180f

            // Terms
            paint.textSize = 24f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.color = Color.rgb(71, 85, 105)
            if (copy.minBillText != null) {
                canvas.drawText(copy.minBillText, width / 2f, y, paint)
                y += 40f
            }
            if (copy.expiryText != null) {
                canvas.drawText(copy.expiryText, width / 2f, y, paint)
                y += 40f
            }

            y += 30f

            // QR Code
            val qrBmp = QrCodeGenerator.generateBitmap(copy.code, pixelSize = 280, quietZone = 4, minCellPx = 4)
            val qrLeft = (width - qrBmp.width) / 2f
            canvas.drawBitmap(qrBmp, qrLeft, y, null)

            // Save to cache
            val cacheDir = File(context.cacheDir, "images")
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val file = File(cacheDir, "promo_coupon_${copy.code.lowercase()}.png")
            val fos = FileOutputStream(file)
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            fos.flush()
            fos.close()

            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

            val shareText = buildString {
                appendLine("🎁 *${copy.storeName}*")
                appendLine("Special Coupon: *${copy.code}*")
                appendLine("Offer: *${copy.discountOffer}*")
                if (copy.minBillText != null) appendLine(copy.minBillText)
                if (copy.expiryText != null) appendLine(copy.expiryText)
                appendLine("Show this voucher at the store counter to redeem!")
            }

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, shareText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Coupon via WhatsApp"))
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to create share card: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Prints an A4 PDF sheet containing multiple cut-out coupons (8 per page, 2x4 grid).
     */
    fun printCouponsPdfSheet(context: Context, copy: CouponVoucherCopy) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Print service unavailable", Toast.LENGTH_SHORT).show()
            return
        }

        val jobName = "Coupon_Sheet_${copy.code}"
        printManager.print(
            jobName,
            object : PrintDocumentAdapter() {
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
                    val builder = PrintDocumentInfo.Builder("Coupon_Sheet_${copy.code}.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(1)
                    callback?.onLayoutFinished(builder.build(), true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor?,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback?
                ) {
                    pdfDocument = PdfDocument()
                    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 at 72 DPI
                    val page = pdfDocument!!.startPage(pageInfo)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    val paint = Paint().apply { isAntiAlias = true }

                    // Draw 2x4 grid (8 coupons per A4 page)
                    val cols = 2
                    val rows = 4
                    val cellWidth = 595f / cols
                    val cellHeight = 842f / rows

                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            val left = c * cellWidth + 24f
                            val top = r * cellHeight + 24f
                            val right = (c + 1) * cellWidth - 24f
                            val bottom = (r + 1) * cellHeight - 24f

                            // Cut border
                            val borderPaint = Paint().apply {
                                color = Color.rgb(180, 180, 180)
                                style = Paint.Style.STROKE
                                strokeWidth = 1f
                                pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 6f), 0f)
                            }
                            canvas.drawRect(left, top, right, bottom, borderPaint)

                            // Inner content
                            var cx = left + 14f
                            var cy = top + 22f

                            paint.textSize = 12f
                            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                            paint.color = Color.BLACK
                            canvas.drawText(copy.storeName, cx, cy, paint)
                            cy += 16f

                            paint.textSize = 13f
                            paint.color = Color.rgb(109, 40, 217)
                            canvas.drawText(copy.title, cx, cy, paint)
                            cy += 20f

                            paint.textSize = 16f
                            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                            paint.color = Color.rgb(20, 20, 20)
                            canvas.drawText(copy.discountOffer, cx, cy, paint)
                            cy += 24f

                            paint.textSize = 14f
                            paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                            canvas.drawText("CODE: ${copy.code}", cx, cy, paint)
                            cy += 16f

                            paint.textSize = 10f
                            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                            paint.color = Color.rgb(100, 100, 100)
                            if (copy.minBillText != null) {
                                canvas.drawText(copy.minBillText, cx, cy, paint)
                                cy += 13f
                            }
                            if (copy.expiryText != null) {
                                canvas.drawText(copy.expiryText, cx, cy, paint)
                            }
                        }
                    }

                    pdfDocument!!.finishPage(page)

                    try {
                        destination?.fileDescriptor?.let {
                            pdfDocument!!.writeTo(FileOutputStream(it))
                        }
                        callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback?.onWriteFailed(e.message)
                    } finally {
                        pdfDocument?.close()
                        pdfDocument = null
                    }
                }
            },
            null
        )
    }
}
