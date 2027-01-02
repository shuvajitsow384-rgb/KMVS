package com.example.data.sync

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.Supplier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataSyncReconcilerTest {

    private fun customer(id: String, name: String, balance: Double, needsSync: Boolean) = Customer(
        id = id,
        name = name,
        phone = "9876543210",
        balance = balance,
        needsSync = needsSync
    )

    private fun supplier(id: String, name: String, balance: Double, needsSync: Boolean) = Supplier(
        id = id,
        name = name,
        phone = "9876543211",
        balance = balance,
        needsSync = needsSync
    )

    private fun ledger(
        id: String,
        partyId: String,
        partyType: String,
        type: String,
        amount: Double,
        datetime: Long,
        needsSync: Boolean = true,
        isDeleted: Boolean = false
    ) = LedgerEntry(
        id = id,
        partyId = partyId,
        partyName = if (partyType == "SUPPLIER") "Supplier $partyId" else "Customer $partyId",
        partyType = partyType,
        type = type,
        amount = amount,
        datetime = datetime,
        note = "test",
        needsSync = needsSync,
        isDeleted = isDeleted
    )

    @Test
    fun `phone-entered 169 customer and 250 supplier payments allow guarded parent balance upload`() {
        val oldCust1 = customer("c_old_1", "Aakash", balance = 208.0, needsSync = true)
        val oldCustUntouched = customer("c_old_2", "Bikash", balance = 500.0, needsSync = true)
        val oldSup1 = supplier("s_old_1", "Metro Traders", balance = 9388.0, needsSync = true)
        val oldSupUntouched = supplier("s_old_2", "Alpha Depot", balance = 1200.0, needsSync = true)

        val blockedCustomers = setOf("c_old_1", "c_old_2")
        val blockedSuppliers = setOf("s_old_1", "s_old_2")
        val blockedLedgers = setOf("l_old_1", "l_old_2")

        val pendingLedgers = listOf(
            // Old pre-migration guarded ledger entries (must stay blocked)
            ledger("l_old_1", "c_old_2", "CUSTOMER", "CREDIT_GIVEN", 500.0, datetime = 1000L),
            ledger("l_old_2", "s_old_2", "SUPPLIER", "PURCHASE_CREDIT", 1200.0, datetime = 1000L),
            // Real phone-entered payments after snapshot
            ledger("l_new_169", "c_old_1", "CUSTOMER", "PAYMENT", 169.0, datetime = 9000L),
            ledger("l_new_250", "s_old_1", "SUPPLIER", "PAYMENT_MADE", 250.0, datetime = 9100L)
        )

        val activeIds = KhataSyncReconciler.findActivePostSnapshotPartyIds(pendingLedgers, blockedLedgers)
        assertEquals(setOf("c_old_1"), activeIds.customerIds)
        assertEquals(setOf("s_old_1"), activeIds.supplierIds)

        val customersToUpload = KhataSyncReconciler.filterCustomersForUpload(
            pendingCustomers = listOf(oldCust1, oldCustUntouched),
            blockedCustomerIds = blockedCustomers,
            activeCustomerIds = activeIds.customerIds
        )
        assertEquals(listOf("c_old_1"), customersToUpload.map { it.id })

        val suppliersToUpload = KhataSyncReconciler.filterSuppliersForUpload(
            pendingSuppliers = listOf(oldSup1, oldSupUntouched),
            blockedSupplierIds = blockedSuppliers,
            activeSupplierIds = activeIds.supplierIds
        )
        assertEquals(listOf("s_old_1"), suppliersToUpload.map { it.id })
    }

    @Test
    fun `server pull overwrites strictly stale guarded rows without wiping phone-entered payments`() {
        // Stale pre-migration guarded row with NO new phone ledger activity -> overwrite from cloud
        assertTrue(
            KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                localNeedsSync = true,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = true,
                hasActiveNewLocalEntry = false
            )
        )

        // Guarded row WITH active post-snapshot phone payment (169 / 250) -> MUST NOT overwrite
        assertFalse(
            KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                localNeedsSync = true,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = true,
                hasActiveNewLocalEntry = true
            )
        )

        // Unblocked pending row -> MUST NOT overwrite
        assertFalse(
            KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                localNeedsSync = true,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = false,
                hasActiveNewLocalEntry = false
            )
        )

        // Cache snapshot or locally deleted row -> MUST NOT overwrite
        assertFalse(
            KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                localNeedsSync = false,
                localIsDeleted = false,
                isFromCache = true,
                isBlockedByPhoneGuard = false,
                hasActiveNewLocalEntry = false
            )
        )
        assertFalse(
            KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                localNeedsSync = false,
                localIsDeleted = true,
                isFromCache = false,
                isBlockedByPhoneGuard = false,
                hasActiveNewLocalEntry = false
            )
        )

        // Clean already-synced local row -> overwrite from server
        assertTrue(
            KhataSyncReconciler.shouldOverwriteLocalDuringServerPull(
                localNeedsSync = false,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = false,
                hasActiveNewLocalEntry = false
            )
        )
    }

    @Test
    fun `report separates customer 169 and supplier 250 amounts and hides stale guarded rows`() {
        val customers = mapOf("c1" to customer("c1", "Ramesh", 200.0, needsSync = true))
        val suppliers = mapOf("s1" to supplier("s1", "Shree Agency", 9388.0, needsSync = true))
        val ledgers = listOf(
            ledger("l_stale", "c_stale", "CUSTOMER", "CREDIT_GIVEN", 999.0, datetime = 100L),
            ledger("l_already_cloud", "c1", "CUSTOMER", "PAYMENT", 50.0, datetime = 200L),
            ledger("l_cloud_deleted", "s1", "SUPPLIER", "PAYMENT_MADE", 75.0, datetime = 300L),
            ledger("l_cust_169", "c1", "CUSTOMER", "PAYMENT", 169.0, datetime = 400L),
            ledger("l_sup_250", "s1", "SUPPLIER", "PAYMENT_MADE", 250.0, datetime = 500L)
        )

        val report = KhataSyncReconciler.buildKhataSyncReport(
            localPendingLedgers = ledgers,
            customersById = customers,
            suppliersById = suppliers,
            blockedLedgerIds = setOf("l_stale"),
            blockedCustomerIds = setOf("c1", "c_stale"),
            blockedSupplierIds = setOf("s1"),
            localPendingCustomers = listOf(
                customer("c1", "Ramesh", 200.0, needsSync = true),
                customer("c_stale", "Old", 999.0, needsSync = true)
            ),
            localPendingSuppliers = listOf(supplier("s1", "Shree Agency", 9388.0, needsSync = true)),
            cloudActiveLedgerIds = setOf("l_already_cloud"),
            cloudDeletedLedgerIds = setOf("l_cloud_deleted"),
            isCloudCheckDone = true
        )

        assertEquals(2, report.totalWaitingCount)
        assertEquals(1, report.customerWaitingEntries.size)
        assertEquals(1, report.supplierWaitingEntries.size)
        assertEquals(169.0, report.customerWaitingAmount, 0.001)
        assertEquals(250.0, report.supplierWaitingAmount, 0.001)
        assertEquals(1, report.staleGuardedLedgersCount)
        assertEquals(1, report.staleGuardedCustomersCount)
        assertEquals(0, report.staleGuardedSuppliersCount)
        assertEquals("Ramesh", report.customerWaitingEntries.first().partyName)
        assertEquals("Shree Agency", report.supplierWaitingEntries.first().partyName)
    }

    @Test
    fun `safe upload selection never duplicates active cloud entries or resurrects deleted rows`() {
        val localLedgers = listOf(
            ledger("l_stale", "c1", "CUSTOMER", "PAYMENT", 10.0, datetime = 100L),
            ledger("l_active", "c1", "CUSTOMER", "PAYMENT", 50.0, datetime = 200L),
            ledger("l_deleted", "s1", "SUPPLIER", "PAYMENT_MADE", 75.0, datetime = 300L),
            ledger("l_cust_169", "c1", "CUSTOMER", "PAYMENT", 169.0, datetime = 400L),
            ledger("l_sup_250", "s1", "SUPPLIER", "PAYMENT_MADE", 250.0, datetime = 500L),
            ledger("l_local_deleted", "c1", "CUSTOMER", "PAYMENT", 20.0, datetime = 600L, isDeleted = true)
        )

        val safe = KhataSyncReconciler.selectSafeLedgerEntriesToUpload(
            requestedEntryIds = localLedgers.map { it.id },
            localLedgers = localLedgers,
            blockedLedgerIds = setOf("l_stale"),
            cloudActiveLedgerIds = setOf("l_active"),
            cloudDeletedLedgerIds = setOf("l_deleted")
        )

        assertEquals(listOf("l_cust_169", "l_sup_250"), safe.map { it.id })
    }

    @Test
    fun `offline report keeps full error message and lists unblocked pending entries`() {
        val msg = "UNAVAILABLE: Unable to resolve host firestore.googleapis.com"
        val report = KhataSyncReconciler.buildKhataSyncReport(
            localPendingLedgers = listOf(
                ledger("l_cust_169", "c1", "CUSTOMER", "PAYMENT", 169.0, datetime = 400L),
                ledger("l_sup_250", "s1", "SUPPLIER", "PAYMENT_MADE", 250.0, datetime = 500L)
            ),
            customersById = emptyMap(),
            suppliersById = emptyMap(),
            blockedLedgerIds = emptySet(),
            cloudActiveLedgerIds = null,
            isCloudCheckDone = false,
            errorMessage = msg
        )

        assertFalse(report.isCloudCheckDone)
        assertEquals(msg, report.errorMessage)
        assertEquals(2, report.totalWaitingCount)
        assertEquals(169.0, report.customerWaitingAmount, 0.001)
        assertEquals(250.0, report.supplierWaitingAmount, 0.001)
    }

    @Test
    fun `full server diff catches missing 250 supplier payment even when needsSync is false or guarded`() {
        val customers = mapOf("c1" to customer("c1", "Aakash", 208.0, needsSync = false))
        val suppliers = mapOf("s1" to supplier("s1", "Metro Traders", 9388.0, needsSync = false))
        val allLocal = listOf(
            ledger("l_synced_ok", "c1", "CUSTOMER", "PAYMENT", 100.0, datetime = 100L, needsSync = false),
            ledger("l_missing_sup_250_synced", "s1", "SUPPLIER", "PAYMENT_MADE", 250.0, datetime = 200L, needsSync = false),
            ledger("l_missing_guarded_cust", "c1", "CUSTOMER", "PAYMENT", 50.0, datetime = 300L, needsSync = true),
            ledger("l_cloud_deleted", "s1", "SUPPLIER", "PAYMENT_MADE", 75.0, datetime = 400L, needsSync = false),
            ledger("l_local_deleted", "c1", "CUSTOMER", "PAYMENT", 25.0, datetime = 500L, needsSync = false, isDeleted = true)
        )

        val report = KhataSyncReconciler.buildFullServerDiffReport(
            allLocalLedgers = allLocal,
            customersById = customers,
            suppliersById = suppliers,
            blockedLedgerIds = setOf("l_missing_guarded_cust"),
            cloudActiveLedgerIds = setOf("l_synced_ok", "l_cloud_only_on_tablet"),
            cloudDeletedLedgerIds = setOf("l_cloud_deleted")
        )

        assertTrue(report.isCloudCheckDone)
        assertEquals(2, report.totalWaitingCount)
        assertEquals(1, report.cloudOnlyCount)
        assertEquals(1, report.deletedOnCloudCount)
        assertEquals(250.0, report.supplierWaitingAmount, 0.001)
        assertEquals(50.0, report.customerWaitingAmount, 0.001)
        assertEquals(
            KhataSyncReconciler.MissingReason.MISSING_IN_CLOUD_SYNCED,
            report.supplierWaitingEntries.first().missingReason
        )
        assertEquals(
            KhataSyncReconciler.MissingReason.MISSING_IN_CLOUD_GUARDED,
            report.customerWaitingEntries.first().missingReason
        )
    }

    @Test
    fun `verified missing upload allows guarded absent entry but still blocks duplicates and tombstones`() {
        val local = listOf(
            ledger("l_guarded_missing_250", "s1", "SUPPLIER", "PAYMENT_MADE", 250.0, datetime = 100L, needsSync = false),
            ledger("l_already_in_cloud", "s1", "SUPPLIER", "PAYMENT_MADE", 90.0, datetime = 200L, needsSync = true),
            ledger("l_deleted_in_cloud", "s1", "SUPPLIER", "PAYMENT_MADE", 75.0, datetime = 300L, needsSync = true)
        )

        val selected = KhataSyncReconciler.selectSafeLedgerEntriesToUpload(
            requestedEntryIds = local.map { it.id },
            localLedgers = local,
            blockedLedgerIds = setOf("l_guarded_missing_250"),
            cloudActiveLedgerIds = setOf("l_already_in_cloud"),
            cloudDeletedLedgerIds = setOf("l_deleted_in_cloud"),
            allowVerifiedMissingGuarded = true
        )

        assertEquals(listOf("l_guarded_missing_250"), selected.map { it.id })
    }
}
