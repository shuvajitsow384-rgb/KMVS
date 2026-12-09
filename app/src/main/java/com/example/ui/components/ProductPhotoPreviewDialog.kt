package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.data.model.Product
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.util.PhotoCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shared high-resolution product photo preview dialog used by both POS and Stock screens.
 *
 * - Immediately displays the product's lightweight thumbnail as a placeholder while resolving
 *   the full-resolution (~1000px) photo from local disk cache or on-demand Firestore
 *   (`product_full_images/{productId}`).
 * - Loads the full image through Coil [AsyncImage] at its real size (`Size.ORIGINAL`, no tiny
 *   size override), `ContentScale.Fit`, and `FilterQuality.High`.
 * - Legacy products that only have the older thumbnail seamlessly display the thumbnail with
 *   `ContentScale.Fit` and `FilterQuality.High` without errors or crashes.
 */
@Composable
fun ProductPhotoPreviewDialog(
    product: Product,
    isBn: Boolean,
    resolveFullImageFile: suspend (Product) -> File?,
    subtitleText: String? = null,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val context = LocalContext.current
    val trimmedThumb = product.imageUri.trim()
    val displayName = remember(product.nameEn, product.nameBn, isBn) {
        if (isBn && product.nameBn.isNotBlank()) product.nameBn
        else product.nameEn.ifBlank { product.nameBn }
    }

    val isInlineBase64Thumb = remember(trimmedThumb) {
        isInlineBase64ImageUri(trimmedThumb)
    }

    // Decode thumbnail once (used as instant placeholder while full image loads, and as fallback for legacy products)
    val cachedThumb = remember(trimmedThumb) {
        if (isInlineBase64Thumb) {
            PhotoCompressor.getCachedSampledBitmap(
                dataString = trimmedThumb,
                maxDimensionPx = PhotoCompressor.DEFAULT_PREVIEW_MAX_PX,
                preferRgb565 = false
            )
        } else {
            null
        }
    }
    val thumbBitmap: Bitmap? by produceState(
        initialValue = cachedThumb,
        key1 = trimmedThumb,
        key2 = isInlineBase64Thumb
    ) {
        if (isInlineBase64Thumb && (value == null || value?.isRecycled == true)) {
            value = withContext(Dispatchers.Default) {
                PhotoCompressor.base64ToSampledBitmap(
                    dataString = trimmedThumb,
                    maxDimensionPx = PhotoCompressor.DEFAULT_PREVIEW_MAX_PX,
                    preferRgb565 = false
                )
            }
        }
    }

    val thumbPlaceholderDrawable = remember(thumbBitmap) {
        thumbBitmap?.takeIf { !it.isRecycled }?.let { BitmapDrawable(context.resources, it) }
    }

    // Resolve full-resolution photo file (local disk cache first -> on-demand Firestore fetch)
    var fullImageFile by remember(product.id, trimmedThumb) { mutableStateOf<File?>(null) }
    var isResolvingFull by remember(product.id, trimmedThumb) { mutableStateOf(trimmedThumb.isNotBlank()) }

    LaunchedEffect(product.id, trimmedThumb) {
        if (trimmedThumb.isBlank()) {
            fullImageFile = null
            isResolvingFull = false
            return@LaunchedEffect
        }
        isResolvingFull = true
        fullImageFile = withContext(Dispatchers.IO) {
            runCatching { resolveFullImageFile(product) }.getOrNull()
        }
        isResolvingFull = false
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .testTag("product_photo_preview_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = appColors.cardSurface,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = displayName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = appColors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("product_photo_preview_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                tint = appColors.textSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 260.dp, max = 460.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(appColors.elevatedSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        val resolvedFile = fullImageFile
                        when {
                            resolvedFile != null && resolvedFile.exists() -> {
                                // Load full-resolution image via Coil at real size (Size.ORIGINAL),
                                // using the decoded thumbnail as instant placeholder.
                                val request = remember(resolvedFile, resolvedFile.lastModified(), thumbPlaceholderDrawable) {
                                    ImageRequest.Builder(context)
                                        .data(resolvedFile)
                                        .size(Size.ORIGINAL)
                                        .allowHardware(true)
                                        .crossfade(true)
                                        .apply {
                                            if (thumbPlaceholderDrawable != null) {
                                                placeholder(thumbPlaceholderDrawable)
                                                error(thumbPlaceholderDrawable)
                                                fallback(thumbPlaceholderDrawable)
                                            }
                                        }
                                        .build()
                                }
                                AsyncImage(
                                    model = request,
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.High,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("product_photo_preview_full_image")
                                )
                            }

                            trimmedThumb.isNotBlank() && !isInlineBase64Thumb -> {
                                // Non-Base64 remote/content URI (e.g. https:// URL): load at Size.ORIGINAL
                                val request = remember(trimmedThumb, thumbPlaceholderDrawable) {
                                    ImageRequest.Builder(context)
                                        .data(trimmedThumb)
                                        .size(Size.ORIGINAL)
                                        .crossfade(true)
                                        .apply {
                                            if (thumbPlaceholderDrawable != null) {
                                                placeholder(thumbPlaceholderDrawable)
                                                error(thumbPlaceholderDrawable)
                                            }
                                        }
                                        .build()
                                }
                                AsyncImage(
                                    model = request,
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.High,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("product_photo_preview_uri_image")
                                )
                            }

                            thumbBitmap != null && thumbBitmap?.isRecycled == false -> {
                                // Placeholder while resolving remote full image, or graceful display
                                // for legacy thumbnail-only products.
                                Image(
                                    bitmap = thumbBitmap!!.asImageBitmap(),
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.High,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("product_photo_preview_thumb_fallback")
                                )
                            }

                            else -> {
                                Icon(
                                    imageVector = Icons.Default.Inventory2,
                                    contentDescription = displayName,
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(64.dp)
                                )
                            }
                        }

                        if (isResolvingFull && resolvedFile == null && trimmedThumb.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = appColors.cardSurface.copy(alpha = 0.86f),
                                shadowElevation = 2.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(16.dp)
                                )
                            }
                        }
                    }

                    if (!subtitleText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = subtitleText,
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            fontWeight = FontWeight.Medium,
                            color = appColors.textSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

private fun isInlineBase64ImageUri(uri: String): Boolean {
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
