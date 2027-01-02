package com.example.utils

import com.example.data.local.entities.Customer
import com.example.data.local.entities.LedgerEntry
import com.example.data.local.entities.Supplier
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

data class LedgerBalanceSnapshot(
    val balanceBefore: Double,
    val balanceAfter: Double
)

object LedgerCalculator {

    private const val ZERO_EPSILON = 0.005

    private val OPENING_TYPES = setOf(
        "OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT"
    )

    private val CUSTOMER_DEBIT_TYPES = setOf(
        "SALE_CREDIT", "CREDIT_GIVEN", "CREDIT", "REPLACEMENT_DUE", "DUE",
        "OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT",
        "INTEREST", "INTEREST_ACCRUED", "INTEREST_CHARGED"
    )

    private val CUSTOMER_PAYMENT_TYPES = setOf(
        "PAYMENT_RECEIVED", "PAYMENT", "RETURN_REFUND", "CREDIT_REDUCED", "REFUND"
    )

    private val SUPPLIER_DEBIT_TYPES = setOf(
        "PURCHASE_CREDIT", "CREDIT_TAKEN", "PURCHASE_DUE", "DUE",
        "OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT",
        "SUPPLIER_REFUND"
    )

    private val SUPPLIER_PAYMENT_TYPES = setOf(
        "PAYMENT_MADE", "PAYMENT", "PURCHASE_EXTRA_PAID"
    )

    fun toMoneyBigDecimal(value: Double): BigDecimal {
        val safe = if (value.isFinite()) value else 0.0
        return BigDecimal.valueOf(safe).setScale(2, RoundingMode.HALF_UP)
    }

    /**
     * Rounds a monetary amount to 2 decimal places using HALF_UP and normalizes near-zero values to 0.0.
     */
    fun roundMoney(value: Double): Double {
        val bd = toMoneyBigDecimal(value)
        return if (bd.compareTo(BigDecimal.ZERO) == 0 || abs(bd.toDouble()) < ZERO_EPSILON) {
            0.0
        } else {
            bd.toDouble()
        }
    }

    /**
     * Unified 2-decimal money formatter (e.g. "394.80", "0.00", "1250.00").
     */
    fun formatMoney(value: Double): String {
        val rounded = roundMoney(value)
        return String.format(Locale.US, "%.2f", rounded)
    }

    /**
     * Returns true only when the 2-decimal rounded balance is exactly 0.00.
     */
    fun isSettled(balance: Double): Boolean = roundMoney(balance) == 0.0

    fun normalizeZero(value: Double): Double = roundMoney(value)

    fun customerEntryDelta(entry: LedgerEntry): Double {
        val type = entry.type.uppercase(Locale.US)
        return when {
            type == "CREDIT" && (
                entry.note.contains("return", ignoreCase = true) ||
                    entry.note.contains("refund", ignoreCase = true)
                ) -> -entry.amount
            type in CUSTOMER_DEBIT_TYPES -> entry.amount
            type in CUSTOMER_PAYMENT_TYPES -> -entry.amount
            entry.note.contains("credit", ignoreCase = true) ||
                entry.note.contains("due", ignoreCase = true) ||
                entry.note.contains("opening", ignoreCase = true) -> entry.amount
            else -> -entry.amount
        }
    }

    fun supplierEntryDelta(entry: LedgerEntry): Double {
        val type = entry.type.uppercase(Locale.US)
        return when {
            type in SUPPLIER_DEBIT_TYPES -> entry.amount
            type in SUPPLIER_PAYMENT_TYPES -> -entry.amount
            entry.note.contains("purchase", ignoreCase = true) ||
                entry.note.contains("due", ignoreCase = true) ||
                entry.note.contains("opening", ignoreCase = true) -> entry.amount
            else -> -entry.amount
        }
    }

