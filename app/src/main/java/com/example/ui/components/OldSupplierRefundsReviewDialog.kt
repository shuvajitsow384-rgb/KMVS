package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Supplier
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.BrokenRefundIssueKind
import com.example.util.BrokenSupplierRefundCandidate
import com.example.util.OldRefundSource
import com.example.util.OldSupplierRefundCandidate
import com.example.util.SupplierKhataHelper
import com.example.util.SupplierRefundRepairSelection
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compact warning banner shown inside Money Overview and Daily Galla when old unlinked
 * supplier refund entries are detected. Tapping opens the review list (nothing auto-changes).
 */
@Composable
fun OldSupplierRefundsBanner(
    count: Int,
    isBn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "old_supplier_refunds_banner"
) {
    if (count <= 0) return
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.lightGoldTint,
        border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = appColors.warningAccent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) {
                        "$count টি পুরানো সাপ্লায়ার রিফান্ড যাচাই করুন"
                    } else {
                        "Review $count old supplier refund(s)"
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isBn) {
                        "কিছুই নিজে থেকে বদলানো হয়নি • তালিকা দেখতে বা লিঙ্ক করতে ট্যাপ করুন"
                    } else {
                        "Nothing changed automatically • Tap to review or link to a supplier"
                    },
                    fontSize = 11.sp,
                    color = appColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (isBn) "দেখুন" else "View",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.warningAccent
            )
        }
    }
}

