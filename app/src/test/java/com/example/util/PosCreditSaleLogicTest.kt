package com.example.util

import com.example.data.model.Customer
import com.example.data.model.Sale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosCreditSaleLogicTest {

    private val testCustomer = Customer(
        id = "cust-1",
        name = "Ramesh Das",
        phone = "9876543210",
        balance = 400.0,
        creditLimit = 1000.0
    )

    private val noLimitCustomer = Customer(
        id = "cust-2",
        name = "Sita Roy",
        phone = "9123456789",
        balance = 2500.0,
        creditLimit = 0.0
    )

    @Test
    fun creditSaleWithoutCustomer_isBlockedWithExactMessage() {
        val result = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = null,
            rawReceivedInput = "",
            netPayable = 350.0
        )

        assertTrue(result is PosCreditSaleLogic.PayValidationResult.MissingCustomerForCredit)
        val missing = result as PosCreditSaleLogic.PayValidationResult.MissingCustomerForCredit
        assertEquals(
            "Credit sale needs a customer. Please select or add a customer.",
            missing.localizedMessage(isBn = false)
        )
        assertTrue(PosCreditSaleLogic.isCreditMissingCustomer("CREDIT", null))
        assertFalse(PosCreditSaleLogic.isCreditMissingCustomer("CREDIT", testCustomer))
    }

    @Test
    fun creditSaleDefaultRecv_isZeroNotNetPayable() {
        val recv = PosCreditSaleLogic.resolveEffectiveReceivedAmount(
            paymentMode = "CREDIT",
            rawReceivedInput = "",
            netPayable = 500.0
        )
        assertEquals(0.0, recv, 0.001)

        val validation = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = testCustomer,
            rawReceivedInput = "",
            netPayable = 500.0
        )

        assertTrue(validation is PosCreditSaleLogic.PayValidationResult.Valid)
        val resolved = (validation as PosCreditSaleLogic.PayValidationResult.Valid).resolvedPayment
        assertEquals("CREDIT", resolved.effectivePaymentMode)
        assertEquals(0.0, resolved.receivedAmount, 0.001)
        assertEquals(500.0, resolved.dueAmount, 0.001)
        assertFalse(resolved.autoSwitchedFromCreditToCash)
    }

    @Test
    fun creditSalePartialPayment_splitsPaidAndDueCorrectly() {
        val validation = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = testCustomer,
            rawReceivedInput = "150",
            netPayable = 500.0
        )

        assertTrue(validation is PosCreditSaleLogic.PayValidationResult.Valid)
        val resolved = (validation as PosCreditSaleLogic.PayValidationResult.Valid).resolvedPayment
        assertEquals("CREDIT", resolved.effectivePaymentMode)
        assertEquals(150.0, resolved.receivedAmount, 0.001)
        assertEquals(350.0, resolved.dueAmount, 0.001)
        assertFalse(resolved.autoSwitchedFromCreditToCash)
    }

    @Test
    fun creditSaleFullOrExcessPayment_autoSwitchesToCashWithZeroDue() {
        val exactValidation = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = testCustomer,
            rawReceivedInput = "500",
            netPayable = 500.0
        )
        assertTrue(exactValidation is PosCreditSaleLogic.PayValidationResult.Valid)
        val exactResolved = (exactValidation as PosCreditSaleLogic.PayValidationResult.Valid).resolvedPayment
        assertEquals("CASH", exactResolved.effectivePaymentMode)
        assertEquals(500.0, exactResolved.receivedAmount, 0.001)
        assertEquals(0.0, exactResolved.dueAmount, 0.001)
        assertTrue(exactResolved.autoSwitchedFromCreditToCash)

        val excessValidation = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = testCustomer,
            rawReceivedInput = "600",
            netPayable = 500.0
        )
        assertTrue(excessValidation is PosCreditSaleLogic.PayValidationResult.Valid)
        val excessResolved = (excessValidation as PosCreditSaleLogic.PayValidationResult.Valid).resolvedPayment
        assertEquals("CASH", excessResolved.effectivePaymentMode)
        assertEquals(600.0, excessResolved.receivedAmount, 0.001)
        assertEquals(0.0, excessResolved.dueAmount, 0.001)
        assertTrue(excessResolved.autoSwitchedFromCreditToCash)
    }

    @Test
    fun cashAndUpiModes_allowNoCustomerAndDefaultRecvToNetPayable() {
        for (mode in listOf("CASH", "UPI")) {
            assertEquals(
                420.0,
                PosCreditSaleLogic.resolveEffectiveReceivedAmount(mode, "", 420.0),
                0.001
            )
            val result = PosCreditSaleLogic.validateSaleSubmission(
                cartNotEmpty = true,
                paymentMode = mode,
                selectedCustomer = null,
                rawReceivedInput = "",
                netPayable = 420.0
            )
            assertTrue(result is PosCreditSaleLogic.PayValidationResult.Valid)
            val resolved = (result as PosCreditSaleLogic.PayValidationResult.Valid).resolvedPayment
            assertEquals(mode, resolved.effectivePaymentMode)
            assertEquals(420.0, resolved.receivedAmount, 0.001)
            assertEquals(0.0, resolved.dueAmount, 0.001)
            assertFalse(PosCreditSaleLogic.isCreditMissingCustomer(mode, null))
        }
    }

    @Test
    fun creditLimitExceeded_warnsAndBlocksUntilOverride() {
        // Customer has balance 400, creditLimit 1000 -> due 700 pushes balance to 1100 (> 1000)
        val blocked = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = testCustomer,
            rawReceivedInput = "100",
            netPayable = 800.0,
            allowCreditLimitOverride = false
        )
        assertTrue(blocked is PosCreditSaleLogic.PayValidationResult.CreditLimitExceeded)
        val warn = blocked as PosCreditSaleLogic.PayValidationResult.CreditLimitExceeded
        assertEquals(400.0, warn.currentBalance, 0.001)
        assertEquals(700.0, warn.newDue, 0.001)
        assertEquals(1100.0, warn.projectedBalance, 0.001)
        assertEquals(1000.0, warn.creditLimit, 0.001)

        // When owner explicitly overrides -> allowed
        val overridden = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = testCustomer,
            rawReceivedInput = "100",
            netPayable = 800.0,
            allowCreditLimitOverride = true
        )
        assertTrue(overridden is PosCreditSaleLogic.PayValidationResult.Valid)

        // Customer without a credit limit (0.0) -> allowed without warning
        val unlimited = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = "CREDIT",
            selectedCustomer = noLimitCustomer,
            rawReceivedInput = "",
            netPayable = 5000.0
        )
        assertTrue(unlimited is PosCreditSaleLogic.PayValidationResult.Valid)
    }

    @Test
    fun heldBillWithCreditMode_preservesModeAndRevalidatesOnRestore() {
        val notes = PosCreditSaleLogic.encodeHeldBillNotes("CREDIT")
        val heldSale = Sale(
            id = "held-1",
            datetime = 1000L,
            totalAmount = 300.0,
            finalAmount = 300.0,
            paymentMode = "HOLD",
            customerId = "",
            isHeld = true,
            notes = notes
        )

        val restoredMode = PosCreditSaleLogic.extractHeldPaymentMode(heldSale)
        assertEquals("CREDIT", restoredMode)

        // Re-running validation on restored Credit held bill without customer must stop
        val result = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = true,
            paymentMode = restoredMode,
            selectedCustomer = null,
            rawReceivedInput = "",
            netPayable = heldSale.finalAmount
        )
        assertTrue(result is PosCreditSaleLogic.PayValidationResult.MissingCustomerForCredit)
    }

    @Test
    fun repositoryGuard_rejectsCreditOrPositiveDueSaleWithoutCustomer() {
        val badCreditSale = Sale(
            id = "sale-bad-1",
            datetime = 1000L,
            totalAmount = 200.0,
            finalAmount = 200.0,
            paymentMode = "CREDIT",
            customerId = "",
            receivedAmount = 0.0,
            dueAmount = 200.0,
            isHeld = false
        )
        assertTrue(PosCreditSaleLogic.validateRepositorySale(badCreditSale).isFailure)

        val badDueSale = badCreditSale.copy(paymentMode = "CASH", dueAmount = 50.0)
        assertTrue(PosCreditSaleLogic.validateRepositorySale(badDueSale).isFailure)

        val validCreditSale = badCreditSale.copy(customerId = "cust-1", customerName = "Ramesh Das")
        assertTrue(PosCreditSaleLogic.validateRepositorySale(validCreditSale).isSuccess)

        val validCashSale = badCreditSale.copy(paymentMode = "CASH", receivedAmount = 200.0, dueAmount = 0.0)
        assertTrue(PosCreditSaleLogic.validateRepositorySale(validCashSale).isSuccess)

        val heldSale = badCreditSale.copy(isHeld = true, paymentMode = "HOLD")
        assertTrue(PosCreditSaleLogic.validateRepositorySale(heldSale).isSuccess)
    }

    @Test
    fun emptyCart_returnsEmptyCartValidation() {
        val result = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = false,
            paymentMode = "CREDIT",
            selectedCustomer = null,
            rawReceivedInput = "",
            netPayable = 0.0
        )
        assertTrue(result is PosCreditSaleLogic.PayValidationResult.EmptyCart)
    }

    @Test
    fun settlementPreview_computesChangeToReturnAndBalanceDueAccurately() {
        // Customer tenders ₹100 for a ₹10 bill (exact screenshot scenario) -> ₹90.00 change
        val changePreview = PosCreditSaleLogic.calculateSettlementPreview(
            effectiveReceived = 100.0,
            netPayable = 10.0
        )
        assertTrue(changePreview.hasChangeToReturn)
        assertFalse(changePreview.hasBalanceDue)
        assertFalse(changePreview.isExact)
        assertEquals(90.0, changePreview.changeToReturn, 0.001)
        assertEquals(0.0, changePreview.balanceDue, 0.001)

        // Customer tenders ₹40 for a ₹100 bill -> ₹60.00 balance due
        val duePreview = PosCreditSaleLogic.calculateSettlementPreview(
            effectiveReceived = 40.0,
            netPayable = 100.0
        )
        assertFalse(duePreview.hasChangeToReturn)
        assertTrue(duePreview.hasBalanceDue)
        assertFalse(duePreview.isExact)
        assertEquals(0.0, duePreview.changeToReturn, 0.001)
        assertEquals(60.0, duePreview.balanceDue, 0.001)

        // Exact payment -> 0 change, 0 due
        val exactPreview = PosCreditSaleLogic.calculateSettlementPreview(
            effectiveReceived = 10.0,
            netPayable = 10.0
        )
        assertFalse(exactPreview.hasChangeToReturn)
        assertFalse(exactPreview.hasBalanceDue)
        assertTrue(exactPreview.isExact)
        assertEquals(0.0, exactPreview.changeToReturn, 0.001)
        assertEquals(0.0, exactPreview.balanceDue, 0.001)
    }
}
