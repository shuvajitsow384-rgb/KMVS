package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class FirestoreReadTelemetryTest {

    private val pacificTz: TimeZone = TimeZone.getTimeZone("America/Los_Angeles")

    private fun pacificMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return Calendar.getInstance(pacificTz).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun recordGetDocumentLookup_countsLookupsAndBilledReadsSeparately() {
        val now = pacificMillis(2026, Calendar.DECEMBER, 8, 10, 0)
        var state = FirestoreReadTelemetryState()

        // Cache hit: lookup counted, 0 server reads
        state = FirestoreReadTelemetryEngine.recordGetDocumentLookup(
            state = state,
            billedReads = 1,
            isFromCache = true,
            nowMillis = now
        )
        assertEquals(1, state.getDocumentLookupsToday)
        assertEquals(0, state.getDocumentReadsToday)
        assertEquals(0, state.totalReadsToday)

        // Server hit: lookup counted AND 1 billed read added
        state = FirestoreReadTelemetryEngine.recordGetDocumentLookup(
            state = state,
            billedReads = 1,
            isFromCache = false,
            nowMillis = now + 1_000L
        )
        assertEquals(2, state.getDocumentLookupsToday)
        assertEquals(1, state.getDocumentReadsToday)
        assertEquals(1, state.totalReadsToday)

        // Query read combines cleanly into totalReadsToday
        state = FirestoreReadTelemetryEngine.recordQueryGet(
            state = state,
            billedReads = 14,
            isFromCache = false,
            nowMillis = now + 2_000L
        )
        assertEquals(1, state.queryGetLookupsToday)
        assertEquals(14, state.queryGetReadsToday)
        assertEquals(15, state.totalReadsToday)
    }

    @Test
    fun topListenersToday_ignoresCacheSnapshotsAndRanksTop5Descending() {
        val now = pacificMillis(2026, Calendar.DECEMBER, 8, 11, 30)
        var state = FirestoreReadTelemetryState()

        val counts = listOf(
            "orders" to 42,
            "products" to 481,
            "customers" to 190,
            "sales" to 320,
            "expenses" to 18,
            "ledger_entries" to 265,
            "product_batches" to 140
        )

        counts.forEachIndexed { idx, (name, serverReads) ->
            // Cache snapshot should add 0 reads
            state = FirestoreReadTelemetryEngine.recordListenerSnapshot(
                state = state,
                listenerName = name,
                billedReads = serverReads,
                isFromCache = true,
                nowMillis = now + idx * 100L
            )
            // Initial server snapshot adds billed reads
            state = FirestoreReadTelemetryEngine.recordListenerSnapshot(
                state = state,
                listenerName = name,
                billedReads = serverReads,
                isFromCache = false,
                nowMillis = now + idx * 100L + 50L
            )
        }

        // Incremental delta read on customers (+5) -> customers moves to 195
        state = FirestoreReadTelemetryEngine.recordListenerSnapshot(
            state = state,
            listenerName = "customers",
            billedReads = 5,
            isFromCache = false,
            nowMillis = now + 5_000L
        )

        val top5 = state.topListenersToday
        assertEquals(5, top5.size)
        assertEquals(
            listOf("products", "sales", "ledger_entries", "customers", "product_batches"),
            top5.map { it.listenerName }
        )
        assertEquals(listOf(481, 320, 265, 195, 140), top5.map { it.readsToday })
        assertEquals(1 + 1, state.listenerStatsByName["customers"]?.serverSnapshotsToday)
        assertEquals(1, state.listenerStatsByName["customers"]?.cacheSnapshotsToday)
        assertEquals(42 + 481 + 195 + 320 + 18 + 265 + 140, state.listenerReadsToday)
    }

    @Test
    fun recordListenerRestart_tracksAllSixReasonsNewestFirstAndRespectsMaxCap() {
        val now = pacificMillis(2026, Calendar.DECEMBER, 8, 12, 0)
        var state = FirestoreReadTelemetryState()

        val allSixReasons = listOf(
            ListenerRestartReason.APP_START,
            ListenerRestartReason.RESUME_SYNC,
            ListenerRestartReason.PULL_FROM_CLOUD,
            ListenerRestartReason.AUTH_CHANGE,
            ListenerRestartReason.QUOTA_ERROR_RETRY,
            ListenerRestartReason.RECONNECT
        )

        assertEquals(
            listOf(
                "app start",
                "Resume Sync",
                "Pull from Cloud",
                "auth change",
                "quota-error retry",
                "reconnect"
            ),
            allSixReasons.map { it.label }
        )

        allSixReasons.forEachIndexed { idx, reason ->
            state = FirestoreReadTelemetryEngine.recordListenerRestart(
                state = state,
                listenerName = "products",
                reason = reason,
                detail = "step-$idx",
                nowMillis = now + idx * 1_000L
            )
        }

        assertEquals(6, state.listenerStatsByName["products"]?.startsToday)
        assertEquals("reconnect", state.listenerStatsByName["products"]?.lastRestartReason)
        assertEquals(ListenerRestartReason.RECONNECT, state.latestRestart?.reason)
        assertEquals(allSixReasons.reversed(), state.recentRestarts.map { it.reason })

        // Verify cap at MAX_RECENT_RESTARTS
        repeat(75) { i ->
            state = FirestoreReadTelemetryEngine.recordListenerRestart(
                state = state,
                listenerName = "sales",
                reason = ListenerRestartReason.RECONNECT,
                nowMillis = now + 10_000L + i
            )
        }
        assertEquals(FirestoreReadTelemetryEngine.MAX_RECENT_RESTARTS, state.recentRestarts.size)
        assertTrue(state.recentRestarts.all { it.listenerName == "sales" })
    }

    @Test
    fun billingDayRollover_resetsDailyCountersTopListenersAndRestartsAtPacificMidnight() {
        val day1Late = pacificMillis(2026, Calendar.DECEMBER, 8, 23, 55)
        val day2Early = pacificMillis(2026, Calendar.DECEMBER, 9, 0, 1)

        var state = FirestoreReadTelemetryState()
        state = FirestoreReadTelemetryEngine.recordListenerRestart(
            state = state,
            listenerName = "products",
            reason = ListenerRestartReason.APP_START,
            nowMillis = day1Late
        )
        state = FirestoreReadTelemetryEngine.recordListenerSnapshot(
            state = state,
            listenerName = "products",
            billedReads = 120,
            isFromCache = false,
            nowMillis = day1Late + 1_000L
        )
        state = FirestoreReadTelemetryEngine.recordGetDocumentLookup(
            state = state,
            billedReads = 1,
            isFromCache = false,
            nowMillis = day1Late + 2_000L
        )

        assertEquals("2026-12-08", state.billingDayKey)
        assertEquals(121, state.totalReadsToday)
        assertEquals(1, state.getDocumentLookupsToday)
        assertEquals(1, state.topListenersToday.size)
        assertEquals(1, state.recentRestarts.size)

        // Crossing 00:00 America/Los_Angeles rolls over all daily counters and top listeners
        // while keeping current live session counters intact
        val rolled = FirestoreReadTelemetryEngine.normalizeForNow(state, day2Early)
        assertEquals("2026-12-09", rolled.billingDayKey)
        assertEquals(0, rolled.totalReadsToday)
        assertEquals(0, rolled.listenerReadsToday)
        assertEquals(0, rolled.getDocumentLookupsToday)
        assertEquals(0, rolled.getDocumentReadsToday)
        assertEquals(0, rolled.queryGetLookupsToday)
        assertEquals(0, rolled.queryGetReadsToday)
        assertTrue(rolled.topListenersToday.isEmpty())
        assertTrue(rolled.recentRestarts.isEmpty())
        assertNull(rolled.latestRestart)

        // Session counters survive midnight rollover for the active app process
        assertEquals(121, rolled.totalReadsSession)
        assertEquals(120, rolled.listenerReadsSession)
        assertEquals(1, rolled.getDocumentReadsSession)
        assertEquals(1, rolled.topListenersSession.size)
        assertEquals(120, rolled.topListenersSession.first().readsSession)
    }

    @Test
    fun sessionTrackingAndWarningThreshold_triggersAtThirtyThousandReads() {
        val now = pacificMillis(2026, Calendar.DECEMBER, 9, 9, 0)
        var state = FirestoreReadTelemetryState()

        state = FirestoreReadTelemetryEngine.recordListenerRestart(
            state = state,
            listenerName = "sales",
            reason = ListenerRestartReason.APP_START,
            nowMillis = now
        )
        state = FirestoreReadTelemetryEngine.recordListenerSnapshot(
            state = state,
            listenerName = "sales",
            billedReads = 1200,
            isFromCache = false,
            nowMillis = now + 100L
        )
        state = FirestoreReadTelemetryEngine.recordListenerSnapshot(
            state = state,
            listenerName = "products",
            billedReads = 450,
            isFromCache = false,
            nowMillis = now + 200L
        )

        assertEquals(1650, state.totalReadsSession)
        assertEquals(1650, state.listenerReadsSession)
        assertEquals(listOf("sales", "products"), state.topListenersSession.map { it.listenerName })
        assertEquals(listOf(1200, 450), state.topListenersSession.map { it.readsSession })
        assertEquals(1, state.listenerStatsByName["sales"]?.startsSession)
        assertEquals(false, state.isHighReadWarning)

        // Crossing 30,000 reads triggers isHighReadWarning
        state = FirestoreReadTelemetryEngine.recordListenerSnapshot(
            state = state,
            listenerName = "sales",
            billedReads = FirestoreReadTelemetryEngine.READ_WARNING_THRESHOLD - 1650,
            isFromCache = false,
            nowMillis = now + 300L
        )
        assertEquals(30_000, state.totalReadsSession)
        assertEquals(30_000, state.totalReadsToday)
        assertTrue(state.isHighReadWarning)
    }
}

