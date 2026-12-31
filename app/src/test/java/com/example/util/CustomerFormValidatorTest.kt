package com.example.util

import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.model.LedgerEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerFormValidatorTest {

    @Test
    fun adminWithoutPhoneAndPhoto_isAllowedWithWarning() {
        val result = CustomerFormValidator.validateNewCustomer(
            name = "Ramesh Das",
            phone = "",
            photoUri = "",
            previousDueText = "500",
            previousDueNote = "",
            isAdmin = true,
            isBn = false
        )
        assertTrue(result.isValid)
        assertNull(result.errorMessage)
        assertNotNull(result.warningMessage)
        assertEquals(CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH, result.phonePhotoStatus)
        assertEquals(500.0, result.parsedPreviousDue, 0.0001)
        assertEquals("Opening Due", result.normalizedDueNote)
    }

    @Test
    fun staffWithoutPhoneAndPhoto_isBlockedWithError() {
        val result = CustomerFormValidator.validateNewCustomer(
            name = "Ramesh Das",
            phone = "   ",
            photoUri = "",
            previousDueText = "",
            previousDueNote = "",
            isAdmin = false,
            isBn = false
        )
        assertFalse(result.isValid)
        assertNotNull(result.errorMessage)
        assertNull(result.warningMessage)
        assertEquals(CustomerPhonePhotoStatus.STAFF_BLOCKED_MISSING_BOTH, result.phonePhotoStatus)
    }

    @Test
    fun staffWithPhotoAndNoPhone_isAllowedWithoutWarning() {
        val result = CustomerFormValidator.validateNewCustomer(
            name = "Ramesh Das",
            phone = "",
            photoUri = "data:image/jpeg;base64,/9j/4AAQ",
            previousDueText = "250.50",
            previousDueNote = "Old paper register",
            isAdmin = false,
            isBn = false
        )
        assertTrue(result.isValid)
        assertNull(result.errorMessage)
        assertNull(result.warningMessage)
        assertEquals(CustomerPhonePhotoStatus.OK, result.phonePhotoStatus)
        assertEquals(250.5, result.parsedPreviousDue, 0.0001)
        assertEquals("Old paper register", result.normalizedDueNote)
    }

    @Test
    fun staffWithPhoneAndNoPhoto_isAllowedWithoutWarning() {
        val result = CustomerFormValidator.validateNewCustomer(
            name = "Suman Roy",
            phone = "9876543210",
            photoUri = "",
            previousDueText = "",
            previousDueNote = "",
            isAdmin = false,
            isBn = false
        )
        assertTrue(result.isValid)
        assertNull(result.errorMessage)
        assertNull(result.warningMessage)
        assertEquals(CustomerPhonePhotoStatus.OK, result.phonePhotoStatus)
        assertEquals(0.0, result.parsedPreviousDue, 0.0001)
    }

    @Test
    fun negativeOrInvalidPreviousDue_isBlocked() {
        val neg = CustomerFormValidator.validateNewCustomer(
            name = "Suman Roy",
            phone = "9876543210",
            photoUri = "",
            previousDueText = "-100",
            previousDueNote = "",
            isAdmin = true,
            isBn = false
        )
        assertFalse(neg.isValid)
        assertNotNull(neg.errorMessage)

        val bad = CustomerFormValidator.validateNewCustomer(
            name = "Suman Roy",
            phone = "9876543210",
            photoUri = "",
            previousDueText = "abc",
            previousDueNote = "",
            isAdmin = true,
            isBn = false
        )
        assertFalse(bad.isValid)
        assertNotNull(bad.errorMessage)
    }

    @Test
    fun blankName_isBlockedEvenForAdmin() {
        val result = CustomerFormValidator.validateNewCustomer(
            name = "  ",
            phone = "9876543210",
            photoUri = "",
            previousDueText = "0",
            previousDueNote = "",
            isAdmin = true,
            isBn = false
        )
        assertFalse(result.isValid)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun isAdminSession_resolvesOwnerStaffAndTempUnlock() {
        val staffUser = AuthUser(uid = "s1", email = "s@x.com", displayName = "Staff", role = UserRole.EMPLOYEE)
        val adminUser = AuthUser(uid = "a1", email = "a@x.com", displayName = "Admin", role = UserRole.ADMIN)

        assertTrue(CustomerFormValidator.isAdminSession(staffUser, StaffAccessEngine.OWNER_PROFILE_ID, false))
        assertTrue(CustomerFormValidator.isAdminSession(staffUser, "emp_1", true))
        assertTrue(CustomerFormValidator.isAdminSession(adminUser, "emp_1", false))
        assertFalse(CustomerFormValidator.isAdminSession(staffUser, "emp_1", false))
    }

    @Test
    fun openingDueLedgerEntry_calculatesBalanceWithoutDoubleCountingAndPreservesProofPhoto() {
        val entry = LedgerEntry(
            id = "open-1",
            partyType = "CUSTOMER",
            partyId = "cust-1",
            partyName = "Ramesh Das",
            type = "OPENING_BALANCE",
            amount = 750.0,
            note = "Old register balance",
            referenceId = "OPENING",
            proofPhotoUri = "data:image/jpeg;base64,PROOF123"
        )
        val balance = LedgerCalculator.calculateCustomerBalance("cust-1", listOf(entry))
        assertEquals(750.0, balance, 0.0001)
        assertEquals("data:image/jpeg;base64,PROOF123", entry.proofPhotoUri)
    }
}
