package com.example.util

import com.example.data.model.CashLedgerEntry
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

enum class CashPocket(val key: String) {
    DRAWER("DRAWER"),
    RESERVE("RESERVE"),
    BANK("BANK");

    companion object {
        fun fromKey(raw: String?): CashPocket {
            val norm = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            return entries.firstOrNull { it.key == norm } ?: DRAWER
        }

        fun fromKeyOrNull(raw: String?): CashPocket? {
            val norm = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            return entries.firstOrNull { it.key == norm }
        }
    }
}

enum class LedgerDirection(val key: String) {
    IN("IN"),
    OUT("OUT")
}

enum class SupplierCashSource(val key: String) {
    DRAWER("DRAWER"),
    RESERVE("RESERVE");

    fun label(isBn: Boolean): String = when (this) {
        DRAWER -> if (isBn) "গাল্লা ড্রয়ার" else "Drawer"
        RESERVE -> if (isBn) "রিজার্ভ ক্যাশ" else "Reserve"
    }

    companion object {
        fun fromKeyOrNull(raw: String?): SupplierCashSource? {
            val norm = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            return entries.firstOrNull { it.key == norm }
        }
    }
}

enum class CustomerCreditCashSource(val key: String) {
    DRAWER("DRAWER"),
    RESERVE("RESERVE"),
    NONE("NONE");

    fun label(isBn: Boolean): String = when (this) {
        DRAWER -> if (isBn) "গাল্লা (ড্রয়ার)" else "Galla (Drawer)"
        RESERVE -> if (isBn) "রিজার্ভ" else "Reserve"
        NONE -> if (isBn) "নগদ দেওয়া হয়নি (মাল / পুরানো বাকি)" else "No cash given (goods/old due)"
    }

    fun shortLabel(isBn: Boolean): String = when (this) {
        DRAWER -> if (isBn) "গাল্লা" else "Galla"
        RESERVE -> if (isBn) "রিজার্ভ" else "Reserve"
        NONE -> if (isBn) "নগদ নয়" else "No cash"
    }

    companion object {
        fun fromKeyOrNull(raw: String?): CustomerCreditCashSource? {
            val norm = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            return entries.firstOrNull { it.key == norm }
        }
    }
}

enum class VarianceReason(
    val key: String,
    val labelEn: String,
    val labelBn: String,
    val isExplainedAsCashIn: Boolean
) {
    BANK_WITHDRAWAL("BANK_WITHDRAWAL", "Bank withdrawal", "ব্যাংক থেকে তোলা", isExplainedAsCashIn = true),
    OWNER_ADDED_CASH("OWNER_ADDED_CASH", "Owner added cash", "মালিক নগদ দিয়েছেন", isExplainedAsCashIn = true),
    SALE_NOT_RECORDED("SALE_NOT_RECORDED", "Sale not recorded", "বিক্রি লেখা হয়নি", isExplainedAsCashIn = false),
    COUNTING_MISTAKE("COUNTING_MISTAKE", "Counting mistake", "গুনতে ভুল", isExplainedAsCashIn = false),
    OTHER("OTHER", "Other", "অন্যান্য", isExplainedAsCashIn = false);

    fun label(isBn: Boolean): String = if (isBn) labelBn else labelEn

    companion object {
        fun availableFor(rawVariance: Double): List<VarianceReason> =
            if (rawVariance < -0.50) {
                entries.filter { !it.isExplainedAsCashIn }
            } else {
                entries.toList()
            }

        fun fromKeyOrNull(raw: String?): VarianceReason? {
            val clean = raw?.trim().orEmpty()
            if (clean.isBlank()) return null
            val norm = clean.uppercase(Locale.ROOT)
            return entries.firstOrNull {
                it.key == norm ||
                    it.labelEn.equals(clean, ignoreCase = true) ||
                    (norm == "OWNER_ADDED" && it == OWNER_ADDED_CASH)
            }
        }

        fun displayLabel(raw: String?, isBn: Boolean): String {
            val clean = raw?.trim().orEmpty()
            if (clean.isBlank()) return ""
            return fromKeyOrNull(clean)?.label(isBn) ?: clean
        }
    }
}

/**
 * Deterministic ID builders for `cash_ledger` entries so rapid double-taps, offline queues,
 * and background retries overwrite the exact same document rather than creating duplicates.
 */
object CashLedgerIds {
    private fun clean(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "unknown" }

    fun openingBalance(pocket: CashPocket): String =
        "opening_${pocket.key.lowercase(Locale.ROOT)}"

    fun adjustment(adjustmentId: String): String =
        "adj_${clean(adjustmentId)}"

    fun closingToReserveOut(closingId: String): String =
        "close_res_out_${clean(closingId)}"

    fun closingToReserveIn(closingId: String): String =
        "close_res_in_${clean(closingId)}"

    fun closingDifferenceIn(closingId: String): String =
        "close_diff_in_${clean(closingId)}"

    fun closingDifferenceBankOut(closingId: String): String =
        "close_bank_out_${clean(closingId)}"

    fun movementLeg(movementId: String, leg: String): String =
        "mv_${clean(movementId)}_${clean(leg).lowercase(Locale.ROOT)}"

    fun supplierPaymentLeg(paymentId: String, leg: String): String =
        "sup_pay_${clean(paymentId)}_${clean(leg).lowercase(Locale.ROOT)}"

