package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.appColors
import com.example.util.PosKhataBreakdown
import com.example.util.PosKhataBreakdownCalculator

/**
 * Compact live "Khata Summary" breakdown card displayed directly under the Customer / Paid row
 * on the POS Bill screen (phone & tablet) whenever a customer is selected, across ALL payment tabs
 * (Cash, UPI, Credit).
 */
@Composable
fun PosKhataSummaryCard(
    breakdown: PosKhataBreakdown,
    isBn: Boolean,
    onToggleDepositExtraToKhata: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val dueValueColor = if (breakdown.hasNewDue) appColors.dangerAccent else appColors.successGreen
    val containerColor = if (breakdown.hasNewDue) {
        appColors.lightRedTint.copy(alpha = 0.45f)
    } else {
        appColors.lightGreenTint.copy(alpha = 0.55f)
    }
    val borderColor = dueValueColor.copy(alpha = 0.30f)
    val subLine = PosKhataBreakdownCalculator.formatSubLine(breakdown, isBn)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("pos_khata_summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (breakdown.showPreviousDueRow) {
                KhataBreakdownRow(
                    label = if (isBn) "আগের বকেয়া" else "Previous due",
                    amountText = "₹${PosKhataBreakdownCalculator.formatAmount(breakdown.previousDue)}",
                    labelColor = appColors.textSecondary,
                    valueColor = appColors.textPrimary,
                    rowTag = "pos_khata_row_previous_due"
                )
            }

            KhataBreakdownRow(
                label = if (isBn) "+ আজকের বিল" else "+ This bill",
                amountText = "₹${PosKhataBreakdownCalculator.formatAmount(breakdown.netPayable)}",
                labelColor = appColors.textSecondary,
                valueColor = appColors.textPrimary,
                rowTag = "pos_khata_row_this_bill"
            )

            KhataBreakdownRow(
                label = if (isBn) "− এখন জমা" else "− Paid now",
                amountText = "₹${PosKhataBreakdownCalculator.formatAmount(breakdown.paidNow)}",
                labelColor = appColors.textSecondary,
                valueColor = if (breakdown.paidNow > 0.005) appColors.successGreen else appColors.textPrimary,
                rowTag = "pos_khata_row_paid_now"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                thickness = 1.dp,
                color = borderColor
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pos_khata_row_new_total_due"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "মোট নতুন বকেয়া" else "New total due",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "₹${PosKhataBreakdownCalculator.formatAmount(breakdown.newTotalDue)}",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = dueValueColor,
                    maxLines = 1
                )
            }

            if (subLine != null || breakdown.hasExcess) {
                Spacer(modifier = Modifier.height(1.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (subLine != null) {
                        Text(
                            text = subLine,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (breakdown.oldDueCleared > 0.005 || breakdown.isOverpayWithNoPreviousDue) {
                                appColors.successGreen
                            } else {
                                appColors.textSecondary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pos_khata_subline")
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    if (breakdown.hasExcess) {
                        Spacer(modifier = Modifier.width(6.dp))
                        val isOn = breakdown.depositExtraToKhata
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isOn) appColors.successGreen.copy(alpha = 0.16f) else appColors.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isOn) appColors.successGreen else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .clickable { onToggleDepositExtraToKhata(!isOn) }
                                .testTag("pos_deposit_extra_switch")
                        ) {
                            Text(
                                text = when {
                                    isOn && isBn -> "✓ খাতায় জমা"
                                    isOn -> "✓ To Khata"
                                    isBn -> "ফেরত দিন"
                                    else -> "Return Cash"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isOn) appColors.successGreen else appColors.textSecondary,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KhataBreakdownRow(
    label: String,
    amountText: String,
    labelColor: Color,
    valueColor: Color,
    rowTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = amountText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1
        )
    }
}