    /**
     * Deterministic sequence rank for entries at the same timestamp / same transaction:
     * 0 = Opening Balance
     * 1 = Purchase Credit / Sale Credit / Due Added (increases balance)
     * 2 = Payment Made / Payment Received / Refund (reduces balance)
     */
    fun entrySequenceRank(entry: LedgerEntry): Int {
        val type = entry.type.uppercase(Locale.US)
        if (type in OPENING_TYPES) return 0
        val isSupplier = entry.partyType.equals("SUPPLIER", ignoreCase = true)
        val delta = if (isSupplier) supplierEntryDelta(entry) else customerEntryDelta(entry)
        return if (delta > 0.0) 1 else 2
    }

    private fun transactionGroupKey(entry: LedgerEntry): String? {
        val partyKey = entry.partyId.ifBlank { entry.partyName.trim().lowercase(Locale.US) }
        val ref = entry.referenceId.trim()
        if (
            ref.isNotEmpty() &&
            !ref.equals("OPENING", ignoreCase = true) &&
            !ref.startsWith("SUP_PAY_") &&
            !ref.startsWith("SUP_REF_") &&
            !ref.startsWith("CUST_PAY_")
        ) {
            return "$partyKey|ref:$ref"
        }
        val id = entry.id
        return when {
            id.startsWith("purch_credit_") -> "$partyKey|purch:${id.removePrefix("purch_credit_")}"
            id.startsWith("purch_pay_") -> "$partyKey|purch:${id.removePrefix("purch_pay_")}"
            else -> null
        }
    }

    private fun buildCanonicalTimestamps(entries: List<LedgerEntry>): Map<String, Long> {
        val minTimeByGroup = HashMap<String, Long>()
        for (entry in entries) {
            val groupKey = transactionGroupKey(entry) ?: continue
            val existing = minTimeByGroup[groupKey]
            if (existing == null || entry.datetime < existing) {
                minTimeByGroup[groupKey] = entry.datetime
            }
        }
        val result = HashMap<String, Long>(entries.size)
        for (entry in entries) {
            val groupKey = transactionGroupKey(entry)
            result[entry.id] = if (groupKey != null) {
                minTimeByGroup[groupKey] ?: entry.datetime
            } else {
                entry.datetime
            }
        }
        return result
    }

    /**
     * Sorts ledger entries chronologically (oldest to newest) for running balance calculation.
     * For entries sharing the same timestamp or transaction bill, applies:
     * Opening Balance (0) -> Purchase/Sale Credit (1) -> Payment Made/Received (2).
     */
    fun sortChronological(entries: List<LedgerEntry>): List<LedgerEntry> {
        if (entries.size <= 1) return entries
        val canonicalTimestamps = buildCanonicalTimestamps(entries)
        return entries.sortedWith(
            compareBy<LedgerEntry>(
                { canonicalTimestamps[it.id] ?: it.datetime },
                { entrySequenceRank(it) },
                { it.datetime },
                { it.id }
            )
        )
    }

    /**
     * Sorts ledger entries for UI display (newest transaction at top).
     * When a Purchase/Sale Credit and a Payment share the same timestamp or bill,
     * the newer step (Payment, rank 2) is placed FIRST (above) so the top row
     * reflects the latest running balance, with the Credit (rank 1) immediately below it.
     */
    fun sortForDisplayDescending(entries: List<LedgerEntry>): List<LedgerEntry> {
        if (entries.size <= 1) return entries
        val canonicalTimestamps = buildCanonicalTimestamps(entries)
        return entries.sortedWith(
            Comparator { a, b ->
                val timeA = canonicalTimestamps[a.id] ?: a.datetime
                val timeB = canonicalTimestamps[b.id] ?: b.datetime
                val timeCmp = timeB.compareTo(timeA) // descending by transaction timestamp
                if (timeCmp != 0) return@Comparator timeCmp

                val rankCmp = entrySequenceRank(b).compareTo(entrySequenceRank(a)) // payment/newer step above credit
                if (rankCmp != 0) return@Comparator rankCmp

                val rawTimeCmp = b.datetime.compareTo(a.datetime)
                if (rawTimeCmp != 0) return@Comparator rawTimeCmp

                b.id.compareTo(a.id)
            }
        )
    }

