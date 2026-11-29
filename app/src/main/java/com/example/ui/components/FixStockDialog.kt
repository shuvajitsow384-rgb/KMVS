package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth

@Composable
fun FixStockDialog(
    product: Product,
    onConfirmFix: (updatedProduct: Product, reason: String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var isSecondaryUnitMode by remember { mutableStateOf(false) }

    val hasSecondaryUnit = product.secondaryUnitRatio > 1.0 && product.secondaryUnitType.isNotBlank()
    val secondaryUnitName = product.secondaryUnitType.ifBlank { "Strips" }
    val secondaryRatio = if (hasSecondaryUnit) product.secondaryUnitRatio else 1.0

    var baseUnitInput by remember {
        mutableStateOf(if (product.currentStock % 1.0 == 0.0) product.currentStock.toInt().toString() else product.currentStock.toString())
    }

    var secondaryUnitInput by remember {
        mutableStateOf(if (hasSecondaryUnit) (product.currentStock / secondaryRatio).toString() else "0")
    }

    val finalParsedBaseQty = if (isSecondaryUnitMode) {
        (secondaryUnitInput.toDoubleOrNull() ?: 0.0) * secondaryRatio
    } else {
        baseUnitInput.toDoubleOrNull() ?: 0.0
    }

    val formattedBaseQtyStr = if (finalParsedBaseQty % 1.0 == 0.0) finalParsedBaseQty.toInt().toString() else finalParsedBaseQty.toString()

    val secondaryBreakdownStr = if (hasSecondaryUnit && finalParsedBaseQty > 0) {
        val fullPacks = (finalParsedBaseQty / secondaryRatio).toInt()
        val remainderPcs = (finalParsedBaseQty % secondaryRatio).toInt()
        "≈ $fullPacks $secondaryUnitName + $remainderPcs ${product.unitType}"
    } else {
        "≈ 0 $secondaryUnitName + ${formattedBaseQtyStr} ${product.unitType}"
    }

    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .then(if (tabletWidth) Modifier.heightIn(max = 740.dp) else Modifier)
                    .wrapContentHeight()
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                // Icon
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = appColors.navyPrimary,
                    modifier = Modifier.size(36.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Correct Stock Count",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )

                Text(
                    text = if (product.nameBn.isNotBlank()) "${product.nameEn} (${product.nameBn})" else product.nameEn,
                    fontSize = 13.sp,
                    color = appColors.textSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Info Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.lightGreenTint),
                    border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        val currentQtyStr = if (product.currentStock % 1.0 == 0.0) product.currentStock.toInt().toString() else product.currentStock.toString()
                        val currentSecStr = if (hasSecondaryUnit) {
                            val fullP = (product.currentStock / secondaryRatio).toInt()
                            val rem = (product.currentStock % secondaryRatio).toInt()
                            " (≈ $fullP $secondaryUnitName + $rem ${product.unitType})"
                        } else ""

                        Text(
                            text = "Currently Recorded Stock: $currentQtyStr ${product.unitType}$currentSecStr",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.successGreen
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Reason: Stock correction (Direct physical count adjustment — does not affect cost or profit)",
                            fontSize = 11.sp,
                            color = appColors.successGreen
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Toggle Pills (In Pieces vs In Strips/Secondary)
                val activePillBg = if (appColors.isDark) appColors.lightGoldTint else Color(0xFFFEF08A)
                val activePillBorder = if (appColors.isDark) appColors.accentGold else Color(0xFFEAB308)
                val activePillText = if (appColors.isDark) appColors.accentGold else Color(0xFF713F12)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (!isSecondaryUnitMode) activePillBg else appColors.cardSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (!isSecondaryUnitMode) activePillBorder else appColors.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { isSecondaryUnitMode = false }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                            Text(
                                text = "In Pieces",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!isSecondaryUnitMode) activePillText else appColors.textSecondary
                            )
                        }
                    }

                    if (hasSecondaryUnit) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSecondaryUnitMode) activePillBg else appColors.cardSurface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (isSecondaryUnitMode) activePillBorder else appColors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { isSecondaryUnitMode = true }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                Text(
                                    text = "In $secondaryUnitName ($secondaryRatio ${product.unitType})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSecondaryUnitMode) activePillText else appColors.textSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Input Box
                OutlinedTextField(
                    value = if (isSecondaryUnitMode) secondaryUnitInput else baseUnitInput,
                    onValueChange = {
                        if (isSecondaryUnitMode) secondaryUnitInput = it
                        else baseUnitInput = it
                    },
                    label = {
                        Text(if (isSecondaryUnitMode) "Exact Stock Count ($secondaryUnitName)" else "Exact Stock Count (${product.unitType})", fontSize = 12.sp)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = appColors.cardSurface,
                        unfocusedContainerColor = appColors.cardSurface,
                        focusedBorderColor = appColors.primaryButtonBg,
                        unfocusedBorderColor = appColors.cardBorder
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = secondaryBreakdownStr,
                    fontSize = 11.sp,
                    color = appColors.textSecondary,
                    modifier = Modifier.align(Alignment.Start)
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismissRequest,
                        modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier
                    ) {
                        Text("Cancel", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                    }

                    Button(
                        onClick = {
                            val updatedProd = product.copy(currentStock = finalParsedBaseQty)
                            onConfirmFix(updatedProd, "Direct physical count adjustment")
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("Save Corrected Stock", fontSize = adaptiveBodySize(13.sp), fontWeight = FontWeight.Bold)
                    }
                }
            }
            }
        }
    }
}
