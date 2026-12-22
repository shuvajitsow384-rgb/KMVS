package com.example.util

/**
 * Pure Kotlin policy & validation constants for full store operational data wipe.
 * Keeps preserved vs. wiped entities and confirmation gate rules centralized and unit-testable.
 */
object StoreWipePolicy {
    const val CONFIRM_PHRASE = "DELETE"

    /**
     * Core Firestore top-level business collections that MUST be cleared for a complete wipe.
     * Any failure (offline, permission denied) on these collections aborts the wipe before touching Room.
     */
    val CORE_FIRESTORE_COLLECTIONS: List<String> = listOf(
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
        "order_refs",
        "cash_register_closings",
        "cash_drawer_movements",
        "reward_coupons",
        "loyalty_transactions",
        "stock_transfers",
        "shop2_payments",
        "shop2_shortages",
        "shop2_charges"
    )

    /**
     * Optional/legacy business collections cleaned up best-effort (ignored if rules restrict unconfigured tables).
     */
    val OPTIONAL_FIRESTORE_COLLECTIONS: List<String> = listOf(
        "offers",
        "financial_reports"
    )

    /**
     * Customer subcollections deleted before deleting parent `customers` documents.
     */
    val CUSTOMER_SUBCOLLECTIONS: List<String> = listOf(
        "public_ledger",
        "payment_claims"
    )

    /**
     * Collections intentionally preserved across a business-data wipe so login, staff,
     * store profile, and off-site backups remain intact.
     */
    val PRESERVED_FIRESTORE_COLLECTIONS: Set<String> = setOf(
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

    fun isConfirmationPhraseValid(input: String): Boolean {
        return input.trim() == CONFIRM_PHRASE
    }

    fun isPinFormatReady(pinInput: String): Boolean {
        val clean = pinInput.trim()
        return clean.length >= 4 && clean.all(Char::isDigit)
    }

    fun canUnlockWipeAction(
        isAdminAccount: Boolean,
        isOwnerProfileActive: Boolean,
        pinInput: String,
        confirmationPhraseInput: String,
        lockoutRemainingSec: Long,
        isCurrentlyWiping: Boolean
    ): Boolean {
        if (!isAdminAccount || !isOwnerProfileActive) return false
        if (lockoutRemainingSec > 0L || isCurrentlyWiping) return false
        return isPinFormatReady(pinInput) && isConfirmationPhraseValid(confirmationPhraseInput)
    }

    /**
     * Computes a strictly monotonic cloud wipe epoch so consecutive wipes or clock skew
     * between devices still produce a newer epoch than any previously seen value.
     */
    fun resolveMonotonicWipeEpoch(
        nowMs: Long,
        previousRemoteEpoch: Long,
        localAppliedEpoch: Long
    ): Long {
        val floor = maxOf(previousRemoteEpoch, localAppliedEpoch)
        return maxOf(nowMs, floor + 1L)
    }

    /**
     * Returns true when the server's wipe epoch is strictly newer than the last wipe
     * epoch already applied on this device.
     */
    fun shouldApplyRemoteWipe(
        remoteEpoch: Long,
        localAppliedEpoch: Long
    ): Boolean {
        return remoteEpoch > 0L && remoteEpoch > localAppliedEpoch
    }

    /**
     * Computes synced local IDs absent from an authoritative server snapshot while
     * preserving any explicitly protected IDs (such as held bills or embedded items).
     */
    fun computeSyncedIdsToPrune(
        syncedLocalIds: Collection<String>,
        remoteIds: Set<String>,
        protectedIds: Set<String> = emptySet()
    ): List<String> {
        if (syncedLocalIds.isEmpty()) return emptyList()
        return syncedLocalIds.filter { id ->
            id.isNotBlank() && id !in remoteIds && id !in protectedIds
        }
    }
}
