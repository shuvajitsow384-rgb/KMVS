package com.example.util

import android.content.Context
import android.util.Base64
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class PendingFullImagePayload(
    val productId: String,
    val fullImageData: String,
    val thumbHash: String,
    val width: Int,
    val height: Int
)

/**
 * Local disk cache and pending cloud sync queue for full-resolution (~1000px) product photos.
 *
 * - Keeps full-res JPEG bytes out of Room and out of the main `products/{id}` Firestore doc
 *   so product list loading remains fast and uses zero extra reads.
 * - Tracks a lightweight fingerprint of each product's thumbnail (`imageUri`) so that when a
 *   photo is updated on another device, stale local full-res caches automatically invalidate.
 * - Never re-compresses JPEG bytes on save/upload; writes exact encoded bytes to disk and reads
 *   them straight back for Firestore upload and Coil `Size.ORIGINAL` display.
 */
object ProductFullImageStore {

    private const val PREFS_NAME = "product_full_image_cache_v1"
    private const val DIR_NAME = "product_full_images"
    private const val KEY_PENDING_UPLOADS = "pending_upload_ids"
    private const val KEY_PENDING_DELETES = "pending_delete_ids"
    private const val PREFIX_THUMB_FP = "fp_"
    private const val PREFIX_WIDTH = "w_"
    private const val PREFIX_HEIGHT = "h_"

    // Negative cache for legacy products without a Firestore full-image doc (cleared if thumbnail changes)
    private val missingRemoteByKey = ConcurrentHashMap<String, Boolean>()

    fun computeThumbFingerprint(thumbUri: String?): String {
        val trimmed = thumbUri?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val len = trimmed.length
        val prefixHash = trimmed.take(48).hashCode()
        val midStart = (len / 2).coerceAtMost((len - 1).coerceAtLeast(0))
        val midEnd = (midStart + 32).coerceAtMost(len)
        val midHash = if (midEnd > midStart) trimmed.substring(midStart, midEnd).hashCode() else 0
        val suffixHash = trimmed.takeLast(32).hashCode()
        return "${len}_${prefixHash}_${midHash}_${suffixHash}"
    }

    private fun safeFileName(productId: String): String {
        val sanitized = productId.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return if (sanitized.isNotEmpty()) "$sanitized.jpg" else "unknown_${productId.hashCode()}.jpg"
    }