    fun purchasePaymentLeg(purchaseId: String, leg: String): String =
        "purch_pay_${clean(purchaseId)}_${clean(leg).lowercase(Locale.ROOT)}"

    fun saleCash(saleId: String): String =
        "sale_cash_${clean(saleId)}"

    fun saleUpi(saleId: String): String =
        "sale_upi_${clean(saleId)}"

    fun saleReturnBank(returnId: String): String =
        "ret_bank_${clean(returnId)}"

    fun expenseCash(expenseId: String): String =
        "exp_cash_${clean(expenseId)}"

    fun expenseBank(expenseId: String): String =
        "exp_bank_${clean(expenseId)}"

    fun khataCash(ledgerId: String): String =
        "khata_cash_${clean(ledgerId)}"

    fun khataUpi(ledgerId: String): String =
        "khata_upi_${clean(ledgerId)}"

    fun claimUpi(claimId: String): String =
        "claim_upi_${clean(claimId)}"

    fun shop2PaymentCash(paymentId: String): String =
        "shop2_cash_${clean(paymentId)}"

    fun shop2PaymentBank(paymentId: String): String =
        "shop2_bank_${clean(paymentId)}"

    fun shop2ChargeOut(chargeId: String): String =
        "shop2_out_${clean(chargeId)}"

    fun customerCreditReserveOut(ledgerId: String): String =
        "cust_credit_res_out_${clean(ledgerId)}"

    fun supplierRefundLeg(refundId: String, leg: String): String =
        "sup_ref_${clean(refundId)}_${clean(leg).lowercase(Locale.ROOT)}"
}

data class SupplierCashPaymentPlan(
    val requestedCash: Double,
    val preferredSource: SupplierCashSource,
    val drawerAvailable: Double,
    val reserveAvailable: Double,
    val drawerPart: Double,
    val reservePart: Double,
    val ownerAddedPart: Double,
    val needsReserveConfirm: Boolean,
    val needsOwnerAddedOption: Boolean,
    val endDrawer: Double,
    val endReserve: Double
)

data class ClosingAllocationValidation(
    val countedCash: Double,
    val expectedCash: Double,
    val keepInDrawer: Double,
    val moveToReserve: Double,
    val handToOwner: Double,
    val totalAllocated: Double,
    val remainingUnallocated: Double,
    val variance: Double,
    val isBalanced: Boolean,
    val requiresVarianceReason: Boolean,
    val isVarianceReasonProvided: Boolean,
    val canClose: Boolean
)

data class PreparedClosingSubmission(
    val validation: ClosingAllocationValidation,
    val closing: com.example.data.model.CashRegisterClosing,
    val desiredLedgerEntries: List<CashLedgerEntry>
)

data class PurchaseEditCashContext(
    val savedPocket: SupplierCashSource? = null,
    val ledgerPocket: SupplierCashSource? = null,
    val oldDrawerPaid: Double = 0.0,
    val oldReservePaid: Double = 0.0,
    val oldBankPaid: Double = 0.0,
    val drawerAddBack: Double = 0.0,
    val reserveAddBack: Double = 0.0,
    val existingShiftId: String = "",
    val hasExistingLedgerRows: Boolean = false
)

data class CustomerCreditCashValidation(
    val selectedSource: CustomerCreditCashSource,
    val amount: Double,
    val availableBalance: Double?,
    val isInsufficient: Boolean
)

object CashPocketEngine {

    private const val EPS = 0.01
    private const val VARIANCE_REASON_THRESHOLD = 0.50

    fun validateCustomerCreditCashSource(
        source: CustomerCreditCashSource,
        amount: Double,
        drawerAvailable: Double?,
        reserveAvailable: Double?,
        drawerAddBack: Double = 0.0,
        reserveAddBack: Double = 0.0
    ): CustomerCreditCashValidation {
        val safeAmount = BillDiscountCalculator.round2(amount.coerceAtLeast(0.0))
        if (source == CustomerCreditCashSource.NONE) {
            return CustomerCreditCashValidation(
                selectedSource = source,
                amount = safeAmount,
                availableBalance = null,
                isInsufficient = false
            )
        }
        val rawAvail = when (source) {
            CustomerCreditCashSource.DRAWER -> drawerAvailable?.let { it + drawerAddBack }
            CustomerCreditCashSource.RESERVE -> reserveAvailable?.let { it + reserveAddBack }
            CustomerCreditCashSource.NONE -> null
        }
        val roundedAvail = rawAvail?.let { BillDiscountCalculator.round2(it) }
        val isInsufficient = roundedAvail != null && safeAmount > 0.005 && safeAmount > roundedAvail + 0.005
        return CustomerCreditCashValidation(
            selectedSource = source,
            amount = safeAmount,
            availableBalance = roundedAvail,
            isInsufficient = isInsufficient
        )
    }

