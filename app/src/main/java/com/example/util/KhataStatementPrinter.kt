package com.example.util

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.LedgerEntry
import com.example.utils.LedgerBalanceSnapshot
import com.example.utils.LedgerCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

enum class KhataStatementPartyType {
    CUSTOMER,
    SUPPLIER
}

data class KhataStatementRow(
    val entryId: String,
    val datetime: Long,
    val dateShort: String,
    val timeShort: String,
    val typeLabel: String,
    val note: String,
    val isIncrease: Boolean,
    val amount: Double,
    val balanceBefore: Double?,
    val balanceAfter: Double?,
    val isSupplierRefund: Boolean = false
)

data class KhataStatementDocument(
    val partyType: KhataStatementPartyType,
    val partyId: String,
    val partyName: String,
    val partyPhone: String,
    val partySecondaryMeta: String,
    val dateFilterKey: String,
    val dateFilterLabel: String,
    val generatedAtMillis: Long,
    val generatedAtDisplay: String,
    val isBengali: Boolean,
    val storeName: String,
    val storeAddress: String,
    val storePhone: String,
    val totalAddedAmount: Double,
    val totalPaidAmount: Double,
    val openingBalance: Double?,
    val closingBalance: Double,
    val rows: List<KhataStatementRow>,
    val totalRefundsAmount: Double = 0.0
)

/**
 * Unified Khata Statement engine for both Customers and Suppliers:
 * - Pure Kotlin statement model builder (unit-testable)
 * - Multi-page A4 PDF generator (`PdfDocument`) with repeating headers & page numbers
 * - Android System `PrintManager` print/save integration
 * - Cached PDF export & `FileProvider` Share Sheet / WhatsApp sharing
 * - 58mm & 80mm Bluetooth thermal raster statement printing via [ThermalPrintingService]
 */
object KhataStatementPrinter {

    private const val EXPORT_SUBDIR = "receipt_exports"
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val PAGE_MARGIN = 34f
    private const val FOOTER_RESERVE = 46f

    fun localizeDateFilter(filterKey: String, isBengali: Boolean): String {
        if (!isBengali) return filterKey.ifBlank { "All Time" }
        return when (filterKey) {
            "Today" -> "আজ (Today)"
            "Yesterday" -> "গতকাল (Yesterday)"
            "Last 7 Days" -> "গত ৭ দিন (Last 7 Days)"
            "This Month" -> "এই মাস (This Month)"
            else -> "সব সময় (All Time)"
        }
    }

    fun balanceStatusLabel(
        partyType: KhataStatementPartyType,
        balance: Double,
        isBengali: Boolean
    ): String {
        val rounded = LedgerCalculator.roundMoney(balance)
        return when (partyType) {
            KhataStatementPartyType.CUSTOMER -> when {
                rounded > 0.0 -> if (isBengali) "মোট বাকি (Due)" else "Due Balance"
                rounded < 0.0 -> if (isBengali) "অগ্রিম জমা (Advance)" else "Advance Credit"
                else -> if (isBengali) "পরিশোধিত (Settled)" else "Settled"
            }
            KhataStatementPartyType.SUPPLIER -> when {
                rounded > 0.0 -> if (isBengali) "প্রদেয় বাকি (Payable)" else "Payable Due"
                rounded < 0.0 -> if (isBengali) "অগ্রিম প্রদান (Advance)" else "Advance Paid"
                else -> if (isBengali) "পরিশোধিত (Settled)" else "Settled"
            }
        }
    }

    fun formatSignedBalance(balance: Double): String {
        val rounded = LedgerCalculator.roundMoney(balance)
        return when {
            rounded > 0.0 -> "₹${LedgerCalculator.formatMoney(rounded)}"
            rounded < 0.0 -> "-₹${LedgerCalculator.formatMoney(abs(rounded))}"
            else -> "₹0.00"
        }
    }

