package com.example.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.util.PhotoCompressor

private val imageBitmapWrapperCache = LruCache<Int, ImageBitmap>(512)

private fun cachedImageBitmapFor(bmp: Bitmap): ImageBitmap {
    val identityKey = System.identityHashCode(bmp)
    val existing = synchronized(imageBitmapWrapperCache) { imageBitmapWrapperCache.get(identityKey) }
    if (existing != null) return existing
    val created = bmp.asImageBitmap()
    synchronized(imageBitmapWrapperCache) {
        imageBitmapWrapperCache.put(identityKey, created)
    }
    return created
}

/**
 * Memory-safe, cache-backed Compose image renderer for Base64 data URIs, raw Base64 strings,
 * content/file URIs, and HTTPS URLs.
 *
 * - Renders warm LRU cache hits synchronously with ZERO coroutine allocation or recomposition.
 * - Decodes cache misses asynchronously via bounded IO semaphore without blocking Compose CPU threads.
 * - Falls back to Coil [AsyncImage] with explicit pixel size limits and RGB_565 config for non-Base64 URIs.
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
    val trimmed = remember(imageData) { imageData.trim() }
    if (trimmed.isBlank()) {
        fallbackContent?.invoke()
        return
    }

    val isInlineBase64 = remember(trimmed) { isInlineBase64Image(trimmed) }
    if (isInlineBase64) {
        val cached = remember(trimmed, maxDimensionPx, preferRgb565) {
            PhotoCompressor.getCachedSampledBitmap(
                dataString = trimmed,
                maxDimensionPx = maxDimensionPx,
                preferRgb565 = preferRgb565
            )
        }
        if (cached != null && !cached.isRecycled) {
            val imageBitmap = remember(cached) { cachedImageBitmapFor(cached) }
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                contentScale = contentScale,
                filterQuality = filterQuality,
                modifier = modifier
            )
        } else {
            AsyncDecodedBase64Image(
                trimmed = trimmed,
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale,
                maxDimensionPx = maxDimensionPx,
                preferRgb565 = preferRgb565,
                filterQuality = filterQuality,
                fallbackContent = fallbackContent
            )
        }
    } else {
        val context = LocalContext.current
        val boundedSize = maxDimensionPx.coerceIn(96, 1440)
        val request = remember(trimmed, boundedSize, preferRgb565) {
            ImageRequest.Builder(context)
                .data(trimmed)
                .size(boundedSize)
                .bitmapConfig(if (preferRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                .memoryCacheKey("${trimmed}_$boundedSize")
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            filterQuality = filterQuality,
            modifier = modifier
        )
    }
}

@Composable
private fun AsyncDecodedBase64Image(
    trimmed: String,
    contentDescription: String?,
    modifier: Modifier,
    contentScale: ContentScale,
    maxDimensionPx: Int,
    preferRgb565: Boolean,
    filterQuality: FilterQuality,
    fallbackContent: (@Composable () -> Unit)?
) {
    val decodedBitmap: Bitmap? by produceState<Bitmap?>(
        initialValue = null,
        key1 = trimmed,
        key2 = maxDimensionPx,
        key3 = preferRgb565
    ) {
        value = PhotoCompressor.base64ToSampledBitmapAsync(
            dataString = trimmed,
            maxDimensionPx = maxDimensionPx,
            preferRgb565 = preferRgb565
        )
    }

    val bmp = decodedBitmap
    if (bmp != null && !bmp.isRecycled) {
        val imageBitmap = remember(bmp) { cachedImageBitmapFor(bmp) }
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            contentScale = contentScale,
            filterQuality = filterQuality,
            modifier = modifier
        )
    } else {
        fallbackContent?.invoke()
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
