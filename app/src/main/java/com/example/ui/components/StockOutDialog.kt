package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthManager
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.StockOutAccountingHelper
import com.example.util.StockOutPlan
import com.example.util.StockOutReasonType
import com.example.util.StockTransferEngine
import java.util.Locale
import kotlin.math.floor

private data class StockOutReasonOption(
    val type: StockOutReasonType,
    val title: String,
    val description: String,
    val icon: ImageVector
)

@Composable
fun StockOutDialog(
    product: Product,
    onConfirmStockOut: (StockOutPlan, (Result<Unit>) -> Unit) -> Unit,
    onDismissRequest: () -> Unit,
    initialQty: Double = 0.0,
    initialReasonId: String? = null,
    targetBatchLabel: String? = null
) {
    val context = LocalContext.current
    val currentUser = AuthManager.getInstance(context).currentUser.value
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    val personalAccent = if (appColors.isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
    val shopExpenseAccent = if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)

    val unitLabel = product.unitType.ifBlank { "piece" }
    val allowsDecimal = remember(unitLabel) { StockOutAccountingHelper.allowsDecimalQuantity(unitLabel) }
    val currentStockVal = product.currentStock.coerceAtLeast(0.0)
    val maxAllowedStock = remember(currentStockVal, allowsDecimal) {
        if (allowsDecimal) currentStockVal else floor(currentStockVal)
    }

    var outQtyInput by remember(product.id, initialQty) {
        val clampedInit = initialQty.coerceAtMost(maxAllowedStock)
        mutableStateOf(
            if (clampedInit > 0.0) {
                val cleanVal = if (allowsDecimal) clampedInit else floor(clampedInit)
                if (cleanVal > 0.0) StockOutAccountingHelper.formatCleanQty(cleanVal) else ""
            } else {
                ""
            }
        )
    }
    var selectedReason by remember(product.id, initialReasonId) {
        mutableStateOf(StockOutReasonType.fromIdOrLabel(initialReasonId))
    }
    var countOtherAsShopExpense by remember(product.id) { mutableStateOf(true) }
    var note by remember(product.id) { mutableStateOf("") }
    var isSaving by remember(product.id) { mutableStateOf(false) }
    var submitError by remember(product.id) { mutableStateOf<String?>(null) }

    val reasons = remember {
        listOf(
            StockOutReasonOption(
                type = StockOutReasonType.DAMAGED,
                title = "Damaged / ক্ষতিগ্রস্ত",
                description = "Broken packaging, spilled, or physically ruined (Stock Loss expense)",
                icon = Icons.Default.Warning
            ),
            StockOutReasonOption(
                type = StockOutReasonType.EXPIRED,
                title = "Expired / মেয়াদ উত্তীর্ণ",
                description = "Past expiration date, unsellable (Stock Loss expense)",
                icon = Icons.Default.CalendarToday
            ),
            StockOutReasonOption(
                type = StockOutReasonType.WASTAGE,
                title = "Wastage / অপচয়",
                description = "Handling spillage, moisture loss, pests or leakage (Stock Loss expense)",
                icon = Icons.Default.Delete
            ),
            StockOutReasonOption(
                type = StockOutReasonType.PERSONAL,
                title = "Personal Use / নিজস্ব ব্যবহার",
                description = "Owner or family consumption — Owner's Drawing (not a business expense)",
                icon = Icons.Default.Person
            ),
            StockOutReasonOption(
                type = StockOutReasonType.SHOP_EXPENSE,
                title = "Shop Expense Use / দোকান খরচ",
                description = "Used for the shop itself — packaging, cleaning, staff tea/snacks, display (Shop Expense)",
                icon = Icons.Default.Storefront
            ),
            StockOutReasonOption(
                type = StockOutReasonType.OTHER,
                title = "Other / অন্যান্য",
                description = "Promotional sample, giveaway or stock audit recount",
                icon = Icons.Default.MoreHoriz
            )
        )
    }

    val qtyValidation = remember(outQtyInput, currentStockVal, unitLabel) {
        StockOutAccountingHelper.validateStockOutQuantity(
            rawInput = outQtyInput,
            currentStock = currentStockVal,
            unitType = unitLabel
        )
    }

    val validOutQty = if (qtyValidation.isValid) (qtyValidation.quantity ?: 0.0) else 0.0
    val displayQty = qtyValidation.quantity ?: 0.0
    val remainingStock = (currentStockVal - validOutQty).coerceAtLeast(0.0)
    val lossValue = remember(displayQty, product.costPrice) {
        StockOutAccountingHelper.calculateLossValue(displayQty, product.costPrice)
    }

    val isConfirmEnabled = !isSaving && selectedReason != null && qtyValidation.isValid
    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = { if (!isSaving) onDismissRequest() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isSaving,
            dismissOnClickOutside = !isSaving
        )
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(
                        if (tabletWidth) Modifier.heightIn(max = 760.dp)
                        else Modifier.fillMaxHeight(0.92f)
                    )
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = appColors.restockAlertTint,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = "Stock Out",
                                    tint = appColors.accentMaroon,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column {
                            Text(
                                text = "Stock-OUT (Stock Reduction)",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) "নষ্ট, মেয়াদোত্তীর্ণ বা ব্যবহৃত স্টক কমান" else "Safely write off damaged, expired or consumed stock",
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Top Product Summary Card (Name, Current Stock, Unit, Cost Price)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stock_out_product_summary"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (product.nameBn.isNotBlank()) "${product.nameEn} (${product.nameBn})" else product.nameEn,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.navyPrimary
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "Current Stock: ${StockOutAccountingHelper.formatCleanQty(currentStockVal)} $unitLabel",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textSecondary
                                    )
                                    if (!targetBatchLabel.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = appColors.infoTint
                                        ) {
                                            Text(
                                                text = if (isBn) "টার্গেট ব্যাচ: $targetBatchLabel" else "Target Batch: $targetBatchLabel",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.infoAccent,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    if (product.category.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.bottomBarSelectedPill
                                        ) {
                                            Text(
                                                text = product.category,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.navyPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                    }
                                    Text(
                                        text = "Cost: ₹${StockTransferEngine.formatUnitPrice(product.costPrice)} / $unitLabel",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.navyPrimary
                                    )
                                }
                            }
                        }

                        // Out Quantity Input & Stepper Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (qtyValidation.errorMessage != null) appColors.dangerAccent else appColors.cardBorder
                            )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Quantity ($unitLabel)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = if (allowsDecimal) "Decimals allowed" else "Whole numbers only",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    // Decrement button (min 48dp touch target)
                                    Surface(
                                        shape = CircleShape,
                                        color = appColors.elevatedSurface,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("stock_out_dec_btn")
                                            .clickable(enabled = !isSaving) {
                                                submitError = null
                                                val step = if (allowsDecimal && displayQty in 0.01..1.0) 0.5 else 1.0
                                                val newQty = (displayQty - step).coerceAtLeast(0.0)
                                                outQtyInput = if (newQty <= 0.0) "" else StockOutAccountingHelper.formatCleanQty(newQty)
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Remove, contentDescription = "Decrease quantity", tint = appColors.textPrimary)
                                        }
                                    }

                                    // Quantity Input
                                    OutlinedTextField(
                                        value = outQtyInput,
                                        onValueChange = { raw ->
                                            submitError = null
                                            outQtyInput = StockOutAccountingHelper.sanitizeQuantityInput(raw, unitLabel)
                                        },
                                        enabled = !isSaving,
                                        isError = qtyValidation.errorMessage != null,
                                        placeholder = { Text("0", color = appColors.textMuted) },
                                        suffix = { Text(unitLabel, fontSize = 12.sp, color = appColors.textSecondary) },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = if (allowsDecimal) KeyboardType.Decimal else KeyboardType.Number
                                        ),
                                        singleLine = true,
                                        textStyle = LocalTextStyle.current.copy(
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = appColors.background,
                                            unfocusedContainerColor = appColors.background,
                                            focusedBorderColor = appColors.primaryButtonBg,
                                            unfocusedBorderColor = appColors.cardBorder,
                                            errorBorderColor = appColors.dangerAccent
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 10.dp)
                                            .testTag("stock_out_qty_input")
                                    )

                                    // Increment button (min 48dp touch target)
                                    Surface(
                                        shape = CircleShape,
                                        color = if (appColors.isDark) appColors.lightGoldTint else Color(0xFFFEF08A),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("stock_out_inc_btn")
                                            .clickable(enabled = !isSaving && currentStockVal > 0.0) {
                                                submitError = null
                                                val nextVal = (displayQty + 1.0).coerceAtMost(maxAllowedStock)
                                                if (nextVal > 0.0) {
                                                    outQtyInput = StockOutAccountingHelper.formatCleanQty(nextVal)
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Default.Add,
                                                contentDescription = "Increase quantity",
                                                tint = if (appColors.isDark) appColors.accentGold else Color(0xFF713F12)
                                            )
                                        }
                                    }
                                }

                                if (qtyValidation.errorMessage != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = qtyValidation.errorMessage,
                                        color = appColors.dangerAccent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.testTag("stock_out_qty_error")
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Quick preset chips
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (allowsDecimal && currentStockVal >= 0.5) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.lightGoldTint,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 36.dp)
                                                .clickable(enabled = !isSaving) {
                                                    submitError = null
                                                    val next = (displayQty + 0.5).coerceAtMost(currentStockVal)
                                                    outQtyInput = StockOutAccountingHelper.formatCleanQty(next)
                                                }
                                        ) {
                                            Text("+0.5", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = appColors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.lightGoldTint,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 36.dp)
                                            .clickable(enabled = !isSaving && maxAllowedStock >= 1.0) {
                                                submitError = null
                                                val next = (displayQty + 1.0).coerceAtMost(maxAllowedStock)
                                                outQtyInput = StockOutAccountingHelper.formatCleanQty(next)
                                            }
                                    ) {
                                        Text("+1", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = appColors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.lightGoldTint,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 36.dp)
                                            .clickable(enabled = !isSaving && maxAllowedStock >= 1.0) {
                                                submitError = null
                                                val next = (displayQty + 2.0).coerceAtMost(maxAllowedStock)
                                                outQtyInput = StockOutAccountingHelper.formatCleanQty(next)
                                            }
                                    ) {
                                        Text("+2", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = appColors.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.restockAlertTint,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 36.dp)
                                            .clickable(enabled = !isSaving && maxAllowedStock > 0.0) {
                                                submitError = null
                                                outQtyInput = StockOutAccountingHelper.formatCleanQty(maxAllowedStock)
                                            }
                                    ) {
                                        Text(
                                            text = "All (${StockOutAccountingHelper.formatCleanQty(maxAllowedStock)} $unitLabel)",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.accentMaroon,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Live Stock & Loss Value Card (strictly cost price x quantity)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(horizontalAlignment = Alignment.Start) {
                                        Text("Current Stock", fontSize = 11.sp, color = appColors.textSecondary)
                                        Text(
                                            text = "${StockOutAccountingHelper.formatCleanQty(currentStockVal)} $unitLabel",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary
                                        )
                                    }

                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = appColors.textMuted, modifier = Modifier.size(18.dp))

                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("Deducting", fontSize = 11.sp, color = appColors.dangerAccent)
                                        Text(
                                            text = "-${StockOutAccountingHelper.formatCleanQty(validOutQty)} $unitLabel",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.dangerAccent
                                        )
                                    }

                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = appColors.textMuted, modifier = Modifier.size(18.dp))

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Remaining", fontSize = 11.sp, color = appColors.successGreen)
                                        Text(
                                            text = "${StockOutAccountingHelper.formatCleanQty(remainingStock)} $unitLabel",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.successGreen
                                        )
                                    }
                                }

                                HorizontalDivider(color = appColors.cardBorder)

                                // Live Loss Value Line (Quantity x Cost Price)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("stock_out_loss_value"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        val valuePrefix = when (selectedReason) {
                                            StockOutReasonType.SHOP_EXPENSE -> "Shop expense value"
                                            StockOutReasonType.PERSONAL -> "Drawing value"
                                            else -> "Loss value"
                                        }
                                        val valueColor = when (selectedReason) {
                                            StockOutReasonType.PERSONAL -> personalAccent
                                            StockOutReasonType.SHOP_EXPENSE -> shopExpenseAccent
                                            else -> appColors.dangerAccent
                                        }
                                        Text(
                                            text = "$valuePrefix: ₹${String.format(Locale.US, "%.2f", lossValue)}",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = valueColor
                                        )
                                        val accountingHint = when (selectedReason) {
                                            StockOutReasonType.DAMAGED,
                                            StockOutReasonType.EXPIRED,
                                            StockOutReasonType.WASTAGE ->
                                                "Recorded as 'Stock Loss' expense (${StockOutAccountingHelper.formatCleanQty(displayQty)} × ₹${StockTransferEngine.formatUnitPrice(product.costPrice)} cost)"
                                            StockOutReasonType.PERSONAL ->
                                                "Recorded as 'Owner's Drawing' at cost — does NOT reduce net profit"
                                            StockOutReasonType.SHOP_EXPENSE ->
                                                "Recorded as 'Shop Use' business expense (${StockOutAccountingHelper.formatCleanQty(displayQty)} × ₹${StockTransferEngine.formatUnitPrice(product.costPrice)} cost) — reduces net profit, not Stock Loss"
                                            StockOutReasonType.OTHER ->
                                                if (countOtherAsShopExpense) {
                                                    "Recorded as 'Stock Loss' expense at cost price"
                                                } else {
                                                    "Stock reduction only — not counted as shop expense"
                                                }
                                            null -> "Calculated at cost price (₹${StockTransferEngine.formatUnitPrice(product.costPrice)} / $unitLabel)"
                                        }
                                        Text(
                                            text = accountingHint,
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }
                            }
                        }

                        // Reason for Stock-OUT
                        Text(
                            text = "Reason for Stock-OUT (Required):",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.navyPrimary
                        )

                        reasons.forEach { option ->
                            val isSelected = selectedReason == option.type
                            val optionAccent = when (option.type) {
                                StockOutReasonType.PERSONAL -> personalAccent
                                StockOutReasonType.SHOP_EXPENSE -> shopExpenseAccent
                                else -> appColors.dangerAccent
                            }
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stock_out_reason_${option.type.id}")
                                    .clickable(enabled = !isSaving) {
                                        submitError = null
                                        selectedReason = option.type
                                    },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) optionAccent else appColors.cardBorder
                                )
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            enabled = !isSaving,
                                            onClick = {
                                                submitError = null
                                                selectedReason = option.type
                                            },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = optionAccent
                                            )
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            option.icon,
                                            contentDescription = null,
                                            tint = if (isSelected) optionAccent else appColors.textMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = option.title,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) optionAccent else appColors.textPrimary
                                            )
                                            Text(
                                                text = option.description,
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }

                                    // Other reason: "Count as shop expense?" toggle (default ON)
                                    if (isSelected && option.type == StockOutReasonType.OTHER) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            color = appColors.cardBorder
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Count as shop expense?",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = appColors.navyPrimary
                                                )
                                                Text(
                                                    text = if (countOtherAsShopExpense) {
                                                        "ON: Creates a Stock Loss expense (reduces profit)"
                                                    } else {
                                                        "OFF: Only reduces stock, no expense recorded"
                                                    },
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                            Switch(
                                                checked = countOtherAsShopExpense,
                                                enabled = !isSaving,
                                                onCheckedChange = { countOtherAsShopExpense = it },
                                                modifier = Modifier.testTag("stock_out_other_expense_switch")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Notes / Remarks Input
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            enabled = !isSaving,
                            label = { Text("Notes / Remarks (Optional)", fontSize = 12.sp) },
                            placeholder = { Text("e.g., Torn packet during unloading", fontSize = 13.sp, color = appColors.textMuted) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface,
                                focusedBorderColor = appColors.primaryButtonBg,
                                unfocusedBorderColor = appColors.cardBorder
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 76.dp)
                                .testTag("stock_out_notes_input")
                        )

                        if (submitError != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.lightRedTint,
                                border = BorderStroke(1.dp, appColors.returnBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = appColors.dangerAccent, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = submitError ?: "",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // Pinned Modal Footer Buttons
                    Surface(
                        color = appColors.cardSurface,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { if (!isSaving) onDismissRequest() },
                                enabled = !isSaving,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("stock_out_cancel_btn")
                            ) {
                                Text("Cancel", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                            }

                            Button(
                                onClick = {
                                    val reason = selectedReason ?: return@Button
                                    val qty = qtyValidation.quantity ?: return@Button
                                    if (!qtyValidation.isValid || isSaving) return@Button

                                    isSaving = true
                                    submitError = null
                                    val plan = StockOutAccountingHelper.buildStockOutPlan(
                                        product = product,
                                        quantity = qty,
                                        reasonType = reason,
                                        countAsShopExpenseForOther = countOtherAsShopExpense,
                                        notes = note,
                                        staffId = currentUser?.email ?: "",
                                        staffName = currentUser?.displayName ?: currentUser?.email ?: "Admin"
                                    )
                                    onConfirmStockOut(plan) { result ->
                                        if (result.isSuccess) {
                                            isSaving = false
                                        } else {
                                            isSaving = false
                                            submitError = result.exceptionOrNull()?.message
                                                ?: "Failed to save stock-out. Nothing was changed."
                                        }
                                    }
                                },
                                enabled = isConfirmEnabled,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (appColors.isDark) Color(0xFF881B38) else appColors.accentMaroon,
                                    contentColor = Color.White,
                                    disabledContainerColor = appColors.cardBorder,
                                    disabledContentColor = appColors.textMuted
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("stock_out_confirm_btn"),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Saving...", fontSize = adaptiveBodySize(13.sp), fontWeight = FontWeight.Bold)
                                } else {
                                    Text("Confirm Stock Out", fontSize = adaptiveBodySize(13.sp), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