/**
 * Review dialog listing old unlinked supplier refunds from:
 * - Daily Galla movements (`SUPPLIER_REFUND` without linked supplier ledger entry)
 * - Supplier Khata entries mentioning "refund" (without linked `cash_ledger` entry)
 *
 * Performs ZERO automatic writes. For unlinked Galla movements (e.g. ₹1540), lets the user
 * explicitly choose a Supplier and link it so ONLY the supplier balance updates while keeping
 * Drawer / Reserve / UPI-Bank money balances untouched.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OldSupplierRefundsReviewDialog(
    candidates: List<OldSupplierRefundCandidate>,
    isBn: Boolean,
    suppliers: List<Supplier> = emptyList(),
    isLinking: Boolean = false,
    onLinkGallaRefundToSupplier: ((movementId: String, supplierId: String) -> Unit)? = null,
    onMarkReviewed: ((candidateId: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val activeSuppliers = remember(suppliers) {
        suppliers.filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }
    var linkingCandidate by remember { mutableStateOf<OldSupplierRefundCandidate?>(null) }
    var supplierSearchQuery by remember { mutableStateOf("") }
    var pickedSupplierId by remember { mutableStateOf("") }

    if (linkingCandidate != null && onLinkGallaRefundToSupplier != null) {
        val cand = linkingCandidate!!
        val filteredSuppliers = remember(activeSuppliers, supplierSearchQuery) {
            val q = supplierSearchQuery.trim().lowercase(Locale.ROOT)
            if (q.isBlank()) activeSuppliers.take(30)
            else activeSuppliers.filter {
                it.name.lowercase(Locale.ROOT).contains(q) || it.phone.contains(q)
            }.take(30)
        }
        val chosenSupplier = remember(activeSuppliers, pickedSupplierId) {
            activeSuppliers.firstOrNull { it.id == pickedSupplierId }
        }
        val previewAfterBal = remember(chosenSupplier, cand.amount) {
            chosenSupplier?.let { LedgerCalculator.roundMoney(it.balance + cand.amount) }
        }

        Dialog(
            onDismissRequest = { if (!isLinking) linkingCandidate = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AdaptiveDialogContainer {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = appColors.background,
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .adaptiveDialogSurface(compactFillFraction = 0.94f)
                        .fillMaxHeight(0.84f)
                        .testTag("link_old_galla_refund_dialog")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "সাপ্লায়ার লিঙ্ক করুন (₹${formatGallaAmount(cand.amount)})" else "Link to Supplier (₹${formatGallaAmount(cand.amount)})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "শুধুমাত্র সাপ্লায়ার ব্যালেন্স বদলাবে • কোনো টাকার ব্যালেন্স বদলাবে না"
                                    } else {
                                        "Updates ONLY supplier balance • Money balances stay unchanged"
                                    },
                                    fontSize = 11.sp,
                                    color = Color(0xFF0369A1),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(
                                onClick = { if (!isLinking) linkingCandidate = null },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                            }
                        }

                        HorizontalDivider(color = appColors.divider)

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF0F9FF),
                                border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (isBn) {
                                        "এই ₹${formatGallaAmount(cand.amount)} গাল্লা এন্ট্রিটি আগেই টাকা যোগ করেছে। লিঙ্ক করলে কেবল নির্বাচিত সাপ্লায়ারের খাতায় 'সাপ্লায়ার থেকে রিফান্ড' যুক্ত হবে (Advance কমবে / Due বাড়বে); Drawer, Reserve বা UPI/ব্যাংক ব্যালেন্স মোটেও বদলাবে না।"
                                    } else {
                                        "This ₹${formatGallaAmount(cand.amount)} entry is already in Galla. Linking records 'Refund from Supplier' in the supplier's Khata (Advance goes down / Due goes up) without changing Drawer, Reserve, or UPI/Bank balances."
                                    },
                                    fontSize = 11.5.sp,
                                    color = Color(0xFF0369A1),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            OutlinedTextField(
                                value = supplierSearchQuery,
                                onValueChange = { supplierSearchQuery = it },
                                placeholder = {
                                    Text(if (isBn) "সাপ্লায়ার খুঁজুন..." else "Search supplier by name or phone...")
                                },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("old_refund_link_supplier_search")
                            )

                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(filteredSuppliers, key = { it.id }) { sup ->
                                    val isSelected = sup.id == pickedSupplierId
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) Color(0xFFF0F9FF) else appColors.cardSurface,
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) Color(0xFF0369A1) else appColors.cardBorder
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = !isLinking) { pickedSupplierId = sup.id }
                                            .testTag("old_refund_link_sup_${sup.id}")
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
                                                    text = sup.name,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = appColors.textPrimary
                                                )
                                                Text(
                                                    text = SupplierKhataHelper.formatSupplierBalanceDisplay(sup.balance),
                                                    fontSize = 11.5.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = Color(0xFF0369A1),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (chosenSupplier != null && previewAfterBal != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.lightGreenTint,
                                    border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = if (isBn) {
                                                "${chosenSupplier.name}: ${SupplierKhataHelper.formatSupplierBalanceDisplay(chosenSupplier.balance)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(previewAfterBal)}"
                                            } else {
                                                "${chosenSupplier.name}: ${SupplierKhataHelper.formatSupplierBalanceDisplay(chosenSupplier.balance)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(previewAfterBal)}"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "টাকার ব্যালেন্স (Drawer/Reserve/UPI): অপরিবর্তিত থাকবে"
                                            } else {
                                                "Money balances (Drawer / Reserve / UPI-Bank): Unchanged"
                                            },
                                            fontSize = 11.sp,
                                            color = appColors.successGreen,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = appColors.divider)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { if (!isLinking) linkingCandidate = null },
                                enabled = !isLinking,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(if (isBn) "বাতিল" else "Cancel")
                            }
                            Button(
                                onClick = {
                                    val mvId = cand.rawId.ifBlank { cand.id.removePrefix("mv_") }
                                    if (chosenSupplier != null && mvId.isNotBlank()) {
                                        onLinkGallaRefundToSupplier(mvId, chosenSupplier.id)
                                        linkingCandidate = null
                                    }
                                },
                                enabled = !isLinking && chosenSupplier != null,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp)
                                    .testTag("old_refund_confirm_link_btn")
                            ) {
                                if (isLinking) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = if (isBn) "সাপ্লায়ারের সাথে যুক্ত করুন" else "Link Supplier (Balance Only)",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(0.84f)
                    .testTag("old_supplier_refunds_review_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = appColors.warningAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = if (isBn) "পুরানো সাপ্লায়ার রিফান্ড তালিকা" else "Old Supplier Refunds",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "কোনো টাকা নিজে থেকে বদলানো হয়নি • লিঙ্ক করুন বা সতর্কতা লুকাতে চিহ্নিত করুন"
                                    } else {
                                        "Nothing changed automatically • Link to supplier or mark as reviewed"
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("old_refunds_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close"
                            )
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Surface(
                        color = appColors.infoTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = if (isBn) {
                                "কোনো টাকা অটোমেটিক বদলানো হয়নি। 'পর্যালোচিত হিসেবে চিহ্নিত করুন' চাপলে কোনো ব্যালেন্স বা পুরানো রেকর্ড না বদলেই শুধু সব ডিভাইস থেকে সতর্কতা লুকাবে। গাল্লা এন্ট্রিতে 'সাপ্লায়ারে যুক্ত করুন' চাপলে কেবল সাপ্লায়ার ব্যালেন্স আপডেট হবে।"
                            } else {
                                "Nothing here was modified automatically. 'Mark as reviewed' hides the warning on all devices without changing any balance, Galla, or ledger record. Linking a Galla entry updates ONLY that supplier's balance."
                            },
                            fontSize = 11.5.sp,
                            color = appColors.infoAccent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    if (candidates.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isBn) {
                                    "কোনো অপেক্ষমাণ পুরানো রিফান্ড নেই"
                                } else {
                                    "All old supplier refunds reviewed."
                                },
                                color = appColors.textSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(candidates, key = { it.id }) { item ->
                                val isGalla = item.source == OldRefundSource.GALLA_MOVEMENT
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.cardSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "₹${formatGallaAmount(item.amount)}",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary
                                            )
                                        }
                                        if (item.note.isNotBlank() && item.note != item.title) {
                                            Text(
                                                text = item.note,
                                                fontSize = 11.5.sp,
                                                color = appColors.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isGalla) appColors.lightGoldTint else appColors.infoTint
                                            ) {
                                                Text(
                                                    text = if (isGalla) {
                                                        if (isBn) "দৈনিক গাল্লা" else "Galla Movement"
                                                    } else {
                                                        if (isBn) "সাপ্লায়ার খাতা" else "Supplier Khata"
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isGalla) appColors.warningAccent else appColors.infoAccent,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = appColors.lightRedTint
                                            ) {
                                                Text(
                                                    text = if (isBn) item.reasonBn else item.reasonEn,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = appColors.dangerAccent,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (item.datetimeMs > 0L) dateFmt.format(Date(item.datetimeMs)) else "-",
                                            fontSize = 10.5.sp,
                                            color = appColors.textMuted
                                        )
                                        val showLinkBtn = isGalla && onLinkGallaRefundToSupplier != null && activeSuppliers.isNotEmpty()
                                        if (onMarkReviewed != null || showLinkBtn) {
                                            FlowRow(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (onMarkReviewed != null) {
                                                    OutlinedButton(
                                                        onClick = { onMarkReviewed(item.id) },
                                                        enabled = !isLinking,
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("old_refund_mark_reviewed_${item.id}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.CheckCircle,
                                                            contentDescription = null,
                                                            tint = appColors.successGreen,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(5.dp))
                                                        Text(
                                                            text = if (isBn) "পর্যালোচিত হিসেবে চিহ্নিত করুন" else "Mark as reviewed",
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                                if (showLinkBtn) {
                                                    val rawMvId = item.rawId.ifBlank { item.id.removePrefix("mv_") }
                                                    OutlinedButton(
                                                        onClick = {
                                                            pickedSupplierId = ""
                                                            supplierSearchQuery = ""
                                                            linkingCandidate = item
                                                        },
                                                        enabled = !isLinking,
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("old_refund_link_btn_$rawMvId")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Link,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(5.dp))
                                                        Text(
                                                            text = if (isBn) "সাপ্লায়ারে যুক্ত করুন" else "Link to Supplier",
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.Bold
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

                    HorizontalDivider(color = appColors.divider)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("old_refunds_done_btn")
                        ) {
                            Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Warning banner shown when already-saved supplier refunds have mismatched type/sign, stale balance,
 * or missing money pocket entries. Never auto-mutates — opens a review list first.
 */
