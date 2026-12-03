package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.adaptiveBodySize
import com.example.util.FullStoreTransferBundle
import com.example.util.MergeConflictPolicy
import com.example.util.TransferScopeSelection
import kotlin.math.roundToLong

@Composable
internal fun TransferPreviewAndModeStep(
    isBn: Boolean,
    bundle: FullStoreTransferBundle,
    scopeSelection: TransferScopeSelection,
    policy: MergeConflictPolicy,
    safetyBackupSaved: Boolean,
    onScopeChange: (TransferScopeSelection) -> Unit,
    onPolicyChange: (MergeConflictPolicy) -> Unit,
    onSaveSafetyBackup: () -> Unit,
    onBackToSource: () -> Unit,
    onProceedToMerge: () -> Unit
) {
    val totalCustomerDue = remember(bundle.customers) {
        bundle.customers.sumOf { it.balance }.roundToLong()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SettingsPalette.BlueSoftBg,
            border = BorderStroke(1.dp, SettingsPalette.Blue.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "ডেটা উৎস: ${bundle.sourceLabel}" else "Source: ${bundle.sourceLabel}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.Blue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isBn) {
                            "মোট ${bundle.totalRecordsCount}টি রেকর্ড পাওয়া গেছে"
                        } else {
                            "${bundle.totalRecordsCount} total records ready to merge"
                        },
                        fontSize = 11.5.sp,
                        color = SettingsPalette.TextSecondary
                    )
                }
                TextButton(
                    onClick = onBackToSource,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "পরিবর্তন" else "Change", fontWeight = FontWeight.Bold)
                }
            }
        }

        // 2x2 Summary Preview Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PreviewMetricCard(
                title = if (isBn) "পণ্য ও ব্যাচ" else "Inventory",
                headline = "${bundle.products.size} items",
                subtitle = "${bundle.productBatches.size} batches • ${bundle.productCategories.size} cats",
                icon = Icons.Default.Inventory2,
                modifier = Modifier.weight(1f)
            )
            PreviewMetricCard(
                title = if (isBn) "গ্রাহক ও খাতা" else "Khata Dues",
                headline = "${bundle.customers.size} customers",
                subtitle = "Net due: ₹$totalCustomerDue",
                icon = Icons.Default.People,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PreviewMetricCard(
                title = if (isBn) "সাপ্লায়ার ও খরচ" else "Suppliers & Exp.",
                headline = "${bundle.suppliers.size} suppliers",
                subtitle = "${bundle.purchases.size} purch • ${bundle.expenses.size} exp",
                icon = Icons.Default.Store,
                modifier = Modifier.weight(1f)
            )
            PreviewMetricCard(
                title = if (isBn) "বিল ও লেজার" else "Bills & Ledger",
                headline = "${bundle.sales.size} sales",
                subtitle = "${bundle.saleReturns.size} ret • ${bundle.ledgerEntries.size} ledger",
                icon = Icons.Default.ReceiptLong,
                modifier = Modifier.weight(1f)
            )
        }

        val missingNameOrStockCount = remember(bundle.products) {
            bundle.products.count { it.nameEn.isBlank() || it.currentStock <= 0.0 || it.sellingPrice <= 0.0 }
        }
        if (bundle.recoveryNote.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SettingsPalette.GreenSoftBg,
                border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transfer_recovery_note_banner")
            ) {
                Text(
                    text = bundle.recoveryNote,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsPalette.Green,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        if (missingNameOrStockCount > 0 || bundle.sampleProductFieldKeys.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (missingNameOrStockCount > 0) SettingsPalette.AmberBg else SettingsPalette.SubtleSurface,
                border = BorderStroke(
                    1.dp,
                    if (missingNameOrStockCount > 0) SettingsPalette.AmberText.copy(alpha = 0.4f) else SettingsPalette.CardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transfer_product_field_keys_card")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (missingNameOrStockCount > 0) {
                        Text(
                            text = if (isBn) {
                                "সতর্কতা: $missingNameOrStockCount টি পণ্যে নাম বা স্টক/দাম শূন্য — ব্যাচ ও বিল থেকে স্বয়ংক্রিয় রিকভারি চালানো হয়েছে।"
                            } else {
                                "Note: $missingNameOrStockCount products had blank names or 0 stock/price — batch & bill recovery ran automatically."
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.AmberText
                        )
                    }
                    if (bundle.sampleProductFieldKeys.isNotEmpty()) {
                        Text(
                            text = (if (isBn) "পুরোনো প্রোডাক্ট ফিল্ড কী: " else "Old Product Field Keys: ") +
                                bundle.sampleProductFieldKeys.take(18).joinToString(", "),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }
            }
        }

        // Scope Selection Checkboxes
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = if (isBn) "কোন ডেটা ট্রান্সফার করবেন:" else "Data to Transfer:",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
                ScopeCheckboxRow(
                    checked = scopeSelection.includeInventory,
                    label = if (isBn) {
                        "পণ্য, স্টক, দাম, বারকোড ও ক্যাটাগরি (${bundle.products.size})"
                    } else {
                        "Products, stock, prices, barcodes & categories (${bundle.products.size})"
                    },
                    onCheckedChange = { onScopeChange(scopeSelection.copy(includeInventory = it)) }
                )
                ScopeCheckboxRow(
                    checked = scopeSelection.includeCustomersKhata,
                    label = if (isBn) {
                        "গ্রাহক ও খাতা বকেয়া (${bundle.customers.size})"
                    } else {
                        "Customers & Khata due balances (${bundle.customers.size})"
                    },
                    onCheckedChange = { onScopeChange(scopeSelection.copy(includeCustomersKhata = it)) }
                )
                ScopeCheckboxRow(
                    checked = scopeSelection.includeSuppliersPurchasesExpenses,
                    label = if (isBn) {
                        "সাপ্লায়ার, পারচেজ ও খরচ (${bundle.suppliers.size + bundle.purchases.size + bundle.expenses.size})"
                    } else {
                        "Suppliers, purchases, stock-out & expenses (${bundle.suppliers.size + bundle.purchases.size + bundle.expenses.size})"
                    },
                    onCheckedChange = {
                        onScopeChange(scopeSelection.copy(includeSuppliersPurchasesExpenses = it))
                    }
                )
                ScopeCheckboxRow(
                    checked = scopeSelection.includeSalesHistoryLedger,
                    label = if (isBn) {
                        "আগের বিক্রি বিল, রিটার্ন ও লেজার (${bundle.sales.size + bundle.ledgerEntries.size})"
                    } else {
                        "Past sales bills, returns & ledger history (${bundle.sales.size + bundle.ledgerEntries.size})"
                    },
                    onCheckedChange = { onScopeChange(scopeSelection.copy(includeSalesHistoryLedger = it)) }
                )
            }
        }

        // Merge Conflict Mode
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isBn) "ডুপ্লিকেট বা মিল পাওয়া গেলে:" else "Conflict & Merge Rule:",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                MergePolicyRadioRow(
                    selected = policy == MergeConflictPolicy.KEEP_EXISTING,
                    title = if (isBn) "বর্তমান ডেটা অক্ষত রেখে নতুন যোগ করুন (প্রস্তাবিত)" else "Keep Existing & Add New (Recommended)",
                    subtitle = if (isBn) {
                        "একই বারকোড/ফোন থাকলে বর্তমান ডেটা বদলাবে না, শুধু ফাঁকা তথ্য পূরণ করবে।"
                    } else {
                        "Preserves your current store records on matches and only fills missing fields."
                    },
                    onClick = { onPolicyChange(MergeConflictPolicy.KEEP_EXISTING) }
                )
                MergePolicyRadioRow(
                    selected = policy == MergeConflictPolicy.OVERWRITE_MATCHES,
                    title = if (isBn) "মিল পাওয়া রেকর্ডগুলো নতুন ডেটা দিয়ে আপডেট করুন" else "Update Matching Records",
                    subtitle = if (isBn) {
                        "মিল পাওয়া পণ্য/গ্রাহক/বিল আগের অ্যাপের ডেটা দিয়ে আপডেট হবে।"
                    } else {
                        "Updates matched items/customers/bills with values from the previous store."
                    },
                    onClick = { onPolicyChange(MergeConflictPolicy.OVERWRITE_MATCHES) }
                )
            }
        }

        // Optional Safety Backup Button
        OutlinedButton(
            onClick = onSaveSafetyBackup,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                1.dp,
                if (safetyBackupSaved) SettingsPalette.Green else SettingsPalette.CardBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("transfer_safety_backup_button")
        ) {
            Icon(
                imageVector = if (safetyBackupSaved) Icons.Default.CheckCircle else Icons.Default.SaveAlt,
                contentDescription = null,
                tint = if (safetyBackupSaved) SettingsPalette.Green else SettingsPalette.TextPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (safetyBackupSaved) {
                    if (isBn) "সেফটি ব্যাকআপ সংরক্ষিত হয়েছে" else "Safety Backup Saved (.json)"
                } else {
                    if (isBn) "আগে বর্তমান স্টোরের সেফটি ব্যাকআপ সেভ করুন (.json)" else "Save Safety Backup First (.json)"
                },
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (safetyBackupSaved) SettingsPalette.Green else SettingsPalette.TextPrimary
            )
        }

        Button(
            onClick = onProceedToMerge,
            enabled = scopeSelection.hasAnySelected,
            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Green),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("transfer_start_merge_button")
        ) {
            Text(
                text = if (isBn) "মার্জ ও ক্লাউড সিঙ্ক শুরু করুন" else "Merge & Sync to Cloud",
                fontSize = adaptiveBodySize(13.5.sp, 14.5.sp),
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun PreviewMetricCard(
    title: String,
    headline: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SettingsPalette.SubtleSurface,
        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SettingsPalette.Maroon,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = headline,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = SettingsPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = SettingsPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ScopeCheckboxRow(
    checked: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = SettingsPalette.Green)
        )
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = SettingsPalette.TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MergePolicyRadioRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) SettingsPalette.GreenSoftBg else SettingsPalette.CardSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) SettingsPalette.Green else SettingsPalette.CardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = SettingsPalette.Green)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
        }
    }
}