    /**
     * Plans how a supplier cash payment of [requestedCash] is funded across Drawer, Reserve,
     * and (if both are insufficient) Owner-added cash, guaranteeing Drawer never goes negative.
     */
    fun planSupplierCashPayment(
        requestedCash: Double,
        drawerAvailable: Double,
        reserveAvailable: Double,
        preferredSource: SupplierCashSource = SupplierCashSource.DRAWER
    ): SupplierCashPaymentPlan {
        val safeReq = BillDiscountCalculator.round2(requestedCash.coerceAtLeast(0.0))
        val safeDrawer = BillDiscountCalculator.round2(drawerAvailable.coerceAtLeast(0.0))
        val safeReserve = BillDiscountCalculator.round2(reserveAvailable.coerceAtLeast(0.0))

        val drawerPart: Double
        val reservePart: Double
        val ownerAddedPart: Double
        val needsReserveConfirm: Boolean

        if (preferredSource == SupplierCashSource.DRAWER) {
            drawerPart = BillDiscountCalculator.round2(min(safeReq, safeDrawer))
            val remAfterDrawer = BillDiscountCalculator.round2((safeReq - drawerPart).coerceAtLeast(0.0))
            reservePart = BillDiscountCalculator.round2(min(remAfterDrawer, safeReserve))
            ownerAddedPart = BillDiscountCalculator.round2((remAfterDrawer - reservePart).coerceAtLeast(0.0))
            needsReserveConfirm = reservePart > 0.005
        } else {
            reservePart = BillDiscountCalculator.round2(min(safeReq, safeReserve))
            val remAfterReserve = BillDiscountCalculator.round2((safeReq - reservePart).coerceAtLeast(0.0))
            drawerPart = BillDiscountCalculator.round2(min(remAfterReserve, safeDrawer))
            ownerAddedPart = BillDiscountCalculator.round2((remAfterReserve - drawerPart).coerceAtLeast(0.0))
            needsReserveConfirm = false
        }

        val endDrawer = BillDiscountCalculator.round2((safeDrawer - drawerPart).coerceAtLeast(0.0))
        val endReserve = BillDiscountCalculator.round2((safeReserve - reservePart).coerceAtLeast(0.0))

        return SupplierCashPaymentPlan(
            requestedCash = safeReq,
            preferredSource = preferredSource,
            drawerAvailable = safeDrawer,
            reserveAvailable = safeReserve,
            drawerPart = drawerPart,
            reservePart = reservePart,
            ownerAddedPart = ownerAddedPart,
            needsReserveConfirm = needsReserveConfirm,
            needsOwnerAddedOption = ownerAddedPart > 0.005,
            endDrawer = endDrawer,
            endReserve = endReserve
        )
    }

    fun resolvePurchaseEditCashContext(
        purchase: com.example.data.model.Purchase,
        cashLedgerEntries: List<CashLedgerEntry>,
        activeShiftId: String = "",
        isLegacyBillInCurrentShift: Boolean = true
    ): PurchaseEditCashContext {
        val savedSource = SupplierCashSource.fromKeyOrNull(purchase.cashPocket)
        val cleanId = purchase.id.trim()
        val matchingEntries = if (cleanId.isBlank()) {
            emptyList()
        } else {
            cashLedgerEntries
                .distinctBy { it.id }
                .filter { !it.isDeleted && it.amount > 0.005 && it.sourceRef.trim() == cleanId }
        }

        if (matchingEntries.isNotEmpty()) {
            var drawerOut = 0.0
            var ownerAddedIn = 0.0
            var reserveOut = 0.0
            var reserveIn = 0.0
            var bankOut = 0.0
            var bankIn = 0.0
            var drawerOutCurrentShift = 0.0
            var ownerAddedCurrentShift = 0.0
            val existingShiftId = matchingEntries.firstOrNull { it.shiftId.isNotBlank() }?.shiftId.orEmpty()

            for (entry in matchingEntries) {
                val isOut = entry.direction.trim().equals(LedgerDirection.OUT.key, ignoreCase = true)
                val isIn = entry.direction.trim().equals(LedgerDirection.IN.key, ignoreCase = true)
                val inActiveShift = activeShiftId.isBlank() ||
                    entry.shiftId.isBlank() ||
                    entry.shiftId.trim() == activeShiftId.trim()
                when (entry.pocket.trim().uppercase(Locale.ROOT)) {
                    CashPocket.DRAWER.key -> {
                        if (isOut) {
                            drawerOut += entry.amount
                            if (inActiveShift) drawerOutCurrentShift += entry.amount
                        } else if (isIn && entry.type.trim().equals("OWNER_ADDED_CASH", ignoreCase = true)) {
                            ownerAddedIn += entry.amount
                            if (inActiveShift) ownerAddedCurrentShift += entry.amount
                        }
                    }
                    CashPocket.RESERVE.key -> {
                        if (isOut) reserveOut += entry.amount else if (isIn) reserveIn += entry.amount
                    }
                    CashPocket.BANK.key -> {
                        if (isOut) bankOut += entry.amount else if (isIn) bankIn += entry.amount
                    }
                }
            }

            val oldDrawer = BillDiscountCalculator.round2((drawerOut - ownerAddedIn).coerceAtLeast(0.0))
            val oldReserve = BillDiscountCalculator.round2((reserveOut - reserveIn).coerceAtLeast(0.0))
            val oldBank = BillDiscountCalculator.round2((bankOut - bankIn).coerceAtLeast(0.0))
            val drawerAddBack = BillDiscountCalculator.round2(
                (drawerOutCurrentShift - ownerAddedCurrentShift).coerceAtLeast(0.0)
            )
            val ledgerPocket = when {
                oldReserve > 0.005 && oldDrawer <= 0.005 -> SupplierCashSource.RESERVE
                oldDrawer > 0.005 -> SupplierCashSource.DRAWER
                else -> null
            }
            return PurchaseEditCashContext(
                savedPocket = savedSource,
                ledgerPocket = ledgerPocket,
                oldDrawerPaid = oldDrawer,
                oldReservePaid = oldReserve,
                oldBankPaid = oldBank,
                drawerAddBack = drawerAddBack,
                reserveAddBack = oldReserve,
                existingShiftId = existingShiftId,
                hasExistingLedgerRows = true
            )
        }

        // Legacy bill saved before cash_ledger rows existed
        val oldCashPayout = SupplierPaymentModeHelper.extractCashPayout(
            paidVia = purchase.paidVia.ifBlank { purchase.paymentMode },
            totalPaid = purchase.amountPaid
        )
        val oldDrawer = if (savedSource == SupplierCashSource.RESERVE) 0.0 else oldCashPayout
        val oldReserve = if (savedSource == SupplierCashSource.RESERVE) oldCashPayout else 0.0
        val oldBank = BillDiscountCalculator.round2((purchase.amountPaid - oldCashPayout).coerceAtLeast(0.0))
        return PurchaseEditCashContext(
            savedPocket = savedSource,
            ledgerPocket = null,
            oldDrawerPaid = oldDrawer,
            oldReservePaid = oldReserve,
            oldBankPaid = oldBank,
            drawerAddBack = if (isLegacyBillInCurrentShift) oldDrawer else 0.0,
            reserveAddBack = oldReserve,
            existingShiftId = "",
            hasExistingLedgerRows = false
        )
    }