    /**
     * Calculates the exact live customer credit balance by replaying the provided customer
     * ledger entries (ignoring soft-deleted entries) using 2-decimal BigDecimal arithmetic.
     */
    fun calculateCustomerBalanceForEntries(entries: List<LedgerEntry>): Double {
        var balance = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        val activeEntries = entries.filter { !it.isDeleted }
        for (entry in sortChronological(activeEntries)) {
            balance = balance.add(toMoneyBigDecimal(customerEntryDelta(entry))).setScale(2, RoundingMode.HALF_UP)
        }
        return roundMoney(balance.toDouble())
    }

    /**
     * Returns true if [entry] is an active (non-deleted) customer ledger entry belonging to [customer],
     * matching by customer ID or blank-ID case-insensitive name fallback.
     */
    fun matchesCustomerLedgerEntry(customer: Customer, entry: LedgerEntry): Boolean {
        if (entry.isDeleted) return false
        val isCustomerParty = entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank()
        if (!isCustomerParty) return false
        if (customer.id.isNotBlank() && entry.partyId == customer.id) return true
        val cleanName = customer.name.trim()
        return entry.partyId.isBlank() &&
            cleanName.isNotEmpty() &&
            entry.partyName.trim().equals(cleanName, ignoreCase = true)
    }

    /**
     * Single source of truth for a customer's live balance across cards, dialogs, summaries,
     * aging, counts, and cloud self-repair. Computes from active (non-deleted) ledger entries
     * matching this customer, falling back to the rounded stored balance only when no active
     * ledger entries exist.
     */
    fun computeLiveCustomerBalance(
        customer: Customer,
        allLedgerEntries: List<LedgerEntry>
    ): Double {
        val matchedEntries = allLedgerEntries.filter { matchesCustomerLedgerEntry(customer, it) }
        return if (matchedEntries.isNotEmpty()) {
            calculateCustomerBalanceForEntries(matchedEntries)
        } else {
            roundMoney(customer.balance)
        }
    }

    /**
     * Computes live balances for all customers in a single pass over [allLedgerEntries]
     * using the exact same matching and replay rules as [computeLiveCustomerBalance].
     */
    fun computeLiveCustomerBalances(
        customers: List<Customer>,
        allLedgerEntries: List<LedgerEntry>
    ): Map<String, Double> {
        val byPartyId = HashMap<String, MutableList<LedgerEntry>>()
        val byBlankIdName = HashMap<String, MutableList<LedgerEntry>>()
        for (entry in allLedgerEntries) {
            if (entry.isDeleted) continue
            val isCustomerParty = entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank()
            if (!isCustomerParty) continue
            if (entry.partyId.isNotBlank()) {
                byPartyId.getOrPut(entry.partyId) { mutableListOf() }.add(entry)
            } else {
                val cleanName = entry.partyName.trim().lowercase(Locale.US)
                if (cleanName.isNotEmpty()) {
                    byBlankIdName.getOrPut(cleanName) { mutableListOf() }.add(entry)
                }
            }
        }
        return customers.associate { customer ->
            val idEntries = if (customer.id.isNotBlank()) byPartyId[customer.id].orEmpty() else emptyList()
            val nameEntries = byBlankIdName[customer.name.trim().lowercase(Locale.US)].orEmpty()
            val matchedEntries = when {
                idEntries.isEmpty() -> nameEntries
                nameEntries.isEmpty() -> idEntries
                else -> idEntries + nameEntries
            }
            val balance = if (matchedEntries.isNotEmpty()) {
                calculateCustomerBalanceForEntries(matchedEntries)
            } else {
                roundMoney(customer.balance)
            }
            customer.id to balance
        }
    }

