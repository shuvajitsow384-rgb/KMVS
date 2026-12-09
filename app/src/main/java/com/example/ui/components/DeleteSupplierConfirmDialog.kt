package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Supplier
import com.example.ui.theme.appColors
import kotlinx.coroutines.delay
import java.util.Locale

internal data class SupplierDeleteDialogCopy(
    val title: String,
    val baseMessageEn: String,
    val baseMessageBn: String,
    val balanceWarningEn: String?,
    val balanceWarningBn: String?,
    val billsWarningEn: String?,
    val billsWarningBn: String?,
    val requiresCountdown: Boolean
)

internal object SupplierDeleteWarningFormatter {

    fun formatAmount(amount: Double): String {
        val safe = amount.coerceAtLeast(0.0)
        return if (safe % 1.0 == 0.0) {
            safe.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", safe)
        }
    }

    fun buildCopy(
        supplier: Supplier,
        billsCount: Int,
        paymentHistoryCount: Int = 0
    ): SupplierDeleteDialogCopy {
        val cleanName = supplier.name.trim().ifBlank { "Supplier" }
        val phoneEn = supplier.phone.trim().ifBlank { "No Phone" }
        val phoneBn = supplier.phone.trim().ifBlank { "ফোন নেই" }

        val hasPayableBalance = supplier.balance > 0.005
        val formattedBalance = formatAmount(supplier.balance)
        val hasBills = billsCount > 0
        val hasPaymentHistoryOnly = !hasBills && paymentHistoryCount > 0

        val balanceWarningEn = if (hasPayableBalance) {
            "⚠ This supplier still has ₹$formattedBalance payable balance. Deleting will lose this due record."
        } else {
            null
        }
        val balanceWarningBn = if (hasPayableBalance) {
            "⚠ এই সরবরাহকারীর কাছে এখনও ₹$formattedBalance বাকি আছে। মুছে ফেললে এই দেনার হিসাব হারিয়ে যাবে।"
        } else {
            null
        }

        val billsWarningEn = when {
            hasBills ->
                "⚠ $billsCount purchase bills and their payment history are linked to this supplier."
            hasPaymentHistoryOnly ->
                "⚠ $paymentHistoryCount ledger/payment entries are linked to this supplier."
            else -> null
        }
        val billsWarningBn = when {
            hasBills ->
                "⚠ এই সরবরাহকারীর সাথে ${billsCount}টি ক্রয় বিল ও পেমেন্টের ইতিহাস যুক্ত আছে।"
            hasPaymentHistoryOnly ->
                "⚠ এই সরবরাহকারীর সাথে ${paymentHistoryCount}টি লেনদেন ও পেমেন্টের ইতিহাস যুক্ত আছে।"
            else -> null
        }

        return SupplierDeleteDialogCopy(
            title = "Delete supplier? / সরবরাহকারী মুছবেন?",
            baseMessageEn = "$cleanName (Ph: $phoneEn) will be permanently deleted. This cannot be undone.",
            baseMessageBn = "$cleanName (ফোন: $phoneBn) স্থায়ীভাবে মুছে ফেলা হবে। এটি পূর্বাবস্থায় ফেরানো যাবে না।",
            balanceWarningEn = balanceWarningEn,
            balanceWarningBn = balanceWarningBn,
            billsWarningEn = billsWarningEn,
            billsWarningBn = billsWarningBn,
            requiresCountdown = hasPayableBalance || hasBills || hasPaymentHistoryOnly
        )
    }
}

/**
 * Confirmation dialog shown before permanently deleting a supplier.
 *
 * - Displays bilingual title, supplier identity, and conditional warnings for any open payable
 *   balance and/or linked purchase bills & payment history.
 * - Enforces a 3-second countdown lock on the red Delete button whenever the supplier has a
 *   payable balance above ₹0 or any linked purchase bills / payment history.
 */
@Composable
fun DeleteSupplierConfirmDialog(
    supplier: Supplier,
    billsCount: Int,
    paymentHistoryCount: Int = 0,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val copy = remember(supplier.id, supplier.name, supplier.phone, supplier.balance, billsCount, paymentHistoryCount) {
        SupplierDeleteWarningFormatter.buildCopy(
            supplier = supplier,
            billsCount = billsCount,
            paymentHistoryCount = paymentHistoryCount
        )
    }

    var secondsRemaining by remember(supplier.id, copy.requiresCountdown) {
        mutableIntStateOf(if (copy.requiresCountdown) 3 else 0)
    }

    LaunchedEffect(supplier.id, copy.requiresCountdown) {
        if (copy.requiresCountdown) {
            secondsRemaining = 3
            while (secondsRemaining > 0) {
                delay(1000L)
                secondsRemaining--
            }
        } else {
            secondsRemaining = 0
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("delete_supplier_confirm_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = copy.title,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = copy.baseMessageEn,
                    fontSize = 13.5.sp,
                    color = appColors.textPrimary
                )
                Text(
                    text = copy.baseMessageBn,
                    fontSize = 13.sp,
                    color = appColors.textSecondary
                )

                if (copy.balanceWarningEn != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = copy.balanceWarningEn,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (copy.balanceWarningBn != null) {
                            Text(
                                text = copy.balanceWarningBn,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                            )
                        }
                    }
                }

                if (copy.billsWarningEn != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = copy.billsWarningEn,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (copy.billsWarningBn != null) {
                            Text(
                                text = copy.billsWarningBn,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                enabled = secondsRemaining == 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = Color.White,
                    disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
                    disabledContentColor = Color.White.copy(alpha = 0.8f)
                ),
                modifier = Modifier.testTag("confirm_delete_supplier_button")
            ) {
                Text(
                    text = if (secondsRemaining > 0) {
                        "Delete ($secondsRemaining) / মুছুন"
                    } else {
                        "Delete / মুছুন"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_supplier_button")
            ) {
                Text("Cancel / বাতিল")
            }
        }
    )
}
