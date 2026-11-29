package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AssignmentReturn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ReturnItem
import com.example.data.model.SaleReturn
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.BengaliReceiptTranslator
import com.example.util.ReturnExchangeCalculator
import com.example.util.ReturnVoucherPrinter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun ReturnVoucherDetailDialog(
    saleReturn: SaleReturn,
    returnItems: List<ReturnItem>,
    customerPhone: String = "",
    justCreated: Boolean = false,
    canDeleteReturn: Boolean = false,
    onDeleteReturn: ((String) -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val returnedItems = remember(returnItems) {
        returnItems.filterNot { ReturnExchangeCalculator.isReplacementItem(it) }
    }
    val replacementItems = remember(returnItems) {
        returnItems.filter { ReturnExchangeCalculator.isReplacementItem(it) }
    }
    val isReplace = saleReturn.type.equals(ReturnExchangeCalculator.TYPE_REPLACE, ignoreCase = true) ||
        replacementItems.isNotEmpty()

    val returnedTotal = remember(returnedItems, saleReturn.totalRefundAmount) {
        if (returnedItems.isNotEmpty()) {
            ReturnExchangeCalculator.round2(returnedItems.sumOf { it.subtotal })
        } else {
            ReturnExchangeCalculator.round2(saleReturn.totalRefundAmount.coerceAtLeast(0.0))
        }
    }
    val replacementTotal = remember(replacementItems) {
        ReturnExchangeCalculator.round2(replacementItems.sumOf { it.subtotal })
    }
    val settlement = remember(returnedTotal, replacementTotal) {
        ReturnExchangeCalculator.calculateSettlement(returnedTotal, replacementTotal)
    }

    val dateStr = remember(saleReturn.datetime) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(saleReturn.datetime))
    }
    val voucherNo = saleReturn.voucherNumber.ifBlank { saleReturn.id }

    if (showDeleteConfirm && onDeleteReturn != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            modifier = Modifier.testTag("delete_return_voucher_confirm_dialog"),
            icon = {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = appColors.dangerAccent,
                    modifier = Modifier.size(30.dp)
                )
            },
            title = {
                Text(
                    text = if (isBn) "ভাউচার বাতিল / মুছবেন?" else "Undo / Delete Voucher?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) {
                            "ভাউচার #$voucherNo (বিল ${BengaliReceiptTranslator.formatBillNumber(saleReturn.saleId)}) মুছে ফেলা হবে।"
                        } else {
                            "Voucher #$voucherNo (Bill ${BengaliReceiptTranslator.formatBillNumber(saleReturn.saleId)}) will be reversed and deleted."
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "• ফেরত যোগ হওয়া বা প্রতিস্থাপনের স্টক আগের অবস্থায় ফিরিয়ে আনা হবে।\n• খাতা (Khata) ব্যালেন্স ও P&L রিপোর্ট স্বয়ংক্রিয়ভাবে ঠিক হবে।"
                        } else {
                            "• Restocked returned stock and issued replacement stock will be reversed.\n• Any linked Khata ledger adjustment and bill/P&L totals will be restored."
                        },
                        fontSize = 12.5.sp,
                        color = appColors.textSecondary
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.testTag("delete_return_voucher_cancel")
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteReturn(saleReturn.id)
                        onDismissRequest()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    modifier = Modifier.testTag("delete_return_voucher_confirm")
                ) {
                    Text(
                        text = if (isBn) "হ্যাঁ, বাতিল করুন" else "Undo & Delete",
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = 720.dp)
                    .padding(vertical = 16.dp)
                    .testTag("return_voucher_detail_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isReplace) appColors.bottomBarSelectedPill else appColors.lightRedTint,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isReplace) Icons.Default.SwapHoriz else Icons.Default.AssignmentReturn,
                                        contentDescription = null,
                                        tint = if (isReplace) appColors.navyPrimary else appColors.dangerAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isReplace) {
                                        if (isBn) "বদল / প্রতিস্থাপন ভাউচার" else "Exchange Voucher"
                                    } else {
                                        if (isBn) "ফেরত ভাউচার" else "Return Voucher"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = "#$voucherNo",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.navyPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(onClick = onDismissRequest) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }

                    if (justCreated) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightGreenTint,
                            border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isBn) {
                                    "ভাউচার সংরক্ষিত হয়েছে এবং স্টক ও হিসাব আপডেট হয়েছে।"
                                } else {
                                    "Voucher saved! Stock, settlement & records updated."
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.successGreen,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Metadata card
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                VoucherMetaRow(
                                    label = if (isBn) "মূল বিল:" else "Ref Bill:",
                                    value = BengaliReceiptTranslator.formatBillNumber(saleReturn.saleId)
                                )
                                VoucherMetaRow(
                                    label = if (isBn) "তারিখ ও সময়:" else "Date & Time:",
                                    value = dateStr
                                )
                                VoucherMetaRow(
                                    label = if (isBn) "গ্রাহক:" else "Customer:",
                                    value = saleReturn.customerName.ifBlank { "Walk-in Customer" }
                                )
                                VoucherMetaRow(
                                    label = if (isBn) "নিষ্পত্তির মাধ্যম:" else "Settlement Mode:",
                                    value = saleReturn.paymentMode.ifBlank { "CASH" }
                                )
                                if (saleReturn.staffName.isNotBlank()) {
                                    VoucherMetaRow(
                                        label = if (isBn) "কর্মী:" else "Processed By:",
                                        value = saleReturn.staffName
                                    )
                                }
                                if (saleReturn.note.isNotBlank()) {
                                    VoucherMetaRow(
                                        label = if (isBn) "নোট / কারণ:" else "Note / Reason:",
                                        value = saleReturn.note
                                    )
                                }
                            }
                        }

                        // Returned items section
                        if (returnedItems.isNotEmpty()) {
                            Text(
                                text = if (isBn) "ফেরত আইটেম (স্টকে যোগ হয়েছে):" else "Returned Items (Restocked):",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.dangerAccent
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(1.dp, appColors.returnBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    returnedItems.forEachIndexed { idx, item ->
                                        val name = if (isBn) item.productNameBn.ifBlank { item.productNameEn } else item.productNameEn.ifBlank { item.productNameBn }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = appColors.textPrimary)
                                                Text(
                                                    text = "${ReturnExchangeCalculator.formatQuantity(item.quantity, item.unitType)} × ₹${"%.2f".format(item.unitPrice)}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                            Text(
                                                text = "₹${"%.2f".format(item.subtotal)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = appColors.dangerAccent
                                            )
                                        }
                                        if (idx < returnedItems.lastIndex) {
                                            HorizontalDivider(color = appColors.divider)
                                        }
                                    }
                                }
                            }
                        }

                        // Replacement items section
                        if (replacementItems.isNotEmpty()) {
                            Text(
                                text = if (isBn) "প্রতিস্থাপন আইটেম (স্টক থেকে কমানো হয়েছে):" else "Replacement Items (Issued):",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.navyPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    replacementItems.forEachIndexed { idx, item ->
                                        val name = if (isBn) item.productNameBn.ifBlank { item.productNameEn } else item.productNameEn.ifBlank { item.productNameBn }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = appColors.textPrimary)
                                                Text(
                                                    text = "${ReturnExchangeCalculator.formatQuantity(item.quantity, item.unitType)} × ₹${"%.2f".format(item.unitPrice)}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                            Text(
                                                text = "₹${"%.2f".format(item.subtotal)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = appColors.navyPrimary
                                            )
                                        }
                                        if (idx < replacementItems.lastIndex) {
                                            HorizontalDivider(color = appColors.divider)
                                        }
                                    }
                                }
                            }
                        }

                        // Financial Settlement Card
                        val summaryBg = when {
                            settlement.isCollectFromCustomer -> appColors.lightGreenTint
                            settlement.isRefundToCustomer -> appColors.lightRedTint
                            else -> appColors.elevatedSurface
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = summaryBg,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isBn) "মোট ফেরত মূল্য:" else "Returned Value:", fontSize = 12.sp, color = appColors.textSecondary)
                                    Text("₹${"%.2f".format(returnedTotal)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                }
                                if (isReplace) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(if (isBn) "প্রতিস্থাপন মূল্য:" else "Replacement Value:", fontSize = 12.sp, color = appColors.textSecondary)
                                        Text("₹${"%.2f".format(replacementTotal)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                    }
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = appColors.divider)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val netLabel = when {
                                        settlement.isCollectFromCustomer -> if (isBn) "অতিরিক্ত আদায় (${saleReturn.paymentMode})" else "Extra Collected (${saleReturn.paymentMode})"
                                        settlement.isRefundToCustomer -> if (isBn) "মোট ফেরত (${saleReturn.paymentMode})" else "Total Refunded (${saleReturn.paymentMode})"
                                        else -> if (isBn) "সমমূল্য বিনিময়" else "Even Exchange"
                                    }
                                    val netAmount = when {
                                        settlement.isCollectFromCustomer -> "+₹${"%.2f".format(settlement.netDelta)}"
                                        settlement.isRefundToCustomer -> "-₹${"%.2f".format(abs(settlement.netDelta))}"
                                        else -> "₹0.00"
                                    }
                                    val netColor = when {
                                        settlement.isCollectFromCustomer -> appColors.successGreen
                                        settlement.isRefundToCustomer -> appColors.dangerAccent
                                        else -> appColors.navyPrimary
                                    }
                                    Text(netLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                    Text(netAmount, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = netColor)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Action Buttons: Print PDF + Share / WhatsApp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                ReturnVoucherPrinter.printVoucherPdf(
                                    context = context,
                                    saleReturn = saleReturn,
                                    items = returnItems,
                                    isBn = isBn
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = appColors.primaryButtonBg),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("print_return_voucher_button")
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "প্রিন্ট / PDF" else "Print / PDF",
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(12.sp)
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (customerPhone.isNotBlank()) {
                                    ReturnVoucherPrinter.shareVoucherWhatsApp(
                                        context = context,
                                        phone = customerPhone,
                                        saleReturn = saleReturn,
                                        items = returnItems,
                                        isBn = isBn
                                    )
                                } else {
                                    ReturnVoucherPrinter.shareVoucherText(
                                        context = context,
                                        saleReturn = saleReturn,
                                        items = returnItems,
                                        isBn = isBn
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("share_return_voucher_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (customerPhone.isNotBlank()) {
                                    if (isBn) "হোয়াটসঅ্যাপ" else "WhatsApp"
                                } else {
                                    if (isBn) "শেয়ার" else "Share"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(12.sp)
                            )
                        }
                    }

                    if (onDeleteReturn != null && canDeleteReturn) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("delete_return_voucher_button")
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "ভাউচার বাতিল / মুছুন (রিভার্স)" else "Undo / Delete Voucher",
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(12.5.sp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoucherMetaRow(label: String, value: String) {
    val appColors = MaterialTheme.appColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(text = label, fontSize = 11.5.sp, color = appColors.textSecondary)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = appColors.textPrimary
        )
    }
}