    fun buildStatementFileName(
        partyType: KhataStatementPartyType,
        partyName: String,
        dateFilterKey: String
    ): String {
        val prefix = if (partyType == KhataStatementPartyType.CUSTOMER) "Customer_Statement" else "Supplier_Statement"
        val cleanName = partyName.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "Khata" }
        val cleanFilter = dateFilterKey.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "AllTime" }
        return "${prefix}_${cleanName}_${cleanFilter}.pdf"
    }

    private fun resolveRowTypeLabel(
        partyType: KhataStatementPartyType,
        entry: LedgerEntry,
        isIncrease: Boolean,
        isBengali: Boolean
    ): String {
        val rawType = entry.type.trim().uppercase(Locale.US)
        val noteLower = entry.note.trim().lowercase(Locale.US)
        if (rawType in setOf("OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT")) {
            return if (isBengali) "পূর্বের বাকি" else "Opening Balance"
        }
        return when (partyType) {
            KhataStatementPartyType.CUSTOMER -> when {
                rawType in setOf("INTEREST", "INTEREST_ACCRUED", "INTEREST_CHARGED") || noteLower.contains("interest") ->
                    if (isBengali) "সুদ যোগ" else "Interest"
                rawType == "ADJUSTMENT" || noteLower.contains("adjustment") ->
                    if (isBengali) "সমন্বয়" else "Adjustment"
                rawType in setOf("RETURN_REFUND", "REFUND") ->
                    if (isBengali) "ফেরত সমন্বয়" else "Return / Refund"
                rawType in setOf("SALE_CREDIT", "INVOICE", "REPLACEMENT_DUE") ->
                    if (isBengali) "বাকি বিল" else "Credit Bill"
                !isIncrease ->
                    if (isBengali) "জমা / পেমেন্ট" else "Payment Received"
                else ->
                    if (isBengali) "বাকি যোগ" else "Credit Added"
            }
            KhataStatementPartyType.SUPPLIER -> when {
                rawType == "SUPPLIER_REFUND" ->
                    if (isBengali) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"
                rawType == "ADJUSTMENT" || noteLower.contains("adjustment") ->
                    if (isBengali) "সমন্বয়" else "Adjustment"
                rawType in setOf("PURCHASE_CREDIT", "CREDIT_TAKEN", "PURCHASE_DUE", "PURCHASE", "BILL") ->
                    if (isBengali) "ক্রয় বিল (বাকি)" else "Purchase Bill"
                isIncrease ->
                    if (isBengali) "বাকি যোগ" else "Due Added"
                else ->
                    if (isBengali) "টাকা প্রদান" else "Payment Paid"
            }
        }
    }

    /**
     * Pure Kotlin statement builder so both Customer and Supplier statement calculations
     * can be verified exhaustively in unit tests.
     */
    fun buildStatementDocument(
        partyType: KhataStatementPartyType,
        partyId: String,
        partyName: String,
        partyPhone: String,
        partySecondaryMeta: String = "",
        dateFilterKey: String = "All Time",
        filteredEntries: List<LedgerEntry>,
        runningBalancesByEntryId: Map<String, LedgerBalanceSnapshot>,
        liveBalance: Double,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        isBengali: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): KhataStatementDocument {
        val chronological = LedgerCalculator.sortChronological(filteredEntries)
        val dateFmt = SimpleDateFormat("dd MMM yy", Locale.ENGLISH)
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.ENGLISH)
        val generatedFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)

        var addedTotal = LedgerCalculator.toMoneyBigDecimal(0.0)
        var paidTotal = LedgerCalculator.toMoneyBigDecimal(0.0)
        var refundsTotal = LedgerCalculator.toMoneyBigDecimal(0.0)

        val rows = chronological.map { entry ->
            val isSupRefund = partyType == KhataStatementPartyType.SUPPLIER &&
                entry.type.trim().equals("SUPPLIER_REFUND", ignoreCase = true)
            val delta = when (partyType) {
                KhataStatementPartyType.CUSTOMER -> LedgerCalculator.customerEntryDelta(entry)
                KhataStatementPartyType.SUPPLIER -> LedgerCalculator.supplierEntryDelta(entry)
            }
            val isIncrease = delta > 0.0
            val absAmount = LedgerCalculator.roundMoney(abs(delta).takeIf { it > 0.0 } ?: abs(entry.amount))
            if (isSupRefund) {
                refundsTotal = refundsTotal.add(LedgerCalculator.toMoneyBigDecimal(absAmount))
            } else if (delta > 0.0) {
                addedTotal = addedTotal.add(LedgerCalculator.toMoneyBigDecimal(delta))
            } else if (delta < 0.0) {
                paidTotal = paidTotal.add(LedgerCalculator.toMoneyBigDecimal(-delta))
            }
            val snap = runningBalancesByEntryId[entry.id]
            val dt = Date(entry.datetime)
            KhataStatementRow(
                entryId = entry.id,
                datetime = entry.datetime,
                dateShort = dateFmt.format(dt),
                timeShort = timeFmt.format(dt),
                typeLabel = resolveRowTypeLabel(partyType, entry, isIncrease, isBengali),
                note = entry.note.trim().replace(Regex("\\s+"), " "),
                isIncrease = isIncrease,
                amount = absAmount,
                balanceBefore = snap?.balanceBefore,
                balanceAfter = snap?.balanceAfter,
                isSupplierRefund = isSupRefund
            )
        }

        val resolvedStoreName = BengaliReceiptTranslator.resolveStoreName(storeProfile, isBengali)
        val formattedPartyPhone = SupplierContactHelper.formatDisplayPhone(partyPhone)
        val normalizedLiveBalance = LedgerCalculator.roundMoney(liveBalance)
        val openingBalance = rows.firstOrNull()?.balanceBefore ?: normalizedLiveBalance

        return KhataStatementDocument(
            partyType = partyType,
            partyId = partyId,
            partyName = partyName.trim().ifBlank {
                if (partyType == KhataStatementPartyType.CUSTOMER) "Customer" else "Supplier"
            },
            partyPhone = formattedPartyPhone,
            partySecondaryMeta = partySecondaryMeta.trim(),
            dateFilterKey = dateFilterKey.ifBlank { "All Time" },
            dateFilterLabel = localizeDateFilter(dateFilterKey, isBengali),
            generatedAtMillis = nowMillis,
            generatedAtDisplay = generatedFmt.format(Date(nowMillis)),
            isBengali = isBengali,
            storeName = resolvedStoreName,
            storeAddress = storeProfile.address.trim(),
            storePhone = storeProfile.phone.trim(),
            totalAddedAmount = LedgerCalculator.roundMoney(addedTotal.toDouble()),
            totalPaidAmount = LedgerCalculator.roundMoney(paidTotal.toDouble()),
            openingBalance = openingBalance,
            closingBalance = normalizedLiveBalance,
            rows = rows,
            totalRefundsAmount = LedgerCalculator.roundMoney(refundsTotal.toDouble())
        )
    }

    // -------------------------------------------------------------------------
    // Multi-Page A4 PDF Rendering & Android PrintManager
    // -------------------------------------------------------------------------

    private data class PreparedPdfRow(
        val row: KhataStatementRow,
        val detailsLayout: StaticLayout,
        val rowHeight: Float
    )

    private fun preparePdfPagination(
        doc: KhataStatementDocument,
        detailsPaint: TextPaint,
        detailsWidth: Int
    ): List<List<PreparedPdfRow>> {
        val preparedRows = doc.rows.map { row ->
            val detailsText = if (row.note.isNotBlank() && !row.note.equals(row.typeLabel, ignoreCase = true)) {
                "${row.typeLabel}\n${row.note}"
            } else {
                row.typeLabel
            }
            val layout = StaticLayout.Builder.obtain(detailsText, 0, detailsText.length, detailsPaint, detailsWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(3)
                .setLineSpacing(1.5f, 1.0f)
                .build()
            val height = maxOf(28f, layout.height + 12f)
            PreparedPdfRow(row = row, detailsLayout = layout, rowHeight = height)
        }

        if (preparedRows.isEmpty()) {
            return listOf(emptyList())
        }

        val hasRefundStrip = doc.partyType == KhataStatementPartyType.SUPPLIER && doc.totalRefundsAmount > 0.005
        val firstPageStartY = if (hasRefundStrip) 298f else 276f
        val continuationStartY = 104f
        val maxContentY = A4_HEIGHT - FOOTER_RESERVE

        val pages = mutableListOf<List<PreparedPdfRow>>()
        var currentPage = mutableListOf<PreparedPdfRow>()
        var cursorY = firstPageStartY

        for (item in preparedRows) {
            if (currentPage.isNotEmpty() && cursorY + item.rowHeight > maxContentY) {
                pages.add(currentPage)
                currentPage = mutableListOf()
                cursorY = continuationStartY
            }
            currentPage.add(item)
            cursorY += item.rowHeight
        }
        if (currentPage.isNotEmpty()) {
            pages.add(currentPage)
        }
        return pages
    }

    fun buildStatementPdfDocument(doc: KhataStatementDocument): PdfDocument {
        val pdf = PdfDocument()
        val isBn = doc.isBengali
        val usableWidth = A4_WIDTH - PAGE_MARGIN * 2f

        // Column X geometry across 527pt usable width
        val colDateX = PAGE_MARGIN + 4f
        val colDetailsX = PAGE_MARGIN + 98f
        val colDetailsWidth = 200
        val colAddedRight = PAGE_MARGIN + 372f
        val colPaidRight = PAGE_MARGIN + 446f
        val colBalanceRight = A4_WIDTH - PAGE_MARGIN - 4f

        val detailsPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 9.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        val pages = preparePdfPagination(doc, detailsPaint, colDetailsWidth)
        val totalPages = pages.size

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }

        pages.forEachIndexed { pageIdx, pageRows ->
            val pageNumber = pageIdx + 1
            val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, pageNumber).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas

            var y: Float
            if (pageIdx == 0) {
                y = drawPdfFirstPageHeader(canvas, doc, paint, fillPaint, strokePaint, usableWidth)
            } else {
                y = drawPdfContinuationHeader(canvas, doc, paint, strokePaint)
            }

            // Table Header Row
            val tableHeaderHeight = 24f
            fillPaint.color = Color.parseColor("#0F172A")
            canvas.drawRoundRect(
                RectF(PAGE_MARGIN, y, A4_WIDTH - PAGE_MARGIN, y + tableHeaderHeight),
                4f,
                4f,
                fillPaint
            )

            paint.color = Color.WHITE
            paint.textSize = 8.8f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            val headerBaseline = y + 15.5f

            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(if (isBn) "তারিখ" else "Date", colDateX, headerBaseline, paint)
            canvas.drawText(if (isBn) "বিবরণ" else "Particulars / Note", colDetailsX, headerBaseline, paint)

            paint.textAlign = Paint.Align.RIGHT
            val addedHeader = when (doc.partyType) {
                KhataStatementPartyType.CUSTOMER -> if (isBn) "বাকি (+)" else "Debit (+)"
                KhataStatementPartyType.SUPPLIER -> if (isBn) "বিল/বাকি (+)" else "Due (+)"
            }
            val paidHeader = when (doc.partyType) {
                KhataStatementPartyType.CUSTOMER -> if (isBn) "জমা (-)" else "Paid (-)"
                KhataStatementPartyType.SUPPLIER -> if (isBn) "প্রদান (-)" else "Paid (-)"
            }
            canvas.drawText(addedHeader, colAddedRight, headerBaseline, paint)
            canvas.drawText(paidHeader, colPaidRight, headerBaseline, paint)
            canvas.drawText(if (isBn) "ব্যালেন্স" else "Balance", colBalanceRight, headerBaseline, paint)

            y += tableHeaderHeight

            if (pageRows.isEmpty()) {
                fillPaint.color = Color.parseColor("#F8FAFC")
                canvas.drawRect(PAGE_MARGIN, y, A4_WIDTH - PAGE_MARGIN, y + 54f, fillPaint)
                strokePaint.color = Color.parseColor("#E2E8F0")
                canvas.drawRect(PAGE_MARGIN, y, A4_WIDTH - PAGE_MARGIN, y + 54f, strokePaint)

                paint.color = Color.parseColor("#475569")
                paint.textSize = 10.5f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                paint.textAlign = Paint.Align.CENTER
                val emptyText = if (isBn) {
                    "নির্বাচিত সময়কালে (${doc.dateFilterLabel}) কোনো লেনদেন নেই।"
                } else {
                    "No transactions recorded in the selected period (${doc.dateFilterLabel})."
                }
                canvas.drawText(emptyText, A4_WIDTH / 2f, y + 31f, paint)
            } else {
                pageRows.forEachIndexed { rowIdx, prepared ->
                    val rowTop = y
                    val rowBottom = y + prepared.rowHeight

                    if (rowIdx % 2 == 1) {
                        fillPaint.color = Color.parseColor("#F8FAFC")
                        canvas.drawRect(PAGE_MARGIN, rowTop, A4_WIDTH - PAGE_MARGIN, rowBottom, fillPaint)
                    }

                    // Date & time column
                    paint.textAlign = Paint.Align.LEFT
                    paint.color = Color.parseColor("#0F172A")
                    paint.textSize = 8.6f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    canvas.drawText(prepared.row.dateShort, colDateX, rowTop + 12f, paint)
                    paint.color = Color.parseColor("#64748B")
                    paint.textSize = 7.6f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    canvas.drawText(prepared.row.timeShort, colDateX, rowTop + 22f, paint)

                    // Wrapped Particulars / Note
                    canvas.save()
                    canvas.translate(colDetailsX, rowTop + 6f)
                    prepared.detailsLayout.draw(canvas)
                    canvas.restore()

                    // Added / Paid amounts
                    paint.textAlign = Paint.Align.RIGHT
                    paint.textSize = 9.0f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    val amountStr = "₹${LedgerCalculator.formatMoney(prepared.row.amount)}"
                    if (prepared.row.isSupplierRefund) {
                        paint.color = Color.parseColor("#0369A1")
                        canvas.drawText("+$amountStr", colAddedRight, rowTop + 14f, paint)
                        paint.color = Color.parseColor("#CBD5E1")
                        canvas.drawText("—", colPaidRight, rowTop + 14f, paint)
                    } else if (prepared.row.isIncrease) {
                        paint.color = Color.parseColor("#B91C1C")
                        canvas.drawText(amountStr, colAddedRight, rowTop + 14f, paint)
                        paint.color = Color.parseColor("#CBD5E1")
                        canvas.drawText("—", colPaidRight, rowTop + 14f, paint)
                    } else {
                        paint.color = Color.parseColor("#CBD5E1")
                        canvas.drawText("—", colAddedRight, rowTop + 14f, paint)
                        paint.color = Color.parseColor("#15803D")
                        canvas.drawText(amountStr, colPaidRight, rowTop + 14f, paint)
                    }

                    // Running balance after
                    paint.color = Color.parseColor("#0F172A")
                    paint.textSize = 8.8f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    val balAfter = prepared.row.balanceAfter
                    canvas.drawText(
                        if (balAfter != null) formatSignedBalance(balAfter) else "—",
                        colBalanceRight,
                        rowTop + 14f,
                        paint
                    )
                    if (prepared.row.balanceBefore != null) {
                        paint.color = Color.parseColor("#64748B")
                        paint.textSize = 7.2f
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                        canvas.drawText(
                            "Prev: ${formatSignedBalance(prepared.row.balanceBefore)}",
                            colBalanceRight,
                            rowTop + 23.5f,
                            paint
                        )
                    }

                    // Bottom row hairline
                    strokePaint.color = Color.parseColor("#E2E8F0")
                    canvas.drawLine(PAGE_MARGIN, rowBottom, A4_WIDTH - PAGE_MARGIN, rowBottom, strokePaint)
                    y = rowBottom
                }
            }

            // Footer on every page
            val footerY = A4_HEIGHT - 22f
            strokePaint.color = Color.parseColor("#CBD5E1")
            canvas.drawLine(PAGE_MARGIN, footerY - 12f, A4_WIDTH - PAGE_MARGIN, footerY - 12f, strokePaint)

            paint.color = Color.parseColor("#64748B")
            paint.textSize = 8.0f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText("${doc.storeName} • ${doc.generatedAtDisplay}", PAGE_MARGIN, footerY, paint)
            paint.textAlign = Paint.Align.RIGHT
            val pageLabel = if (isBn) "পৃষ্ঠা $pageNumber / $totalPages" else "Page $pageNumber of $totalPages"
            canvas.drawText(pageLabel, A4_WIDTH - PAGE_MARGIN, footerY, paint)

            pdf.finishPage(page)
        }

        return pdf
    }

    private fun drawPdfFirstPageHeader(
        canvas: Canvas,
        doc: KhataStatementDocument,
        paint: Paint,
        fillPaint: Paint,
        strokePaint: Paint,
        usableWidth: Float
    ): Float {
        val isBn = doc.isBengali
        var y = 38f

        // Store Header
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 17f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(doc.storeName, A4_WIDTH / 2f, y, paint)
        y += 15f

        val storeMeta = buildList {
            if (doc.storeAddress.isNotBlank()) add(doc.storeAddress)
            if (doc.storePhone.isNotBlank()) add("Ph: ${doc.storePhone}")
        }.joinToString("  •  ")
        if (storeMeta.isNotBlank()) {
            paint.textSize = 9.5f
            paint.color = Color.parseColor("#475569")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(storeMeta, A4_WIDTH / 2f, y, paint)
            y += 14f
        }

        // Statement Title Pill
        val titleText = when (doc.partyType) {
            KhataStatementPartyType.CUSTOMER ->
                if (isBn) "গ্রাহক খাতা স্টেটমেন্ট (CUSTOMER KHATA STATEMENT)" else "CUSTOMER KHATA STATEMENT"
            KhataStatementPartyType.SUPPLIER ->
                if (isBn) "মহাজন খাতা স্টেটমেন্ট (SUPPLIER KHATA STATEMENT)" else "SUPPLIER KHATA STATEMENT"
        }
        fillPaint.color = Color.parseColor("#EFF6FF")
        canvas.drawRoundRect(RectF(PAGE_MARGIN, y, A4_WIDTH - PAGE_MARGIN, y + 24f), 6f, 6f, fillPaint)
        strokePaint.color = Color.parseColor("#BFDBFE")
        canvas.drawRoundRect(RectF(PAGE_MARGIN, y, A4_WIDTH - PAGE_MARGIN, y + 24f), 6f, 6f, strokePaint)
        paint.color = Color.parseColor("#1E3A8A")
        paint.textSize = 10.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(titleText, A4_WIDTH / 2f, y + 15.5f, paint)
        y += 34f

        // Party Info Box
        val infoTop = y
        val infoHeight = 58f
        fillPaint.color = Color.parseColor("#F8FAFC")
        canvas.drawRoundRect(RectF(PAGE_MARGIN, infoTop, A4_WIDTH - PAGE_MARGIN, infoTop + infoHeight), 6f, 6f, fillPaint)
        strokePaint.color = Color.parseColor("#E2E8F0")
        canvas.drawRoundRect(RectF(PAGE_MARGIN, infoTop, A4_WIDTH - PAGE_MARGIN, infoTop + infoHeight), 6f, 6f, strokePaint)

        val leftX = PAGE_MARGIN + 10f
        val rightX = A4_WIDTH - PAGE_MARGIN - 10f

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.parseColor("#64748B")
        paint.textSize = 8f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val partyHeader = when (doc.partyType) {
            KhataStatementPartyType.CUSTOMER -> if (isBn) "গ্রাহক" else "CUSTOMER"
            KhataStatementPartyType.SUPPLIER -> if (isBn) "মহাজন / সরবরাহকারী" else "SUPPLIER"
        }
        canvas.drawText(partyHeader, leftX, infoTop + 14f, paint)

        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 12.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(doc.partyName.take(36), leftX, infoTop + 30f, paint)

        val contactLine = buildList {
            if (doc.partyPhone.isNotBlank()) add("Ph: ${doc.partyPhone}")
            if (doc.partySecondaryMeta.isNotBlank()) add(doc.partySecondaryMeta)
        }.joinToString(" • ").take(54)
        if (contactLine.isNotBlank()) {
            paint.color = Color.parseColor("#475569")
            paint.textSize = 8.8f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(contactLine, leftX, infoTop + 46f, paint)
        }

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 9.2f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(
            "${if (isBn) "সময়কাল:" else "Period:"} ${doc.dateFilterLabel}",
            rightX,
            infoTop + 18f,
            paint
        )
        paint.color = Color.parseColor("#475569")
        paint.textSize = 8.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText(
            "${if (isBn) "তৈরি:" else "Generated:"} ${doc.generatedAtDisplay}",
            rightX,
            infoTop + 33f,
            paint
        )
        canvas.drawText(
            "${if (isBn) "লেনদেন:" else "Entries:"} ${doc.rows.size}",
            rightX,
            infoTop + 47f,
            paint
        )

        y = infoTop + infoHeight + 12f

        // 3 Summary Metric Cards
        val gap = 8f
        val cardW = (usableWidth - gap * 2f) / 3f
        val cardH = 54f

        val addedLabel = when (doc.partyType) {
            KhataStatementPartyType.CUSTOMER -> if (isBn) "মোট বাকি যোগ" else "Total Credit Added"
            KhataStatementPartyType.SUPPLIER -> if (isBn) "মোট বিল / বাকি" else "Total Bills / Dues"
        }
        val paidLabel = when (doc.partyType) {
            KhataStatementPartyType.CUSTOMER -> if (isBn) "মোট জমা প্রাপ্ত" else "Total Received"
            KhataStatementPartyType.SUPPLIER -> if (isBn) "মোট টাকা প্রদান" else "Total Paid"
        }
        val closingLabel = balanceStatusLabel(doc.partyType, doc.closingBalance, isBn)

        drawPdfSummaryCard(
            canvas = canvas,
            left = PAGE_MARGIN,
            top = y,
            width = cardW,
            height = cardH,
            bgColor = Color.parseColor("#FEF2F2"),
            borderColor = Color.parseColor("#FECACA"),
            label = addedLabel,
            value = "₹${LedgerCalculator.formatMoney(doc.totalAddedAmount)}",
            valueColor = Color.parseColor("#B91C1C"),
            paint = paint,
            fillPaint = fillPaint,
            strokePaint = strokePaint
        )

        drawPdfSummaryCard(
            canvas = canvas,
            left = PAGE_MARGIN + cardW + gap,
            top = y,
            width = cardW,
            height = cardH,
            bgColor = Color.parseColor("#F0FDF4"),
            borderColor = Color.parseColor("#BBF7D0"),
            label = paidLabel,
            value = "₹${LedgerCalculator.formatMoney(doc.totalPaidAmount)}",
            valueColor = Color.parseColor("#15803D"),
            paint = paint,
            fillPaint = fillPaint,
            strokePaint = strokePaint
        )

        val closingBg = when {
            doc.closingBalance > 0.0 -> Color.parseColor("#FFF1F2")
            doc.closingBalance < 0.0 -> Color.parseColor("#EFF6FF")
            else -> Color.parseColor("#ECFDF5")
        }
        val closingBorder = when {
            doc.closingBalance > 0.0 -> Color.parseColor("#FDA4AF")
            doc.closingBalance < 0.0 -> Color.parseColor("#93C5FD")
            else -> Color.parseColor("#6EE7B7")
        }
        val closingColor = when {
            doc.closingBalance > 0.0 -> Color.parseColor("#9F1239")
            doc.closingBalance < 0.0 -> Color.parseColor("#1D4ED8")
            else -> Color.parseColor("#047857")
        }
        drawPdfSummaryCard(
            canvas = canvas,
            left = PAGE_MARGIN + (cardW + gap) * 2f,
            top = y,
            width = cardW,
            height = cardH,
            bgColor = closingBg,
            borderColor = closingBorder,
            label = closingLabel,
            value = "₹${LedgerCalculator.formatMoney(abs(doc.closingBalance))}",
            valueColor = closingColor,
            paint = paint,
            fillPaint = fillPaint,
            strokePaint = strokePaint
        )

        var nextY = y + cardH + 14f
        if (doc.partyType == KhataStatementPartyType.SUPPLIER && doc.totalRefundsAmount > 0.005) {
            val stripH = 22f
            val stripTop = y + cardH + 6f
            fillPaint.color = Color.parseColor("#F0F9FF")
            canvas.drawRoundRect(RectF(PAGE_MARGIN, stripTop, A4_WIDTH - PAGE_MARGIN, stripTop + stripH), 5f, 5f, fillPaint)
            strokePaint.color = Color.parseColor("#BAE6FD")
            canvas.drawRoundRect(RectF(PAGE_MARGIN, stripTop, A4_WIDTH - PAGE_MARGIN, stripTop + stripH), 5f, 5f, strokePaint)
            paint.textAlign = Paint.Align.LEFT
            paint.color = Color.parseColor("#0369A1")
            paint.textSize = 9.0f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            val refundLbl = if (isBn) "সাপ্লায়ার থেকে মোট রিফান্ড" else "Total Refunds from Supplier"
            canvas.drawText(refundLbl, PAGE_MARGIN + 10f, stripTop + 14.5f, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("₹${LedgerCalculator.formatMoney(doc.totalRefundsAmount)}", A4_WIDTH - PAGE_MARGIN - 10f, stripTop + 14.5f, paint)
            nextY = stripTop + stripH + 8f
        }
        return nextY
    }

    private fun drawPdfSummaryCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        bgColor: Int,
        borderColor: Int,
        label: String,
        value: String,
        valueColor: Int,
        paint: Paint,
        fillPaint: Paint,
        strokePaint: Paint
    ) {
        val rect = RectF(left, top, left + width, top + height)
        fillPaint.color = bgColor
        canvas.drawRoundRect(rect, 6f, 6f, fillPaint)
        strokePaint.color = borderColor
        canvas.drawRoundRect(rect, 6f, 6f, strokePaint)

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.parseColor("#475569")
        paint.textSize = 8.4f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(label.take(26), left + 10f, top + 19f, paint)

        paint.color = valueColor
        paint.textSize = 13.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(value, left + 10f, top + 40f, paint)
    }

    private fun drawPdfContinuationHeader(
        canvas: Canvas,
        doc: KhataStatementDocument,
        paint: Paint,
        strokePaint: Paint
    ): Float {
        var y = 40f
        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.parseColor("#0F172A")
        paint.textSize = 11.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("${doc.partyName} — ${doc.dateFilterLabel}", PAGE_MARGIN, y, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.parseColor("#64748B")
        paint.textSize = 9.0f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText(doc.storeName, A4_WIDTH - PAGE_MARGIN, y, paint)

        y += 10f
        strokePaint.color = Color.parseColor("#CBD5E1")
        canvas.drawLine(PAGE_MARGIN, y, A4_WIDTH - PAGE_MARGIN, y, strokePaint)
        return y + 14f
    }

    /**
     * Launches Android's native PrintManager preview so the user can print on any Wi-Fi/system
     * printer or tap "Save as PDF".
     */
    fun printStatementPdf(context: Context, doc: KhataStatementDocument): Boolean {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(
                context,
                if (doc.isBengali) "এই ডিভাইসে প্রিন্ট সার্ভিস উপলব্ধ নয়" else "Print service not available on this device",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }

        val fileName = buildStatementFileName(doc.partyType, doc.partyName, doc.dateFilterKey)
        val jobName = fileName.removeSuffix(".pdf")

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
                val detailsPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 9.2f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                }
                val pageCount = preparePdfPagination(doc, detailsPaint, 200).size.coerceAtLeast(1)
                val info = PrintDocumentInfo.Builder(fileName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pageCount)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: android.os.ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Invalid output destination")
                    return
                }
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onWriteCancelled()
                    return
                }
                val pdf = buildStatementPdfDocument(doc)
                try {
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        pdf.writeTo(out)
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message ?: "Failed to write PDF")
                } finally {
                    pdf.close()
                }
            }
        }

        return try {
            printManager.print(jobName, adapter, PrintAttributes.Builder().build())
            true
        } catch (e: Exception) {
            Toast.makeText(
                context,
                if (doc.isBengali) "প্রিন্ট শুরু করা যায়নি: ${e.message}" else "Could not start print job: ${e.message}",
                Toast.LENGTH_SHORT
            ).show()
            false
        }
    }

    // -------------------------------------------------------------------------
    // Cached PDF Export & Share Sheet / WhatsApp
    // -------------------------------------------------------------------------

    private fun ensureExportDir(context: Context): File {
        val dir = File(context.cacheDir, EXPORT_SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
        return dir
    }

    suspend fun exportStatementPdfUri(
        context: Context,
        doc: KhataStatementDocument
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = buildStatementFileName(doc.partyType, doc.partyName, doc.dateFilterKey)
            val file = File(ensureExportDir(context), fileName)
            val pdf = buildStatementPdfDocument(doc)
            try {
                FileOutputStream(file).use { out ->
                    pdf.writeTo(out)
                }
            } finally {
                pdf.close()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    fun shareStatementPdfUri(
        context: Context,
        uri: Uri,
        doc: KhataStatementDocument
    ): Boolean {
        val statusText = balanceStatusLabel(doc.partyType, doc.closingBalance, doc.isBengali)
        val caption = if (doc.isBengali) {
            "${doc.storeName}\n${doc.partyName} - খাতা স্টেটমেন্ট (${doc.dateFilterLabel})\n$statusText: ₹${LedgerCalculator.formatMoney(abs(doc.closingBalance))}"
        } else {
            "${doc.storeName}\n${doc.partyName} - Khata Statement (${doc.dateFilterLabel})\n$statusText: ₹${LedgerCalculator.formatMoney(abs(doc.closingBalance))}"
        }
        val subject = "${doc.partyName} - Khata Statement (${doc.dateFilterKey})"
        val chooserTitle = if (doc.isBengali) "খাতা স্টেটমেন্ট PDF শেয়ার করুন" else "Share Statement PDF"

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (e: Exception) {
            Toast.makeText(
                context,
                if (doc.isBengali) "PDF শেয়ার করা যায়নি: ${e.message}" else "Could not share PDF: ${e.message}",
                Toast.LENGTH_SHORT
            ).show()
            false
        }
    }

    // -------------------------------------------------------------------------
    // 58mm / 80mm Thermal Statement Bitmap & Bluetooth Printing
    // -------------------------------------------------------------------------

    fun createThermalStatementBitmap(
        doc: KhataStatementDocument,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM
    ): Bitmap {
        val typo = ThermalPrintingService.typographyFor(width)
        val pageWidth = typo.pageWidth
        val margin = typo.marginPx
        val usableWidth = typo.usableWidth
        val rightEdge = pageWidth - margin
        val isBn = doc.isBengali

        fun makePaint(sizePx: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = sizePx
                textAlign = align
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }

        fun wrapLines(text: String, p: Paint, maxW: Float): List<String> {
            val cleaned = text.trim()
            if (cleaned.isEmpty()) return emptyList()
            val out = mutableListOf<String>()
            val words = cleaned.split(Regex("\\s+"))
            var cur = StringBuilder()
            for (word in words) {
                val candidate = if (cur.isEmpty()) word else "$cur $word"
                if (p.measureText(candidate) <= maxW) {
                    cur = StringBuilder(candidate)
                } else {
                    if (cur.isNotEmpty()) {
                        out.add(cur.toString())
                        cur = StringBuilder()
                    }
                    if (p.measureText(word) <= maxW) {
                        cur.append(word)
                    } else {
                        var chunk = StringBuilder()
                        for (ch in word) {
                            if (p.measureText("$chunk$ch") <= maxW || chunk.isEmpty()) {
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

        fun lineHeight(p: Paint, extra: Float = 6f): Float {
            val fm = p.fontMetrics
            return (fm.descent - fm.ascent) + extra
        }

        val shopPaint = makePaint(typo.shopNamePx, bold = true, align = Paint.Align.CENTER)
        val subCenterPaint = makePaint(typo.bodyPx - 2f, bold = false, align = Paint.Align.CENTER)
        val bannerPaint = makePaint(typo.bodyPx + 2f, bold = true, align = Paint.Align.CENTER)
        val bodyPaint = makePaint(typo.bodyPx - 1f, bold = false, align = Paint.Align.LEFT)
        val bodyBoldPaint = makePaint(typo.bodyPx - 1f, bold = true, align = Paint.Align.LEFT)
        val rightPaint = makePaint(typo.bodyPx - 1f, bold = false, align = Paint.Align.RIGHT)
        val rightBoldPaint = makePaint(typo.bodyPx - 1f, bold = true, align = Paint.Align.RIGHT)
        val smallPaint = makePaint(maxOf(20f, typo.bodyPx - 4f), bold = false, align = Paint.Align.LEFT)
        val smallRightPaint = makePaint(maxOf(20f, typo.bodyPx - 4f), bold = false, align = Paint.Align.RIGHT)
        val totalBigPaint = makePaint(typo.bodyPx + 6f, bold = true, align = Paint.Align.RIGHT)
        val dividerPaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
        }

        fun renderPass(canvas: Canvas?): Float {
            var y = 18f

            fun drawCentered(text: String, p: Paint, extra: Float = 6f) {
                for (line in wrapLines(text, p, usableWidth)) {
                    val fm = p.fontMetrics
                    canvas?.drawText(line, pageWidth / 2f, y - fm.ascent, p)
                    y += lineHeight(p, extra)
                }
            }

            fun drawLeft(text: String, p: Paint, extra: Float = 5f) {
                for (line in wrapLines(text, p, usableWidth)) {
                    val fm = p.fontMetrics
                    canvas?.drawText(line, margin, y - fm.ascent, p)
                    y += lineHeight(p, extra)
                }
            }

            fun drawLeftRight(left: String, right: String, lp: Paint, rp: Paint, extra: Float = 6f) {
                val rWidth = rp.measureText(right)
                val maxLeftW = (usableWidth - rWidth - 10f).coerceAtLeast(80f)
                val leftLines = wrapLines(left, lp, maxLeftW).ifEmpty { listOf("") }
                val fmL = lp.fontMetrics
                val fmR = rp.fontMetrics
                val baselineOffset = maxOf(-fmL.ascent, -fmR.ascent)
                canvas?.drawText(leftLines.first(), margin, y + baselineOffset, lp)
                canvas?.drawText(right, rightEdge, y + baselineOffset, rp)
                y += maxOf(lineHeight(lp, extra), lineHeight(rp, extra))
                for (idx in 1 until leftLines.size) {
                    canvas?.drawText(leftLines[idx], margin, y - fmL.ascent, lp)
                    y += lineHeight(lp, extra)
                }
            }

            fun drawDivider(thick: Boolean = false) {
                y += 4f
                dividerPaint.strokeWidth = if (thick) 3f else 1.5f
                canvas?.drawLine(margin, y, rightEdge, y, dividerPaint)
                y += 10f
            }

            // 1. Store Header
            drawCentered(doc.storeName, shopPaint, 5f)
            if (doc.storeAddress.isNotBlank()) drawCentered(doc.storeAddress, subCenterPaint, 4f)
            if (doc.storePhone.isNotBlank()) drawCentered("Ph: ${doc.storePhone}", subCenterPaint, 4f)
            drawDivider(thick = true)

            // 2. Statement Banner
            val bannerTitle = when (doc.partyType) {
                KhataStatementPartyType.CUSTOMER -> if (isBn) "গ্রাহক খাতা স্টেটমেন্ট" else "CUSTOMER KHATA STATEMENT"
                KhataStatementPartyType.SUPPLIER -> if (isBn) "মহাজন খাতা স্টেটমেন্ট" else "SUPPLIER KHATA STATEMENT"
            }
            drawCentered(bannerTitle, bannerPaint, 6f)
            drawDivider(thick = false)

            // 3. Party & Period Info
            val partyLabel = when (doc.partyType) {
                KhataStatementPartyType.CUSTOMER -> if (isBn) "গ্রাহক:" else "Customer:"
                KhataStatementPartyType.SUPPLIER -> if (isBn) "মহাজন:" else "Supplier:"
            }
            drawLeft("$partyLabel ${doc.partyName}", bodyBoldPaint, 4f)
            if (doc.partyPhone.isNotBlank()) {
                drawLeft("Ph: ${doc.partyPhone}", bodyPaint, 4f)
            }
            drawLeft("${if (isBn) "সময়কাল:" else "Period:"} ${doc.dateFilterLabel}", smallPaint, 4f)
            drawLeft("${if (isBn) "তারিখ:" else "Date:"} ${doc.generatedAtDisplay}", smallPaint, 4f)
            drawDivider(thick = false)

            // 4. Period Summary
            val addedLbl = when (doc.partyType) {
                KhataStatementPartyType.CUSTOMER -> if (isBn) "মোট বাকি যোগ" else "Total Credit"
                KhataStatementPartyType.SUPPLIER -> if (isBn) "মোট বিল/বাকি" else "Total Dues"
            }
            val paidLbl = when (doc.partyType) {
                KhataStatementPartyType.CUSTOMER -> if (isBn) "মোট জমা" else "Total Paid"
                KhataStatementPartyType.SUPPLIER -> if (isBn) "মোট প্রদান" else "Total Paid"
            }
            drawLeftRight(addedLbl, "₹${LedgerCalculator.formatMoney(doc.totalAddedAmount)}", bodyPaint, rightBoldPaint, 4f)
            drawLeftRight(paidLbl, "₹${LedgerCalculator.formatMoney(doc.totalPaidAmount)}", bodyPaint, rightBoldPaint, 4f)
            if (doc.partyType == KhataStatementPartyType.SUPPLIER && doc.totalRefundsAmount > 0.005) {
                val refundSummaryLbl = if (isBn) "সাপ্লায়ার রিফান্ড" else "Refund from Supplier"
                drawLeftRight(refundSummaryLbl, "₹${LedgerCalculator.formatMoney(doc.totalRefundsAmount)}", bodyPaint, rightBoldPaint, 4f)
            }
            drawDivider(thick = true)

            // 5. Transactions
            if (doc.rows.isEmpty()) {
                drawCentered(
                    if (isBn) "এই সময়কালে কোনো লেনদেন নেই" else "No entries in this period",
                    bodyPaint,
                    8f
                )
            } else {
                drawLeftRight(
                    if (isBn) "লেনদেন (${doc.rows.size}টি)" else "ENTRIES (${doc.rows.size})",
                    if (isBn) "টাকা" else "AMOUNT",
                    bodyBoldPaint,
                    rightBoldPaint,
                    6f
                )
                drawDivider(thick = false)

                doc.rows.forEachIndexed { idx, row ->
                    val prefix = if (row.isIncrease) "+" else "-"
                    val amtText = "${prefix}₹${LedgerCalculator.formatMoney(row.amount)}"
                    drawLeftRight("${row.dateShort} • ${row.typeLabel}", amtText, bodyBoldPaint, rightBoldPaint, 3f)
                    if (row.note.isNotBlank() && !row.note.equals(row.typeLabel, ignoreCase = true)) {
                        drawLeft(row.note, smallPaint, 3f)
                    }
                    if (row.balanceAfter != null) {
                        val balLine = if (row.balanceBefore != null) {
                            "Bal: ${formatSignedBalance(row.balanceBefore)} -> ${formatSignedBalance(row.balanceAfter)}"
                        } else {
                            "Bal: ${formatSignedBalance(row.balanceAfter)}"
                        }
                        val fm = smallRightPaint.fontMetrics
                        canvas?.drawText(balLine, rightEdge, y - fm.ascent, smallRightPaint)
                        y += lineHeight(smallRightPaint, 5f)
                    }
                    if (idx < doc.rows.lastIndex) {
                        y += 2f
                        dividerPaint.strokeWidth = 1f
                        canvas?.drawLine(margin, y, rightEdge, y, dividerPaint)
                        y += 6f
                    }
                }
            }

            drawDivider(thick = true)

            // 6. Closing Balance Hero
            val statusLbl = balanceStatusLabel(doc.partyType, doc.closingBalance, isBn)
            drawLeftRight(
                statusLbl,
                "₹${LedgerCalculator.formatMoney(abs(doc.closingBalance))}",
                bodyBoldPaint,
                totalBigPaint,
                8f
            )
            drawDivider(thick = false)
            drawCentered(if (isBn) "ধন্যবাদ!" else "Thank You!", bodyBoldPaint, 12f)
            return y + 12f
        }

        val measuredHeight = ceil(renderPass(null)).toInt().coerceAtLeast(240)
        val bitmap = Bitmap.createBitmap(pageWidth, measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        renderPass(canvas)

        val binarized = ThermalPrintingService.applyHardThreshold(
            source = bitmap,
            darkness = darkness
        )
        bitmap.recycle()
        return binarized
    }

    @SuppressLint("MissingPermission")
    suspend fun printStatementOverBluetooth(
        device: BluetoothDevice,
        doc: KhataStatementDocument,
        width: ThermalPrintingService.PaperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM,
        darkness: ThermalPrintingService.PrintDarkness = ThermalPrintingService.PrintDarkness.MEDIUM,
        feedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: ThermalPrintingService.PaperFeedCommandMode = ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        speedMode: String = "SLOW"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val bitmap = try {
            createThermalStatementBitmap(
                doc = doc,
                width = width,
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
