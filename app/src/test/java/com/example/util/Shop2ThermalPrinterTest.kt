package com.example.util

import android.graphics.Bitmap
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.StockTransfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Shop2ThermalPrinterTest {

    private val storeProfile = ReceiptStoreProfile(
        storeName = "Kali Mata Variety Store",
        storeNameBn = "কালী মাতা ভ্যারাইটি স্টোর",
        address = "Main Road, Market",
        phone = "9876543210"
    )

    private val sampleSummary = Shop2AccountSummary(
        totalSentValue = 5000.0,
        totalReceivedCharged = 4500.0,
        totalOpeningDue = 1000.0,
        totalMoneyGiven = 500.0,
        totalPaidCash = 2000.0,
        totalPaidUpi = 1500.0,
        totalValidPayments = 3500.0,
        netBalance = 2500.0,
        inTransitCount = 1,
        inTransitValue = 500.0,
        receivedCount = 2
    )

    private fun assertPureMonochromeWithInk(bitmap: Bitmap, expectedWidth: Int) {
        assertEquals(expectedWidth, bitmap.width)
        assertTrue("Expected positive bitmap height", bitmap.height > 100)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var blackCount = 0
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        for (px in pixels) {
            assertTrue("Expected pure black or pure white pixel, found $px", px == black || px == white)
            if (px == black) blackCount++
        }
        assertTrue("Expected rendered text ink pixels in bitmap", blackCount > 200)
    }

    @Test
    fun transferSlip_renders58mmAnd80mmMonochromeWithPreviewTearBar() {
        val lines = listOf(
            StockTransferItemLine(
                lineId = "l1",
                productId = "p1",
                productName = "Miniket Rice 25kg",
                unitType = "bag",
                sentQty = 5.0,
                receivedQty = 4.0,
                shortQty = 1.0,
                unitPrice = 1100.0,
                sentTotal = 5500.0,
                receivedTotal = 4400.0,
                shortTotal = 1100.0
            )
        )
        val transfer = StockTransfer(
            id = "tr-print-1",
            transferNumber = "ST-261222-ABCD",
            status = StockTransferStatus.RECEIVED,
            itemsJson = StockTransferEngine.itemsToJson(lines),
            sentTotalAmount = 5500.0,
            receivedTotalAmount = 4400.0,
            shortTotalAmount = 1100.0,
            paidCashAmount = 2000.0,
            creditDueAmount = 2400.0,
            staffName = "Owner",
            note = "1 bag torn in transit",
            createdAt = 1_766_400_000_000L
        )
        val req = Shop2PrintRequest.TransferSlip(transfer)

        val printBmp58 = Shop2ThermalPrinter.createBitmapForRequest(
            request = req,
            summary = sampleSummary,
            shop2Name = "Branch Shop 2",
            shop2Phone = "9123456789",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = false,
            includeTearBarPreview = false
        )
        assertPureMonochromeWithInk(printBmp58, 384)

        val previewBmp58 = Shop2ThermalPrinter.createBitmapForRequest(
            request = req,
            summary = sampleSummary,
            shop2Name = "Branch Shop 2",
            shop2Phone = "9123456789",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = true,
            includeTearBarPreview = true,
            previewFeedMm = 20
        )
        assertPureMonochromeWithInk(previewBmp58, 384)
        assertTrue(previewBmp58.height > printBmp58.height)

        val printBmp80 = Shop2ThermalPrinter.createBitmapForRequest(
            request = req,
            summary = sampleSummary,
            shop2Name = "Branch Shop 2",
            shop2Phone = "",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_80MM,
            isBengali = false
        )
        assertPureMonochromeWithInk(printBmp80, 576)

        printBmp58.recycle()
        previewBmp58.recycle()
        printBmp80.recycle()

        val equalTransfer = transfer.copy(
            id = "tr-print-eq",
            transferNumber = "ST-261222-0808-CAFE",
            sentTotalAmount = 5500.0,
            receivedTotalAmount = 5500.0,
            shortTotalAmount = 0.0,
            paidCashAmount = 5500.0,
            creditDueAmount = 0.0
        )
        val eqBmp58 = Shop2ThermalPrinter.createBitmapForRequest(
            request = Shop2PrintRequest.TransferSlip(equalTransfer),
            summary = sampleSummary,
            shop2Name = "Shop 2",
            shop2Phone = "",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = false
        )
        assertPureMonochromeWithInk(eqBmp58, 384)
        eqBmp58.recycle()

        val multiUnitLine = StockTransferItemLine(
            lineId = "l-pkt",
            productId = "p-pkt",
            productName = "Tea Biscuit",
            unitType = "packet",
            baseUnitType = "piece",
            unitMultiplier = 6.0,
            sentQty = 2.0,
            receivedQty = 1.0,
            shortQty = 1.0,
            baseSentQty = 12.0,
            baseReceivedQty = 6.0,
            baseShortQty = 6.0,
            unitPrice = 24.9999996,
            sentTotal = 50.0,
            receivedTotal = 25.0,
            shortTotal = 25.0
        )
        val multiUnitTransfer = transfer.copy(
            id = "tr-pkt-print",
            itemsJson = StockTransferEngine.itemsToJson(listOf(multiUnitLine)),
            sentTotalAmount = 50.0,
            receivedTotalAmount = 25.0,
            shortTotalAmount = 25.0
        )
        val multiBmp58 = Shop2ThermalPrinter.createBitmapForRequest(
            request = Shop2PrintRequest.TransferSlip(multiUnitTransfer),
            summary = sampleSummary,
            shop2Name = "Home Shop",
            shop2Phone = "",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = false
        )
        assertPureMonochromeWithInk(multiBmp58, 384)
        multiBmp58.recycle()
    }

    @Test
    fun paymentReceiptAndChargeVouchers_renderCleanly58mm() {
        val payment = Shop2Payment(
            id = "pay-1",
            amount = 1500.0,
            paymentMode = Shop2PaymentMode.UPI,
            paymentKind = Shop2PaymentKind.DUE_SETTLEMENT,
            transferNumber = "ST-261222-ABCD",
            staffName = "Manager",
            note = "Evening collection",
            datetime = 1_766_405_000_000L
        )
        val payBmp = Shop2ThermalPrinter.createBitmapForRequest(
            request = Shop2PrintRequest.PaymentReceipt(payment),
            summary = sampleSummary,
            shop2Name = "Shop 2",
            shop2Phone = "",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = true
        )
        assertPureMonochromeWithInk(payBmp, 384)
        payBmp.recycle()

        val openingCharge = Shop2Charge(
            id = "chg-open-1",
            entryKind = Shop2ChargeKind.OPENING_DUE,
            sourcePocket = Shop2ChargeSource.NONE,
            amount = 1000.0,
            staffName = "Owner",
            note = "Previous khata balance",
            datetime = 1_766_300_000_000L
        )
        val openBmp = Shop2ThermalPrinter.createBitmapForRequest(
            request = Shop2PrintRequest.ChargeVoucher(openingCharge),
            summary = sampleSummary,
            shop2Name = "Shop 2",
            shop2Phone = "",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = false
        )
        assertPureMonochromeWithInk(openBmp, 384)
        openBmp.recycle()

        val cashGiven = Shop2Charge(
            id = "chg-cash-1",
            entryKind = Shop2ChargeKind.CASH_GIVEN,
            sourcePocket = Shop2ChargeSource.DRAWER,
            amount = 500.0,
            staffName = "Owner",
            note = "Petty cash",
            datetime = 1_766_410_000_000L
        )
        val cashBmp = Shop2ThermalPrinter.createBitmapForRequest(
            request = Shop2PrintRequest.ChargeVoucher(cashGiven),
            summary = sampleSummary,
            shop2Name = "Shop 2",
            shop2Phone = "9000011111",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = true
        )
        assertPureMonochromeWithInk(cashBmp, 384)
        cashBmp.recycle()
    }

    @Test
    fun accountStatement_rendersEmptyAndLargeFilteredLedgersCleanly() {
        val emptyStmt = Shop2ThermalPrinter.createBitmapForRequest(
            request = Shop2PrintRequest.AccountStatement(
                periodLabel = "Today",
                searchQuery = "",
                filteredEntries = emptyList()
            ),
            summary = Shop2AccountSummary(),
            shop2Name = "Shop 2",
            shop2Phone = "",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = false
        )
        assertPureMonochromeWithInk(emptyStmt, 384)
        emptyStmt.recycle()

        val entries = (1..45).map { idx ->
            Shop2HistoryEntry(
                id = "h-$idx",
                type = if (idx % 2 == 0) Shop2HistoryEntryType.PAYMENT_IN else Shop2HistoryEntryType.TRANSFER_RECEIVED,
                timestampMs = 1_766_400_000_000L + idx * 60_000L,
                title = if (idx % 2 == 0) "Payment from Shop 2" else "Stock Received • ST-$idx",
                subtitle = "CASH • Staff",
                note = "Entry #$idx",
                signedDueDelta = if (idx % 2 == 0) -300.0 else 500.0,
                cashEffectLabel = if (idx % 2 == 0) "+Galla Drawer" else "Inventory -> Shop 2",
                statusBadge = if (idx % 2 == 0) "CASH" else "RECEIVED",
                runningBalanceAfter = 200.0 * idx
            )
        }
        val bigStmt = Shop2ThermalPrinter.createBitmapForRequest(
            request = Shop2PrintRequest.AccountStatement(
                periodLabel = "All Time",
                searchQuery = "ST-",
                filteredEntries = entries
            ),
            summary = sampleSummary,
            shop2Name = "Shop 2",
            shop2Phone = "9876543210",
            storeProfile = storeProfile,
            width = ThermalPrintingService.PaperWidth.WIDTH_58MM,
            isBengali = true
        )
        assertPureMonochromeWithInk(bigStmt, 384)
        bigStmt.recycle()
    }
}
