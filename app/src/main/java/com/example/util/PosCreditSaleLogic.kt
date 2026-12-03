package com.example.util

import com.example.data.model.Customer
import com.example.data.model.Sale

/**
 * Pure, testable domain logic for POS Credit (Udhar) validation, received/due
 * amount calculation, held-bill payment mode preservation, and credit-limit checks.
 */
object PosCreditSaleLogic {

    const val PAYMENT_MODE_CASH = "CASH"
    const val PAYMENT_MODE_UPI = "UPI"
    const val PAYMENT_MODE_CREDIT = "CREDIT"

    const val CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN =
        "Credit sale needs a customer. Please select or add a customer."
    const val CREDIT_CUSTOMER_REQUIRED_MESSAGE_BN =
        "বাকি বিক্রির জন্য গ্রাহক প্রয়োজন। অনুগ্রহ করে একজন গ্রাহক নির্বাচন করুন বা যোগ করুন।"

    private const val HELD_MODE_REGEX_PATTERN = """\[MODE:(CASH|UPI|CREDIT)\]"""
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
            val messageEn: String = CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN,
            val messageBn: String = CREDIT_CUSTOMER_REQUIRED_MESSAGE_BN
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
     * Resolves the effective received amount displayed in the "Recv" box and used on checkout.
     * - In CREDIT mode, empty/blank input MUST default to ₹0 (never netPayable).
     * - In CASH/UPI modes, empty/blank input defaults to netPayable.
     */
    fun resolveEffectiveReceivedAmount(
        paymentMode: String,
        rawReceivedInput: String,
        netPayable: Double
    ): Double {
        val safeNetPayable = netPayable.coerceAtLeast(0.0)
        val parsed = rawReceivedInput.trim().toDoubleOrNull()?.coerceAtLeast(0.0)
        return if (paymentMode.trim().equals(PAYMENT_MODE_CREDIT, ignoreCase = true)) {
            parsed ?: 0.0
        } else {
            parsed ?: safeNetPayable
        }
    }

    /**
     * Computes the final payment mode, receivedAmount, and dueAmount:
     * - CREDIT with received == 0 -> CREDIT, received = 0, due = netPayable
     * - CREDIT with 0 < received < netPayable -> CREDIT (partial payment), received = received, due = netPayable - received
     * - CREDIT with received >= netPayable -> auto-switches to CASH, received = received, due = 0
     * - CASH / UPI -> unchanged mode, received = effective received, due = 0
     */
    fun resolvePaymentAmounts(
        paymentMode: String,
        rawReceivedInput: String,
        netPayable: Double
    ): ResolvedPayment {
        val safeNetPayable = netPayable.coerceAtLeast(0.0)
        val normalizedMode = paymentMode.trim().uppercase().ifBlank { PAYMENT_MODE_CASH }
        val received = resolveEffectiveReceivedAmount(normalizedMode, rawReceivedInput, safeNetPayable)

        if (normalizedMode == PAYMENT_MODE_CREDIT) {
            if (safeNetPayable <= AMOUNT_EPSILON || received >= safeNetPayable - AMOUNT_EPSILON) {
                return ResolvedPayment(
                    effectivePaymentMode = PAYMENT_MODE_CASH,
                    receivedAmount = received,
                    dueAmount = 0.0,
                    autoSwitchedFromCreditToCash = true
                )
            }
            val due = (safeNetPayable - received).coerceAtLeast(0.0)
            return ResolvedPayment(
                effectivePaymentMode = PAYMENT_MODE_CREDIT,
                receivedAmount = received,
                dueAmount = due,
                autoSwitchedFromCreditToCash = false
            )
        }

        return ResolvedPayment(
            effectivePaymentMode = normalizedMode,
            receivedAmount = received,
            dueAmount = 0.0,
            autoSwitchedFromCreditToCash = false
        )
    }

    /**
     * ViewModel-level Pay submission validation.
     * Always stops Credit sales when selectedCustomer == null before any save/stock/cart mutation.
     */
    fun validateSaleSubmission(
        cartNotEmpty: Boolean,
        paymentMode: String,
        selectedCustomer: Customer?,
        rawReceivedInput: String,
        netPayable: Double,
        allowCreditLimitOverride: Boolean = false
    ): PayValidationResult {
        if (!cartNotEmpty) return PayValidationResult.EmptyCart

        val isCredit = paymentMode.trim().equals(PAYMENT_MODE_CREDIT, ignoreCase = true)
        if (isCredit && selectedCustomer == null) {
            return PayValidationResult.MissingCustomerForCredit()
        }

        val resolved = resolvePaymentAmounts(
            paymentMode = paymentMode,
            rawReceivedInput = rawReceivedInput,
            netPayable = netPayable
        )

        if (resolved.effectivePaymentMode == PAYMENT_MODE_CREDIT &&
            resolved.dueAmount > AMOUNT_EPSILON &&
            selectedCustomer != null
        ) {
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
            return Result.failure(IllegalArgumentException(CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN))
        }
        return Result.success(Unit)
    }

    /**
     * Encodes the active payment mode inside the existing `Sale.notes` string when holding a bill
     * (without adding any new fields to the Firestore/Room schema).
     */
    fun encodeHeldBillNotes(paymentMode: String): String {
        val normalized = when (paymentMode.trim().uppercase()) {
            PAYMENT_MODE_CREDIT -> PAYMENT_MODE_CREDIT
            PAYMENT_MODE_UPI -> PAYMENT_MODE_UPI
            else -> PAYMENT_MODE_CASH
        }
        return "Held Bill [MODE:$normalized]"
    }

    /**
     * Extracts the original payment mode when restoring a held bill.
     */
    fun extractHeldPaymentMode(sale: Sale): String {
        val match = HELD_MODE_REGEX.find(sale.notes)
        if (match != null) {
            return match.groupValues[1].uppercase()
        }
        if (sale.paymentMode.equals(PAYMENT_MODE_CREDIT, ignoreCase = true) || sale.dueAmount > AMOUNT_EPSILON) {
            return PAYMENT_MODE_CREDIT
        }
        if (sale.paymentMode.equals(PAYMENT_MODE_UPI, ignoreCase = true)) {
            return PAYMENT_MODE_UPI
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
