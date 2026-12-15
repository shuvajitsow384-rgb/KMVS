package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.ui.theme.appColors
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillReturnAdjustment
import com.example.util.BillReturnStatus
import com.example.util.OnlineOrderSaleHelper
import com.example.util.PnlCalculations
import com.example.util.ReturnExchangeCalculator
import com.example.util.SalesHistoryHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SalesHistoryDetailPane(
    sale: Sale,
    items: List<SaleItem>,
    productMap: Map<String, Product>,
    customerPhone: String,
    isSuspectedDuplicate: Boolean,
    canDeleteSales: Boolean,
    canProcessReturn: Boolean,
    isBn: Boolean,
    dateFormat: SimpleDateFormat,
    billAdjustment: BillReturnAdjustment? = null,
    returnsForSale: List<SaleReturn> = emptyList(),
    returnItemsByReturnId: Map<String, List<ReturnItem>> = emptyMap(),
    onInspectReturnVoucher: ((SaleReturn, List<ReturnItem>) -> Unit)? = null,
    onThermalPrint: () -> Unit,
    onReceiptPreview: () -> Unit,
    onPdfPrint: () -> Unit,
    onWhatsAppShare: () -> Unit,
    onShareGeneric: () -> Unit,
    onReturnRequest: () -> Unit,
    onDeleteRequest: () -> Unit,
    onDismissDuplicate: () -> Unit = {}
) {
    val context = LocalContext.current
    val billRevenue = PnlCalculations.resolveSaleRevenue(sale)
    val billCost = remember(items, productMap) {
        items.sumOf { PnlCalculations.resolveSaleItemCost(it, productMap) }
    }
    val billProfit = remember(sale, items, productMap) {
        PnlCalculations.calculateBillProfit(sale, items, productMap)
    }
    val hasReturnAdj = billAdjustment != null && billAdjustment.status != BillReturnStatus.NONE
    val displayRevenue = billAdjustment?.effectiveRevenue ?: billRevenue
    val displayProfit = billAdjustment?.effectiveProfit ?: billProfit
    val displayCost = ReturnExchangeCalculator.round2(billCost + (billAdjustment?.netCogsDelta ?: 0.0))
    val marginPct = if (displayRevenue > 0.005) (displayProfit / displayRevenue) * 100.0 else 0.0
    val totalUnits = remember(items) { items.sumOf { it.quantity } }
    val formattedDate = remember(sale.datetime, dateFormat) {
        dateFormat.format(Date(sale.datetime))
            .replace("AM", "am")
            .replace("PM", "pm")
    }
    val customerName = sale.customerName.ifBlank {
        if (isBn) "খুচরা ক্রেতা" else "Walk-in Customer"
    }
    val billNo = remember(sale.id) { BengaliReceiptTranslator.formatBillNumber(sale.id) }
    val staffLabel = sale.staffName.ifBlank { sale.staffId }
    val onlineOrderLabel = remember(sale) { OnlineOrderSaleHelper.extractOnlineOrderLabel(sale) }

    val grossSubtotal = remember(sale.totalAmount, items) {
        if (sale.totalAmount > 0.0) {
            sale.totalAmount
        } else {
            items.sumOf { if (it.subtotal > 0.0) it.subtotal else it.unitPrice * it.quantity }
        }
    }
    val roundOff = remember(grossSubtotal, sale.discount, billRevenue) {
        SalesHistoryHelper.calculateBillRoundOff(
            grossSubtotal = grossSubtotal,
            discount = sale.discount,
            finalBillAmount = billRevenue
        )
    }

    val appColors = MaterialTheme.appColors

    Column(modifier = Modifier.fillMaxSize()) {
        // Sticky Customer & Bill Header Strip (always visible while scrolling)
        Surface(
            color = appColors.cardSurface,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sales_history_sticky_header")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = appColors.infoTint,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = appColors.infoAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = customerName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    color = appColors.navyPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                PaymentModeChip(paymentMode = sale.paymentMode)
                                if (hasReturnAdj && billAdjustment != null) {
                                    val (badgeLabel, badgeBg, badgeFg) = when (billAdjustment.status) {
                                        BillReturnStatus.RETURNED -> Triple(
                                            if (isBn) "ফেরত" else "RETURNED",
                                            appColors.lightRedTint,
                                            appColors.dangerAccent
                                        )
                                        BillReturnStatus.PARTIAL -> Triple(
                                            if (isBn) "আংশিক ফেরত" else "PARTIAL",
                                            appColors.lightGoldTint,
                                            appColors.accentGold
                                        )
                                        BillReturnStatus.EXCHANGED -> Triple(
                                            if (isBn) "বদল" else "EXCHANGED",
                                            appColors.infoTint,
                                            appColors.infoAccent
                                        )
                                        BillReturnStatus.NONE -> Triple("", Color.Transparent, Color.Transparent)
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = badgeBg
                                    ) {
                                        Text(
                                            text = badgeLabel,
                                            color = badgeFg,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = formattedDate,
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = PnlCalculations.formatInr(displayRevenue),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = if (billAdjustment?.status == BillReturnStatus.RETURNED) appColors.textSecondary else appColors.navyPrimary,
                            modifier = Modifier.testTag("sales_history_sticky_total")
                        )
                        if (hasReturnAdj) {
                            Text(
                                text = "${if (isBn) "মূল বিল" else "Orig"}: ${PnlCalculations.formatInr(billRevenue)}",
                                fontSize = 10.sp,
                                color = appColors.textMuted
                            )
                        }
                        Text(
                            text = "${if (isBn) "লাভ" else "Profit"}: ${PnlCalculations.formatInr(displayProfit)} (${String.format(Locale.US, "%.1f", marginPct)}%)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (displayProfit < -0.005) appColors.dangerAccent else appColors.successGreen
                        )
                    }
                }

                // Compact metadata badges: Bill No (copyable), Phone, Staff, Online Order
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText("Bill Number", billNo))
                                Toast.makeText(
                                    context,
                                    if (isBn) "বিল নং কপি হয়েছে" else "Copied $billNo",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .testTag("sales_history_copy_bill_no")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${if (isBn) "বিল" else "Bill"} $billNo",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = if (isBn) "বিল নং কপি করুন" else "Copy Bill Number",
                                tint = appColors.navyPrimary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }

                    if (customerPhone.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Phone,
                                    contentDescription = null,
                                    tint = appColors.textSecondary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = customerPhone,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    }

                    if (staffLabel.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Text(
                                text = "${if (isBn) "কর্মী" else "Staff"}: $staffLabel",
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (onlineOrderLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.infoTint,
                            border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("sales_history_detail_online_order_badge")
                        ) {
                            Text(
                                text = onlineOrderLabel,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.infoAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = appColors.cardBorder, thickness = 1.dp)

        // Scrollable Bill Summary & Items Sold (reset scroll per selected bill)
        key(sale.id) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Optional Duplicate Warning Banner (no Delete button here; Delete stays in bottom action dock)
                if (isSuspectedDuplicate) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = appColors.lightGoldTint,
                        border = BorderStroke(1.dp, appColors.warningAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sales_history_duplicate_banner")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = appColors.warningAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isBn) "সম্ভাব্য ডুপ্লিকেট বিল" else "Possible Duplicate Bill",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = appColors.warningAccent
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "একই ডিভাইস ও কর্মীর ৫ সেকেন্ডের মধ্যে হুবহু একই পণ্য, মোট টাকা ও পেমেন্টের আরেকটি বিল পাওয়া গেছে। মুছতে চাইলে নিচের Delete বাটন ব্যবহার করুন।"
                                        } else {
                                            "Another identical bill from the same device, staff, customer, payment & items was saved within 5 seconds. Use Delete below if needed."
                                        },
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = onDismissDuplicate,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, appColors.warningAccent),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = appColors.cardSurface,
                                        contentColor = appColors.navyPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sales_history_not_duplicate_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "ডুপ্লিকেট নয়" else "Not a duplicate",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Card 1: Totals & Profit Summary (with explicit Round-Off row)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isBn) "বিল ও লাভের হিসাব" else "Bill & Profit Summary",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = appColors.navyPrimary
                        )

                        DetailAmountRow(
                            label = if (isBn) "মোট মূল্য (Subtotal)" else "Gross Subtotal",
                            value = PnlCalculations.formatInr(grossSubtotal),
                            valueColor = appColors.textPrimary
                        )

                        if (sale.discount > 0.0) {
                            DetailAmountRow(
                                label = if (isBn) "ছাড় (Discount)" else "Bill Discount",
                                value = "-${PnlCalculations.formatInr(sale.discount)}",
                                valueColor = appColors.dangerAccent
                            )
                        }

                        if (abs(roundOff) >= 0.005) {
                            DetailAmountRow(
                                label = if (isBn) "রাউন্ড-অফ (Round-Off)" else "Round-Off",
                                value = SalesHistoryHelper.formatSignedRoundOff(roundOff),
                                valueColor = if (roundOff > 0.0) {
                                    if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)
                                } else {
                                    appColors.warningAccent
                                },
                                modifier = Modifier.testTag("sales_history_round_off_row")
                            )
                        }

                        DetailAmountRow(
                            label = if (isBn) "সর্বমোট বিল" else "Final Bill Amount",
                            value = PnlCalculations.formatInr(billRevenue),
                            valueColor = appColors.navyPrimary,
                            isBold = true
                        )

                        if (sale.dueAmount > 0.0) {
                            DetailAmountRow(
                                label = if (isBn) "বাকি (Khata Due)" else "Khata Credit Due",
                                value = PnlCalculations.formatInr(sale.dueAmount),
                                valueColor = appColors.dangerAccent
                            )
                        } else if (sale.receivedAmount > 0.0) {
                            DetailAmountRow(
                                label = if (isBn) "গৃহীত টাকা" else "Received Amount",
                                value = PnlCalculations.formatInr(sale.receivedAmount),
                                valueColor = appColors.textSecondary
                            )
                            val change = (sale.receivedAmount - billRevenue)
                            if (change > 0.01) {
                                DetailAmountRow(
                                    label = if (isBn) "ফেরত দেওয়া হয়েছে" else "Change Returned",
                                    value = PnlCalculations.formatInr(change),
                                    valueColor = appColors.textSecondary
                                )
                            }
                        }

                        HorizontalDivider(color = appColors.divider)

                        if (hasReturnAdj && billAdjustment != null) {
                            if (billAdjustment.returnedValue > 0.005) {
                                DetailAmountRow(
                                    label = if (isBn) "ফেরত দেওয়া হয়েছে" else "Returned Value",
                                    value = "-${PnlCalculations.formatInr(billAdjustment.returnedValue)}",
                                    valueColor = appColors.dangerAccent
                                )
                            }
                            if (billAdjustment.replacementValue > 0.005) {
                                DetailAmountRow(
                                    label = if (isBn) "প্রতিস্থাপন মূল্য" else "Replacement Value",
                                    value = "+${PnlCalculations.formatInr(billAdjustment.replacementValue)}",
                                    valueColor = appColors.infoAccent
                                )
                            }
                            DetailAmountRow(
                                label = if (isBn) "নিট সমন্বিত বিল" else "Net Adjusted Bill",
                                value = PnlCalculations.formatInr(displayRevenue),
                                valueColor = appColors.navyPrimary,
                                isBold = true
                            )
                            HorizontalDivider(color = appColors.divider)
                        }

                        DetailAmountRow(
                            label = if (isBn) "মোট কেনা খরচ (Cost)" else if (hasReturnAdj) "Net Item Cost" else "Total Item Cost",
                            value = PnlCalculations.formatInr(displayCost),
                            valueColor = appColors.textSecondary
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (displayProfit < -0.005) appColors.lightRedTint else appColors.lightGreenTint,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "নিট লাভ (Margin)" else "Net Bill Profit",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (displayProfit < -0.005) appColors.dangerAccent else appColors.successGreen
                                )
                                Text(
                                    text = "${PnlCalculations.formatInr(displayProfit)} (${String.format(Locale.US, "%.1f", marginPct)}%)",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    color = if (displayProfit < -0.005) appColors.dangerAccent else appColors.successGreen
                                )
                            }
                        }
                    }
                }

                if (returnsForSale.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, appColors.returnBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isBn) "সংযুক্ত ফেরত ও প্রতিস্থাপন (${returnsForSale.size})" else "Returns & Exchanges Applied (${returnsForSale.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = appColors.dangerAccent
                            )
                            returnsForSale.forEach { ret ->
                                val rItems = returnItemsByReturnId[ret.id].orEmpty()
                                val isReplace = ret.type.equals(ReturnExchangeCalculator.TYPE_REPLACE, ignoreCase = true) ||
                                    rItems.any { ReturnExchangeCalculator.isReplacementItem(it) }
                                val vNo = ret.voucherNumber.ifBlank { ret.id }
                                val signedText = when {
                                    ret.totalRefundAmount > 0.005 -> "-${PnlCalculations.formatInr(ret.totalRefundAmount)}"
                                    ret.totalRefundAmount < -0.005 -> "+${PnlCalculations.formatInr(abs(ret.totalRefundAmount))}"
                                    else -> "₹0.00"
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = onInspectReturnVoucher != null) {
                                            onInspectReturnVoucher?.invoke(ret, rItems)
                                        }
                                        .testTag("sales_history_linked_voucher_${ret.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "#$vNo • ${if (isReplace) "EXCHANGE" else "RETURN"}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = appColors.textPrimary
                                            )
                                            Text(
                                                text = "${dateFormat.format(Date(ret.datetime))} • ${ret.paymentMode}",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                        Text(
                                            text = signedText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = if (ret.totalRefundAmount > 0.005) appColors.dangerAccent else if (ret.totalRefundAmount < -0.005) appColors.successGreen else appColors.navyPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 2: Complete Itemized Breakdown with readable loose weights
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val unitsLabel = if (totalUnits % 1.0 == 0.0) "${totalUnits.toInt()}" else "%.2f".format(Locale.US, totalUnits)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) {
                                    "বিক্রীত পণ্যসমূহ (${items.size} আইটেম)"
                                } else {
                                    "Items Sold (${items.size} ${if (items.size == 1) "Item" else "Items"})"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = appColors.navyPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = appColors.elevatedSurface
                            ) {
                                Text(
                                    text = "$unitsLabel ${if (isBn) "ইউনিট" else "units"}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (items.isEmpty()) {
                            Text(
                                text = if (isBn) "এই বিলের বিস্তারিত আইটেম তথ্য পাওয়া যায়নি।" else "No itemized product lines found for this bill.",
                                fontSize = 12.5.sp,
                                color = appColors.textSecondary
                            )
                        } else {
                            items.forEachIndexed { index, item ->
                                val product = productMap[item.productId]
                                val primaryName = if (isBn) {
                                    item.productNameBn.ifBlank { product?.nameBn.orEmpty() }
                                        .ifBlank { item.productNameEn.ifBlank { product?.nameEn.orEmpty() } }
                                } else {
                                    item.productNameEn.ifBlank { product?.nameEn.orEmpty() }
                                        .ifBlank { item.productNameBn.ifBlank { product?.nameBn.orEmpty() } }
                                }.ifBlank { if (isBn) "পণ্য" else "Unnamed Item" }

                                val secondaryName = if (isBn) {
                                    item.productNameEn.ifBlank { product?.nameEn.orEmpty() }
                                } else {
                                    item.productNameBn.ifBlank { product?.nameBn.orEmpty() }
                                }.takeIf { it.isNotBlank() && !it.equals(primaryName, ignoreCase = true) }

                                val qtyDisplay = SalesHistoryHelper.formatItemQuantityWithReadableWeight(
                                    quantity = item.quantity,
                                    unitType = item.unitType
                                )
                                val cleanUnit = item.unitType.trim().ifBlank { "piece" }

                                val lineSubtotal = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
                                val lineCost = PnlCalculations.resolveSaleItemCost(item, productMap)
                                val lineProfit = lineSubtotal - lineCost
                                val effectiveUnitCost = if (item.quantity > 0.0) lineCost / item.quantity else item.costPrice

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("sales_history_item_row_${index}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.Top,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = appColors.navyPrimary.copy(alpha = 0.14f),
                                                    modifier = Modifier.size(22.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = "${index + 1}",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = appColors.navyPrimary
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(
                                                        text = primaryName,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.5.sp,
                                                        color = appColors.textPrimary
                                                    )
                                                    if (secondaryName != null) {
                                                        Text(
                                                            text = secondaryName,
                                                            fontSize = 11.5.sp,
                                                            color = appColors.textSecondary
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = PnlCalculations.formatInr(lineSubtotal),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.5.sp,
                                                color = appColors.navyPrimary
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 30.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "$qtyDisplay × ₹${"%.2f".format(Locale.US, item.unitPrice)}/$cleanUnit",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.textPrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${if (isBn) "লাভ" else "Profit"}: ${PnlCalculations.formatInr(lineProfit)}",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (lineProfit < -0.005) appColors.dangerAccent else appColors.successGreen
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 30.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${if (isBn) "ক্রয় দর" else "Unit Cost"}: ₹${"%.2f".format(Locale.US, effectiveUnitCost)} • ${if (isBn) "মোট খরচ" else "Cost"}: ${PnlCalculations.formatInr(lineCost)}",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (item.mrp > item.unitPrice) {
                                                val saved = (item.mrp - item.unitPrice) * item.quantity
                                                Text(
                                                    text = "MRP ₹${"%.2f".format(Locale.US, item.mrp)} (-₹${"%.2f".format(Locale.US, saved)})",
                                                    fontSize = 10.5.sp,
                                                    color = appColors.successGreen
                                                )
                                            }
                                        }

                                        if (item.variantBarcode.isNotBlank()) {
                                            Text(
                                                text = "Barcode: ${item.variantBarcode}",
                                                fontSize = 10.5.sp,
                                                color = appColors.textSecondary,
                                                modifier = Modifier.padding(start = 30.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom scroll cushion above the elevated action dock
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // Elevated Bottom Action Dock safely above system gesture/navigation bar
        SalesHistoryActionDock(
            isBn = isBn,
            hasItems = items.isNotEmpty(),
            canProcessReturn = canProcessReturn && items.isNotEmpty(),
            canDeleteSales = canDeleteSales,
            onThermalPrint = onThermalPrint,
            onReceiptPreview = onReceiptPreview,
            onPdfPrint = onPdfPrint,
            onWhatsAppShare = onWhatsAppShare,
            onShareGeneric = onShareGeneric,
            onReturnRequest = onReturnRequest,
            onDeleteRequest = onDeleteRequest
        )
    }
}

@Composable
private fun SalesHistoryActionDock(
    isBn: Boolean,
    hasItems: Boolean,
    canProcessReturn: Boolean,
    canDeleteSales: Boolean,
    onThermalPrint: () -> Unit,
    onReceiptPreview: () -> Unit,
    onPdfPrint: () -> Unit,
    onWhatsAppShare: () -> Unit,
    onShareGeneric: () -> Unit,
    onReturnRequest: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isDark = appColors.isDark
    val safeBottomInsets = WindowInsets.safeDrawing
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.mandatorySystemGestures)

    val previewBg = if (isDark) Color(0xFF1E1B4B) else Color(0xFFEEF2FF)
    val previewFg = if (isDark) Color(0xFFA5B4FC) else Color(0xFF4338CA)
    val previewBorder = if (isDark) Color(0xFF4338CA) else Color(0xFFC7D2FE)

    val pdfBg = appColors.infoTint
    val pdfFg = appColors.infoAccent
    val pdfBorder = if (isDark) Color(0xFF1D4ED8) else Color(0xFFBFDBFE)

    val waBg = appColors.lightGreenTint
    val waFg = appColors.successGreen
    val waBorder = if (isDark) Color(0xFF15803D) else Color(0xFFA7F3D0)

    val shareBg = if (isDark) Color(0xFF112A2A) else Color(0xFFF0FDFA)
    val shareFg = if (isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)
    val shareBorder = if (isDark) Color(0xFF0F766E) else Color(0xFF99F6E4)

    val returnBg = appColors.lightGoldTint
    val returnFg = appColors.warningAccent
    val returnBorder = if (isDark) Color(0xFFB45309) else Color(0xFFFDE68A)

    val deleteBg = appColors.lightRedTint
    val deleteFg = appColors.dangerAccent
    val deleteBorder = if (isDark) Color(0xFF991B1B) else Color(0xFFFCA5A5)

    Surface(
        color = appColors.cardSurface,
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sales_history_action_dock")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = appColors.cardBorder, thickness = 1.dp)

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        safeBottomInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)
            ) {
                val isWideDock = maxWidth >= 500.dp

                if (isWideDock) {
                    // Tablet / Wide Pane: Single spacious icon-above-label row with separated Delete
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DockActionTile(
                            icon = Icons.Default.Print,
                            label = if (isBn) "প্রিন্ট" else "Print",
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White,
                            borderColor = appColors.primaryButtonBg,
                            enabled = hasItems,
                            testTag = "sales_history_thermal_button",
                            onClick = onThermalPrint,
                            modifier = Modifier.weight(1.15f)
                        )
                        DockActionTile(
                            icon = Icons.Default.Visibility,
                            label = if (isBn) "প্রিভিউ" else "Preview",
                            containerColor = previewBg,
                            contentColor = previewFg,
                            borderColor = previewBorder,
                            enabled = hasItems,
                            testTag = "sales_history_preview_button",
                            onClick = onReceiptPreview,
                            modifier = Modifier.weight(1f)
                        )
                        DockActionTile(
                            icon = Icons.Default.PictureAsPdf,
                            label = if (isBn) "পিডিএফ" else "PDF",
                            containerColor = pdfBg,
                            contentColor = pdfFg,
                            borderColor = pdfBorder,
                            enabled = true,
                            testTag = "sales_history_pdf_button",
                            onClick = onPdfPrint,
                            modifier = Modifier.weight(1f)
                        )
                        DockActionTile(
                            icon = Icons.Default.Chat,
                            label = "WhatsApp",
                            containerColor = waBg,
                            contentColor = waFg,
                            borderColor = waBorder,
                            enabled = true,
                            testTag = "sales_history_whatsapp_button",
                            onClick = onWhatsAppShare,
                            modifier = Modifier.weight(1.08f)
                        )
                        DockActionTile(
                            icon = Icons.Default.Share,
                            label = if (isBn) "শেয়ার" else "Share",
                            containerColor = shareBg,
                            contentColor = shareFg,
                            borderColor = shareBorder,
                            enabled = true,
                            testTag = "sales_history_share_button",
                            onClick = onShareGeneric,
                            modifier = Modifier.weight(1f)
                        )
                        if (canProcessReturn) {
                            DockActionTile(
                                icon = Icons.AutoMirrored.Filled.Undo,
                                label = if (isBn) "ফেরত" else "Return",
                                containerColor = returnBg,
                                contentColor = returnFg,
                                borderColor = returnBorder,
                                enabled = true,
                                testTag = "sales_history_return_button",
                                onClick = onReturnRequest,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (canDeleteSales) {
                            VerticalDivider(
                                color = appColors.cardBorder,
                                thickness = 1.dp,
                                modifier = Modifier
                                    .height(42.dp)
                                    .padding(horizontal = 2.dp)
                            )
                            DockActionTile(
                                icon = Icons.Default.DeleteOutline,
                                label = if (isBn) "মুছুন" else "Delete",
                                containerColor = deleteBg,
                                contentColor = deleteFg,
                                borderColor = deleteBorder,
                                enabled = true,
                                testTag = "sales_history_delete_button",
                                onClick = onDeleteRequest,
                                modifier = Modifier.weight(0.95f)
                            )
                        }
                    }
                } else {
                    // Compact Phone: Balanced 2-row icon-above-label grid
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DockActionTile(
                                icon = Icons.Default.Print,
                                label = if (isBn) "প্রিন্ট" else "Print",
                                containerColor = appColors.primaryButtonBg,
                                contentColor = Color.White,
                                borderColor = appColors.primaryButtonBg,
                                enabled = hasItems,
                                testTag = "sales_history_thermal_button",
                                onClick = onThermalPrint,
                                modifier = Modifier.weight(1f)
                            )
                            DockActionTile(
                                icon = Icons.Default.Visibility,
                                label = if (isBn) "প্রিভিউ" else "Preview",
                                containerColor = previewBg,
                                contentColor = previewFg,
                                borderColor = previewBorder,
                                enabled = hasItems,
                                testTag = "sales_history_preview_button",
                                onClick = onReceiptPreview,
                                modifier = Modifier.weight(1f)
                            )
                            DockActionTile(
                                icon = Icons.Default.PictureAsPdf,
                                label = if (isBn) "পিডিএফ" else "PDF",
                                containerColor = pdfBg,
                                contentColor = pdfFg,
                                borderColor = pdfBorder,
                                enabled = true,
                                testTag = "sales_history_pdf_button",
                                onClick = onPdfPrint,
                                modifier = Modifier.weight(1f)
                            )
                            DockActionTile(
                                icon = Icons.Default.Chat,
                                label = "WhatsApp",
                                containerColor = waBg,
                                contentColor = waFg,
                                borderColor = waBorder,
                                enabled = true,
                                testTag = "sales_history_whatsapp_button",
                                onClick = onWhatsAppShare,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DockActionTile(
                                icon = Icons.Default.Share,
                                label = if (isBn) "শেয়ার" else "Share",
                                containerColor = shareBg,
                                contentColor = shareFg,
                                borderColor = shareBorder,
                                enabled = true,
                                testTag = "sales_history_share_button",
                                onClick = onShareGeneric,
                                modifier = Modifier.weight(1f)
                            )
                            if (canProcessReturn) {
                                DockActionTile(
                                    icon = Icons.AutoMirrored.Filled.Undo,
                                    label = if (isBn) "ফেরত" else "Return",
                                    containerColor = returnBg,
                                    contentColor = returnFg,
                                    borderColor = returnBorder,
                                    enabled = true,
                                    testTag = "sales_history_return_button",
                                    onClick = onReturnRequest,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (canDeleteSales) {
                                VerticalDivider(
                                    color = appColors.cardBorder,
                                    thickness = 1.dp,
                                    modifier = Modifier
                                        .height(38.dp)
                                        .padding(horizontal = 2.dp)
                                )
                                DockActionTile(
                                    icon = Icons.Default.DeleteOutline,
                                    label = if (isBn) "মুছুন" else "Delete",
                                    containerColor = deleteBg,
                                    contentColor = deleteFg,
                                    borderColor = deleteBorder,
                                    enabled = true,
                                    testTag = "sales_history_delete_button",
                                    onClick = onDeleteRequest,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockActionTile(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alpha = if (enabled) 1f else 0.45f
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor.copy(alpha = alpha),
        border = BorderStroke(1.dp, borderColor.copy(alpha = alpha)),
        modifier = modifier
            .heightIn(min = 58.dp)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor.copy(alpha = alpha),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor.copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DetailAmountRow(
    label: String,
    value: String,
    valueColor: Color,
    isBold: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = if (isBold) MaterialTheme.appColors.navyPrimary else MaterialTheme.appColors.textSecondary
        )
        Text(
            text = value,
            fontSize = if (isBold) 15.sp else 13.sp,
            fontWeight = if (isBold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}