    fun resolveInitialEditCashSource(
        savedCashPocket: String,
        ledgerCashPocket: String,
        cashPayout: Double,
        effectiveDrawerAvailable: Double?,
        effectiveReserveAvailable: Double?
    ): SupplierCashSource {
        SupplierCashSource.fromKeyOrNull(savedCashPocket)?.let { return it }
        SupplierCashSource.fromKeyOrNull(ledgerCashPocket)?.let { return it }
        if (effectiveDrawerAvailable != null) {
            return if (effectiveDrawerAvailable >= cashPayout - 0.005) {
                SupplierCashSource.DRAWER
            } else {
                SupplierCashSource.RESERVE
            }
        }
        if (effectiveReserveAvailable != null && cashPayout > 0.005 && effectiveReserveAvailable >= cashPayout - 0.005) {
            return SupplierCashSource.DRAWER
        }
        return SupplierCashSource.DRAWER
    }

    fun resolvePrimaryCashPocketKey(
        paidVia: String,
        amountPaid: Double,
        plan: SupplierCashPaymentPlan?,
        selectedSource: SupplierCashSource = SupplierCashSource.DRAWER
    ): String {
        val cashPayout = SupplierPaymentModeHelper.extractCashPayout(
            paidVia = paidVia,
            totalPaid = amountPaid
        )
        if (cashPayout <= 0.005) return ""
        if (plan == null) return selectedSource.key
        return when {
            plan.preferredSource == SupplierCashSource.RESERVE && plan.reservePart > 0.005 -> SupplierCashSource.RESERVE.key
            plan.preferredSource == SupplierCashSource.DRAWER && plan.drawerPart > 0.005 -> SupplierCashSource.DRAWER.key
            plan.reservePart > 0.005 && plan.drawerPart <= 0.005 -> SupplierCashSource.RESERVE.key
            plan.drawerPart > 0.005 -> SupplierCashSource.DRAWER.key
            else -> plan.preferredSource.key
        }
    }

    /**
     * Builds deterministic `cash_ledger` entries for a planned supplier cash payment.
     * Note: [plan.ownerAddedPart] creates a paired `DRAWER IN (OWNER_ADDED_CASH)` and
     * `DRAWER OUT (SUPPLIER_PAYMENT)` so net Drawer balance remains >= 0 while preserving full auditability.
     */
    fun buildSupplierCashLedgerEntries(
        paymentKey: String,
        isPurchaseBill: Boolean,
        plan: SupplierCashPaymentPlan,
        supplierName: String,
        shiftId: String,
        createdAtMs: Long,
        createdByName: String,
        sourceRef: String,
        includeOwnerAddedCash: Boolean
    ): List<CashLedgerEntry> {
        val party = supplierName.trim().ifBlank { "Supplier" }
        fun idFor(leg: String) = if (isPurchaseBill) {
            CashLedgerIds.purchasePaymentLeg(paymentKey, leg)
        } else {
            CashLedgerIds.supplierPaymentLeg(paymentKey, leg)
        }

        val out = mutableListOf<CashLedgerEntry>()
        if (plan.drawerPart > 0.005) {
            out += CashLedgerEntry(
                id = idFor("drawer"),
                pocket = CashPocket.DRAWER.key,
                direction = LedgerDirection.OUT.key,
                amount = plan.drawerPart,
                type = "SUPPLIER_PAYMENT",
                note = "Paid $party from Drawer",
                shiftId = shiftId,
                createdAt = createdAtMs,
                createdByName = createdByName,
                sourceRef = sourceRef,
                pendingBalanceDelta = 0.0,
                updatedAt = createdAtMs,
                needsSync = true
            )
        }
        if (plan.reservePart > 0.005) {
            out += CashLedgerEntry(
                id = idFor("reserve"),
                pocket = CashPocket.RESERVE.key,
                direction = LedgerDirection.OUT.key,
                amount = plan.reservePart,
                type = "SUPPLIER_PAYMENT",
                note = "Paid $party from Reserve",
                shiftId = shiftId,
                createdAt = createdAtMs,
                createdByName = createdByName,
                sourceRef = sourceRef,
                pendingBalanceDelta = -plan.reservePart,
                updatedAt = createdAtMs,
                needsSync = true
            )
        }
        if (includeOwnerAddedCash && plan.ownerAddedPart > 0.005) {
            out += CashLedgerEntry(
                id = idFor("owner_in"),
                pocket = CashPocket.DRAWER.key,
                direction = LedgerDirection.IN.key,
                amount = plan.ownerAddedPart,
                type = "OWNER_ADDED_CASH",
                note = "Owner added cash for $party payment",
                shiftId = shiftId,
                createdAt = createdAtMs,
                createdByName = createdByName,
                sourceRef = sourceRef,
                pendingBalanceDelta = 0.0,
                updatedAt = createdAtMs,
                needsSync = true
            )
            out += CashLedgerEntry(
                id = idFor("owner_out"),
                pocket = CashPocket.DRAWER.key,
                direction = LedgerDirection.OUT.key,
                amount = plan.ownerAddedPart,
                type = "SUPPLIER_PAYMENT",
                note = "Paid $party using owner-added cash",
                shiftId = shiftId,
                createdAt = createdAtMs,
                createdByName = createdByName,
                sourceRef = sourceRef,
                pendingBalanceDelta = 0.0,
                updatedAt = createdAtMs,
                needsSync = true
            )
        }
        return out
    }

