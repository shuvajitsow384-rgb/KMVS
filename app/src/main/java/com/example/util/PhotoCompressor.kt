package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max

data class CatalogPhotoNormalizationResult(
    val resolvedUri: String,
    val wasUpgraded: Boolean,
    val hadUnreadableSource: Boolean
)

object PhotoCompressor {

    const val CATALOG_MAX_IMAGE_CHARS = 220_000

    /**
     * Compresses image from Uri into an efficient Base64 data URL:
     * "data:image/jpeg;base64,..."
     * Scales max dimension to 480px and adapts quality/size to stay safely under [maxChars].
     */
    fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 480,
        quality: Int = 75,
        maxChars: Int = CATALOG_MAX_IMAGE_CHARS
    ): String? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }

            val targetMaxSample = (maxDimension.coerceAtLeast(256)) * 2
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
            val originalBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            val orientedBitmap = fixOrientation(context, uri, originalBitmap)
            val result = compressBitmapToBase64(
                bitmap = orientedBitmap,
                maxDimension = maxDimension,
                quality = quality,
                maxChars = maxChars
            )
            if (orientedBitmap !== originalBitmap && !orientedBitmap.isRecycled) {
                orientedBitmap.recycle()
            }
            if (!originalBitmap.isRecycled) {
                originalBitmap.recycle()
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
        maxDimension: Int = 480,
        quality: Int = 75,
        maxChars: Int = CATALOG_MAX_IMAGE_CHARS
    ): String? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null

            val passes = listOf(
                maxDimension to quality,
                360 to 62,
                280 to 52,
                220 to 44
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
     */
    fun normalizeForCatalog(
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
            return CatalogPhotoNormalizationResult(
                resolvedUri = sanitized,
                wasUpgraded = sanitized != trimmed,
                hadUnreadableSource = false
            )
        }

        // Handle local URIs, file paths, raw Base64, or oversized / non-standard data URIs
        val compressed: String? = when {
            trimmed.startsWith("https://", ignoreCase = true) -> null
            trimmed.startsWith("content://", ignoreCase = true) ||
                trimmed.startsWith("file://", ignoreCase = true) -> {
                compressUriToBase64(context, Uri.parse(trimmed), maxChars = maxChars)
            }
            trimmed.startsWith("/") -> {
                val file = File(trimmed)
                if (file.exists() && file.canRead()) {
                    compressUriToBase64(context, Uri.fromFile(file), maxChars = maxChars)
                } else {
                    null
                }
            }
            else -> {
                // Inline data URI (oversized / alternate MIME) or raw Base64 string
                base64ToBitmap(trimmed)?.let { bmp ->
                    val recompressed = compressBitmapToBase64(bmp, maxChars = maxChars)
                    if (!bmp.isRecycled) bmp.recycle()
                    recompressed
                }
            }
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

    /**
     * Converts raw Base64 or Data URI string to Bitmap
     */
    fun base64ToBitmap(dataString: String): Bitmap? {
        return try {
            val cleanBase64 = if (dataString.contains(",")) {
                dataString.substringAfter(",")
            } else {
                dataString
            }.filterNot { it.isWhitespace() }
                .replace('-', '+')
                .replace('_', '/')
            if (cleanBase64.isEmpty()) return null
            val decodedBytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
        } catch (e: Exception) {
            null
        }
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
