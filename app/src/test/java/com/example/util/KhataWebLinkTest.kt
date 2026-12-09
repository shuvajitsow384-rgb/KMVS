package com.example.util

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataWebLinkTest {

    @Test
    fun generateShareToken_producesAtLeast32UrlSafeUniqueChars() {
        val allowed = Regex("^[A-Za-z0-9_-]{32,}$")
        val tokens = (1..25).map { KhataLinkHelper.generateShareToken() }

        tokens.forEach { token ->
            assertTrue("Expected token >= 32 chars, was ${token.length}", token.length >= 32)
            assertTrue("Expected URL-safe token, got $token", allowed.matches(token))
            assertTrue("Token failed helper validation: $token", KhataLinkHelper.isValidShareToken(token))
        }

        assertEquals(25, tokens.toSet().size)
        assertFalse(KhataLinkHelper.isValidShareToken("a1b2c3d4"))
        assertFalse(KhataLinkHelper.isValidShareToken("invalid/token?with+bad=chars_0123456789"))
    }

    @Test
    fun buildWebKhataUrl_usesWebBaseUrlAndQueryParam() {
        val token = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789"
        assertEquals(
            "${KhataLinkHelper.WEB_BASE_URL}/khata/?t=$token",
            KhataLinkHelper.buildWebKhataUrl(token)
        )
        assertEquals(
            "https://kmvs-49221.web.app/khata/?t=$token",
            KhataUtils.getWebKhataUrl(token)
        )
        assertEquals(
            "https://custom.example.org/khata/?t=$token",
            KhataLinkHelper.buildWebKhataUrl(token, "https://custom.example.org/khata")
        )
    }

    @Test
    fun buildBilingualShareMessage_includesStoreCustomerDueAndUrl() {
        val token = "SecureToken_0123456789_ABCDEFGHIJKLMN"
        val url = KhataLinkHelper.buildWebKhataUrl(token)
        val message = KhataLinkHelper.buildBilingualShareMessage(
            storeNameEn = "Kali Mata Variety Store",
            storeNameBn = "কালীমাতা ভ্যারাইটি স্টোর",
            customerName = "Ramesh Das",
            balance = 450.5,
            shareUrl = url
        )

        assertTrue(message.contains("কালীমাতা ভ্যারাইটি স্টোর"))
        assertTrue(message.contains("Kali Mata Variety Store"))
        assertTrue(message.contains("Ramesh Das"))
        assertTrue(message.contains("₹450.50"))
        assertTrue(message.contains(url))
    }

    @Test
    fun shareLinkPayloads_matchWebSchemaForCreateRenameAndRevoke() {
        val createMap = KhataLinkHelper.buildShareLinkCreateMap(
            customerId = "cust-123",
            customerName = "Sita Roy",
            createdAtValue = "SERVER_TS"
        )
        assertEquals("cust-123", createMap["customerId"])
        assertEquals("Sita Roy", createMap["customerName"])
        assertEquals(true, createMap["active"])
        assertEquals(false, createMap["revoked"])
        assertEquals("SERVER_TS", createMap["createdAt"])

        val renameMap = KhataLinkHelper.buildShareLinkNameUpdateMap(
            customerId = "cust-123",
            customerName = "Sita Roy Mondal",
            updatedAtValue = "SERVER_TS"
        )
        assertEquals("Sita Roy Mondal", renameMap["customerName"])
        assertEquals(true, renameMap["active"])
        assertEquals(false, renameMap["revoked"])
        assertEquals("SERVER_TS", renameMap["updatedAt"])

        val revokeMap = KhataLinkHelper.buildShareLinkRevokeMap("SERVER_TS")
        assertEquals(true, revokeMap["revoked"])
        assertEquals(false, revokeMap["active"])
        assertEquals("revoked", revokeMap["status"])
        assertEquals("SERVER_TS", revokeMap["revokedAt"])
    }

    @Test
    fun isCustomerLedgerEntry_filtersOnlyCustomerEntriesWithNonBlankPartyId() {
        val customerEntry = LedgerEntry(
            id = "e1",
            partyType = "CUSTOMER",
            partyId = "cust-1",
            partyName = "Ramesh",
            type = "SALE_CREDIT",
            amount = 100.0,
            datetime = 1000L,
            note = "Bill"
        )
        val supplierEntry = customerEntry.copy(id = "e2", partyType = "SUPPLIER", partyId = "sup-1")
        val missingPartyEntry = customerEntry.copy(id = "e3", partyId = "")

        assertTrue(KhataLinkHelper.isCustomerLedgerEntry(customerEntry))
        assertFalse(KhataLinkHelper.isCustomerLedgerEntry(supplierEntry))
        assertFalse(KhataLinkHelper.isCustomerLedgerEntry(missingPartyEntry))
    }

    @Test
    fun webPaymentClaimHelpers_resolveParentCustomerFieldsAndCaseInsensitiveStatuses() {
        assertEquals(
            "cust-42",
            KhataLinkHelper.resolveClaimCustomerId(
                fieldCustomerId = null,
                parentDocId = "cust-42",
                parentCollectionId = "customers"
            )
        )
        assertEquals(
            "cust-explicit",
            KhataLinkHelper.resolveClaimCustomerId(
                fieldCustomerId = "cust-explicit",
                parentDocId = "cust-42",
                parentCollectionId = "customers"
            )
        )

        val webPayload = mapOf<String, Any?>(
            "amount" to 250.75,
            "note" to "UPI ref 1234",
            "screenshot" to "data:image/jpeg;base64,/9j/4AAQ",
            "status" to "pending"
        )
        assertEquals(250.75, KhataLinkHelper.extractClaimAmount(webPayload), 0.001)
        assertEquals("data:image/jpeg;base64,/9j/4AAQ", KhataLinkHelper.extractClaimScreenshot(webPayload))

        val legacyPayload = mapOf<String, Any?>(
            "claimedAmount" to 500,
            "screenshotData" to "abc123"
        )
        assertEquals(500.0, KhataLinkHelper.extractClaimAmount(legacyPayload), 0.001)
        assertEquals("abc123", KhataLinkHelper.extractClaimScreenshot(legacyPayload))

        assertTrue(KhataLinkHelper.isClaimPending("pending"))
        assertTrue(KhataLinkHelper.isClaimPending("PENDING"))
        assertTrue(KhataLinkHelper.isClaimPending(""))
        assertFalse(KhataLinkHelper.isClaimPending("approved"))

        assertTrue(KhataLinkHelper.isClaimApproved("approved"))
        assertTrue(KhataLinkHelper.isClaimApproved("CONFIRMED"))
        assertFalse(KhataLinkHelper.isClaimApproved("rejected"))

        assertTrue(KhataLinkHelper.isClaimRejected("rejected"))
        assertTrue(KhataLinkHelper.isClaimRejected("REJECTED"))
        assertFalse(KhataLinkHelper.isClaimRejected("pending"))
    }

    @Test
    fun shouldGenerateShareToken_andClientBalanceCalculationConsistency() {
        val noTokenCustomer = Customer(id = "c1", name = "A", phone = "999", shareToken = "")
        val hasTokenCustomer = noTokenCustomer.copy(shareToken = KhataLinkHelper.generateShareToken())

        assertTrue(KhataLinkHelper.shouldGenerateShareToken(noTokenCustomer, regenerate = false))
        assertFalse(KhataLinkHelper.shouldGenerateShareToken(hasTokenCustomer, regenerate = false))
        assertTrue(KhataLinkHelper.shouldGenerateShareToken(hasTokenCustomer, regenerate = true))

        val entries = listOf(
            LedgerEntry("1", "CUSTOMER", "c1", "A", "OPENING_BALANCE", 200.0, 100L, "Opening"),
            LedgerEntry("2", "CUSTOMER", "c1", "A", "SALE_CREDIT", 350.0, 200L, "Sale"),
            LedgerEntry("3", "CUSTOMER", "c1", "A", "INTEREST", 15.0, 300L, "Interest"),
            LedgerEntry("4", "CUSTOMER", "c1", "A", "PAYMENT", 165.0, 400L, "UPI payment")
        )
        assertEquals(400.0, LedgerCalculator.calculateCustomerBalance("c1", entries), 0.001)
    }

    @Test
    fun sanitizeFirestoreDocId_preservesStandardIdsAndCleansUnsafeLegacyIds() {
        val uuid = "550e8400-e29b-41d4-a716-446655440000"
        assertEquals(uuid, KhataLinkHelper.sanitizeFirestoreDocId(uuid))

        val legacyWeird = "sale/credit (দিলীপ) #101?"
        val sanitized = KhataLinkHelper.sanitizeFirestoreDocId(legacyWeird)
        assertTrue(Regex("^[a-zA-Z0-9_@.+:#\\- ]+$").matches(sanitized))
        assertTrue(sanitized.length in 1..160)

        val blankFallback = KhataLinkHelper.sanitizeFirestoreDocId("   ")
        assertTrue(blankFallback.startsWith("entry_"))
        assertTrue(Regex("^[a-zA-Z0-9_@.+:#\\- ]+$").matches(blankFallback))
    }

    @Test
    fun sanitizePrivateKhataSummaryAndEntryMaps_enforceRuleBoundsAndFiniteMoney() {
        val customer = Customer(
            id = "c".repeat(200),
            name = "দিলীপ সাহা " + "x".repeat(250),
            phone = "9609319228",
            balance = Double.NaN,
            creditLimit = 5000.0
        )
        val summary = KhataLinkHelper.sanitizePrivateKhataSummaryMap(customer, "TS")
        assertEquals(160, (summary["customerId"] as String).length)
        assertEquals(200, (summary["displayName"] as String).length)
        assertEquals(0.0, summary["balance"] as Double, 0.001)
        assertEquals(5000.0, summary["creditLimit"] as Double, 0.001)
        assertEquals(5000.0, summary["availableCredit"] as Double, 0.001)

        val oversizedEntry = LedgerEntry(
            id = "legacy/entry(1)",
            partyType = "CUSTOMER",
            partyId = "c1",
            partyName = "দিলীপ সাহা",
            type = "SALE_CREDIT_" + "Z".repeat(80),
            amount = Double.POSITIVE_INFINITY,
            datetime = 1700000000000L,
            note = "N".repeat(2500),
            referenceId = "R".repeat(220),
            dueDate = "2026-12-31_" + "D".repeat(80)
        )
        val (safeId, payload) = KhataLinkHelper.sanitizePrivateKhataEntryMap(oversizedEntry, null, "TS")
        assertTrue(Regex("^[a-zA-Z0-9_@.+:#\\- ]+$").matches(safeId))
        assertEquals(safeId, payload["id"])
        assertEquals(64, (payload["type"] as String).length)
        assertEquals(0.0, payload["amount"] as Double, 0.001)
        assertEquals(2000, (payload["note"] as String).length)
        assertEquals(160, (payload["referenceId"] as String).length)
        assertEquals(64, (payload["dueDate"] as String).length)
    }
}
