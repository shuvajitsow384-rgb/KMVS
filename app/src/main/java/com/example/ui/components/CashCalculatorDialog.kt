package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.ThemeCardBorder
import com.example.ui.theme.ThemeLightGreenTint
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth

@Composable
fun CashCalculatorDialog(
    netBillAmount: Double,
    initialCashReceived: Double = netBillAmount,
    allowZeroInitial: Boolean = false,
    onDismissRequest: () -> Unit,
    onApplyCash: (Double) -> Unit
) {
    val isBn = LanguageManager.isBengali
    var inputString by remember {
        mutableStateOf(
            when {
                initialCashReceived > 0 -> {
                    if (initialCashReceived % 1.0 == 0.0) "${initialCashReceived.toInt()}" else "%.2f".format(initialCashReceived)
                }
                allowZeroInitial -> "0"
                else -> {
                    if (netBillAmount % 1.0 == 0.0) "${netBillAmount.toInt()}" else "%.2f".format(netBillAmount)
                }
            }
        )
    }

    val cashReceived = inputString.toDoubleOrNull() ?: 0.0
    val returnChange = (cashReceived - netBillAmount).coerceAtLeast(0.0)
    val balanceDue = (netBillAmount - cashReceived).coerceAtLeast(0.0)
    val hasBalanceDue = balanceDue > 0.005
    val appColors = MaterialTheme.appColors

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.cardSurface,
                tonalElevation = 6.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.lightGreenTint,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Payments,
                                    contentDescription = null,
                                    tint = appColors.successGreen,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isBn) "নগদ গ্রহণ ক্যালকুলেটর" else "Cash Received Calculator",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    }

                    IconButton(onClick = onDismissRequest) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Card: Net Bill Amount & Cash Received
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "মোট বিলের পরিমাণ:" else "Net Bill Amount:",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "₹${"%.2f".format(netBillAmount)}",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.navyPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isBn) "গ্রাহকের থেকে প্রাপ্ত নগদ:" else "Cash Received from Customer:",
                            fontSize = 11.sp,
                            color = appColors.textSecondary
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "₹$inputString",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.successGreen
                            )

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = appColors.subtleSurface,
                                modifier = Modifier.clickable { inputString = "0" }
                            ) {
                                Text(
                                    text = if (isBn) "মুছুন" else "Clear",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Return Change / Balance Due banner
                val bannerAccent = if (hasBalanceDue) appColors.dangerAccent else appColors.successGreen
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (hasBalanceDue) appColors.lightRedTint else appColors.lightGreenTint,
                    border = androidx.compose.foundation.BorderStroke(1.dp, bannerAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (hasBalanceDue) Icons.Default.Payments else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = bannerAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (hasBalanceDue) {
                                    if (isBn) "বাকি থাকবে:" else "Balance Due:"
                                } else {
                                    if (isBn) "ফেরত দিতে হবে:" else "Return Change:"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = bannerAccent
                            )
                        }
                        Text(
                            text = "₹${"%.2f".format(if (hasBalanceDue) balanceDue else returnChange)}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = bannerAccent
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Smart Preset Denomination Chips (Exact + dynamic steps above bill + standard notes)
                val smartPresets = remember(netBillAmount, isBn) {
                    com.example.util.SmartCashChipCalculator.generateChips(
                        netPayable = netBillAmount,
                        isCreditMode = false,
                        isBn = isBn,
                        maxNoteChips = 4
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    smartPresets.forEach { chip ->
                        val isSelected = kotlin.math.abs(cashReceived - chip.amount) < 0.01
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) appColors.primaryButtonBg else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .weight(if (chip.isExact) 1.45f else 1f)
                                .clickable {
                                    inputString = if (chip.amount % 1.0 == 0.0) {
                                        "${chip.amount.toInt()}"
                                    } else {
                                        java.lang.String.format(java.util.Locale.US, "%.2f", chip.amount)
                                    }
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = chip.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Keypad (1 to 9, ., 0, Backspace)
                val keys = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf(".", "0", "BACK")
                )

                keys.forEach { rowKeys ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowKeys.forEach { key ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (key == "BACK") appColors.lightRedTint else appColors.elevatedSurface,
                                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(if (tabletWidth) 48.dp else 46.dp)
                                    .clickable {
                                        when (key) {
                                            "BACK" -> {
                                                inputString = if (inputString.length > 1) {
                                                    inputString.dropLast(1)
                                                } else "0"
                                            }
                                            "." -> {
                                                if (!inputString.contains(".")) {
                                                    inputString += "."
                                                }
                                            }
                                            else -> {
                                                inputString = if (inputString == "0") key else inputString + key
                                            }
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (key == "BACK") {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Backspace,
                                            contentDescription = "Backspace",
                                            tint = appColors.dangerAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Text(
                                            text = key,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Quick Add Increment Chips (+10, +50, +100, +500)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(10.0, 50.0, 100.0, 500.0).forEach { inc ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    val current = inputString.toDoubleOrNull() ?: 0.0
                                    val newTotal = current + inc
                                    inputString = if (newTotal % 1.0 == 0.0) "${newTotal.toInt()}" else "$newTotal"
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = "+₹${inc.toInt()}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.navyPrimary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Buttons (Cancel & Apply)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismissRequest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel", fontSize = adaptiveBodySize(14.sp))
                    }

                    Button(
                        onClick = {
                            onApplyCash(cashReceived)
                            onDismissRequest()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ThemeSuccessGreen,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.8f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                    ) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (hasBalanceDue) {
                                "${if (isBn) "প্রয়োগ ও বাকি" else "Apply (Due"} ₹${"%.2f".format(balanceDue)})"
                            } else {
                                "${if (isBn) "প্রয়োগ ও ফেরত" else "Apply & Return"} ₹${"%.2f".format(returnChange)}"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = adaptiveBodySize(13.sp)
                        )
                    }
                }
            }
        }
        }
    }
}