    private fun imageDir(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun imageFile(context: Context, productId: String): File {
        return File(imageDir(context), safeFileName(productId))
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Returns the locally cached full-resolution JPEG [File] for [productId] if it exists on disk
     * and matches the current thumbnail fingerprint, or `null` if not cached / stale.
     */
    fun getLocalFullImageFile(
        context: Context,
        productId: String,
        currentThumbUri: String
    ): File? {
        if (productId.isBlank() || currentThumbUri.isBlank()) return null
        val file = imageFile(context, productId)
        if (!file.exists() || file.length() <= 0L) return null
        val savedFp = prefs(context).getString("$PREFIX_THUMB_FP$productId", null)
        val currentFp = computeThumbFingerprint(currentThumbUri)
        if (!savedFp.isNullOrEmpty() && savedFp != currentFp) {
            // Product photo was replaced on another device; invalidate stale full-res file
            runCatching { file.delete() }
            return null
        }
        return file
    }

    /**
     * Persists a freshly generated full-res product photo to local disk immediately and queues
     * it for upload to Firestore `product_full_images/{productId}`.
     */
    fun stagePendingUpload(
        context: Context,
        productId: String,
        thumbUri: String,
        fullBase64: String,
        width: Int,
        height: Int
    ): File? {
        if (productId.isBlank() || fullBase64.isBlank()) return null
        val bytes = PhotoCompressor.decodeBase64ToBytes(fullBase64) ?: return null
        return try {
            val file = imageFile(context, productId)
            file.writeBytes(bytes)
            val fp = computeThumbFingerprint(thumbUri)
            val p = prefs(context)
            val uploads = p.getStringSet(KEY_PENDING_UPLOADS, emptySet()).orEmpty().toMutableSet()
            val deletes = p.getStringSet(KEY_PENDING_DELETES, emptySet()).orEmpty().toMutableSet()
            uploads.add(productId)
            deletes.remove(productId)
            p.edit()
                .putString("$PREFIX_THUMB_FP$productId", fp)
                .putInt("$PREFIX_WIDTH$productId", width)
                .putInt("$PREFIX_HEIGHT$productId", height)
                .putStringSet(KEY_PENDING_UPLOADS, uploads)
                .putStringSet(KEY_PENDING_DELETES, deletes)
                .apply()
            missingRemoteByKey.remove("$productId|$fp")
            file
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Saves a full-resolution photo downloaded from Firestore `product_full_images/{productId}`
     * into the local disk cache (no re-encoding).
     */
    fun saveDownloadedFullImage(
        context: Context,
        productId: String,
        thumbUri: String,
        fullBase64: String
    ): File? {
        if (productId.isBlank() || fullBase64.isBlank()) return null
        val bytes = PhotoCompressor.decodeBase64ToBytes(fullBase64) ?: return null
        return try {
            val file = imageFile(context, productId)
            file.writeBytes(bytes)
            val fp = computeThumbFingerprint(thumbUri)
            prefs(context).edit()
                .putString("$PREFIX_THUMB_FP$productId", fp)
                .apply()
            missingRemoteByKey.remove("$productId|$fp")
            file
        } catch (_: Throwable) {
            null
        }
    }

    fun readPendingUploadPayload(
        context: Context,
        productId: String
    ): PendingFullImagePayload? {
        if (productId.isBlank()) return null
        val p = prefs(context)
        val pending = p.getStringSet(KEY_PENDING_UPLOADS, emptySet()).orEmpty()
        if (productId !in pending) return null
        val file = imageFile(context, productId)
        if (!file.exists() || file.length() <= 0L) {
            markUploadComplete(context, productId)
            return null
        }
        return try {
            val bytes = file.readBytes()
            val encoded = "data:image/jpeg;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}"
            if (encoded.length > PhotoCompressor.PRODUCT_FULL_MAX_CHARS) {
                markUploadComplete(context, productId)
                return null
            }
            PendingFullImagePayload(
                productId = productId,
                fullImageData = encoded,
                thumbHash = p.getString("$PREFIX_THUMB_FP$productId", "").orEmpty(),
                width = p.getInt("$PREFIX_WIDTH$productId", 0),
                height = p.getInt("$PREFIX_HEIGHT$productId", 0)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun getPendingUploadIds(context: Context): Set<String> {
        return prefs(context).getStringSet(KEY_PENDING_UPLOADS, emptySet()).orEmpty().toSet()
    }

    fun getPendingDeleteIds(context: Context): Set<String> {
        return prefs(context).getStringSet(KEY_PENDING_DELETES, emptySet()).orEmpty().toSet()
    }

    fun markUploadComplete(context: Context, productId: String) {
        val p = prefs(context)
        val uploads = p.getStringSet(KEY_PENDING_UPLOADS, emptySet()).orEmpty().toMutableSet()
        if (uploads.remove(productId)) {
            p.edit().putStringSet(KEY_PENDING_UPLOADS, uploads).apply()
        }
    }

    fun markDeleteComplete(context: Context, productId: String) {
        val p = prefs(context)
        val deletes = p.getStringSet(KEY_PENDING_DELETES, emptySet()).orEmpty().toMutableSet()
        if (deletes.remove(productId)) {
            p.edit().putStringSet(KEY_PENDING_DELETES, deletes).apply()
        }
    }

    /**
     * Called when a user removes the photo from an existing product.
     */
    fun clearLocalAndMarkDelete(context: Context, productId: String) {
        if (productId.isBlank()) return
        runCatching { imageFile(context, productId).delete() }
        val p = prefs(context)
        val uploads = p.getStringSet(KEY_PENDING_UPLOADS, emptySet()).orEmpty().toMutableSet()
        val deletes = p.getStringSet(KEY_PENDING_DELETES, emptySet()).orEmpty().toMutableSet()
        uploads.remove(productId)
        deletes.add(productId)
        p.edit()
            .remove("$PREFIX_THUMB_FP$productId")
            .remove("$PREFIX_WIDTH$productId")
            .remove("$PREFIX_HEIGHT$productId")
            .putStringSet(KEY_PENDING_UPLOADS, uploads)
            .putStringSet(KEY_PENDING_DELETES, deletes)
            .apply()
    }

    fun removeLocalCacheOnly(context: Context, productId: String) {
        if (productId.isBlank()) return
        runCatching { imageFile(context, productId).delete() }
        val p = prefs(context)
        val uploads = p.getStringSet(KEY_PENDING_UPLOADS, emptySet()).orEmpty().toMutableSet()
        val deletes = p.getStringSet(KEY_PENDING_DELETES, emptySet()).orEmpty().toMutableSet()
        uploads.remove(productId)
        deletes.remove(productId)
        p.edit()
            .remove("$PREFIX_THUMB_FP$productId")
            .remove("$PREFIX_WIDTH$productId")
            .remove("$PREFIX_HEIGHT$productId")
            .putStringSet(KEY_PENDING_UPLOADS, uploads)
            .putStringSet(KEY_PENDING_DELETES, deletes)
            .apply()
    }

    fun isMarkedMissingRemote(productId: String, thumbUri: String): Boolean {
        val fp = computeThumbFingerprint(thumbUri)
        return missingRemoteByKey["$productId|$fp"] == true
    }

    fun markMissingRemote(productId: String, thumbUri: String) {
        val fp = computeThumbFingerprint(thumbUri)
        missingRemoteByKey["$productId|$fp"] = true
    }

    fun requeueAllCachedImagesForMigrationUpload(
        context: Context,
        knownProductIds: Collection<String>
    ): Int {
        val dir = imageDir(context)
        val existingFileNames = dir.listFiles()?.asSequence()
            ?.filter { it.isFile && it.length() > 0L }
            ?.map { it.name }
            ?.toSet()
            ?: emptySet()
        if (existingFileNames.isEmpty()) return 0

        val matchedIds = linkedSetOf<String>()
        for (rawId in knownProductIds) {
            val cleanId = rawId.trim()
            if (cleanId.isNotEmpty() && safeFileName(cleanId) in existingFileNames) {
                matchedIds.add(cleanId)
            }
        }
        if (matchedIds.isEmpty()) return 0

        val p = prefs(context)
        val uploads = p.getStringSet(KEY_PENDING_UPLOADS, emptySet()).orEmpty().toMutableSet()
        val deletes = p.getStringSet(KEY_PENDING_DELETES, emptySet()).orEmpty().toMutableSet()
        var newlyAdded = 0
        for (id in matchedIds) {
            if (id !in deletes && uploads.add(id)) {
                newlyAdded++
            }
        }
        if (newlyAdded > 0) {
            p.edit().putStringSet(KEY_PENDING_UPLOADS, uploads).apply()
        }
        return uploads.size
    }

    fun clearSessionNegativeCache() {
        missingRemoteByKey.clear()
    }
}
