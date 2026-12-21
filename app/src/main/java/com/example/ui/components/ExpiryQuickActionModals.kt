package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.ui.theme.appColors
import com.example.util.ExpiryUrgency
import com.example.util.ExpiryUtils
import com.example.util.ProductFormValidator
import kotlin.math.round

private data class QuickShelfLifePreset(
    val labelEn: String,
    val labelBn: String,
    val days: Int = 0,
    val months: Int = 0
)

/**
 * Compact inline modal to update or clear an expiry date for a Product or ProductBatch
 * directly from Expiry Alert Management or POS without closing the parent flow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpiryQuickDateDialog(
    product: Product,
    batch: ProductBatch? = null,
    currentExpiryDate: String,
    isBn: Boolean,
    onSaveExpiry: (newDate: String) -> Unit,
    onClearExpiry: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    var dateInput by remember(product.id, batch?.id, currentExpiryDate) {
        mutableStateOf(currentExpiryDate.trim())
    }
    var showDatePicker by remember { mutableStateOf(false) }

    val parsedPreview = remember(dateInput) {
        ExpiryUtils.parseExpiry(dateInput, thresholdDays = 30)
    }
    val hasInvalidFormat = dateInput.isNotBlank() && parsedPreview == null

    val presets = remember {
        listOf(
            QuickShelfLifePreset("+3d", "+৩ দিন", days = 3),
            QuickShelfLifePreset("+7d", "+৭ দিন", days = 7),
            QuickShelfLifePreset("+15d", "+১৫ দিন", days = 15),
            QuickShelfLifePreset("+30d", "+৩০ দিন", days = 30),
            QuickShelfLifePreset("+3m", "+৩ মাস", months = 3),
            QuickShelfLifePreset("+6m", "+৬ মাস", months = 6),
            QuickShelfLifePreset("+1y", "+১ বছর", months = 12)
        )
    }

    if (showDatePicker) {
        val initialMillis = remember(dateInput) {
            ProductFormValidator.expiryStringToUtcPickerMillis(dateInput) ?: System.currentTimeMillis()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            dateInput = ProductFormValidator.utcPickerMillisToIsoDate(millis)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(if (isBn) "ঠিক আছে" else "Select", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("expiry_quick_date_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = appColors.cardSurface,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "দ্রুত মেয়াদ আপডেট" else "Quick Update Expiry",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = if (product.nameBn.isNotBlank() && isBn) product.nameBn else product.nameEn,
                            fontSize = 12.sp,
                            color = appColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (batch != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = appColors.infoTint
                            ) {
                                Text(
                                    text = "Batch: ${batch.batchNumber.ifBlank { "DEFAULT" }}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.infoAccent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onDismissRequest,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                    }
                }

                // Quick Shelf-Life Preset Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isBn) "আজ থেকে দ্রুত তারিখ বেছে নিন" else "Quick presets from today",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(presets) { preset ->
                            val targetIso = remember(preset) {
                                ExpiryUtils.computeRelativeIsoDate(
                                    daysToAdd = preset.days,
                                    monthsToAdd = preset.months
                                )
                            }
                            val isSelected = dateInput.trim() == targetIso
                            FilterChip(
                                selected = isSelected,
                                onClick = { dateInput = targetIso },
                                label = {
                                    Text(
                                        text = if (isBn) preset.labelBn else preset.labelEn,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.primaryButtonBg,
                                    selectedLabelColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("expiry_preset_${preset.labelEn}")
                            )
                        }
                    }
                }

                // Manual / Calendar Date Field
                OutlinedTextField(
                    value = dateInput,
                    onValueChange = { dateInput = it },
                    label = {
                        Text(if (isBn) "মেয়াদ উত্তীর্ণের তারিখ (YYYY-MM-DD)" else "Expiry Date (YYYY-MM-DD or MM/YYYY)")
                    },
                    placeholder = { Text("2026-12-31") },
                    isError = hasInvalidFormat,
                    supportingText = if (hasInvalidFormat) {
                        {
                            Text(
                                text = if (isBn) "সঠিক তারিখ লিখুন (যেমন 2026-12-31 বা 12/2026)" else "Use YYYY-MM-DD, DD/MM/YYYY or MM/YYYY",
                                color = appColors.dangerAccent
                            )
                        }
                    } else null,
                    trailingIcon = {
                        IconButton(
                            onClick = { showDatePicker = true },
                            modifier = Modifier.testTag("expiry_quick_calendar_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Pick calendar date",
                                tint = appColors.primaryButtonBg
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expiry_quick_date_input")
                )

                // Live Parsed Status Preview
                if (parsedPreview != null) {
                    val (pillBg, pillText, label) = when (parsedPreview.urgency) {
                        ExpiryUrgency.EXPIRED -> Triple(
                            appColors.lightRedTint,
                            appColors.dangerAccent,
                            if (isBn) "${parsedPreview.formattedDate} • মেয়াদোত্তীর্ণ (${-parsedPreview.daysRemaining} দিন আগে)"
                            else "${parsedPreview.formattedDate} • Expired ${-parsedPreview.daysRemaining}d ago"
                        )
                        ExpiryUrgency.EXPIRING_SOON -> Triple(
                            appColors.lightGoldTint,
                            appColors.warningAccent,
                            if (parsedPreview.daysRemaining == 0) {
                                if (isBn) "${parsedPreview.formattedDate} • আজই মেয়াদ শেষ" else "${parsedPreview.formattedDate} • Expires today"
                            } else {
                                if (isBn) "${parsedPreview.formattedDate} • ${parsedPreview.daysRemaining} দিন বাকি"
                                else "${parsedPreview.formattedDate} • ${parsedPreview.daysRemaining}d left"
                            }
                        )
                        else -> Triple(
                            appColors.lightGreenTint,
                            appColors.successGreen,
                            if (isBn) "${parsedPreview.formattedDate} • নিরাপদ (${parsedPreview.daysRemaining} দিন বাকি)"
                            else "${parsedPreview.formattedDate} • Safe (${parsedPreview.daysRemaining}d left)"
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = pillBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.EventAvailable,
                                contentDescription = null,
                                tint = pillText,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = pillText
                            )
                        }
                    }
                }

                // Bottom Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onClearExpiry,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("expiry_quick_clear_btn")
                    ) {
                        Icon(Icons.Default.EventBusy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "তারিখ মুছুন" else "Clear Date",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = { onSaveExpiry(dateInput.trim()) },
                        enabled = dateInput.isNotBlank() && !hasInvalidFormat,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("expiry_quick_save_btn")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "সেভ করুন" else "Save Date",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Inline clearance pricing dialog to discount expiring-soon stock quickly so shopkeepers
 * recover cash instead of writing off total expired loss.
 */
