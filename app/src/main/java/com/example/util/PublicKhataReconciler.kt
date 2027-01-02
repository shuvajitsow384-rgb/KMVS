package com.example.util

import com.example.data.model.LedgerEntry
import kotlin.math.abs

data class PublicLedgerCloudDoc(
    val id: String,
    val amount: Double = 0.0,
    val type: String = "",
    val datetime: Long = 0L,
    val note: String = "",
    val referenceId: String = "",
    val isDeleted: Boolean = false,
    val hasMirrorDetails: Boolean = false
)

data class PublicKhataReconcilePlan(
    val entriesToUpsert: List<LedgerEntry> = emptyList(),
    val entryIdsToDelete: Set<String> = emptySet(),
    val recomputedBalance: Double = 0.0,
    val shouldUpdateCustomerBalance: Boolean = false
) {
    val hasMutations: Boolean
        get() = entriesToUpsert.isNotEmpty() || entryIdsToDelete.isNotEmpty() || shouldUpdateCustomerBalance
}

/**
 * Pure JVM planner that diffs a customer's complete local Room ledger against
 * `customers/{customerId}/public_ledger` on Firestore.
 *
 * Safety invariants:
 * - Upserts ALL active local customer entries (POS credit sales, manual credits,
 *   opening dues, payments, returns) missing or stale on `public_ledger`, and
 *   restores/enriches missing `mirrorDetails` (items, bill number, payment mode).
 * - Deletes `public_ledger` docs ONLY for entries that are soft-deleted locally
 *   or already flagged `isDeleted = true` on cloud, so active entries created by
 *   a companion device are never accidentally deleted before pulling.
 */
object PublicKhataReconciler {

    fun isCustomerEntryForId(entry: LedgerEntry, customerId: String): Boolean {
        if (customerId.isBlank() || entry.id.isBlank()) return false
        if (entry.partyId != customerId) return false
        return !entry.partyType.equals("SUPPLIER", ignoreCase = true)
    }

    fun computeReconcilePlan(
        customerId: String,
        currentCustomerBalance: Double,
        allLocalCustomerEntries: List<LedgerEntry>,
        cloudPublicDocsById: Map<String, PublicLedgerCloudDoc>,
        mirrorDetailsByEntryId: Map<String, KhataMirrorDetails>
    ): PublicKhataReconcilePlan {
        val matching = allLocalCustomerEntries.filter { isCustomerEntryForId(it, customerId) }
        val activeLocal = matching
            .filter { !it.isDeleted }
            .sortedWith(compareBy<LedgerEntry> { it.datetime }.thenBy { it.id })
        val activeLocalIds = activeLocal.map { it.id }.toSet()
        val deletedLocalIds = matching.filter { it.isDeleted }.map { it.id }.toSet()

        val entriesToUpsert = mutableListOf<LedgerEntry>()
        for (entry in activeLocal) {
            val cloud = cloudPublicDocsById[entry.id]
            val localMirror = mirrorDetailsByEntryId[entry.id]
            val needsUpsert = when {
                cloud == null -> true
                cloud.isDeleted -> true
                abs(cloud.amount - entry.amount) > 0.005 -> true
                !cloud.type.equals(entry.type.trim().ifBlank { "DEBIT" }, ignoreCase = true) -> true
                cloud.datetime != entry.datetime -> true
                cloud.note.trim() != entry.note.trim() -> true
                cloud.referenceId.trim() != entry.referenceId.trim() -> true
                !cloud.hasMirrorDetails && (localMirror?.hasAnyDetail == true) -> true
                else -> false
            }
            if (needsUpsert) {
                entriesToUpsert.add(entry)
            }
        }

        val entryIdsToDelete = linkedSetOf<String>()
        for ((cloudId, cloudDoc) in cloudPublicDocsById) {
            if (cloudId in deletedLocalIds) {
                entryIdsToDelete.add(cloudId)
            } else if (cloudDoc.isDeleted && cloudId !in activeLocalIds) {
                entryIdsToDelete.add(cloudId)
            }
        }

        // Include any extra non-deleted server entries created on another device when checking balance parity
        val extraActiveCloudEntries = cloudPublicDocsById.values
            .filter { !it.isDeleted && it.id !in activeLocalIds && it.id !in deletedLocalIds }
            .map { cloud ->
                LedgerEntry(
                    id = cloud.id,
                    partyType = "CUSTOMER",
                    partyId = customerId,
                    partyName = "",
                    type = cloud.type,
                    amount = cloud.amount,
                    datetime = cloud.datetime,
                    note = cloud.note,
                    referenceId = cloud.referenceId,
                    isDeleted = false
                )
            }

        val combinedActiveForBalance = activeLocal + extraActiveCloudEntries
        val recomputedBalance = LedgerCalculator.calculateCustomerBalance(customerId, combinedActiveForBalance)
        val shouldUpdateCustomerBalance = abs(currentCustomerBalance - recomputedBalance) > 0.005

        return PublicKhataReconcilePlan(
            entriesToUpsert = entriesToUpsert,
            entryIdsToDelete = entryIdsToDelete,
            recomputedBalance = recomputedBalance,
            shouldUpdateCustomerBalance = shouldUpdateCustomerBalance
        )
    }
}
