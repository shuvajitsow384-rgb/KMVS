package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.ThemeSuccessGreen
import com.example.util.BengaliReceiptTranslator
import com.example.util.QrCodeGenerator
import com.example.util.ReceiptStoreProfile
import com.example.util.ReceiptTotals
import com.example.util.ThermalPrintingService.ThermalUpiQrBlock
import kotlin.math.abs

@Composable
fun ReceiptPaperCard(
    sale: Sale,
    items: List<SaleItem>,
    billNo: String,
    formattedDateTime: String,
    customerName: String,
    headerLines: List<String>,
    totals: ReceiptTotals,
    upiQrBlock: ThermalUpiQrBlock?,
    isBn: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .testTag("receipt_paper_card")
    ) {
        // Top serrated paper edge
        SerratedPaperEdge(isTop = true)

        Surface(
            color = Color.White,
            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                // 1. Store Header
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    headerLines.forEachIndexed { idx, line ->
                        Text(
                            text = line,
                            fontWeight = if (idx == 0) FontWeight.ExtraBold else FontWeight.Normal,
                            fontSize = if (idx == 0) 17.sp else 11.5.sp,
                            color = if (idx == 0) Color(0xFF0F172A) else Color(0xFF475569),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                DashedReceiptDivider()
                Spacer(modifier = Modifier.height(4.dp))

                // 2. Bill Number (48dp touch target copy button) & Date/Time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "${BengaliReceiptTranslator.billNoLabel(isBn)} $billNo",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("receipt_bill_number")
                        )
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Bill Number", billNo))
                                Toast.makeText(
                                    context,
                                    if (isBn) "$billNo কপি করা হয়েছে" else "Copied $billNo",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("copy_bill_number_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = if (isBn) "বিল নম্বর কপি করুন" else "Copy Bill Number",
                                tint = ThemeNavyPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = formattedDateTime,
                        fontSize = 11.5.sp,
                        color = Color(0xFF475569),
                        textAlign = TextAlign.End
                    )
                }

                // 3. Customer Name
                Text(
                    text = "${BengaliReceiptTranslator.customerLabel(isBn)} $customerName",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF1E293B)
                )

                val onlineOrderLabel = remember(sale.notes) {
                    com.example.util.OnlineOrderSaleHelper.extractOnlineOrderLabel(sale)
                }
                if (onlineOrderLabel != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = onlineOrderLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1D4ED8),
                        modifier = Modifier.testTag("receipt_online_order_label")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                DashedReceiptDivider()
                Spacer(modifier = Modifier.height(6.dp))

                // 4. Items Table Header
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFF8FAFC),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = BengaliReceiptTranslator.itemCol(isBn),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF475569),
                            modifier = Modifier.weight(2.0f)
                        )
                        Text(
                            text = BengaliReceiptTranslator.qtyCol(isBn),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF475569),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.1f)
                        )
                        Text(
                            text = BengaliReceiptTranslator.rateCol(isBn),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF475569),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.0f)
                        )
                        Text(
                            text = BengaliReceiptTranslator.totalCol(isBn),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF475569),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Item Rows
                items.forEachIndexed { idx, item ->
                    val name = BengaliReceiptTranslator.getItemName(item, isBn)
                    val qtyWithUnit = BengaliReceiptTranslator.formatQuantityWithUnit(item.quantity, item.unitType, isBn)
                    val rateStr = BengaliReceiptTranslator.formatCurrency(item.unitPrice, isBn)
                    val totalStr = BengaliReceiptTranslator.formatCurrency(item.subtotal, isBn)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = name,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF0F172A),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(2.0f)
                        )
                        Text(
                            text = qtyWithUnit,
                            fontSize = 11.5.sp,
                            color = Color(0xFF334155),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.1f)
                        )
                        Text(
                            text = rateStr,
                            fontSize = 11.5.sp,
                            color = Color(0xFF334155),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.0f)
                        )
                        Text(
                            text = totalStr,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0F172A),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.1f)
                        )
                    }
                    if (idx < items.lastIndex) {
                        HorizontalDivider(color = Color(0xFFF1F5F9))
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                DashedReceiptDivider()
                Spacer(modifier = Modifier.height(6.dp))

                // 5. Decluttered Totals (hide zero-value Discount, Round off, zero Received on credit, zero Previous due, zero Change)
                ReceiptTotalRow(
                    label = BengaliReceiptTranslator.subtotalLabel(isBn),
                    value = BengaliReceiptTranslator.formatCurrency(totals.subtotal, isBn)
                )
                if (abs(totals.discount) > 0.005) {
                    ReceiptTotalRow(
                        label = BengaliReceiptTranslator.discountLabel(sale, isBn),
                        value = BengaliReceiptTranslator.formatDiscount(totals.discount, isBn),
                        valueColor = Color(0xFFDC2626)
                    )
                }
                if (totals.deliveryCharge > 0.005) {
                    ReceiptTotalRow(
                        label = BengaliReceiptTranslator.deliveryChargeLabel(isBn),
                        value = BengaliReceiptTranslator.formatCurrency(totals.deliveryCharge, isBn)
                    )
                }
                if (abs(totals.roundOff) > 0.005) {
                    ReceiptTotalRow(
                        label = BengaliReceiptTranslator.roundOffLabel(isBn),
                        value = BengaliReceiptTranslator.formatSignedCurrency(totals.roundOff, isBn)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                ReceiptTotalRow(
                    label = BengaliReceiptTranslator.netTotalLabel(isBn),
                    value = BengaliReceiptTranslator.formatCurrency(totals.netTotal, isBn),
                    isBold = true,
                    fontSize = 15.sp,
                    valueColor = Color(0xFF0F172A)
                )
                Spacer(modifier = Modifier.height(2.dp))

                if (!totals.showKhataBlock) {
                    ReceiptTotalRow(
                        label = BengaliReceiptTranslator.cashReceivedLabel(isBn),
                        value = BengaliReceiptTranslator.formatCurrency(totals.received, isBn)
                    )
                    if (totals.change > 0.005) {
                        ReceiptTotalRow(
                            label = BengaliReceiptTranslator.changeLabel(isBn),
                            value = BengaliReceiptTranslator.formatCurrency(totals.change, isBn),
                            isBold = true,
                            fontSize = 13.5.sp,
                            valueColor = Color(0xFF15803D)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = BengaliReceiptTranslator.paymentModeLabel(isBn),
                        fontSize = 12.5.sp,
                        color = Color(0xFF475569)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (totals.isCreditOrDue) Color(0xFFFEF2F2) else Color(0xFFF0FDF4),
                        border = BorderStroke(
                            1.dp,
                            if (totals.isCreditOrDue) Color(0xFFFECACA) else Color(0xFFBBF7D0)
                        )
                    ) {
                        Text(
                            text = BengaliReceiptTranslator.translatePaymentMode(sale.paymentMode, isBn),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (totals.isCreditOrDue) Color(0xFFB91C1C) else Color(0xFF166534),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (totals.showKhataBlock) {
                    Spacer(modifier = Modifier.height(4.dp))
                    BengaliReceiptTranslator.buildKhataReceiptRows(
                        totals = totals,
                        isBengali = isBn,
                        withColon = true
                    ).forEach { row ->
                        ReceiptTotalRow(
                            label = row.label,
                            value = row.value,
                            isBold = row.isBold,
                            valueColor = when {
                                row.isHighlightDeposit -> Color(0xFF15803D)
                                row.isHighlightDue -> Color(0xFFB91C1C)
                                else -> Color(0xFF1E293B)
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                DashedReceiptDivider()
                Spacer(modifier = Modifier.height(8.dp))

                // 6. Dynamic UPI Payment QR Panel (Scan-only, UPI & Credit bills only)
                if (upiQrBlock != null) {
                    val qrBitmap = remember(upiQrBlock.upiUrl) {
                        QrCodeGenerator.generateBitmap(
                            text = upiQrBlock.upiUrl,
                            pixelSize = 320,
                            quietZone = 4,
                            minCellPx = 4
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receipt_modal_upi_qr_block")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Prominent Pay amount badge
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFFDCFCE7),
                                border = BorderStroke(1.dp, Color(0xFF86EFAC)),
                                modifier = Modifier.testTag("receipt_upi_pay_badge")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QrCode2,
                                        contentDescription = null,
                                        tint = ThemeSuccessGreen,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = upiQrBlock.payAmountLine,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF166534)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = upiQrBlock.caption,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF334155),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "${upiQrBlock.payAmountLine} — ${upiQrBlock.caption}",
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(152.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = upiQrBlock.upiIdLine,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF475569),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    DashedReceiptDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // 7. Thank-you line
                Text(
                    text = BengaliReceiptTranslator.footerMessage(isBn),
                    fontSize = 12.5.sp,
                    fontStyle = FontStyle.Italic,
                    color = Color(0xFF475569),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Bottom serrated paper edge
        SerratedPaperEdge(isTop = false)
    }
}

@Composable
private fun ReceiptTotalRow(
    label: String,
    value: String,
    isBold: Boolean = false,
    fontSize: TextUnit = 12.5.sp,
    valueColor: Color = Color(0xFF1E293B)
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = fontSize,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = if (isBold) Color(0xFF0F172A) else Color(0xFF475569),
            modifier = Modifier.alignByBaseline()
        )
        Text(
            text = value,
            fontSize = fontSize,
            fontWeight = if (isBold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor,
            modifier = Modifier.alignByBaseline()
        )
    }
}

@Composable
private fun DashedReceiptDivider(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
    ) {
        drawLine(
            color = Color(0xFFCBD5E1),
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        )
    }
}

@Composable
private fun SerratedPaperEdge(isTop: Boolean) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
    ) {
        val toothWidth = 14.dp.toPx()
        val w = size.width
        val h = size.height
        val count = maxOf(1, (w / toothWidth).toInt())
        val step = w / count

        val fillPath = Path().apply {
            if (isTop) {
                moveTo(0f, h)
                for (i in 0 until count) {
                    val x0 = i * step
                    lineTo(x0 + step / 2f, 0f)
                    lineTo(x0 + step, h)
                }
                close()
            } else {
                moveTo(0f, 0f)
                for (i in 0 until count) {
                    val x0 = i * step
                    lineTo(x0 + step / 2f, h)
                    lineTo(x0 + step, 0f)
                }
                close()
            }
        }
        drawPath(path = fillPath, color = Color.White)

        val strokePath = Path().apply {
            if (isTop) {
                moveTo(0f, h)
                for (i in 0 until count) {
                    val x0 = i * step
                    lineTo(x0 + step / 2f, 0f)
                    lineTo(x0 + step, h)
                }
            } else {
                moveTo(0f, 0f)
                for (i in 0 until count) {
                    val x0 = i * step
                    lineTo(x0 + step / 2f, h)
                    lineTo(x0 + step, 0f)
                }
            }
        }
        drawPath(
            path = strokePath,
            color = Color(0xFFE2E8F0),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}
