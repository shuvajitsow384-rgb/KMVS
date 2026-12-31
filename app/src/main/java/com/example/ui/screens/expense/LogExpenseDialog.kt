package com.example.ui.screens.expense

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.data.model.Expense
import com.example.ui.components.BillPhotoViewerDialog
import com.example.ui.components.SafeBase64OrAsyncImage
import com.example.ui.screens.ExpenseCategory
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_DIALOG_MAX_WIDTH
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillPhotoHelper
import com.example.util.ExpenseDateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun LogExpenseDialog(
    isBn: Boolean,
    initialExpense: Expense? = null,
    initialCategory: ExpenseCategory = ExpenseCategory.FOOD_TEA,
    initialPresetNote: String = "",
    onDismiss: () -> Unit,
    onSave: (Expense) -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isEditMode = initialExpense != null

    val startingCategory = remember(initialExpense, initialCategory) {
        if (initialExpense != null) {
            if (ExpenseDateUtils.isPersonalUseExpense(initialExpense)) {
                ExpenseCategory.PERSONAL_USE
            } else {
                ExpenseCategory.fromKey(initialExpense.category)
            }
        } else {
            initialCategory
        }
    }

    var selectedCategory by remember { mutableStateOf(startingCategory) }
    var amountText by remember {
        mutableStateOf(
            if (initialExpense != null && initialExpense.amount > 0.0) {
                if (initialExpense.amount % 1.0 == 0.0) {
                    initialExpense.amount.toLong().toString()
                } else {
                    String.format(Locale.US, "%.2f", initialExpense.amount)
                }
            } else ""
        )
    }
    var noteText by remember {
        mutableStateOf(initialExpense?.note ?: initialPresetNote)
    }
    var paymentMode by remember {
        mutableStateOf(
            initialExpense?.paymentMode?.trim()?.uppercase(Locale.ROOT)?.ifBlank { "CASH" } ?: "CASH"
        )
    }
    var isRecurring by remember { mutableStateOf(initialExpense?.isRecurring ?: false) }
    var billPhotoUri by remember { mutableStateOf(initialExpense?.billPhotoUri ?: "") }
    var cameraPermissionError by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val currentDateStr = remember(initialExpense) {
        initialExpense?.date?.takeIf { it.isNotBlank() }
            ?: SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
    }

    val scope = rememberCoroutineScope()
    var isProcessingPhoto by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showDraftPhotoViewer by remember { mutableStateOf(false) }

    fun processSelectedUri(uri: Uri?, cleanupFile: File? = null) {
        if (uri == null) {
            cleanupFile?.delete()
            return
        }
        scope.launch {
            isProcessingPhoto = true
            cameraPermissionError = null
            val compressed = withContext(Dispatchers.IO) {
                BillPhotoHelper.compressBillPhotoUri(context, uri)
            }
            cleanupFile?.delete()
            isProcessingPhoto = false
            if (compressed != null) {
                billPhotoUri = compressed
            } else {
                Toast.makeText(
                    context,
                    if (isBn) "রসিদের ছবি প্রসেস করা যায়নি" else "Could not process receipt photo",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Photo launchers (PickVisualMedia zero-permission + Full-res TakePicture + Runtime CAMERA permission)
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        processSelectedUri(uri)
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
            cameraPermissionError = if (isBn) {
                "ক্যামেরা চালু করা যায়নি: ${e.message ?: "ত্রুটি"}"
            } else {
                "Unable to open camera: ${e.message ?: "device error"}"
            }
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPermissionError = null
            startCameraCapture()
        } else {
            cameraPermissionError = if (isBn) {
                "ক্যামেরা অনুমতি প্রয়োজন অথবা গ্যালারি ব্যবহার করুন।"
            } else {
                "Camera permission denied. Enable access or use Gallery."
            }
        }
    }

    val launchCamera = {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            cameraPermissionError = null
            startCameraCapture()
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = if (tabletWidth) TABLET_DIALOG_MAX_WIDTH else 520.dp)
                    .imePadding(),
                shape = RoundedCornerShape(26.dp),
                color = appColors.cardSurface,
                tonalElevation = 8.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp)
            ) {
                Text(
                    text = if (isEditMode) {
                        if (isBn) "খরচ পরিবর্তন করুন" else "Edit Expense"
                    } else {
                        if (isBn) "নতুন খরচ লিপিবদ্ধ করুন" else "Log New Expense"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Category section
                    Text(
                        text = if (isBn) "খরচের খাত:" else "Category:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExpenseCategory.entries.filter { it != ExpenseCategory.STOCK_LOSS }.forEach { cat ->
                            val selected = selectedCategory == cat
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedCategory = cat
                                        errorMessage = null
                                    }
                                    .testTag("expense_dialog_cat_${cat.key}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) appColors.lightGoldTint else appColors.elevatedSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) appColors.accentGold else appColors.cardBorder
                                )
                            ) {
                                Text(
                                    text = "${if (isBn) cat.bnLabel else cat.enLabel} ${cat.emoji}",
                                    fontSize = adaptiveBodySize(13.sp),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) appColors.textPrimary else appColors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }

                    // Quick Presets section
                    Text(
                        text = if (isBn) "দ্রুত প্রিসেট (ট্যাপ করে নোট লিখুন):" else "Quick Presets (Tap to fill note):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val presets = if (isBn) selectedCategory.bnPresets else selectedCategory.enPresets
                        presets.forEach { preset ->
                            val isChosen = noteText.trim().equals(preset, ignoreCase = true)
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { noteText = preset },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isChosen) appColors.accentMaroon.copy(alpha = 0.16f) else appColors.elevatedSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isChosen) appColors.accentMaroon else appColors.cardBorder
                                )
                            ) {
                                Text(
                                    text = preset,
                                    fontSize = adaptiveBodySize(12.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = if (isChosen) appColors.accentMaroon else appColors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }

                    // Amount Field
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = {
                            if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                amountText = it
                                errorMessage = null
                            }
                        },
                        label = { Text(if (isBn) "পরিমাণ (₹)" else "Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("expense_amount_input"),
                        singleLine = true
                    )

                    // Note Field
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = {
                            Text(
                                if (isBn) "নোট / খাবার বা বিবরণ" else "Note / Food Item / Description"
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("expense_note_input"),
                        singleLine = true
                    )

                    // Payment Method (Cash / UPI / Bank)
                    Text(
                        text = if (isBn) "পেমেন্ট মাধ্যম (Payment Method):" else "Payment Method:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val modes = listOf(
                            Triple("CASH", if (isBn) "নগদ (Cash)" else "Cash", appColors.successGreen to appColors.lightGreenTint),
                            Triple("UPI", "UPI", appColors.infoAccent to appColors.infoTint),
                            Triple("BANK", if (isBn) "ব্যাংক (Bank)" else "Bank", appColors.navyPrimary to appColors.navyPrimary.copy(alpha = 0.12f))
                        )
                        modes.forEach { (modeKey, modeLabel, colorsPair) ->
                            val isModeSelected = when (modeKey) {
                                "BANK" -> paymentMode.equals("BANK", ignoreCase = true) || paymentMode.equals("BANK TRANSFER", ignoreCase = true)
                                else -> paymentMode.equals(modeKey, ignoreCase = true)
                            }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        paymentMode = modeKey
                                        errorMessage = null
                                    }
                                    .testTag("expense_payment_mode_${modeKey.lowercase(Locale.ROOT)}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (isModeSelected) colorsPair.second else appColors.elevatedSurface,
                                border = BorderStroke(
                                    width = if (isModeSelected) 1.5.dp else 1.dp,
                                    color = if (isModeSelected) colorsPair.first else appColors.cardBorder
                                )
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = modeLabel,
                                        fontSize = adaptiveBodySize(13.sp),
                                        fontWeight = if (isModeSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isModeSelected) colorsPair.first else appColors.textSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Receipt / Food Bill Photo (Camera / Gallery)
                    Text(
                        text = if (isBn) "বিল / রসিদের ছবি (ক্যামেরা / গ্যালারি):" else "Receipt / Food Bill Photo (Camera / Gallery):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = launchCamera,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("expense_photo_camera_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary),
                            contentPadding = PaddingValues(vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "ক্যামেরা" else "Camera", fontWeight = FontWeight.Medium)
                        }

                        OutlinedButton(
                            onClick = {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("expense_photo_gallery_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary),
                            contentPadding = PaddingValues(vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "গ্যালারি" else "Gallery", fontWeight = FontWeight.Medium)
                        }
                    }

                    if (cameraPermissionError != null) {
                        Text(
                            text = cameraPermissionError!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp
                        )
                    }

                    if (isProcessingPhoto) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = if (isBn) "রসিদের ছবি প্রস্তুত হচ্ছে..." else "Preparing full-page receipt photo...",
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }

                    if (billPhotoUri.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clickable { showDraftPhotoViewer = true }
                                        .testTag("expense_draft_photo_preview"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ExpensePhotoThumbnail(
                                        photoData = billPhotoUri,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Text(
                                        text = if (isBn) "বিলের ছবি যুক্ত হয়েছে • দেখতে ট্যাপ করুন" else "Bill photo attached • tap to view",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = appColors.navyPrimary
                                    )
                                }
                                IconButton(
                                    onClick = { billPhotoUri = "" },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = if (isBn) "ছবি মুছুন" else "Remove photo",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }

                    // Monthly Recurring Checkbox
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { isRecurring = !isRecurring }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isRecurring,
                            onCheckedChange = { isRecurring = it },
                            colors = CheckboxDefaults.colors(checkedColor = appColors.accentMaroon)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "মাসিক নিয়মিত খরচ" else "Monthly Recurring Expense",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Footer Buttons matching screenshot
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = if (isBn) "বাতিল" else "Cancel",
                            color = appColors.navyPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = {
                            val amount = amountText.toDoubleOrNull()
                            if (amount == null || amount <= 0.0) {
                                errorMessage = if (isBn) {
                                    "অনুগ্রহ করে সঠিক পরিমাণ লিখুন"
                                } else {
                                    "Please enter a valid amount"
                                }
                                return@Button
                            }

                            val formattedNote = if (selectedCategory == ExpenseCategory.PERSONAL_USE) {
                                val raw = noteText.trim()
                                when {
                                    raw.isEmpty() -> "Personal use: Item"
                                    raw.startsWith("Personal use", ignoreCase = true) -> raw
                                    else -> "Personal use: $raw"
                                }
                            } else {
                                noteText.trim()
                            }

                            val saved = (initialExpense ?: Expense()).copy(
                                id = initialExpense?.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                                date = currentDateStr,
                                category = selectedCategory.key,
                                amount = amount,
                                note = formattedNote,
                                isRecurring = isRecurring,
                                billPhotoUri = billPhotoUri,
                                paymentMode = paymentMode.ifBlank { "CASH" },
                                needsSync = true
                            )
                            onSave(saved)
                        },
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = appColors.accentMaroon),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("save_expense_confirm_button")
                    ) {
                        Text(
                            text = if (isBn) "সংরক্ষণ" else "Save",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        }
    }

    if (showDraftPhotoViewer && billPhotoUri.isNotBlank()) {
        BillPhotoViewerDialog(
            photos = listOf(billPhotoUri),
            initialIndex = 0,
            isBn = isBn,
            titlePrefix = if (isBn) "রসিদের ছবি" else "Receipt Photo",
            onDismiss = { showDraftPhotoViewer = false },
            onDeletePhoto = {
                billPhotoUri = ""
                showDraftPhotoViewer = false
            }
        )
    }
}

@Composable
fun ExpensePhotoThumbnail(
    photoData: String,
    modifier: Modifier = Modifier
) {
    SafeBase64OrAsyncImage(
        imageData = photoData,
        contentDescription = "Receipt Photo",
        contentScale = ContentScale.Crop,
        maxDimensionPx = 256,
        preferRgb565 = true,
        modifier = modifier
    )
}

@Composable
fun ReceiptPhotoViewerDialog(
    expense: Expense,
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    val photos = remember(expense.billPhotoUri) {
        BillPhotoHelper.decodePhotosFromJson(expense.billPhotoUri)
    }
    if (photos.isEmpty()) return

    val subtitle = if (expense.note.isNotBlank()) {
        "${expense.note} • ₹${ExpenseDateUtils.formatMoney(expense.amount)}"
    } else {
        "₹${ExpenseDateUtils.formatMoney(expense.amount)}"
    }

    BillPhotoViewerDialog(
        photos = photos,
        initialIndex = 0,
        isBn = isBn,
        onDismiss = onDismiss,
        titlePrefix = if (isBn) "রসিদের ছবি" else "Receipt Photo",
        subtitleText = subtitle
    )
}