    /**
     * Returns copies of customers that have at least one active ledger entry AND whose stored
     * balance differs from the live ledger balance by more than [tolerance].
     * Zero-entry customers are never flagged so empty/unseeded history cannot wipe balances.
     */
    fun findDriftedCustomerBalances(
        customers: List<Customer>,
        allLedgerEntries: List<LedgerEntry>,
        tolerance: Double = 0.01
    ): List<Customer> {
        val byPartyId = HashMap<String, MutableList<LedgerEntry>>()
        val byBlankIdName = HashMap<String, MutableList<LedgerEntry>>()
        for (entry in allLedgerEntries) {
            if (entry.isDeleted) continue
            val isCustomerParty = entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank()
            if (!isCustomerParty) continue
            if (entry.partyId.isNotBlank()) {
                byPartyId.getOrPut(entry.partyId) { mutableListOf() }.add(entry)
            } else {
                val cleanName = entry.partyName.trim().lowercase(Locale.US)
                if (cleanName.isNotEmpty()) {
                    byBlankIdName.getOrPut(cleanName) { mutableListOf() }.add(entry)
                }
            }
        }
        val drifted = mutableListOf<Customer>()
        for (customer in customers) {
            if (customer.isDeleted || customer.id.isBlank()) continue
            val idEntries = byPartyId[customer.id].orEmpty()
            val nameEntries = byBlankIdName[customer.name.trim().lowercase(Locale.US)].orEmpty()
            val matchedEntries = when {
                idEntries.isEmpty() -> nameEntries
                nameEntries.isEmpty() -> idEntries
                else -> idEntries + nameEntries
            }
            if (matchedEntries.isEmpty()) continue
            val liveBalance = calculateCustomerBalanceForEntries(matchedEntries)
            val storedBalance = roundMoney(customer.balance)
            val drift = toMoneyBigDecimal(liveBalance)
                .subtract(toMoneyBigDecimal(storedBalance))
                .abs()
            if (drift.compareTo(toMoneyBigDecimal(tolerance)) > 0) {
                drifted.add(customer.copy(balance = liveBalance))
            }
        }
        return drifted
    }

