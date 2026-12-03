package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

data class CatalogPhotoNormalizationResult(
    val resolvedUri: String,
    val wasUpgraded: Boolean,
    val hadUnreadableSource: Boolean
)

object PhotoCompressor {

    const val CATALOG_MAX_IMAGE_CHARS = 220_000
    const val LOCAL_ROOM_MAX_IMAGE_CHARS = 48_000
    const val DEFAULT_THUMB_MAX_PX = 256
    const val DEFAULT_PREVIEW_MAX_PX = 768

    private val decodeSemaphore = java.util.concurrent.Semaphore(3)

    private val bitmapCache: LruCache<String, Bitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(32 * 1024)
        // Use up to ~1/16 of max heap, bounded cleanly at 12 MB for decoded thumbnails/previews
        val cacheSizeKb = min(12 * 1024, max(4 * 1024, maxKb / 16))
        object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return (value.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    fun clearMemoryCache() {
        bitmapCache.evictAll()
    }

    /**
     * Compacts an oversized inline Base64 data URL (e.g. > 48 KB) into a crisp, memory-safe
     * JPEG data URL (max ~32 KB / 44,000 chars) so 500+ products in Room never exceed CursorWindow
     * or heap limits. Returns null if [rawUri] does not need compaction or cannot be decoded.
     */
    fun compactInlineBase64ForRoom(
        rawUri: String?,
        targetMaxChars: Int = 44_000
    ): String? {
        val trimmed = rawUri?.trim().orEmpty()
        if (trimmed.length <= LOCAL_ROOM_MAX_IMAGE_CHARS) return null
        if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("/")
        ) {
            return null
        }
        return try {
            val bmp = decodeUncachedBase64Bitmap(
                dataString = trimmed,
                maxDimensionPx = 360,
                preferRgb565 = false
            ) ?: return null
            try {
                val compressed = compressBitmapToBase64(
                    bitmap = bmp,
                    maxDimension = 340,
                    quality = 65,
                    maxChars = targetMaxChars
                )
                if (!compressed.isNullOrBlank() && compressed.length < trimmed.length) {
                    compressed
                } else {
                    null
                }
            } finally {
                if (!bmp.isRecycled) {
                    bmp.recycle()
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Compresses image from Uri into an efficient Base64 data URL:
     * "data:image/jpeg;base64,..."
     * Scales max dimension to 480px and adapts quality/size to stay safely under [maxChars].
     */
    fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 380,
        quality: Int = 70,
        maxChars: Int = LOCAL_ROOM_MAX_IMAGE_CHARS
    ): String? {
        return try {
            val targetMaxSample = (maxDimension.coerceAtLeast(256)) * 2
            var decodedViaBitmapFactory = false
            var originalBitmap: Bitmap? = null

            try {
                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOptions)
                }

                var sampleSize = 1
                val srcW = boundsOptions.outWidth
                val srcH = boundsOptions.outHeight
                if (srcW > 0 && srcH > 0) {
                    while ((srcW / sampleSize) > targetMaxSample || (srcH / sampleSize) > targetMaxSample) {
                        sampleSize *= 2
                    }
                }

                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                originalBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOptions)
                }
                if (originalBitmap != null) {
                    decodedViaBitmapFactory = true
                }
            } catch (_: Throwable) {
                originalBitmap = null
            }

            if (originalBitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                originalBitmap = try {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val w = info.size.width
                        val h = info.size.height
                        var sample = 1
                        while ((w / sample) > targetMaxSample || (h / sample) > targetMaxSample) {
                            sample *= 2
                        }
                        if (sample > 1) {
                            decoder.setTargetSampleSize(sample)
                        }
                    }
                } catch (_: Throwable) {
                    null
                }
            }

