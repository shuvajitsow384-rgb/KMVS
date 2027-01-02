package com.example.data.sync

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.Supplier
import java.util.Locale

/**
 * Pure Kotlin reconciliation rules for Customer Khata and Supplier Payment sync between
 * companion phones and the store tablet:
 * - Preserves `PhoneOldRecordGuard` for untouched pre-migration rows so stale records never
 *   re-upload.
 * - Surgically allows an existing guarded customer or supplier balance to sync strictly when
 *   it has a new unblocked (post-snapshot) local ledger entry waiting to upload.
 * - Allows Pull from Cloud to refresh strictly stale guarded rows while never overwriting
 *   any real unsynced phone-entered payment.
 */
object KhataSyncReconciler {

    enum class MissingReason {
        PENDING_UNUPLOADED,
        MISSING_IN_CLOUD_SYNCED,
        MISSING_IN_CLOUD_GUARDED
    }

    data class PendingPartyEntry(
        val entry: LedgerEntry,
        val partyName: String,
        val isSupplier: Boolean,
        val currentPartyBalance: Double,
        val missingReason: MissingReason = MissingReason.PENDING_UNUPLOADED
    )

    data class KhataSyncReport(
        val checkedAtMs: Long = 0L,
        val isCloudCheckDone: Boolean = false,
        val waitingEntries: List<PendingPartyEntry> = emptyList(),
        val cloudOnlyCount: Int = 0,
        val deletedOnCloudCount: Int = 0,
        val staleGuardedCustomersCount: Int = 0,
        val staleGuardedSuppliersCount: Int = 0,
        val staleGuardedLedgersCount: Int = 0,
        val errorMessage: String? = null
    ) {
        val customerWaitingEntries: List<PendingPartyEntry>
            get() = waitingEntries.filter { !it.isSupplier }

        val supplierWaitingEntries: List<PendingPartyEntry>
            get() = waitingEntries.filter { it.isSupplier }

        val customerWaitingAmount: Double
            get() = customerWaitingEntries.sumOf { kotlin.math.abs(it.entry.amount) }

        val supplierWaitingAmount: Double
            get() = supplierWaitingEntries.sumOf { kotlin.math.abs(it.entry.amount) }

        val totalWaitingCount: Int
            get() = waitingEntries.size
    }

    data class ActivePartyIds(
        val customerIds: Set<String> = emptySet(),
        val supplierIds: Set<String> = emptySet()
    )

    fun isSupplierEntry(entry: LedgerEntry): Boolean {
        return entry.partyType.trim().equals("SUPPLIER", ignoreCase = true)
    }

    /**
     * Finds customer and supplier IDs that have at least one active (non-deleted),
     * unblocked local `needsSync = true` ledger entry created after the phone migration snapshot.
     */
    fun findActivePostSnapshotPartyIds(
        pendingLedgerEntries: List<LedgerEntry>,
        blockedLedgerIds: Set<String>
    ): ActivePartyIds {
        val customerIds = LinkedHashSet<String>()
        val supplierIds = LinkedHashSet<String>()
        for (entry in pendingLedgerEntries) {
            if (entry.isDeleted || !entry.needsSync) continue
            val partyId = entry.partyId.trim()
            if (partyId.isEmpty()) continue
            if (entry.id.trim() in blockedLedgerIds) continue
            if (isSupplierEntry(entry)) {
                supplierIds.add(partyId)
            } else {
                customerIds.add(partyId)
            }
        }
        return ActivePartyIds(
            customerIds = customerIds,
            supplierIds = supplierIds
        )
    }

    /**
     * Allows a customer balance doc to upload on a guarded phone if either the customer ID
     * is NOT in the pre-migration snapshot OR it has a new unblocked phone-entered ledger entry.
     */
    fun filterCustomersForUpload(
        pendingCustomers: List<Customer>,
        blockedCustomerIds: Set<String>,
        activeCustomerIds: Set<String>
    ): List<Customer> {
        return pendingCustomers.filter { cust ->
            cust.id !in blockedCustomerIds || cust.id in activeCustomerIds
        }
    }

    /**
     * Allows a supplier balance doc to upload on a guarded phone if either the supplier ID
     * is NOT in the pre-migration snapshot OR it has a new unblocked phone-entered ledger entry.
     */
    fun filterSuppliersForUpload(
        pendingSuppliers: List<Supplier>,
        blockedSupplierIds: Set<String>,
        activeSupplierIds: Set<String>
    ): List<Supplier> {
        return pendingSuppliers.filter { sup ->
            sup.id !in blockedSupplierIds || sup.id in activeSupplierIds
        }
    }