    /**
     * Calculates the exact live customer credit balance by replaying the FULL ledger history
     * using 2-decimal BigDecimal arithmetic.
     */
    fun calculateCustomerBalance(customerId: String, ledgerEntries: List<LedgerEntry>): Double {
        val entries = ledgerEntries.filter {
            !it.isDeleted &&
                it.partyId == customerId &&
                (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
        }
        return calculateCustomerBalanceForEntries(entries)
    }

    /**
     * Computes live ledger balances for all customers in a single pass over [ledgerEntries].
     */
    fun calculateAllCustomerBalances(ledgerEntries: List<LedgerEntry>): Map<String, Double> {
        val totals = LinkedHashMap<String, BigDecimal>()
        for (entry in ledgerEntries) {
            if (entry.isDeleted) continue
            val isCustomer = entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank()
            if (!isCustomer || entry.partyId.isBlank()) continue
            val current = totals[entry.partyId] ?: BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
            totals[entry.partyId] = current.add(toMoneyBigDecimal(customerEntryDelta(entry))).setScale(2, RoundingMode.HALF_UP)
        }
        return totals.mapValues { (_, bal) -> roundMoney(bal.toDouble()) }
    }

    /**
     * Computes chronological before-and-after running balances for every entry belonging
     * to a customer across their full unfiltered history.
     */
    fun calculateCustomerRunningBalances(
        customerId: String,
        ledgerEntries: List<LedgerEntry>
    ): Map<String, LedgerBalanceSnapshot> {
        val chronological = sortChronological(
            ledgerEntries.filter {
                !it.isDeleted &&
                    it.partyId == customerId &&
                    (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
            }
        )

        val snapshots = LinkedHashMap<String, LedgerBalanceSnapshot>(chronological.size)
        var running = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        for (entry in chronological) {
            val before = roundMoney(running.toDouble())
            running = running.add(toMoneyBigDecimal(customerEntryDelta(entry))).setScale(2, RoundingMode.HALF_UP)
            val after = roundMoney(running.toDouble())
            snapshots[entry.id] = LedgerBalanceSnapshot(
                balanceBefore = before,
                balanceAfter = after
            )
        }
        return snapshots
    }

    /**
     * Calculates the exact live supplier payable balance by replaying the provided supplier
     * ledger entries (ignoring soft-deleted entries) using 2-decimal BigDecimal arithmetic.
     */
    fun calculateSupplierBalanceForEntries(entries: List<LedgerEntry>): Double {
        var balance = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        val activeEntries = entries.filter { !it.isDeleted }
        for (entry in sortChronological(activeEntries)) {
            balance = balance.add(toMoneyBigDecimal(supplierEntryDelta(entry))).setScale(2, RoundingMode.HALF_UP)
        }
        return roundMoney(balance.toDouble())
    }

    /**
     * Calculates the exact live supplier payable balance by replaying the FULL ledger history
     * using 2-decimal BigDecimal arithmetic.
     */
    fun calculateSupplierBalance(supplierId: String, ledgerEntries: List<LedgerEntry>): Double {
        val entries = ledgerEntries.filter {
            !it.isDeleted &&
                it.partyId == supplierId &&
                (it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank())
        }
        return calculateSupplierBalanceForEntries(entries)
    }

    /**
     * Computes chronological before-and-after running balances for every entry belonging
     * to a supplier across their full unfiltered history.
     */
    fun calculateSupplierRunningBalances(
        supplierId: String,
        ledgerEntries: List<LedgerEntry>
    ): Map<String, LedgerBalanceSnapshot> {
        val chronological = sortChronological(
            ledgerEntries.filter {
                !it.isDeleted &&
                    it.partyId == supplierId &&
                    (it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank())
            }
        )

        val snapshots = LinkedHashMap<String, LedgerBalanceSnapshot>(chronological.size)
        var running = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        for (entry in chronological) {
            val before = roundMoney(running.toDouble())
            running = running.add(toMoneyBigDecimal(supplierEntryDelta(entry))).setScale(2, RoundingMode.HALF_UP)
            val after = roundMoney(running.toDouble())
            snapshots[entry.id] = LedgerBalanceSnapshot(
                balanceBefore = before,
                balanceAfter = after
            )
        }
        return snapshots
    }

    /**
     * Computes chronological before-and-after running balances per party across a mixed list
     * of customer and supplier ledger entries (used by the global Khata History feed).
     */
    fun calculateAllPartyRunningBalances(
        ledgerEntries: List<LedgerEntry>
    ): Map<String, LedgerBalanceSnapshot> {
        val activeEntries = ledgerEntries.filter { !it.isDeleted }
        val groupedByParty = activeEntries.groupBy { entry ->
            val isSupplier = entry.partyType.equals("SUPPLIER", ignoreCase = true)
            val partyKey = entry.partyId.ifBlank { entry.partyName.trim().lowercase(Locale.US) }
            isSupplier to partyKey
        }

        val snapshots = LinkedHashMap<String, LedgerBalanceSnapshot>(activeEntries.size)
        for ((partyDescriptor, partyEntries) in groupedByParty) {
            val isSupplier = partyDescriptor.first
            val chronological = sortChronological(partyEntries)
            var running = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
            for (entry in chronological) {
                val before = roundMoney(running.toDouble())
                val delta = if (isSupplier) supplierEntryDelta(entry) else customerEntryDelta(entry)
                running = running.add(toMoneyBigDecimal(delta)).setScale(2, RoundingMode.HALF_UP)
                val after = roundMoney(running.toDouble())
                snapshots[entry.id] = LedgerBalanceSnapshot(
                    balanceBefore = before,
                    balanceAfter = after
                )
            }
        }
        return snapshots
    }

    /**
     * Returns a customer copy with its balance recalculated from the full ledger history.
     */
    fun reconcileCustomer(customer: Customer, ledgerEntries: List<LedgerEntry>): Customer {
        val trueBalance = calculateCustomerBalance(customer.id, ledgerEntries)
        return customer.copy(balance = trueBalance)
    }

    /**
     * Returns a supplier copy with its balance recalculated from the full ledger history.
     */
    fun reconcileSupplier(supplier: Supplier, ledgerEntries: List<LedgerEntry>): Supplier {
        val trueBalance = calculateSupplierBalance(supplier.id, ledgerEntries)
        return supplier.copy(balance = trueBalance)
    }
}
