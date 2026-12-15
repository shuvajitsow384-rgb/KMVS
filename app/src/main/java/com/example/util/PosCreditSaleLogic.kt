package com.example.util

import com.example.data.model.Customer
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Sale
import com.example.data.store.StoreInfoManager

/**
 * Pure, testable domain logic for POS Credit (Udhar) validation, received/due
 * amount calculation, held-bill payment mode preservation, and credit-limit checks.
 */
object PosCreditSaleLogic {

    const val PAYMENT_MODE_CASH = "CASH"
    const val PAYMENT_MODE_UPI = "UPI"
    const val PAYMENT_MODE_CREDIT = "CREDIT"
    const val PAYMENT_MODE_SPLIT = SplitPaymentLogic.PAYMENT_MODE_SPLIT

    const val CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN =
        "Credit sale needs a customer. Please select or add a customer."
    const val CREDIT_CUSTOMER_REQUIRED_MESSAGE_BN =
        "বাকি বিক্রির জন্য গ্রাহক প্রয়োজন। অনুগ্রহ করে একজন গ্রাহক নির্বাচন করুন বা যোগ করুন।"

    private const val HELD_MODE_REGEX_PATTERN = """\[MODE:([^\]]+)\]"""
    private val HELD_MODE_REGEX = Regex(HELD_MODE_REGEX_PATTERN, RegexOption.IGNORE_CASE)
    private const val AMOUNT_EPSILON = 0.005

    data class ResolvedPayment(
        val effectivePaymentMode: String,
        val receivedAmount: Double,
        val dueAmount: Double,
        val autoSwitchedFromCreditToCash: Boolean
    )

    sealed class PayValidationResult {
        data object EmptyCart : PayValidationResult()

        data class MissingCustomerForCredit(
            val dueAmount: Double = 0.0,
            val messageEn: String = if (dueAmount > AMOUNT_EPSILON) {
                "Please select or add a customer to record ₹${"%.2f".format(dueAmount)} credit"
            } else {
                CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN
            },
            val messageBn: String = if (dueAmount > AMOUNT_EPSILON) {
                "বাকি ₹${"%.2f".format(dueAmount)} রেকর্ড করতে অনুগ্রহ করে একজন গ্রাহক নির্বাচন করুন বা যোগ করুন।"
            } else {
                CREDIT_CUSTOMER_REQUIRED_MESSAGE_BN
            }
        ) : PayValidationResult() {
            fun localizedMessage(isBn: Boolean): String = if (isBn) messageBn else messageEn
        }

        data class CreditLimitExceeded(
            val customer: Customer,
            val currentBalance: Double,
            val newDue: Double,
            val projectedBalance: Double,
            val creditLimit: Double,
            val resolvedPayment: ResolvedPayment
        ) : PayValidationResult()

        data class Valid(
            val resolvedPayment: ResolvedPayment
        ) : PayValidationResult()
    }