    /**
     * Determines whether an authoritative server row may overwrite a local Room row during sync:
     * - Never overwrite from Firestore cache or over a pending local soft-delete.
     * - Always update already-synced local rows (`!localNeedsSync`).
     * - For pending local rows (`localNeedsSync == true`), overwrite strictly when the row is
     *   a stale pre-migration guarded record with NO newer unblocked local ledger entry.
     */
    fun shouldOverwriteLocalDuringServerPull(
        localNeedsSync: Boolean,
        localIsDeleted: Boolean,
        isFromCache: Boolean,
        isBlockedByPhoneGuard: Boolean,
        hasActiveNewLocalEntry: Boolean
    ): Boolean {
        if (isFromCache || localIsDeleted) return false
        if (!localNeedsSync) return true
        return isBlockedByPhoneGuard && !hasActiveNewLocalEntry
    }

    /**
     * Builds the Khata & Supplier sync report comparing local unblocked pending ledger entries
     * against cloud ledger IDs (when available) while keeping stale guarded pre-migration rows
     * separated from real new phone-entered payments.
     */
    fun buildKhataSyncReport(
        localPendingLedgers: List<LedgerEntry>,
        customersById: Map<String, Customer>,
        suppliersById: Map<String, Supplier>,
        blockedLedgerIds: Set<String>,
        blockedCustomerIds: Set<String> = emptySet(),
        blockedSupplierIds: Set<String> = emptySet(),
        localPendingCustomers: List<Customer> = emptyList(),
        localPendingSuppliers: List<Supplier> = emptyList(),
        cloudActiveLedgerIds: Set<String>? = null,
        cloudDeletedLedgerIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        isCloudCheckDone: Boolean = cloudActiveLedgerIds != null,
        errorMessage: String? = null
    ): KhataSyncReport {
        val unblockedPending = localPendingLedgers
            .filter { !it.isDeleted && it.needsSync && it.id.trim() !in blockedLedgerIds }
            .sortedByDescending { it.datetime }

        val activePartyIds = findActivePostSnapshotPartyIds(localPendingLedgers, blockedLedgerIds)

        val waiting = unblockedPending.filter { entry ->
            if (isCloudCheckDone && cloudActiveLedgerIds != null) {
                entry.id !in cloudActiveLedgerIds && entry.id !in cloudDeletedLedgerIds
            } else {
                true
            }
        }.map { entry ->
            val supplierRow = isSupplierEntry(entry)
            val resolvedName = if (supplierRow) {
                suppliersById[entry.partyId]?.name?.ifBlank { entry.partyName } ?: entry.partyName
            } else {
                customersById[entry.partyId]?.name?.ifBlank { entry.partyName } ?: entry.partyName
            }.ifBlank { if (supplierRow) "Supplier" else "Customer" }

            val currentBalance = if (supplierRow) {
                suppliersById[entry.partyId]?.balance ?: 0.0
            } else {
                customersById[entry.partyId]?.balance ?: 0.0
            }

            PendingPartyEntry(
                entry = entry,
                partyName = resolvedName,
                isSupplier = supplierRow,
                currentPartyBalance = currentBalance
            )
        }

        val staleLedgers = localPendingLedgers.count {
            !it.isDeleted && it.needsSync && it.id.trim() in blockedLedgerIds
        }
        val staleCustomers = localPendingCustomers.count {
            !it.isDeleted && it.needsSync && it.id.trim() in blockedCustomerIds && it.id !in activePartyIds.customerIds
        }
        val staleSuppliers = localPendingSuppliers.count {
            it.needsSync && it.id.trim() in blockedSupplierIds && it.id !in activePartyIds.supplierIds
        }

        return KhataSyncReport(
            checkedAtMs = nowMs,
            isCloudCheckDone = isCloudCheckDone,
            waitingEntries = waiting,
            staleGuardedCustomersCount = staleCustomers,
            staleGuardedSuppliersCount = staleSuppliers,
            staleGuardedLedgersCount = staleLedgers,
            errorMessage = errorMessage
        )
    }

