package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.CategoryDeleteResult
import com.example.util.CategoryPolicy
import com.example.util.CategoryRenameResult
import com.example.util.CategoryValidationResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageCategoriesDialog(
    categories: List<String>,
    products: List<Product>,
    isUpdating: Boolean,
    activeSelectedCategory: String? = null,
    allowTapToSelect: Boolean = false,
    onSelectCategory: ((String) -> Unit)? = null,
    onAddCategory: (String, (Result<String>) -> Unit) -> Unit,
    onRenameCategory: (oldName: String, newName: String, (Result<CategoryRenameResult>) -> Unit) -> Unit,
    onDeleteCategory: (targetName: String, replacementName: String?, (Result<CategoryDeleteResult>) -> Unit) -> Unit,
    onRestoreDefaults: ((Result<List<String>>) -> Unit) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()

    var newCategoryInput by remember { mutableStateOf("") }
    var addErrorText by remember { mutableStateOf<String?>(null) }

    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var renameErrorText by remember { mutableStateOf<String?>(null) }

    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var selectedReplacement by remember { mutableStateOf("") }

    val countsByCategory = remember(categories, products) {
        val counts = HashMap<String, Int>()
        for (prod in products) {
            val clean = CategoryPolicy.normalizeCategoryName(prod.category)
            if (clean.isEmpty()) continue
            val matchedKey = categories.firstOrNull { it.equals(clean, ignoreCase = true) } ?: clean
            val key = matchedKey.lowercase()
            counts[key] = (counts[key] ?: 0) + 1
        }
        counts
    }

    fun validationMessage(res: CategoryValidationResult): String? = when (res) {
        is CategoryValidationResult.Valid -> null
        is CategoryValidationResult.Empty ->
            if (isBn) "বিভাগের নাম লিখুন" else "Enter a category name"
        is CategoryValidationResult.TooLong ->
            if (isBn) "সর্বোচ্চ ${CategoryPolicy.MAX_CATEGORY_NAME_LENGTH} অক্ষর দিন"
            else "Max ${CategoryPolicy.MAX_CATEGORY_NAME_LENGTH} characters"
        is CategoryValidationResult.Reserved ->
            if (isBn) "'All Items' সংরক্ষিত নাম" else "'All Items' is reserved"
        is CategoryValidationResult.Duplicate ->
            if (isBn) "'${res.existingName}' ইতিমধ্যেই রয়েছে" else "'${res.existingName}' already exists"
    }

    fun submitAddCategory() {
        if (isUpdating) return
        val validation = CategoryPolicy.validateNewCategory(newCategoryInput, categories)
        if (validation !is CategoryValidationResult.Valid) {
            addErrorText = validationMessage(validation)
            return
        }
        addErrorText = null
        onAddCategory(validation.normalizedName) { result ->
            result.onSuccess { added ->
                newCategoryInput = ""
                addErrorText = null
                Toast.makeText(
                    context,
                    if (isBn) "বিভাগ '$added' যোগ করা হয়েছে" else "Added category '$added'",
                    Toast.LENGTH_SHORT
                ).show()
                if (allowTapToSelect && onSelectCategory != null) {
                    onSelectCategory(added)
                }
            }.onFailure { err ->
                addErrorText = err.message ?: if (isBn) "যোগ করা যায়নি" else "Failed to add category"
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isUpdating) onDismissRequest() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = if (isTablet) 28.dp else 14.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .heightIn(max = 700.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.appColors.background,
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Surface(
                        color = MaterialTheme.appColors.cardSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.appColors.bottomBarSelectedPill,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.Category,
                                            contentDescription = null,
                                            tint = MaterialTheme.appColors.navyPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = if (isBn) "পণ্য বিভাগ পরিচালনা করুন" else "Manage Categories",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val countLabel = if (isBn) {
                                        "${categories.size}টি বিভাগ • সব ডিভাইসে সিঙ্ক হয়"
                                    } else {
                                        "${categories.size} categories • Synced across devices"
                                    }
                                    Text(
                                        text = countLabel,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            IconButton(
                                onClick = { if (!isUpdating) onDismissRequest() },
                                enabled = !isUpdating,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("category_manager_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                    tint = MaterialTheme.appColors.textSecondary
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.appColors.cardBorder)

                    // Add new category bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = newCategoryInput,
                                onValueChange = {
                                    newCategoryInput = it
                                    addErrorText = null
                                },
                                singleLine = true,
                                enabled = !isUpdating,
                                label = {
                                    Text(
                                        if (isBn) "নতুন বিভাগ যোগ করুন" else "New category name",
                                        fontSize = 13.sp
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (isBn) "যেমন: Frozen Foods" else "e.g. Frozen Foods",
                                        fontSize = 13.sp
                                    )
                                },
                                isError = addErrorText != null,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submitAddCategory() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.appColors.cardSurface,
                                    unfocusedContainerColor = MaterialTheme.appColors.cardSurface
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("category_add_input")
                            )

                            Button(
                                onClick = { submitAddCategory() },
                                enabled = !isUpdating && newCategoryInput.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.appColors.primaryButtonBg,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .testTag("category_add_button")
                            ) {
                                if (isUpdating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "যোগ" else "Add",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }

                        if (!addErrorText.isNullOrBlank()) {
                            Text(
                                text = addErrorText!!,
                                color = MaterialTheme.appColors.dangerAccent,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }

                        if (allowTapToSelect && onSelectCategory != null) {
                            Text(
                                text = if (isBn) {
                                    "পছন্দ করতে যেকোনো বিভাগে ট্যাপ করুন, অথবা পাশে এডিট/মুছুন।"
                                } else {
                                    "Tap a category row to select it, or rename/delete on the right."
                                },
                                fontSize = 11.5.sp,
                                color = MaterialTheme.appColors.textSecondary
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.appColors.cardBorder.copy(alpha = 0.65f))

                    // Category rows
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 180.dp, max = 380.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories, key = { it.lowercase() }) { cat ->
                            val productCount = countsByCategory[cat.lowercase()] ?: 0
                            val isActive = !activeSelectedCategory.isNullOrBlank() &&
                                activeSelectedCategory.equals(cat, ignoreCase = true)
                            val canDelete = categories.size > 1

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isActive) {
                                    MaterialTheme.appColors.lightGreenTint
                                } else {
                                    MaterialTheme.appColors.cardSurface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isActive) {
                                        MaterialTheme.appColors.successGreen.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.appColors.cardBorder
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .then(
                                        if (allowTapToSelect && onSelectCategory != null) {
                                            Modifier.clickable(enabled = !isUpdating) {
                                                onSelectCategory(cat)
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .testTag("category_row_$cat")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (isActive) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.appColors.successGreen,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Text(
                                                text = cat,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val countBadgeText = if (isBn) {
                                            if (productCount == 0) "০টি পণ্য" else "${productCount}টি পণ্য"
                                        } else {
                                            if (productCount == 1) "1 item" else "$productCount items"
                                        }
                                        Text(
                                            text = countBadgeText,
                                            fontSize = 11.5.sp,
                                            color = if (productCount > 0) {
                                                MaterialTheme.appColors.navyPrimary
                                            } else {
                                                MaterialTheme.appColors.textMuted
                                            },
                                            fontWeight = if (productCount > 0) FontWeight.Medium else FontWeight.Normal
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            renameTarget = cat
                                            renameInput = cat
                                            renameErrorText = null
                                        },
                                        enabled = !isUpdating,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("category_rename_button_$cat")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = if (isBn) "$cat সম্পাদনা করুন" else "Rename $cat",
                                            tint = MaterialTheme.appColors.navyPrimary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val options = CategoryPolicy.buildReplacementOptions(categories, cat)
                                            selectedReplacement = options.firstOrNull { it.equals("Other", ignoreCase = true) }
                                                ?: options.firstOrNull()
                                                ?: "Other"
                                            deleteTarget = cat
                                        },
                                        enabled = !isUpdating && canDelete,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("category_delete_button_$cat")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = if (isBn) "$cat মুছে ফেলুন" else "Delete $cat",
                                            tint = if (canDelete) {
                                                MaterialTheme.appColors.dangerAccent
                                            } else {
                                                MaterialTheme.appColors.textMuted.copy(alpha = 0.45f)
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.appColors.cardBorder)

                    // Footer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = {
                                onRestoreDefaults { res ->
                                    res.onSuccess {
                                        Toast.makeText(
                                            context,
                                            if (isBn) "ডিফল্ট বিভাগ ফিরিয়ে আনা হয়েছে" else "Default categories restored",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.message ?: "Failed to restore defaults",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            enabled = !isUpdating,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("category_restore_defaults_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "ডিফল্ট ফিরান" else "Restore Defaults",
                                fontSize = 12.5.sp
                            )
                        }

                        Button(
                            onClick = onDismissRequest,
                            enabled = !isUpdating,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.appColors.primaryButtonBg,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("category_manager_done_button")
                        ) {
                            Text(
                                text = if (isBn) "সম্পন্ন" else "Done",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }

    // Rename Sub-Dialog
    val currentRenameTarget = renameTarget
    if (currentRenameTarget != null) {
        val affectedCount = countsByCategory[currentRenameTarget.lowercase()] ?: 0
        AlertDialog(
            onDismissRequest = { if (!isUpdating) renameTarget = null },
            title = {
                Text(
                    text = if (isBn) "বিভাগের নাম পরিবর্তন করুন" else "Rename Category",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (affectedCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.appColors.infoTint
                        ) {
                            Text(
                                text = if (isBn) {
                                    "এই বিভাগে থাকা ${affectedCount}টি পণ্য ও অনলাইন স্টোর স্বয়ংক্রিয়ভাবে আপডেট হবে।"
                                } else {
                                    "$affectedCount existing products and the online catalog will automatically update."
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.appColors.infoAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = {
                            renameInput = it
                            renameErrorText = null
                        },
                        singleLine = true,
                        enabled = !isUpdating,
                        label = { Text(if (isBn) "নতুন নাম" else "New name") },
                        isError = renameErrorText != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("category_rename_input")
                    )

                    if (!renameErrorText.isNullOrBlank()) {
                        Text(
                            text = renameErrorText!!,
                            color = MaterialTheme.appColors.dangerAccent,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val validation = CategoryPolicy.validateRenameCategory(
                            oldName = currentRenameTarget,
                            rawNewName = renameInput,
                            existingCategories = categories
                        )
                        if (validation !is CategoryValidationResult.Valid) {
                            renameErrorText = validationMessage(validation)
                            return@Button
                        }
                        onRenameCategory(currentRenameTarget, validation.normalizedName) { res ->
                            res.onSuccess { outcome ->
                                renameTarget = null
                                Toast.makeText(
                                    context,
                                    if (isBn) {
                                        "'${outcome.oldName}' → '${outcome.newName}' আপডেট হয়েছে (${outcome.updatedProductsCount}টি পণ্য)"
                                    } else {
                                        "Renamed '${outcome.oldName}' to '${outcome.newName}' (${outcome.updatedProductsCount} products updated)"
                                    },
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                renameErrorText = err.message ?: if (isBn) "নাম পরিবর্তন ব্যর্থ" else "Rename failed"
                            }
                        }
                    },
                    enabled = !isUpdating,
                    modifier = Modifier.testTag("category_rename_confirm_button")
                ) {
                    Text(if (isBn) "সংরক্ষণ করুন" else "Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { renameTarget = null },
                    enabled = !isUpdating
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Delete Sub-Dialog
    val currentDeleteTarget = deleteTarget
    if (currentDeleteTarget != null) {
        val affectedCount = countsByCategory[currentDeleteTarget.lowercase()] ?: 0
        val replacementOptions = remember(categories, currentDeleteTarget) {
            CategoryPolicy.buildReplacementOptions(categories, currentDeleteTarget)
        }
        AlertDialog(
            onDismissRequest = { if (!isUpdating) deleteTarget = null },
            title = {
                Text(
                    text = if (isBn) "'$currentDeleteTarget' মুছে ফেলবেন?" else "Delete '$currentDeleteTarget'?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (affectedCount == 0) {
                        Text(
                            text = if (isBn) {
                                "এই বিভাগে কোনো পণ্য নেই। মুছে ফেললে এটি তালিকা ও ড্রপডাউন থেকে সরে যাবে।"
                            } else {
                                "No products use this category. Deleting it removes it permanently across your devices."
                            },
                            fontSize = 13.sp,
                            color = MaterialTheme.appColors.textSecondary
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.appColors.lightRedTint
                        ) {
                            Text(
                                text = if (isBn) {
                                    "${affectedCount}টি পণ্যে এই বিভাগ ব্যবহার হচ্ছে। কোন নতুন বিভাগে সরানো হবে বেছে নিন:"
                                } else {
                                    "$affectedCount products currently use '$currentDeleteTarget'. Choose a replacement category:"
                                },
                                fontSize = 12.5.sp,
                                color = MaterialTheme.appColors.dangerAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            replacementOptions.forEach { option ->
                                val isChosen = selectedReplacement.equals(option, ignoreCase = true)
                                FilterChip(
                                    selected = isChosen,
                                    onClick = { selectedReplacement = option },
                                    label = { Text(option, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosenReplacement = if (affectedCount > 0) selectedReplacement else null
                        onDeleteCategory(currentDeleteTarget, chosenReplacement) { res ->
                            res.onSuccess { outcome ->
                                deleteTarget = null
                                Toast.makeText(
                                    context,
                                    if (isBn) {
                                        if (outcome.reassignedProductsCount > 0) {
                                            "'${outcome.deletedName}' মুছে ফেলা হয়েছে • ${outcome.reassignedProductsCount}টি পণ্য '${outcome.replacementName}'-এ সরানো হয়েছে"
                                        } else {
                                            "'${outcome.deletedName}' মুছে ফেলা হয়েছে"
                                        }
                                    } else {
                                        if (outcome.reassignedProductsCount > 0) {
                                            "Deleted '${outcome.deletedName}' • moved ${outcome.reassignedProductsCount} items to '${outcome.replacementName}'"
                                        } else {
                                            "Deleted '${outcome.deletedName}'"
                                        }
                                    },
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: "Failed to delete category",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    enabled = !isUpdating && (affectedCount == 0 || selectedReplacement.isNotBlank()),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.appColors.dangerAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("category_delete_confirm_button")
                ) {
                    Text(if (isBn) "মুছুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteTarget = null },
                    enabled = !isUpdating
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}
