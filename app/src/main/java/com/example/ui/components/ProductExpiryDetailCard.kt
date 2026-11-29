package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.appColors
import com.example.util.ExpiryDetailHelper
import com.example.util.ExpiryUrgency
import com.example.util.ProductFormValidator
import com.example.util.ShelfLifeUnit
import java.util.Calendar

data class ExpiryDetailTestTags(
    val expiryField: String = "product_expiry_input",
    val calendarButton: String = "product_expiry_calendar_button",
    val clearIcon: String = "product_expiry_clear_icon",
    val clearChip: String = "expiry_clear_button",
    val presetPrefix: String = "expiry_preset_",
    val batchField: String = "expiry_batch_number_input",
    val warningBanner: String = "expiry_warning_banner"
)

private enum class ExpiryEntryTab {
    QUICK,
    MONTH_YEAR,
    MFG_SHELF
}

private data class ExpiryQuickPreset(val label: String, val months: Int)

private val QUICK_PRESETS = listOf(
    ExpiryQuickPreset("+1M", 1),
    ExpiryQuickPreset("+3M", 3),
    ExpiryQuickPreset("+6M", 6),
    ExpiryQuickPreset("+1Y", 12),
    ExpiryQuickPreset("+2Y", 24)
)

private val SHELF_LIFE_MONTH_CHIPS = listOf(3, 6, 9, 12, 18, 24)

