package com.example.util

import com.example.data.model.Customer
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CustomerNotificationServiceTest {

    private val validToken = "abc123tokenXYZ98765432109876543210"

    private fun fixedTimestamp(): Long = Calendar.getInstance().apply {
        set(2026, Calendar.APRIL, 10, 14, 30, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun normalizesIndianAndInternationalPhoneNumbers() {
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("9876543210"))
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("98765 43210"))
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("98765-43210"))
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("09876543210"))
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("+91 98765-43210"))
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("919876543210"))
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("0091 98765 43210"))
        assertEquals("+919876543210", CustomerNotificationService.normalizePhoneNumber("+91 09876543210"))

        assertNull(CustomerNotificationService.normalizePhoneNumber(null))
        assertNull(CustomerNotificationService.normalizePhoneNumber(""))
        assertNull(CustomerNotificationService.normalizePhoneNumber("   "))
        assertNull(CustomerNotificationService.normalizePhoneNumber("12345"))
        assertNull(CustomerNotificationService.normalizePhoneNumber("0000000000"))
        assertNull(CustomerNotificationService.normalizePhoneNumber("not-a-number"))
    }

    @Test
    fun buildsCreditSaleMessageWithExactTemplateAndItemTruncation() {
        val msg = CustomerNotificationService.buildMessage(
            CustomerNotificationEvent(
                type = CustomerNotificationEventType.CREDIT_SALE,
                shopName = "Kali Mata Variety Store",
                customerName = "amal kaka",
                timestampMillis = fixedTimestamp(),
                billAmount = 75.0,
                paidNow = 0.0,
                newTotalDue = 75.0,
                items = listOf(
                    NotificationItem("চাল", 2.0),
                    NotificationItem("ডাল", 1.0),
                    NotificationItem("চিনি", 1.5),
                    NotificationItem("লবণ", 1.0),
                    NotificationItem("বিস্কুট", 3.0)
                ),
                creditDays = 45,
                monthlyInterestRate = 2.0,
                upiVpa = "kmvs@okaxis",
                shareToken = validToken
            )
        )

        assertTrue(msg.startsWith("Kali Mata Variety Store\nনমস্কার Amal Kaka (10/04/26),"))
        assertTrue(msg.contains("আজকের বিল: ₹75.00"))
        assertTrue(msg.contains("জমা: ₹0.00"))
        assertTrue(msg.contains("আজকের বাকি: ₹75.00"))
        assertTrue(msg.contains("আইটেম: চাল ×2, ডাল ×1, চিনি ×1.5, + আরও 2 টি"))
        assertTrue(msg.contains("মোট বকেয়া: ₹75.00"))
        assertTrue(msg.contains("পরিশোধের শেষ তারিখ: 25/05/26 (45 দিন পর মাসিক 2% বিলম্ব সুদ)"))
        assertTrue(msg.contains("💳 UPI ID: kmvs@okaxis"))
        assertTrue(msg.contains("🔗 খাতা ও পেমেন্ট: https://kmvs-49221.web.app/khata/?t=$validToken"))
        assertFalse("Must never include upi:// deep links", msg.contains("upi://"))
        assertTrue(msg.endsWith("ধন্যবাদ!"))
    }

    @Test
    fun buildsCashSaleWithKhataDepositReconcilingCashReceivedEqualsBillPlusDeposit() {
        // Real case from Sale #DBE7AE: bill ₹89, received ₹100, ₹11 deposited to Khata, previous due ₹75 -> new due ₹64
        val sale = Sale(
            id = "sale-uuid-dbe7ae",
            datetime = fixedTimestamp(),
            totalAmount = 89.0,
            discount = 0.0,
            finalAmount = 89.0,
            paymentMode = "CASH",
            customerId = "cust-amal",
            customerName = "Amal Kaka",
            receivedAmount = 100.0,
            dueAmount = 0.0,
            previousBalance = 75.0,
            khataDeposit = 11.0
        )
        val items = listOf(
            SaleItem(
                id = "i1",
                saleId = sale.id,
                productId = "p1",
                productNameEn = "Atta",
                productNameBn = "আটা",
                unitType = "kg",
                quantity = 2.0,
                unitPrice = 44.5,
                subtotal = 89.0
            )
        )
        val customer = Customer(
            id = "cust-amal",
            name = "Amal Kaka",
            phone = "9876543210",
            balance = 64.0,
            shareToken = validToken
        )

        val event = CustomerNotificationService.buildEventForSalePure(
            sale = sale,
            items = items,
            customer = customer,
            upiVpa = "kmvs@okaxis"
        )
        assertNotNull(event)
        assertEquals(CustomerNotificationEventType.CASH_SALE_WITH_KHATA_EFFECT, event!!.type)
        assertEquals(100.0, event.cashReceived, 0.001)
        assertEquals(11.0, event.khataDeposit, 0.001)
        assertEquals(75.0, event.previousDue, 0.001)
        assertEquals(64.0, event.newTotalDue, 0.001)

        val msg = CustomerNotificationService.buildMessage(event)
        assertTrue(msg.contains("আজকের বিল: ₹89.00"))
        assertTrue(msg.contains("নগদ পেয়েছি: ₹100.00"))
        assertTrue(msg.contains("খাতায় জমা: ₹11.00"))
        assertTrue(msg.contains("আগের বকেয়া: ₹75.00"))
        assertTrue(msg.contains("মোট বকেয়া: ₹64.00"))
        assertTrue(msg.contains("💳 UPI ID: kmvs@okaxis"))
        assertTrue(msg.contains("🔗 খাতা ও পেমেন্ট: https://kmvs-49221.web.app/khata/?t=$validToken"))

        // Receipt totals & Khata block for Cash sale with Khata deposit
        val totals = BengaliReceiptTranslator.calculateTotals(sale, items)
        assertTrue(totals.showKhataBlock)
        assertEquals(100.0, totals.received, 0.001)
        assertEquals(11.0, totals.khataDeposit, 0.001)
        assertEquals(75.0, totals.previousDue, 0.001)
        assertEquals(64.0, totals.totalDue, 0.001)
        assertEquals(0.0, totals.change, 0.001)

        // Bengali thermal receipt places Khata block BELOW Payment Mode with no duplicates
        val thermalBn = ThermalPrintingService.buildReceiptDocument(sale, items, isBengali = true)
        assertEquals(
            listOf("পেমেন্ট মাধ্যম", "প্রাপ্ত টাকা", "খাতায় জমা", "আগের বকেয়া", "বর্তমান বকেয়া"),
            thermalBn.postNetTotals.map { it.label }
        )
        assertEquals("₹১০০.০০", thermalBn.postNetTotals[1].value)
        assertEquals("₹১১.০০", thermalBn.postNetTotals[2].value)
        assertEquals("₹৭৫.০০", thermalBn.postNetTotals[3].value)
        assertEquals("₹৬৪.০০", thermalBn.postNetTotals[4].value)
        assertTrue(thermalBn.postNetTotals[4].isBold)

        // English thermal receipt mirrors exact same fields
        val thermalEn = ThermalPrintingService.buildReceiptDocument(sale, items, isBengali = false)
        assertEquals(
            listOf("Payment Mode", "Received", "Khata Deposit", "Previous Due", "Current Due"),
            thermalEn.postNetTotals.map { it.label }
        )
        assertEquals("₹100.00", thermalEn.postNetTotals[1].value)
        assertEquals("₹11.00", thermalEn.postNetTotals[2].value)
        assertEquals("₹75.00", thermalEn.postNetTotals[3].value)
        assertEquals("₹64.00", thermalEn.postNetTotals[4].value)
        assertTrue(thermalEn.postNetTotals[4].isBold)

        // Should prompt after sale when toggle is ON and phone is valid
        assertTrue(CustomerNotificationService.shouldPromptAfterSale(sale, customer, askToggleEnabled = true))
        assertFalse(CustomerNotificationService.shouldPromptAfterSale(sale, customer, askToggleEnabled = false))
        assertFalse(CustomerNotificationService.shouldPromptAfterSale(sale, customer.copy(phone = ""), askToggleEnabled = true))
        assertFalse(CustomerNotificationService.shouldPromptAfterSale(sale, customer.copy(dontSendSms = true), askToggleEnabled = true))
        assertFalse(CustomerNotificationService.shouldPromptAfterKhataChange(customer.copy(dontSendSms = true), previousDue = 75.0, newDue = 85.0, askToggleEnabled = true))
    }

    @Test
    fun buildsPaymentReceivedZeroDueOmittingDueDateAndUpiId() {
        val msg = CustomerNotificationService.buildMessage(
            CustomerNotificationEvent(
                type = CustomerNotificationEventType.PAYMENT_RECEIVED,
                shopName = "Kali Mata Variety Store",
                customerName = "Amal Kaka",
                timestampMillis = fixedTimestamp(),
                amount = 64.0,
                paymentMode = "UPI",
                previousDue = 64.0,
                newTotalDue = 0.0,
                upiVpa = "kmvs@okaxis",
                shareToken = validToken
            )
        )

        assertTrue(msg.contains("পেমেন্ট পেয়েছি: ₹64.00 (UPI)"))
        assertTrue(msg.contains("আগের বকেয়া: ₹64.00"))
        assertTrue(msg.contains("মোট বকেয়া: ₹0.00"))
        assertFalse("Due date must be omitted when newTotalDue is 0", msg.contains("পরিশোধের শেষ তারিখ"))
        assertFalse("UPI ID must be omitted when newTotalDue is 0", msg.contains("UPI ID"))
        assertTrue("Valid Khata link stays visible", msg.contains("🔗 খাতা ও পেমেন্ট: https://kmvs-49221.web.app/khata/?t=$validToken"))
    }

    @Test
    fun buildsManualDebitAndManualCreditMessagesAndOmitsInvalidShareLink() {
        val debitMsg = CustomerNotificationService.buildMessage(
            CustomerNotificationEvent(
                type = CustomerNotificationEventType.MANUAL_DEBIT,
                customerName = "Ramesh Das",
                timestampMillis = fixedTimestamp(),
                amount = 200.0,
                note = "পুরোনো হিসাব",
                previousDue = 100.0,
                newTotalDue = 300.0,
                upiVpa = "kmvs@okaxis",
                shareToken = "short-bad"
            )
        )
        assertTrue(debitMsg.contains("বাকি যোগ হয়েছে: ₹200.00"))
        assertTrue(debitMsg.contains("নোট: পুরোনো হিসাব"))
        assertTrue(debitMsg.contains("আগের বকেয়া: ₹100.00"))
        assertTrue(debitMsg.contains("মোট বকেয়া: ₹300.00"))
        assertFalse("Invalid/short shareToken must omit link line", debitMsg.contains("🔗"))

        val creditMsg = CustomerNotificationService.buildMessage(
            CustomerNotificationEvent(
                type = CustomerNotificationEventType.MANUAL_CREDIT,
                customerName = "Ramesh Das",
                timestampMillis = fixedTimestamp(),
                amount = 50.0,
                note = "",
                previousDue = 300.0,
                newTotalDue = 250.0,
                upiVpa = "kmvs@okaxis",
                shareToken = null
            )
        )
        assertTrue(creditMsg.contains("জমা/সমন্বয়: ₹50.00"))
        assertFalse("Blank note must be omitted", creditMsg.contains("নোট:"))
        assertTrue(creditMsg.contains("আগের বকেয়া: ₹300.00"))
        assertTrue(creditMsg.contains("মোট বকেয়া: ₹250.00"))
        assertFalse("Null shareToken must omit link line", creditMsg.contains("🔗"))
    }

    @Test
    fun buildsShortSmsWithTwoDecimalsAndReducesSmsParts() {
        assertEquals("1.00", CustomerNotificationService.formatAmount(1.0))
        assertEquals("174.50", CustomerNotificationService.formatAmount(174.5))

        val creditEvent = CustomerNotificationEvent(
            type = CustomerNotificationEventType.MANUAL_DEBIT,
            shopName = "Kali Mata Variety Store",
            customerName = "Robin Da",
            timestampMillis = fixedTimestamp(),
            amount = 1.0,
            previousDue = 173.5,
            newTotalDue = 174.5,
            upiVpa = "kmvs@okaxis",
            shareToken = validToken
        )

        val shortCreditMsg = CustomerNotificationService.buildMessage(creditEvent, shortSms = true)
        assertEquals(
            "Kali Mata Variety Store\nবাকি যোগ: ₹1.00\nমোট বকেয়া: ₹174.50\nhttps://kmvs-49221.web.app/khata/?t=$validToken",
            shortCreditMsg
        )
        assertFalse(shortCreditMsg.contains("UPI ID"))
        assertFalse(shortCreditMsg.contains("বিলম্ব সুদ"))
        assertEquals(2, CustomerNotificationService.estimateSmsParts(shortCreditMsg))

        val shortNoLinkMsg = CustomerNotificationService.buildMessage(creditEvent.copy(shareToken = null), shortSms = true)
        assertEquals(1, CustomerNotificationService.estimateSmsParts(shortNoLinkMsg))

        val fullCreditMsg = CustomerNotificationService.buildMessage(creditEvent, shortSms = false)
        assertTrue(CustomerNotificationService.estimateSmsParts(fullCreditMsg) >= 4)

        val paymentEvent = CustomerNotificationEvent(
            type = CustomerNotificationEventType.PAYMENT_RECEIVED,
            shopName = "Kali Mata Variety Store",
            customerName = "Robin Da",
            timestampMillis = fixedTimestamp(),
            amount = 50.0,
            paymentMode = "CASH",
            previousDue = 174.5,
            newTotalDue = 124.5,
            upiVpa = "kmvs@okaxis",
            shareToken = validToken
        )
        val shortPaymentMsg = CustomerNotificationService.buildMessage(paymentEvent, shortSms = true)
        assertEquals(
            "Kali Mata Variety Store\nপেমেন্ট পেয়েছি: ₹50.00\nমোট বকেয়া: ₹124.50\nhttps://kmvs-49221.web.app/khata/?t=$validToken",
            shortPaymentMsg
        )
        assertEquals(3, CustomerNotificationService.estimateSmsParts(shortPaymentMsg))
        val shortPaymentNoLinkMsg = CustomerNotificationService.buildMessage(paymentEvent.copy(shareToken = null), shortSms = true)
        assertEquals(1, CustomerNotificationService.estimateSmsParts(shortPaymentNoLinkMsg))
    }

    @Test
    fun skipsKhataReceiptBlockAndPromptForWalkInCashSale() {
        val walkInSale = Sale(
            id = "walkin-123456",
            datetime = fixedTimestamp(),
            totalAmount = 50.0,
            finalAmount = 50.0,
            paymentMode = "CASH",
            customerId = "",
            customerName = "",
            receivedAmount = 100.0,
            dueAmount = 0.0,
            previousBalance = 0.0,
            khataDeposit = 0.0
        )
        val items = listOf(
            SaleItem(
                id = "w1",
                saleId = walkInSale.id,
                productId = "p1",
                productNameEn = "Biscuit",
                productNameBn = "বিস্কুট",
                unitType = "pack",
                quantity = 2.0,
                unitPrice = 25.0,
                subtotal = 50.0
            )
        )

        val totals = BengaliReceiptTranslator.calculateTotals(walkInSale, items)
        assertFalse(totals.showKhataBlock)
        assertTrue(BengaliReceiptTranslator.buildKhataReceiptRows(totals, isBengali = true).isEmpty())
        assertEquals(50.0, totals.change, 0.001)
        assertNull(CustomerNotificationService.buildEventForSalePure(walkInSale, items))
        assertFalse(CustomerNotificationService.shouldPromptAfterSale(walkInSale, null, askToggleEnabled = true))
    }
}