@Composable
fun BrokenSupplierRefundsBanner(
    count: Int,
    isBn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "broken_supplier_refunds_banner"
) {
    if (count <= 0) return
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.lightRedTint,
        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Build,
                contentDescription = null,
                tint = appColors.dangerAccent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) {
                        "$count টি সেভ করা সাপ্লায়ার রিফান্ড সংশোধন প্রয়োজন"
                    } else {
                        "Fix $count saved supplier refund(s)"
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.dangerAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isBn) {
                        "ভুল ব্যালেন্স / লেবেল ঠিক করার আগে তালিকা দেখুন"
                    } else {
                        "Review Current → Corrected balance before fixing"
                    },
                    fontSize = 11.sp,
                    color = appColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (isBn) "দেখুন" else "Review",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.dangerAccent
            )
        }
    }
}

/**
 * Confirmation review dialog listing broken/mismatched saved supplier refunds (`Current -> Corrected`)
 * and applying fixes ONLY for rows selected by the user.
 */
@Composable
fun BrokenSupplierRefundsReviewDialog(
    candidates: List<BrokenSupplierRefundCandidate>,
    isApplying: Boolean,
    isBn: Boolean,
    onApplyRepairs: (List<SupplierRefundRepairSelection>) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    val selectedMap = remember(candidates) {
        mutableStateMapOf<String, Boolean>().apply {
            candidates.forEach { put(it.supplierId, true) }
        }
    }
    val moneyLegMap = remember(candidates) {
        mutableStateMapOf<String, Boolean>().apply {
            candidates.forEach { put(it.supplierId, it.defaultFixMoneyLeg) }
        }
    }

    val chosenSelections = candidates.mapNotNull { cand ->
        if (selectedMap[cand.supplierId] == true) {
            SupplierRefundRepairSelection(
                candidate = cand,
                applyMoneyLegFix = moneyLegMap[cand.supplierId] == true
            )
        } else null
    }

    Dialog(
        onDismissRequest = { if (!isApplying) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(0.86f)
                    .testTag("broken_supplier_refunds_review_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Build,
                                contentDescription = null,
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = if (isBn) "সেভ করা সাপ্লায়ার রিফান্ড সংশোধন" else "Fix Saved Supplier Refunds",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "নিচে মিলিয়ে দেখে নিশ্চিত করলেই শুধু সংশোধন হবে"
                                    } else {
                                        "Review exact balance changes below before applying"
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = { if (!isApplying) onDismiss() },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Surface(
                        color = appColors.infoTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = if (isBn) {
                                "রিফান্ড মানে আপনার কাছে টাকা ফিরে আসা — তাই Advance কমে (অথবা Due বাড়ে) এবং UPI/ব্যাংক, ড্রয়ার বা রিজার্ভ বাড়ে। নিচের তালিকা দেখে ঠিক করতে চাইলে 'নির্বাচিতগুলো ঠিক করুন' চাপুন।"
                            } else {
                                "A refund is money coming back to you: Supplier Advance goes down (or Due goes up), and UPI/Bank, Drawer, or Reserve goes up. Nothing is changed until you confirm."
                            },
                            fontSize = 11.5.sp,
                            color = appColors.infoAccent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(candidates, key = { it.supplierId }) { cand ->
                            val isChecked = selectedMap[cand.supplierId] == true
                            val fixMoney = moneyLegMap[cand.supplierId] == true
                            val pocketName = if (cand.resolvedPocket.isNotBlank()) {
                                SupplierKhataHelper.refundPocketLabel(cand.resolvedPocket, isBn)
                            } else {
                                if (isBn) "অজানা মাধ্যম" else "Unknown mode"
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(
                                    width = if (isChecked) 1.5.dp else 1.dp,
                                    color = if (isChecked) Color(0xFF0369A1) else appColors.cardBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { selectedMap[cand.supplierId] = it },
                                            enabled = !isApplying
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = cand.supplierName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary
                                            )
                                            Text(
                                                text = "${if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"} • ₹${formatGallaAmount(cand.refundAmount)} ($pocketName)",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF0369A1)
                                            )
                                        }
                                    }

                                    // Current -> Corrected balance box
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.elevatedSurface,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = if (isBn) "বর্তমান ভুল ব্যালেন্স" else "Current (Wrong)",
                                                    fontSize = 10.sp,
                                                    color = appColors.textSecondary
                                                )
                                                Text(
                                                    text = SupplierKhataHelper.formatSupplierBalanceDisplay(cand.currentBalance),
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.dangerAccent
                                                )
                                            }
                                            Text("→", fontWeight = FontWeight.Bold, color = appColors.textMuted)
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = if (isBn) "সঠিক ব্যালেন্স" else "Corrected",
                                                    fontSize = 10.sp,
                                                    color = appColors.textSecondary
                                                )
                                                Text(
                                                    text = SupplierKhataHelper.formatSupplierBalanceDisplay(cand.correctedBalance),
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color(0xFF0369A1)
                                                )
                                            }
                                        }
                                    }

                                    if (cand.note.isNotBlank()) {
                                        Text(
                                            text = cand.note,
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (BrokenRefundIssueKind.WRONG_SIGN_OR_TYPE in cand.issueKinds) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFFF0F9FF)
                                            ) {
                                                Text(
                                                    text = if (isBn) "সঠিক লেবেল: সাপ্লায়ার থেকে রিফান্ড" else "Fix label → Refund from Supplier",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFF0369A1),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (cand.datetimeMs > 0L) {
                                            Text(
                                                text = dateFmt.format(Date(cand.datetimeMs)),
                                                fontSize = 10.sp,
                                                color = appColors.textMuted,
                                                modifier = Modifier.align(Alignment.CenterVertically)
                                            )
                                        }
                                    }

                                    if (cand.canCreateMoneyLeg && isChecked) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = !isApplying) {
                                                    moneyLegMap[cand.supplierId] = !fixMoney
                                                }
                                                .padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = fixMoney,
                                                onCheckedChange = { moneyLegMap[cand.supplierId] = it },
                                                enabled = !isApplying
                                            )
                                            Text(
                                                text = if (isBn) {
                                                    "$pocketName-এ +₹${formatGallaAmount(cand.refundAmount)} অনুপস্থিত এন্ট্রিও যোগ করুন"
                                                } else {
                                                    "Also add missing +₹${formatGallaAmount(cand.refundAmount)} to $pocketName"
                                                },
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.textPrimary
                                            )
                                        }
                                    } else if (cand.needsMoneyLegFix) {
                                        Text(
                                            text = if (isBn) {
                                                "টাকার ব্যালেন্স বদলানো হবে না (শুধু খাতার ব্যালেন্স ও লেবেল ঠিক হবে)।"
                                            } else {
                                                "Only Khata label & balance will be fixed; money balances stay untouched."
                                            },
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { if (!isApplying) onDismiss() },
                            enabled = !isApplying,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "পরে দেখব" else "Cancel")
                        }
                        Button(
                            onClick = { onApplyRepairs(chosenSelections) },
                            enabled = !isApplying && chosenSelections.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0369A1)),
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("broken_refunds_apply_btn")
                        ) {
                            if (isApplying) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = if (isBn) {
                                    "ঠিক করুন (${chosenSelections.size})"
                                } else {
                                    "Fix Selected (${chosenSelections.size})"
                                },
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
