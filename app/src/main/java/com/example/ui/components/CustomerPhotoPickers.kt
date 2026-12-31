package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.model.LedgerEntry
import com.example.ui.theme.appColors
import com.example.util.BillPhotoHelper
import com.example.util.CustomerPhonePhotoStatus
import com.example.util.PhotoCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reusable circular Customer Photo picker with Camera (TakePicture + runtime CAMERA permission)
 * and Gallery (zero-permission Android Photo Picker), showing role-aware status text underneath.
 */
@Composable
fun CustomerAvatarPhotoPicker(
    photoUri: String,
    phonePhotoStatus: CustomerPhonePhotoStatus,
    isBn: Boolean,
    onPhotoChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "customer_photo"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors

    var showChooser by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun processSelectedUri(uri: Uri?, cleanupFile: File? = null) {
        if (uri == null) {
            cleanupFile?.delete()
            return
        }
        scope.launch {
            isProcessing = true
            permissionNotice = null
            val compressed = withContext(Dispatchers.IO) {
                PhotoCompressor.compressUriToBase64(context, uri)
            }
            cleanupFile?.delete()
            isProcessing = false
            if (compressed != null) {
                onPhotoChange(compressed)
            } else {
                Toast.makeText(
                    context,
                    if (isBn) "ছবি প্রসেস করা যায়নি, আবার চেষ্টা করুন" else "Could not process selected photo",
                    Toast.LENGTH_SHORT
                ).show()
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
            processSelectedUri(uri, cleanupFile = file)
        } else {
            file?.delete()
        }
    }

    fun startCameraCapture() {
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
                "ছবি তুলতে ক্যামেরা অনুমতি প্রয়োজন। অথবা গ্যালারি ব্যবহার করুন।"
            } else {
                "Camera permission is required to take a photo. You can still choose from Gallery."
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        processSelectedUri(uri)
    }

    fun requestCamera() {
        showChooser = false
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            startCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun requestGallery() {
        showChooser = false
        galleryLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val borderColor = when {
        photoUri.isNotBlank() -> appColors.successGreen
        phonePhotoStatus == CustomerPhonePhotoStatus.STAFF_BLOCKED_MISSING_BOTH -> MaterialTheme.colorScheme.error
        phonePhotoStatus == CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH -> appColors.warningAccent
        else -> appColors.cardBorder
    }

    val statusLabel = when {
        photoUri.isNotBlank() -> if (isBn) "ছবি যোগ হয়েছে" else "Photo added"
        phonePhotoStatus == CustomerPhonePhotoStatus.STAFF_BLOCKED_MISSING_BOTH ->
            if (isBn) "ছবি * (ফোন ছাড়া আবশ্যক)" else "Photo * (Required without phone)"
        phonePhotoStatus == CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH ->
            if (isBn) "ছবি যোগ করা ভালো (সতর্কতা)" else "Photo recommended (Warning only)"
        else -> if (isBn) "ছবি (ঐচ্ছিক)" else "Photo (Optional)"
    }

    val statusColor = when {
        photoUri.isNotBlank() -> appColors.successGreen
        phonePhotoStatus == CustomerPhonePhotoStatus.STAFF_BLOCKED_MISSING_BOTH -> MaterialTheme.colorScheme.error
        phonePhotoStatus == CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH -> appColors.warningAccent
        else -> appColors.textSecondary
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(appColors.elevatedSurface)
                .border(2.dp, borderColor, CircleShape)
                .clickable(enabled = !isProcessing) { showChooser = true }
                .testTag("${testTagPrefix}_avatar_button"),
            contentAlignment = Alignment.Center
        ) {
            when {
                isProcessing -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp
                    )
                }
                photoUri.isNotBlank() -> {
                    SafeBase64OrAsyncImage(
                        imageData = photoUri,
                        contentDescription = if (isBn) "গ্রাহকের ছবি" else "Customer Photo",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        maxDimensionPx = 256,
                        preferRgb565 = true,
                        fallbackContent = {
                            Icon(
                                imageVector = Icons.Default.AddAPhoto,
                                contentDescription = if (isBn) "ছবি যোগ করুন" else "Add Photo",
                                tint = appColors.textSecondary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    )
                }
                else -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.AddAPhoto,
                            contentDescription = if (isBn) "ছবি যোগ করুন" else "Add Photo",
                            tint = if (phonePhotoStatus == CustomerPhonePhotoStatus.OK) appColors.textSecondary else statusColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isBn) "ছবি" else "Photo",
                            fontSize = 10.sp,
                            color = if (phonePhotoStatus == CustomerPhonePhotoStatus.OK) appColors.textSecondary else statusColor,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = statusColor,
            textAlign = TextAlign.Center
        )

        if (photoUri.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { showChooser = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_change_button")
                ) {
                    Text(
                        text = if (isBn) "পরিবর্তন" else "Change",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(
                    onClick = { onPhotoChange("") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_remove_button")
                ) {
                    Text(
                        text = if (isBn) "মুছুন" else "Remove",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (permissionNotice != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = permissionNotice ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }

    if (showChooser) {
        PhotoSourceChooserDialog(
            title = if (isBn) "গ্রাহকের ছবি নির্বাচন করুন" else "Add Customer Photo",
            isBn = isBn,
            onCamera = { requestCamera() },
            onGallery = { requestGallery() },
            onDismiss = { showChooser = false }
        )
    }
}

/**
 * Optional "Proof of Previous Deal" photo attachment shown when a customer has Previous Due > 0.
 * Reuses the app's FileProvider + TakePicture + Photo Picker + BillPhotoHelper compression.
 */
@Composable
fun PreviousDueProofPhotoSection(
    proofPhotoUri: String,
    isBn: Boolean,
    onProofPhotoChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "previous_due_proof"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors

    var isProcessing by remember { mutableStateOf(false) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showViewer by remember { mutableStateOf(false) }

    fun processSelectedUri(uri: Uri?, cleanupFile: File? = null) {
        if (uri == null) {
            cleanupFile?.delete()
            return
        }
        scope.launch {
            isProcessing = true
            permissionNotice = null
            val compressed = withContext(Dispatchers.IO) {
                BillPhotoHelper.compressBillPhotoUri(context, uri)
            }
            cleanupFile?.delete()
            isProcessing = false
            if (compressed != null) {
                onProofPhotoChange(compressed)
            } else {
                Toast.makeText(
                    context,
                    if (isBn) "প্রমাণের ছবি প্রসেস করা যায়নি" else "Could not process proof photo",
                    Toast.LENGTH_SHORT
                ).show()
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
            processSelectedUri(uri, cleanupFile = file)
        } else {
            file?.delete()
        }
    }

    fun startCameraCapture() {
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
                "প্রমাণের ছবি তুলতে ক্যামেরা অনুমতি প্রয়োজন। অথবা গ্যালারি ব্যবহার করুন।"
            } else {
                "Camera permission is required to capture proof. You can still use Gallery."
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        processSelectedUri(uri)
    }

    fun launchCamera() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            startCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column {
                Text(
                    text = if (isBn) {
                        "পূর্বের লেনদেনের প্রমাণের ছবি (ঐচ্ছিক)"
                    } else {
                        "Proof of Previous Deal (Optional)"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = appColors.textPrimary
                )
                Text(
                    text = if (isBn) {
                        "পুরোনো খাতার পাতা, স্লিপ বা স্বাক্ষরিত কাগজের ছবি যোগ করুন"
                    } else {
                        "Old register page, slip, or signed paper"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = appColors.textSecondary
                )
            }

            if (isProcessing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = if (isBn) "ছবি প্রস্তুত হচ্ছে..." else "Preparing photo...",
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textSecondary
                    )
                }
            } else if (proofPhotoUri.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, appColors.cardBorder, RoundedCornerShape(10.dp))
                            .clickable { showViewer = true }
                            .testTag("${testTagPrefix}_thumbnail"),
                        contentAlignment = Alignment.Center
                    ) {
                        SafeBase64OrAsyncImage(
                            imageData = proofPhotoUri,
                            contentDescription = if (isBn) "প্রমাণের ছবি দেখুন" else "View proof photo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            maxDimensionPx = 256,
                            preferRgb565 = true,
                            fallbackContent = {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    tint = appColors.textSecondary
                                )
                            }
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isBn) "প্রমাণের ছবি সংযুক্ত" else "Proof attached",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = appColors.successGreen
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { launchCamera() },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("${testTagPrefix}_replace_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = if (isBn) "নতুন ছবি তুলুন" else "Retake Photo",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("${testTagPrefix}_replace_gallery_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = if (isBn) "গ্যালারি থেকে বদলান" else "Replace from Gallery",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onProofPhotoChange("") },
                                modifier = Modifier.testTag("${testTagPrefix}_remove_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = if (isBn) "প্রমাণের ছবি মুছুন" else "Remove proof photo",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { launchCamera() },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_camera_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "ক্যামেরা" else "Camera",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_gallery_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "গ্যালারি" else "Gallery",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (permissionNotice != null) {
                Text(
                    text = permissionNotice ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }

    if (showViewer && proofPhotoUri.isNotBlank()) {
        BillPhotoViewerDialog(
            photos = listOf(proofPhotoUri),
            initialIndex = 0,
            isBn = isBn,
            onDismiss = { showViewer = false }
        )
    }
}

/**
 * Compact amber warning banner shown when an Admin leaves both mobile number and photo blank.
 */
@Composable
fun AdminMissingPhonePhotoWarningBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_phone_photo_warning_banner"),
        shape = RoundedCornerShape(10.dp),
        color = appColors.warningAccent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = appColors.warningAccent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = appColors.textPrimary
            )
        }
    }
}

@Composable
private fun PhotoSourceChooserDialog(
    title: String,
    isBn: Boolean,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { onCamera() }
                        .testTag("photo_source_camera_option")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isBn) "ক্যামেরায় ছবি তুলুন" else "Take Photo (Camera)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { onGallery() }
                        .testTag("photo_source_gallery_option")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isBn) "গ্যালারি থেকে বেছে নিন" else "Choose from Gallery",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

/**
 * Compact tappable thumbnail badge / multi-photo strip shown on Khata ledger entries that carry a proofPhotoUri.
 * Handles both legacy single photo strings/data URIs and multi-photo JSON arrays.
 * Tapping opens the full-screen swipeable pinch-to-zoom [BillPhotoViewerDialog].
 */
@Composable
fun LedgerProofPhotoBadge(
    proofPhotoUri: String,
    isBn: Boolean,
    modifier: Modifier = Modifier,
    testTag: String = "ledger_proof_photo_badge"
) {
    val photos = remember(proofPhotoUri) {
        BillPhotoHelper.decodePhotosFromJson(proofPhotoUri)
    }
    if (photos.isEmpty()) return
    val appColors = MaterialTheme.appColors
    var viewerStartIndex by remember(proofPhotoUri) { mutableStateOf<Int?>(null) }

    if (photos.size == 1) {
        Surface(
            modifier = modifier
                .heightIn(min = 48.dp)
                .clickable { viewerStartIndex = 0 }
                .testTag(testTag),
            shape = RoundedCornerShape(10.dp),
            color = appColors.infoTint,
            border = BorderStroke(1.dp, appColors.cardBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, appColors.cardBorder, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    SafeBase64OrAsyncImage(
                        imageData = photos.first(),
                        contentDescription = if (isBn) "প্রমাণের ছবি" else "Proof Photo",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        maxDimensionPx = 128,
                        preferRgb565 = true,
                        fallbackContent = {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null,
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
                Text(
                    text = if (isBn) "প্রমাণ / রসিদের ছবি দেখুন" else "View Receipt / Proof Photo",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.infoAccent
                )
                Icon(
                    imageVector = Icons.Default.ZoomIn,
                    contentDescription = null,
                    tint = appColors.infoAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .testTag(testTag),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = null,
                    tint = appColors.infoAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (isBn) {
                        "রসিদ / প্রমাণের ছবি (${photos.size}) — বড় করে দেখতে ট্যাপ করুন:"
                    } else {
                        "Receipt / Proof Photos (${photos.size}) — tap to view:"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.infoAccent
                )
            }
            BillPhotoThumbnailStrip(
                photos = photos,
                isBn = isBn,
                thumbnailSize = 60.dp,
                onPhotoClick = { idx -> viewerStartIndex = idx }
            )
        }
    }

    viewerStartIndex?.let { startIdx ->
        BillPhotoViewerDialog(
            photos = photos,
            initialIndex = startIdx.coerceIn(0, photos.lastIndex),
            isBn = isBn,
            titlePrefix = if (isBn) "রসিদের ছবি" else "Receipt Photo",
            onDismiss = { viewerStartIndex = null }
        )
    }
}

/**
 * Focused dialog for viewing, adding, or removing receipt/proof photos on any existing
 * Customer Khata ledger entry without changing its financial amount or cash pocket.
 */
@Composable
fun EditLedgerEntryPhotosDialog(
    entry: LedgerEntry,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSavePhotos: (String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    var attachedPhotos by remember(entry.id, entry.proofPhotoUri) {
        mutableStateOf(BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = null,
                    tint = appColors.navyPrimary
                )
                Text(
                    text = if (isBn) "রসিদ / প্রমাণের ছবি" else "Receipt / Proof Photos",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (entry.note.isNotBlank()) {
                    Text(
                        text = entry.note,
                        fontSize = 12.sp,
                        color = appColors.textSecondary
                    )
                }
                BillPhotoAttachmentsSection(
                    photos = attachedPhotos,
                    onPhotosChange = { attachedPhotos = it },
                    isBn = isBn,
                    labelText = if (isBn) {
                        "ছবি যোগ, পরিবর্তন বা মুছুন (সর্বোচ্চ ৪টি):"
                    } else {
                        "View, add, or remove photos (up to 4):"
                    },
                    viewerTitlePrefix = if (isBn) "রসিদের ছবি" else "Receipt Photo",
                    modifier = Modifier.testTag("edit_ledger_entry_photos_section")
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSavePhotos(BillPhotoHelper.encodePhotosToJson(attachedPhotos))
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = appColors.successGreen,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_ledger_entry_photos_button")
            ) {
                Text(
                    text = if (isBn) "ছবি সংরক্ষণ করুন" else "Save Photos",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
