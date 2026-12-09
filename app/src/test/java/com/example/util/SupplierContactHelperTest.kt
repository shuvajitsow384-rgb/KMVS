package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SupplierContactHelperTest {

    @Test
    fun formatDisplayPhone_normalizesIndianMobileNumbers() {
        assertEquals("+917318864160", SupplierContactHelper.formatDisplayPhone("7318864160"))
        assertEquals("+917318864160", SupplierContactHelper.formatDisplayPhone("0 73188-64160"))
        assertEquals("+917318864160", SupplierContactHelper.formatDisplayPhone("+91 73188 64160"))
        assertEquals("+917318864160", SupplierContactHelper.formatDisplayPhone("917318864160"))
    }

    @Test
    fun formatDisplayPhone_handlesBlankAndShortNumbers() {
        assertEquals("", SupplierContactHelper.formatDisplayPhone(null))
        assertEquals("", SupplierContactHelper.formatDisplayPhone("   "))
        assertEquals("2244-5566", SupplierContactHelper.formatDisplayPhone(" 2244-5566 "))
    }

    @Test
    fun buildDialUriString_normalizesStandardIndianMobiles() {
        assertEquals("tel:+917318864160", SupplierContactHelper.buildDialUriString("7318864160"))
        assertEquals("tel:+917318864160", SupplierContactHelper.buildDialUriString("073188-64160"))
        assertEquals("tel:+917318864160", SupplierContactHelper.buildDialUriString("+91 73188 64160"))
    }

    @Test
    fun buildDialUriString_fallsBackForLocalLandlinesAndShortNumbers() {
        assertEquals("tel:22445566", SupplierContactHelper.buildDialUriString("2244-5566"))
        assertEquals("tel:1800123", SupplierContactHelper.buildDialUriString("1800-123"))
        assertEquals("tel:+44123456", SupplierContactHelper.buildDialUriString("+44 123-456"))
    }

    @Test
    fun buildDialUriString_returnsNullForBlankOrInvalidPhone() {
        assertNull(SupplierContactHelper.buildDialUriString(null))
        assertNull(SupplierContactHelper.buildDialUriString(""))
        assertNull(SupplierContactHelper.buildDialUriString("   "))
        assertNull(SupplierContactHelper.buildDialUriString("abc"))
        assertNull(SupplierContactHelper.buildDialUriString("12"))
        assertNull(SupplierContactHelper.buildDialUriString("0000000000"))
    }

    @Test
    fun buildWhatsAppUriString_buildsWaMeUrlForValid10DigitMobiles() {
        assertEquals("https://wa.me/917318864160", SupplierContactHelper.buildWhatsAppUriString("7318864160"))
        assertEquals("https://wa.me/917318864160", SupplierContactHelper.buildWhatsAppUriString("+91 73188-64160"))
        assertEquals("https://wa.me/917318864160", SupplierContactHelper.buildWhatsAppUriString("0 73188 64160"))
    }

    @Test
    fun buildWhatsAppUriString_returnsNullForShortOrInvalidNumbers() {
        assertNull(SupplierContactHelper.buildWhatsAppUriString(null))
        assertNull(SupplierContactHelper.buildWhatsAppUriString(""))
        assertNull(SupplierContactHelper.buildWhatsAppUriString("2244-5566"))
        assertNull(SupplierContactHelper.buildWhatsAppUriString("12345"))
        assertNull(SupplierContactHelper.buildWhatsAppUriString("0000000000"))
    }
}
