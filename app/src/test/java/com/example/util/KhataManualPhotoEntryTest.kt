package com.example.util

import com.example.data.model.LedgerEntry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataManualPhotoEntryTest {

    private fun entry(
        id: String = "e1",
        partyType: String = "CUSTOMER",
        type: String,
        referenceId: String = "",
        note: String = "",
        cashSource: String = ""
    ) = LedgerEntry(
        id = id,
        partyType = partyType,
        partyId = "c1",
        partyName = "Rajesh",
        type = type,
        amount = 100.0,
        datetime = 1_700_000_000_000L,
        note = note,
        referenceId = referenceId,
        cashSource = cashSource
    )

    @Test
    fun manualEntries_allowAddAndEditPhotos() {
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT", referenceId = "PAY_1700000000", note = "Payment received via Cash")
            )
        )
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT", referenceId = "", note = "Paid in shop")
            )
        )
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "CREDIT_REDUCED", note = "Manual Adjustment")
            )
        )
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "OPENING_BALANCE", referenceId = "OPENING", note = "Opening Due")
            )
        )
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "INITIAL_DUE", note = "Old register balance")
            )
        )
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "CREDIT_GIVEN", note = "Manual Credit Entry")
            )
        )
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "CREDIT_GIVEN", cashSource = "DRAWER", note = "Cash Udhar Given (Galla)")
            )
        )
        assertTrue(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "DEBIT", note = "Hand-written khata entry")
            )
        )
    }

    @Test
    fun automaticPosAndOrderEntries_hideAddPhotoButton() {
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "SALE_CREDIT", referenceId = "sale_1", note = "Sale Invoice #D998BE (Credit)"),
                hasLinkedSale = true
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "SALE_CREDIT", referenceId = "sale_deleted", note = "Sale Invoice #0F7F00 (Credit)"),
                hasLinkedSale = false
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT_RECEIVED", referenceId = "sale_2", note = "Deposit extra from Sale #66A552"),
                hasLinkedSale = true
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT_RECEIVED", referenceId = "sale_deleted", note = "Deposit extra from Sale #66A552"),
                hasLinkedSale = false
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT", referenceId = "sale_3", note = "Deposit extra from Sale #AB1234"),
                hasLinkedSale = true
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT_RECEIVED", referenceId = "sale_4", note = "Adjusted excess cash from Online order #ORD10")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "CREDIT", note = "Online order #ORD10 (Credit)")
            )
        )
    }

    @Test
    fun claimsReturnsInterestAndSuppliers_hideAddPhotoButton() {
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT", referenceId = "claim_uuid_999", note = "Claim #id_999 approved: Online payment")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT", referenceId = "claim_uuid_999", note = "UPI verified")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "RETURN_REFUND", referenceId = "ret_1", note = "Return Refund • Voucher #R100")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "CREDIT", note = "Return credit for damaged pack")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "REPLACEMENT_DUE", referenceId = "ret_2", note = "Exchange Difference • Voucher #E100")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "INTEREST", note = "Monthly overdue interest")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(partyType = "SUPPLIER", type = "PAYMENT", referenceId = "SUP_PAY_123", note = "Supplier payment")
            )
        )
        assertFalse(
            KhataUtils.isManualCustomerLedgerPhotoEntry(
                entry(type = "PAYMENT", referenceId = "PAY_123", note = "Manual payment"),
                hasLinkedSale = true
            )
        )
    }
}
