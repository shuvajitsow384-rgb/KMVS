package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.ui.theme.appColors
import com.example.util.BillPhotoHelper
import com.example.util.PhotoCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Interactive Bill Photos / Invoice Snapshots section for Supplier Purchase Bill:
 * - Working Camera capture via runtime CAMERA permission + FileProvider TakePicture
 * - Working multi-select Gallery via zero-permission Android Photo Picker (up to 4 photos)
 * - Live X/4 counter, thumbnail strip with remove button, and tap-to-zoom full-screen viewer
 */
@Composable
fun BillPhotoAttachmentsSection(
    photos: List<String>,
    onPhotosChange: (List<String>) -> Unit,
    isBn: Boolean,
    modifier: Modifier = Modifier,
    maxPhotos: Int = BillPhotoHelper.MAX_BILL_PHOTOS,
    labelText: String? = null,
    viewerTitlePrefix: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isProcessing by remember { mutableStateOf(false) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var viewerStartIndex by remember { mutableStateOf<Int?>(null) }

    val remainingSlots = (maxPhotos - photos.size).coerceAtLeast(0)

    fun processSelectedUris(uris: List<Uri>, cleanupFile: File? = null) {
        if (uris.isEmpty()) {
            cleanupFile?.delete()
            return
        }
        scope.launch {
            isProcessing = true
            permissionNotice = null
            val compressed = withContext(Dispatchers.IO) {
                uris.take(remainingSlots.coerceAtLeast(1)).mapNotNull { uri ->
                    BillPhotoHelper.compressBillPhotoUri(context, uri)
                }
            }
            cleanupFile?.delete()
            isProcessing = false

            if (compressed.isEmpty()) {
                Toast.makeText(
                    context,
                    if (isBn) "ছবি প্রসেস করা যায়নি, আবার চেষ্টা করুন" else "Could not process selected photo",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val merged = BillPhotoHelper.mergePhotos(photos, compressed, maxPhotos)
                onPhotosChange(merged)
                if (uris.size > remainingSlots && remainingSlots > 0) {
                    Toast.makeText(
                        context,
                        if (isBn) "সর্বোচ্চ ${maxPhotos}টি ছবি যোগ করা যাবে" else "Maximum $maxPhotos photos allowed per bill",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        val uri = pendingCameraUri
        pendingCameraFile = null
        pendingCameraUri = null
        if (success && uri != null) {
            processSelectedUris(listOf(uri), cleanupFile = file)
        } else {
            file?.delete()
        }
    }

    fun startCameraCapture() {
        if (remainingSlots <= 0) {
            Toast.makeText(
                context,
                if (isBn) "ইতিমধ্যে ${maxPhotos}টি ছবি যোগ করা হয়েছে" else "Already reached $maxPhotos photos limit",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        try {
            val (file, uri) = BillPhotoHelper.createTempBillPhotoTarget(context)
            pendingCameraFile = file
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            pendingCameraFile?.delete()
            pendingCameraFile = null
            pendingCameraUri = null
            permissionNotice = if (isBn) {
                "ক্যামেরা চালু করা যায়নি: ${e.message ?: "ত্রুটি"}"
            } else {
                "Unable to open camera: ${e.message ?: "device error"}"
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionNotice = null
            startCameraCapture()
        } else {
            permissionNotice = if (isBn) {
                "বিলের ছবি তুলতে ক্যামেরা অনুমতি প্রয়োজন। অথবা গ্যালারি ব্যবহার করুন।"
            } else {
                "Camera permission is required to capture bill photos. You can still use Gallery."
            }
        }
    }

    val multiGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxPhotos.coerceAtLeast(2))
    ) { uris ->
        if (uris.isNotEmpty()) {
            processSelectedUris(uris)
        }
    }

    val singleGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            processSelectedUris(listOf(uri))
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        val appColors = MaterialTheme.appColors
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = labelText ?: if (isBn) "বিলের ছবি / ইনভয়েস স্ন্যাপশট:" else "Bill Photos / Invoice Snapshots:",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.textSecondary
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (photos.isNotEmpty()) appColors.lightGreenTint else appColors.subtleSurface
            ) {
                Text(
                    text = "${photos.size}/$maxPhotos ${if (isBn) "ছবি" else "Photos"}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (photos.isNotEmpty()) appColors.successGreen else appColors.textSecondary,
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .testTag("bill_photos_count_badge")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val hasCameraPerm = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasCameraPerm) {
                        startCameraCapture()
                    } else {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                enabled = remainingSlots > 0 && !isProcessing,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("bill_photo_camera_button"),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "ক্যামেরা" else "Camera",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                onClick = {
                    if (remainingSlots <= 0) {
                        Toast.makeText(
                            context,
                            if (isBn) "সর্বোচ্চ ${maxPhotos}টি ছবি যোগ করা হয়েছে" else "Maximum $maxPhotos photos reached",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@OutlinedButton
                    }
                    permissionNotice = null
                    val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    if (remainingSlots == 1) {
                        singleGalleryLauncher.launch(request)
                    } else {
                        multiGalleryLauncher.launch(request)
                    }
                },
                enabled = remainingSlots > 0 && !isProcessing,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("bill_photo_gallery_button"),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Image,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "গ্যালারি (একাধিক)" else "Gallery (Multi)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (isProcessing) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = appColors.accentMaroon
                )
                Text(
                    text = if (isBn) "বিলের ছবি সংকুচিত করা হচ্ছে..." else "Optimizing bill snapshot...",
                    fontSize = 11.5.sp,
                    color = appColors.textSecondary
                )
            }
        }

        if (permissionNotice != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = permissionNotice!!,
                fontSize = 11.5.sp,
                color = appColors.dangerAccent,
                fontWeight = FontWeight.Medium
            )
        }

        if (photos.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            BillPhotoThumbnailStrip(
                photos = photos,
                isBn = isBn,
                onPhotoClick = { index -> viewerStartIndex = index },
                onRemovePhoto = { index ->
                    if (index in photos.indices) {
                        onPhotosChange(photos.toMutableList().apply { removeAt(index) })
                    }
                }
            )
        }
    }

    viewerStartIndex?.let { startIdx ->
        if (photos.isNotEmpty()) {
            BillPhotoViewerDialog(
                photos = photos,
                initialIndex = startIdx.coerceIn(0, photos.lastIndex),
                isBn = isBn,
                onDismiss = { viewerStartIndex = null },
                titlePrefix = viewerTitlePrefix,
                onDeletePhoto = { deleteIdx ->
                    val updated = photos.toMutableList().apply {
                        if (deleteIdx in indices) removeAt(deleteIdx)
                    }
                    onPhotosChange(updated)
                    if (updated.isEmpty()) {
                        viewerStartIndex = null
                    }
                }
            )
        }
    }
}

/**
 * Reusable horizontal thumbnail strip for both editable bill drafts and read-only Purchase History.
 */
@Composable
fun BillPhotoThumbnailStrip(
    photos: List<String>,
    isBn: Boolean,
    onPhotoClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    thumbnailSize: Dp = 84.dp,
    onRemovePhoto: ((Int) -> Unit)? = null
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(photos) { index, photoData ->
            Box(
                modifier = Modifier
                    .size(thumbnailSize)
                    .testTag("bill_photo_thumb_$index")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.appColors.cardSurface)
                        .border(1.dp, MaterialTheme.appColors.cardBorder, RoundedCornerShape(12.dp))
                        .clickable { onPhotoClick(index) },
                    contentAlignment = Alignment.Center
                ) {
                    BillPhotoImage(
                        photoData = photoData,
                        contentDescription = if (isBn) "বিলের ছবি ${index + 1}" else "Bill photo ${index + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Subtle zoom hint badge at bottom-left
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.6f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "#${index + 1}",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                if (onRemovePhoto != null) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFDC2626),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { onRemovePhoto(index) }
                            .testTag("bill_photo_remove_$index")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "ছবি মুছুন" else "Remove photo",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen pinch-to-zoom & pan viewer for checking supplier bill/invoice snapshots.
 */
@Composable
fun BillPhotoViewerDialog(
    photos: List<String>,
    initialIndex: Int,
    isBn: Boolean,
    onDismiss: () -> Unit,
    titlePrefix: String? = null,
    subtitleText: String? = null,
    onDeletePhoto: ((Int) -> Unit)? = null
) {
    if (photos.isEmpty()) return

    var currentIndex by remember(photos.size) {
        mutableIntStateOf(initialIndex.coerceIn(0, photos.lastIndex))
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(currentIndex) {
        scale = 1f
        offset = Offset.Zero
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale > 1.01f) {
            offset + panChange
        } else {
            Offset.Zero
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B1120))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Zoomable Photo Canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentIndex) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .transformable(state = transformState),
                contentAlignment = Alignment.Center
            ) {
                BillPhotoImage(
                    photoData = photos[currentIndex.coerceIn(0, photos.lastIndex)],
                    contentDescription = if (isBn) "বিলের পূর্ণ ছবি" else "Full screen bill photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 64.dp, horizontal = 12.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }

            // Top Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val resolvedTitlePrefix = titlePrefix ?: if (isBn) "বিলের ছবি" else "Bill Photo"
                Text(
                    text = "$resolvedTitlePrefix ${currentIndex + 1} / ${photos.size}",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (scale > 1.05f) {
                        IconButton(
                            onClick = {
                                scale = 1f
                                offset = Offset.Zero
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = if (isBn) "জুম রিসেট" else "Reset zoom",
                                tint = Color.White
                            )
                        }
                    }
                    if (onDeletePhoto != null) {
                        IconButton(
                            onClick = {
                                val target = currentIndex
                                if (currentIndex >= photos.lastIndex && currentIndex > 0) {
                                    currentIndex -= 1
                                }
                                onDeletePhoto(target)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("bill_photo_viewer_delete")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = if (isBn) "ছবি মুছুন" else "Delete photo",
                                tint = Color(0xFFFCA5A5)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bill_photo_viewer_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close viewer",
                            tint = Color.White
                        )
                    }
                }
            }

            // Bottom Hint & Prev/Next Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (photos.size > 1) {
                    IconButton(
                        onClick = { if (currentIndex > 0) currentIndex -= 1 },
                        enabled = currentIndex > 0,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = if (isBn) "আগের ছবি" else "Previous photo",
                            tint = if (currentIndex > 0) Color.White else Color.White.copy(alpha = 0.3f)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(48.dp))
                }

                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!subtitleText.isNullOrBlank()) {
                        Text(
                            text = subtitleText,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = if (isBn) "জুম করতে পিঞ্চ বা ডাবল-ট্যাপ করুন" else "Pinch or double-tap to zoom",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp
                    )
                }

                if (photos.size > 1) {
                    IconButton(
                        onClick = { if (currentIndex < photos.lastIndex) currentIndex += 1 },
                        enabled = currentIndex < photos.lastIndex,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = if (isBn) "পরের ছবি" else "Next photo",
                            tint = if (currentIndex < photos.lastIndex) Color.White else Color.White.copy(alpha = 0.3f)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(48.dp))
                }
            }
        }
    }
}

@Composable
internal fun BillPhotoImage(
    photoData: String,
    contentDescription: String,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    SafeBase64OrAsyncImage(
        imageData = photoData,
        contentDescription = contentDescription,
        contentScale = contentScale,
        maxDimensionPx = if (contentScale == ContentScale.Fit) 1200 else 320,
        preferRgb565 = contentScale != ContentScale.Fit,
        modifier = modifier
    )
}
