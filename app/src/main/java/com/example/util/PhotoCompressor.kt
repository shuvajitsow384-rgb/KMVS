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
import androidx.core.content.FileProvider
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CatalogPhotoNormalizationResult(
    val resolvedUri: String,
    val wasUpgraded: Boolean,
    val hadUnreadableSource: Boolean
)

data class DualProductPhotoResult(
    val thumbnailBase64: String,
    val fullBase64: String,
    val fullWidth: Int,
    val fullHeight: Int
)

object PhotoCompressor {

    const val MAX_PRODUCT_IMAGE_DIMENSION_PX = 800
    const val DEFAULT_JPEG_QUALITY = 80
    const val MAX_PRODUCT_IMAGE_BYTES = 120 * 1024
    val QUALITY_STEPS = intArrayOf(80, 75, 70, 65)

    // Dual-resolution product photo constants (always resized from the ORIGINAL file)
    const val PRODUCT_THUMB_MAX_DIMENSION_PX = 300
    const val PRODUCT_THUMB_JPEG_QUALITY = 75
    const val PRODUCT_THUMB_MAX_BYTES = 45 * 1024
    const val PRODUCT_THUMB_MAX_CHARS = 70_000
    val PRODUCT_THUMB_QUALITY_STEPS = intArrayOf(75, 70, 65)

    const val PRODUCT_FULL_MAX_DIMENSION_PX = 1000
    const val PRODUCT_FULL_JPEG_QUALITY = 84
    const val PRODUCT_FULL_MAX_BYTES = 450 * 1024
    const val PRODUCT_FULL_MAX_CHARS = 700_000
    val PRODUCT_FULL_QUALITY_STEPS = intArrayOf(84, 80, 75, 70)

    const val CATALOG_MAX_IMAGE_CHARS = 220_000
    const val LOCAL_ROOM_MAX_IMAGE_CHARS = 170_000
    const val DEFAULT_THUMB_MAX_PX = 300
    const val DEFAULT_PREVIEW_MAX_PX = 1200

    private val decodeSemaphore = java.util.concurrent.Semaphore(3)
    private val asyncDecodeSemaphore = Semaphore(4)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val imageDecodeDispatcher = Dispatchers.IO.limitedParallelism(4)

    private val bitmapCache: LruCache<String, Bitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(32 * 1024)
        // Use up to ~1/6 of max heap, bounded at 48 MB so 460+ POS thumbnails stay warm during scroll
        val cacheSizeKb = min(48 * 1024, max(8 * 1024, maxKb / 6))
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
     * Center-crops [bitmap] to a 1:1 square and resizes so the longest side is at most [maxDimension]
     * (default 800 px), never upscaling a smaller image.
     */
    fun centerCropAndResizeSquare(
        bitmap: Bitmap,
        maxDimension: Int = MAX_PRODUCT_IMAGE_DIMENSION_PX
    ): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val cropSide = min(width, height)
        val cropX = (width - cropSide) / 2
        val cropY = (height - cropSide) / 2

        val cropped = if (cropX == 0 && cropY == 0 && width == height) {
            bitmap
        } else {
            Bitmap.createBitmap(bitmap, cropX, cropY, cropSide, cropSide)
        }

        val targetSide = min(cropSide, maxDimension.coerceAtLeast(1))
        val finalBitmap = if (targetSide < cropSide) {
            Bitmap.createScaledBitmap(cropped, targetSide, targetSide, true)
        } else {
            cropped
        }

