package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Purchase
import com.example.data.model.Sale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CashPocketEngineTest {

    @Test
    fun case1_supplierPaymentSplitAcrossDrawerAndReserve_neverLetsDrawerGoNegative() {
        // Opening 1170 + cash sales 3174 = 4344 available in Drawer; Reserve has 5000; supplier payment = 7380
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 17, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)

        val openingClosing = CashRegisterClosing(
            id = "close-dec16",
            shiftDate = "2026-12-16",
            closedAt = dayStart - 3_600_000L,
            countedCash = 11190.0,
            expectedCash = 1170.0,
            variance = 10020.0,
            retainedFloatForNextDay = 1170.0
        )

        val prePaySummary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s-cash-1", datetime = dayStart + 10_000L, finalAmount = 3174.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = listOf(openingClosing),
            nowMillis = nowMs
        )
        assertEquals(4344.0, prePaySummary.expectedCash, 0.001)

        val plan = CashPocketEngine.planSupplierCashPayment(
            requestedCash = 7380.0,
            drawerAvailable = prePaySummary.expectedCash,
            reserveAvailable = 5000.0,
            preferredSource = SupplierCashSource.DRAWER
        )
        assertEquals(4344.0, plan.drawerPart, 0.001)
        assertEquals(3036.0, plan.reservePart, 0.001)
        assertEquals(0.0, plan.ownerAddedPart, 0.001)
        assertTrue(plan.needsReserveConfirm)
        assertFalse(plan.needsOwnerAddedOption)
        assertEquals(0.0, plan.endDrawer, 0.001)
        assertEquals(1964.0, plan.endReserve, 0.001)

        val ledgerEntries = CashPocketEngine.buildSupplierCashLedgerEntries(
            paymentKey = "sup_pay_case1",
            isPurchaseBill = false,
            plan = plan,
            supplierName = "Metro Wholesale",
            shiftId = GallaRegisterCalculator.resolveActiveShiftId(listOf(openingClosing)),
            createdAtMs = nowMs,
            createdByName = "Owner",
            sourceRef = "sup_pay_case1",
            includeOwnerAddedCash = false
        )
        assertEquals(2, ledgerEntries.size)

        // When CashLedgerEntries exist, GallaRegisterCalculator uses the Drawer leg (4344) instead of -7380,
        // so expectedCash lands at 0.00 rather than -3036.00
        val purchase = Purchase(
            id = "sup_pay_case1",
            datetime = nowMs,
            supplierId = "sup-1",
            supplierName = "Metro Wholesale",
            totalAmount = 7380.0,
            amountPaid = 7380.0,
            paidVia = "CASH",
            paymentMode = "CASH"
        )
        val postPaySummary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s-cash-1", datetime = dayStart + 10_000L, finalAmount = 3174.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = emptyList(),
            purchases = listOf(purchase),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = listOf(openingClosing),
            cashLedgerEntries = ledgerEntries,
            nowMillis = nowMs + 1000L
        )
        assertEquals(0.0, postPaySummary.expectedCash, 0.001)
        assertEquals(4344.0, postPaySummary.cashPurchasesTotal, 0.001)
        assertFalse(postPaySummary.isExpectedCashNegative)
    }

    @Test
    fun case1b_supplierPaymentExceedingDrawerPlusReserve_offersOwnerAddedCashAndKeepsDrawerNonNegative() {
        val plan = CashPocketEngine.planSupplierCashPayment(
            requestedCash = 8000.0,
            drawerAvailable = 1500.0,
            reserveAvailable = 4000.0,
            preferredSource = SupplierCashSource.DRAWER
        )
        assertEquals(1500.0, plan.drawerPart, 0.001)
        assertEquals(4000.0, plan.reservePart, 0.001)
        assertEquals(2500.0, plan.ownerAddedPart, 0.001)
        assertTrue(plan.needsReserveConfirm)
        assertTrue(plan.needsOwnerAddedOption)
        assertEquals(0.0, plan.endDrawer, 0.001)
        assertEquals(0.0, plan.endReserve, 0.001)

        val entries = CashPocketEngine.buildSupplierCashLedgerEntries(
            paymentKey = "pay_owner_1",
            isPurchaseBill = false,
            plan = plan,
            supplierName = "Bengal Distributors",
            shiftId = "shift_1",
            createdAtMs = 1_000_000L,
            createdByName = "Owner",
            sourceRef = "pay_owner_1",
            includeOwnerAddedCash = true
        )
        // Drawer out (1500) + Reserve out (4000) + Owner IN (2500) + Drawer out (2500)
        assertEquals(4, entries.size)
        val drawerNet = entries.filter { it.pocket == CashPocket.DRAWER.key }
            .sumOf { if (it.direction == LedgerDirection.IN.key) it.amount else -it.amount }
        assertEquals(-1500.0, drawerNet, 0.001)

        val (reserveDelta, bankDelta) = CashPocketEngine.computeBalanceDeltas(entries)
        assertEquals(-4000.0, reserveDelta, 0.001)
        assertEquals(0.0, bankDelta, 0.001)
    }

    @Test
    fun case2_movementPocketRouting_updatesDrawerReserveAndBankConsistently() {
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 17, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)

        // Bank withdrawal to DRAWER adds to Drawer and subtracts from BANK,
        // while Cash Added to RESERVE only increases Reserve (not Drawer)
        val mvBankToDrawer = CashDrawerMovement(
            id = "mv-1",
            datetime = dayStart + 10_000L,
            type = GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL,
            amount = 500.0,
            pocket = "BANK",
            targetPocket = "DRAWER"
        )
        val mvCashAddedToReserve = CashDrawerMovement(
            id = "mv-2",
            datetime = dayStart + 20_000L,
            type = GallaRegisterCalculator.MOVEMENT_CASH_ADDED,
            amount = 1000.0,
            pocket = "RESERVE",
            targetPocket = "RESERVE"
        )
        val mvReserveToBank = CashDrawerMovement(
            id = "mv-3",
            datetime = dayStart + 30_000L,
            type = GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT,
            amount = 300.0,
            pocket = "RESERVE",
            targetPocket = "BANK"
        )

        val ledger = listOf(
            CashLedgerEntry(
                id = CashLedgerIds.movementLeg("mv-1", "bank_out"),
                pocket = "BANK",
                direction = "OUT",
                amount = 500.0,
                type = "BANK_WITHDRAWAL",
                shiftId = "shift_initial",
                createdAt = dayStart + 10_000L
            ),
            CashLedgerEntry(
                id = CashLedgerIds.movementLeg("mv-1", "target_in"),
                pocket = "DRAWER",
                direction = "IN",
                amount = 500.0,
                type = "BANK_WITHDRAWAL",
                shiftId = "shift_initial",
                createdAt = dayStart + 10_000L
            ),
            CashLedgerEntry(
                id = CashLedgerIds.movementLeg("mv-2", "cash_in"),
                pocket = "RESERVE",
                direction = "IN",
                amount = 1000.0,
                type = "CASH_ADDED",
                shiftId = "shift_initial",
                createdAt = dayStart + 20_000L
            ),
            CashLedgerEntry(
                id = CashLedgerIds.movementLeg("mv-3", "source_out"),
                pocket = "RESERVE",
                direction = "OUT",
                amount = 300.0,
                type = "BANK_DEPOSIT",
                shiftId = "shift_initial",
                createdAt = dayStart + 30_000L
            ),
            CashLedgerEntry(
                id = CashLedgerIds.movementLeg("mv-3", "bank_in"),
                pocket = "BANK",
                direction = "IN",
                amount = 300.0,
                type = "BANK_DEPOSIT",
                shiftId = "shift_initial",
                createdAt = dayStart + 30_000L
            )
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
            movements = listOf(mvBankToDrawer, mvCashAddedToReserve, mvReserveToBank),
            closings = emptyList(),
            cashLedgerEntries = ledger,
            nowMillis = nowMs
        )

        // Only mvBankToDrawer hits Drawer (+500); Reserve-only cash added & reserve-to-bank stay out of Drawer
        assertEquals(500.0, summary.cashAddedTotal, 0.001)
        assertEquals(0.0, summary.bankDepositTotal, 0.001)
        assertEquals(500.0, summary.expectedCash, 0.001)

        val (reserveDelta, bankDelta) = CashPocketEngine.computeBalanceDeltas(ledger)
        assertEquals(700.0, reserveDelta, 0.001) // +1000 - 300
        assertEquals(-200.0, bankDelta, 0.001)   // -500 + 300

        // Deterministic shift ID stays identical across devices
        assertEquals(
            "shift_1765800000000_close-dec16",
            GallaRegisterCalculator.resolveActiveShiftId(
                listOf(CashRegisterClosing(id = "close-dec16", closedAt = 1765800000000L))
            )
        )
    }

    @Test
    fun case3_closingValidation_enforcesThreeWaySplitAndVarianceReason() {
        // Sum != Counted -> blocked
        val unbalanced = CashPocketEngine.validateClosingAllocation(
            countedCash = 5000.0,
            expectedCash = 5000.0,
            keepInDrawer = 1000.0,
            moveToReserve = 2000.0,
            handToOwner = 1500.0,
            varianceReason = ""
        )
        assertFalse(unbalanced.isBalanced)
        assertEquals(500.0, unbalanced.remainingUnallocated, 0.001)
        assertFalse(unbalanced.canClose)

        // Sum == Counted, but Counted differs from Should Be (> ₹0.50) without reason -> blocked
        val missingReason = CashPocketEngine.validateClosingAllocation(
            countedCash = 5200.0,
            expectedCash = 5000.0,
            keepInDrawer = 1200.0,
            moveToReserve = 2500.0,
            handToOwner = 1500.0,
            varianceReason = ""
        )
        assertTrue(missingReason.isBalanced)
        assertEquals(0.0, missingReason.remainingUnallocated, 0.001)
        assertTrue(missingReason.requiresVarianceReason)
        assertFalse(missingReason.isVarianceReasonProvided)
        assertFalse(missingReason.canClose)

        // Sum == Counted and reason provided -> allowed
        val valid = CashPocketEngine.validateClosingAllocation(
            countedCash = 5200.0,
            expectedCash = 5000.0,
            keepInDrawer = 1200.0,
            moveToReserve = 2500.0,
            handToOwner = 1500.0,
            varianceReason = VarianceReason.OWNER_ADDED_CASH.key
        )
        assertTrue(valid.isBalanced)
        assertTrue(valid.isVarianceReasonProvided)
        assertTrue(valid.canClose)
    }

    @Test
    fun case4_deterministicLedgerIds_preventDoubleTapDuplicates() {
        val id1 = CashLedgerIds.supplierPaymentLeg("pay-123", "drawer")
        val id2 = CashLedgerIds.supplierPaymentLeg("pay-123", "drawer")
        val closingOut1 = CashLedgerIds.closingToReserveOut("close 2026-12-17")
        val closingOut2 = CashLedgerIds.closingToReserveOut("close 2026-12-17")
        assertEquals(id1, id2)
        assertEquals(closingOut1, closingOut2)
        assertEquals("opening_bank", CashLedgerIds.openingBalance(CashPocket.BANK))
        assertEquals("opening_reserve", CashLedgerIds.openingBalance(CashPocket.RESERVE))
    }

    @Test
    fun case5_setOpeningBank583_isStrictlyIdempotentOnRepeatedTapsAndOfflineReplay() {
        val openingBank = CashLedgerEntry(
            id = CashLedgerIds.openingBalance(CashPocket.BANK),
            pocket = CashPocket.BANK.key,
            direction = LedgerDirection.IN.key,
            amount = 583.0,
            type = "OPENING_BALANCE",
            note = "Opening balance set for BANK",
            shiftId = "shift_initial",
            createdAt = 1_000_000L,
            sourceRef = "opening_bank"
        )

        // Tap 1: server has no cash_ledger/opening_bank yet
        val tap1Delta = CashPocketEngine.computeIdempotentLedgerTransition(
            existingRemote = null,
            incoming = openingBank,
            reserveOpeningAlreadySet = false,
            bankOpeningAlreadySet = false
        )
        assertEquals(0.0, tap1Delta.reserveDelta, 0.001)
        assertEquals(583.0, tap1Delta.bankDelta, 0.001)

        var serverBankBalance = tap1Delta.bankDelta
        assertEquals(583.0, serverBankBalance, 0.001)

        // Tap 2 & 3 (rapid taps) & offline replay after reconnect: entry already exists on server + bankOpeningAlreadySet = true
        repeat(3) {
            val replayDelta = CashPocketEngine.computeIdempotentLedgerTransition(
                existingRemote = openingBank,
                incoming = openingBank,
                reserveOpeningAlreadySet = false,
                bankOpeningAlreadySet = true
            )
            serverBankBalance += replayDelta.bankDelta
            assertEquals(0.0, replayDelta.reserveDelta, 0.001)
            assertEquals(0.0, replayDelta.bankDelta, 0.001)
        }
        assertEquals(583.0, serverBankBalance, 0.001)

        // Batch containing duplicate IDs in the same list also applies 583 only once
        val duplicateBatchDelta = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = emptyMap(),
            incomingEntries = listOf(openingBank, openingBank, openingBank),
            reserveOpeningAlreadySet = false,
            bankOpeningAlreadySet = false
        )
        assertEquals(583.0, duplicateBatchDelta.bankDelta, 0.001)

        // Recalculate after fix shows zero difference
        val cleanPreview = CashPocketEngine.recalculateFromAllLedgerEntries(
            beforeReserve = 0.0,
            beforeBank = 583.0,
            allEntries = listOf(openingBank),
            currentReserveOpeningSet = false,
            currentBankOpeningSet = true
        )
        assertFalse(cleanPreview.hasDifference)
        assertEquals(583.0, cleanPreview.afterBank, 0.001)
        assertEquals(0.0, cleanPreview.bankDiff, 0.001)

        // Recalculate on drifted DB (1166 -> 583) detects exact -583 correction
        val driftedPreview = CashPocketEngine.recalculateFromAllLedgerEntries(
            beforeReserve = 0.0,
            beforeBank = 1166.0,
            allEntries = listOf(openingBank),
            currentReserveOpeningSet = false,
            currentBankOpeningSet = true
        )
        assertTrue(driftedPreview.hasDifference)
        assertEquals(583.0, driftedPreview.afterBank, 0.001)
        assertEquals(-583.0, driftedPreview.bankDiff, 0.001)
    }

    @Test
    fun case6_adjustBalanceTo600From583_addsPlus17AndReplaysIdempotently() {
        val openingBank = CashLedgerEntry(
            id = CashLedgerIds.openingBalance(CashPocket.BANK),
            pocket = CashPocket.BANK.key,
            direction = LedgerDirection.IN.key,
            amount = 583.0,
            type = "OPENING_BALANCE",
            shiftId = "shift_initial",
            createdAt = 1_000_000L
        )
        val adjust17 = CashLedgerEntry(
            id = CashLedgerIds.adjustment("adj-600"),
            pocket = CashPocket.BANK.key,
            direction = LedgerDirection.IN.key,
            amount = 17.0,
            type = "ADJUSTMENT",
            note = "Reconcile to 600",
            shiftId = "shift_initial",
            createdAt = 2_000_000L,
            updatedAt = 2_000_000L
        )

        val delta1 = CashPocketEngine.computeIdempotentLedgerTransition(
            existingRemote = null,
            incoming = adjust17,
            reserveOpeningAlreadySet = false,
            bankOpeningAlreadySet = true
        )
        assertEquals(17.0, delta1.bankDelta, 0.001)

        // Replaying the same adjustment does NOT increment again
        val replay = CashPocketEngine.computeIdempotentLedgerTransition(
            existingRemote = adjust17,
            incoming = adjust17,
            reserveOpeningAlreadySet = false,
            bankOpeningAlreadySet = true
        )
        assertEquals(0.0, replay.bankDelta, 0.001)

        val preview = CashPocketEngine.recalculateFromAllLedgerEntries(
            beforeReserve = 0.0,
            beforeBank = 600.0,
            allEntries = listOf(openingBank, adjust17),
            currentReserveOpeningSet = false,
            currentBankOpeningSet = true
        )
        assertFalse(preview.hasDifference)
        assertEquals(600.0, preview.afterBank, 0.001)
        assertEquals(2, preview.bankEntryCount)
    }

    @Test
    fun case7_deleteAndEditTransitions_reverseExactAmountOnce() {
        val saleUpi = CashLedgerEntry(
            id = CashLedgerIds.saleUpi("sale-99"),
            pocket = CashPocket.BANK.key,
            direction = LedgerDirection.IN.key,
            amount = 250.0,
            type = "SALE",
            shiftId = "shift_1",
            sourceRef = "sale-99"
        )
        val closingReserveIn = CashLedgerEntry(
            id = CashLedgerIds.closingToReserveIn("close-1"),
            pocket = CashPocket.RESERVE.key,
            direction = LedgerDirection.IN.key,
            amount = 1000.0,
            type = "CLOSING_TO_RESERVE",
            shiftId = "shift_1",
            sourceRef = "close-1"
        )

        // Deleting soft-deleted entries reverses exact amount once
        val delSaleDelta = CashPocketEngine.computeIdempotentLedgerTransition(
            existingRemote = saleUpi,
            incoming = saleUpi.copy(isDeleted = true, deletedAt = 5000L)
        )
        assertEquals(-250.0, delSaleDelta.bankDelta, 0.001)

        // Second delete replay yields 0
        val delSaleReplay = CashPocketEngine.computeIdempotentLedgerTransition(
            existingRemote = saleUpi.copy(isDeleted = true, deletedAt = 5000L),
            incoming = saleUpi.copy(isDeleted = true, deletedAt = 6000L)
        )
        assertEquals(0.0, delSaleReplay.bankDelta, 0.001)

        // Editing closing Reserve leg from 1000 -> 1350 adds net +350 only
        val editClosingDelta = CashPocketEngine.computeIdempotentLedgerTransition(
            existingRemote = closingReserveIn,
            incoming = closingReserveIn.copy(amount = 1350.0)
        )
        assertEquals(350.0, editClosingDelta.reserveDelta, 0.001)
        assertEquals(0.0, editClosingDelta.bankDelta, 0.001)
    }

    @Test
    fun case8_explainedOwnerAddedAndBankWithdrawal_zeroesVarianceAndReconcilesBankOnce() {
        val rawClosing = CashRegisterClosing(
            id = "close-exp-1",
            shiftDate = "2026-12-17",
            openedAt = 1_000L,
            closedAt = 2_000L,
            openingFloat = 500.0,
            expectedCash = 1000.0,
            countedCash = 9070.0,
            retainedFloatForNextDay = 1000.0,
            movedToReserveAmount = 6500.0,
            handedOverAmount = 1570.0,
            varianceReason = VarianceReason.OWNER_ADDED_CASH.key
        )

        // 1) Owner added cash (+8070): Cash In to Drawer (OWNER_ADDED), variance = 0, no Bank change
        val ownerPrepared = CashPocketEngine.prepareClosingSubmission(
            closing = rawClosing,
            activeShiftId = "shift_1",
            nowMs = 3_000L
        )
        assertTrue(ownerPrepared.validation.canClose)
        assertEquals(0.0, ownerPrepared.closing.variance, 0.001)
        assertEquals(8070.0, ownerPrepared.closing.explainedDifferenceAmount, 0.001)
        assertEquals(9070.0, ownerPrepared.closing.expectedCash, 0.001)
        assertEquals(8070.0, ownerPrepared.closing.cashAddedTotal, 0.001)
        assertEquals(
            "Explained: Owner added cash ₹8070",
            GallaRegisterCalculator.explainedSummaryLabel(ownerPrepared.closing, isBn = false)
        )

        val ownerDrawerIn = ownerPrepared.desiredLedgerEntries.first {
            it.id == CashLedgerIds.closingDifferenceIn("close-exp-1")
        }
        assertEquals("DRAWER", ownerDrawerIn.pocket)
        assertEquals("IN", ownerDrawerIn.direction)
        assertEquals("OWNER_ADDED", ownerDrawerIn.type)
        assertEquals(8070.0, ownerDrawerIn.amount, 0.001)
        assertTrue(ownerPrepared.desiredLedgerEntries.none { it.pocket == "BANK" })

        val firstDeltas = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = emptyMap(),
            incomingEntries = ownerPrepared.desiredLedgerEntries
        )
        assertEquals(6500.0, firstDeltas.reserveDelta, 0.001)
        assertEquals(0.0, firstDeltas.bankDelta, 0.001)

        // Replay produces 0 delta
        val replayDeltas = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = ownerPrepared.desiredLedgerEntries.associateBy { it.id },
            incomingEntries = ownerPrepared.desiredLedgerEntries
        )
        assertEquals(0.0, replayDeltas.reserveDelta, 0.001)
        assertEquals(0.0, replayDeltas.bankDelta, 0.001)

        // 2) Reclassify from OWNER_ADDED_CASH -> BANK_WITHDRAWAL: subtracts 8070 from BANK once
        val bankPrepared = CashPocketEngine.prepareClosingSubmission(
            closing = ownerPrepared.closing.copy(varianceReason = VarianceReason.BANK_WITHDRAWAL.key),
            activeShiftId = "shift_1",
            nowMs = 4_000L
        )
        assertEquals(0.0, bankPrepared.closing.variance, 0.001)
        assertEquals(8070.0, bankPrepared.closing.explainedDifferenceAmount, 0.001)
        val bankOut = bankPrepared.desiredLedgerEntries.first {
            it.id == CashLedgerIds.closingDifferenceBankOut("close-exp-1")
        }
        assertEquals("BANK", bankOut.pocket)
        assertEquals("OUT", bankOut.direction)
        assertEquals("BANK_WITHDRAWAL", bankOut.type)
        assertEquals(8070.0, bankOut.amount, 0.001)

        val toBankTransition = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = ownerPrepared.desiredLedgerEntries.associateBy { it.id },
            incomingEntries = bankPrepared.desiredLedgerEntries
        )
        assertEquals(0.0, toBankTransition.reserveDelta, 0.001)
        assertEquals(-8070.0, toBankTransition.bankDelta, 0.001)

        // 3) Reclassify from BANK_WITHDRAWAL -> COUNTING_MISTAKE: restores real variance +8070 and refunds +8070 back to BANK once
        val mistakePrepared = CashPocketEngine.prepareClosingSubmission(
            closing = bankPrepared.closing.copy(varianceReason = VarianceReason.COUNTING_MISTAKE.key),
            activeShiftId = "shift_1",
            nowMs = 5_000L
        )
        assertEquals(1000.0, mistakePrepared.closing.expectedCash, 0.001)
        assertEquals(8070.0, mistakePrepared.closing.variance, 0.001)
        assertEquals(0.0, mistakePrepared.closing.explainedDifferenceAmount, 0.001)
        assertEquals(0.0, mistakePrepared.closing.cashAddedTotal, 0.001)
        assertTrue(mistakePrepared.desiredLedgerEntries.none { it.id == CashLedgerIds.closingDifferenceIn("close-exp-1") })
        assertTrue(mistakePrepared.desiredLedgerEntries.none { it.id == CashLedgerIds.closingDifferenceBankOut("close-exp-1") })

        val existingAfterBank = bankPrepared.desiredLedgerEntries.associateBy { it.id }
        val deletedRemoved = existingAfterBank.values
            .filter { old -> mistakePrepared.desiredLedgerEntries.none { it.id == old.id } }
            .map { it.copy(isDeleted = true, deletedAt = 5_000L) }
        val toMistakeTransition = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = existingAfterBank,
            incomingEntries = mistakePrepared.desiredLedgerEntries + deletedRemoved
        )
        assertEquals(0.0, toMistakeTransition.reserveDelta, 0.001)
        assertEquals(8070.0, toMistakeTransition.bankDelta, 0.001)
    }

    @Test
    fun case9_shortageRejectsCashInVarianceReasons() {
        val reasonsForShortage = VarianceReason.availableFor(-250.0)
        assertFalse(reasonsForShortage.contains(VarianceReason.OWNER_ADDED_CASH))
        assertFalse(reasonsForShortage.contains(VarianceReason.BANK_WITHDRAWAL))
        assertTrue(reasonsForShortage.contains(VarianceReason.SALE_NOT_RECORDED))
        assertTrue(reasonsForShortage.contains(VarianceReason.COUNTING_MISTAKE))
        assertTrue(reasonsForShortage.contains(VarianceReason.OTHER))

        val blocked = CashPocketEngine.validateClosingAllocation(
            countedCash = 750.0,
            expectedCash = 1000.0,
            keepInDrawer = 750.0,
            moveToReserve = 0.0,
            handToOwner = 0.0,
            varianceReason = VarianceReason.OWNER_ADDED_CASH.key
        )
        assertFalse(blocked.isVarianceReasonProvided)
        assertFalse(blocked.canClose)
    }

    @Test
    fun case10_editPurchaseBill_preselectsSavedPocketOrLedgerOrBalanceDefault() {
        // Saved pocket wins over balance check
        assertEquals(
            SupplierCashSource.RESERVE,
            CashPocketEngine.resolveInitialEditCashSource(
                savedCashPocket = "RESERVE",
                ledgerCashPocket = "DRAWER",
                cashPayout = 500.0,
                effectiveDrawerAvailable = 5000.0,
                effectiveReserveAvailable = 100.0
            )
        )
        // Ledger pocket wins when bill.cashPocket is blank (legacy synced row)
        assertEquals(
            SupplierCashSource.RESERVE,
            CashPocketEngine.resolveInitialEditCashSource(
                savedCashPocket = "",
                ledgerCashPocket = "RESERVE",
                cashPayout = 500.0,
                effectiveDrawerAvailable = 5000.0,
                effectiveReserveAvailable = 100.0
            )
        )
        // No saved pocket & no ledger pocket: Drawer if it has enough, else Reserve
        assertEquals(
            SupplierCashSource.DRAWER,
            CashPocketEngine.resolveInitialEditCashSource(
                savedCashPocket = "",
                ledgerCashPocket = "",
                cashPayout = 500.0,
                effectiveDrawerAvailable = 500.0,
                effectiveReserveAvailable = 2000.0
            )
        )
        assertEquals(
            SupplierCashSource.RESERVE,
            CashPocketEngine.resolveInitialEditCashSource(
                savedCashPocket = "",
                ledgerCashPocket = "",
                cashPayout = 500.0,
                effectiveDrawerAvailable = 499.0,
                effectiveReserveAvailable = 2000.0
            )
        )
    }

    @Test
    fun case11_editPurchaseBill_addsBackOldPaymentFromSamePocketWithoutDoubleCounting() {
        val purch = Purchase(
            id = "p-edit-1",
            datetime = 1_000_000L,
            supplierId = "sup-1",
            supplierName = "Suri Wholesale",
            totalAmount = 1000.0,
            amountPaid = 1000.0,
            paidVia = "CASH",
            paymentMode = "CASH",
            cashPocket = "RESERVE"
        )
        val oldReserveLeg = CashLedgerEntry(
            id = CashLedgerIds.purchasePaymentLeg("p-edit-1", "reserve"),
            pocket = CashPocket.RESERVE.key,
            direction = LedgerDirection.OUT.key,
            amount = 1000.0,
            type = "SUPPLIER_PAYMENT",
            shiftId = "shift-current",
            sourceRef = "p-edit-1"
        )
        val ctx = CashPocketEngine.resolvePurchaseEditCashContext(
            purchase = purch,
            cashLedgerEntries = listOf(oldReserveLeg),
            activeShiftId = "shift-current"
        )
        assertEquals(SupplierCashSource.RESERVE, ctx.savedPocket)
        assertEquals(SupplierCashSource.RESERVE, ctx.ledgerPocket)
        assertEquals(0.0, ctx.drawerAddBack, 0.001)
        assertEquals(1000.0, ctx.reserveAddBack, 0.001)

        // Current Reserve balance is ₹200 after the old ₹1000 bill. Adding old ₹1000 back => ₹1200 available.
        val sameAmountPlan = CashPocketEngine.planSupplierCashPayment(
            requestedCash = 1000.0,
            drawerAvailable = 0.0,
            reserveAvailable = 200.0 + ctx.reserveAddBack,
            preferredSource = SupplierCashSource.RESERVE
        )
        assertEquals(1000.0, sameAmountPlan.reservePart, 0.001)
        assertEquals(0.0, sameAmountPlan.drawerPart, 0.001)
        assertFalse(sameAmountPlan.needsOwnerAddedOption)

        // Increasing payment to ₹1400 warns that Reserve only has ₹1200 (₹200 short -> Drawer/Owner)
        val increasedPlan = CashPocketEngine.planSupplierCashPayment(
            requestedCash = 1400.0,
            drawerAvailable = 100.0,
            reserveAvailable = 200.0 + ctx.reserveAddBack,
            preferredSource = SupplierCashSource.RESERVE
        )
        assertEquals(1200.0, increasedPlan.reservePart, 0.001)
        assertEquals(100.0, increasedPlan.drawerPart, 0.001)
        assertEquals(100.0, increasedPlan.ownerAddedPart, 0.001)
        assertTrue(increasedPlan.needsOwnerAddedOption)
    }

    @Test
    fun case12_editPurchaseBill_reversingOldAndApplyingNewTransitionsDeltasCleanly() {
        val oldReserveLeg = CashLedgerEntry(
            id = CashLedgerIds.purchasePaymentLeg("p-sw-1", "reserve"),
            pocket = CashPocket.RESERVE.key,
            direction = LedgerDirection.OUT.key,
            amount = 600.0,
            type = "SUPPLIER_PAYMENT",
            sourceRef = "p-sw-1"
        )
        val existingMap = mapOf(oldReserveLeg.id to oldReserveLeg)

        // 1. Reserve -> Drawer (₹600): deletes old reserve leg (+600 reserve), inserts drawer leg (0 reserve/bank)
        val toDrawer = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = existingMap,
            incomingEntries = listOf(
                oldReserveLeg.copy(isDeleted = true, deletedAt = 2_000L),
                CashLedgerEntry(
                    id = CashLedgerIds.purchasePaymentLeg("p-sw-1", "drawer"),
                    pocket = CashPocket.DRAWER.key,
                    direction = LedgerDirection.OUT.key,
                    amount = 600.0,
                    type = "SUPPLIER_PAYMENT",
                    sourceRef = "p-sw-1"
                )
            )
        )
        assertEquals(600.0, toDrawer.reserveDelta, 0.001)
        assertEquals(0.0, toDrawer.bankDelta, 0.001)

        // 2. Reserve -> Split (Cash ₹250 from Reserve + UPI ₹350): reserve net +350, bank net -350
        val toSplit = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = existingMap,
            incomingEntries = listOf(
                oldReserveLeg.copy(amount = 250.0),
                CashLedgerEntry(
                    id = CashLedgerIds.purchasePaymentLeg("p-sw-1", "bank"),
                    pocket = CashPocket.BANK.key,
                    direction = LedgerDirection.OUT.key,
                    amount = 350.0,
                    type = "SUPPLIER_PAYMENT",
                    sourceRef = "p-sw-1"
                )
            )
        )
        assertEquals(350.0, toSplit.reserveDelta, 0.001)
        assertEquals(-350.0, toSplit.bankDelta, 0.001)

        // 3. Reserve -> Credit (₹0 paid): tombstones reserve leg (+600 reserve)
        val toCredit = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = existingMap,
            incomingEntries = listOf(oldReserveLeg.copy(isDeleted = true, deletedAt = 3_000L))
        )
        assertEquals(600.0, toCredit.reserveDelta, 0.001)
        assertEquals(0.0, toCredit.bankDelta, 0.001)

        // Primary pocket key checks
        assertEquals("", CashPocketEngine.resolvePrimaryCashPocketKey("UPI", 500.0, null))
        assertEquals("", CashPocketEngine.resolvePrimaryCashPocketKey("CREDIT", 0.0, null))
        assertEquals("RESERVE", CashPocketEngine.resolvePrimaryCashPocketKey("SPLIT (Cash ₹200 + UPI ₹300)", 500.0, null, SupplierCashSource.RESERVE))
        assertEquals("DRAWER", CashPocketEngine.resolvePrimaryCashPocketKey("CASH", 500.0, null, SupplierCashSource.DRAWER))
    }
}
