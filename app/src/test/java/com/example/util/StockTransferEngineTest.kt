package com.example.util

import com.example.data.firestore.FirestoreDocMappers
import com.example.data.model.CashDrawerMovement
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StockTransferEngineTest {

    @Test
    fun validateDraftLines_blocksAboveStockAndInvalidUnits() {
        val sugar = Product(
            id = "p-sugar",
            nameEn = "Sugar Loose",
            unitType = "kg",
            costPrice = 42.0,
            sellingPrice = 48.0,
            currentStock = 10.0
        )
        val soap = Product(
            id = "p-soap",
            nameEn = "Bath Soap",
            unitType = "pcs",
            costPrice = 28.0,
            sellingPrice = 35.0,
            currentStock = 5.0
        )
        val catalog = mapOf(sugar.id to sugar, soap.id to soap)

        // Valid decimal for kg + integer for pcs
        val validErr = StockTransferEngine.validateDraftLinesAgainstStock(
            listOf(
                StockTransferItemLine(
                    lineId = "l1",
                    productId = sugar.id,
                    productName = sugar.nameEn,
                    unitType = "kg",
                    sentQty = 2.5,
                    unitPrice = 42.0,
                    sentTotal = 105.0
                ),
                StockTransferItemLine(
                    lineId = "l2",
                    productId = soap.id,
                    productName = soap.nameEn,
                    unitType = "pcs",
                    sentQty = 5.0,
                    unitPrice = 28.0,
                    sentTotal = 140.0
                )
            ),
            catalog
        )
        assertNull(validErr)

        // Decimal blocked for pcs
        val decimalPcsErr = StockTransferEngine.validateDraftLinesAgainstStock(
            listOf(
                StockTransferItemLine(
                    lineId = "l1",
                    productId = soap.id,
                    productName = soap.nameEn,
                    unitType = "pcs",
                    sentQty = 1.5,
                    unitPrice = 28.0,
                    sentTotal = 42.0
                )
            ),
            catalog
        )
        assertNotNull(decimalPcsErr)

        // Over available stock across combined lines blocked
        val overStockErr = StockTransferEngine.validateDraftLinesAgainstStock(
            listOf(
                StockTransferItemLine(
                    lineId = "l1",
                    productId = soap.id,
                    productName = soap.nameEn,
                    unitType = "pcs",
                    sentQty = 3.0,
                    unitPrice = 28.0,
                    sentTotal = 84.0
                ),
                StockTransferItemLine(
                    lineId = "l2",
                    productId = soap.id,
                    productName = soap.nameEn,
                    unitType = "pcs",
                    sentQty = 3.0,
                    unitPrice = 28.0,
                    sentTotal = 84.0
                )
            ),
            catalog
        )
        assertNotNull(overStockErr)
    }

    @Test
    fun buildReceiveDraftResult_chargesOnlyReceivedAndFlagsShortage() {
        val lines = listOf(
            StockTransferItemLine(
                lineId = "l1",
                productId = "p1",
                productName = "Mustard Oil 1L",
                unitType = "pcs",
                sentQty = 10.0,
                receivedQty = 10.0,
                unitPrice = 135.0,
                sentTotal = 1350.0
            ),
            StockTransferItemLine(
                lineId = "l2",
                productId = "p2",
                productName = "Basmati Rice",
                unitType = "kg",
                sentQty = 20.0,
                receivedQty = 20.0,
                unitPrice = 70.0,
                sentTotal = 1400.0
            )
        )
        val transfer = StockTransfer(
            id = "tr-1",
            transferNumber = "ST-TEST-01",
            status = StockTransferStatus.IN_TRANSIT,
            itemsJson = StockTransferEngine.itemsToJson(lines),
            sentTotalAmount = 2750.0
        )

        // Exceeding sentQty is rejected
        val invalidDraft = StockTransferEngine.buildReceiveDraftResult(
            transfer = transfer,
            receivedQtyByLineId = mapOf("l1" to 11.0, "l2" to 20.0),
            nowMs = 1000L
        )
        assertFalse(invalidDraft.isValid)

        // Receiving 8 out of 10 pcs and 19.5 out of 20 kg
        val validDraft = StockTransferEngine.buildReceiveDraftResult(
            transfer = transfer,
            receivedQtyByLineId = mapOf("l1" to 8.0, "l2" to 19.5),
            nowMs = 1000L
        )
        assertTrue(validDraft.isValid)
        // 8 * 135 = 1080; 19.5 * 70 = 1365 => 2445
        assertEquals(2445.0, validDraft.receivedTotalAmount, 0.001)
        // Shortages: 2 * 135 = 270; 0.5 * 70 = 35 => 305
        assertEquals(305.0, validDraft.shortTotalAmount, 0.001)
        assertEquals(2, validDraft.shortages.size)
        assertTrue(validDraft.shortages.all { it.resolutionStatus == Shop2ShortageResolution.PENDING })
    }

    @Test
    fun computeAdvanceFirstSettlement_usesAdvanceBeforeCashUpiOrCredit() {
        // Case 1: Advance fully covers bill -> zero new payment or credit
        val fullAdv = StockTransferEngine.computeAdvanceFirstSettlement(
            billTotal = 1200.0,
            advanceAvailable = 1500.0,
            option = Shop2ReceivePaymentOption.CASH
        )
        assertTrue(fullAdv.isValid)
        assertEquals(1200.0, fullAdv.advanceApplied, 0.001)
        assertEquals(0.0, fullAdv.cashPaid, 0.001)
        assertEquals(0.0, fullAdv.upiPaid, 0.001)
        assertEquals(0.0, fullAdv.creditDue, 0.001)
        assertEquals(Shop2ReceivePaymentOption.ADVANCE_ONLY.key, fullAdv.paymentChoiceKey)

        // Case 2: Advance partially covers bill, rest split as Part UPI + Credit
        val partialAdv = StockTransferEngine.computeAdvanceFirstSettlement(
            billTotal = 2000.0,
            advanceAvailable = 600.0,
            option = Shop2ReceivePaymentOption.PART_UPI,
            partPayAmountInput = 900.0
        )
        assertTrue(partialAdv.isValid)
        assertEquals(600.0, partialAdv.advanceApplied, 0.001)
        assertEquals(1400.0, partialAdv.remainingPayable, 0.001)
        assertEquals(0.0, partialAdv.cashPaid, 0.001)
        assertEquals(900.0, partialAdv.upiPaid, 0.001)
        assertEquals(500.0, partialAdv.creditDue, 0.001)

        // Case 3: Part payment above remaining payable is blocked
        val invalidOver = StockTransferEngine.computeAdvanceFirstSettlement(
            billTotal = 2000.0,
            advanceAvailable = 600.0,
            option = Shop2ReceivePaymentOption.PART_CASH,
            partPayAmountInput = 1500.0
        )
        assertFalse(invalidOver.isValid)
    }

    @Test
    fun computeShop2AccountSummary_tracksDueVsAdvanceAndIgnoresCancelledAndReversed() {
        val transfers = listOf(
            StockTransfer(id = "t1", status = StockTransferStatus.RECEIVED, sentTotalAmount = 2000.0, receivedTotalAmount = 1800.0),
            StockTransfer(id = "t2", status = StockTransferStatus.IN_TRANSIT, sentTotalAmount = 500.0, receivedTotalAmount = 0.0),
            StockTransfer(id = "t3", status = StockTransferStatus.CANCELLED, sentTotalAmount = 900.0, receivedTotalAmount = 0.0)
        )
        val payments = listOf(
            Shop2Payment(id = "p1", amount = 2500.0, paymentMode = Shop2PaymentMode.UPI, isReversed = false),
            Shop2Payment(id = "p2", amount = 1000.0, paymentMode = Shop2PaymentMode.CASH, isReversed = true)
        )
        val shortages = listOf(
            Shop2ShortageItem(id = "s1", shortQty = 2.0, lossAmount = 200.0, resolutionStatus = Shop2ShortageResolution.PENDING),
            Shop2ShortageItem(id = "s2", shortQty = 1.0, lossAmount = 50.0, resolutionStatus = Shop2ShortageResolution.WRITTEN_OFF)
        )

        val summary = StockTransferEngine.computeShop2AccountSummary(transfers, payments, shortages)
        assertEquals(1800.0, summary.totalReceivedCharged, 0.001)
        assertEquals(2500.0, summary.totalValidPayments, 0.001)
        assertEquals(0.0, summary.dueAmount, 0.001)
        assertEquals(700.0, summary.advanceLeft, 0.001)
        assertEquals(1, summary.inTransitCount)
        assertEquals(1, summary.pendingShortagesCount)
    }

    @Test
    fun gallaRegisterCalculator_includesShop2CashMovementOnceWithoutCountingAsSales() {
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 20, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)

        val shop2CashMovement = CashDrawerMovement(
            id = StockTransferEngine.gallaMovementIdForPayment("s2pay-1"),
            datetime = dayStart + 30_000L,
            type = GallaRegisterCalculator.MOVEMENT_SHOP2_CASH_IN,
            amount = 750.0,
            note = "Shop 2 Cash Payment",
            pocket = CashPocket.DRAWER.key
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = emptyList(),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = listOf(shop2CashMovement),
            closings = emptyList(),
            nowMillis = nowMs
        )

        assertEquals(0.0, summary.cashSalesTotal, 0.001)
        assertEquals(750.0, summary.cashAddedTotal, 0.001)
        assertEquals(750.0, summary.expectedCash, 0.001)
    }

    @Test
    fun restoreToBatches_addsReturnedQtyToEarliestActiveBatch() {
        val b1 = ProductBatch(id = "b1", productId = "p1", expiryDate = "2026-12-25", quantity = 3.0)
        val b2 = ProductBatch(id = "b2", productId = "p1", expiryDate = "2027-01-15", quantity = 10.0)
        val restored = StockTransferEngine.restoreToBatches(listOf(b2, b1), 4.0)
        assertEquals(1, restored.size)
        assertEquals("b1", restored.first().id)
        assertEquals(7.0, restored.first().quantity, 0.001)
    }

    @Test
    fun firestoreMapper_parsesEmbeddedItemsListIntoJsonAndWhatsAppStatementFormats() {
        val rawMap = mapOf<String, Any?>(
            "id" to "tr-map-1",
            "transferNumber" to "ST-261221-ABCD",
            "status" to StockTransferStatus.RECEIVED,
            "sentTotalAmount" to 500.0,
            "receivedTotalAmount" to 400.0,
            "shortTotalAmount" to 100.0,
            "items" to listOf(
                mapOf(
                    "lineId" to "l1",
                    "productId" to "p1",
                    "productName" to "Sugar 1kg",
                    "unitType" to "kg",
                    "sentQty" to 10.0,
                    "receivedQty" to 8.0,
                    "shortQty" to 2.0,
                    "unitPrice" to 50.0,
                    "sentTotal" to 500.0,
                    "receivedTotal" to 400.0,
                    "shortTotal" to 100.0
                )
            ),
            "createdAt" to 1700000000000L,
            "updatedAt" to 1700000001000L
        )
        val parsed = FirestoreDocMappers.mapToStockTransfer("tr-map-1", rawMap)
        assertNotNull(parsed)
        val lines = StockTransferEngine.itemsFromJson(parsed!!.itemsJson)
        assertEquals(1, lines.size)
        assertEquals("Sugar 1kg", lines.first().productName)
        assertEquals(8.0, lines.first().receivedQty, 0.001)

        val summary = StockTransferEngine.computeShop2AccountSummary(listOf(parsed), emptyList(), emptyList())
        val statement = StockTransferEngine.formatWhatsAppStatement(
            storeName = "Kali Mata Variety Store",
            summary = summary,
            transfers = listOf(parsed),
            payments = emptyList(),
            shortages = emptyList(),
            isBn = false
        )
        assertTrue(statement.contains("Net Due from Shop 2: ₹400"))
        assertTrue(statement.contains("ST-261221-ABCD"))
    }

    @Test
    fun computeShop2AccountSummary_andTimeline_includeOpeningDueCashGivenAndRunningBalances() {
        val tBase = 1_700_000_000_000L
        val charges = listOf(
            Shop2Charge(
                id = "c-open",
                entryKind = Shop2ChargeKind.OPENING_DUE,
                sourcePocket = Shop2ChargeSource.NONE,
                amount = 5000.0,
                datetime = tBase,
                note = "Old ledger"
            ),
            Shop2Charge(
                id = "c-cash",
                entryKind = Shop2ChargeKind.CASH_GIVEN,
                sourcePocket = Shop2ChargeSource.DRAWER,
                amount = 1000.0,
                datetime = tBase + 20_000L,
                note = "Change cash"
            ),
            Shop2Charge(
                id = "c-rev",
                entryKind = Shop2ChargeKind.CASH_GIVEN,
                sourcePocket = Shop2ChargeSource.BANK,
                amount = 999.0,
                datetime = tBase + 25_000L,
                isReversed = true,
                reverseReason = "Mistake"
            )
        )
        val transfers = listOf(
            StockTransfer(
                id = "t-rec",
                transferNumber = "ST-101",
                status = StockTransferStatus.RECEIVED,
                sentTotalAmount = 2000.0,
                receivedTotalAmount = 2000.0,
                createdAt = tBase + 10_000L,
                receivedAt = tBase + 10_000L
            ),
            StockTransfer(
                id = "t-cancel",
                transferNumber = "ST-102",
                status = StockTransferStatus.CANCELLED,
                sentTotalAmount = 600.0,
                createdAt = tBase + 15_000L,
                cancelledAt = tBase + 15_000L,
                updatedAt = tBase + 15_000L
            )
        )
        val payments = listOf(
            Shop2Payment(
                id = "p-1",
                amount = 3500.0,
                paymentMode = Shop2PaymentMode.CASH,
                paymentKind = Shop2PaymentKind.DUE_SETTLEMENT,
                datetime = tBase + 30_000L
            )
        )

        val summary = StockTransferEngine.computeShop2AccountSummary(transfers, payments, emptyList(), charges)
        assertEquals(5000.0, summary.totalOpeningDue, 0.001)
        assertEquals(1000.0, summary.totalMoneyGiven, 0.001)
        assertEquals(2000.0, summary.totalReceivedCharged, 0.001)
        assertEquals(3500.0, summary.totalValidPayments, 0.001)
        // 5000 + 2000 + 1000 - 3500 = 4500
        assertEquals(4500.0, summary.dueAmount, 0.001)

        val timeline = StockTransferEngine.buildShop2HistoryTimeline(
            transfers = transfers,
            payments = payments,
            shortages = emptyList(),
            charges = charges,
            shop2Name = "Branch Two",
            isBn = false
        )
        // Descending order: payment (30s) -> reversed charge (25s) -> cash given (20s) -> cancelled (15s) -> received (10s) -> opening (0s)
        assertEquals(6, timeline.size)
        assertEquals(4500.0, timeline[0].runningBalanceAfter!!, 0.001)
        assertNull(timeline[1].runningBalanceAfter) // reversed charge doesn't affect running balance
        assertEquals(8000.0, timeline[2].runningBalanceAfter!!, 0.001)
        assertNull(timeline[3].runningBalanceAfter) // cancelled transfer doesn't affect running balance
        assertEquals(7000.0, timeline[4].runningBalanceAfter!!, 0.001)
        assertEquals(5000.0, timeline[5].runningBalanceAfter!!, 0.001)
    }

    @Test
    fun gallaRegisterCalculator_deductsShop2CashOutFromExpectedCashOnly() {
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 21, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)

        val cashIn = CashDrawerMovement(
            id = "mv-in",
            datetime = dayStart + 10_000L,
            type = GallaRegisterCalculator.MOVEMENT_FLOAT_IN,
            amount = 2000.0,
            pocket = CashPocket.DRAWER.key
        )
        val shop2Out = CashDrawerMovement(
            id = StockTransferEngine.gallaMovementIdForCharge("chg-1"),
            datetime = dayStart + 20_000L,
            type = GallaRegisterCalculator.MOVEMENT_SHOP2_CASH_OUT,
            amount = 650.0,
            note = "Given to Branch 2",
            pocket = CashPocket.DRAWER.key
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = emptyList(),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = listOf(cashIn, shop2Out),
            closings = emptyList(),
            nowMillis = nowMs
        )

        assertEquals(0.0, summary.cashExpensesTotal, 0.001)
        assertEquals(650.0, summary.shop2CashOutTotal, 0.001)
        assertEquals(650.0, summary.totalCashOut, 0.001)
        assertEquals(1350.0, summary.expectedCash, 0.001)
    }

    @Test
    fun dateRangePhoneNormalizationSingleSlipAndChargeMapper_workCorrectly() {
        assertEquals("919876543210", StockTransferEngine.normalizeWhatsAppPhone("98765 43210"))
        assertEquals("919876543210", StockTransferEngine.normalizeWhatsAppPhone("09876543210"))
        assertEquals("", StockTransferEngine.normalizeWhatsAppPhone("12345"))

        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 22, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertTrue(StockTransferEngine.matchesDateRange(nowMs, Shop2DateFilter.TODAY, nowMs = nowMs))
        assertFalse(StockTransferEngine.matchesDateRange(nowMs - 2L * 86_400_000L, Shop2DateFilter.TODAY, nowMs = nowMs))
        assertTrue(StockTransferEngine.matchesDateRange(nowMs - 5L * 86_400_000L, Shop2DateFilter.LAST_7_DAYS, nowMs = nowMs))

        val transfer = StockTransfer(
            id = "tr-slip",
            transferNumber = "ST-SLIP-1",
            status = StockTransferStatus.RECEIVED,
            itemsJson = StockTransferEngine.itemsToJson(
                listOf(
                    StockTransferItemLine(
                        lineId = "l1",
                        productId = "p1",
                        productName = "Badam Tea",
                        unitType = "piece",
                        sentQty = 5.0,
                        receivedQty = 4.0,
                        shortQty = 1.0,
                        unitPrice = 10.0,
                        sentTotal = 50.0,
                        receivedTotal = 40.0,
                        shortTotal = 10.0
                    )
                )
            ),
            sentTotalAmount = 50.0,
            receivedTotalAmount = 40.0,
            shortTotalAmount = 10.0,
            paidCashAmount = 40.0
        )
        val slip = StockTransferEngine.formatSingleTransferSlip(
            storeName = "Kali Mata Store",
            shop2Name = "Branch Cafe",
            transfer = transfer
        )
        assertTrue(slip.contains("Kali Mata Store → Branch Cafe"))
        assertTrue(slip.contains("ST-SLIP-1"))
        assertTrue(slip.contains("Badam Tea"))
        assertTrue(slip.contains("Received Bill: ₹40"))

        val chargeMap = mapOf<String, Any?>(
            "id" to "chg-map-1",
            "entryKind" to Shop2ChargeKind.OPENING_DUE,
            "sourcePocket" to Shop2ChargeSource.NONE,
            "amount" to 1250.0,
            "datetime" to 1700000000000L,
            "note" to "Old khata",
            "isReversed" to false,
            "updatedAt" to 1700000001000L
        )
        val mapped = FirestoreDocMappers.mapToShop2Charge("chg-map-1", chargeMap)
        assertNotNull(mapped)
        assertEquals(1250.0, mapped!!.amount, 0.001)
        assertEquals(Shop2ChargeKind.OPENING_DUE, mapped.entryKind)
    }
}
