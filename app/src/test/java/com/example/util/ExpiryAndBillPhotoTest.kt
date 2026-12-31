package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ExpiryAndBillPhotoTest {

    @Test
    fun resolveMonthYearToIso_handlesEndOfMonthAndLeapYears() {
        assertEquals("2027-08-31", ExpiryDetailHelper.resolveMonthYearToIso(8, 2027))
        assertEquals("2027-04-30", ExpiryDetailHelper.resolveMonthYearToIso(4, 2027))
        assertEquals("2027-02-28", ExpiryDetailHelper.resolveMonthYearToIso(2, 2027))
        assertEquals("2028-02-29", ExpiryDetailHelper.resolveMonthYearToIso(2, 2028))
        assertNull(ExpiryDetailHelper.resolveMonthYearToIso(0, 2027))
        assertNull(ExpiryDetailHelper.resolveMonthYearToIso(13, 2027))
        assertNull(ExpiryDetailHelper.resolveMonthYearToIso(6, 1999))
    }

    @Test
    fun computeExpiryFromMfgAndShelfLife_calculatesMonthsYearsAndDays() {
        assertEquals(
            "2027-05-15",
            ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife("2026-11-15", 6, ShelfLifeUnit.MONTHS)
        )
        assertEquals(
            "2028-11-15",
            ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife("2026-11-15", 2, ShelfLifeUnit.YEARS)
        )
        assertEquals(
            "2026-12-15",
            ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife("2026-11-15", 30, ShelfLifeUnit.DAYS)
        )
        assertNull(ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife("2026-11-15", 0, ShelfLifeUnit.MONTHS))
        assertNull(ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife("", 6, ShelfLifeUnit.MONTHS))
    }

    @Test
    fun normalizeToIso_convertsLegacyFormatsToCanonicalIso() {
        assertEquals("2026-11-12", ExpiryDetailHelper.normalizeToIso("12/11/2026"))
        assertEquals("2027-08-31", ExpiryDetailHelper.normalizeToIso("08/2027"))
        assertEquals("2027-03-10", ExpiryDetailHelper.normalizeToIso("2027-03-10"))
        assertNull(ExpiryDetailHelper.normalizeToIso(""))
        assertNull(ExpiryDetailHelper.normalizeToIso("not-a-date"))
    }

    @Test
    fun buildStatusSummary_detectsExpiredSoonAndSafeWithWarnings() {
        val nowMillis = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 27, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val expired = ExpiryDetailHelper.buildStatusSummary("2026-11-20", isBn = false, nowMillis = nowMillis)
        assertNotNull(expired)
        assertEquals(ExpiryUrgency.EXPIRED, expired!!.urgency)
        assertEquals(-7, expired.daysRemaining)
        assertNotNull(expired.warningMessage)
        assertTrue(expired.warningMessage!!.contains("already expired"))

        val soon = ExpiryDetailHelper.buildStatusSummary("2026-12-10", isBn = false, nowMillis = nowMillis)
        assertNotNull(soon)
        assertEquals(ExpiryUrgency.EXPIRING_SOON, soon!!.urgency)
        assertEquals(13, soon.daysRemaining)
        assertNotNull(soon.warningMessage)
        assertTrue(soon.warningMessage!!.contains("Expiring soon"))

        val safe = ExpiryDetailHelper.buildStatusSummary("2027-08-31", isBn = false, nowMillis = nowMillis)
        assertNotNull(safe)
        assertEquals(ExpiryUrgency.SAFE, safe!!.urgency)
        assertNull(safe.warningMessage)

        val expiredBn = ExpiryDetailHelper.buildStatusSummary("2026-11-20", isBn = true, nowMillis = nowMillis)
        assertNotNull(expiredBn?.warningMessage)
        assertTrue(expiredBn!!.warningMessage!!.contains("সতর্কতা"))
    }

    @Test
    fun billPhotoHelper_roundTripsJsonAndEnforcesMaxCap() {
        val p1 = "data:image/jpeg;base64,/9j/4AAQSkZJRg==+abc"
        val p2 = "data:image/jpeg;base64,iVBORw0KGgoAAAANSUhEUg=="
        val p3 = "https://example.com/bill/3.jpg?a=1&b=2"
        val p4 = "data:image/jpeg;base64,fourthPhoto=="
        val p5 = "data:image/jpeg;base64,fifthShouldDrop=="

        val encoded = BillPhotoHelper.encodePhotosToJson(listOf(p1, p2, p3, p4, p5))
        val decoded = BillPhotoHelper.decodePhotosFromJson(encoded)

        assertEquals(4, decoded.size)
        assertEquals(listOf(p1, p2, p3, p4), decoded)
    }

    @Test
    fun billPhotoHelper_handlesEmptyLegacyAndMergeCap() {
        assertEquals("", BillPhotoHelper.encodePhotosToJson(emptyList()))
        assertEquals(emptyList<String>(), BillPhotoHelper.decodePhotosFromJson(""))
        assertEquals(emptyList<String>(), BillPhotoHelper.decodePhotosFromJson("[]"))

        val singleLegacy = "data:image/jpeg;base64,legacySingle=="
        assertEquals(listOf(singleLegacy), BillPhotoHelper.decodePhotosFromJson(singleLegacy))

        val merged = BillPhotoHelper.mergePhotos(
            existing = listOf("a", "b"),
            incoming = listOf("b", "c", "d", "e")
        )
        assertEquals(listOf("a", "b", "c", "d"), merged)
    }

    @Test
    fun ledgerEntryProofPhoto_supportsLegacySingleAndMultiPhotoEdits() {
        val singleLegacy = "data:image/jpeg;base64,openingDueProof=="
        val openingEntry = com.example.data.model.LedgerEntry(
            id = "e1",
            partyType = "CUSTOMER",
            partyId = "c1",
            partyName = "Amit",
            type = "OPENING_BALANCE",
            amount = 500.0,
            datetime = 1000L,
            note = "Opening Due",
            proofPhotoUri = singleLegacy
        )
        assertEquals(listOf(singleLegacy), BillPhotoHelper.decodePhotosFromJson(openingEntry.proofPhotoUri))

        val addedSecond = "data:image/jpeg;base64,secondReceipt=="
        val updatedPhotos = BillPhotoHelper.mergePhotos(
            BillPhotoHelper.decodePhotosFromJson(openingEntry.proofPhotoUri),
            listOf(addedSecond)
        )
        val editedEntry = openingEntry.copy(proofPhotoUri = BillPhotoHelper.encodePhotosToJson(updatedPhotos))
        assertEquals(listOf(singleLegacy, addedSecond), BillPhotoHelper.decodePhotosFromJson(editedEntry.proofPhotoUri))

        val clearedEntry = editedEntry.copy(proofPhotoUri = BillPhotoHelper.encodePhotosToJson(emptyList()))
        assertEquals("", clearedEntry.proofPhotoUri)
        assertEquals(emptyList<String>(), BillPhotoHelper.decodePhotosFromJson(clearedEntry.proofPhotoUri))
    }

    @Test
    fun documentPhotoScaling_preservesPortraitAndLandscapeAspectRatioWithoutCropping() {
        // Tall portrait register page (3:4): width 810 x height 1080, never cropped 1:1
        val (portW, portH) = PhotoCompressor.calculateAspectFitDimensions(
            srcWidth = 3000,
            srcHeight = 4000,
            maxLongestSide = BillPhotoHelper.BILL_PHOTO_MAX_DIMENSION
        )
        assertEquals(810, portW)
        assertEquals(1080, portH)
        assertEquals(3000.0 / 4000.0, portW.toDouble() / portH.toDouble(), 0.01)

        // Wide landscape receipt (4:3): width 1080 x height 810
        val (landW, landH) = PhotoCompressor.calculateAspectFitDimensions(
            srcWidth = 4000,
            srcHeight = 3000,
            maxLongestSide = BillPhotoHelper.BILL_PHOTO_MAX_DIMENSION
        )
        assertEquals(1080, landW)
        assertEquals(810, landH)
        assertEquals(4000.0 / 3000.0, landW.toDouble() / landH.toDouble(), 0.01)

        // Smaller image already under cap is never upscaled or cropped
        val (smallW, smallH) = PhotoCompressor.calculateAspectFitDimensions(
            srcWidth = 600,
            srcHeight = 950,
            maxLongestSide = BillPhotoHelper.BILL_PHOTO_MAX_DIMENSION
        )
        assertEquals(600, smallW)
        assertEquals(950, smallH)
    }

    @Test
    fun fourBalancedFullPagePhotos_fitInsideCloudMultiPhotoSyncBudget() {
        val sampleMaxPhoto = "data:image/jpeg;base64," + "A".repeat(BillPhotoHelper.MAX_SINGLE_PHOTO_CHARS - 23)
        val fourPhotosJson = BillPhotoHelper.encodePhotosToJson(
            listOf(sampleMaxPhoto, sampleMaxPhoto, sampleMaxPhoto, sampleMaxPhoto)
        )
        assertTrue(fourPhotosJson.length < TransferBatchPolicy.MAX_MULTI_PHOTO_INLINE_MEDIA_CHARS)
        val sanitized = TransferBatchPolicy.sanitizeInlineMediaForCloud(
            raw = fourPhotosJson,
            maxChars = TransferBatchPolicy.MAX_MULTI_PHOTO_INLINE_MEDIA_CHARS
        )
        assertEquals(fourPhotosJson, sanitized)
        assertEquals(4, BillPhotoHelper.decodePhotosFromJson(sanitized).size)
    }
}
