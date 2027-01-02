package com.example.util

import com.example.data.model.LedgerEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicKhataReconcilerTest {

    private fun entry(
        id: String,
        partyType: String = "CUSTOMER",
        partyId: String = "cust_1",
        type: String = "SALE_CREDIT",
        amount: Double = 100.0,
        datetime: Long = 1_700_000_000_000L,
        note: String = "Bill",
        referenceId: String = "sale_$id",
        isDeleted: Boolean = false
    ) = LedgerEntry(
        id = id,
        partyType = partyType,
        partyId = partyId,
        partyName = "Nil Chaudhary",
        type = type,
        amount = amount,
        datetime = datetime,
        note = note,
        referenceId = referenceId,
        isDeleted = isDeleted
    )

    @Test
    fun missingRecentEntriesAndBlankPartyTypeAreUpsertedAndBalanceAligned() {
        val localEntries = listOf(
            entry(id = "e1", amount = 389.0, datetime = 1_700_000_001_000L),
            entry(id = "e2", partyType = "", amount = 10.0, datetime = 1_700_000_002_000L),
            entry(id = "e3", amount = 15.0, datetime = 1_700_000_003_000L),
            entry(id = "e4", amount = 20.0, datetime = 1_700_000_004_000L)
        )
        val cloudDocs = mapOf(
            "e1" to PublicLedgerCloudDoc(
                id = "e1",
                amount = 389.0,
                type = "SALE_CREDIT",
                datetime = 1_700_000_001_000L,
                note = "Bill",
                referenceId = "sale_e1",
                isDeleted = false,
                hasMirrorDetails = true
            )
        )

        val plan = PublicKhataReconciler.computeReconcilePlan(
            customerId = "cust_1",
            currentCustomerBalance = 389.0,
            allLocalCustomerEntries = localEntries,
            cloudPublicDocsById = cloudDocs,
            mirrorDetailsByEntryId = emptyMap()
        )

        assertEquals(listOf("e2", "e3", "e4"), plan.entriesToUpsert.map { it.id })
        assertTrue(plan.entryIdsToDelete.isEmpty())
        assertEquals(434.0, plan.recomputedBalance, 0.001)
        assertTrue(plan.shouldUpdateCustomerBalance)
        assertTrue(plan.hasMutations)
    }

    @Test
    fun missingMirrorDetailsTriggersUpsertWithoutChangingBalance() {
        val localEntries = listOf(
            entry(id = "e1", amount = 250.0)
        )
        val cloudDocs = mapOf(
            "e1" to PublicLedgerCloudDoc(
                id = "e1",
                amount = 250.0,
                type = "SALE_CREDIT",
                datetime = 1_700_000_000_000L,
                note = "Bill",
                referenceId = "sale_e1",
                isDeleted = false,
                hasMirrorDetails = false
            )
        )
        val details = mapOf(
            "e1" to KhataMirrorDetails(
                items = listOf(KhataMirrorItem(n = "Rice", q = "5 kg", r = 50.0, a = 250.0)),
                billNo = "#A101"
            )
        )

        val plan = PublicKhataReconciler.computeReconcilePlan(
            customerId = "cust_1",
            currentCustomerBalance = 250.0,
            allLocalCustomerEntries = localEntries,
            cloudPublicDocsById = cloudDocs,
            mirrorDetailsByEntryId = details
        )

        assertEquals(listOf("e1"), plan.entriesToUpsert.map { it.id })
        assertFalse(plan.shouldUpdateCustomerBalance)
    }

    @Test
    fun deletesLocallyTombstonedAndCloudDeletedDocsWhilePreservingCompanionEntries() {
        val localEntries = listOf(
            entry(id = "keep_local", amount = 100.0),
            entry(id = "del_local", amount = 50.0, isDeleted = true),
            entry(id = "sup_ignored", partyType = "SUPPLIER", amount = 999.0)
        )
        val cloudDocs = mapOf(
            "keep_local" to PublicLedgerCloudDoc(
                id = "keep_local",
                amount = 100.0,
                type = "SALE_CREDIT",
                datetime = 1_700_000_000_000L,
                note = "Bill",
                referenceId = "sale_keep_local",
                isDeleted = false,
                hasMirrorDetails = true
            ),
            "del_local" to PublicLedgerCloudDoc(
                id = "del_local",
                amount = 50.0,
                type = "SALE_CREDIT",
                datetime = 1_700_000_000_000L,
                note = "Bill",
                referenceId = "sale_del_local",
                isDeleted = false
            ),
            "cloud_tombstone" to PublicLedgerCloudDoc(
                id = "cloud_tombstone",
                amount = 20.0,
                type = "CREDIT_GIVEN",
                datetime = 1_700_000_000_000L,
                isDeleted = true
            ),
            "companion_device_entry" to PublicLedgerCloudDoc(
                id = "companion_device_entry",
                amount = 75.0,
                type = "CREDIT_GIVEN",
                datetime = 1_700_000_005_000L,
                note = "Added on tablet",
                isDeleted = false,
                hasMirrorDetails = true
            )
        )

        val plan = PublicKhataReconciler.computeReconcilePlan(
            customerId = "cust_1",
            currentCustomerBalance = 175.0,
            allLocalCustomerEntries = localEntries,
            cloudPublicDocsById = cloudDocs,
            mirrorDetailsByEntryId = emptyMap()
        )

        assertTrue(plan.entriesToUpsert.isEmpty())
        assertEquals(setOf("del_local", "cloud_tombstone"), plan.entryIdsToDelete)
        assertFalse(plan.entryIdsToDelete.contains("companion_device_entry"))
        assertEquals(175.0, plan.recomputedBalance, 0.001)
        assertFalse(plan.shouldUpdateCustomerBalance)
    }

    @Test
    fun khataLinkHelperAllowsBlankPartyTypeCustomerEntries() {
        val blankTypeEntry = entry(id = "legacy_1", partyType = "", partyId = "cust_1")
        val supplierEntry = entry(id = "sup_1", partyType = "SUPPLIER", partyId = "sup_1")

        assertTrue(KhataLinkHelper.isCustomerLedgerEntry(blankTypeEntry))
        assertFalse(KhataLinkHelper.isCustomerLedgerEntry(supplierEntry))
    }
}