/**
 * Shared, bilingual (EN / বাংলা) upgraded Expiry & Batch Detail component used across
 * Supplier Purchase Bill, Add/Edit Product, and Stock-In dialogs.
 *
 * Features:
 * - Tap-anywhere Material 3 Calendar picker storing canonical YYYY-MM-DD
 * - Quick offset presets (+1M..+2Y) + Clear
 * - Quick MM/YYYY Month & Year selector resolving to end-of-month
 * - MFG Date + Shelf-Life auto-calculator
 * - Live countdown badge & prominent Expired / Expiring Soon warning banner
 * - Optional Batch Number field for batch tracking
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProductExpiryDetailCard(
    expiryDate: String,
    onExpiryChange: (String) -> Unit,
    isBn: Boolean,
    modifier: Modifier = Modifier,
    batchNumber: String = "",
    onBatchNumberChange: ((String) -> Unit)? = null,
    showBatchField: Boolean = false,
    mfgDate: String = "",
    onMfgDateChange: ((String) -> Unit)? = null,
    errorText: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    externalDatePickerTrigger: (() -> Unit)? = null,
    testTags: ExpiryDetailTestTags = ExpiryDetailTestTags()
) {
    var activeTab by remember { mutableStateOf(ExpiryEntryTab.QUICK) }
    var showExpiryPicker by remember { mutableStateOf(false) }
    var showMfgPicker by remember { mutableStateOf(false) }

    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val initialMonthYear = remember(expiryDate) { ExpiryDetailHelper.extractMonthYear(expiryDate) }
    var pickerYear by remember(expiryDate) {
        mutableIntStateOf(initialMonthYear?.second ?: currentYear)
    }
    var selectedMonth by remember(expiryDate) {
        mutableIntStateOf(initialMonthYear?.first ?: 0)
    }

    var localMfgDate by remember(mfgDate) {
        mutableStateOf(mfgDate.ifBlank { ExpiryDetailHelper.todayIso() })
    }
    var customShelfMonths by remember { mutableStateOf("") }
    var selectedShelfMonths by remember { mutableStateOf<Int?>(null) }

    val statusSummary = remember(expiryDate, isBn) {
        ExpiryDetailHelper.buildStatusSummary(expiryDate, isBn)
    }
    val hasInvalidFormat = expiryDate.isNotBlank() && statusSummary == null
    val resolvedError = errorText ?: if (hasInvalidFormat) {
        if (isBn) "সঠিক তারিখ দিন (YYYY-MM-DD)" else "Select a valid date (YYYY-MM-DD)"
    } else null

    val openExpiryCalendar: () -> Unit = {
        if (externalDatePickerTrigger != null) {
            externalDatePickerTrigger()
        } else {
            showExpiryPicker = true
        }
    }

    if (showExpiryPicker) {
        val initialMillis = remember(expiryDate) {
            ProductFormValidator.expiryStringToUtcPickerMillis(expiryDate) ?: System.currentTimeMillis()
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showExpiryPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            onExpiryChange(ProductFormValidator.utcPickerMillisToIsoDate(millis))
                        }
                        showExpiryPicker = false
                    }
                ) {
                    Text(if (isBn) "নির্বাচন" else "Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExpiryPicker = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showMfgPicker) {
        val initialMillis = remember(localMfgDate) {
            ProductFormValidator.expiryStringToUtcPickerMillis(localMfgDate) ?: System.currentTimeMillis()
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showMfgPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            val iso = ProductFormValidator.utcPickerMillisToIsoDate(millis)
                            localMfgDate = iso
                            onMfgDateChange?.invoke(iso)
                            selectedShelfMonths?.let { months ->
                                ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife(
                                    iso, months, ShelfLifeUnit.MONTHS
                                )?.let { onExpiryChange(it) }
                            }
                        }
                        showMfgPicker = false
                    }
                ) {
                    Text(if (isBn) "নির্বাচন" else "Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMfgPicker = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = state)
        }
    }

    val appColors = MaterialTheme.appColors
    val onAccentColor = if (accentColor.luminance() > 0.45f) Color(0xFF0F172A) else Color.White

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(
            width = 1.dp,
            color = when (statusSummary?.urgency) {
                ExpiryUrgency.EXPIRED -> appColors.dangerAccent.copy(alpha = 0.5f)
                ExpiryUrgency.EXPIRING_SOON -> appColors.warningAccent.copy(alpha = 0.5f)
                else -> appColors.cardBorder
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Section Title + Live Countdown Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (showBatchField) {
                            if (isBn) "মেয়াদ ও ব্যাচ বিবরণ (ঐচ্ছিক)" else "Expiry & Batch Details (Optional)"
                        } else {
                            if (isBn) "মেয়াদ উত্তীর্ণের বিবরণ (ঐচ্ছিক)" else "Expiry Details (Optional)"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (statusSummary != null) {
                    val (pillBg, pillFg, pillIcon) = when (statusSummary.urgency) {
                        ExpiryUrgency.EXPIRED -> Triple(appColors.lightRedTint, appColors.dangerAccent, Icons.Default.WarningAmber)
                        ExpiryUrgency.EXPIRING_SOON -> Triple(appColors.lightGoldTint, appColors.warningAccent, Icons.Default.Schedule)
                        else -> Triple(appColors.lightGreenTint, appColors.successGreen, Icons.Default.CheckCircle)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillBg,
                        border = BorderStroke(1.dp, pillFg.copy(alpha = 0.25f)),
                        modifier = Modifier.testTag("expiry_countdown_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = pillIcon,
                                contentDescription = null,
                                tint = pillFg,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = statusSummary.countdownLabel,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = pillFg,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Tap-Anywhere Expiry Date Picker Field
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = openExpiryCalendar)
            ) {
                OutlinedTextField(
                    value = if (statusSummary != null) {
                        "${statusSummary.formattedDisplayDate}  (${statusSummary.normalizedIso})"
                    } else {
                        expiryDate
                    },
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    singleLine = true,
                    label = {
                        Text(
                            text = if (isBn) "মেয়াদোত্তীর্ণের তারিখ" else "Expiry Date",
                            fontSize = 12.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = if (isBn) "ক্যালেন্ডার থেকে নির্বাচন করতে ট্যাপ করুন" else "Tap anywhere to pick date (YYYY-MM-DD)",
                            fontSize = 12.sp
                        )
                    },
                    isError = resolvedError != null,
                    leadingIcon = {
                        IconButton(
                            onClick = openExpiryCalendar,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag(testTags.calendarButton)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = if (isBn) "ক্যালেন্ডার খুলুন" else "Pick expiry date",
                                tint = accentColor
                            )
                        }
                    },
                    trailingIcon = {
                        if (expiryDate.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    onExpiryChange("")
                                    selectedMonth = 0
                                    selectedShelfMonths = null
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag(testTags.clearIcon)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "তারিখ মুছুন" else "Clear expiry date",
                                    tint = appColors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        disabledTextColor = appColors.textPrimary,
                        disabledBorderColor = when {
                            resolvedError != null -> MaterialTheme.colorScheme.error
                            statusSummary?.urgency == ExpiryUrgency.EXPIRED -> appColors.dangerAccent
                            statusSummary?.urgency == ExpiryUrgency.EXPIRING_SOON -> appColors.warningAccent
                            else -> appColors.cardBorder
                        },
                        disabledLabelColor = appColors.textSecondary,
                        disabledPlaceholderColor = appColors.textMuted,
                        disabledContainerColor = appColors.cardSurface,
                        disabledLeadingIconColor = accentColor,
                        disabledTrailingIconColor = appColors.textSecondary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(testTags.expiryField)
                )
            }

            if (resolvedError != null) {
                Text(
                    text = resolvedError,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
            }

            // Prominent Expired / Expiring Soon Warning Banner
            AnimatedVisibility(visible = statusSummary?.warningMessage != null) {
                statusSummary?.warningMessage?.let { warning ->
                    val isExpired = statusSummary.urgency == ExpiryUrgency.EXPIRED
                    val bg = if (isExpired) appColors.lightRedTint else appColors.lightGoldTint
                    val border = if (isExpired) appColors.dangerAccent.copy(alpha = 0.45f) else appColors.warningAccent.copy(alpha = 0.45f)
                    val fg = if (isExpired) appColors.dangerAccent else appColors.warningAccent
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(testTags.warningBanner),
                        shape = RoundedCornerShape(10.dp),
                        color = bg,
                        border = BorderStroke(1.dp, border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = warning,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = fg
                            )
                        }
                    }
                }
            }

            // Mode Selector Row: Quick | MM/YYYY | MFG + Shelf
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExpiryModeTabPill(
                    label = if (isBn) "দ্রুত" else "Quick",
                    selected = activeTab == ExpiryEntryTab.QUICK,
                    accentColor = accentColor,
                    onClick = { activeTab = ExpiryEntryTab.QUICK },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("expiry_mode_quick")
                )
                ExpiryModeTabPill(
                    label = if (isBn) "মাস / বছর" else "MM / YYYY",
                    selected = activeTab == ExpiryEntryTab.MONTH_YEAR,
                    accentColor = accentColor,
                    onClick = { activeTab = ExpiryEntryTab.MONTH_YEAR },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("expiry_mode_month_year")
                )
                ExpiryModeTabPill(
                    label = if (isBn) "MFG + মেয়াদ" else "MFG + Shelf",
                    selected = activeTab == ExpiryEntryTab.MFG_SHELF,
                    accentColor = accentColor,
                    onClick = { activeTab = ExpiryEntryTab.MFG_SHELF },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("expiry_mode_mfg_shelf")
                )
            }

            // Active Tab Content
            when (activeTab) {
                ExpiryEntryTab.QUICK -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QUICK_PRESETS.forEach { preset ->
                            val targetIso = remember(preset.months) {
                                ProductFormValidator.addMonthsIso(preset.months)
                            }
                            val isSelected = statusSummary?.normalizedIso == targetIso || expiryDate.trim() == targetIso
                            ExpiryChipButton(
                                text = preset.label,
                                selected = isSelected,
                                accentColor = accentColor,
                                onClick = { onExpiryChange(targetIso) },
                                modifier = Modifier.testTag("${testTags.presetPrefix}${preset.label}")
                            )
                        }
                        val canClear = expiryDate.isNotBlank()
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (canClear) appColors.lightRedTint else appColors.subtleSurface,
                            border = BorderStroke(
                                1.dp,
                                if (canClear) appColors.dangerAccent.copy(alpha = 0.45f) else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable(enabled = canClear) {
                                    onExpiryChange("")
                                    selectedMonth = 0
                                    selectedShelfMonths = null
                                }
                                .testTag(testTags.clearChip)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = null,
                                    tint = if (canClear) appColors.dangerAccent else appColors.textMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isBn) "মুছুন" else "Clear",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (canClear) appColors.dangerAccent else appColors.textMuted
                                )
                            }
                        }
                    }
                }

                ExpiryEntryTab.MONTH_YEAR -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Year Stepper Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "বছর নির্বাচন করুন:" else "Select Year (end of month):",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textSecondary
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (pickerYear > currentYear - 2) {
                                                pickerYear -= 1
                                                if (selectedMonth in 1..12) {
                                                    ExpiryDetailHelper.resolveMonthYearToIso(selectedMonth, pickerYear)
                                                        ?.let(onExpiryChange)
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("expiry_year_minus")
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = "Previous year", modifier = Modifier.size(16.dp))
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = accentColor.copy(alpha = 0.1f)
                                    ) {
                                        Text(
                                            text = pickerYear.toString(),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (pickerYear < currentYear + 15) {
                                                pickerYear += 1
                                                if (selectedMonth in 1..12) {
                                                    ExpiryDetailHelper.resolveMonthYearToIso(selectedMonth, pickerYear)
                                                        ?.let(onExpiryChange)
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("expiry_year_plus")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "Next year", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            // 12-Month Grid (3 rows x 4 columns)
                            val labels = if (isBn) ExpiryDetailHelper.MONTH_LABELS_BN else ExpiryDetailHelper.MONTH_LABELS_EN
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (row in 0 until 3) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        for (col in 0 until 4) {
                                            val monthIdx = row * 4 + col + 1
                                            val isSelected = selectedMonth == monthIdx &&
                                                ExpiryDetailHelper.resolveMonthYearToIso(monthIdx, pickerYear) == statusSummary?.normalizedIso
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isSelected) accentColor else appColors.elevatedSurface,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isSelected) accentColor else appColors.cardBorder
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        selectedMonth = monthIdx
                                                        ExpiryDetailHelper.resolveMonthYearToIso(monthIdx, pickerYear)
                                                            ?.let(onExpiryChange)
                                                    }
                                                    .testTag("expiry_month_$monthIdx")
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 8.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "${monthIdx.toString().padStart(2, '0')} ${labels[monthIdx - 1]}",
                                                        fontSize = 11.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) onAccentColor else appColors.textPrimary,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ExpiryEntryTab.MFG_SHELF -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // MFG Date Tap Field
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showMfgPicker = true }
                            ) {
                                OutlinedTextField(
                                    value = localMfgDate,
                                    onValueChange = {},
                                    readOnly = true,
                                    enabled = false,
                                    singleLine = true,
                                    label = {
                                        Text(
                                            text = if (isBn) "উৎপাদনের তারিখ (MFG Date)" else "MFG / Pack Date",
                                            fontSize = 11.5.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.CalendarMonth,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        disabledTextColor = appColors.textPrimary,
                                        disabledBorderColor = appColors.cardBorder,
                                        disabledLabelColor = appColors.textSecondary,
                                        disabledContainerColor = appColors.elevatedSurface
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("expiry_mfg_date_input")
                                )
                            }

                            Text(
                                text = if (isBn) "শেল্ফ-লাইফ (Best Before) নির্বাচন করুন:" else "Best Before / Shelf Life from MFG:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textSecondary
                            )

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SHELF_LIFE_MONTH_CHIPS.forEach { months ->
                                    val label = if (months >= 12 && months % 12 == 0) "${months / 12}Y" else "${months}M"
                                    ExpiryChipButton(
                                        text = label,
                                        selected = selectedShelfMonths == months,
                                        accentColor = accentColor,
                                        onClick = {
                                            selectedShelfMonths = months
                                            customShelfMonths = ""
                                            onMfgDateChange?.invoke(localMfgDate)
                                            ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife(
                                                localMfgDate, months, ShelfLifeUnit.MONTHS
                                            )?.let(onExpiryChange)
                                        },
                                        modifier = Modifier.testTag("expiry_shelf_${months}m")
                                    )
                                }
                            }

                            // Custom shelf-life in months
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = customShelfMonths,
                                    onValueChange = { raw ->
                                        val digits = raw.filter { it.isDigit() }.take(3)
                                        customShelfMonths = digits
                                        val m = digits.toIntOrNull()
                                        if (m != null && m > 0) {
                                            selectedShelfMonths = m
                                            onMfgDateChange?.invoke(localMfgDate)
                                            ExpiryDetailHelper.computeExpiryFromMfgAndShelfLife(
                                                localMfgDate, m, ShelfLifeUnit.MONTHS
                                            )?.let(onExpiryChange)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = if (isBn) "কাস্টম মাস" else "Custom months",
                                            fontSize = 11.sp
                                        )
                                    },
                                    placeholder = { Text("e.g. 4", fontSize = 12.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("expiry_custom_shelf_months")
                                )
                            }
                        }
                    }
                }
            }

            // Optional Batch Number Field (Supplier Purchase Bill & Stock-In)
            if (showBatchField && onBatchNumberChange != null) {
                HorizontalDivider(color = appColors.divider)
                OutlinedTextField(
                    value = batchNumber,
                    onValueChange = onBatchNumberChange,
                    label = {
                        Text(
                            text = if (isBn) "ব্যাচ নম্বর (ঐচ্ছিক)" else "Batch Number (Optional)",
                            fontSize = 12.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = if (isBn) "যেমন: B-2026-08" else "e.g. B-2026-08",
                            fontSize = 12.sp
                        )
                    },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.ConfirmationNumber,
                            contentDescription = null,
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (batchNumber.isNotBlank()) {
                            IconButton(
                                onClick = { onBatchNumberChange("") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "ব্যাচ মুছুন" else "Clear batch number",
                                    modifier = Modifier.size(16.dp),
                                    tint = appColors.textSecondary
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = appColors.cardSurface,
                        unfocusedContainerColor = appColors.cardSurface,
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = appColors.cardBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(testTags.batchField)
                )
            }
        }
    }
}

@Composable
private fun ExpiryModeTabPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val onAccentColor = if (accentColor.luminance() > 0.45f) Color(0xFF0F172A) else Color.White
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) accentColor else appColors.cardSurface,
        border = BorderStroke(1.dp, if (selected) accentColor else appColors.cardBorder),
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) onAccentColor else appColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExpiryChipButton(
    text: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val onAccentColor = if (accentColor.luminance() > 0.45f) Color(0xFF0F172A) else Color.White
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) accentColor else appColors.cardSurface,
        border = BorderStroke(1.dp, if (selected) accentColor else appColors.cardBorder),
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = onAccentColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) onAccentColor else appColors.textPrimary,
                maxLines = 1
            )
        }
    }
}
