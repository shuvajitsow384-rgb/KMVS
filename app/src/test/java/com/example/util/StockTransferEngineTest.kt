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

    @Test
    fun formatUnitPrice_preservesAllDecimalsUpTo9AndPadsWholeNumbers() {
        assertEquals("4.1666666", StockTransferEngine.formatUnitPrice(4.1666666))
        assertEquals("3.3333333", StockTransferEngine.formatUnitPrice(3.3333333))
        assertEquals("4.125", StockTransferEngine.formatUnitPrice(4.125))
        assertEquals("5.00", StockTransferEngine.formatUnitPrice(5.0))
        assertEquals("10.00", StockTransferEngine.formatUnitPrice(10.0))
        assertEquals("0.00", StockTransferEngine.formatUnitPrice(0.0))
        assertEquals("4.1667", StockTransferEngine.formatUnitPrice(4.1666666, maxDecimals = StockTransferEngine.THERMAL_NARROW_UNIT_PRICE_DECIMALS))
        assertEquals("4.125", StockTransferEngine.formatUnitPrice(4.125, maxDecimals = StockTransferEngine.THERMAL_NARROW_UNIT_PRICE_DECIMALS))
        assertEquals("5.00", StockTransferEngine.formatUnitPrice(5.0, maxDecimals = StockTransferEngine.THERMAL_NARROW_UNIT_PRICE_DECIMALS))
    }

    @Test
    fun calculateLineTotal_roundsOnlyFinalLineTotalHalfUp() {
        assertEquals(50.00, StockTransferEngine.calculateLineTotal(12.0, 4.1666666), 0.0)
        assertEquals(29.17, StockTransferEngine.calculateLineTotal(7.0, 4.1666666), 0.0)
        assertEquals(49.50, StockTransferEngine.calculateLineTotal(12.0, 4.125), 0.0)
    }

    @Test
    fun fullPrecisionUnitCost_roundTripsRoomJsonAndFirestoreAndReceiveDraft() {
        val highPrecisionCost = 4.1666666
        val line12 = StockTransferItemLine(
            lineId = "l-12",
            productId = "p-high",
            productName = "Naveen High Precision",
            unitType = "pcs",
            sentQty = 12.0,
            receivedQty = 12.0,
            shortQty = 0.0,
            unitPrice = highPrecisionCost,
            sentTotal = StockTransferEngine.calculateLineTotal(12.0, highPrecisionCost),
            receivedTotal = 0.0,
            shortTotal = 0.0
        )
        val line4125 = StockTransferItemLine(
            lineId = "l-4125",
            productId = "p-naveen",
            productName = "Naveen 4.125",
            unitType = "pcs",
            sentQty = 12.0,
            receivedQty = 12.0,
            shortQty = 0.0,
            unitPrice = 4.125,
            sentTotal = StockTransferEngine.calculateLineTotal(12.0, 4.125),
            receivedTotal = 0.0,
            shortTotal = 0.0
        )

        // Room JSON round-trip
        val json = StockTransferEngine.itemsToJson(listOf(line12, line4125))
        val parsedFromRoom = StockTransferEngine.itemsFromJson(json)
        assertEquals(2, parsedFromRoom.size)
        assertEquals(4.1666666, parsedFromRoom[0].unitPrice, 0.0)
        assertEquals(50.00, parsedFromRoom[0].sentTotal, 0.0)
        assertEquals(4.125, parsedFromRoom[1].unitPrice, 0.0)
        assertEquals(49.50, parsedFromRoom[1].sentTotal, 0.0)

        // Firestore map round-trip
        val firestoreData = mapOf<String, Any?>(
            "id" to "tr-precision",
            "transferNumber" to "ST-PREC-1",
            "status" to StockTransferStatus.IN_TRANSIT,
            "sentTotalAmount" to 99.50,
            "items" to listOf(
                mapOf(
                    "lineId" to "l-12",
                    "productId" to "p-high",
                    "productName" to "Naveen High Precision",
                    "unitType" to "pcs",
                    "sentQty" to 12.0,
                    "receivedQty" to 12.0,
                    "shortQty" to 0.0,
                    "unitPrice" to 4.1666666,
                    "sentTotal" to 50.00
                ),
                mapOf(
                    "lineId" to "l-4125",
                    "productId" to "p-naveen",
                    "productName" to "Naveen 4.125",
                    "unitType" to "pcs",
                    "sentQty" to 12.0,
                    "receivedQty" to 12.0,
                    "shortQty" to 0.0,
                    "unitPrice" to 4.125
                )
            )
        )
        val mapped = FirestoreDocMappers.mapToStockTransfer("tr-precision", firestoreData)
        assertNotNull(mapped)
        val mappedLines = StockTransferEngine.itemsFromJson(mapped!!.itemsJson)
        assertEquals(4.1666666, mappedLines[0].unitPrice, 0.0)
        assertEquals(50.00, mappedLines[0].sentTotal, 0.0)
        assertEquals(4.125, mappedLines[1].unitPrice, 0.0)
        assertEquals(49.50, mappedLines[1].sentTotal, 0.0)

        // Receive full qty -> 50.00 + 49.50 = 99.50
        val fullReceive = StockTransferEngine.buildReceiveDraftResult(
            transfer = mapped,
            receivedQtyByLineId = mapOf("l-12" to 12.0, "l-4125" to 12.0)
        )
        assertTrue(fullReceive.isValid)
        assertEquals(50.00, fullReceive.finalizedLines[0].receivedTotal, 0.0)
        assertEquals(49.50, fullReceive.finalizedLines[1].receivedTotal, 0.0)
        assertEquals(99.50, fullReceive.receivedTotalAmount, 0.0)
        assertEquals(4.1666666, fullReceive.shortages.firstOrNull()?.unitPrice ?: 4.1666666, 0.0)

        // Receive edited qty (7 pcs of 4.1666666 = 29.17, 12 pcs of 4.125 = 49.50 -> 78.67)
        val partialReceive = StockTransferEngine.buildReceiveDraftResult(
            transfer = mapped,
            receivedQtyByLineId = mapOf("l-12" to 7.0, "l-4125" to 12.0)
        )
        assertTrue(partialReceive.isValid)
        assertEquals(29.17, partialReceive.finalizedLines[0].receivedTotal, 0.0)
        assertEquals(20.83, partialReceive.finalizedLines[0].shortTotal, 0.0)
        assertEquals(49.50, partialReceive.finalizedLines[1].receivedTotal, 0.0)
        assertEquals(78.67, partialReceive.receivedTotalAmount, 0.0)
        assertEquals(4.1666666, partialReceive.shortages.single().unitPrice, 0.0)

        // WhatsApp slip preserves full unit price
        val slip = StockTransferEngine.formatSingleTransferSlip(
            storeName = "Main Shop",
            shop2Name = "Shop 2",
            transfer = mapped.copy(
                status = StockTransferStatus.RECEIVED,
                itemsJson = StockTransferEngine.itemsToJson(fullReceive.finalizedLines),
                receivedTotalAmount = fullReceive.receivedTotalAmount
            )
        )
        assertTrue(slip.contains("₹4.1666666"))
        assertTrue(slip.contains("₹4.125"))
        assertTrue(slip.contains("₹50"))
        assertTrue(slip.contains("₹49.50"))
    }

    @Test
    fun multiUnitPacketTransfer_preservesFullCostValidatesBaseStockAndReceivesInPacketsOrPieces() {
        val biscuit = Product(
            id = "p-biscuit",
            nameEn = "Tea Biscuit",
            unitType = "piece",
            secondaryUnitType = "packet",
            secondaryUnitRatio = 6.0,
            costPrice = 4.1666666,
            sellingPrice = 6.0,
            currentStock = 36.0
        )
        val catalog = mapOf(biscuit.id to biscuit)

        // 1. Packet cost = piece cost * 6 without premature rounding (4.1666666 * 6 = 24.9999996)
        val mult = StockTransferEngine.resolveUnitMultiplier(biscuit, "packet")
        assertEquals(6.0, mult, 0.0)
        val packetCost = StockTransferEngine.resolveTransferUnitCost(biscuit, "packet")
        assertEquals(24.9999996, packetCost, 0.0)
        assertEquals(50.00, StockTransferEngine.calculateLineTotal(2.0, packetCost), 0.0)

        // 2. Stock validation checks in base pieces (7 packets = 42 pcs > 36 pcs -> blocked; 6 packets = 36 pcs -> valid)
        val overLine = StockTransferItemLine(
            lineId = "l-over",
            productId = biscuit.id,
            productName = biscuit.nameEn,
            unitType = "packet",
            baseUnitType = "piece",
            unitMultiplier = 6.0,
            sentQty = 7.0,
            baseSentQty = 42.0,
            unitPrice = packetCost,
            sentTotal = StockTransferEngine.calculateLineTotal(7.0, packetCost)
        )
        val overErr = StockTransferEngine.validateDraftLinesAgainstStock(listOf(overLine), catalog)
        assertNotNull(overErr)
        assertTrue(overErr!!.contains("42 pcs"))
        assertTrue(overErr.contains("36 pcs"))

        val sendLine = StockTransferItemLine(
            lineId = "l-pkt",
            productId = biscuit.id,
            productName = biscuit.nameEn,
            unitType = "packet",
            baseUnitType = "piece",
            unitMultiplier = 6.0,
            sentQty = 2.0,
            receivedQty = 2.0,
            baseSentQty = 12.0,
            baseReceivedQty = 12.0,
            unitPrice = packetCost,
            sentTotal = StockTransferEngine.calculateLineTotal(2.0, packetCost)
        )
        assertNull(StockTransferEngine.validateDraftLinesAgainstStock(listOf(sendLine), catalog))
        assertEquals("2 packet (12 pcs)", StockTransferEngine.formatLineQtyDisplay(2.0, sendLine))

        // 3. Batch FEFO deduct (12 pcs) + cancel restore (12 pcs) restores exact pieces
        val b1 = ProductBatch(id = "b1", productId = biscuit.id, expiryDate = "2026-12-30", quantity = 8.0)
        val b2 = ProductBatch(id = "b2", productId = biscuit.id, expiryDate = "2027-02-15", quantity = 28.0)
        val deductResult = ExpiryBatchFefoEngine.deductFromBatches(listOf(b2, b1), sendLine.effectiveBaseSentQty())
        assertEquals(0.0, deductResult.updatedBatches.first { it.id == "b1" }.quantity, 0.001)
        assertEquals(24.0, deductResult.updatedBatches.first { it.id == "b2" }.quantity, 0.001)
        val restored = StockTransferEngine.restoreToBatches(deductResult.updatedBatches, sendLine.effectiveBaseSentQty())
        val totalAfterRestore = deductResult.updatedBatches.associateBy { it.id }.toMutableMap().apply {
            restored.forEach { put(it.id, it) }
        }.values.sumOf { it.quantity }
        assertEquals(36.0, totalAfterRestore, 0.001)

        // 4. Room JSON & Firestore map round-trip + legacy transfer missing unitMultiplier compatibility
        val json = StockTransferEngine.itemsToJson(listOf(sendLine))
        val parsedRoom = StockTransferEngine.itemsFromJson(json)
        assertEquals(1, parsedRoom.size)
        assertEquals("packet", parsedRoom[0].unitType)
        assertEquals("piece", parsedRoom[0].baseUnitType)
        assertEquals(6.0, parsedRoom[0].unitMultiplier, 0.0)
        assertEquals(12.0, parsedRoom[0].effectiveBaseSentQty(), 0.0)
        assertEquals(24.9999996, parsedRoom[0].unitPrice, 0.0)

        val legacyJson = """[{"lineId":"old1","productId":"p-old","productName":"Old Soap","unitType":"pcs","sentQty":5.0,"receivedQty":5.0,"unitPrice":12.0,"sentTotal":60.0}]"""
        val legacyParsed = StockTransferEngine.itemsFromJson(legacyJson)
        assertEquals(1, legacyParsed.size)
        assertEquals(1.0, legacyParsed[0].effectiveUnitMultiplier(), 0.0)
        assertEquals("pcs", legacyParsed[0].effectiveBaseUnitType())
        assertEquals(5.0, legacyParsed[0].effectiveBaseSentQty(), 0.0)
        assertFalse(legacyParsed[0].isMultiUnitLine())

        val transfer = StockTransfer(
            id = "tr-pkt-1",
            transferNumber = "ST-PKT-01",
            status = StockTransferStatus.IN_TRANSIT,
            itemsJson = json,
            sentTotalAmount = 50.00
        )

        // 5. Receive 1 packet out of 2 -> "1 packet (6 pcs) short", shortage saved in base pieces
        val packetReceive = StockTransferEngine.buildReceiveDraftResult(
            transfer = transfer,
            receivedQtyByLineId = mapOf("l-pkt" to 1.0)
        )
        assertTrue(packetReceive.isValid)
        assertEquals(25.00, packetReceive.receivedTotalAmount, 0.0)
        assertEquals(25.00, packetReceive.shortTotalAmount, 0.0)
        assertEquals("1 packet (6 pcs) short", StockTransferEngine.formatShortQtyLabel(packetReceive.finalizedLines.single()))
        assertEquals("piece", packetReceive.shortages.single().unitType)
        assertEquals(6.0, packetReceive.shortages.single().shortQty, 0.001)
        assertEquals(4.1666666, packetReceive.shortages.single().unitPrice, 0.0000001)

        // 6. Receive 9 pieces out of 12 pieces -> receivedTotal = 37.50, shortTotal = 12.50, 3 pcs short
        val pieceReceive = StockTransferEngine.buildReceiveDraftResult(
            transfer = transfer,
            receivedQtyByLineId = mapOf("l-pkt" to 1.5),
            receivedBaseQtyByLineId = mapOf("l-pkt" to 9.0)
        )
        assertTrue(pieceReceive.isValid)
        assertEquals(37.50, pieceReceive.receivedTotalAmount, 0.0)
        assertEquals(12.50, pieceReceive.shortTotalAmount, 0.0)
        assertEquals("3 pcs short", StockTransferEngine.formatShortQtyLabel(pieceReceive.finalizedLines.single()))
        assertEquals("piece", pieceReceive.shortages.single().unitType)
        assertEquals(3.0, pieceReceive.shortages.single().shortQty, 0.001)

        // 7. WhatsApp slip shows packet + base piece breakdown & short breakdown
        val slip = StockTransferEngine.formatSingleTransferSlip(
            storeName = "Main Shop",
            shop2Name = "Home Shop",
            transfer = transfer.copy(
                status = StockTransferStatus.RECEIVED,
                itemsJson = StockTransferEngine.itemsToJson(packetReceive.finalizedLines),
                receivedTotalAmount = packetReceive.receivedTotalAmount,
                shortTotalAmount = packetReceive.shortTotalAmount
            )
        )
        assertTrue(slip.contains("2 packet (12 pcs)"))
        assertTrue(slip.contains("1 packet (6 pcs) short"))
    }
}
