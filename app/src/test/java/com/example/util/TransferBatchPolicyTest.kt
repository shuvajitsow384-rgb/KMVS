package com.example.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferBatchPolicyTest {

    @Test
    fun chunkItemsForTransfer_splitsLargeDatasetRespectingOpAndByteLimits() {
        val items = (1..1_250).map { idx ->
            val hasMirror = idx % 2 == 0
            val opCount = if (hasMirror) 2 else 1
            val approxBytes = if (idx % 10 == 0) 60_000 else 1_024
            BatchPayloadItem(item = idx, opCount = opCount, approxBytes = approxBytes)
        }

        val chunks = TransferBatchPolicy.chunkItemsForTransfer(items)
        assertTrue("Expected many small batches for 1,250 records", chunks.size >= 25)
        assertEquals((1..1_250).toList(), chunks.flatten())

        val itemMap = items.associateBy { it.item }
        for (chunk in chunks) {
            val totalOps = chunk.sumOf { itemMap.getValue(it).opCount }
            val totalBytes = chunk.sumOf { itemMap.getValue(it).approxBytes }
            assertTrue("Chunk exceeded max ops: $totalOps", totalOps <= TransferBatchPolicy.TRANSFER_MAX_BATCH_OPS)
            assertTrue("Chunk exceeded max bytes: $totalBytes", totalBytes <= TransferBatchPolicy.TRANSFER_MAX_BATCH_BYTES)
        }
    }

    @Test
    fun chunkItemsForTransfer_isolatesOversizedSingleItemWithoutDroppingIt() {
        val items = listOf(
            BatchPayloadItem(item = "a", opCount = 1, approxBytes = 10_000),
            BatchPayloadItem(item = "huge", opCount = 1, approxBytes = 500_000),
            BatchPayloadItem(item = "b", opCount = 1, approxBytes = 10_000)
        )

        val chunks = TransferBatchPolicy.chunkItemsForTransfer(items)
        assertEquals(listOf(listOf("a"), listOf("huge"), listOf("b")), chunks)
    }

    @Test
    fun sanitizeInlineMediaForCloud_keepsNormalPhotosAndDropsOversizedBlobs() {
        val valid = "data:image/jpeg;base64," + "A".repeat(120_000)
        val oversized = "data:image/jpeg;base64," + "B".repeat(TransferBatchPolicy.MAX_SINGLE_DOC_INLINE_MEDIA_CHARS + 10)

        assertEquals(valid, TransferBatchPolicy.sanitizeInlineMediaForCloud(valid))
        assertEquals("", TransferBatchPolicy.sanitizeInlineMediaForCloud(oversized))
    }

    @Test
    fun computeWizardProgressFraction_interpolatesSmoothlyAcrossCloudStep() {
        assertEquals(0.20f, TransferBatchPolicy.computeWizardProgressFraction(1, 5, 0, 0), 0.001f)
        assertEquals(0.60f, TransferBatchPolicy.computeWizardProgressFraction(3, 5, 0, 0), 0.001f)
        assertEquals(0.60f, TransferBatchPolicy.computeWizardProgressFraction(4, 5, 0, 1000), 0.001f)
        assertEquals(0.78f, TransferBatchPolicy.computeWizardProgressFraction(4, 5, 500, 1000), 0.001f)
        assertEquals(0.96f, TransferBatchPolicy.computeWizardProgressFraction(4, 5, 1000, 1000), 0.001f)
        assertEquals(1.00f, TransferBatchPolicy.computeWizardProgressFraction(5, 5, 1000, 1000), 0.001f)
    }

    @Test
    fun transferCloudCancelHandle_cancelsSuspendedCloudUploadImmediately() = runBlocking {
        val handle = TransferCloudCancelHandle()
        assertFalse(handle.isCancelledByUser())

        val hungJob = async {
            delay(60_000L)
            "never_reached"
        }
        handle.attachCloudJob(hungJob)
        handle.requestFinishLocally()

        assertTrue(handle.isCancelledByUser())
        var caughtCancel = false
        try {
            hungJob.await()
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertTrue("Expected suspended cloud job to cancel immediately", caughtCancel)
    }
}