    /**
     * Full Phone-vs-Cloud ledger diff comparing ALL active local customer & supplier ledger rows
     * (regardless of `needsSync` or `PhoneOldRecordGuard`) against authoritative server IDs.
     * Detects silent missing entries (e.g., a ₹250 supplier payment marked synced locally or
     * trapped in the migration guard list) as well as cloud-only and cloud-deleted entries.
     */
    fun buildFullServerDiffReport(
        allLocalLedgers: List<LedgerEntry>,
        customersById: Map<String, Customer>,
        suppliersById: Map<String, Supplier>,
        blockedLedgerIds: Set<String>,
        cloudActiveLedgerIds: Set<String>,
        cloudDeletedLedgerIds: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ): KhataSyncReport {
        val activeLocal = allLocalLedgers.filter { !it.isDeleted }
        val activeLocalIds = activeLocal.map { it.id.trim() }.filter { it.isNotEmpty() }.toSet()

        val waiting = activeLocal
            .filter { entry ->
                val id = entry.id.trim()
                id.isNotEmpty() && id !in cloudActiveLedgerIds && id !in cloudDeletedLedgerIds
            }
            .sortedByDescending { it.datetime }
            .map { entry ->
                val supplierRow = isSupplierEntry(entry)
                val resolvedName = if (supplierRow) {
                    suppliersById[entry.partyId]?.name?.ifBlank { entry.partyName } ?: entry.partyName
                } else {
                    customersById[entry.partyId]?.name?.ifBlank { entry.partyName } ?: entry.partyName
                }.ifBlank { if (supplierRow) "Supplier" else "Customer" }

                val currentBalance = if (supplierRow) {
                    suppliersById[entry.partyId]?.balance ?: 0.0
                } else {
                    customersById[entry.partyId]?.balance ?: 0.0
                }

                val reason = when {
                    entry.id.trim() in blockedLedgerIds -> MissingReason.MISSING_IN_CLOUD_GUARDED
                    entry.needsSync -> MissingReason.PENDING_UNUPLOADED
                    else -> MissingReason.MISSING_IN_CLOUD_SYNCED
                }

                PendingPartyEntry(
                    entry = entry,
                    partyName = resolvedName,
                    isSupplier = supplierRow,
                    currentPartyBalance = currentBalance,
                    missingReason = reason
                )
            }

        val deletedOnCloud = activeLocal.count { it.id.trim() in cloudDeletedLedgerIds }
        val cloudOnly = cloudActiveLedgerIds.count { it.trim().isNotEmpty() && it.trim() !in activeLocalIds }
        val guardedMissing = waiting.count { it.missingReason == MissingReason.MISSING_IN_CLOUD_GUARDED }

        return KhataSyncReport(
            checkedAtMs = nowMs,
            isCloudCheckDone = true,
            waitingEntries = waiting,
            cloudOnlyCount = cloudOnly,
            deletedOnCloudCount = deletedOnCloud,
            staleGuardedLedgersCount = guardedMissing,
            errorMessage = null
        )
    }

    /**
     * Filters requested ledger entry IDs strictly to active, verified-absent server entries so
     * manual upload can never duplicate an existing cloud row or resurrect a deleted entry.
     * When [allowVerifiedMissingGuarded] is true (after an authoritative server ID check),
     * entries missing on cloud may be uploaded even if flagged in the old phone snapshot.
     */
    fun selectSafeLedgerEntriesToUpload(
        requestedEntryIds: Collection<String>,
        localLedgers: List<LedgerEntry>,
        blockedLedgerIds: Set<String>,
        cloudActiveLedgerIds: Set<String>,
        cloudDeletedLedgerIds: Set<String>,
        allowVerifiedMissingGuarded: Boolean = false
    ): List<LedgerEntry> {
        val allowedIds = requestedEntryIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (allowedIds.isEmpty()) return emptyList()
        return localLedgers
            .filter { !it.isDeleted && it.id.trim() in allowedIds }
            .filter { allowVerifiedMissingGuarded || it.id.trim() !in blockedLedgerIds }
            .filter { it.id !in cloudActiveLedgerIds && it.id !in cloudDeletedLedgerIds }
            .sortedBy { it.datetime }
    }

    fun formatMissingReasonLabel(reason: MissingReason, isBn: Boolean): String = when (reason) {
        MissingReason.PENDING_UNUPLOADED -> if (isBn) "আপলোড বাকি" else "Pending upload"
        MissingReason.MISSING_IN_CLOUD_SYNCED -> if (isBn) "ক্লাউডে নেই" else "Missing on cloud"
        MissingReason.MISSING_IN_CLOUD_GUARDED -> if (isBn) "গার্ডে আটকে ছিল" else "Guarded • Missing"
    }

    /**
     * Formats a compact label for a ledger entry type in the Khata Sync Check banner.
     */
    fun formatEntryTypeLabel(entry: LedgerEntry, isBn: Boolean): String {
        val t = entry.type.trim().uppercase(Locale.US)
        return when (t) {
            "PAYMENT" -> if (isBn) "গ্রাহক পেমেন্ট" else "Customer Payment"
            "CREDIT_GIVEN", "SALE_CREDIT" -> if (isBn) "বাকি দেওয়া" else "Credit Added"
            "UDHAR_GIVEN" -> if (isBn) "নগদ ধার" else "Cash Loan"
            "PAYMENT_MADE" -> if (isBn) "মহাজন পেমেন্ট" else "Supplier Payment"
            "PURCHASE_CREDIT" -> if (isBn) "মহাজন বাকি" else "Supplier Credit"
            "SUPPLIER_REFUND" -> if (isBn) "সাপ্লায়ার রিফান্ড" else "Supplier Refund"
            else -> t.replace('_', ' ').lowercase(Locale.US).replaceFirstChar { it.uppercase() }
        }
    }
}