        if (cropped !== bitmap && cropped !== finalBitmap && !cropped.isRecycled) {
            cropped.recycle()
        }
        return finalBitmap
    }

    /**
     * Pure calculation of target `(width, height)` preserving [srcWidth]:[srcHeight] aspect ratio
     * so the longest side is at most [maxLongestSide]. Never upscales smaller dimensions.
     */
    fun calculateAspectFitDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxLongestSide: Int
    ): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 0 to 0
        val safeMax = maxLongestSide.coerceAtLeast(1)
        val longest = max(srcWidth, srcHeight)
        if (longest <= safeMax) return srcWidth to srcHeight
        val scale = safeMax.toFloat() / longest.toFloat()
        val targetW = (srcWidth * scale).roundToInt().coerceAtLeast(1)
        val targetH = (srcHeight * scale).roundToInt().coerceAtLeast(1)
        return targetW to targetH
    }

    /**
     * Preserves aspect ratio and downscales [bitmap] so its longest side is at most [maxLongestSide]
     * using two-step / progressive filtered downscaling ([Bitmap.createScaledBitmap] with filter = true).
     * Never upscales a smaller bitmap.
     */
    fun scaleBitmapProgressive(
        bitmap: Bitmap,
        maxLongestSide: Int
    ): Bitmap {
        val srcW = bitmap.width
        val srcH = bitmap.height
        val (targetW, targetH) = calculateAspectFitDimensions(srcW, srcH, maxLongestSide)
        if (targetW <= 0 || targetH <= 0 || (targetW == srcW && targetH == srcH)) return bitmap

        var current = bitmap
        while (current.width / 2 >= targetW && current.height / 2 >= targetH) {
            val nextW = (current.width / 2).coerceAtLeast(targetW)
            val nextH = (current.height / 2).coerceAtLeast(targetH)
            val stepped = Bitmap.createScaledBitmap(current, nextW, nextH, true)
            if (current !== bitmap && current !== stepped && !current.isRecycled) {
                current.recycle()
            }
            current = stepped
        }

        if (current.width == targetW && current.height == targetH) {
            return current
        }

        val finalBitmap = Bitmap.createScaledBitmap(current, targetW, targetH, true)
        if (current !== bitmap && current !== finalBitmap && !current.isRecycled) {
            current.recycle()
        }
        return finalBitmap
    }

    /**
     * Creates a temp JPEG file inside `cacheDir/product_photos` and its FileProvider [Uri]
     * for full-resolution `ActivityResultContracts.TakePicture` camera capture.
     */
    fun createProductCameraTempFile(context: Context): Pair<File, Uri> {
        val dir = File(context.cacheDir, "product_photos")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val file = File(dir, "prod_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    /**
     * Decodes a `data:image/...;base64,...` or raw Base64 string into raw image bytes without re-encoding.
     */
    fun decodeBase64ToBytes(dataString: String): ByteArray? {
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
            if (decodedBytes.size < 4 || !hasImageMagicHeader(decodedBytes)) null else decodedBytes
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Produces BOTH a sharp full-resolution product image (longest side <= 1000px, JPEG 84)
     * and a lightweight grid thumbnail (longest side <= 300px, JPEG 75) directly from the
     * ORIGINAL [uri] after fixing EXIF orientation. Neither copy is ever compressed from the other.
     */
    fun compressUriToDualProductPhotos(
        context: Context,
        uri: Uri
    ): DualProductPhotoResult? {
        return try {
            // Keep at least 2x full target during initial power-of-2 sampling so progressive scaling stays sharp
            val decodeFloorPx = PRODUCT_FULL_MAX_DIMENSION_PX * 2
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
                    while ((srcW / (sampleSize * 2)) >= decodeFloorPx &&
                        (srcH / (sampleSize * 2)) >= decodeFloorPx
                    ) {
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
                        while ((w / (sample * 2)) >= decodeFloorPx &&
                            (h / (sample * 2)) >= decodeFloorPx
                        ) {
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

            try {
                compressBitmapToDualProductPhotos(orientedBitmap)
            } finally {
                if (orientedBitmap !== loadedBitmap && !orientedBitmap.isRecycled) {
                    orientedBitmap.recycle()
                }
                if (!loadedBitmap.isRecycled) {
                    loadedBitmap.recycle()
                }
            }
        } catch (e: Throwable) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Encodes both the 1000px JPEG-84 full image and the 300px JPEG-75 thumbnail independently
     * from the same original oriented [originalBitmap].
     */
    fun compressBitmapToDualProductPhotos(
        originalBitmap: Bitmap
    ): DualProductPhotoResult? {
        if (originalBitmap.width <= 0 || originalBitmap.height <= 0) return null
        return try {
            val fullBmp = scaleBitmapProgressive(originalBitmap, PRODUCT_FULL_MAX_DIMENSION_PX)
            val fullWidth = fullBmp.width
            val fullHeight = fullBmp.height
            val fullBase64 = try {
                encodeBitmapToJpegDataUrl(
                    bitmap = fullBmp,
                    qualitySteps = PRODUCT_FULL_QUALITY_STEPS,
                    maxBytes = PRODUCT_FULL_MAX_BYTES,
                    maxChars = PRODUCT_FULL_MAX_CHARS
                )
            } finally {
                if (fullBmp !== originalBitmap && !fullBmp.isRecycled) {
                    fullBmp.recycle()
                }
            } ?: return null

            val thumbBmp = scaleBitmapProgressive(originalBitmap, PRODUCT_THUMB_MAX_DIMENSION_PX)
            val thumbBase64 = try {
                encodeBitmapToJpegDataUrl(
                    bitmap = thumbBmp,
                    qualitySteps = PRODUCT_THUMB_QUALITY_STEPS,
                    maxBytes = PRODUCT_THUMB_MAX_BYTES,
                    maxChars = PRODUCT_THUMB_MAX_CHARS
                )
            } finally {
                if (thumbBmp !== originalBitmap && !thumbBmp.isRecycled) {
                    thumbBmp.recycle()
                }
            } ?: return null

            DualProductPhotoResult(
                thumbnailBase64 = thumbBase64,
                fullBase64 = fullBase64,
                fullWidth = fullWidth,
                fullHeight = fullHeight
            )
        } catch (e: Throwable) {
            e.printStackTrace()
            null
        }
    }

    private fun encodeBitmapToJpegDataUrl(
        bitmap: Bitmap,
        qualitySteps: IntArray,
        maxBytes: Int,
        maxChars: Int
    ): String? {
        var lastEncoded: String? = null
        for (stepQuality in qualitySteps) {
            val safeQuality = stepQuality.coerceIn(30, 95)
            val byteArray = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, safeQuality, out)
                out.toByteArray()
            }
            val encoded = "data:image/jpeg;base64,${Base64.encodeToString(byteArray, Base64.NO_WRAP)}"
            lastEncoded = encoded
            if (byteArray.size <= maxBytes && encoded.length <= maxChars) {
                return encoded
            }
        }
        return lastEncoded
    }

    /**
     * Compacts an oversized inline Base64 data URL into a crisp 800x800 1:1 JPEG data URL
     * under 120 KB using quality steps (80, 75, 70, 65). Returns null if [rawUri] does not
     * need compaction or cannot be decoded.
     */
    fun compactInlineBase64ForRoom(
        rawUri: String?,
        targetMaxChars: Int = LOCAL_ROOM_MAX_IMAGE_CHARS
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
                maxDimensionPx = MAX_PRODUCT_IMAGE_DIMENSION_PX,
                preferRgb565 = false
            ) ?: return null
            try {
                val compressed = compressBitmapToBase64(
                    bitmap = bmp,
                    maxDimension = MAX_PRODUCT_IMAGE_DIMENSION_PX,
                    quality = DEFAULT_JPEG_QUALITY,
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
     * Compresses image from Uri into a Base64 JPEG data URL:
     * `"data:image/jpeg;base64,..."`
     * When [preserveAspectRatio] is `false` (default for products/avatars), center-crops to 1:1 square.
     * When [preserveAspectRatio] is `true` (for Khata, bill, and expense documents), scales the
     * full page proportionally without cropping any edges.
     */
    fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = MAX_PRODUCT_IMAGE_DIMENSION_PX,
        quality: Int = DEFAULT_JPEG_QUALITY,
        maxChars: Int = LOCAL_ROOM_MAX_IMAGE_CHARS,
        preserveAspectRatio: Boolean = false,
        maxBytes: Int = MAX_PRODUCT_IMAGE_BYTES,
        qualityStepsOverride: IntArray? = null
    ): String? {
        return try {
            val safeTargetDim = maxDimension.coerceAtLeast(256)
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
                    while ((srcW / (sampleSize * 2)) >= safeTargetDim &&
                        (srcH / (sampleSize * 2)) >= safeTargetDim
                    ) {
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
                        while ((w / (sample * 2)) >= safeTargetDim &&
                            (h / (sample * 2)) >= safeTargetDim
                        ) {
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
                maxChars = maxChars,
                preserveAspectRatio = preserveAspectRatio,
                maxBytes = maxBytes,
                qualityStepsOverride = qualityStepsOverride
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
     * Compresses an in-memory Bitmap into a Base64 JPEG data URL:
     * `"data:image/jpeg;base64,..."`
     * When [preserveAspectRatio] is `false`, center-crops to 1:1 square.
     * When [preserveAspectRatio] is `true`, preserves the full uncropped image dimensions.
     */
    fun compressBitmapToBase64(
        bitmap: Bitmap,
        maxDimension: Int = MAX_PRODUCT_IMAGE_DIMENSION_PX,
        quality: Int = DEFAULT_JPEG_QUALITY,
        maxChars: Int = LOCAL_ROOM_MAX_IMAGE_CHARS,
        preserveAspectRatio: Boolean = false,
        maxBytes: Int = MAX_PRODUCT_IMAGE_BYTES,
        qualityStepsOverride: IntArray? = null
    ): String? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null

            val processedBitmap = if (preserveAspectRatio) {
                scaleBitmapProgressive(bitmap, maxDimension.coerceAtLeast(96))
            } else {
                centerCropAndResizeSquare(bitmap, maxDimension.coerceAtLeast(96))
            }
            val qualitySteps = when {
                qualityStepsOverride != null && qualityStepsOverride.isNotEmpty() -> qualityStepsOverride
                quality == DEFAULT_JPEG_QUALITY -> QUALITY_STEPS
                preserveAspectRatio -> intArrayOf(quality.coerceIn(30, 95), 68, 60, 52).distinct().toIntArray()
                else -> intArrayOf(quality.coerceIn(30, 95), 75, 70, 65).distinct().toIntArray()
            }

            var lastEncoded: String? = null
            try {
                for (stepQuality in qualitySteps) {
                    val safeQuality = stepQuality.coerceIn(30, 95)
                    val byteArray = ByteArrayOutputStream().use { out ->
                        processedBitmap.compress(Bitmap.CompressFormat.JPEG, safeQuality, out)
                        out.toByteArray()
                    }
                    val encoded = "data:image/jpeg;base64,${Base64.encodeToString(byteArray, Base64.NO_WRAP)}"
                    lastEncoded = encoded
                    if (byteArray.size <= maxBytes && encoded.length <= maxChars) {
                        return encoded
                    }
                }
            } finally {
                if (processedBitmap !== bitmap && !processedBitmap.isRecycled) {
                    processedBitmap.recycle()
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
            if (!sanitized.startsWith("https://", ignoreCase = true) &&
                sanitized.length > LOCAL_ROOM_MAX_IMAGE_CHARS
            ) {
                val compacted = compactInlineBase64ForRoom(sanitized, targetMaxChars = min(maxChars, LOCAL_ROOM_MAX_IMAGE_CHARS))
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
                decodeUncachedBase64Bitmap(trimmed, maxDimensionPx = MAX_PRODUCT_IMAGE_DIMENSION_PX, preferRgb565 = false)?.let { bmp ->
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
                .size(1600)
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
     * Non-blocking async Base64 decoder pinned to a bounded IO dispatcher so rapid
     * LazyGrid scrolling never starves Compose animations or blocks Dispatchers.Default.
     */
    suspend fun base64ToSampledBitmapAsync(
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

        return asyncDecodeSemaphore.withPermit {
            synchronized(bitmapCache) {
                val cachedAfterWait = bitmapCache.get(key)
                if (cachedAfterWait != null && !cachedAfterWait.isRecycled) {
                    return@withPermit cachedAfterWait
                }
            }
            val decoded = withContext(imageDecodeDispatcher) {
                decodeUncachedBase64Bitmap(
                    dataString = dataString,
                    maxDimensionPx = safeMaxDim,
                    preferRgb565 = preferRgb565
                )
            } ?: return@withPermit null

            synchronized(bitmapCache) {
                bitmapCache.put(key, decoded)
            }
            decoded
        }
    }

    /**
     * Background scroll-ahead warmer for inline Base64 thumbnails so items entering the
     * LazyVerticalGrid viewport hit the synchronous LRU memory cache with zero fling jank.
     */
    suspend fun prewarmThumbnailCache(
        imageUris: List<String>,
        maxDimensionPx: Int = 128,
        preferRgb565: Boolean = true
    ) = withContext(imageDecodeDispatcher) {
        val safeMaxDim = maxDimensionPx.coerceIn(64, 1440)
        for (raw in imageUris) {
            ensureActive()
            val trimmed = raw.trim()
            if (trimmed.length <= 64) continue
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("content://", ignoreCase = true) ||
                trimmed.startsWith("file://", ignoreCase = true) ||
                trimmed.startsWith("/")
            ) {
                continue
            }
            val key = buildCacheKey(trimmed, safeMaxDim, preferRgb565)
            val alreadyWarm = synchronized(bitmapCache) {
                val bmp = bitmapCache.get(key)
                bmp != null && !bmp.isRecycled
            }
            if (alreadyWarm) continue

            val decoded = decodeUncachedBase64Bitmap(
                dataString = trimmed,
                maxDimensionPx = safeMaxDim,
                preferRgb565 = preferRgb565
            )
            if (decoded != null) {
                synchronized(bitmapCache) {
                    bitmapCache.put(key, decoded)
                }
            }
            yield()
        }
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
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
                else -> return bitmap
            }

            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: Exception) {
            bitmap
        }
    }
}
