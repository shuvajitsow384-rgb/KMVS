package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreWipePolicyTest {

    @Test
    fun `core and optional wipe collections never overlap preserved collections`() {
        val allWiped = (StoreWipePolicy.CORE_FIRESTORE_COLLECTIONS + StoreWipePolicy.OPTIONAL_FIRESTORE_COLLECTIONS).toSet()
        val overlap = allWiped.intersect(StoreWipePolicy.PRESERVED_FIRESTORE_COLLECTIONS)
        assertTrue("Preserved collections must never be wiped: $overlap", overlap.isEmpty())
    }

    @Test
    fun `all required operational and online store collections are included in wipe scope`() {
        val expectedWiped = listOf(
            "public_catalog",
            "products",
            "product_batches",
            "sales",
            "sale_items",
            "held_bills",
            "sales_returns",
            "return_items",
            "stock_out_entries",
            "purchases",
            "purchase_items",
            "suppliers",
            "customers",
            "shareLinks",
            "ledger_entries",
            "expenses",
            "orders",
            "order_refs"
        )
        assertTrue(StoreWipePolicy.CORE_FIRESTORE_COLLECTIONS.containsAll(expectedWiped))
        assertTrue(StoreWipePolicy.CUSTOMER_SUBCOLLECTIONS.containsAll(listOf("public_ledger", "payment_claims")))
    }

    @Test
    fun `store profile, auth roles, staff payroll, and backups stay preserved`() {
        val expectedPreserved = listOf(
            "users",
            "preassigned_roles",
            "roles_config",
            "employees",
            "employee_attendance",
            "employee_salary_dues",
            "employee_salary_payments",
            "employee_advances",
            "store_settings",
            "cloud_backups"
        )
        assertTrue(StoreWipePolicy.PRESERVED_FIRESTORE_COLLECTIONS.containsAll(expectedPreserved))
    }

    @Test
    fun `confirmation phrase requires exact uppercase DELETE`() {
        assertTrue(StoreWipePolicy.isConfirmationPhraseValid("DELETE"))
        assertTrue(StoreWipePolicy.isConfirmationPhraseValid("  DELETE  "))
        assertFalse(StoreWipePolicy.isConfirmationPhraseValid("delete"))
        assertFalse(StoreWipePolicy.isConfirmationPhraseValid("DEL"))
        assertFalse(StoreWipePolicy.isConfirmationPhraseValid(""))
    }

    @Test
    fun `unlock wipe action requires admin account, active owner profile, valid PIN format, no lockout, and DELETE`() {
        assertTrue(
            StoreWipePolicy.canUnlockWipeAction(
                isAdminAccount = true,
                isOwnerProfileActive = true,
                pinInput = "1234",
                confirmationPhraseInput = "DELETE",
                lockoutRemainingSec = 0L,
                isCurrentlyWiping = false
            )
        )

        assertFalse(
            StoreWipePolicy.canUnlockWipeAction(
                isAdminAccount = false,
                isOwnerProfileActive = true,
                pinInput = "1234",
                confirmationPhraseInput = "DELETE",
                lockoutRemainingSec = 0L,
                isCurrentlyWiping = false
            )
        )

        assertFalse(
            StoreWipePolicy.canUnlockWipeAction(
                isAdminAccount = true,
                isOwnerProfileActive = false,
                pinInput = "1234",
                confirmationPhraseInput = "DELETE",
                lockoutRemainingSec = 0L,
                isCurrentlyWiping = false
            )
        )

        assertFalse(
            StoreWipePolicy.canUnlockWipeAction(
                isAdminAccount = true,
                isOwnerProfileActive = true,
                pinInput = "123",
                confirmationPhraseInput = "DELETE",
                lockoutRemainingSec = 0L,
                isCurrentlyWiping = false
            )
        )

        assertFalse(
            StoreWipePolicy.canUnlockWipeAction(
                isAdminAccount = true,
                isOwnerProfileActive = true,
                pinInput = "1234",
                confirmationPhraseInput = "DELETE",
                lockoutRemainingSec = 15L,
                isCurrentlyWiping = false
            )
        )

        assertFalse(
            StoreWipePolicy.canUnlockWipeAction(
                isAdminAccount = true,
                isOwnerProfileActive = true,
                pinInput = "1234",
                confirmationPhraseInput = "DELETE",
                lockoutRemainingSec = 0L,
                isCurrentlyWiping = true
            )
        )
    }

    @Test
    fun `resolveMonotonicWipeEpoch always exceeds prior remote and local epochs`() {
        assertEquals(
            1_000_000L,
            StoreWipePolicy.resolveMonotonicWipeEpoch(
                nowMs = 1_000_000L,
                previousRemoteEpoch = 0L,
                localAppliedEpoch = 0L
            )
        )
        assertEquals(
            5_000_001L,
            StoreWipePolicy.resolveMonotonicWipeEpoch(
                nowMs = 1_000_000L,
                previousRemoteEpoch = 5_000_000L,
                localAppliedEpoch = 2_000_000L
            )
        )
        assertEquals(
            7_000_001L,
            StoreWipePolicy.resolveMonotonicWipeEpoch(
                nowMs = 1_000_000L,
                previousRemoteEpoch = 3_000_000L,
                localAppliedEpoch = 7_000_000L
            )
        )
    }

    @Test
    fun `shouldApplyRemoteWipe triggers strictly on newer positive server epoch`() {
        assertFalse(StoreWipePolicy.shouldApplyRemoteWipe(remoteEpoch = 0L, localAppliedEpoch = 0L))
        assertFalse(StoreWipePolicy.shouldApplyRemoteWipe(remoteEpoch = 100L, localAppliedEpoch = 100L))
        assertFalse(StoreWipePolicy.shouldApplyRemoteWipe(remoteEpoch = 99L, localAppliedEpoch = 100L))
        assertTrue(StoreWipePolicy.shouldApplyRemoteWipe(remoteEpoch = 101L, localAppliedEpoch = 100L))
        assertTrue(StoreWipePolicy.shouldApplyRemoteWipe(remoteEpoch = 500L, localAppliedEpoch = 0L))
    }

    @Test
    fun `computeSyncedIdsToPrune deletes missing synced rows and keeps protected IDs`() {
        val syncedLocal = listOf("p1", "p2", "p3", "held_1", "")
        val remoteIds = setOf("p2")
        val protectedIds = setOf("held_1")

        val toPrune = StoreWipePolicy.computeSyncedIdsToPrune(
            syncedLocalIds = syncedLocal,
            remoteIds = remoteIds,
            protectedIds = protectedIds
        )

        assertEquals(listOf("p1", "p3"), toPrune)
    }

    @Test
    fun `computeSyncedIdsToPrune deletes all non-protected synced IDs on empty server snapshot`() {
        val syncedLocal = listOf("s1", "s2", "held_bill")
        val toPrune = StoreWipePolicy.computeSyncedIdsToPrune(
            syncedLocalIds = syncedLocal,
            remoteIds = emptySet(),
            protectedIds = setOf("held_bill")
        )
        assertEquals(listOf("s1", "s2"), toPrune)
    }
}