    /**
     * Builds the deterministic `cash_ledger` IN entry for a Supplier Refund received into
     * [pocket] (`DRAWER`, `RESERVE`, or `BANK`).
     * - `DRAWER`: `pendingBalanceDelta = 0.0` (live Drawer is computed from `CashDrawerMovement` in Galla).
     * - `RESERVE` / `BANK`: `pendingBalanceDelta = +amount` so `cash_balances/main` updates accurately.
     */
    fun buildSupplierRefundCashLedger(
        refundId: String,
        pocket: CashPocket,
        amount: Double,
        supplierName: String,
        note: String,
        shiftId: String,
        createdAtMs: Long,
        createdByName: String
    ): CashLedgerEntry? {
        val safeAmount = BillDiscountCalculator.round2(amount)
        if (safeAmount <= 0.005) return null
        val party = supplierName.trim().ifBlank { "Supplier" }
        val cleanNote = note.trim()
        val leg = when (pocket) {
            CashPocket.DRAWER -> "drawer_in"
            CashPocket.RESERVE -> "reserve_in"
            CashPocket.BANK -> "bank_in"
        }
        val modeLabel = when (pocket) {
            CashPocket.DRAWER -> "Cash (Drawer)"
            CashPocket.RESERVE -> "Cash (Reserve)"
            CashPocket.BANK -> "UPI / Bank"
        }
        val entryNote = buildString {
            append("Supplier refund from ")
            append(party)
            append(" • ")
            append(modeLabel)
            if (cleanNote.isNotBlank()) {
                append(" — ")
                append(cleanNote)
            }
        }
        val balanceDelta = if (pocket == CashPocket.DRAWER) 0.0 else safeAmount
        return CashLedgerEntry(
            id = CashLedgerIds.supplierRefundLeg(refundId, leg),
            pocket = pocket.key,
            direction = LedgerDirection.IN.key,
            amount = safeAmount,
            type = "SUPPLIER_REFUND",
            note = entryNote,
            shiftId = shiftId,
            createdAt = createdAtMs,
            createdByName = createdByName,
            sourceRef = refundId,
            pendingBalanceDelta = balanceDelta,
            updatedAt = createdAtMs,
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true
        )
    }

    fun validateClosingAllocation(
        countedCash: Double,
        expectedCash: Double,
        keepInDrawer: Double,
        moveToReserve: Double,
        handToOwner: Double,
        varianceReason: String
    ): ClosingAllocationValidation {
        val safeCounted = BillDiscountCalculator.round2(countedCash.coerceAtLeast(0.0))
        val safeExpected = BillDiscountCalculator.round2(expectedCash)
        val safeKeep = BillDiscountCalculator.round2(keepInDrawer.coerceAtLeast(0.0))
        val safeReserve = BillDiscountCalculator.round2(moveToReserve.coerceAtLeast(0.0))
        val safeOwner = BillDiscountCalculator.round2(handToOwner.coerceAtLeast(0.0))

        val totalAllocated = BillDiscountCalculator.round2(safeKeep + safeReserve + safeOwner)
        val remainingUnallocated = BillDiscountCalculator.round2(safeCounted - totalAllocated)
        val variance = BillDiscountCalculator.round2(safeCounted - safeExpected)
        val nonNegativeInputs = keepInDrawer >= -0.001 && moveToReserve >= -0.001 && handToOwner >= -0.001
        val isBalanced = nonNegativeInputs && abs(remainingUnallocated) <= EPS
        val requiresReason = abs(variance) > VARIANCE_REASON_THRESHOLD
        val parsedReason = VarianceReason.fromKeyOrNull(varianceReason)
        val validReasonForDirection = when {
            !requiresReason -> true
            varianceReason.trim().isBlank() -> false
            variance < -VARIANCE_REASON_THRESHOLD && parsedReason?.isExplainedAsCashIn == true -> false
            else -> true
        }

        return ClosingAllocationValidation(
            countedCash = safeCounted,
            expectedCash = safeExpected,
            keepInDrawer = safeKeep,
            moveToReserve = safeReserve,
            handToOwner = safeOwner,
            totalAllocated = totalAllocated,
            remainingUnallocated = remainingUnallocated,
            variance = variance,
            isBalanced = isBalanced,
            requiresVarianceReason = requiresReason,
            isVarianceReasonProvided = validReasonForDirection,
            canClose = isBalanced && validReasonForDirection
        )
    }