    /**
     * Resolves the effective received amount displayed in the "Recv" / "Paid" box and used on checkout.
     * - In CREDIT mode, null/empty/blank input defaults to ₹0 (never netPayable).
     * - In CASH/UPI modes, null/empty/blank input defaults to netPayable.
     */
    fun resolveEffectiveReceivedAmount(
        paymentMode: String,
        rawReceivedInput: String?,
        netPayable: Double,
        splitCashInput: String? = null,
        splitUpiInput: String? = null
    ): Double {
        val safeNetPayable = netPayable.coerceAtLeast(0.0)
        if (paymentMode.trim().equals(PAYMENT_MODE_SPLIT, ignoreCase = true)) {
            if (splitCashInput != null || splitUpiInput != null) {
                return SplitPaymentLogic.resolveSplitSettlement(
                    cashInput = splitCashInput,
                    upiInput = splitUpiInput,
                    netPayable = safeNetPayable
                ).totalEntered
            }
            val parsedSplit = rawReceivedInput?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0)
            return parsedSplit ?: safeNetPayable
        }
        val parsed = rawReceivedInput?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0)
        return if (paymentMode.trim().equals(PAYMENT_MODE_CREDIT, ignoreCase = true)) {
            parsed ?: 0.0
        } else {
            parsed ?: safeNetPayable
        }
    }

    /**
     * Computes the final payment mode, receivedAmount, and dueAmount:
     * - Sale.paymentMode is CREDIT only in Credit mode.
     * - receivedAmount = min(effectiveReceived, total)
     * - dueAmount = max(0, total - effectiveReceived)
     */
    fun resolvePaymentAmounts(
        paymentMode: String,
        rawReceivedInput: String?,
        netPayable: Double,
        splitCashInput: String? = null,
        splitUpiInput: String? = null
    ): ResolvedPayment {
        val safeNetPayable = netPayable.coerceAtLeast(0.0)
        val normalizedMode = PaymentModeRegistry.canonicalStorageKey(
            rawMode = paymentMode,
            configuredModes = StoreInfoManager.currentPaymentModes
        )
        val received = resolveEffectiveReceivedAmount(
            paymentMode = normalizedMode,
            rawReceivedInput = rawReceivedInput,
            netPayable = safeNetPayable,
            splitCashInput = splitCashInput,
            splitUpiInput = splitUpiInput
        )
        val due = (safeNetPayable - received).coerceAtLeast(0.0)
        val autoSwitched = normalizedMode == PAYMENT_MODE_CREDIT &&
            safeNetPayable > AMOUNT_EPSILON &&
            due <= AMOUNT_EPSILON
        val effectiveMode = if (autoSwitched) PAYMENT_MODE_CASH else normalizedMode

        return ResolvedPayment(
            effectivePaymentMode = effectiveMode,
            receivedAmount = received,
            dueAmount = if (autoSwitched) 0.0 else due,
            autoSwitchedFromCreditToCash = autoSwitched
        )
    }

    /**
     * ViewModel-level Pay submission validation.
     * If due > 0 and no customer is selected, returns MissingCustomerForCredit with the due amount.
     */
    fun validateSaleSubmission(
        cartNotEmpty: Boolean,
        paymentMode: String,
        selectedCustomer: Customer?,
        rawReceivedInput: String?,
        netPayable: Double,
        allowCreditLimitOverride: Boolean = false,
        splitCashInput: String? = null,
        splitUpiInput: String? = null
    ): PayValidationResult {
        if (!cartNotEmpty) return PayValidationResult.EmptyCart

        val resolved = resolvePaymentAmounts(
            paymentMode = paymentMode,
            rawReceivedInput = rawReceivedInput,
            netPayable = netPayable,
            splitCashInput = splitCashInput,
            splitUpiInput = splitUpiInput
        )

        val isCredit = paymentMode.trim().equals(PAYMENT_MODE_CREDIT, ignoreCase = true)
        if (isCredit && selectedCustomer == null) {
            return PayValidationResult.MissingCustomerForCredit()
        }
        if (resolved.dueAmount > AMOUNT_EPSILON && selectedCustomer == null) {
            return PayValidationResult.MissingCustomerForCredit(dueAmount = resolved.dueAmount)
        }

        if (resolved.dueAmount > AMOUNT_EPSILON && selectedCustomer != null) {
            val creditLimit = selectedCustomer.creditLimit
            val projectedBalance = selectedCustomer.balance + resolved.dueAmount
            if (creditLimit > AMOUNT_EPSILON &&
                projectedBalance > creditLimit + AMOUNT_EPSILON &&
                !allowCreditLimitOverride
            ) {
                return PayValidationResult.CreditLimitExceeded(
                    customer = selectedCustomer,
                    currentBalance = selectedCustomer.balance,
                    newDue = resolved.dueAmount,
                    projectedBalance = projectedBalance,
                    creditLimit = creditLimit,
                    resolvedPayment = resolved
                )
            }
        }

        return PayValidationResult.Valid(resolved)
    }

    /**
     * Repository-level hard invariant check so a Credit or positive-due sale can never
     * be persisted without a customerId.
     */
    fun validateRepositorySale(sale: Sale): Result<Unit> {
        if (sale.isHeld || sale.paymentMode.equals("HOLD", ignoreCase = true)) {
            return Result.success(Unit)
        }
        val isCredit = sale.paymentMode.trim().equals(PAYMENT_MODE_CREDIT, ignoreCase = true)
        if ((isCredit || sale.dueAmount > AMOUNT_EPSILON) && sale.customerId.isBlank()) {
            val msg = if (sale.dueAmount > AMOUNT_EPSILON) {
                "Please select or add a customer to record ₹${"%.2f".format(sale.dueAmount)} credit"
            } else {
                CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN
            }
            return Result.failure(IllegalArgumentException(msg))
        }
        return Result.success(Unit)
    }

    /**
     * Encodes the active payment mode inside the existing `Sale.notes` string when holding a bill
     * (without adding any new fields to the Firestore/Room schema).
     */
    fun encodeHeldBillNotes(
        paymentMode: String,
        splitCashAmount: Double? = null,
        splitUpiAmount: Double? = null
    ): String {
        val canonical = PaymentModeRegistry.canonicalStorageKey(
            rawMode = paymentMode,
            configuredModes = StoreInfoManager.currentPaymentModes
        ).replace("]", "").trim().ifBlank { PAYMENT_MODE_CASH }
        val base = "Held Bill [MODE:$canonical]"
        return if (canonical == PAYMENT_MODE_SPLIT && (splitCashAmount != null || splitUpiAmount != null)) {
            SplitPaymentLogic.encodeSplitNotes(
                existingNotes = base,
                cashApplied = splitCashAmount ?: 0.0,
                upiApplied = splitUpiAmount ?: 0.0
            )
        } else {
            base
        }
    }

    /**
     * Extracts the original payment mode when restoring a held bill.
     */
    fun extractHeldPaymentMode(sale: Sale): String {
        val match = HELD_MODE_REGEX.find(sale.notes)
        if (match != null) {
            return PaymentModeRegistry.canonicalStorageKey(
                rawMode = match.groupValues[1],
                configuredModes = StoreInfoManager.currentPaymentModes
            )
        }
        if (SplitPaymentLogic.parseSplitAmounts(sale.notes) != null) {
            return PAYMENT_MODE_SPLIT
        }
        if (sale.paymentMode.equals(PAYMENT_MODE_CREDIT, ignoreCase = true) || sale.dueAmount > AMOUNT_EPSILON) {
            return PAYMENT_MODE_CREDIT
        }
        val raw = sale.paymentMode.trim()
        if (raw.isNotBlank() && !raw.equals("HOLD", ignoreCase = true)) {
            return PaymentModeRegistry.canonicalStorageKey(raw, StoreInfoManager.currentPaymentModes)
        }
        return PAYMENT_MODE_CASH
    }

    data class SettlementPreview(
        val effectiveReceived: Double,
        val netPayable: Double,
        val changeToReturn: Double,
        val balanceDue: Double
    ) {
        val hasChangeToReturn: Boolean get() = changeToReturn > AMOUNT_EPSILON
        val hasBalanceDue: Boolean get() = balanceDue > AMOUNT_EPSILON
        val isExact: Boolean get() = !hasChangeToReturn && !hasBalanceDue && netPayable > AMOUNT_EPSILON
    }

    /**
     * Computes live Change to Return (when received > netPayable) and Balance Due
     * (when received < netPayable) for the POS checkout box.
     */
    fun calculateSettlementPreview(
        effectiveReceived: Double,
        netPayable: Double
    ): SettlementPreview {
        val safeNet = netPayable.coerceAtLeast(0.0)
        val safeRecv = effectiveReceived.coerceAtLeast(0.0)
        val rawDiff = safeRecv - safeNet
        val change = if (rawDiff > AMOUNT_EPSILON) rawDiff else 0.0
        val due = if (rawDiff < -AMOUNT_EPSILON) -rawDiff else 0.0
        return SettlementPreview(
            effectiveReceived = safeRecv,
            netPayable = safeNet,
            changeToReturn = change,
            balanceDue = due
        )
    }

    fun isCreditMissingCustomer(paymentMode: String, selectedCustomer: Customer?): Boolean {
        return paymentMode.trim().equals(PAYMENT_MODE_CREDIT, ignoreCase = true) && selectedCustomer == null
    }
}
