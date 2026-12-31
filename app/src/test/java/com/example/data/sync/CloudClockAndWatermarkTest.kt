package com.example.data.sync

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CloudClockAndWatermarkTest {

    @Before
    fun setUp() {
        CloudClockSyncHelper.resetForTesting()
    }

    @After
    fun tearDown() {
        CloudClockSyncHelper.resetForTesting()
    }

    @Test
    fun cloudClockHelper_compensatesFastAndSlowDeviceClocks() {
        val serverNow = 1_770_000_000_000L
        val fastLocalNow = serverNow + 2L * 60L * 60L * 1000L // +2 hours fast

        // Before calibration, helper falls back to local time
        assertFalse(CloudClockSyncHelper.hasServerCalibration())

        // After observing serverUpdatedAt, offset pulls writes back to server timeline
        CloudClockSyncHelper.recordServerTimeObservation(
            serverTimeMs = serverNow,
            localObservedAtMs = fastLocalNow
        )
        assertTrue(CloudClockSyncHelper.hasServerCalibration())
        assertEquals(-2L * 60L * 60L * 1000L, CloudClockSyncHelper.currentOffsetMs())
        assertEquals(serverNow + 500L, CloudClockSyncHelper.calibratedServerNowMs(fastLocalNow + 500L))

        val w1 = CloudClockSyncHelper.nextWriteTimestampMs(fastLocalNow + 1_000L)
        val w2 = CloudClockSyncHelper.nextWriteTimestampMs(fastLocalNow + 1_000L)
        assertEquals(serverNow + 1_000L, w1)
        assertEquals(serverNow + 1_001L, w2)
    }

    @Test
    fun cloudClockHelper_recoversDownwardAfterUncalibratedFastWrite() {
        val serverNow = 1_770_000_000_000L
        val fastLocalNow = serverNow + 3L * 60L * 60L * 1000L // +3 hours fast

        // Simulate a write made BEFORE calibration
        val uncalibratedWrite = CloudClockSyncHelper.nextWriteTimestampMs(fastLocalNow)
        assertEquals(fastLocalNow, uncalibratedWrite)

        // Now server observation arrives showing local device was +3h ahead
        CloudClockSyncHelper.recordServerTimeObservation(
            serverTimeMs = serverNow,
            localObservedAtMs = fastLocalNow
        )

        // Next write must step back onto server timeline instead of remaining 3h in the future
        val calibratedWrite = CloudClockSyncHelper.nextWriteTimestampMs(fastLocalNow + 2_000L)
        assertTrue(calibratedWrite in (serverNow + 1_900L)..(serverNow + 3_000L))
    }

    @Test
    fun watermarkLogic_detectsAndRepairsFutureSkewedWatermark() {
        val serverNow = 1_770_000_000_000L
        val poisonedWatermark = serverNow + 4L * 60L * 60L * 1000L // +4 hours in future

        assertTrue(
            IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                storedWatermarkMs = poisonedWatermark,
                serverNowMs = serverNow
            )
        )
        assertFalse(
            IncrementalSyncWatermarkLogic.isFutureSkewedWatermark(
                storedWatermarkMs = serverNow + 5_000L,
                serverNowMs = serverNow
            )
        )

        // Lookback safely bounds query even before repair finishes
        val queryAfter = IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
            storedWatermarkMs = poisonedWatermark,
            serverNowMs = serverNow
        )
        assertEquals(serverNow - IncrementalSyncWatermarkLogic.INCREMENTAL_LOOKBACK_MS, queryAfter)

        // Repaired watermark ignores poisoned future updatedAt timestamps and keeps valid server bounds
        val repaired = IncrementalSyncWatermarkLogic.computeRepairedWatermark(
            serverNowMs = serverNow,
            observedUpdatedAtMs = listOf(
                serverNow - 120_000L,
                serverNow - 15_000L,
                poisonedWatermark
            )
        )
        assertEquals(serverNow - 15_000L, repaired)

        // Normal advanceWatermark capped with serverNowMs ignores future-skewed remote doc timestamps
        val advanced = IncrementalSyncWatermarkLogic.advanceWatermark(
            currentWatermarkMs = repaired,
            observedUpdatedAtMs = listOf(serverNow + 2_000L, poisonedWatermark),
            serverNowMs = serverNow
        )
        assertEquals(serverNow + 2_000L, advanced)
    }

    @Test
    fun incrementalQueryAfterMs_appliesLookbackWindowWithoutDroppingNearSimultaneousEdits() {
        val serverNow = 1_770_000_000_000L
        val storedWm = serverNow - 10_000L

        val afterMs = IncrementalSyncWatermarkLogic.computeIncrementalQueryAfterMs(
            storedWatermarkMs = storedWm,
            serverNowMs = serverNow
        )
        assertEquals(storedWm - IncrementalSyncWatermarkLogic.INCREMENTAL_LOOKBACK_MS, afterMs)
    }
}
