package com.example.data.sync

import com.example.data.model.Sale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MissingSalesReconcilerTest {

    private val tz: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    private fun at(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return Calendar.getInstance(tz).apply {
            set(year, monthZeroBased, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun sale(
        id: String,
        datetime: Long,
        finalAmount: Double,
        needsSync: Boolean = false,
        isHeld: Boolean = false,
        isDeleted: Boolean = false,
        paymentMode: String = "CASH"
    ): Sale {
        return Sale(
            id = id,
            datetime = datetime,
            totalAmount = finalAmount,
            finalAmount = finalAmount,
            paymentMode = paymentMode,
            isHeld = isHeld,
            isDeleted = isDeleted,
            needsSync = needsSync
        )
    }

    @Test
    fun computeMissingBillsReport_detectsExact17MissingYesterdayPhoneBills() {
        val nowMs = at(2026, Calendar.DECEMBER, 31, 7, 36)
        val yesterdayBase = at(2026, Calendar.DECEMBER, 30, 9, 0)
        val todayMs = at(2026, Calendar.DECEMBER, 31, 6, 30)

        val sharedYesterday = (1..66).map { i ->
            sale("shared_$i", yesterdayBase + i * 60_000L, 40.65)
        }
        val phoneOnlyYesterday = (1..17).map { i ->
            val amt = if (i < 17) 37.0 else 47.0 // 16*37 + 47 = 639.00
            sale("phone_$i", yesterdayBase + (70 + i) * 60_000L, amt, needsSync = true)
        }
        val todaySale = sale("today_1", todayMs, 100.0, needsSync = false)
        val heldSale = sale("held_1", yesterdayBase + 5_000L, 50.0, isHeld = true, paymentMode = "HOLD", needsSync = true)
        val deletedSale = sale("del_1", yesterdayBase + 6_000L, 80.0, isDeleted = true, needsSync = true)

        val cloudActive = (sharedYesterday + todaySale).associate { it.id to it.datetime }
        val report = MissingSalesReconciler.computeMissingBillsReport(
            localSales = sharedYesterday + phoneOnlyYesterday + todaySale + heldSale + deletedSale,
            cloudSaleTimestampsById = cloudActive,
            cloudDeletedSaleIds = setOf("phone_deleted_in_cloud"),
            nowMs = nowMs,
            isCloudComparisonDone = true,
            timeZone = tz
        )

        assertTrue(report.isCloudComparisonDone)
        assertEquals(83, report.localYesterdayCount)
        assertEquals(66, report.cloudYesterdayCount)
        assertEquals(17, report.yesterdayMissing.size)
        assertEquals(639.0, report.yesterdayMissingAmount, 0.001)
        assertEquals(17, report.totalMissingCount)
        assertTrue(report.todayMissing.isEmpty())
    }

    @Test
    fun computeMissingBillsReport_neverDuplicatesCloudOrResurrectsDeletedBills() {
        val nowMs = at(2026, Calendar.DECEMBER, 31, 8, 0)
        val yesterdayMs = at(2026, Calendar.DECEMBER, 30, 18, 0)

        val local = listOf(
            sale("already_synced_flag_dirty", yesterdayMs, 120.0, needsSync = true),
            sale("soft_deleted_on_cloud", yesterdayMs + 1000L, 90.0, needsSync = true),
            sale("truly_missing", yesterdayMs + 2000L, 55.0, needsSync = false)
        )
        val report = MissingSalesReconciler.computeMissingBillsReport(
            localSales = local,
            cloudSaleTimestampsById = mapOf("already_synced_flag_dirty" to yesterdayMs),
            cloudDeletedSaleIds = setOf("soft_deleted_on_cloud"),
            nowMs = nowMs,
            isCloudComparisonDone = true,
            timeZone = tz
        )

        assertEquals(listOf("truly_missing"), report.missingBills.map { it.sale.id })

        val safe = MissingSalesReconciler.selectSafeSalesToUpload(
            requestedSaleIds = local.map { it.id },
            localSales = local,
            cloudActiveSaleIds = setOf("already_synced_flag_dirty"),
            cloudDeletedSaleIds = setOf("soft_deleted_on_cloud")
        )
        assertEquals(listOf("truly_missing"), safe.map { it.id })
    }

    @Test
    fun computeMissingBillsReport_offlineFallbackShowsOnlyUnsyncedCompletedBills() {
        val nowMs = at(2026, Calendar.DECEMBER, 31, 8, 0)
        val yesterdayMs = at(2026, Calendar.DECEMBER, 30, 14, 0)

        val local = listOf(
            sale("synced_1", yesterdayMs, 100.0, needsSync = false),
            sale("unsynced_1", yesterdayMs + 1000L, 200.0, needsSync = true),
            sale("held_unsynced", yesterdayMs + 2000L, 50.0, isHeld = true, paymentMode = "HOLD", needsSync = true)
        )
        val report = MissingSalesReconciler.computeMissingBillsReport(
            localSales = local,
            cloudSaleTimestampsById = null,
            nowMs = nowMs,
            isCloudComparisonDone = false,
            errorMessage = "Offline",
            timeZone = tz
        )

        assertFalse(report.isCloudComparisonDone)
        assertEquals(2, report.localYesterdayCount)
        assertEquals(listOf("unsynced_1"), report.missingBills.map { it.sale.id })
        assertEquals(200.0, report.totalMissingAmount, 0.001)
    }

    @Test
    fun computeMissingBillsReport_serverUnreachablePreservesFullUnsyncedSummaryAndFullError() {
        val nowMs = at(2026, Calendar.DECEMBER, 31, 8, 39)
        val yesterdayMs = at(2026, Calendar.DECEMBER, 30, 15, 0)
        val olderMs = at(2026, Calendar.DECEMBER, 20, 12, 0)

        val yesterdayUnsynced = (1..79).map { i ->
            sale("y_$i", yesterdayMs + i * 1_000L, 40.0, needsSync = true)
        }
        val olderUnsynced = (1..2918).map { i ->
            sale("o_$i", olderMs + i * 1_000L, 46.0, needsSync = true)
        }
        val yesterdaySynced = (1..4).map { i ->
            sale("ys_$i", yesterdayMs + (100 + i) * 1_000L, 35.0, needsSync = false)
        }
        val fullError = "[sales] Failed to get documents from server. (However, these documents may exist in the local cache. Run again without setting source to SERVER to retrieve the cached documents.)"

        val report = MissingSalesReconciler.computeMissingBillsReport(
            localSales = yesterdayUnsynced + olderUnsynced + yesterdaySynced,
            cloudSaleTimestampsById = null,
            nowMs = nowMs,
            isCloudComparisonDone = false,
            errorMessage = fullError,
            timeZone = tz
        )

        assertFalse(report.isCloudComparisonDone)
        assertEquals(83, report.localYesterdayCount)
        assertEquals(79, report.yesterdayMissing.size)
        assertEquals(2918, report.olderMissing.size)
        assertEquals(2997, report.totalMissingCount)
        assertEquals(fullError, report.errorMessage)
    }
}
