package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuotaAndCsvRecoveryTest {

    @Test
    fun `computeNextReset calculates exact countdown to next Pacific midnight and formats IST local reset time`() {
        val pacificTz = TimeZone.getTimeZone("America/Los_Angeles")
        val istTz = TimeZone.getTimeZone("Asia/Kolkata")

        // 2026-11-29 21:30:15 PST (standard time, UTC-8) -> 2h 29m 45s until 2026-11-30 00:00:00 PST (1:30 PM IST)
        val cal = Calendar.getInstance(pacificTz).apply {
            set(2026, Calendar.NOVEMBER, 29, 21, 30, 15)
            set(Calendar.MILLISECOND, 0)
        }
        val countdown = QuotaResetCalculator.computeNextReset(
            nowMillis = cal.timeInMillis,
            displayTimeZone = istTz,
            locale = Locale.US
        )

        assertEquals(2L, countdown.hours)
        assertEquals(29L, countdown.minutes)
        assertEquals(45L, countdown.seconds)
        assertEquals("02h 29m 45s", countdown.formattedHms)
        assertTrue(countdown.localResetTimeFormatted.contains("1:30 PM"))
    }

    @Test
    fun `isQuotaOrServerExhaustedError matches Firestore Spark quota and server errors`() {
        assertTrue(QuotaResetCalculator.isQuotaOrServerExhaustedError("RESOURCE_EXHAUSTED: Quota exceeded"))
        assertTrue(QuotaResetCalculator.isQuotaOrServerExhaustedError("Failed to get documents from server."))
        assertTrue(QuotaResetCalculator.isQuotaOrServerExhaustedError("HTTP 429: You have exceeded your daily usage limits"))
        assertFalse(QuotaResetCalculator.isQuotaOrServerExhaustedError("Permission denied reading products"))
        assertFalse(QuotaResetCalculator.isQuotaOrServerExhaustedError(null))
    }

    @Test
    fun `parseCsvOrTsv imports Products with quoted commas and currency symbols`() {
        val csv = """
            name,category,unit,sellingPrice,costPrice,currentStock,barcode
            "Mustard Oil, 1L",Oil & Ghee,liter,₹185.50,160,24,89011223344
            "Tata Salt 1kg",Spices,packet,28,22,50,89099887766
        """.trimIndent()

        val res = CsvTransferImporter.parseAuto(csv)
        assertTrue(res.isSuccess)
        val bundle = res.getOrThrow()
        assertEquals(2, bundle.products.size)
        assertEquals("Mustard Oil, 1L", bundle.products[0].nameEn)
        assertEquals(185.50, bundle.products[0].sellingPrice, 0.001)
        assertEquals(24.0, bundle.products[0].currentStock, 0.001)
        assertEquals("89011223344", bundle.products[0].barcode)
        assertEquals(listOf("Oil & Ghee", "Spices"), bundle.productCategories)
    }

    @Test
    fun `parseCsvOrTsv imports Khata Customers and Suppliers by header auto-detection`() {
        val customerTsv = "name\tphone\tdueBalance\nRamesh Das\t9876543210\t1250.50\nSita Roy\t9123456789\t0"
        val custRes = CsvTransferImporter.parseAuto(customerTsv)
        assertTrue(custRes.isSuccess)
        val custBundle = custRes.getOrThrow()
        assertEquals(2, custBundle.customers.size)
        assertEquals("Ramesh Das", custBundle.customers[0].name)
        assertEquals(1250.50, custBundle.customers[0].balance, 0.001)

        val supplierCsv = "supplierName,phone,gstin,balance,address\nMaa Enterprise,9000011111,19ABCDE1234F1Z5,4500,Kolkata"
        val suppRes = CsvTransferImporter.parseAuto(supplierCsv)
        assertTrue(suppRes.isSuccess)
        val suppBundle = suppRes.getOrThrow()
        assertEquals(1, suppBundle.suppliers.size)
        assertEquals("Maa Enterprise", suppBundle.suppliers[0].name)
        assertEquals("19ABCDE1234F1Z5", suppBundle.suppliers[0].gstin)
        assertEquals(4500.0, suppBundle.suppliers[0].balance, 0.001)
    }
}
