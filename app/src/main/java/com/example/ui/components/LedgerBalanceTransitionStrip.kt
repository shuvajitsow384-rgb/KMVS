package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.appColors
import com.example.utils.LedgerBalanceSnapshot
import java.util.Locale
import kotlin.math.abs

enum class RunningBalanceStatus {
    DUE,
    ADVANCE,
    SETTLED
}

data class FormattedRunningBalance(
    val text: String,
    val status: RunningBalanceStatus
)

object LedgerBalanceFormatter {
    private const val ZERO_EPSILON = 0.005

    fun format(
        balance: Double,
        isSupplier: Boolean = false,
        isBn: Boolean = false
    ): FormattedRunningBalance {
        val normalized = if (abs(balance) < ZERO_EPSILON) 0.0 else balance
        val amountStr = "₹${String.format(Locale.US, "%.2f", abs(normalized))}"
        return when {
            normalized > ZERO_EPSILON -> {
                val label = when {
                    isSupplier && isBn -> "দেনা"
                    isSupplier -> "Payable"
                    isBn -> "বাকি"
                    else -> "Due"
                }
                FormattedRunningBalance("$amountStr $label", RunningBalanceStatus.DUE)
            }
            normalized < -ZERO_EPSILON -> {
                val label = if (isBn) "অগ্রিম" else "Advance"
                FormattedRunningBalance("$amountStr $label", RunningBalanceStatus.ADVANCE)
            }
            else -> {
                val label = if (isBn) "পরিশোধিত" else "Settled"
                FormattedRunningBalance("₹0.00 $label", RunningBalanceStatus.SETTLED)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LedgerBalanceTransitionStrip(
    snapshot: LedgerBalanceSnapshot,
    entryId: String,
    isSupplier: Boolean = false,
    isBn: Boolean = false,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val beforeFmt = LedgerBalanceFormatter.format(
        balance = snapshot.balanceBefore,
        isSupplier = isSupplier,
        isBn = isBn
    )
    val afterFmt = LedgerBalanceFormatter.format(
        balance = snapshot.balanceAfter,
        isSupplier = isSupplier,
        isBn = isBn
    )
    val afterColor = when (afterFmt.status) {
        RunningBalanceStatus.DUE -> appColors.dangerAccent
        RunningBalanceStatus.ADVANCE, RunningBalanceStatus.SETTLED -> appColors.successGreen
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ledger_balance_transition_$entryId"),
        shape = RoundedCornerShape(8.dp),
        color = appColors.cardSurface.copy(alpha = if (appColors.isDark) 0.78f else 0.88f),
        border = BorderStroke(1.dp, appColors.cardBorder.copy(alpha = 0.75f))
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = if (isBn) "ব্যালেন্স:" else "Balance:",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = appColors.textMuted
            )
            Text(
                text = beforeFmt.text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = appColors.textSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = if (isBn) "থেকে" else "to",
                    tint = appColors.textMuted,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = afterFmt.text,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = afterColor
                )
            }
        }
    }
}