@Composable
fun ExpiryClearanceDiscountDialog(
    product: Product,
    batch: ProductBatch? = null,
    daysRemaining: Int,
    quantity: Double,
    isBn: Boolean,
    onApplyPrice: (newSellingPrice: Double) -> Unit,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val basePrice = remember(product, batch) {
        val candidate = batch?.sellingPrice?.takeIf { it > 0.0 } ?: product.sellingPrice
        if (candidate > 0.0) candidate else product.mrp.coerceAtLeast(product.costPrice)
    }
    val unitCost = remember(product, batch) {
        batch?.costPrice?.takeIf { it > 0.0 } ?: product.costPrice
    }

    var priceInput by remember(product.id, batch?.id) {
        val defaultDiscounted = round((basePrice * 0.85).coerceAtLeast(0.5) * 100.0) / 100.0
        mutableStateOf(
            if (defaultDiscounted % 1.0 == 0.0) defaultDiscounted.toInt().toString()
            else "%.2f".format(defaultDiscounted)
        )
    }

    val parsedPrice = priceInput.toDoubleOrNull()
    val isValidPrice = parsedPrice != null && parsedPrice > 0.0
    val unitMargin = if (isValidPrice) (parsedPrice!! - unitCost) else 0.0
    val totalRecovery = if (isValidPrice) (parsedPrice!! * quantity.coerceAtLeast(0.0)) else 0.0

    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("expiry_clearance_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = appColors.cardSurface,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "দ্রুত ক্লিয়ারেন্স ডিসকাউন্ট" else "Quick Clearance Discount",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "${product.nameBn.ifBlank { product.nameEn }} • ${if (daysRemaining <= 0) "আজ শেষ" else "${daysRemaining} দিন বাকি"}"
                            } else {
                                "${product.nameEn} • ${if (daysRemaining <= 0) "Expires today" else "${daysRemaining}d left"}"
                            },
                            fontSize = 12.sp,
                            color = appColors.warningAccent,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismissRequest, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                    }
                }

                // Current Price Reference Strip
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.elevatedSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(if (isBn) "ক্রয় মূল্য" else "Cost", fontSize = 10.sp, color = appColors.textSecondary)
                            Text("₹${"%.2f".format(unitCost)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (isBn) "বর্তমান বিক্রয়" else "Current Sell", fontSize = 10.sp, color = appColors.textSecondary)
                            Text("₹${"%.2f".format(basePrice)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(if (isBn) "মজুদ" else "Stock", fontSize = 10.sp, color = appColors.textSecondary)
                            Text(
                                "${ExpiryUtils.formatCompactQty(quantity)} ${product.unitType}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }
                    }
                }

                // Quick % Discount Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(10, 20, 30, 50).forEach { pct ->
                        val discounted = round((basePrice * (1.0 - pct / 100.0)).coerceAtLeast(0.5) * 100.0) / 100.0
                        val formatted = if (discounted % 1.0 == 0.0) discounted.toInt().toString() else "%.2f".format(discounted)
                        val selected = priceInput.trim() == formatted
                        FilterChip(
                            selected = selected,
                            onClick = { priceInput = formatted },
                            label = {
                                Text(
                                    text = "-$pct%",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = appColors.warningAccent,
                                selectedLabelColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clearance_pct_$pct")
                        )
                    }
                }

                OutlinedTextField(
                    value = priceInput,
                    onValueChange = { raw ->
                        if (raw.isEmpty() || raw.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            priceInput = raw
                        }
                    },
                    label = {
                        Text(if (isBn) "নতুন ক্লিয়ারেন্স বিক্রয় মূল্য (₹)" else "New Clearance Selling Price (₹)")
                    },
                    prefix = { Text("₹ ", fontWeight = FontWeight.Bold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clearance_price_input")
                )

                // Margin / Recovery Feedback Banner
                if (isValidPrice) {
                    val belowCost = unitCost > 0.0 && parsedPrice!! < unitCost
                    val bannerBg = if (belowCost) appColors.lightGoldTint else appColors.lightGreenTint
                    val bannerColor = if (belowCost) appColors.warningAccent else appColors.successGreen
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bannerBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = if (belowCost) {
                                    if (isBn) "ক্রয় মূল্যের নিচে (প্রতি পিস ক্ষতি ₹${"%.2f".format(-unitMargin)})"
                                    else "Below cost (₹${"%.2f".format(-unitMargin)}/unit loss)"
                                } else {
                                    if (isBn) "লাভজনক ক্লিয়ারেন্স (+₹${"%.2f".format(unitMargin)}/ইউনিট)"
                                    else "Profitable clearance (+₹${"%.2f".format(unitMargin)}/unit)"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = bannerColor
                            )
                            Text(
                                text = if (isBn) {
                                    "সম্পূর্ণ মজুদ বিক্রি হলে নগদ ফিরবে: ₹${"%.0f".format(totalRecovery)}"
                                } else {
                                    "Total cash recovery if sold out: ₹${"%.0f".format(totalRecovery)}"
                                },
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismissRequest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { parsedPrice?.let(onApplyPrice) },
                        enabled = isValidPrice,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clearance_apply_btn")
                    ) {
                        Icon(Icons.Default.LocalOffer, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "অফার সেভ করুন" else "Apply Offer",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * High-contrast POS cashier guard shown when tapping or barcode-scanning an in-stock EXPIRED item.
 * Offers safe Cancel (Don't Sell), quick inline Update Expiry, or Sell Anyway override.
 */
@Composable
fun PosExpiredItemWarningDialog(
    product: Product,
    batch: ProductBatch?,
    formattedExpiryDate: String,
    daysOverdue: Int,
    isBn: Boolean,
    onCancelDontSell: () -> Unit,
    onUpdateExpiry: () -> Unit,
    onSellAnyway: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val displayName = if (product.nameBn.isNotBlank() && product.nameBn != product.nameEn) {
        "${product.nameEn} (${product.nameBn})"
    } else product.nameEn

    Dialog(onDismissRequest = onCancelDontSell) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pos_expired_warning_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = appColors.cardSurface,
            border = BorderStroke(1.5.dp, appColors.dangerAccent.copy(alpha = 0.65f)),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.lightRedTint,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.ReportProblem,
                                contentDescription = null,
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "সতর্কতা! মেয়াদোত্তীর্ণ পণ্য" else "Expired Item Warning!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent
                        )
                        Text(
                            text = if (isBn) {
                                "$daysOverdue দিন আগে মেয়াদ শেষ ($formattedExpiryDate)"
                            } else {
                                "Expired ${daysOverdue}d ago ($formattedExpiryDate)"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.textSecondary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.lightRedTint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = displayName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        if (batch != null) {
                            Text(
                                text = "Batch: ${batch.batchNumber.ifBlank { "DEFAULT" }} • Qty: ${ExpiryUtils.formatCompactQty(batch.quantity)} ${product.unitType}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.dangerAccent
                            )
                        }
                        Text(
                            text = if (isBn) {
                                "গ্রাহককে মেয়াদোত্তীর্ণ পণ্য দেবেন না। দোকানে নতুন স্টক থাকলে আগে তারিখ আপডেট করুন।"
                            } else {
                                "Check the physical pack before billing. If you have fresh stock on the shelf, update its expiry date."
                            },
                            fontSize = 11.5.sp,
                            color = appColors.textSecondary
                        )
                    }
                }

                // Safe Primary Action: Don't Sell
                Button(
                    onClick = onCancelDontSell,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.dangerAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pos_expired_cancel_btn")
                ) {
                    Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "বিক্রি করবেন না (বাতিল)" else "Don't Sell (Cancel)",
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onUpdateExpiry,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, appColors.primaryButtonBg.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.primaryButtonBg),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .testTag("pos_expired_update_date_btn")
                    ) {
                        Icon(Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "তারিখ বদলান" else "Update Date",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onSellAnyway,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textSecondary),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .testTag("pos_expired_sell_anyway_btn")
                    ) {
                        Text(
                            text = if (isBn) "তবুও বিক্রি করুন" else "Sell Anyway",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

