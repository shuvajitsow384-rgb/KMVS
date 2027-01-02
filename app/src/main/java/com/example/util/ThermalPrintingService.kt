package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.ActivityCompat
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil

object ThermalPrintingService {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    /** 203 dpi thermal head ≈ 8 dots per millimetre (20 mm ≈ 160 dots, 3 mm top margin = 24 dots). */
    const val DOTS_PER_MM = 8
    const val TOP_MARGIN_MM = 3
    const val DEFAULT_FOOTER_FEED_MM = 20
    const val ESC_J_MAX_DOTS_PER_CMD = 255
    const val MIN_POST_FEED_DELAY_MS = 500L
    const val MAX_POST_FEED_DELAY_MS = 3000L
    val FOOTER_FEED_MM_OPTIONS = listOf(10, 15, 20, 25, 30)

    const val THERMAL_QR_MAX_DOTS_58MM = 300
    const val THERMAL_QR_MAX_DOTS_80MM = 450

    const val MIN_BODY_FONT_PX = 24f
    const val MIN_ITEM_NAME_FONT_PX = 26f
    const val MIN_SHOP_NAME_FONT_PX = 36f
    const val MIN_NET_TOTAL_FONT_PX = 40f

    enum class PaperWidth(val dotsWidth: Int, val label: String) {
        WIDTH_58MM(384, "58 mm (384 dots)"),
        WIDTH_80MM(576, "80 mm (576 dots)")
    }

    enum class PaperFeedCommandMode(
        val prefKey: String,
        val labelEn: String,
        val labelBn: String
    ) {
        /**
         * Universal default: pads exact blank raster rows (with an invisible 1-dot bottom-left
         * corner anchor so firmware cannot trim trailing white rows) + plain LF (`0x0A`).
         * Works reliably on SEZNIK, MTP, XPrinter, Everycom, Shreyans, and Epson printers.
         */
        UNIVERSAL_RASTER_LF("UNIVERSAL", "Universal ★", "ইউনিভার্সাল ★"),
        /** Legacy hardware dot-feed: ESC J n (0x1B 0x4A n), repeated max 255 dots per command. */
        ESC_J_DOTS("ESC_J", "ESC J", "ESC J"),
        /** Hardware line-feed fallback: ESC d n (0x1B 0x64 n) + LF safety bytes. */
        ESC_D_LINES_FALLBACK("ESC_D", "ESC d / LF", "ESC d / LF");

        fun label(isBn: Boolean): String = if (isBn) labelBn else labelEn

        companion object {
            fun fromKey(key: String?): PaperFeedCommandMode {
                return entries.firstOrNull { it.prefKey.equals(key?.trim(), ignoreCase = true) }
                    ?: UNIVERSAL_RASTER_LF
            }
        }
    }

    enum class PrintDarkness(
        val prefKey: String,
        val labelEn: String,
        val labelBn: String,
        val threshold: Int,
        val thickenHorizontal: Boolean
    ) {
        LIGHT("LIGHT", "Light", "হালকা", threshold = 120, thickenHorizontal = false),
        MEDIUM("MEDIUM", "Medium", "মাঝারি", threshold = 175, thickenHorizontal = false),
        DARK("DARK", "Dark", "গাঢ়", threshold = 215, thickenHorizontal = true);

        fun label(isBn: Boolean): String = if (isBn) labelBn else labelEn

        companion object {
            fun fromKey(key: String?): PrintDarkness {
                return entries.firstOrNull { it.prefKey.equals(key?.trim(), ignoreCase = true) }
                    ?: MEDIUM
            }

            fun fromThreshold(threshold: Int): PrintDarkness = when {
                threshold <= 145 -> LIGHT
                threshold >= 195 -> DARK
                else -> MEDIUM
            }
        }
    }

    data class ThermalTypographySpec(
        val pageWidth: Int,
        val marginPx: Float,
        val shopNamePx: Float,
        val bodyPx: Float,
        val itemNamePx: Float,
        val netTotalPx: Float,
        val creditEmphasisPx: Float
    ) {
        val usableWidth: Float get() = pageWidth - (marginPx * 2f)
    }

    fun normalizeFeedMm(mm: Int): Int {
        return if (mm in FOOTER_FEED_MM_OPTIONS) mm else DEFAULT_FOOTER_FEED_MM
    }

    fun mmToDots(feedMm: Int): Int = feedMm.coerceAtLeast(0) * DOTS_PER_MM

    fun mmToFallbackLines(feedMm: Int): Int {
        if (feedMm <= 0) return 0
        // Standard ESC/POS line height is ~30 dots (~3.75 mm at 203 dpi)
        return ceil(mmToDots(feedMm) / 30.0).toInt().coerceIn(1, 20)
    }

    /**
     * Builds the blank top margin ESC/POS bytes using `ESC J n` (`0x1B 0x4A n`)
     * placed before the receipt header so the first line is never cramped against the tear bar.
     */
    fun buildTopMarginEscPosBytes(topMarginMm: Int = TOP_MARGIN_MM): ByteArray {
        val totalDots = mmToDots(topMarginMm)
        if (totalDots <= 0) return ByteArray(0)
        val out = ByteArrayOutputStream()
        var remaining = totalDots
        while (remaining > 0) {
            val step = minOf(ESC_J_MAX_DOTS_PER_CMD, remaining)
            out.write(byteArrayOf(0x1B, 0x4A, step.toByte()))
            remaining -= step
        }
        return out.toByteArray()
    }

    const val POST_RASTER_SETTLE_DELAY_MS = 120L

