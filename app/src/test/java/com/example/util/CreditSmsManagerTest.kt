package com.example.util

import android.telephony.SmsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CreditSmsManagerTest {

    @Test
    fun normalizePhoneNumber_handlesIndianLocalSpacesDashesLeadingZeroAndIntl() {
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("9876543210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("98765 43210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("98765-43210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("09876543210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("0 98765-43210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("+91 98765-43210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("919876543210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("0091 98765 43210"))
        assertEquals("+919876543210", CreditSmsManager.normalizePhoneNumber("+91 09876543210"))
    }

    @Test
    fun normalizePhoneNumber_returnsNullForMissingOrInvalidNumbers() {
        assertNull(CreditSmsManager.normalizePhoneNumber(null))
        assertNull(CreditSmsManager.normalizePhoneNumber(""))
        assertNull(CreditSmsManager.normalizePhoneNumber("   "))
        assertNull(CreditSmsManager.normalizePhoneNumber("12345"))
        assertNull(CreditSmsManager.normalizePhoneNumber("0000000000"))
        assertNull(CreditSmsManager.normalizePhoneNumber("not-a-number"))
    }

    @Test
    fun buildCreditSaleMessage_includesShopCustomerBillDueAndDateInEnglishAndBengali() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 24, 14, 30, 0)
        }
        val enMsg = CreditSmsManager.buildCreditSaleMessage(
            shopName = "Kali Mata Variety Store",
            customerName = "Ramesh Das",
            billAmount = 250.5,
            totalDue = 650.0,
            timestampMillis = cal.timeInMillis,
            isBn = false
        )
        assertTrue(enMsg.contains("Kali Mata Variety Store"))
        assertTrue(enMsg.contains("Ramesh Das"))
        assertTrue(enMsg.contains("250.50"))
        assertTrue(enMsg.contains("650.00"))
        assertTrue(enMsg.contains("24/11/2026"))

        val bnMsg = CreditSmsManager.buildCreditSaleMessage(
            shopName = "কালী মাতা ভ্যারাইটি স্টোর",
            customerName = "রমেশ দাস",
            billAmount = 250.5,
            totalDue = 650.0,
            timestampMillis = cal.timeInMillis,
            isBn = true
        )
        assertTrue(bnMsg.contains("কালী মাতা ভ্যারাইটি স্টোর"))
        assertTrue(bnMsg.contains("রমেশ দাস"))
        assertTrue(bnMsg.contains("250.50"))
        assertTrue(bnMsg.contains("650.00"))
        assertTrue(bnMsg.contains("24/11/2026"))
    }

    @Test
    fun mapSmsResultCodeToReason_mapsAllStandardErrorCodes() {
        assertEquals(
            "Generic failure",
            CreditSmsManager.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_GENERIC_FAILURE)
        )
        assertEquals(
            "Generic failure (code 21)",
            CreditSmsManager.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_GENERIC_FAILURE, 21)
        )
        assertEquals(
            "No cellular service",
            CreditSmsManager.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_NO_SERVICE)
        )
        assertEquals(
            "Null PDU",
            CreditSmsManager.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_NULL_PDU)
        )
        assertEquals(
            "Radio off (Airplane mode)",
            CreditSmsManager.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_RADIO_OFF)
        )
    }
}