    /**
     * Resolves closing variance vs explained cash-in rules and builds the deterministic
     * `cash_ledger` entries associated with `sourceRef = closing.id`:
     * - `OWNER_ADDED_CASH` / `BANK_WITHDRAWAL` on positive difference (`counted > baseExpected`):
     *   converts the difference into a Drawer Cash In entry (`OWNER_ADDED` / `BANK_WITHDRAWAL`),
     *   sets `variance = 0`, adjusts `expectedCash` & `cashAddedTotal` by `explainedAmt`,
     *   and for `BANK_WITHDRAWAL` subtracts `explainedAmt` from `BANK`.
     * - `SALE_NOT_RECORDED`, `COUNTING_MISTAKE`, `OTHER`: keeps real `variance` and `explainedDifferenceAmount = 0`.
     */
    fun prepareClosingSubmission(
        closing: com.example.data.model.CashRegisterClosing,
        activeShiftId: String,
        nowMs: Long
    ): PreparedClosingSubmission {
        val prevExplained = closing.explainedDifferenceAmount.coerceAtLeast(0.0)
        val baseExpected = BillDiscountCalculator.round2(closing.expectedCash - prevExplained)
        val baseCashAdded = BillDiscountCalculator.round2((closing.cashAddedTotal - prevExplained).coerceAtLeast(0.0))

        val validation = validateClosingAllocation(
            countedCash = closing.countedCash,
            expectedCash = baseExpected,
            keepInDrawer = closing.retainedFloatForNextDay,
            moveToReserve = closing.movedToReserveAmount,
            handToOwner = closing.handedOverAmount,
            varianceReason = closing.varianceReason
        )

        val parsedReason = VarianceReason.fromKeyOrNull(closing.varianceReason)
        val rawVariance = validation.variance
        val isExplained = parsedReason?.isExplainedAsCashIn == true && rawVariance > VARIANCE_REASON_THRESHOLD

        val explainedAmount = if (isExplained) rawVariance else 0.0
        val finalExpectedCash = if (isExplained) validation.countedCash else baseExpected
        val finalCashAddedTotal = if (isExplained) {
            BillDiscountCalculator.round2(baseCashAdded + explainedAmount)
        } else {
            baseCashAdded
        }
        val finalVariance = if (isExplained) 0.0 else rawVariance
        val normalizedReason = parsedReason?.key ?: closing.varianceReason.trim()
        val cleanClosingId = closing.id.ifBlank { "closing" }

        val preparedClosing = closing.copy(
            id = cleanClosingId,
            shiftId = activeShiftId,
            expectedCash = finalExpectedCash,
            countedCash = validation.countedCash,
            variance = finalVariance,
            cashAddedTotal = finalCashAddedTotal,
            retainedFloatForNextDay = validation.keepInDrawer,
            movedToReserveAmount = validation.moveToReserve,
            handedOverAmount = validation.handToOwner,
            varianceReason = normalizedReason,
            explainedDifferenceAmount = explainedAmount,
            updatedAt = nowMs,
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true
        )

        val desiredEntries = mutableListOf<CashLedgerEntry>()
        if (validation.moveToReserve > 0.005) {
            desiredEntries += CashLedgerEntry(
                id = CashLedgerIds.closingToReserveOut(cleanClosingId),
                pocket = CashPocket.DRAWER.key,
                direction = LedgerDirection.OUT.key,
                amount = validation.moveToReserve,
                type = "CLOSING_TO_RESERVE",
                note = "Day closing moved to Reserve (${preparedClosing.shiftDate})",
                shiftId = activeShiftId,
                createdAt = preparedClosing.closedAt,
                createdByName = preparedClosing.closedByStaffName,
                sourceRef = cleanClosingId,
                pendingBalanceDelta = 0.0,
                updatedAt = nowMs,
                needsSync = true
            )
            desiredEntries += CashLedgerEntry(
                id = CashLedgerIds.closingToReserveIn(cleanClosingId),
                pocket = CashPocket.RESERVE.key,
                direction = LedgerDirection.IN.key,
                amount = validation.moveToReserve,
                type = "CLOSING_TO_RESERVE",
                note = "Moved from Drawer at closing (${preparedClosing.shiftDate})",
                shiftId = activeShiftId,
                createdAt = preparedClosing.closedAt,
                createdByName = preparedClosing.closedByStaffName,
                sourceRef = cleanClosingId,
                pendingBalanceDelta = validation.moveToReserve,
                updatedAt = nowMs,
                needsSync = true
            )
        }

        if (isExplained && explainedAmount > 0.005) {
            val drawerInType = if (parsedReason == VarianceReason.BANK_WITHDRAWAL) {
                "BANK_WITHDRAWAL"
            } else {
                "OWNER_ADDED"
            }
            val drawerInNote = if (parsedReason == VarianceReason.BANK_WITHDRAWAL) {
                "Bank withdrawal counted at closing (${preparedClosing.shiftDate})"
            } else {
                "Owner added cash counted at closing (${preparedClosing.shiftDate})"
            }
            desiredEntries += CashLedgerEntry(
                id = CashLedgerIds.closingDifferenceIn(cleanClosingId),
                pocket = CashPocket.DRAWER.key,
                direction = LedgerDirection.IN.key,
                amount = explainedAmount,
                type = drawerInType,
                note = drawerInNote,
                shiftId = activeShiftId,
                createdAt = preparedClosing.closedAt,
                createdByName = preparedClosing.closedByStaffName,
                sourceRef = cleanClosingId,
                pendingBalanceDelta = 0.0,
                updatedAt = nowMs,
                needsSync = true
            )
            if (parsedReason == VarianceReason.BANK_WITHDRAWAL) {
                desiredEntries += CashLedgerEntry(
                    id = CashLedgerIds.closingDifferenceBankOut(cleanClosingId),
                    pocket = CashPocket.BANK.key,
                    direction = LedgerDirection.OUT.key,
                    amount = explainedAmount,
                    type = "BANK_WITHDRAWAL",
                    note = "Bank withdrawal added to Drawer at closing (${preparedClosing.shiftDate})",
                    shiftId = activeShiftId,
                    createdAt = preparedClosing.closedAt,
                    createdByName = preparedClosing.closedByStaffName,
                    sourceRef = cleanClosingId,
                    pendingBalanceDelta = -explainedAmount,
                    updatedAt = nowMs,
                    needsSync = true
                )
            }
        }

        return PreparedClosingSubmission(
            validation = validation,
            closing = preparedClosing,
            desiredLedgerEntries = desiredEntries
        )
    }

