package com.example.data.sync

import com.example.data.model.Sale
import java.util.Calendar
import java.util.TimeZone

/**
 * Pure Kotlin helpers for comparing local completed POS bills against Firestore `(default)`
 * sale IDs so companion phones can surface missing bills (e.g., Yesterday's phone-billed sales)
 * and upload ONLY verified absent bills with zero duplicates once the tablet finishes migration.
 */
object MissingSalesReconciler {

    enum class MissingBillBucket {
        TODAY,
        YESTERDAY,
        OLDER
    }

    data class MissingBillEntry(
        val sale: Sale,
        val bucket: MissingBillBucket,
        val reason: String
    )

    data class MissingBillsReport(
        val checkedAtMs: Long = 0L,
        val cloudYesterdayCount: Int = 0,
        val localYesterdayCount: Int = 0,
        val cloudTodayCount: Int = 0,
        val localTodayCount: Int = 0,
        val missingBills: List<MissingBillEntry> = emptyList(),
        val isCloudComparisonDone: Boolean = false,
        val errorMessage: String? = null
    ) {
        val yesterdayMissing: List<MissingBillEntry>
            get() = missingBills.filter { it.bucket == MissingBillBucket.YESTERDAY }

        val todayMissing: List<MissingBillEntry>
            get() = missingBills.filter { it.bucket == MissingBillBucket.TODAY }

        val olderMissing: List<MissingBillEntry>
            get() = missingBills.filter { it.bucket == MissingBillBucket.OLDER }

        val totalMissingCount: Int
            get() = missingBills.size

        val totalMissingAmount: Double
            get() = missingBills.sumOf { it.sale.finalAmount }

        val yesterdayMissingAmount: Double
            get() = yesterdayMissing.sumOf { it.sale.finalAmount }
    }

    fun dayStartMs(
        nowMs: Long,
        daysOffset: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, daysOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun classifyBucket(
        datetimeMs: Long,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): MissingBillBucket {
        val todayStart = dayStartMs(nowMs, 0, timeZone)
        val yesterdayStart = dayStartMs(nowMs, -1, timeZone)
        return when {
            datetimeMs >= todayStart -> MissingBillBucket.TODAY
            datetimeMs >= yesterdayStart -> MissingBillBucket.YESTERDAY
            else -> MissingBillBucket.OLDER
        }
    }

    fun isCompletedActiveSale(sale: Sale): Boolean {
        return !sale.isDeleted &&
            !sale.isHeld &&
            !sale.paymentMode.equals("HOLD", ignoreCase = true)
    }

    /**
     * Computes which local completed bills are missing from Firestore `(default)`.
     * - When [isCloudComparisonDone] is true and [cloudSaleTimestampsById] is provided,
     *   a local bill is missing strictly when its exact `id` is absent from both active
     *   cloud IDs and [cloudDeletedSaleIds]. Already-synced and soft-deleted cloud bills
     *   are never returned (prevents duplicates and deleted-bill resurrection).
     * - When cloud comparison has not yet run (or failed), reports local `needsSync == true`
     *   completed bills so the user still has immediate visibility offline.
     */
    fun computeMissingBillsReport(
        localSales: List<Sale>,
        cloudSaleTimestampsById: Map<String, Long>? = null,
        cloudDeletedSaleIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        isCloudComparisonDone: Boolean = cloudSaleTimestampsById != null,
        errorMessage: String? = null,
        timeZone: TimeZone = TimeZone.getDefault()
    ): MissingBillsReport {
        val completedLocal = localSales
            .filter { isCompletedActiveSale(it) }
            .sortedByDescending { it.datetime }

        val todayStart = dayStartMs(nowMs, 0, timeZone)
        val yesterdayStart = dayStartMs(nowMs, -1, timeZone)

        val localTodayCount = completedLocal.count { it.datetime >= todayStart }
        val localYesterdayCount = completedLocal.count { it.datetime in yesterdayStart until todayStart }

        val cloudTodayCount = cloudSaleTimestampsById?.values?.count { it >= todayStart } ?: 0
        val cloudYesterdayCount = cloudSaleTimestampsById?.values?.count { it in yesterdayStart until todayStart } ?: 0

        val missingEntries = if (isCloudComparisonDone && cloudSaleTimestampsById != null) {
            completedLocal
                .filter { sale -> sale.id !in cloudSaleTimestampsById && sale.id !in cloudDeletedSaleIds }
                .map { sale ->
                    MissingBillEntry(
                        sale = sale,
                        bucket = classifyBucket(sale.datetime, nowMs, timeZone),
                        reason = if (sale.needsSync) {
                            "Waiting locally to upload (not in cloud)"
                        } else {
                            "Missing from (default) cloud"
                        }
                    )
                }
        } else {
            completedLocal
                .filter { it.needsSync }
                .map { sale ->
                    MissingBillEntry(
                        sale = sale,
                        bucket = classifyBucket(sale.datetime, nowMs, timeZone),
                        reason = "Waiting locally to upload"
                    )
                }
        }

        return MissingBillsReport(
            checkedAtMs = nowMs,
            cloudYesterdayCount = cloudYesterdayCount,
            localYesterdayCount = localYesterdayCount,
            cloudTodayCount = cloudTodayCount,
            localTodayCount = localTodayCount,
            missingBills = missingEntries,
            isCloudComparisonDone = isCloudComparisonDone,
            errorMessage = errorMessage
        )
    }

    /**
     * Filters requested bill IDs strictly to verified missing completed local bills so
     * manual upload can never duplicate an existing cloud sale or resurrect a deleted one.
     */
    fun selectSafeSalesToUpload(
        requestedSaleIds: Collection<String>,
        localSales: List<Sale>,
        cloudActiveSaleIds: Set<String>,
        cloudDeletedSaleIds: Set<String>
    ): List<Sale> {
        val allowedIds = requestedSaleIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (allowedIds.isEmpty()) return emptyList()
        return localSales
            .filter { isCompletedActiveSale(it) }
            .filter { it.id in allowedIds }
            .filter { it.id !in cloudActiveSaleIds && it.id !in cloudDeletedSaleIds }
            .sortedBy { it.datetime }
    }
}
