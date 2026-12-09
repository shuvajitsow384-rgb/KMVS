package com.example.util

import android.app.Activity
import android.telephony.SmsManager
import com.example.notifications.KhataSmsRetryWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataSmsReliabilityTest {

    private val validToken = "abc123tokenXYZ98765432109876543210"

    @Test
    fun normalizesAllIndianPhoneFormatsToStrictE164() {
        // Real case: Rana Roy (+91 86173 56395) / Messages showing 086173 56395
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("086173 56395"))
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("+91 86173 56395"))
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("918617356395"))
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("0091 86173 56395"))
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("+086173 56395"))
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("091-86173-56395"))
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("+91 08617356395"))
        assertEquals("+918617356395", CustomerNotificationService.normalizePhoneNumber("8617356395"))

        // Unified normalizer helper in KhataUtils delegates identically
        assertEquals("+918617356395", KhataUtils.normalizeCustomerPhone("086173 56395"))
        assertEquals("+918617356395", CustomerNotificationService.formatDisplayPhone("086173 56395"))

        // Invalid numbers still rejected
        assertNull(CustomerNotificationService.normalizePhoneNumber(""))
        assertNull(CustomerNotificationService.normalizePhoneNumber("0000000000"))
        assertNull(CustomerNotificationService.normalizePhoneNumber("0000012345"))
        assertNull(CustomerNotificationService.normalizePhoneNumber("910000012345"))
        assertNull(CustomerNotificationService.normalizePhoneNumber("12345"))
    }

    @Test
    fun mapsAllSmsManagerResultCodesToReadableReasons() {
        assertEquals("", CustomerNotificationService.mapSmsResultCodeToReason(Activity.RESULT_OK))
        assertEquals(
            "no signal",
            CustomerNotificationService.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_NO_SERVICE)
        )
        assertEquals(
            "airplane/radio off",
            CustomerNotificationService.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_RADIO_OFF)
        )
        assertEquals(
            "SMS limit exceeded (Android blocked)",
            CustomerNotificationService.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_LIMIT_EXCEEDED)
        )
        assertEquals(
            "SMS limit exceeded (Android blocked)",
            CustomerNotificationService.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED)
        )
        assertEquals(
            "null PDU",
            CustomerNotificationService.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_NULL_PDU)
        )
        assertEquals(
            "generic failure",
            CustomerNotificationService.mapSmsResultCodeToReason(SmsManager.RESULT_ERROR_GENERIC_FAILURE)
        )
        assertEquals(
            "no SIM",
            CustomerNotificationService.mapSmsResultCodeToReason(21) // RESULT_NO_RESOURCES
        )

        assertTrue(CustomerNotificationService.isNoServiceResultCode(SmsManager.RESULT_ERROR_NO_SERVICE))
        assertTrue(CustomerNotificationService.isNoServiceResultCode(SmsManager.RESULT_ERROR_RADIO_OFF))
        assertFalse(CustomerNotificationService.isNoServiceResultCode(SmsManager.RESULT_ERROR_GENERIC_FAILURE))
        assertEquals("RESULT_OK", CustomerNotificationService.formatSmsResultCodeName(Activity.RESULT_OK))
        assertEquals(
            "RESULT_ERROR_NO_SERVICE",
            CustomerNotificationService.formatSmsResultCodeName(SmsManager.RESULT_ERROR_NO_SERVICE)
        )
    }

    @Test
    fun schedulesExactlyThreeAutoRetriesAtTwoMinTenMinOneHour() {
        assertEquals(3, KhataSmsRetryWorker.MAX_AUTO_RETRIES)
        assertEquals(listOf(2L, 10L, 60L), KhataSmsRetryWorker.RETRY_DELAYS_MINUTES)
        assertEquals(2L, KhataSmsRetryWorker.delayMinutesForNextAttempt(0))
        assertEquals(10L, KhataSmsRetryWorker.delayMinutesForNextAttempt(1))
        assertEquals(60L, KhataSmsRetryWorker.delayMinutesForNextAttempt(2))
        assertNull(KhataSmsRetryWorker.delayMinutesForNextAttempt(3))
        assertNull(KhataSmsRetryWorker.delayMinutesForNextAttempt(4))
    }

    @Test
    fun buildsSingleCombinedShortSmsWithCurrentTotalDueAndTwoDecimals() {
        val msg = CustomerNotificationService.buildCombinedRetryMessagePure(
            shopName = "Kali Mata Variety Store",
            customerName = "Rana Roy",
            currentTotalDue = 478.0,
            shareToken = validToken,
            shortSms = true
        )
        assertEquals(
            "Kali Mata Variety Store\nমোট বকেয়া: ₹478.00\nhttps://kmvs-49221.web.app/khata/?t=$validToken",
            msg
        )
        assertTrue(msg.contains("₹478.00"))
        assertFalse(msg.contains("UPI ID"))
        assertEquals(2, CustomerNotificationService.estimateSmsParts(msg))
    }
}
