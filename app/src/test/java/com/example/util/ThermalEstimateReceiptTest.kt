package com.example.util

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalEstimateReceiptTest {

    private val storeProfile = ReceiptStoreProfile(
        storeName = "Kali Mata Variety Store",
        storeNameBn = "কালী মাতা ভ্যারাইটি স্টোর",
        address = "Main Road",
        phone = "9876543210",
        upiVpa = "shopowner@okaxis"
    )

    private fun sampleItems(): List<SaleItem> = listOf(
        SaleItem(
            id = "",
            saleId = "",
            productId = "p1",
            productNameEn = "Rice",
            productNameBn = "চাল",
            unitType = "kg",
            quantity = 2.0,
            unitPrice = 60.0,
            subtotal = 120.0
        ),
        SaleItem(
            id = "",
            saleId = "",
            productId = "p2",
            productNameEn = "Soap",
            productNameBn = "সাবান",
            unitType = "piece",
            quantity = 1.0,
            unitPrice = 40.0,
            subtotal = 40.0
        )
    )

    @Test
    fun englishEstimate_showsBanner_noBillNo_noPaymentRows_noPrevDueWhenWalkIn() {
        val sale = Sale(
            id = "",
            datetime = 1735689600000L,
            totalAmount = 160.0,
            discount = 10.0,
            finalAmount = 150.0,
            paymentMode = "CASH",
            customerId = "",
            customerName = "",
            previousBalance = 0.0
        )

        val doc = ThermalPrintingService.buildReceiptDocument(
            sale = sale,
            items = sampleItems(),
            isBengali = false,
            storeProfile = storeProfile,
            includeUpiQr = true,
            isEstimate = true
        )

        assertEquals("ESTIMATE - NOT PAID", doc.estimateBannerLine)
        assertEquals("", doc.billNoLine)
        assertEquals("NET TOTAL", doc.netTotalRow.label)
        assertEquals("₹150.00", doc.netTotalRow.value)
        assertTrue(doc.postNetTotals.isEmpty())
        assertNull(doc.upiQrBlock)
    }

    @Test
    fun bengaliEstimate_withCustomerPrevDue_andCreditMode_showsPayableAndUpiQr() {
        val sale = Sale(
            id = "",
            datetime = 1735689600000L,
            totalAmount = 160.0,
            discount = 10.0,
            finalAmount = 150.0,
            paymentMode = "CREDIT",
            customerId = "cust_1",
            customerName = "Raju",
            previousBalance = 250.0
        )

        val doc = ThermalPrintingService.buildReceiptDocument(
            sale = sale,
            items = sampleItems(),
            isBengali = true,
            storeProfile = storeProfile,
            includeUpiQr = true,
            isEstimate = true
        )

        assertEquals("আনুমানিক বিল - টাকা পাওয়া হয়নি", doc.estimateBannerLine)
        assertEquals("", doc.billNoLine)
        assertEquals("এই বিলের মোট", doc.netTotalRow.label)
        assertEquals(2, doc.postNetTotals.size)
        assertEquals("আগের বকেয়া", doc.postNetTotals[0].label)
        assertEquals("মোট প্রদেয়", doc.postNetTotals[1].label)

        val qr = doc.upiQrBlock
        assertNotNull(qr)
        assertEquals(400.0, qr!!.amount, 0.001)
        assertTrue(qr.upiUrl.contains("am=400.00"))
        assertTrue(qr.upiUrl.contains("tn=Estimate"))
    }

    @Test
    fun estimateUpiQr_onlyAppearsForUpiOrCreditOrSplitWithUpi() {
        val items = sampleItems()

        val cashWithDue = Sale(
            id = "",
            totalAmount = 160.0,
            discount = 10.0,
            finalAmount = 150.0,
            paymentMode = "CASH",
            customerId = "cust_1",
            customerName = "Raju",
            previousBalance = 250.0
        )
        val cashDoc = ThermalPrintingService.buildReceiptDocument(
            sale = cashWithDue,
            items = items,
            isBengali = false,
            storeProfile = storeProfile,
            includeUpiQr = true,
            isEstimate = true
        )
        assertNull(cashDoc.upiQrBlock)
        assertEquals(2, cashDoc.postNetTotals.size)

        val upiWalkIn = cashWithDue.copy(paymentMode = "UPI", customerId = "", previousBalance = 0.0)
        val upiDoc = ThermalPrintingService.buildReceiptDocument(
            sale = upiWalkIn,
            items = items,
            isBengali = false,
            storeProfile = storeProfile,
            includeUpiQr = true,
            isEstimate = true
        )
        assertNotNull(upiDoc.upiQrBlock)
        assertEquals(150.0, upiDoc.upiQrBlock!!.amount, 0.001)
        assertTrue(upiDoc.upiQrBlock!!.upiUrl.contains("am=150.00"))
        assertTrue(upiDoc.upiQrBlock!!.upiUrl.contains("tn=Estimate"))

        val splitWalkIn = upiWalkIn.copy(
            paymentMode = SplitPaymentLogic.PAYMENT_MODE_SPLIT,
            notes = SplitPaymentLogic.encodeSplitNotes("", cashApplied = 90.0, upiApplied = 60.0)
        )
        val splitDoc = ThermalPrintingService.buildReceiptDocument(
            sale = splitWalkIn,
            items = items,
            isBengali = false,
            storeProfile = storeProfile,
            includeUpiQr = true,
            isEstimate = true
        )
        assertNotNull(splitDoc.upiQrBlock)
        assertEquals(60.0, splitDoc.upiQrBlock!!.amount, 0.001)
    }

    @Test
    fun regularReceipt_remainsUnchangedWhenIsEstimateFalse() {
        val sale = Sale(
            id = "sale_abc123",
            datetime = 1735689600000L,
            totalAmount = 160.0,
            discount = 10.0,
            finalAmount = 150.0,
            paymentMode = "CASH",
            receivedAmount = 200.0
        )

        val doc = ThermalPrintingService.buildReceiptDocument(
            sale = sale,
            items = sampleItems(),
            isBengali = false,
            storeProfile = storeProfile,
            includeUpiQr = true,
            isEstimate = false
        )

        assertNull(doc.estimateBannerLine)
        assertTrue(doc.billNoLine.contains("#ABC123"))
        assertTrue(doc.postNetTotals.isNotEmpty())
        assertNull(doc.upiQrBlock)
    }
}
