package com.example.util

import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure Kotlin chunking, timeout, progress, and cancellation utilities for large-dataset
 * (1,000+ records and many photos) store transfers to Cloud Firestore.
 */
object TransferBatchPolicy {
    /** Max Firestore write operations per WriteBatch during transfer/sync. */
    const val TRANSFER_MAX_BATCH_OPS = 60

    /**
     * Max estimated payload bytes per WriteBatch (~350 KB). Keeps commits fast and resilient
     * on slower mobile connections with embedded base64 product/bill photos.
     */
    const val TRANSFER_MAX_BATCH_BYTES = 350_000

    /** Paced background/migration batch ops limit (~40 ops per commit) for Spark rate friendliness. */
    const val PACED_BATCH_MAX_OPS = 40

    /** Paced background/migration batch byte limit (~320 KB per commit). */
    const val PACED_BATCH_MAX_BYTES = 320_000

    /** Inter-batch yield pause so paced commits never saturate Firestore or starve UI threads. */
    const val PACED_BATCH_PAUSE_MS = 120L

    /**
     * Max inline image/media character count permitted in a single Firestore document field.
     * Matches [OnlineCatalogPublisher.MAX_INLINE_IMAGE_CHARS] to stay safely under 1 MiB.
     */
    const val MAX_SINGLE_DOC_INLINE_MEDIA_CHARS = OnlineCatalogPublisher.MAX_INLINE_IMAGE_CHARS

    /**
     * Max inline multi-photo JSON array characters permitted in a single Firestore document
     * (supports up to 4 balanced full-page Khata/bill photos under Firestore's 1 MiB cap).
     */
    const val MAX_MULTI_PHOTO_INLINE_MEDIA_CHARS = 700_000

    /** Per-batch commit timeout so a stalled gRPC write stream never freezes the transfer UI. */
    const val BATCH_COMMIT_TIMEOUT_MS = 25_000L

    /** Base byte overhead estimate per Firestore document write. */
    const val BASE_DOC_OVERHEAD_BYTES = 768

    /**
     * Splits [items] into payload-safe batches where each batch contains at most [maxOps]
     * Firestore operations and at most [maxBytes] estimated bytes. If a single item itself
     * exceeds [maxOps] or [maxBytes], it is placed into its own isolated single-item batch
     * so it cannot block or bloat neighboring records.
     */
    fun <T> chunkItemsForTransfer(
        items: List<BatchPayloadItem<T>>,
        maxOps: Int = TRANSFER_MAX_BATCH_OPS,
        maxBytes: Int = TRANSFER_MAX_BATCH_BYTES
    ): List<List<T>> {
        if (items.isEmpty()) return emptyList()
        val safeMaxOps = maxOps.coerceAtLeast(1)
        val safeMaxBytes = maxBytes.coerceAtLeast(BASE_DOC_OVERHEAD_BYTES)

        val chunks = mutableListOf<List<T>>()
        var current = mutableListOf<T>()
        var opsInChunk = 0
        var bytesInChunk = 0

        for (entry in items) {
            val itemOps = entry.opCount.coerceAtLeast(1)
            val itemBytes = entry.approxBytes.coerceAtLeast(128)
            val wouldOverflow = current.isNotEmpty() && (
                opsInChunk + itemOps > safeMaxOps ||
                    bytesInChunk + itemBytes > safeMaxBytes
                )
            if (wouldOverflow) {
                chunks.add(current)
                current = mutableListOf()
                opsInChunk = 0
                bytesInChunk = 0
            }
            current.add(entry.item)
            opsInChunk += itemOps
            bytesInChunk += itemBytes
        }
        if (current.isNotEmpty()) {
            chunks.add(current)
        }
        return chunks
    }

    /**
     * Guards an inline media string (photoUri / billPhotoUri / billPhotosJson) before adding
     * it to a Firestore batch payload. Returns the string untouched when within
     * [MAX_SINGLE_DOC_INLINE_MEDIA_CHARS], or empty string if an oversized legacy blob would
     * risk exceeding Firestore's 1 MiB single-document limit.
     */
    fun sanitizeInlineMediaForCloud(raw: String, maxChars: Int = MAX_SINGLE_DOC_INLINE_MEDIA_CHARS): String {
        if (raw.length <= maxChars) return raw
        return ""
    }

    /**
     * Computes a smooth 0f..1f progress bar fraction across the 5 transfer phases, interpolating
     * smoothly across step 4 (`cloud_*`) using real uploaded record counts.
     */
    fun computeWizardProgressFraction(
        step: Int,
        totalSteps: Int,
        processedCount: Int,
        totalCount: Int
    ): Float {
        if (totalSteps <= 0) return 0f
        if (step == 4 && totalSteps >= 5 && totalCount > 0) {
            val subRatio = (processedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
            // Step 3 ends at 0.60f; smoothly advance from 0.60f up to 0.96f across cloud batches.
            return (0.60f + 0.36f * subRatio).coerceIn(0f, 0.98f)
        }
        return (step.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
    }
}

data class BatchPayloadItem<T>(
    val item: T,
    val opCount: Int = 1,
    val approxBytes: Int = TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES
)

data class TransferProgressUpdate(
    val stage: String,
    val completedSteps: Int,
    val totalSteps: Int,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val currentBatch: Int = 0,
    val totalBatches: Int = 0,
    val canFinishLocally: Boolean = false
)

data class TransferCloudProgress(
    val stage: String,
    val uploadedDocs: Int,
    val totalDocs: Int,
    val currentBatch: Int,
    val totalBatches: Int
)

data class TransferCloudBatchCheckpoint(
    val committedDocsCount: Int = 0,
    val productIds: Set<String> = emptySet(),
    val catalogMirrorIds: Set<String> = emptySet(),
    val batchIds: Set<String> = emptySet(),
    val customerIds: Set<String> = emptySet(),
    val ledgerIds: Set<String> = emptySet(),
    val supplierIds: Set<String> = emptySet(),
    val purchaseIds: Set<String> = emptySet(),
    val saleIds: Set<String> = emptySet(),
    val saleReturnIds: Set<String> = emptySet(),
    val stockOutIds: Set<String> = emptySet(),
    val expenseIds: Set<String> = emptySet(),
    val categoriesCommitted: Boolean = false
)

data class TransferCloudUploadReport(
    val uploadedDocs: Int = 0,
    val totalPlannedDocs: Int = 0,
    val succeeded: Boolean = false,
    val timedOut: Boolean = false,
    val cancelledByUser: Boolean = false,
    val failureReason: String? = null
)

/**
 * Allows the UI ("Finish Locally & Sync Later") to immediately cancel ONLY the foreground
 * cloud upload step without aborting the local Room transaction or trapping the wizard.
 */
class TransferCloudCancelHandle {
    private val cancelledByUser = AtomicBoolean(false)
    private val activeCloudJob = AtomicReference<Job?>(null)

    fun attachCloudJob(job: Job?) {
        activeCloudJob.set(job)
        if (cancelledByUser.get()) {
            job?.cancel()
        }
    }

    fun clearCloudJob() {
        activeCloudJob.set(null)
    }

    fun requestFinishLocally() {
        cancelledByUser.set(true)
        activeCloudJob.get()?.cancel()
    }

    fun isCancelledByUser(): Boolean = cancelledByUser.get()
}
