package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HeldBillsDialog(
    heldSales: List<Sale>,
    allSaleItems: List<SaleItem>,
    resumingBillId: String? = null,
    onResumeBill: (Sale, List<SaleItem>) -> Unit,
    onDeleteHeldBill: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val localDeviceId = remember { StorePreferences.getOrCreateDeviceId(context) }
    val isBn = LanguageManager.isBengali
    val dateFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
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
                shape = RoundedCornerShape(20.dp),
                color = appColors.cardSurface,
                tonalElevation = 6.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.PauseCircle,
                            contentDescription = null,
                            tint = appColors.warningAccent,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${if (isBn) "হোল্ড করা বিল সমূহ" else "Held Bills"} (${heldSales.size})",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(onClick = onDismissRequest) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (heldSales.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isBn) "কোনো হোল্ড করা বিল নেই" else "No bills on hold",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(heldSales, key = { it.id }) { sale ->
                            val itemsForThisSale = allSaleItems.filter { it.saleId == sale.id }
                            val totalItemCount = itemsForThisSale.sumOf { it.quantity }.let {
                                if (it % 1.0 == 0.0) it.toInt().toString() else "%.1f".format(it)
                            }

                            val itemsSummary = if (itemsForThisSale.isNotEmpty()) {
                                itemsForThisSale.joinToString(", ") { item ->
                                    val name = if (isBn && item.productNameBn.isNotBlank()) item.productNameBn else item.productNameEn
                                    val qtyStr = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else "%.1f".format(item.quantity)
                                    "$name (x$qtyStr)"
                                }
                            } else {
                                if (isBn) "আইটেম লোড হচ্ছে..." else "Held Cart Items"
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            val custName = if (sale.customerName.isNotBlank()) sale.customerName else (if (isBn) "খুচরা ক্রেতা" else "Walk-in Customer")
                                            Text(
                                                text = custName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = appColors.textPrimary
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${dateFormat.format(Date(sale.datetime))} • $totalItemCount ${if (isBn) "টি আইটেম" else "items"}",
                                                fontSize = 12.sp,
                                                color = appColors.textSecondary
                                            )
                                            val deviceBadgeText = when {
                                                sale.heldByDeviceId.isNotBlank() && sale.heldByDeviceId == localDeviceId ->
                                                    if (isBn) "হোল্ড: এই ডিভাইস" else "Held on This device"
                                                sale.heldByDeviceName.isNotBlank() ->
                                                    if (isBn) "হোল্ড: ${sale.heldByDeviceName}" else "Held on ${sale.heldByDeviceName}"
                                                else -> null
                                            }
                                            if (deviceBadgeText != null) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                                ) {
                                                    Text(
                                                        text = deviceBadgeText,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.lightGoldTint
                                        ) {
                                            Text(
                                                text = "₹${"%.2f".format(sale.finalAmount)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp,
                                                color = appColors.warningAccent,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    // Item summary text preview
                                    Text(
                                        text = itemsSummary,
                                        fontSize = adaptiveBodySize(12.sp),
                                        color = appColors.textSecondary,
                                        maxLines = 2,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))

                                    val isResumingThis = resumingBillId == sale.id
                                    val anyResuming = resumingBillId != null
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(
                                            onClick = { onResumeBill(sale, itemsForThisSale) },
                                            enabled = !anyResuming,
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF15803D),
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 40.dp)
                                                .testTag("held_bill_resume_button_${sale.id}")
                                        ) {
                                            if (isResumingThis) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(15.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    if (isBn) "খোলা হচ্ছে..." else "Resuming...",
                                                    fontSize = adaptiveBodySize(12.sp),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            } else {
                                                Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(if (isBn) "চালু করুন" else "Resume Bill", fontSize = adaptiveBodySize(12.sp), fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        IconButton(
                                            onClick = { onDeleteHeldBill(sale.id) },
                                            enabled = !anyResuming,
                                            modifier = Modifier
                                                .size(if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                                .testTag("held_bill_delete_button_${sale.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = if (isBn) "হোল্ড বিল মুছুন" else "Delete held bill",
                                                tint = appColors.dangerAccent,
                                                modifier = Modifier.size(20.dp)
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
        }
    }
}
