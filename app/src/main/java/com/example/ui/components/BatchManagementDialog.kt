package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import com.example.data.model.ProductBatch
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import java.util.UUID

@Composable
fun BatchManagementDialog(
    product: Product,
    batches: List<ProductBatch>,
    onSaveBatch: (ProductBatch) -> Unit,
    onDeleteBatch: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var showAddEditBatchModal by remember { mutableStateOf(false) }
    var editingBatch by remember { mutableStateOf<ProductBatch?>(null) }

    val totalBatchStock = remember(batches, product.currentStock) {
        if (batches.isNotEmpty()) batches.sumOf { it.quantity } else product.currentStock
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
                    .then(
                        if (tabletWidth) Modifier.heightIn(max = 740.dp)
                        else Modifier.fillMaxHeight(0.85f)
                    )
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = appColors.background
            ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightGoldTint,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Layers, contentDescription = null, tint = appColors.warningAccent, modifier = Modifier.size(22.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Multi-Batch Expiry Tracking",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = "${if (product.nameBn.isNotBlank()) "${product.nameEn} (${product.nameBn})" else product.nameEn} (${product.unitType})",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismissRequest,
                        modifier = if (tabletWidth) Modifier.size(48.dp) else Modifier
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Top Card (Total Stock & + New Batch)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.lightGreenTint),
                        border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Total Stock (All Batches):", fontSize = 11.sp, color = appColors.textSecondary)
                                Text(
                                    text = "${"%.2f".format(totalBatchStock)} ${product.unitType}",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.successGreen
                                )
                            }

                            Button(
                                onClick = {
                                    editingBatch = null
                                    showAddEditBatchModal = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD97706),
                                    contentColor = Color.White
                                ),
                                modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("New Batch", fontSize = adaptiveBodySize(12.sp), fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Text("Active Batches (FEFO Expiry Order):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.textSecondary)

                    if (batches.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("No batch records created yet.", color = appColors.textSecondary, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(14.dp))
                                OutlinedButton(
                                    onClick = {
                                        editingBatch = null
                                        showAddEditBatchModal = true
                                    },
                                    shape = RoundedCornerShape(20.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, appColors.primaryButtonBg),
                                    modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, tint = appColors.navyPrimary, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Create Initial Batch", fontSize = adaptiveBodySize(13.sp), fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(batches, key = { it.id }) { batch ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Batch: ${batch.batchNumber.ifBlank { "BATCH-DEFAULT" }}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary
                                            )
                                            Text(
                                                text = "Expiry: ${batch.expiryDate.ifBlank { "N/A" }}",
                                                fontSize = 11.sp,
                                                color = appColors.accentGold,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "Qty: ${batch.quantity} ${product.unitType} | Cost: ₹${batch.costPrice}",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }

                                        Row {
                                            IconButton(
                                                onClick = {
                                                    editingBatch = batch
                                                    showAddEditBatchModal = true
                                                },
                                                modifier = if (tabletWidth) Modifier.size(48.dp) else Modifier
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit Batch", tint = appColors.navyPrimary)
                                            }
                                            IconButton(
                                                onClick = { onDeleteBatch(batch.id) },
                                                modifier = if (tabletWidth) Modifier.size(48.dp) else Modifier
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete Batch", tint = appColors.dangerAccent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (showAddEditBatchModal) {
        var batchNo by remember { mutableStateOf(editingBatch?.batchNumber ?: "BATCH-${System.currentTimeMillis().toString().takeLast(6)}") }
        var expDate by remember { mutableStateOf(editingBatch?.expiryDate ?: product.expiryDate) }
        var qtyStr by remember { mutableStateOf(editingBatch?.quantity?.toString() ?: product.currentStock.toString()) }
        var costStr by remember { mutableStateOf(editingBatch?.costPrice?.toString() ?: product.costPrice.toString()) }
        var sellStr by remember { mutableStateOf(editingBatch?.sellingPrice?.toString() ?: product.sellingPrice.toString()) }

        AlertDialog(
            onDismissRequest = { showAddEditBatchModal = false },
            containerColor = appColors.cardSurface,
            title = { Text(if (editingBatch == null) "Add New Batch" else "Edit Batch", color = appColors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = batchNo, onValueChange = { batchNo = it }, label = { Text("Batch Number") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = expDate, onValueChange = { expDate = it }, label = { Text("Expiry Date (dd/mm/yyyy)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = qtyStr, onValueChange = { qtyStr = it }, label = { Text("Quantity (${product.unitType})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = costStr, onValueChange = { costStr = it }, label = { Text("Cost Price ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = sellStr, onValueChange = { sellStr = it }, label = { Text("Selling Price ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedQty = qtyStr.toDoubleOrNull() ?: 0.0
                        val parsedCost = costStr.toDoubleOrNull() ?: product.costPrice
                        val parsedSell = sellStr.toDoubleOrNull() ?: product.sellingPrice

                        val newBatch = (editingBatch ?: ProductBatch(id = UUID.randomUUID().toString())).copy(
                            productId = product.id,
                            batchNumber = batchNo.trim(),
                            expiryDate = expDate.trim(),
                            quantity = parsedQty,
                            costPrice = parsedCost,
                            sellingPrice = parsedSell
                        )
                        onSaveBatch(newBatch)
                        showAddEditBatchModal = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.primaryButtonBg,
                        contentColor = Color.White
                    )
                ) {
                    Text("Save Batch")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddEditBatchModal = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