    /**
     * Appends exact `feedMm * 8` white pixel rows to the bottom of a monochrome pixel buffer
     * and stamps a single 1×1 pixel anchor dot (0.125 mm) at the bottom-left tear edge `(0, newHeight - 1)`
     * so mini thermal printers (SEZNIK, MTP, XPrinter) cannot trim trailing blank rows in `GS v 0`.
     */
    fun appendUniversalBlankFeedPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        feedMm: Int
    ): Pair<IntArray, Int> {
        val extraRows = mmToDots(feedMm)
        if (extraRows <= 0 || width <= 0 || height <= 0) return pixels to height
        val newHeight = height + extraRows
        val out = IntArray(width * newHeight) { 0xFFFFFFFF.toInt() }
        val copyLen = minOf(pixels.size, width * height)
        System.arraycopy(pixels, 0, out, 0, copyLen)
        // Single 1-dot bottom-left tear-edge anchor forces stepper motor to advance all blank rows
        out[(newHeight - 1) * width] = 0xFF000000.toInt()
        return out to newHeight
    }

    /**
     * Appends exact `feedMm * 8` white pixel rows with a 1-dot bottom-left corner anchor
     * to a rendered monochrome [Bitmap] for [PaperFeedCommandMode.UNIVERSAL_RASTER_LF].
     */
    fun appendUniversalBlankFeedToBitmap(
        source: Bitmap,
        feedMm: Int
    ): Bitmap {
        val extraRows = mmToDots(feedMm)
        if (extraRows <= 0) return source
        val padded = Bitmap.createBitmap(source.width, source.height + extraRows, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(padded)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, 0f, 0f, null)
        padded.setPixel(0, padded.height - 1, Color.BLACK)
        return padded
    }

    /**
     * Builds the paper feed ESC/POS bytes to advance past the tear bar AFTER the last receipt bytes.
     * - `UNIVERSAL_RASTER_LF`: emits 2 plain `LF` (`0x0A`) flush bytes (main advance is encoded inside raster rows).
     * - `ESC_J_DOTS`: sends `ESC J n` (`0x1B 0x4A n`), repeating max 255 dots per command.
     * - `ESC_D_LINES_FALLBACK`: sends `ESC d n` (`0x1B 0x64 n`) for printers that prefer line feed.
     */
    fun buildFooterFeedEscPosBytes(
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        commandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF
    ): ByteArray {
        val totalDots = mmToDots(feedMm)
        if (totalDots <= 0) return ByteArray(0)

        return when (commandMode) {
            PaperFeedCommandMode.UNIVERSAL_RASTER_LF -> {
                byteArrayOf(0x0A, 0x0A)
            }
            PaperFeedCommandMode.ESC_J_DOTS -> {
                val out = ByteArrayOutputStream()
                var remaining = totalDots
                while (remaining > 0) {
                    val step = minOf(ESC_J_MAX_DOTS_PER_CMD, remaining)
                    out.write(byteArrayOf(0x1B, 0x4A, step.toByte()))
                    remaining -= step
                }
                out.toByteArray()
            }
            PaperFeedCommandMode.ESC_D_LINES_FALLBACK -> {
                val lines = mmToFallbackLines(feedMm)
                if (lines > 0) byteArrayOf(0x1B, 0x64, lines.toByte()) else ByteArray(0)
            }
        }
    }

    /**
     * Builds the post-receipt feed bytes (and optional partial cut `GS V 1` for legacy modes).
     * In [PaperFeedCommandMode.UNIVERSAL_RASTER_LF], omits `GS V 1` so portable tear-bar printers
     * like SEZNIK never abort trailing paper motion on an unsupported auto-cut command.
     */
    fun buildFooterFeedAndCutEscPosBytes(
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        commandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF
    ): ByteArray {
        val feedBytes = buildFooterFeedEscPosBytes(feedMm = feedMm, commandMode = commandMode)
        return when (commandMode) {
            PaperFeedCommandMode.UNIVERSAL_RASTER_LF -> feedBytes
            PaperFeedCommandMode.ESC_J_DOTS -> {
                val out = ByteArrayOutputStream(feedBytes.size + 3)
                out.write(feedBytes)
                // Partial cut without extra trailing feed: GS V 1
                out.write(byteArrayOf(0x1D, 0x56, 0x01))
                out.toByteArray()
            }
            PaperFeedCommandMode.ESC_D_LINES_FALLBACK -> {
                val out = ByteArrayOutputStream(feedBytes.size + 5)
                out.write(feedBytes)
                out.write(byteArrayOf(0x0A, 0x0A))
                out.write(byteArrayOf(0x1D, 0x56, 0x01))
                out.toByteArray()
            }
        }
    }

    /**
     * Builds the standalone "Feed Paper / Test Feed" ESC/POS payload.
     * In [PaperFeedCommandMode.UNIVERSAL_RASTER_LF], streams a blank raster strip of height
     * `feedMm * 8` (with a 1-dot bottom-left edge anchor) + `LF, LF` so SEZNIK and other
     * mini printers physically advance paper even when `ESC J` is ignored.
     */
    fun buildStandalonePaperFeedPayload(
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        commandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        paperWidth: PaperWidth = PaperWidth.WIDTH_58MM
    ): ByteArray {
        val safeFeedMm = feedMm.coerceAtLeast(1)
        return when (commandMode) {
            PaperFeedCommandMode.UNIVERSAL_RASTER_LF -> {
                val width = paperWidth.dotsWidth
                val height = mmToDots(safeFeedMm).coerceAtLeast(8)
                val pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
                pixels[(height - 1) * width] = 0xFF000000.toInt()
                val raster = encodeMonoPixelsToRasterEscPos(
                    pixels = pixels,
                    width = width,
                    height = height,
                    topMarginMm = 0
                )
                val out = ByteArrayOutputStream(raster.size + 2)
                out.write(raster)
                out.write(byteArrayOf(0x0A, 0x0A))
                out.toByteArray()
            }
            PaperFeedCommandMode.ESC_J_DOTS -> {
                val feedBytes = buildFooterFeedEscPosBytes(safeFeedMm, commandMode)
                val out = ByteArrayOutputStream(2 + feedBytes.size)
                out.write(byteArrayOf(0x1B, 0x40))
                out.write(feedBytes)
                out.toByteArray()
            }
            PaperFeedCommandMode.ESC_D_LINES_FALLBACK -> {
                val feedBytes = buildFooterFeedEscPosBytes(safeFeedMm, commandMode)
                val out = ByteArrayOutputStream(4 + feedBytes.size)
                out.write(byteArrayOf(0x1B, 0x40))
                out.write(feedBytes)
                out.write(byteArrayOf(0x0A, 0x0A))
                out.toByteArray()
            }
        }
    }

    /**
     * Computes how long to wait after flushing the final feed bytes before closing the Bluetooth socket.
     * Guarantees at least 500 ms and scales up proportionally for longer receipts so trailing bytes are never dropped.
     */
    fun computePostFeedDelayMs(totalPayloadBytes: Int): Long {
        val safeBytes = totalPayloadBytes.coerceAtLeast(0).toLong()
        val extraMs = (safeBytes / 1024L) * 20L
        return (MIN_POST_FEED_DELAY_MS + extraMs).coerceIn(MIN_POST_FEED_DELAY_MS, MAX_POST_FEED_DELAY_MS)
    }

    fun typographyFor(width: PaperWidth): ThermalTypographySpec {
        return when (width) {
            PaperWidth.WIDTH_58MM -> ThermalTypographySpec(
                pageWidth = 384,
                marginPx = 8f,
                shopNamePx = 42f,
                bodyPx = 24f,
                itemNamePx = 26f,
                netTotalPx = 40f,
                creditEmphasisPx = 26f
            )
            PaperWidth.WIDTH_80MM -> ThermalTypographySpec(
                pageWidth = 576,
                marginPx = 16f,
                shopNamePx = 52f,
                bodyPx = 28f,
                itemNamePx = 30f,
                netTotalPx = 46f,
                creditEmphasisPx = 30f
            )
        }
    }

    data class PrintTuningConfig(
        val paperWidth: PaperWidth = PaperWidth.WIDTH_58MM,
        val darkness: PrintDarkness = PrintDarkness.MEDIUM,
        val isBengali: Boolean = true,
        val feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        val feedCommandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        val speedMode: String = "SLOW",
        val includeDynamicUpiQr: Boolean = true
    )

    data class ThermalReceiptItemRow(
        val name: String,
        val qtyAndRateLeft: String,
        val lineTotalRight: String
    )

    data class ThermalTotalRow(
        val label: String,
        val value: String,
        val isBold: Boolean = false
    )

    data class ThermalUpiQrBlock(
        val upiUrl: String,
        val upiVpa: String,
        val amount: Double,
        val isDuePayment: Boolean,
        val caption: String,
        val payAmountLine: String,
        val upiIdLine: String
    )

    data class ThermalReceiptDocument(
        val shopName: String,
        val addressLine: String?,
        val phoneLine: String?,
        val billNoLine: String,
        val dateTimeLine: String,
        val customerLine: String,
        val isCreditSale: Boolean,
        val items: List<ThermalReceiptItemRow>,
        val preNetTotals: List<ThermalTotalRow>,
        val netTotalRow: ThermalTotalRow,
        val postNetTotals: List<ThermalTotalRow>,
        val creditCustomerBoldLine: String?,
        val itemsCountLine: String,
        val youSavedLine: String?,
        val upiQrBlock: ThermalUpiQrBlock? = null,
        val footerLine: String,
        val onlineOrderLine: String? = null,
        val estimateBannerLine: String? = null
    )

    /**
     * Resolves the dynamic UPI QR block for a receipt using [UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl].
     * - Only generated when payment mode is UPI (or ONLINE) or CREDIT / unpaid due (> 0).
     * - Fully paid CASH (and other non-UPI, non-due) sales always return null (no QR).
     * - Credit/due sales: uses the customer's total due after this bill (`totals.totalDue`, matching
     *   the printed "Total due" row).
     * - UPI sales: uses `totals.netTotal`.
     * - Returns null (skips QR) when [includeUpiQr] is false, [storeProfile.upiVpa] is blank/invalid,
     *   or the target amount is <= 0.
     */
    fun buildUpiQrBlock(
        sale: Sale,
        totals: ReceiptTotals,
        shopName: String,
        billNo: String,
        isBengali: Boolean,
        storeProfile: ReceiptStoreProfile,
        includeUpiQr: Boolean,
        isEstimate: Boolean = false
    ): ThermalUpiQrBlock? {
        if (!includeUpiQr) return null
        val cleanVpa = UpiQrUrlBuilder.sanitizeValidUpiVpa(storeProfile.upiVpa)
        if (cleanVpa.isBlank()) return null

        val normalizedMode = sale.paymentMode.trim().uppercase(Locale.US)
        val isSplitMode = normalizedMode == SplitPaymentLogic.PAYMENT_MODE_SPLIT
        val splitUpiLeg = if (isSplitMode) {
            SplitPaymentLogic.parseSplitAmounts(sale.notes)?.upiAmount ?: 0.0
        } else {
            0.0
        }
        val isUpiPayment = normalizedMode == "UPI" || normalizedMode == "ONLINE" ||
            (isSplitMode && splitUpiLeg > 0.005)
        val isCreditMode = normalizedMode == "CREDIT"

        val isDuePayment: Boolean
        val targetAmount: Double
        val customNote: String?

        if (isEstimate) {
            // Estimate QR prints ONLY when UPI (or Split with UPI > 0) or Credit mode is selected.
            if (!isUpiPayment && !isCreditMode) return null
            val prevDue = if (sale.customerId.isNotBlank()) sale.previousBalance.coerceAtLeast(0.0) else 0.0
            val totalPayable = prevDue + totals.netTotal
            isDuePayment = isCreditMode || prevDue > 0.005
            targetAmount = if (isSplitMode && prevDue <= 0.005 && splitUpiLeg > 0.005) {
                splitUpiLeg
            } else {
                totalPayable
            }
            customNote = "Estimate"
        } else {
            isDuePayment = totals.isCreditOrDue || totals.due > 0.005
            if (!isUpiPayment && !isDuePayment) return null
            targetAmount = when {
                isDuePayment -> totals.totalDue
                isSplitMode -> splitUpiLeg
                else -> totals.netTotal
            }
            customNote = null
        }
        if (targetAmount <= 0.005) return null

        val upiUrl = UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl(
            upiVpa = cleanVpa,
            storeName = shopName,
            amount = targetAmount,
            billNo = billNo,
            isDuePayment = isDuePayment,
            customNote = customNote
        ) ?: return null

        return ThermalUpiQrBlock(
            upiUrl = upiUrl,
            upiVpa = cleanVpa,
            amount = targetAmount,
            isDuePayment = isDuePayment,
            caption = BengaliReceiptTranslator.thermalUpiQrCaption(
                isDuePayment = isDuePayment,
                isBengali = isBengali
            ),
            payAmountLine = BengaliReceiptTranslator.thermalUpiPayAmountLine(
                amount = targetAmount,
                isBengali = isBengali
            ),
            upiIdLine = BengaliReceiptTranslator.thermalUpiIdLine(cleanVpa)
        )
    }

    /**
     * Builds the structured single-language receipt model from a Sale + SaleItems.
     * Pure Kotlin so all formatting, ordering, savings, credit, UPI QR, and digit rules are unit-testable.
     */
    fun buildReceiptDocument(
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        includeUpiQr: Boolean = true,
        customerRunningBalance: Double? = null,
        isEstimate: Boolean = false
    ): ThermalReceiptDocument {
        require(items.isNotEmpty()) { "Cannot render receipt for an empty bill" }

        val shopName = BengaliReceiptTranslator.resolveStoreName(storeProfile, isBengali)
        val addressLine = storeProfile.address.trim().takeIf { it.isNotBlank() }
        val phoneLine = BengaliReceiptTranslator.formatPhoneLine(storeProfile.phone, isBengali)
            .takeIf { it.isNotBlank() }

        val billNo = if (isEstimate) "" else BengaliReceiptTranslator.formatBillNumber(sale.id)
        val billNoLine = if (isEstimate) "" else "${BengaliReceiptTranslator.billNoLabel(isBengali)} $billNo"
        val dateStr = BengaliReceiptTranslator.formatDateTime(sale.datetime, isBengali)
        val dateTimeLine = "${BengaliReceiptTranslator.thermalDateLabel(isBengali)} $dateStr"

        val custName = sale.customerName.trim().ifBlank {
            BengaliReceiptTranslator.walkInCustomer(isBengali)
        }
        val customerLine = "${BengaliReceiptTranslator.customerLabel(isBengali)} $custName"

        val totals = BengaliReceiptTranslator.calculateTotals(sale, items, customerRunningBalance)
        val totalSavings = BengaliReceiptTranslator.calculateOfferSavings(sale, items)

        val itemRows = items.map { item ->
            val lineTotal = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
            ThermalReceiptItemRow(
                name = BengaliReceiptTranslator.getItemName(item, isBengali),
                qtyAndRateLeft = BengaliReceiptTranslator.formatThermalQtyTimesRate(
                    quantity = item.quantity,
                    unitType = item.unitType,
                    unitPrice = item.unitPrice,
                    isBengali = isBengali
                ),
                lineTotalRight = BengaliReceiptTranslator.formatCurrency(lineTotal, isBengali)
            )
        }

        // Exact order: Subtotal, Discount, Delivery Charge (if > 0), Round off -> [divider] -> NET TOTAL
        val preNetTotals = buildList {
            add(
                ThermalTotalRow(
                    label = BengaliReceiptTranslator.thermalSubtotalLabel(isBengali),
                    value = BengaliReceiptTranslator.formatCurrency(totals.subtotal, isBengali)
                )
            )
            add(
                ThermalTotalRow(
                    label = BengaliReceiptTranslator.thermalDiscountLabel(sale, isBengali),
                    value = BengaliReceiptTranslator.formatDiscount(totals.discount, isBengali)
                )
            )
            if (totals.couponDiscount > 0.005) {
                add(
                    ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalCouponDiscountLabel(totals.couponCode, isBengali),
                        value = BengaliReceiptTranslator.formatDiscount(totals.couponDiscount, isBengali)
                    )
                )
            }
            if (totals.loyaltyDiscount > 0.005) {
                add(
                    ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalLoyaltyDiscountLabel(totals.loyaltyPointsRedeemed, isBengali),
                        value = BengaliReceiptTranslator.formatDiscount(totals.loyaltyDiscount, isBengali)
                    )
                )
            }
            if (totals.deliveryCharge > 0.005) {
                add(
                    ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalDeliveryChargeLabel(isBengali),
                        value = BengaliReceiptTranslator.formatCurrency(totals.deliveryCharge, isBengali)
                    )
                )
            }
            add(
                ThermalTotalRow(
                    label = BengaliReceiptTranslator.thermalRoundOffLabel(isBengali),
                    value = BengaliReceiptTranslator.formatSignedCurrency(totals.roundOff, isBengali)
                )
            )
        }

        val estimatePrevDue = if (isEstimate && sale.customerId.isNotBlank() && sale.previousBalance > 0.005) {
            sale.previousBalance
        } else {
            0.0
        }
        val showEstimateDueBlock = isEstimate && estimatePrevDue > 0.005

        val netTotalRow = ThermalTotalRow(
            label = if (showEstimateDueBlock) {
                BengaliReceiptTranslator.thermalThisBillTotalLabel(isBengali)
            } else {
                BengaliReceiptTranslator.thermalNetTotalLabel(isBengali)
            },
            value = BengaliReceiptTranslator.formatCurrency(totals.netTotal, isBengali),
            isBold = true
        )

        val postNetTotals = buildList {
            if (isEstimate) {
                if (showEstimateDueBlock) {
                    add(
                        ThermalTotalRow(
                            label = BengaliReceiptTranslator.thermalPreviousDueLabel(isBengali),
                            value = BengaliReceiptTranslator.formatCurrency(estimatePrevDue, isBengali),
                            isBold = false
                        )
                    )
                    add(
                        ThermalTotalRow(
                            label = BengaliReceiptTranslator.thermalTotalPayableLabel(isBengali),
                            value = BengaliReceiptTranslator.formatCurrency(estimatePrevDue + totals.netTotal, isBengali),
                            isBold = true
                        )
                    )
                }
            } else if (totals.showKhataBlock) {
                add(
                    ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalPaymentModeLabel(isBengali),
                        value = BengaliReceiptTranslator.thermalSalePaymentModeValue(sale, isBengali)
                    )
                )
                BengaliReceiptTranslator.buildKhataReceiptRows(
                    totals = totals,
                    isBengali = isBengali,
                    withColon = false
                ).forEach { row ->
                    add(
                        ThermalTotalRow(
                            label = row.label,
                            value = row.value,
                            isBold = row.isBold
                        )
                    )
                }
            } else {
                add(
                    ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalReceivedLabel(isBengali),
                        value = BengaliReceiptTranslator.formatCurrency(totals.received, isBengali)
                    )
                )
                add(
                    ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalChangeLabel(isBengali),
                        value = BengaliReceiptTranslator.formatCurrency(totals.change, isBengali)
                    )
                )
                add(
                    ThermalTotalRow(
                        label = BengaliReceiptTranslator.thermalPaymentModeLabel(isBengali),
                        value = BengaliReceiptTranslator.thermalSalePaymentModeValue(sale, isBengali)
                    )
                )
            }
            if (!isEstimate && totals.loyaltyPointsEarned > 0.0) {
                add(
                    ThermalTotalRow(
                        label = if (isBengali) "★ অর্জিত পয়েন্ট" else "★ Points Earned",
                        value = "+${LoyaltyCouponCalculator.formatPoints(totals.loyaltyPointsEarned, isBengali)}",
                        isBold = true
                    )
                )
            }
        }

        // Customer is printed ONCE on the receipt (header only) — never duplicated after totals
        val creditCustomerBoldLine: String? = null
        val itemsCountLine = BengaliReceiptTranslator.thermalItemsCountLine(items.size, isBengali)
        val youSavedLine = if (totalSavings > 0.005) {
            BengaliReceiptTranslator.thermalYouSavedLine(totalSavings, isBengali)
        } else {
            null
        }
        // Always use Latin/saved store name for UPI `pn` parameter so banking apps display it cleanly
        val upiPayeeName = storeProfile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val upiQrBlock = buildUpiQrBlock(
            sale = sale,
            totals = totals,
            shopName = upiPayeeName,
            billNo = billNo,
            isBengali = isBengali,
            storeProfile = storeProfile,
            includeUpiQr = includeUpiQr,
            isEstimate = isEstimate
        )
        val footerLine = BengaliReceiptTranslator.thermalFooterMessage(isBengali)
        val onlineOrderLine = if (isEstimate) null else OnlineOrderSaleHelper.extractOnlineOrderLabel(sale)
        val estimateBannerLine = if (isEstimate) BengaliReceiptTranslator.thermalEstimateBanner(isBengali) else null

        return ThermalReceiptDocument(
            shopName = shopName,
            addressLine = addressLine,
            phoneLine = phoneLine,
            billNoLine = billNoLine,
            dateTimeLine = dateTimeLine,
            customerLine = customerLine,
            isCreditSale = !isEstimate && totals.isCreditOrDue,
            items = itemRows,
            preNetTotals = preNetTotals,
            netTotalRow = netTotalRow,
            postNetTotals = postNetTotals,
            creditCustomerBoldLine = creditCustomerBoldLine,
            itemsCountLine = itemsCountLine,
            youSavedLine = youSavedLine,
            upiQrBlock = upiQrBlock,
            footerLine = footerLine,
            onlineOrderLine = onlineOrderLine,
            estimateBannerLine = estimateBannerLine
        )
    }

    /**
     * Checks if Bluetooth permissions are granted.
     */
    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Pure Kotlin printer matcher for paired Bluetooth devices:
     * matches Bluetooth major class IMAGING (0x0600, printers/imaging) OR names containing
     * printer / POS / BT / Seznik / thermal printer model keywords.
     */
    fun isLikelyPrinterDevice(
        deviceName: String?,
        majorDeviceClass: Int?,
        deviceClass: Int? = null
    ): Boolean {
        val imagingMajor = BluetoothClass.Device.Major.IMAGING // 0x0600 = 1536
        if (majorDeviceClass == imagingMajor) return true
        if (deviceClass != null && (deviceClass and 0x1F00) == imagingMajor) return true

        val name = deviceName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (name.isBlank()) return false

        val keywords = listOf(
            "printer", "print", "pos", "bt", "seznik", "thermal",
            "xprinter", "xp-", "mpt", "rpp", "mtp", "epson",
            "bixolon", "gprinter", "sunmi", "rugtek", "bluprints", "everycom", "shreyans"
        )
        return keywords.any { name.contains(it) }
    }

    @SuppressLint("MissingPermission")
    fun isLikelyPrinter(device: BluetoothDevice): Boolean {
        val btClass = try { device.bluetoothClass } catch (_: Exception) { null }
        val name = try { device.name } catch (_: Exception) { null }
        return isLikelyPrinterDevice(
            deviceName = name,
            majorDeviceClass = btClass?.majorDeviceClass,
            deviceClass = btClass?.deviceClass
        )
    }

    /**
     * Retrieves the list of bonded (paired) Bluetooth devices.
     */
    @SuppressLint("MissingPermission")
    fun getPairedPrinters(context: Context): List<BluetoothDevice> {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        if (!hasBluetoothPermission(context)) return emptyList()

        return try {
            adapter.bondedDevices?.toList() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Pure 1-bit monochrome binarizer: converts ARGB pixels to strictly pure BLACK (0xFF000000)
     * or pure WHITE (0xFFFFFFFF) with zero anti-aliasing grey.
     * Optional 1px horizontal thickening is used for PrintDarkness.DARK, excluding any rows in
     * [noThickenRowRanges] (such as the store title so letters never merge).
     */
    fun binarizeArgbPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        threshold: Int,
        thickenHorizontal: Boolean,
        noThickenRowRanges: List<IntRange> = emptyList()
    ): IntArray {
        val total = width * height
        val mono = BooleanArray(total)
        val clamped = threshold.coerceIn(0, 255)
        for (i in 0 until total) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luminance = (r * 299 + g * 587 + b * 114) / 1000
            mono[i] = luminance <= clamped
        }

        val out = IntArray(total)
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        for (y in 0 until height) {
            val rowOff = y * width
            val allowThickenRow = thickenHorizontal && noThickenRowRanges.none { y in it }
            for (x in 0 until width) {
                val idx = rowOff + x
                val isDark = if (!allowThickenRow) {
                    mono[idx]
                } else {
                    mono[idx] || (x > 0 && mono[idx - 1])
                }
                out[idx] = if (isDark) black else white
            }
        }
        return out
    }

    /**
     * Applies hard threshold binarization (pure black on pure white, zero grey) to a Bitmap.
     */
    fun applyHardThreshold(
        source: Bitmap,
        darkness: PrintDarkness,
        noThickenRowRanges: List<IntRange> = emptyList()
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val outPixels = binarizeArgbPixels(
            pixels = pixels,
            width = w,
            height = h,
            threshold = darkness.threshold,
            thickenHorizontal = darkness.thickenHorizontal,
            noThickenRowRanges = noThickenRowRanges
        )
        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(outPixels, 0, w, 0, 0, w, h)
        return outBmp
    }

    /**
     * Renders the receipt as a pure 1-bit black-on-white Bitmap at EXACT printer width
     * (384px for 58mm, 576px for 80mm; zero scaling up or down, zero anti-aliasing grey).
     */
    fun createReceiptBitmap(
        sale: Sale,
        items: List<SaleItem>,
        width: PaperWidth,
        isBengali: Boolean,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        darkness: PrintDarkness = PrintDarkness.MEDIUM,
        includeUpiQr: Boolean = true,
        includeTearBarPreview: Boolean = false,
        previewFeedMm: Int = DEFAULT_FOOTER_FEED_MM,
        customerRunningBalance: Double? = null,
        isEstimate: Boolean = false
    ): Bitmap {
        val doc = buildReceiptDocument(
            sale = sale,
            items = items,
            isBengali = isBengali,
            storeProfile = storeProfile,
            includeUpiQr = includeUpiQr,
            customerRunningBalance = customerRunningBalance,
            isEstimate = isEstimate
        )
        return renderDocumentBitmap(
            doc = doc,
            width = width,
            darkness = darkness,
            includeTearBarPreview = includeTearBarPreview,
            previewFeedMm = previewFeedMm
        )
    }

    private fun renderDocumentBitmap(
        doc: ThermalReceiptDocument,
        width: PaperWidth,
        darkness: PrintDarkness,
        includeTearBarPreview: Boolean,
        previewFeedMm: Int
    ): Bitmap {
        val spec = typographyFor(width)
        val pageWidth = spec.pageWidth
        val margin = spec.marginPx
        val usableWidth = spec.usableWidth
        val rightEdge = pageWidth - margin
        val centerX = pageWidth / 2f

        val regularTf = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val boldTf = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        fun makePaint(sizePx: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint {
            return Paint().apply {
                color = Color.BLACK
                // Render with AA onto scratch canvas so Bengali conjuncts/curves stay intact,
                // then immediately binarize every pixel to pure black/white via hard threshold.
                isAntiAlias = true
                textSize = sizePx
                typeface = if (bold) boldTf else regularTf
                textAlign = align
            }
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
                val candidate = if (current.isEmpty()) word else "${current} $word"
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

        // Normal bold title ONLY (no fake-bold, no stroke thickening, no extra dilation)
        val shopPaint = makePaint(spec.shopNamePx, bold = true, align = Paint.Align.CENTER)
        val bodyCenterPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.CENTER)
        val bodyBoldCenterPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.CENTER)
        val bodyLeftPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.LEFT)
        val bodyBoldLeftPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.LEFT)
        val bodyRightPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.RIGHT)
        val bodyBoldRightPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.RIGHT)
        val itemNamePaint = makePaint(spec.itemNamePx, bold = true, align = Paint.Align.LEFT)
        val netTotalLeftPaint = makePaint(spec.netTotalPx, bold = true, align = Paint.Align.LEFT)
        val netTotalRightPaint = makePaint(spec.netTotalPx, bold = true, align = Paint.Align.RIGHT)
        val creditBoldLeftPaint = makePaint(spec.creditEmphasisPx, bold = true, align = Paint.Align.LEFT)
        val creditBoldRightPaint = makePaint(spec.creditEmphasisPx, bold = true, align = Paint.Align.RIGHT)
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

        // Keep store name on ONE line if it fits naturally without horizontal squishing; else wrap to max 2 lines
        val cleanShopName = doc.shopName.trim()
        val shopNameSingleLineMinPx = if (width == PaperWidth.WIDTH_80MM) 40f else 34f
        var fittedShopSizePx = spec.shopNamePx
        shopPaint.textSize = fittedShopSizePx
        while (fittedShopSizePx > shopNameSingleLineMinPx && shopPaint.measureText(cleanShopName) > usableWidth) {
            fittedShopSizePx -= 2f
            shopPaint.textSize = fittedShopSizePx
        }
        val shopNameLines = if (shopPaint.measureText(cleanShopName) <= usableWidth) {
            listOf(cleanShopName)
        } else {
            var wrapSizePx = spec.shopNamePx
            shopPaint.textSize = wrapSizePx
            var wrapped = wrapLines(cleanShopName, shopPaint, usableWidth)
            while (wrapped.size > 2 && wrapSizePx > shopNameSingleLineMinPx) {
                wrapSizePx -= 2f
                shopPaint.textSize = wrapSizePx
                wrapped = wrapLines(cleanShopName, shopPaint, usableWidth)
            }
            wrapped.take(2)
        }
        val addressLines = doc.addressLine?.let { wrapLines(it, bodyCenterPaint, usableWidth) }.orEmpty()
        val customerLines = wrapLines(
            doc.customerLine,
            if (doc.isCreditSale) creditBoldLeftPaint else bodyLeftPaint,
            usableWidth
        )
        val wrappedItems = doc.items.map { item ->
            item to wrapLines(item.name, itemNamePaint, usableWidth)
        }
        val qrCaptionLines = doc.upiQrBlock?.let { qr ->
            wrapLines(qr.caption, bodyBoldCenterPaint, usableWidth)
        }.orEmpty()
        val qrMaxWidthDots = if (width == PaperWidth.WIDTH_80MM) {
            THERMAL_QR_MAX_DOTS_80MM
        } else {
            THERMAL_QR_MAX_DOTS_58MM
        }
        val qrBitmap: Bitmap? = doc.upiQrBlock?.let { qr ->
            QrCodeGenerator.generateBitmapForThermalWidth(
                text = qr.upiUrl,
                maxWidthDots = qrMaxWidthDots,
                quietZone = 4
            )
        }
        val footerLines = wrapLines(doc.footerLine, bodyBoldCenterPaint, usableWidth)

        // Record title & QR vertical bounds so neither ever gets horizontal dilation/thickening
        var titleTopY = 0
        var titleBottomY = 0
        var qrTopY = -1
        var qrBottomY = -1

        // Two-pass layout runner: pass 1 measures exact height (canvas == null), pass 2 draws
        fun layoutReceipt(canvas: Canvas?): Float {
            var y = 8f // Tight top padding — eliminates blank gap at top of receipts

            fun drawLineCentered(text: String, paint: Paint, extraSpacing: Float = 6f, forceSingleLine: Boolean = false) {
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

            fun drawLineLeft(text: String, paint: Paint, extraSpacing: Float = 6f) {
                val fm = paint.fontMetrics
                val baseline = y - fm.ascent
                if (canvas != null) {
                    val savedScale = paint.textScaleX
                    val w = paint.measureText(text)
                    if (w > usableWidth && w > 0f) {
                        paint.textScaleX = (usableWidth / w).coerceAtLeast(0.70f)
                    }
                    canvas.drawText(text, margin, baseline, paint)
                    paint.textScaleX = savedScale
                }
                y += lineHeight(paint, extraSpacing)
            }

            fun drawLeftRightSameBaseline(
                leftText: String,
                rightText: String,
                leftPaint: Paint,
                rightPaint: Paint,
                extraSpacing: Float = 8f
            ) {
                val fmLeft = leftPaint.fontMetrics
                val fmRight = rightPaint.fontMetrics
                val minAscent = minOf(fmLeft.ascent, fmRight.ascent)
                val maxDescent = maxOf(fmLeft.descent, fmRight.descent)
                val baseline = y - minAscent
                if (canvas != null) {
                    val savedLeftScale = leftPaint.textScaleX
                    val savedRightScale = rightPaint.textScaleX
                    val minGap = 12f
                    val lw = leftPaint.measureText(leftText)
                    val rw = rightPaint.measureText(rightText)
                    val totalNeeded = lw + rw + minGap
                    if (totalNeeded > usableWidth && totalNeeded > 0f) {
                        val scale = (usableWidth / totalNeeded).coerceAtLeast(0.65f)
                        leftPaint.textScaleX = scale
                        rightPaint.textScaleX = scale
                    }
                    canvas.drawText(leftText, margin, baseline, leftPaint)
                    canvas.drawText(rightText, rightEdge, baseline, rightPaint)
                    leftPaint.textScaleX = savedLeftScale
                    rightPaint.textScaleX = savedRightScale
                }
                val h = ceil((maxDescent - minAscent + extraSpacing).toDouble()).toFloat()
                y += h
            }

            fun drawSolidDivider(thick: Boolean = true, topPad: Float = 8f, bottomPad: Float = 10f) {
                y += topPad
                val p = if (thick) dividerPaint else thinDividerPaint
                canvas?.drawLine(margin, y, rightEdge, y, p)
                y += p.strokeWidth + bottomPad
            }

            // 1. Header: normal bold store name (1 line if it fits, else wrapped to 2 lines), zero dilation
            titleTopY = y.toInt().coerceAtLeast(0)
            shopNameLines.forEach { line ->
                drawLineCentered(line, shopPaint, extraSpacing = 6f, forceSingleLine = false)
            }
            titleBottomY = ceil(y.toDouble()).toInt().coerceAtLeast(titleTopY)
            addressLines.forEach { addrLine ->
                drawLineCentered(addrLine, bodyCenterPaint, extraSpacing = 4f)
            }
            doc.phoneLine?.let { ph ->
                drawLineCentered(ph, bodyCenterPaint, extraSpacing = 4f, forceSingleLine = true)
            }

            drawSolidDivider(thick = true, topPad = 8f, bottomPad = 10f)

            // 1b. Optional Estimate Banner (pre-sale unpaid bill)
            doc.estimateBannerLine?.let { banner ->
                drawLineCentered(banner, bodyBoldCenterPaint, extraSpacing = 6f, forceSingleLine = true)
                drawSolidDivider(thick = true, topPad = 4f, bottomPad = 10f)
            }

            // 2. Bill No (omitted for estimates), Date/Time, Customer
            if (doc.billNoLine.isNotBlank()) {
                val canFitBillAndDateSideBySide =
                    (bodyBoldLeftPaint.measureText(doc.billNoLine) + bodyRightPaint.measureText(doc.dateTimeLine) + 16f) <= usableWidth
                if (canFitBillAndDateSideBySide) {
                    drawLeftRightSameBaseline(
                        leftText = doc.billNoLine,
                        rightText = doc.dateTimeLine,
                        leftPaint = bodyBoldLeftPaint,
                        rightPaint = bodyRightPaint,
                        extraSpacing = 6f
                    )
                } else {
                    drawLineLeft(doc.billNoLine, bodyBoldLeftPaint, extraSpacing = 4f)
                    drawLineLeft(doc.dateTimeLine, bodyLeftPaint, extraSpacing = 4f)
                }
            } else {
                drawLineLeft(doc.dateTimeLine, bodyLeftPaint, extraSpacing = 4f)
            }

            val custPaint = if (doc.isCreditSale) creditBoldLeftPaint else bodyLeftPaint
            customerLines.forEach { line ->
                drawLineLeft(line, custPaint, extraSpacing = 4f)
            }
            doc.onlineOrderLine?.let { orderLine ->
                drawLineLeft(orderLine, bodyBoldLeftPaint, extraSpacing = 4f)
            }

            drawSolidDivider(thick = true, topPad = 8f, bottomPad = 12f)

            // 3. Items (No separate Qty column):
            //    Line 1: Item name (full width, >=26px bold, wrapped if long)
            //    Line 2: "2 kg x ₹28.00" left, "₹56.00" right-aligned on same baseline
            wrappedItems.forEachIndexed { index, (item, nameLines) ->
                nameLines.forEach { nameLine ->
                    drawLineLeft(nameLine, itemNamePaint, extraSpacing = 4f)
                }
                drawLeftRightSameBaseline(
                    leftText = item.qtyAndRateLeft,
                    rightText = item.lineTotalRight,
                    leftPaint = bodyLeftPaint,
                    rightPaint = bodyBoldRightPaint,
                    extraSpacing = if (index < wrappedItems.lastIndex) 12f else 6f
                )
            }

            drawSolidDivider(thick = true, topPad = 8f, bottomPad = 10f)

            // 4. Totals Block (every label left-aligned, value right-aligned ON THE SAME BASELINE):
            //    Subtotal, Discount, Round off -> Divider -> NET TOTAL (40px+ bold) -> Received, Change/Due, Payment Mode
            doc.preNetTotals.forEach { row ->
                drawLeftRightSameBaseline(
                    leftText = row.label,
                    rightText = row.value,
                    leftPaint = bodyLeftPaint,
                    rightPaint = bodyRightPaint,
                    extraSpacing = 6f
                )
            }

            drawSolidDivider(thick = true, topPad = 6f, bottomPad = 10f)

            drawLeftRightSameBaseline(
                leftText = doc.netTotalRow.label,
                rightText = doc.netTotalRow.value,
                leftPaint = netTotalLeftPaint,
                rightPaint = netTotalRightPaint,
                extraSpacing = 8f
            )

            if (doc.postNetTotals.isNotEmpty()) {
                drawSolidDivider(thick = false, topPad = 6f, bottomPad = 10f)

                doc.postNetTotals.forEach { row ->
                    val lp = if (row.isBold) bodyBoldLeftPaint else bodyLeftPaint
                    val rp = if (row.isBold) bodyBoldRightPaint else bodyRightPaint
                    drawLeftRightSameBaseline(
                        leftText = row.label,
                        rightText = row.value,
                        leftPaint = lp,
                        rightPaint = rp,
                        extraSpacing = 6f
                    )
                }
            }

            drawSolidDivider(thick = true, topPad = 8f, bottomPad = 10f)

            // 5. Items count & Offer savings ("You saved ₹X")
            drawLineCentered(doc.itemsCountLine, bodyBoldCenterPaint, extraSpacing = 6f)
            doc.youSavedLine?.let { saved ->
                drawLineCentered(saved, makePaint(spec.itemNamePx, bold = true, align = Paint.Align.CENTER), extraSpacing = 8f)
            }

            // 6. Dynamic UPI QR Block (printed ONCE, after totals and BEFORE footer)
            val qrBlock = doc.upiQrBlock
            if (qrBlock != null && qrBitmap != null) {
                drawSolidDivider(thick = false, topPad = 6f, bottomPad = 8f)
                qrCaptionLines.forEach { line ->
                    drawLineCentered(line, bodyBoldCenterPaint, extraSpacing = 4f)
                }
                y += 4f
                // Reserve integer-aligned pure white box; QR is stamped directly AFTER binarization
                // with exact integer left padding and zero resampling/dilation.
                val qrDrawTop = ceil(y.toDouble()).toInt()
                qrTopY = qrDrawTop
                y = (qrDrawTop + qrBitmap.height).toFloat() + 6f
                qrBottomY = qrDrawTop + qrBitmap.height
                drawLineCentered(
                    text = qrBlock.payAmountLine,
                    paint = makePaint(spec.itemNamePx, bold = true, align = Paint.Align.CENTER),
                    extraSpacing = 4f,
                    forceSingleLine = true
                )
                drawLineCentered(
                    text = qrBlock.upiIdLine,
                    paint = bodyCenterPaint,
                    extraSpacing = 6f,
                    forceSingleLine = true
                )
                drawSolidDivider(thick = false, topPad = 4f, bottomPad = 8f)
            }

            // 7. Footer ("Thank you! Visit again." / "ধন্যবাদ! আবার আসবেন।")
            y += 4f
            footerLines.forEach { line ->
                drawLineCentered(line, bodyBoldCenterPaint, extraSpacing = 6f)
            }
            // Extra bottom descent cushion so Bengali lower matras never clip at bitmap bottom
            y += 12f

            // Optional tear-bar preview (ONLY in Settings live preview, never sent to thermal printer)
            if (includeTearBarPreview) {
                val previewDots = mmToDots(previewFeedMm.coerceIn(0, 35))
                val feedPreviewGap = (previewDots * 0.6f).coerceIn(24f, 160f)
                y += feedPreviewGap
                if (canvas != null) {
                    var dx = margin
                    while (dx < rightEdge) {
                        canvas.drawLine(dx, y, (dx + 10f).coerceAtMost(rightEdge), y, thinDividerPaint)
                        dx += 18f
                    }
                }
                y += 8f
                val tearLabel = "-- TEAR / CUT (${previewFeedMm} mm / $previewDots dots) --"
                drawLineCentered(
                    tearLabel,
                    makePaint(18f, bold = false, align = Paint.Align.CENTER),
                    extraSpacing = 6f,
                    forceSingleLine = true
                )
            }

            return y
        }

        val exactHeight = ceil(layoutReceipt(canvas = null).toDouble()).toInt().coerceAtLeast(120)
        val rawBitmap = Bitmap.createBitmap(pageWidth, exactHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(rawBitmap)
        canvas.drawColor(Color.WHITE)
        layoutReceipt(canvas = canvas)

        // Immediately binarize text to pure black on pure white using the exact same threshold for
        // title & body, while skipping horizontal thickening on the store title so letters never merge
        val noThickenRanges = buildList {
            if (titleBottomY > titleTopY) add(titleTopY until titleBottomY)
            if (qrTopY >= 0 && qrBottomY > qrTopY) add(qrTopY until qrBottomY)
        }
        val monoBitmap = applyHardThreshold(rawBitmap, darkness, noThickenRowRanges = noThickenRanges)
        // Stamp pure 1-bit integer-dot QR directly onto the final binarized bitmap at exact integer
        // left padding (zero resampling, zero smoothing, zero dilation/thickening)
        if (qrBitmap != null && qrTopY >= 0 && qrBottomY > qrTopY) {
            val monoCanvas = Canvas(monoBitmap)
            val qrLeft = ((pageWidth - qrBitmap.width) / 2).coerceAtLeast(0)
            monoCanvas.drawBitmap(qrBitmap, qrLeft.toFloat(), qrTopY.toFloat(), qrBitmapPaint)
        }
        qrBitmap?.recycle()
        if (monoBitmap !== rawBitmap) {
            rawBitmap.recycle()
        }
        return monoBitmap
    }

    /**
     * Pure Kotlin ESC/POS raster-only encoder (`ESC @`, `ESC a 1`, 3 mm `ESC J` top margin, `GS v 0` + packed 1-bit pixel rows).
     * Does NOT include footer feed or cut commands so Bluetooth streaming can wait for all raster
     * chunks to finish before sending the footer feed bytes.
     */
    fun encodeMonoPixelsToRasterEscPos(
        pixels: IntArray,
        width: Int,
        height: Int,
        topMarginMm: Int = TOP_MARGIN_MM
    ): ByteArray {
        val widthBytes = (width + 7) / 8
        val topMarginBytes = buildTopMarginEscPosBytes(topMarginMm)
        val stream = ByteArrayOutputStream(widthBytes * height + topMarginBytes.size + 16)

        // 1. Initialize printer once: ESC @
        stream.write(byteArrayOf(0x1B, 0x40))

        // 2. Align Center: ESC a 1
        stream.write(byteArrayOf(0x1B, 0x61, 0x01))

        // 3. Blank top margin via ESC J n (default 3 mm = 24 dots) so header is never cramped
        if (topMarginBytes.isNotEmpty()) {
            stream.write(topMarginBytes)
        }

        // 4. GS v 0 0 xL xH yL yH (Raster Bit Image mode, normal 1:1 dot density — no scaling)
        val xL = (widthBytes % 256).toByte()
        val xH = (widthBytes / 256).toByte()
        val yL = (height % 256).toByte()
        val yH = (height / 256).toByte()
        stream.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00, xL, xH, yL, yH))

        // 4. Packed 1-bit pixel rows (pure black/white threshold at 128)
        for (y in 0 until height) {
            val rowOff = y * width
            for (xByte in 0 until widthBytes) {
                var byteVal = 0
                for (b in 0..7) {
                    val x = xByte * 8 + b
                    if (x < width) {
                        val pixel = pixels[rowOff + x]
                        val r = (pixel shr 16) and 0xFF
                        val g = (pixel shr 8) and 0xFF
                        val bl = pixel and 0xFF
                        val luminance = (r * 299 + g * 587 + bl * 114) / 1000
                        if (luminance < 128) {
                            byteVal = byteVal or (0x80 shr b)
                        }
                    }
                }
                stream.write(byteVal)
            }
        }

        return stream.toByteArray()
    }

    /**
     * Pure Kotlin ESC/POS full receipt encoder:
     * 1. ESC @ (init once)
     * 2. ESC a 1 (center)
     * 3. GS v 0 raster image at EXACT bitmap width
     * 4. ESC J n (0x1B 0x4A n, repeated max 255 dots per command; or ESC d n fallback) AFTER raster bytes
     * 5. GS V 1 (partial cut) AFTER feed bytes
     */
    fun encodeMonoPixelsToEscPos(
        pixels: IntArray,
        width: Int,
        height: Int,
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF
    ): ByteArray {
        val (effectivePixels, effectiveHeight) = if (
            feedCommandMode == PaperFeedCommandMode.UNIVERSAL_RASTER_LF && feedMm > 0
        ) {
            appendUniversalBlankFeedPixels(pixels = pixels, width = width, height = height, feedMm = feedMm)
        } else {
            pixels to height
        }
        val raster = encodeMonoPixelsToRasterEscPos(pixels = effectivePixels, width = width, height = effectiveHeight)
        val feedAndCut = buildFooterFeedAndCutEscPosBytes(feedMm = feedMm, commandMode = feedCommandMode)
        val stream = ByteArrayOutputStream(raster.size + feedAndCut.size)
        stream.write(raster)
        stream.write(feedAndCut)
        return stream.toByteArray()
    }

    fun bitmapToRasterEscPos(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return encodeMonoPixelsToRasterEscPos(pixels = pixels, width = w, height = h)
    }

    /**
     * Converts a 1-bit monochrome Bitmap to complete ESC/POS bytes (raster + mm footer feed + optional cut).
     */
    fun bitmapToEscPos(
        bitmap: Bitmap,
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF
    ): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return encodeMonoPixelsToEscPos(
            pixels = pixels,
            width = w,
            height = h,
            feedMm = feedMm,
            feedCommandMode = feedCommandMode
        )
    }

    /**
     * Builds a realistic 3-item sample Sale + SaleItems used by Settings preview and "Print Test Receipt".
     * Renders in ONE language only (chosen Receipt Language) — never mixes two copies or two languages.
     */
    fun buildSampleTestReceiptData(nowMillis: Long = System.currentTimeMillis()): Pair<Sale, List<SaleItem>> {
        val saleId = "TEST-RECEIPT-181789"
        val items = listOf(
            SaleItem(
                id = "test-item-1",
                saleId = saleId,
                productId = "p1",
                productNameEn = "Miniket Rice (Premium)",
                productNameBn = "মিনিকেট চাল (প্রিমিয়াম)",
                unitType = "kg",
                quantity = 2.0,
                unitPrice = 28.0,
                costPrice = 24.0,
                subtotal = 56.0,
                totalCost = 48.0,
                mrp = 32.0
            ),
            SaleItem(
                id = "test-item-2",
                saleId = saleId,
                productId = "p2",
                productNameEn = "Fortune Mustard Oil (1L)",
                productNameBn = "ফরচুন সরিষার তেল (১ লিটার)",
                unitType = "bottle",
                quantity = 1.0,
                unitPrice = 145.0,
                costPrice = 132.0,
                subtotal = 145.0,
                totalCost = 132.0,
                mrp = 155.0
            ),
            SaleItem(
                id = "test-item-3",
                saleId = saleId,
                productId = "p3",
                productNameEn = "Red Label Tea (250g)",
                productNameBn = "রেড লেবেল চা (২৫০ গ্রাম)",
                unitType = "pack",
                quantity = 1.0,
                unitPrice = 130.0,
                costPrice = 115.0,
                subtotal = 130.0,
                totalCost = 115.0,
                mrp = 130.0
            )
        )
        val sale = Sale(
            id = saleId,
            datetime = nowMillis,
            totalAmount = 331.0,
            discount = 11.0,
            finalAmount = 320.0,
            paymentMode = "UPI",
            customerId = "",
            customerName = "",
            receivedAmount = 320.0,
            dueAmount = 0.0
        )
        return sale to items
    }

    /**
     * Renders the Settings live 1-bit monochrome preview bitmap using the EXACT same thermal layout engine.
     */
    fun createTestReceiptBitmap(
        storeProfile: ReceiptStoreProfile,
        tuning: PrintTuningConfig,
        includeTearBarPreview: Boolean = true
    ): Bitmap {
        val (sampleSale, sampleItems) = buildSampleTestReceiptData()
        return createReceiptBitmap(
            sale = sampleSale,
            items = sampleItems,
            width = tuning.paperWidth,
            isBengali = tuning.isBengali,
            storeProfile = storeProfile,
            darkness = tuning.darkness,
            includeUpiQr = tuning.includeDynamicUpiQr,
            includeTearBarPreview = includeTearBarPreview,
            previewFeedMm = tuning.feedMm
        )
    }

    /**
     * Shared Bluetooth RFCOMM bitmap print pipeline used by POS receipts, Khata statements,
     * Online Order slips, and Test UPI QR prints.
     * Handles Universal blank raster feed padding, chunked streaming, post-raster settle pause,
     * trailing feed bytes, flush, and length-scaled socket drain delay cleanly.
     */
    @SuppressLint("MissingPermission")
    suspend fun streamBitmapOverBluetooth(
        device: BluetoothDevice,
        bitmap: Bitmap,
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        speedMode: String = "SLOW",
        recycleInputBitmap: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var socket: BluetoothSocket? = null
        var outputStream: OutputStream? = null
        var paddedBitmap: Bitmap? = null

        try {
            val effectiveBitmap = if (
                feedCommandMode == PaperFeedCommandMode.UNIVERSAL_RASTER_LF && feedMm > 0
            ) {
                appendUniversalBlankFeedToBitmap(bitmap, feedMm).also {
                    if (it !== bitmap) paddedBitmap = it
                }
            } else {
                bitmap
            }
            val rasterBytes = bitmapToRasterEscPos(effectiveBitmap)
            val feedAndCutBytes = buildFooterFeedAndCutEscPosBytes(
                feedMm = feedMm,
                commandMode = feedCommandMode
            )

            socket = connectBluetoothSocket(device)
            outputStream = socket.outputStream

            // 1. Stream ALL raster chunks synchronously first
            writeChunked(outputStream, rasterBytes, speedMode)

            // 2. Brief settle pause so slow mini-printer MCUs finish raster processing
            if (feedAndCutBytes.isNotEmpty()) {
                Thread.sleep(POST_RASTER_SETTLE_DELAY_MS)
                outputStream.write(feedAndCutBytes)
                outputStream.flush()
            }

            // 3. Length-scaled drain wait BEFORE closing Bluetooth socket
            val drainDelayMs = computePostFeedDelayMs(rasterBytes.size + feedAndCutBytes.size)
            Thread.sleep(drainDelayMs)

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try { outputStream?.close() } catch (_: Exception) {}
            try { socket?.close() } catch (_: Exception) {}
            try { paddedBitmap?.recycle() } catch (_: Exception) {}
            if (recycleInputBitmap) {
                try { bitmap.recycle() } catch (_: Exception) {}
            }
        }
    }

    /**
     * Connects via Bluetooth RFCOMM socket and streams ONE single-language ESC/POS receipt.
     * Uses [streamBitmapOverBluetooth] so Universal bitmap+LF feed (or legacy ESC J / ESC d)
     * works identically across Bengali, English, Credit, Cash, and UPI receipts.
     */
    @SuppressLint("MissingPermission")
    suspend fun printReceiptOverBluetooth(
        device: BluetoothDevice,
        sale: Sale,
        items: List<SaleItem>,
        width: PaperWidth = PaperWidth.WIDTH_58MM,
        isBengali: Boolean = true,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        darkness: PrintDarkness = PrintDarkness.MEDIUM,
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        speedMode: String = "SLOW",
        includeUpiQr: Boolean = true,
        customerRunningBalance: Double? = null,
        isEstimate: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Cannot print an empty bill"))
        }

        val bitmap = try {
            createReceiptBitmap(
                sale = sale,
                items = items,
                width = width,
                isBengali = isBengali,
                storeProfile = storeProfile,
                darkness = darkness,
                includeUpiQr = includeUpiQr,
                includeTearBarPreview = false,
                customerRunningBalance = customerRunningBalance,
                isEstimate = isEstimate
            )
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        streamBitmapOverBluetooth(
            device = device,
            bitmap = bitmap,
            feedMm = feedMm,
            feedCommandMode = feedCommandMode,
            speedMode = speedMode,
            recycleInputBitmap = true
        )
    }

    /**
     * Prints a realistic test receipt from Settings using the active paper width, darkness,
     * single receipt language, dynamic UPI QR, and footer feed (mm).
     */
    @SuppressLint("MissingPermission")
    suspend fun printTestReceiptOverBluetooth(
        device: BluetoothDevice,
        storeProfile: ReceiptStoreProfile,
        tuning: PrintTuningConfig
    ): Result<Unit> {
        val (sampleSale, sampleItems) = buildSampleTestReceiptData()
        return printReceiptOverBluetooth(
            device = device,
            sale = sampleSale,
            items = sampleItems,
            width = tuning.paperWidth,
            isBengali = tuning.isBengali,
            storeProfile = storeProfile,
            darkness = tuning.darkness,
            feedMm = tuning.feedMm,
            feedCommandMode = tuning.feedCommandMode,
            speedMode = tuning.speedMode,
            includeUpiQr = tuning.includeDynamicUpiQr
        )
    }

    /**
     * Renders a diagnostic "Test QR" bitmap containing the integer-dot UPI QR, "Pay ₹1.00",
     * UPI ID, and the FULL payment link printed as wrapped text so the operator can scan and verify.
     */
    fun createTestQrBitmap(
        storeProfile: ReceiptStoreProfile,
        tuning: PrintTuningConfig,
        testAmount: Double = 1.0
    ): Pair<Bitmap, String>? {
        val cleanVpa = UpiQrUrlBuilder.sanitizeValidUpiVpa(storeProfile.upiVpa)
        if (cleanVpa.isBlank()) return null

        val upiPayeeName = storeProfile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val upiUrl = UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl(
            upiVpa = cleanVpa,
            storeName = upiPayeeName,
            amount = testAmount,
            billNo = "TEST",
            customNote = "Test QR"
        ) ?: return null

        val spec = typographyFor(tuning.paperWidth)
        val pageWidth = spec.pageWidth
        val margin = spec.marginPx
        val usableWidth = spec.usableWidth
        val centerX = pageWidth / 2f
        val maxQrDots = if (tuning.paperWidth == PaperWidth.WIDTH_80MM) {
            THERMAL_QR_MAX_DOTS_80MM
        } else {
            THERMAL_QR_MAX_DOTS_58MM
        }
        val qrBitmap = QrCodeGenerator.generateBitmapForThermalWidth(
            text = upiUrl,
            maxWidthDots = maxQrDots,
            quietZone = 4
        )

        val regularTf = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val boldTf = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        fun makePaint(sizePx: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.CENTER): Paint =
            Paint().apply {
                color = Color.BLACK
                isAntiAlias = true
                textSize = sizePx
                typeface = if (bold) boldTf else regularTf
                textAlign = align
            }

        val titlePaint = makePaint(spec.itemNamePx, bold = true, align = Paint.Align.CENTER)
        val bodyBoldPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.CENTER)
        val bodyPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.CENTER)
        val urlPaint = makePaint(if (tuning.paperWidth == PaperWidth.WIDTH_80MM) 22f else 20f, bold = false, align = Paint.Align.LEFT)
        val qrBitmapPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            isDither = false
        }

        fun lineHeight(p: Paint, extra: Float = 6f): Float {
            val fm = p.fontMetrics
            return ceil((fm.descent - fm.ascent + extra).toDouble()).toFloat()
        }

        fun wrapChars(text: String, paint: Paint, maxW: Float): List<String> {
            val lines = mutableListOf<String>()
            var part = StringBuilder()
            for (ch in text) {
                val next = part.toString() + ch
                if (paint.measureText(next) <= maxW || part.isEmpty()) {
                    part.append(ch)
                } else {
                    lines.add(part.toString())
                    part = StringBuilder().append(ch)
                }
            }
            if (part.isNotEmpty()) lines.add(part.toString())
            return lines
        }

        val shopDisplay = BengaliReceiptTranslator.resolveStoreName(storeProfile, tuning.isBengali)
        val heading = if (tuning.isBengali) "ইউপিআই টেস্ট QR" else "UPI TEST QR"
        val payLine = BengaliReceiptTranslator.thermalUpiPayAmountLine(testAmount, tuning.isBengali)
        val upiLine = BengaliReceiptTranslator.thermalUpiIdLine(cleanVpa)
        val linkHeading = if (tuning.isBengali) "পেমেন্ট লিংক:" else "Payment Link:"
        val urlLines = wrapChars(upiUrl, urlPaint, usableWidth)

        var qrTopY = 0
        var titleBottomY = 0

        fun layoutTestQr(canvas: Canvas?): Float {
            var y = 8f
            fun drawCentered(text: String, paint: Paint, extra: Float = 6f) {
                val fm = paint.fontMetrics
                canvas?.drawText(text, centerX, y - fm.ascent, paint)
                y += lineHeight(paint, extra)
            }
            drawCentered(heading, titlePaint, extra = 6f)
            drawCentered(shopDisplay, bodyBoldPaint, extra = 8f)
            titleBottomY = ceil(y.toDouble()).toInt()

            qrTopY = ceil(y.toDouble()).toInt()
            y = (qrTopY + qrBitmap.height).toFloat() + 8f

            drawCentered(payLine, titlePaint, extra = 4f)
            drawCentered(upiLine, bodyPaint, extra = 10f)

            val fmLink = bodyBoldPaint.fontMetrics
            canvas?.drawText(linkHeading, centerX, y - fmLink.ascent, bodyBoldPaint)
            y += lineHeight(bodyBoldPaint, 6f)

            urlLines.forEach { line ->
                val fm = urlPaint.fontMetrics
                canvas?.drawText(line, margin, y - fm.ascent, urlPaint)
                y += lineHeight(urlPaint, 4f)
            }
            y += 12f
            return y
        }

        val exactHeight = ceil(layoutTestQr(canvas = null).toDouble()).toInt().coerceAtLeast(120)
        val rawBitmap = Bitmap.createBitmap(pageWidth, exactHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(rawBitmap)
        canvas.drawColor(Color.WHITE)
        layoutTestQr(canvas = canvas)

        val monoBitmap = applyHardThreshold(
            source = rawBitmap,
            darkness = tuning.darkness,
            noThickenRowRanges = listOf(0 until titleBottomY, qrTopY until (qrTopY + qrBitmap.height))
        )
        val monoCanvas = Canvas(monoBitmap)
        val qrLeft = ((pageWidth - qrBitmap.width) / 2).coerceAtLeast(0)
        monoCanvas.drawBitmap(qrBitmap, qrLeft.toFloat(), qrTopY.toFloat(), qrBitmapPaint)
        qrBitmap.recycle()
        if (monoBitmap !== rawBitmap) rawBitmap.recycle()
        return monoBitmap to upiUrl
    }

    /**
     * Prints a Test UPI QR and the full payment link as text on the Bluetooth thermal printer,
     * applying the 3 mm top margin, configured footer feed (mm), flush, and post-feed delay.
     */
    @SuppressLint("MissingPermission")
    suspend fun printTestQrOverBluetooth(
        device: BluetoothDevice,
        storeProfile: ReceiptStoreProfile,
        tuning: PrintTuningConfig,
        testAmount: Double = 1.0
    ): Result<String> = withContext(Dispatchers.IO) {
        val built = createTestQrBitmap(storeProfile = storeProfile, tuning = tuning, testAmount = testAmount)
            ?: return@withContext Result.failure(
                IllegalStateException("Set a valid UPI ID in Store Profile before printing a test QR")
            )
        val (bitmap, upiUrl) = built
        streamBitmapOverBluetooth(
            device = device,
            bitmap = bitmap,
            feedMm = tuning.feedMm,
            feedCommandMode = tuning.feedCommandMode,
            speedMode = tuning.speedMode,
            recycleInputBitmap = true
        ).map { upiUrl }
    }

    /**
     * Renders a crisp 1-bit Z-Report bitmap for a closed Galla cash register shift.
     */
    fun createZReportBitmap(
        closing: CashRegisterClosing,
        storeProfile: ReceiptStoreProfile,
        width: PaperWidth,
        isBengali: Boolean,
        darkness: PrintDarkness = PrintDarkness.MEDIUM
    ): Bitmap {
        val spec = typographyFor(width)
        val pageWidth = spec.pageWidth
        val margin = spec.marginPx
        val rightEdge = pageWidth - margin
        val centerX = pageWidth / 2f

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
        val boldCenterPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.CENTER)
        val leftPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.LEFT)
        val boldLeftPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.LEFT)
        val rightPaint = makePaint(spec.bodyPx, bold = false, align = Paint.Align.RIGHT)
        val boldRightPaint = makePaint(spec.bodyPx, bold = true, align = Paint.Align.RIGHT)
        val linePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
        }

        fun fmt(amt: Double) = BengaliReceiptTranslator.formatCurrency(amt, isBengali)
        fun fmtSigned(amt: Double) = BengaliReceiptTranslator.formatSignedCurrency(amt, isBengali)
        val shopName = BengaliReceiptTranslator.resolveStoreName(storeProfile, isBengali)
        val title = if (isBengali) "দৈনিক গাল্লা Z-রিপোর্ট" else "DAILY GALLA Z-REPORT"
        val timeLine = "${closing.shiftDate}  ${BengaliReceiptTranslator.formatDateTime(closing.closedAt, isBengali)}"
        val explainedReason = if (GallaRegisterCalculator.isExplainedDifference(closing)) {
            VarianceReason.fromKeyOrNull(closing.varianceReason)
        } else {
            null
        }
        val varianceLabel = when (GallaRegisterCalculator.classifyVariance(closing.variance)) {
            GallaVarianceStatus.MATCHED -> if (isBengali) "পার্থক্য (সঠিক)" else "Variance (Matched)"
            GallaVarianceStatus.EXCESS -> if (isBengali) "পার্থক্য (বেশি)" else "Variance (Excess)"
            GallaVarianceStatus.SHORTAGE -> if (isBengali) "পার্থক্য (ঘাটতি)" else "Variance (Shortage)"
        }

        val rows = buildList {
            add(Triple(if (isBengali) "ওপেনিং ব্যালেন্স" else "Opening Float", fmt(closing.openingFloat), false))
            add(Triple(if (isBengali) "(+) নগদ বিক্রি" else "(+) Cash Sales", fmt(closing.cashSalesTotal), false))
            if (closing.khataCashCollected > 0.005) {
                add(Triple(if (isBengali) "(+) খাতা নগদ আদায়" else "(+) Khata Cash In", fmt(closing.khataCashCollected), false))
            }
            if (closing.customerAdvanceCashTotal > 0.005) {
                add(Triple(if (isBengali) "(+) কাস্টমার অগ্রিম" else "(+) Customer Advance", fmt(closing.customerAdvanceCashTotal), false))
            }
            if (closing.cashAddedTotal > 0.005) {
                add(Triple(if (isBengali) "(+) ড্রয়ারে জমা" else "(+) Cash Added", fmt(closing.cashAddedTotal), false))
            }
            if (closing.supplierRefundCashTotal > 0.005) {
                add(Triple(if (isBengali) "(+) সাপ্লায়ার রিফান্ড" else "(+) Supplier Refund", fmt(closing.supplierRefundCashTotal), false))
            }
            if (closing.cashPurchasesTotal > 0.005) {
                add(Triple(if (isBengali) "(-) সাপ্লায়ার ক্যাশ" else "(-) Supplier Cash", fmt(closing.cashPurchasesTotal), false))
            }
            if (closing.cashRefundsTotal > 0.005) {
                add(Triple(if (isBengali) "(-) কাস্টমার রিফান্ড" else "(-) Customer Refunds", fmt(closing.cashRefundsTotal), false))
            }
            if (closing.udharGivenTotal > 0.005) {
                add(Triple(if (isBengali) "(-) নগদ ধার" else "(-) Udhar Given", fmt(closing.udharGivenTotal), false))
            }
            if (closing.advanceReturnedTotal > 0.005) {
                add(Triple(if (isBengali) "(-) অগ্রিম ফেরত" else "(-) Advance Returned", fmt(closing.advanceReturnedTotal), false))
            }
            if (closing.cashExpensesTotal > 0.005) {
                add(Triple(if (isBengali) "(-) নগদ খরচ" else "(-) Shop Cash Exp", fmt(closing.cashExpensesTotal), false))
            }
            if (closing.personalWithdrawalTotal > 0.005) {
                add(Triple(if (isBengali) "(-) ব্যক্তিগত তোলা" else "(-) Personal Draw", fmt(closing.personalWithdrawalTotal), false))
            }
            if (closing.bankDepositTotal > 0.005) {
                add(Triple(if (isBengali) "(-) ব্যাংকে জমা" else "(-) Bank Deposit", fmt(closing.bankDepositTotal), false))
            } else if (closing.personalWithdrawalTotal <= 0.005 && closing.cashDroppedTotal > 0.005) {
                add(Triple(if (isBengali) "(-) ড্রপ / উত্তোলন" else "(-) Drops/Drawings", fmt(closing.cashDroppedTotal), false))
            }
            if (closing.cashPayrollTotal > 0.005) {
                add(Triple(if (isBengali) "(-) বেতন/অগ্রিম" else "(-) Staff Cash", fmt(closing.cashPayrollTotal), false))
            }
            if (closing.shop2CashOutTotal > 0.005) {
                add(Triple(if (isBengali) "(-) দোকান ২ নগদ" else "(-) Shop 2 Cash", fmt(closing.shop2CashOutTotal), false))
            }
            add(Triple("DIVIDER", "", false))
            add(Triple(if (isBengali) "হিসাব অনুযায়ী নগদ" else "Expected Cash", fmt(closing.expectedCash), true))
            add(Triple(if (isBengali) "গোনা নগদ টাকা" else "Counted Cash", fmt(closing.countedCash), true))
            if (explainedReason != null) {
                add(
                    Triple(
                        if (isBengali) "সমন্বিত (${explainedReason.label(true)})" else "Explained (${explainedReason.label(false)})",
                        fmt(closing.explainedDifferenceAmount),
                        true
                    )
                )
            } else {
                add(Triple(varianceLabel, fmtSigned(closing.variance), true))
            }
            add(Triple("DIVIDER", "", false))
            add(Triple(if (isBengali) "গাল্লায় রাখা (কাল)" else "Retained Next Day", fmt(closing.retainedFloatForNextDay), false))
            if (closing.movedToReserveAmount > 0.005) {
                add(Triple(if (isBengali) "রিজার্ভে স্থানান্তর" else "Moved to Reserve", fmt(closing.movedToReserveAmount), false))
            }
            add(Triple(if (isBengali) "হ্যান্ডওভার / মালিক" else "Handed Over", fmt(closing.handedOverAmount), true))
            add(Triple(if (isBengali) "UPI বিক্রি" else "UPI Sales", fmt(closing.upiSalesTotal), false))
            add(Triple(if (isBengali) "বাকি বিক্রি" else "Credit Sales", fmt(closing.creditSalesTotal), false))
            add(
                Triple(
                    if (isBengali) "আজ মোট বাকি দেওয়া" else "Credit Given Today",
                    fmt(GallaRegisterCalculator.creditGivenTodayForClosing(closing)),
                    true
                )
            )
            if (closing.manualCreditGoodsTotal > 0.005) {
                add(Triple(if (isBengali) "মাল বাকি (নগদ নয়)" else "Goods Credit (Khata)", fmt(closing.manualCreditGoodsTotal), false))
            }
            if (closing.upiPurchasesTotal > 0.005) {
                add(Triple(if (isBengali) "সাপ্লায়ার (UPI/ব্যাংক)" else "Supplier UPI/Bank", fmt(closing.upiPurchasesTotal), false))
            }
            if (closing.upiExpensesTotal > 0.005) {
                add(Triple(if (isBengali) "খরচ (UPI/ব্যাংক)" else "Expenses UPI/Bank", fmt(closing.upiExpensesTotal), false))
            }
        }

        fun lh(p: Paint, extra: Float = 6f): Float {
            val fm = p.fontMetrics
            return ceil((fm.descent - fm.ascent + extra).toDouble()).toFloat()
        }

        var headerBottomY = 0
        fun drawZReport(canvas: Canvas?): Float {
            var y = 10f
            fun drawCenter(txt: String, p: Paint, extra: Float = 6f) {
                val fm = p.fontMetrics
                canvas?.drawText(txt, centerX, y - fm.ascent, p)
                y += lh(p, extra)
            }
            drawCenter(shopName, shopPaint, 6f)
            headerBottomY = ceil(y.toDouble()).toInt()
            drawCenter(title, boldCenterPaint, 4f)
            drawCenter(timeLine, makePaint(spec.bodyPx * 0.9f, bold = false, align = Paint.Align.CENTER), 6f)
            if (closing.closedByStaffName.isNotBlank()) {
                drawCenter(
                    "${if (isBengali) "কর্মী:" else "Staff:"} ${closing.closedByStaffName}",
                    makePaint(spec.bodyPx * 0.9f, bold = false, align = Paint.Align.CENTER),
                    6f
                )
            }
            y += 4f
            canvas?.drawLine(margin, y, rightEdge, y, linePaint)
            y += 10f

            rows.forEach { (lbl, value, isBold) ->
                if (lbl == "DIVIDER") {
                    y += 4f
                    canvas?.drawLine(margin, y, rightEdge, y, linePaint)
                    y += 10f
                } else {
                    val lp = if (isBold) boldLeftPaint else leftPaint
                    val rp = if (isBold) boldRightPaint else rightPaint
                    val fm = lp.fontMetrics
                    canvas?.drawText(lbl, margin, y - fm.ascent, lp)
                    canvas?.drawText(value, rightEdge, y - fm.ascent, rp)
                    y += lh(lp, 6f)
                }
            }
            y += 12f
            return y
        }

        val totalHeight = ceil(drawZReport(null).toDouble()).toInt().coerceAtLeast(160)
        val raw = Bitmap.createBitmap(pageWidth, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(raw)
        canvas.drawColor(Color.WHITE)
        drawZReport(canvas)
        val mono = applyHardThreshold(
            source = raw,
            darkness = darkness,
            noThickenRowRanges = listOf(0 until headerBottomY)
        )
        if (mono !== raw) raw.recycle()
        return mono
    }

    @SuppressLint("MissingPermission")
    suspend fun printZReportOverBluetooth(
        device: BluetoothDevice,
        closing: CashRegisterClosing,
        storeProfile: ReceiptStoreProfile,
        tuning: PrintTuningConfig
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val bitmap = try {
            createZReportBitmap(
                closing = closing,
                storeProfile = storeProfile,
                width = tuning.paperWidth,
                isBengali = tuning.isBengali,
                darkness = tuning.darkness
            )
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        streamBitmapOverBluetooth(
            device = device,
            bitmap = bitmap,
            feedMm = tuning.feedMm,
            feedCommandMode = tuning.feedCommandMode,
            speedMode = tuning.speedMode,
            recycleInputBitmap = true
        )
    }

    fun chunkParamsForSpeed(speedMode: String): Pair<Int, Long> = when (speedMode.uppercase(Locale.ROOT)) {
        "FAST" -> 512 to 2L
        "NORMAL" -> 256 to 8L
        else -> 128 to 15L // SLOW (Safe)
    }

    @SuppressLint("MissingPermission")
    fun connectBluetoothSocket(device: BluetoothDevice): BluetoothSocket {
        var primarySocket: BluetoothSocket? = null
        return try {
            primarySocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            primarySocket.connect()
            primarySocket
        } catch (primaryEx: Exception) {
            try {
                primarySocket?.close()
            } catch (_: Exception) {
            }
            val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
            val fallbackSocket = method.invoke(device, 1) as? BluetoothSocket
                ?: throw primaryEx
            try {
                fallbackSocket.connect()
                fallbackSocket
            } catch (fallbackEx: Exception) {
                try {
                    fallbackSocket.close()
                } catch (_: Exception) {
                }
                throw fallbackEx
            }
        }
    }

    fun writeChunked(out: OutputStream, data: ByteArray, speedMode: String) {
        val (chunkSize, delayMs) = chunkParamsForSpeed(speedMode)
        var offset = 0
        while (offset < data.size) {
            val len = kotlin.math.min(chunkSize, data.size - offset)
            out.write(data, offset, len)
            out.flush()
            offset += len
            if (delayMs > 0L && offset < data.size) {
                Thread.sleep(delayMs)
            }
        }
    }

    /**
     * Advances paper by configured footer feed millimetres using Universal raster strip + LF
     * (or legacy ESC J / ESC d), flushes, and waits before closing the Bluetooth socket.
     */
    @SuppressLint("MissingPermission")
    suspend fun sendPaperFeedOverBluetooth(
        device: BluetoothDevice,
        feedMm: Int = DEFAULT_FOOTER_FEED_MM,
        feedCommandMode: PaperFeedCommandMode = PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
        paperWidth: PaperWidth = PaperWidth.WIDTH_58MM,
        speedMode: String = "SLOW"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var socket: BluetoothSocket? = null
        var outputStream: OutputStream? = null
        try {
            val payload = buildStandalonePaperFeedPayload(
                feedMm = feedMm.coerceAtLeast(1),
                commandMode = feedCommandMode,
                paperWidth = paperWidth
            )
            socket = connectBluetoothSocket(device)
            outputStream = socket.outputStream
            writeChunked(outputStream, payload, speedMode)
            outputStream.flush()
            Thread.sleep(computePostFeedDelayMs(payload.size))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try { outputStream?.close() } catch (_: Exception) {}
            try { socket?.close() } catch (_: Exception) {}
        }
    }
}
