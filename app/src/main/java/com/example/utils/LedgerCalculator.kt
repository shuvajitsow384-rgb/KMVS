package com.example.utils

import com.example.data.local.entities.Customer
import com.example.data.local.entities.LedgerEntry
import com.example.data.local.entities.Supplier
import java.util.Locale
import kotlin.math.abs

data class LedgerBalanceSnapshot(
    val balanceBefore: Double,
    val balanceAfter: Double
)

object LedgerCalculator {

    private const val ZERO_EPSILON = 0.005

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
        "OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT"
    )

    private val SUPPLIER_PAYMENT_TYPES = setOf(
        "PAYMENT_MADE", "PAYMENT", "PURCHASE_EXTRA_PAID"
    )

    fun normalizeZero(value: Double): Double = if (abs(value) < ZERO_EPSILON) 0.0 else value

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
     * Calculates the exact live customer credit balance by replaying the FULL ledger history.
     * Positive balance (> 0) means the customer owes money (Due/Baki).
     * Zero or negative balance (<= 0) means the customer is settled or has advance credit.
     */
    fun calculateCustomerBalance(customerId: String, ledgerEntries: List<LedgerEntry>): Double {
        val entries = ledgerEntries.filter {
            it.partyId == customerId && (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
        }
        var balance = 0.0
        for (entry in entries) {
            balance += customerEntryDelta(entry)
        }
        return normalizeZero(balance)
    }

    /**
     * Computes chronological before-and-after running balances for every entry belonging
     * to a customer across their full unfiltered history.
     */
    fun calculateCustomerRunningBalances(
        customerId: String,
        ledgerEntries: List<LedgerEntry>
    ): Map<String, LedgerBalanceSnapshot> {
        val chronological = ledgerEntries
            .filter {
                it.partyId == customerId && (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
            }
            .sortedWith(compareBy<LedgerEntry>({ it.datetime }, { it.id }))

        val snapshots = LinkedHashMap<String, LedgerBalanceSnapshot>(chronological.size)
        var running = 0.0
        for (entry in chronological) {
            val before = normalizeZero(running)
            running += customerEntryDelta(entry)
            val after = normalizeZero(running)
            snapshots[entry.id] = LedgerBalanceSnapshot(
                balanceBefore = before,
                balanceAfter = after
            )
        }
        return snapshots
    }

    /**
     * Calculates the exact live supplier payable balance by replaying the FULL ledger history.
     * Positive balance (> 0) means the store owes money to the supplier (Payable).
     * Zero or negative balance (<= 0) means settled or advance paid.
     */
    fun calculateSupplierBalance(supplierId: String, ledgerEntries: List<LedgerEntry>): Double {
        val entries = ledgerEntries.filter {
            it.partyId == supplierId && (it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank())
        }
        var balance = 0.0
        for (entry in entries) {
            balance += supplierEntryDelta(entry)
        }
        return normalizeZero(balance)
    }

    /**
     * Computes chronological before-and-after running balances for every entry belonging
     * to a supplier across their full unfiltered history.
     */
    fun calculateSupplierRunningBalances(
        supplierId: String,
        ledgerEntries: List<LedgerEntry>
    ): Map<String, LedgerBalanceSnapshot> {
        val chronological = ledgerEntries
            .filter {
                it.partyId == supplierId && (it.partyType.equals("SUPPLIER", ignoreCase = true) || it.partyType.isBlank())
            }
            .sortedWith(compareBy<LedgerEntry>({ it.datetime }, { it.id }))

        val snapshots = LinkedHashMap<String, LedgerBalanceSnapshot>(chronological.size)
        var running = 0.0
        for (entry in chronological) {
            val before = normalizeZero(running)
            running += supplierEntryDelta(entry)
            val after = normalizeZero(running)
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
        val groupedByParty = ledgerEntries.groupBy { entry ->
            val isSupplier = entry.partyType.equals("SUPPLIER", ignoreCase = true)
            val partyKey = entry.partyId.ifBlank { entry.partyName.trim().lowercase(Locale.US) }
            isSupplier to partyKey
        }

        val snapshots = LinkedHashMap<String, LedgerBalanceSnapshot>(ledgerEntries.size)
        for ((partyDescriptor, partyEntries) in groupedByParty) {
            val isSupplier = partyDescriptor.first
            val chronological = partyEntries.sortedWith(compareBy<LedgerEntry>({ it.datetime }, { it.id }))
            var running = 0.0
            for (entry in chronological) {
                val before = normalizeZero(running)
                running += if (isSupplier) supplierEntryDelta(entry) else customerEntryDelta(entry)
                val after = normalizeZero(running)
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