    /**
     * Computes net (reserveDelta, bankDelta) from active `cash_ledger` entries.
     */
    fun computeBalanceDeltas(entries: List<CashLedgerEntry>): Pair<Double, Double> {
        var reserveDelta = 0.0
        var bankDelta = 0.0
        for (entry in entries) {
            val (r, b) = pocketContribution(entry)
            reserveDelta += r
            bankDelta += b
        }
        return BillDiscountCalculator.round2(reserveDelta) to BillDiscountCalculator.round2(bankDelta)
    }

    /**
     * Returns the signed `(reserve, bank)` contribution of a single [entry].
     * Deleted, zero-amount, or Drawer entries contribute `(0.0, 0.0)` to `cash_balances/main`.
     */
    fun pocketContribution(entry: CashLedgerEntry?): Pair<Double, Double> {
        if (entry == null || entry.isDeleted || entry.amount <= 0.0) return 0.0 to 0.0
        val signed = BillDiscountCalculator.round2(
            if (entry.direction.equals(LedgerDirection.OUT.key, ignoreCase = true)) {
                -entry.amount
            } else {
                entry.amount
            }
        )
        return when (entry.pocket.trim().uppercase(Locale.ROOT)) {
            CashPocket.RESERVE.key -> signed to 0.0
            CashPocket.BANK.key -> 0.0 to signed
            else -> 0.0 to 0.0
        }
    }

    fun isSameLedgerContent(existing: CashLedgerEntry?, incoming: CashLedgerEntry): Boolean {
        if (existing == null) return false
        return existing.isDeleted == incoming.isDeleted &&
            existing.pocket.trim().equals(incoming.pocket.trim(), ignoreCase = true) &&
            existing.direction.trim().equals(incoming.direction.trim(), ignoreCase = true) &&
            abs(existing.amount - incoming.amount) < 0.005 &&
            existing.type.trim() == incoming.type.trim() &&
            existing.note.trim() == incoming.note.trim() &&
            existing.shiftId.trim() == incoming.shiftId.trim() &&
            existing.sourceRef.trim() == incoming.sourceRef.trim()
    }

    /**
     * Computes the exact idempotent delta to `cash_balances/main` when transitioning
     * `cash_ledger/{entry.id}` from [existingRemote] to [incoming].
     * - Duplicate retries or offline replays where active state already matches yield `(0.0, 0.0)`.
     * - Edits yield only the signed net difference `(new - old)`.
     * - Soft-deletes yield `-old` once, and repeated deletes yield `(0.0, 0.0)`.
     */
    fun computeIdempotentLedgerTransition(
        existingRemote: CashLedgerEntry?,
        incoming: CashLedgerEntry,
        reserveOpeningAlreadySet: Boolean = false,
        bankOpeningAlreadySet: Boolean = false
    ): CashLedgerDelta {
        val normPocket = incoming.pocket.trim().uppercase(Locale.ROOT)
        val isOpeningEntry = incoming.type.trim().equals("OPENING_BALANCE", ignoreCase = true) ||
            incoming.id == CashLedgerIds.openingBalance(CashPocket.RESERVE) ||
            incoming.id == CashLedgerIds.openingBalance(CashPocket.BANK)

        if (isOpeningEntry && !incoming.isDeleted) {
            if (existingRemote != null && !existingRemote.isDeleted) {
                return CashLedgerDelta(0.0, 0.0)
            }
            if (normPocket == CashPocket.RESERVE.key && reserveOpeningAlreadySet) {
                return CashLedgerDelta(0.0, 0.0)
            }
            if (normPocket == CashPocket.BANK.key && bankOpeningAlreadySet) {
                return CashLedgerDelta(0.0, 0.0)
            }
        }

        val (oldR, oldB) = pocketContribution(existingRemote)
        val (newR, newB) = pocketContribution(incoming)
        return CashLedgerDelta(
            reserveDelta = BillDiscountCalculator.round2(newR - oldR),
            bankDelta = BillDiscountCalculator.round2(newB - oldB)
        )
    }