            val loadedBitmap = originalBitmap ?: return null
            val orientedBitmap = if (decodedViaBitmapFactory) {
                fixOrientation(context, uri, loadedBitmap)
            } else {
                loadedBitmap
            }
            val result = compressBitmapToBase64(
                bitmap = orientedBitmap,
                maxDimension = maxDimension,
                quality = quality,
                maxChars = maxChars
            )
            if (orientedBitmap !== loadedBitmap && !orientedBitmap.isRecycled) {
                orientedBitmap.recycle()
            }
            if (!loadedBitmap.isRecycled) {
                loadedBitmap.recycle()
            }
            result
        } catch (e: Throwable) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Compresses an in-memory Bitmap (e.g. from camera capture) into an efficient Base64 data URL:
     * "data:image/jpeg;base64,..."
     * Steps down dimensions and JPEG quality if needed to stay within [maxChars].
     */
    fun compressBitmapToBase64(
        bitmap: Bitmap,
        maxDimension: Int = 380,
        quality: Int = 70,
        maxChars: Int = LOCAL_ROOM_MAX_IMAGE_CHARS
    ): String? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null

            val passes = listOf(
                maxDimension to quality,
                340 to 62,
                280 to 52,
                220 to 44,
                180 to 38
            )
            var lastEncoded: String? = null
            for ((passDim, passQuality) in passes) {
                val safeDim = passDim.coerceAtLeast(96)
                val safeQuality = passQuality.coerceIn(30, 95)
                val scale = safeDim.toFloat() / max(width, height)
                val scaledBitmap = if (scale < 1.0f) {
                    Bitmap.createScaledBitmap(
                        bitmap,
                        max(1, (width * scale).toInt()),
                        max(1, (height * scale).toInt()),
                        true
                    )
                } else {
                    bitmap
                }

                val byteArray = ByteArrayOutputStream().use { out ->
                    scaledBitmap.compress(Bitmap.CompressFormat.JPEG, safeQuality, out)
                    out.toByteArray()
                }
                if (scaledBitmap !== bitmap && !scaledBitmap.isRecycled) {
                    scaledBitmap.recycle()
                }
                val encoded = "data:image/jpeg;base64,${Base64.encodeToString(byteArray, Base64.NO_WRAP)}"
                lastEncoded = encoded
                if (encoded.length <= maxChars) {
                    return encoded
                }
            }
            lastEncoded
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Normalizes any product image reference (`https://`, compact or oversized `data:image/...`,
     * raw Base64, `content://`, `file://`, or local filesystem path) into a web-safe,
     * Firestore-friendly compressed JPEG data URL (or preserves valid HTTPS URLs).
     * If Android has revoked temporary `content://` permissions after an app update, falls back
     * to Coil's local disk/memory cache (`CachePolicy.READ_ONLY`) so visible POS photos recover cleanly.
     */
    suspend fun normalizeForCatalog(
        context: Context,
        rawUri: String?,
        maxChars: Int = CATALOG_MAX_IMAGE_CHARS
    ): CatalogPhotoNormalizationResult {
        val trimmed = rawUri?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return CatalogPhotoNormalizationResult(
                resolvedUri = "",
                wasUpgraded = false,
                hadUnreadableSource = false
            )
        }

        val sanitized = OnlineCatalogPublisher.sanitizePublicImageUrl(trimmed)
        if (sanitized.isNotEmpty() &&
            (sanitized.startsWith("https://", ignoreCase = true) || sanitized.length <= maxChars)
        ) {
            // If it's an inline Base64 photo larger than LOCAL_ROOM_MAX_IMAGE_CHARS, compact it so Room stays fast
            if (!sanitized.startsWith("https://", ignoreCase = true) &&
                sanitized.length > LOCAL_ROOM_MAX_IMAGE_CHARS
            ) {
                val compacted = compactInlineBase64ForRoom(sanitized, targetMaxChars = min(maxChars, 44_000))
                if (!compacted.isNullOrEmpty()) {
                    return CatalogPhotoNormalizationResult(
                        resolvedUri = compacted,
                        wasUpgraded = true,
                        hadUnreadableSource = false
                    )
                }
            }
            return CatalogPhotoNormalizationResult(
                resolvedUri = sanitized,
                wasUpgraded = sanitized != trimmed,
                hadUnreadableSource = false
            )
        }

        val effectiveMaxChars = min(maxChars, LOCAL_ROOM_MAX_IMAGE_CHARS)

        // Stage 1: Direct ContentResolver / File / Base64 decode
        var compressed: String? = when {
            trimmed.startsWith("https://", ignoreCase = true) -> null
            trimmed.startsWith("content://", ignoreCase = true) ||
                trimmed.startsWith("file://", ignoreCase = true) -> {
                compressUriToBase64(context, Uri.parse(trimmed), maxChars = effectiveMaxChars)
            }
            trimmed.startsWith("/") -> {
                val file = File(trimmed)
                if (file.exists() && file.canRead()) {
                    compressUriToBase64(context, Uri.fromFile(file), maxChars = effectiveMaxChars)
                } else {
                    null
                }
            }
            else -> {
                // Inline data URI (oversized / alternate MIME) or raw Base64 string
                decodeUncachedBase64Bitmap(trimmed, maxDimensionPx = 480, preferRgb565 = false)?.let { bmp ->
                    val recompressed = compressBitmapToBase64(bmp, maxChars = effectiveMaxChars)
                    if (!bmp.isRecycled) bmp.recycle()
                    recompressed
                }
            }
        }

        // Stage 2: Recover cached bitmap from Coil disk/memory cache (for expired PickVisualMedia grants)
        if (compressed.isNullOrEmpty() && !trimmed.startsWith("https://", ignoreCase = true)) {
            compressed = compressFromCoilCache(context, trimmed, maxChars = effectiveMaxChars)
        }

        if (!compressed.isNullOrEmpty() &&
            OnlineCatalogPublisher.sanitizePublicImageUrl(compressed).isNotEmpty()
        ) {
            return CatalogPhotoNormalizationResult(
                resolvedUri = compressed,
                wasUpgraded = compressed != trimmed,
                hadUnreadableSource = false
            )
        }

        if (sanitized.isNotEmpty()) {
            return CatalogPhotoNormalizationResult(
                resolvedUri = sanitized,
                wasUpgraded = sanitized != trimmed,
                hadUnreadableSource = false
            )
        }

        return CatalogPhotoNormalizationResult(
            resolvedUri = trimmed,
            wasUpgraded = false,
            hadUnreadableSource = true
        )
    }

    private suspend fun compressFromCoilCache(
        context: Context,
        rawUri: String,
        maxChars: Int
    ): String? = withContext(Dispatchers.IO) {
        try {
            val loader = Coil.imageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(rawUri)
                .memoryCachePolicy(CachePolicy.READ_ONLY)
                .diskCachePolicy(CachePolicy.READ_ONLY)
                .networkCachePolicy(CachePolicy.DISABLED)
                .allowHardware(false)
                .size(960)
                .build()
            val result = loader.execute(request) as? SuccessResult ?: return@withContext null
            val (bitmap, shouldRecycle) = drawableToSoftwareBitmap(result.drawable) ?: return@withContext null
            try {
                compressBitmapToBase64(bitmap, maxChars = maxChars)
            } finally {
                if (shouldRecycle && !bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawableToSoftwareBitmap(drawable: Drawable): Pair<Bitmap, Boolean>? {
        if (drawable is BitmapDrawable) {
            val bmp = drawable.bitmap
            if (bmp != null && !bmp.isRecycled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bmp.config == Bitmap.Config.HARDWARE) {
                    val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                    if (soft != null) return soft to true
                } else {
                    return bmp to false
                }
            }
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(960) ?: 480
        val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(960) ?: 480
        val target = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return target to true
    }

    /**
     * O(1) constant-time cache key builder that samples prefix, midpoint, and suffix slices
     * so we never iterate a 150 KB string on the main UI thread during Compose composition.
     */
    private fun buildCacheKey(
        dataString: String,
        maxDimensionPx: Int,
        preferRgb565: Boolean
    ): String {
        val len = dataString.length
        val samplePrefix = dataString.take(48).hashCode()
        val midStart = (len / 2).coerceAtMost((len - 1).coerceAtLeast(0))
        val midEnd = (midStart + 32).coerceAtMost(len)
        val sampleMid = if (midEnd > midStart) dataString.substring(midStart, midEnd).hashCode() else 0
        val sampleSuffix = dataString.takeLast(32).hashCode()
        return "${len}_${samplePrefix}_${sampleMid}_${sampleSuffix}_${maxDimensionPx}_${if (preferRgb565) 565 else 8888}"
    }

    fun getCachedSampledBitmap(
        dataString: String,
        maxDimensionPx: Int = DEFAULT_THUMB_MAX_PX,
        preferRgb565: Boolean = true
    ): Bitmap? {
        if (dataString.isBlank()) return null
        val safeMaxDim = maxDimensionPx.coerceIn(64, 1440)
        val key = buildCacheKey(dataString, safeMaxDim, preferRgb565)
        val cached = synchronized(bitmapCache) { bitmapCache.get(key) }
        return if (cached != null && !cached.isRecycled) cached else null
    }

    /**
     * Memory-safe cached Base64 decoder using [BitmapFactory.Options.inSampleSize] and optional RGB_565.
     * Prevents OutOfMemoryError across large scrolling product lists and dialogs.
     */
    fun base64ToSampledBitmap(
        dataString: String,
        maxDimensionPx: Int = DEFAULT_THUMB_MAX_PX,
        preferRgb565: Boolean = true
    ): Bitmap? {
        if (dataString.isBlank()) return null
        val safeMaxDim = maxDimensionPx.coerceIn(64, 1440)
        val key = buildCacheKey(dataString, safeMaxDim, preferRgb565)
        synchronized(bitmapCache) {
            val cached = bitmapCache.get(key)
            if (cached != null && !cached.isRecycled) {
                return cached
            }
        }

        decodeSemaphore.acquire()
        val decoded = try {
            synchronized(bitmapCache) {
                val cachedAfterWait = bitmapCache.get(key)
                if (cachedAfterWait != null && !cachedAfterWait.isRecycled) {
                    return cachedAfterWait
                }
            }
            decodeUncachedBase64Bitmap(
                dataString = dataString,
                maxDimensionPx = safeMaxDim,
                preferRgb565 = preferRgb565
            )
        } finally {
            decodeSemaphore.release()
        } ?: return null

        synchronized(bitmapCache) {
            bitmapCache.put(key, decoded)
        }
        return decoded
    }

    /**
     * Converts raw Base64 or Data URI string to a safely bounded Bitmap.
     */
    fun base64ToBitmap(
        dataString: String,
        maxDimensionPx: Int = DEFAULT_PREVIEW_MAX_PX
    ): Bitmap? {
        return base64ToSampledBitmap(
            dataString = dataString,
            maxDimensionPx = maxDimensionPx,
            preferRgb565 = maxDimensionPx <= 320
        )
    }

    private fun decodeUncachedBase64Bitmap(
        dataString: String,
        maxDimensionPx: Int,
        preferRgb565: Boolean
    ): Bitmap? {
        return try {
            val commaIdx = dataString.indexOf(',')
            val payload = if (commaIdx >= 0) dataString.substring(commaIdx + 1) else dataString
            if (payload.isEmpty()) return null
            val hasUrlSafeChars = payload.indexOf('-') >= 0 || payload.indexOf('_') >= 0
            val decodedBytes = try {
                Base64.decode(payload, if (hasUrlSafeChars) Base64.URL_SAFE else Base64.DEFAULT)
            } catch (_: IllegalArgumentException) {
                val cleaned = payload.filterNot { it.isWhitespace() }
                    .replace('-', '+')
                    .replace('_', '/')
                if (cleaned.isEmpty()) return null
                Base64.decode(cleaned, Base64.DEFAULT)
            }
            if (decodedBytes.size < 4 || !hasImageMagicHeader(decodedBytes)) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size, bounds)
            var sampleSize = 1
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) {
                return null
            }
            while ((srcW / sampleSize) > maxDimensionPx && (srcH / sampleSize) > maxDimensionPx) {
                sampleSize *= 2
            }

            val config = if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = config
                }
                BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size, opts)
            } catch (_: OutOfMemoryError) {
                clearMemoryCache()
                System.gc()
                val fallbackOpts = BitmapFactory.Options().apply {
                    inSampleSize = (sampleSize * 2).coerceAtLeast(2)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                try {
                    BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size, fallbackOpts)
                } catch (_: Throwable) {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun hasImageMagicHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val isJpeg = b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF
        val isPng = b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47
        val isGif = b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38
        val isWebp = b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46
        val isBmp = b0 == 0x42 && b1 == 0x4D
        val isIsobmff = bytes.size >= 8 &&
            bytes[4].toInt() == 'f'.code &&
            bytes[5].toInt() == 't'.code &&
            bytes[6].toInt() == 'y'.code &&
            bytes[7].toInt() == 'p'.code
        return isJpeg || isPng || isGif || isWebp || isBmp || isIsobmff
    }

    private fun fixOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return bitmap
            val exif = inputStream.use { ExifInterface(it) }

            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                else -> return bitmap
            }

            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: Exception) {
            bitmap
        }
    }
}
