package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.util.PhotoCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Memory-safe, cache-backed Compose image renderer for Base64 data URIs, raw Base64 strings,
 * content/file URIs, and HTTPS URLs.
 *
 * - Reads bounded sampled Bitmaps synchronously from [PhotoCompressor] cache when warm (zero flicker).
 * - Decodes cache misses asynchronously on [Dispatchers.Default] with `inSampleSize` bounds.
 * - Falls back to Coil [AsyncImage] with explicit pixel size limits for non-Base64 URIs.
 */
@Composable
fun SafeBase64OrAsyncImage(
    imageData: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    maxDimensionPx: Int = PhotoCompressor.DEFAULT_THUMB_MAX_PX,
    preferRgb565: Boolean = true,
    filterQuality: FilterQuality = FilterQuality.Medium,
    fallbackContent: (@Composable () -> Unit)? = null
) {
    val trimmed = imageData.trim()
    if (trimmed.isBlank()) {
        fallbackContent?.invoke()
        return
    }

    val isInlineBase64 = isInlineBase64Image(trimmed)
    if (isInlineBase64) {
        val cached = PhotoCompressor.getCachedSampledBitmap(
            dataString = trimmed,
            maxDimensionPx = maxDimensionPx,
            preferRgb565 = preferRgb565
        )
        val decodedBitmap: Bitmap? by produceState(
            initialValue = cached,
            key1 = trimmed,
            key2 = maxDimensionPx,
            key3 = preferRgb565
        ) {
            if (value == null || value?.isRecycled == true) {
                value = withContext(Dispatchers.Default) {
                    PhotoCompressor.base64ToSampledBitmap(
                        dataString = trimmed,
                        maxDimensionPx = maxDimensionPx,
                        preferRgb565 = preferRgb565
                    )
                }
            }
        }

        val bmp = decodedBitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                filterQuality = filterQuality,
                modifier = modifier
            )
        } else {
            fallbackContent?.invoke()
        }
    } else {
        val context = LocalContext.current
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(trimmed)
                .size(maxDimensionPx.coerceIn(96, 1440))
                .crossfade(false)
                .build(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            filterQuality = filterQuality,
            modifier = modifier
        )
    }
}

private fun isInlineBase64Image(uri: String): Boolean {
    if (uri.startsWith("data:image", ignoreCase = true)) return true
    if (uri.startsWith("http://", ignoreCase = true) ||
        uri.startsWith("https://", ignoreCase = true) ||
        uri.startsWith("content://", ignoreCase = true) ||
        uri.startsWith("file://", ignoreCase = true) ||
        uri.startsWith("/")
    ) {
        return false
    }
    return uri.length > 64
}