    /**
     * Computes aggregate idempotent `(reserveDelta, bankDelta)` for a batch of [incomingEntries]
     * against the server snapshots in [existingById].
     */
    fun computeCashLedgerBatchDeltas(
        existingById: Map<String, CashLedgerEntry?>,
        incomingEntries: List<CashLedgerEntry>,
        reserveOpeningAlreadySet: Boolean = false,
        bankOpeningAlreadySet: Boolean = false
    ): CashLedgerDelta {
        if (incomingEntries.isEmpty()) return CashLedgerDelta(0.0, 0.0)
        val deduped = linkedMapOf<String, CashLedgerEntry>()
        for (entry in incomingEntries) {
            if (entry.id.isNotBlank()) {
                deduped[entry.id] = entry
            }
        }
        var totalReserve = 0.0
        var totalBank = 0.0
        var resOpenBlocked = reserveOpeningAlreadySet
        var bankOpenBlocked = bankOpeningAlreadySet
        for ((id, entry) in deduped) {
            val delta = computeIdempotentLedgerTransition(
                existingRemote = existingById[id],
                incoming = entry,
                reserveOpeningAlreadySet = resOpenBlocked,
                bankOpeningAlreadySet = bankOpenBlocked
            )
            totalReserve += delta.reserveDelta
            totalBank += delta.bankDelta
            if (!entry.isDeleted && (
                    entry.type.equals("OPENING_BALANCE", ignoreCase = true) ||
                        id == CashLedgerIds.openingBalance(CashPocket.RESERVE) ||
                        id == CashLedgerIds.openingBalance(CashPocket.BANK)
                    )
            ) {
                when (entry.pocket.trim().uppercase(Locale.ROOT)) {
                    CashPocket.RESERVE.key -> resOpenBlocked = true
                    CashPocket.BANK.key -> bankOpenBlocked = true
                }
            }
        }
        return CashLedgerDelta(
            reserveDelta = BillDiscountCalculator.round2(totalReserve),
            bankDelta = BillDiscountCalculator.round2(totalBank)
        )
    }

    /**
     * Recomputes authoritative Reserve and Bank balances from all non-deleted `cash_ledger` entries
     * and pairs them with current stored balances so an owner can preview before saving.
     */
    fun recalculateFromAllLedgerEntries(
        beforeReserve: Double,
        beforeBank: Double,
        allEntries: List<CashLedgerEntry>,
        currentReserveOpeningSet: Boolean = false,
        currentBankOpeningSet: Boolean = false
    ): RecalculatedPocketBalancesPreview {
        val uniqueById = linkedMapOf<String, CashLedgerEntry>()
        for (entry in allEntries) {
            if (entry.id.isBlank()) continue
            val prev = uniqueById[entry.id]
            if (prev == null || entry.updatedAt >= prev.updatedAt) {
                uniqueById[entry.id] = entry
            }
        }
        val activeEntries = uniqueById.values.filter { !it.isDeleted && it.amount > 0.0 }
        val (afterReserve, afterBank) = computeBalanceDeltas(activeEntries)
        var reserveCount = 0
        var bankCount = 0
        var hasReserveOpening = currentReserveOpeningSet
        var hasBankOpening = currentBankOpeningSet
        for (entry in activeEntries) {
            val pocket = entry.pocket.trim().uppercase(Locale.ROOT)
            if (pocket == CashPocket.RESERVE.key) {
                reserveCount++
                if (entry.type.equals("OPENING_BALANCE", ignoreCase = true) ||
                    entry.id == CashLedgerIds.openingBalance(CashPocket.RESERVE)
                ) {
                    hasReserveOpening = true
                }
            } else if (pocket == CashPocket.BANK.key) {
                bankCount++
                if (entry.type.equals("OPENING_BALANCE", ignoreCase = true) ||
                    entry.id == CashLedgerIds.openingBalance(CashPocket.BANK)
                ) {
                    hasBankOpening = true
                }
            }
        }
        return RecalculatedPocketBalancesPreview(
            beforeReserve = BillDiscountCalculator.round2(beforeReserve),
            beforeBank = BillDiscountCalculator.round2(beforeBank),
            afterReserve = afterReserve,
            afterBank = afterBank,
            reserveEntryCount = reserveCount,
            bankEntryCount = bankCount,
            totalActiveEntries = activeEntries.size,
            reserveOpeningSet = hasReserveOpening,
            bankOpeningSet = hasBankOpening
        )
    }
}

data class CashLedgerDelta(
    val reserveDelta: Double = 0.0,
    val bankDelta: Double = 0.0
) {
    val hasChange: Boolean
        get() = abs(reserveDelta) > 0.0001 || abs(bankDelta) > 0.0001
}

data class RecalculatedPocketBalancesPreview(
    val beforeReserve: Double,
    val beforeBank: Double,
    val afterReserve: Double,
    val afterBank: Double,
    val reserveEntryCount: Int,
    val bankEntryCount: Int,
    val totalActiveEntries: Int,
    val reserveOpeningSet: Boolean,
    val bankOpeningSet: Boolean
) {
    val reserveDiff: Double
        get() = BillDiscountCalculator.round2(afterReserve - beforeReserve)
    val bankDiff: Double
        get() = BillDiscountCalculator.round2(afterBank - beforeBank)
    val hasDifference: Boolean
        get() = abs(reserveDiff) > 0.005 || abs(bankDiff) > 0.005
}
