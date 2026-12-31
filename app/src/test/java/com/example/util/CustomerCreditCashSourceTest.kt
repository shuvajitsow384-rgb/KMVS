package com.example.util

import com.example.data.firestore.FirestoreDocMappers
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerCreditCashSourceTest {

    @Test
    fun `validateCustomerCreditCashSource checks drawer and reserve balances accurately`() {
        // Sufficient Drawer
        val okDrawer = CashPocketEngine.validateCustomerCreditCashSource(
            source = CustomerCreditCashSource.DRAWER,
            amount = 500.0,
            drawerAvailable = 500.0,
            reserveAvailable = 100.0
        )
        assertFalse(okDrawer.isInsufficient)
        assertEquals(500.0, okDrawer.availableBalance ?: -1.0, 0.001)

        // Insufficient Drawer
        val shortDrawer = CashPocketEngine.validateCustomerCreditCashSource(
            source = CustomerCreditCashSource.DRAWER,
            amount = 501.0,
            drawerAvailable = 500.0,
            reserveAvailable = 2000.0
        )
        assertTrue(shortDrawer.isInsufficient)
        assertEquals(500.0, shortDrawer.availableBalance ?: -1.0, 0.001)

        // Negative Drawer blocks any positive amount
        val negDrawer = CashPocketEngine.validateCustomerCreditCashSource(
            source = CustomerCreditCashSource.DRAWER,
            amount = 10.0,
            drawerAvailable = -20.0,
            reserveAvailable = 1000.0
        )
        assertTrue(negDrawer.isInsufficient)

        // Insufficient Reserve
        val shortReserve = CashPocketEngine.validateCustomerCreditCashSource(
            source = CustomerCreditCashSource.RESERVE,
            amount = 250.0,
            drawerAvailable = 5000.0,
            reserveAvailable = 200.0
        )
        assertTrue(shortReserve.isInsufficient)
        assertEquals(200.0, shortReserve.availableBalance ?: -1.0, 0.001)

        // NONE is never blocked even if both pockets are 0
        val noneOk = CashPocketEngine.validateCustomerCreditCashSource(
            source = CustomerCreditCashSource.NONE,
            amount = 99999.0,
            drawerAvailable = 0.0,
            reserveAvailable = 0.0
        )
        assertFalse(noneOk.isInsufficient)
        assertNull(noneOk.availableBalance)

        // Editing same pocket adds back old amount before checking
        val editReserveOk = CashPocketEngine.validateCustomerCreditCashSource(
            source = CustomerCreditCashSource.RESERVE,
            amount = 400.0,
            drawerAvailable = 0.0,
            reserveAvailable = 100.0,
            reserveAddBack = 300.0
        )
        assertFalse(editReserveOk.isInsufficient)
        assertEquals(400.0, editReserveOk.availableBalance ?: -1.0, 0.001)

        // Editing from Reserve to Drawer does NOT add Reserve amount to Drawer
        val switchToDrawerBlocked = CashPocketEngine.validateCustomerCreditCashSource(
            source = CustomerCreditCashSource.DRAWER,
            amount = 400.0,
            drawerAvailable = 100.0,
            reserveAvailable = 100.0,
            drawerAddBack = 0.0,
            reserveAddBack = 300.0
        )
        assertTrue(switchToDrawerBlocked.isInsufficient)
        assertEquals(100.0, switchToDrawerBlocked.availableBalance ?: -1.0, 0.001)
    }

    @Test
    fun `galla summary deducts DRAWER udhar cash only and ignores RESERVE and NONE credits`() {
        val now = 1_766_400_000_000L // fixed timestamp
        val opening = 2000.0

        val drawerMv = CashDrawerMovement(
            id = "entry_drawer",
            datetime = now,
            type = GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN,
            amount = 300.0,
            customerId = "cust_1",
            customerName = "Ramesh",
            linkedLedgerId = "entry_drawer",
            pocket = CashPocket.DRAWER.key
        )
        val reserveLedgerRow = CashLedgerEntry(
            id = CashLedgerIds.customerCreditReserveOut("entry_reserve"),
            pocket = CashPocket.RESERVE.key,
            direction = LedgerDirection.OUT.key,
            amount = 500.0,
            type = GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN,
            sourceRef = "entry_reserve",
            createdAt = now
        )
        val ledgerEntries = listOf(
            LedgerEntry(
                id = "entry_drawer",
                partyType = "CUSTOMER",
                partyId = "cust_1",
                partyName = "Ramesh",
                type = "CREDIT_GIVEN",
                amount = 300.0,
                datetime = now,
                cashSource = CustomerCreditCashSource.DRAWER.key
            ),
            LedgerEntry(
                id = "entry_reserve",
                partyType = "CUSTOMER",
                partyId = "cust_1",
                partyName = "Ramesh",
                type = "CREDIT_GIVEN",
                amount = 500.0,
                datetime = now,
                cashSource = CustomerCreditCashSource.RESERVE.key
            ),
            LedgerEntry(
                id = "entry_none",
                partyType = "CUSTOMER",
                partyId = "cust_1",
                partyName = "Ramesh",
                type = "CREDIT_GIVEN",
                amount = 700.0,
                datetime = now,
                cashSource = CustomerCreditCashSource.NONE.key
            )
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = emptyList(),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = ledgerEntries,
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = listOf(drawerMv),
            closings = emptyList(),
            customOpeningFloat = opening,
            nowMillis = now + 60_000L,
            cashLedgerEntries = listOf(reserveLedgerRow)
        )

        assertEquals(300.0, summary.udharGivenTotal, 0.001)
        assertEquals(1700.0, summary.expectedCash, 0.001)
        val drilldowns = summary.categoryItems[GallaCategory.UDHAR_GIVEN].orEmpty()
        assertEquals(1, drilldowns.size)
        assertEquals(300.0, drilldowns.first().amount, 0.001)
    }

    @Test
    fun `findMissingCustomerCreditsForGalla skips RESERVE and NONE while keeping legacy entries`() {
        val customers = listOf(Customer(id = "c1", name = "Asha"))
        val entries = listOf(
            LedgerEntry(id = "e_reserve", partyType = "CUSTOMER", partyId = "c1", type = "CREDIT_GIVEN", amount = 200.0, cashSource = "RESERVE"),
            LedgerEntry(id = "e_none", partyType = "CUSTOMER", partyId = "c1", type = "CREDIT_GIVEN", amount = 300.0, cashSource = "NONE"),
            LedgerEntry(id = "e_legacy", partyType = "CUSTOMER", partyId = "c1", type = "CREDIT_GIVEN", amount = 400.0, cashSource = "")
        )

        val missing = GallaRegisterCalculator.findMissingCustomerCreditsForGalla(
            customers = customers,
            ledgerEntries = entries,
            movements = emptyList()
        )
        assertEquals(listOf("e_legacy"), missing.map { it.ledgerEntryId })
    }

    @Test
    fun `reserve credit create retry edit and delete deltas never double count`() {
        val id = CashLedgerIds.customerCreditReserveOut("led_101")
        val initial = CashLedgerEntry(
            id = id,
            pocket = CashPocket.RESERVE.key,
            direction = LedgerDirection.OUT.key,
            amount = 500.0,
            type = GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN,
            sourceRef = "led_101",
            updatedAt = 100L
        )

        // 1. Create
        val createDelta = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = mapOf(id to null),
            incomingEntries = listOf(initial)
        )
        assertEquals(-500.0, createDelta.reserveDelta, 0.001)
        assertEquals(0.0, createDelta.bankDelta, 0.001)

        // 2. Retry same write -> 0 delta
        val retryDelta = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = mapOf(id to initial),
            incomingEntries = listOf(initial)
        )
        assertEquals(0.0, retryDelta.reserveDelta, 0.001)

        // 3. Edit amount down (500 -> 300) -> +200 back to Reserve
        val editedDown = initial.copy(amount = 300.0, updatedAt = 200L)
        val downDelta = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = mapOf(id to initial),
            incomingEntries = listOf(editedDown)
        )
        assertEquals(200.0, downDelta.reserveDelta, 0.001)

        // 4. Edit amount up (300 -> 700) -> -400 from Reserve
        val editedUp = initial.copy(amount = 700.0, updatedAt = 300L)
        val upDelta = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = mapOf(id to editedDown),
            incomingEntries = listOf(editedUp)
        )
        assertEquals(-400.0, upDelta.reserveDelta, 0.001)

        // 5. Delete / switch away -> +700 back to Reserve
        val deleted = editedUp.copy(isDeleted = true, deletedAt = 400L, updatedAt = 400L)
        val delDelta = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = mapOf(id to editedUp),
            incomingEntries = listOf(deleted)
        )
        assertEquals(700.0, delDelta.reserveDelta, 0.001)

        // 6. Retry delete -> 0 delta
        val retryDelDelta = CashPocketEngine.computeCashLedgerBatchDeltas(
            existingById = mapOf(id to deleted),
            incomingEntries = listOf(deleted)
        )
        assertEquals(0.0, retryDelDelta.reserveDelta, 0.001)
    }

    @Test
    fun `firestore mapper round trips cashSource and leaves legacy documents blank`() {
        val mappedReserve = FirestoreDocMappers.mapToLedgerEntry(
            rawId = "led_r",
            data = mapOf(
                "partyType" to "CUSTOMER",
                "partyId" to "c1",
                "type" to "CREDIT_GIVEN",
                "amount" to 250.0,
                "cashSource" to " reserve "
            )
        )
        assertEquals("RESERVE", mappedReserve?.cashSource)

        val mappedLegacy = FirestoreDocMappers.mapToLedgerEntry(
            rawId = "led_old",
            data = mapOf(
                "partyType" to "CUSTOMER",
                "partyId" to "c1",
                "type" to "CREDIT_GIVEN",
                "amount" to 100.0
            )
        )
        assertEquals("", mappedLegacy?.cashSource)
    }
}
