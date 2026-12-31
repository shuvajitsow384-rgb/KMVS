package com.example.data.sync

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Tracks the calibrated clock offset between this device and Firestore Server time so
 * `updatedAt` timestamps written by phones and tablets share a single consistent epoch timeline.
 *
 * Keeps `updatedAt` numeric (epoch millis) for compatibility with existing Firestore range queries
 * while allowing automatic detection and recovery when any device had a fast/slow local clock.
 */
object CloudClockSyncHelper {

    const val MIN_VALID_EPOCH_MS: Long = 1_577_836_800_000L // 2020-01-01T00:00:00Z
    const val CLOCK_SKEW_TOLERANCE_MS: Long = 60_000L
    private const val LARGE_DRIFT_RESET_THRESHOLD_MS: Long = 15_000L

    private val serverOffsetMs = AtomicLong(0L)
    private val calibrated = AtomicBoolean(false)
    private val lastEmittedWriteMs = AtomicLong(0L)

    fun hasServerCalibration(): Boolean = calibrated.get()

    fun currentOffsetMs(): Long = serverOffsetMs.get()

    fun recordServerTimeObservation(
        serverTimeMs: Long,
        localObservedAtMs: Long = System.currentTimeMillis()
    ) {
        if (serverTimeMs < MIN_VALID_EPOCH_MS || localObservedAtMs < MIN_VALID_EPOCH_MS) return
        val sampleOffset = serverTimeMs - localObservedAtMs

        if (calibrated.compareAndSet(false, true)) {
            serverOffsetMs.set(sampleOffset)
            return
        }

        val prevOffset = serverOffsetMs.get()
        val updatedOffset = if (abs(sampleOffset - prevOffset) > LARGE_DRIFT_RESET_THRESHOLD_MS) {
            sampleOffset
        } else {
            ((prevOffset * 2L) + sampleOffset) / 3L
        }
        serverOffsetMs.set(updatedOffset)

        val calibratedNow = (localObservedAtMs + updatedOffset).coerceAtLeast(1L)
        val prevWrite = lastEmittedWriteMs.get()
        if (prevWrite > calibratedNow + CLOCK_SKEW_TOLERANCE_MS) {
            lastEmittedWriteMs.compareAndSet(prevWrite, calibratedNow)
        }
    }

    fun calibratedServerNowMs(localNowMs: Long = System.currentTimeMillis()): Long {
        return (localNowMs + serverOffsetMs.get()).coerceAtLeast(1L)
    }

    fun nextWriteTimestampMs(localNowMs: Long = System.currentTimeMillis()): Long {
        val calibratedNow = calibratedServerNowMs(localNowMs)
        while (true) {
            val prev = lastEmittedWriteMs.get()
            val candidate = if (prev > calibratedNow + CLOCK_SKEW_TOLERANCE_MS) {
                // Recover downward if calibration corrected a previously fast local clock.
                calibratedNow
            } else {
                maxOf(calibratedNow, prev + 1L)
            }
            if (lastEmittedWriteMs.compareAndSet(prev, candidate)) {
                return candidate
            }
        }
    }

    fun resetForTesting() {
        serverOffsetMs.set(0L)
        calibrated.set(false)
        lastEmittedWriteMs.set(0L)
    }
}
