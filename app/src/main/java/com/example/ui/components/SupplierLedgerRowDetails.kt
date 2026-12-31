package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.ui.theme.appColors
import com.example.util.BillPhotoHelper
import com.example.util.ClearedBillAllocation
import com.example.util.SupplierKhataHelper
import com.example.utils.LedgerBalanceSnapshot
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Expandable details body rendered inside a Supplier Ledger row when tapped.
 * Purely display-only: reuses existing Purchase, PurchaseItem, and Product records in memory.
 */
@Composable
internal fun SupplierLedgerExpandedDetails(
    entry: LedgerEntry,
    isDueIncrease: Boolean,
    supplier: Supplier,
    linkedPurchase: Purchase?,
    billItems: List<PurchaseItem>,
    productsById: Map<String, Product>,
    runningSnapshot: LedgerBalanceSnapshot?,
    clearedBills: List<ClearedBillAllocation>,
    dateTimeFormatter: SimpleDateFormat,
    isBn: Boolean,
    onOpenBillPhotos: (List<String>, Int) -> Unit
) {
    when {
        linkedPurchase != null -> {
            SupplierLinkedBillDetailsSection(
                entry = entry,
                supplier = supplier,
                purchase = linkedPurchase,
                billItems = billItems,
                productsById = productsById,
                runningSnapshot = runningSnapshot,
                dateTimeFormatter = dateTimeFormatter,
                isBn = isBn,
                onOpenBillPhotos = onOpenBillPhotos
            )
        }

        SupplierKhataHelper.isSupplierRefundEntry(entry) -> {
            SupplierRefundDetailsSection(
                entry = entry,
                runningSnapshot = runningSnapshot,
                isBn = isBn,
                onOpenBillPhotos = onOpenBillPhotos
            )
        }

        !isDueIncrease -> {
            SupplierStandalonePaymentDetailsSection(
                entry = entry,
                runningSnapshot = runningSnapshot,
                clearedBills = clearedBills,
                dateTimeFormatter = dateTimeFormatter,
                isBn = isBn,
                onOpenBillPhotos = onOpenBillPhotos
            )
        }

        else -> {
            SupplierNoBillDetailsSection(
                entry = entry,
                runningSnapshot = runningSnapshot,
                isBn = isBn,
                onOpenBillPhotos = onOpenBillPhotos
            )
        }
    }
}

@Composable
private fun SupplierLinkedBillDetailsSection(
    entry: LedgerEntry,
    supplier: Supplier,
    purchase: Purchase,
    billItems: List<PurchaseItem>,
    productsById: Map<String, Product>,
    runningSnapshot: LedgerBalanceSnapshot?,
    dateTimeFormatter: SimpleDateFormat,
    isBn: Boolean,
    onOpenBillPhotos: (List<String>, Int) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val breakdown = remember(purchase, billItems, supplier.name, entry.note) {
        SupplierKhataHelper.computePurchaseBillBreakdown(
            purchase = purchase,
            items = billItems,
            fallbackSupplierName = supplier.name,
            entryNote = entry.note
        )
    }
    val billPhotos = remember(purchase.billPhotosJson) {
        BillPhotoHelper.decodePhotosFromJson(purchase.billPhotosJson)
    }
    val entryProofPhotos = remember(entry.proofPhotoUri) {
        BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri)
    }
    val formattedBillDate = remember(purchase.datetime) {
        dateTimeFormatter.format(Date(purchase.datetime))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
            .background(
                color = appColors.elevatedSurface.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(10.dp)
            .testTag("supplier_ledger_bill_details_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Bill header: Bill #, date/time, supplier name
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ReceiptLong,
                        contentDescription = null,
                        tint = appColors.navyPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = breakdown.billNumber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.navyPrimary
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isBn) "মহাজন: ${breakdown.supplierName}" else "Supplier: ${breakdown.supplierName}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = formattedBillDate,
                fontSize = 10.sp,
                color = appColors.textSecondary
            )
        }

        HorizontalDivider(color = appColors.divider.copy(alpha = 0.7f))

        // Item list
        Text(
            text = if (isBn) "ক্রয়কৃত পণ্যের তালিকা (${billItems.size})" else "Items Purchased (${billItems.size})",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = appColors.textPrimary
        )

        if (billItems.isEmpty()) {
            Text(
                text = if (isBn) "এই বিলের বিস্তারিত আইটেম সংরক্ষিত নেই" else "No itemized lines recorded on this bill",
                fontSize = 11.sp,
                color = appColors.textMuted
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = appColors.cardSurface,
                border = BorderStroke(0.5.dp, appColors.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    billItems.forEachIndexed { idx, item ->
                        val unitType = productsById[item.productId]?.unitType.orEmpty()
                        val qtyText = SupplierKhataHelper.formatPurchaseQuantity(item.quantity, unitType)
                        val unitCostText = SupplierKhataHelper.formatUnitCostDisplay(item.unitCost)
                        val lineAmount = if (item.subtotal > 0.0) item.subtotal else item.quantity * item.unitCost

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}. ${item.productName}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "₹${LedgerCalculator.formatMoney(lineAmount)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                            }

                            Text(
                                text = "$qtyText × ₹$unitCostText",
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )

                            if (item.batchNumber.isNotBlank() || item.expiryDate.isNotBlank()) {
                                val batchExpiryParts = buildList {
                                    if (item.batchNumber.isNotBlank()) {
                                        add(if (isBn) "ব্যাচ: ${item.batchNumber}" else "Batch: ${item.batchNumber}")
                                    }
                                    if (item.expiryDate.isNotBlank()) {
                                        add(if (isBn) "মেয়াদ: ${item.expiryDate}" else "Exp: ${item.expiryDate}")
                                    }
                                }
                                Text(
                                    text = batchExpiryParts.joinToString(" • "),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.infoAccent
                                )
                            }
                        }

                        if (idx < billItems.lastIndex) {
                            HorizontalDivider(
                                color = appColors.divider.copy(alpha = 0.5f),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        // Totals breakdown: Goods Subtotal (when extra/discount present), Extra Charges, Discount, Bill Total, Paid Now, Due Added, Balance Before -> After
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (breakdown.extraCharges > 0.0 || breakdown.discount > 0.0) {
                DetailKeyValueRow(
                    label = if (isBn) "পণ্যের উপমোট" else "Items Subtotal",
                    value = "₹${LedgerCalculator.formatMoney(breakdown.goodsSubtotal)}",
                    valueColor = appColors.textPrimary
                )
            }
            if (breakdown.extraCharges > 0.0) {
                DetailKeyValueRow(
                    label = if (isBn) "অতিরিক্ত চার্জ / ভাড়া" else "Extra Charges (Freight/Delivery)",
                    value = "+₹${LedgerCalculator.formatMoney(breakdown.extraCharges)}",
                    valueColor = appColors.textPrimary
                )
            }
            if (breakdown.discount > 0.0) {
                DetailKeyValueRow(
                    label = if (isBn) "ছাড় (Discount)" else "Discount",
                    value = "-₹${LedgerCalculator.formatMoney(breakdown.discount)}",
                    valueColor = appColors.successGreen
                )
            }

            DetailKeyValueRow(
                label = if (isBn) "মোট বিল (Bill Total)" else "Bill Total",
                value = "₹${LedgerCalculator.formatMoney(breakdown.billTotal)}",
                valueColor = appColors.textPrimary,
                bold = true
            )

            val paidLabel = if (breakdown.paidNow > 0.0 && breakdown.paidMode.isNotBlank()) {
                if (isBn) "নগদ/পরিশোধ (${breakdown.paidMode})" else "Paid now (${breakdown.paidMode})"
            } else {
                if (isBn) "তাৎক্ষণিক পরিশোধ" else "Paid now"
            }
            DetailKeyValueRow(
                label = paidLabel,
                value = "₹${LedgerCalculator.formatMoney(breakdown.paidNow)}",
                valueColor = if (breakdown.paidNow > 0.0) appColors.successGreen else appColors.textSecondary,
                bold = breakdown.paidNow > 0.0
            )

            DetailKeyValueRow(
                label = if (isBn) "বাকি যোগ হয়েছে" else "Due added",
                value = "₹${LedgerCalculator.formatMoney(breakdown.dueAdded)}",
                valueColor = if (breakdown.dueAdded > 0.0) appColors.accentMaroon else appColors.textSecondary,
                bold = breakdown.dueAdded > 0.0
            )

            val balanceBefore = runningSnapshot?.balanceBefore ?: purchase.previousBalance
            val balanceAfter = runningSnapshot?.balanceAfter
                ?: LedgerCalculator.roundMoney(purchase.previousBalance + breakdown.dueAdded)
            HorizontalDivider(
                color = appColors.divider.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 3.dp)
            )
            DetailKeyValueRow(
                label = if (isBn) "ব্যালেন্স (আগে → পরে)" else "Balance (before → after)",
                value = "${SupplierKhataHelper.formatSupplierBalanceDisplay(balanceBefore)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(balanceAfter)}",
                valueColor = appColors.navyPrimary,
                bold = true
            )
        }

        // Notes
        val combinedNotes = buildList {
            val purchaseNote = purchase.notes.trim()
            if (purchaseNote.isNotBlank()) add(purchaseNote)
            val entryNote = entry.note.trim()
            if (entryNote.isNotBlank() && !entryNote.equals(purchaseNote, ignoreCase = true)) {
                add(entryNote)
            }
        }
        if (combinedNotes.isNotEmpty()) {
            Text(
                text = if (isBn) "নোট: ${combinedNotes.joinToString(" • ")}" else "Notes: ${combinedNotes.joinToString(" • ")}",
                fontSize = 11.sp,
                color = appColors.textSecondary
            )
        }

        // Bill Photo thumbnail strip (tap to open full size)
        if (billPhotos.isNotEmpty()) {
            Text(
                text = if (isBn) {
                    "বিলের ছবি (${billPhotos.size}) — বড় করে দেখতে ট্যাপ করুন:"
                } else {
                    "Bill Photo (${billPhotos.size}) — tap to open full size:"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary
            )
            BillPhotoThumbnailStrip(
                photos = billPhotos,
                isBn = isBn,
                thumbnailSize = 68.dp,
                onPhotoClick = { photoIndex ->
                    onOpenBillPhotos(billPhotos, photoIndex)
                }
            )
        }

        if (entryProofPhotos.isNotEmpty()) {
            SupplierEntryProofPhotosBlock(
                photos = entryProofPhotos,
                isBn = isBn,
                onOpenPhotos = onOpenBillPhotos
            )
        }
    }
}

@Composable
private fun SupplierStandalonePaymentDetailsSection(
    entry: LedgerEntry,
    runningSnapshot: LedgerBalanceSnapshot?,
    clearedBills: List<ClearedBillAllocation>,
    dateTimeFormatter: SimpleDateFormat,
    isBn: Boolean,
    onOpenBillPhotos: (List<String>, Int) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val details = remember(entry, clearedBills) {
        SupplierKhataHelper.buildStandalonePaymentDetails(entry, clearedBills)
    }
    val entryProofPhotos = remember(entry.proofPhotoUri) {
        BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri)
    }
    val formattedDate = remember(entry.datetime) {
        dateTimeFormatter.format(Date(entry.datetime))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
            .background(
                color = appColors.elevatedSurface.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(10.dp)
            .testTag("supplier_ledger_payment_details_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Payment,
                contentDescription = null,
                tint = appColors.successGreen,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (isBn) "বাকি পরিশোধের বিবরণ" else "Due Payment Details",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary
            )
        }

        HorizontalDivider(color = appColors.divider.copy(alpha = 0.7f))

        DetailKeyValueRow(
            label = if (isBn) "পরিশোধের মাধ্যম" else "Payment Mode",
            value = details.paymentMode.ifBlank { if (isBn) "উল্লেখ নেই" else "Not specified" },
            valueColor = appColors.textPrimary,
            bold = details.paymentMode.isNotBlank()
        )
        DetailKeyValueRow(
            label = if (isBn) "তারিখ ও সময়" else "Date & Time",
            value = formattedDate,
            valueColor = appColors.textSecondary
        )
        DetailKeyValueRow(
            label = if (isBn) "পরিশোধিত পরিমাণ" else "Amount Paid",
            value = "₹${LedgerCalculator.formatMoney(entry.amount)}",
            valueColor = appColors.successGreen,
            bold = true
        )
        if (runningSnapshot != null) {
            DetailKeyValueRow(
                label = if (isBn) "ব্যালেন্স (আগে → পরে)" else "Balance (before → after)",
                value = "${SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceBefore)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceAfter)}",
                valueColor = appColors.navyPrimary,
                bold = true
            )
        }
        if (details.note.isNotBlank()) {
            Text(
                text = if (isBn) "নোট: ${details.note}" else "Note: ${details.note}",
                fontSize = 11.sp,
                color = appColors.textSecondary
            )
        }

        if (details.clearedBills.isNotEmpty()) {
            HorizontalDivider(color = appColors.divider.copy(alpha = 0.6f))
            Text(
                text = if (isBn) "যে বিলগুলো পরিশোধ হয়েছে:" else "Bills cleared:",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                details.clearedBills.forEach { cleared ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (cleared.isFullyCleared) appColors.successGreen else appColors.infoAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = cleared.billNumber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (cleared.isFullyCleared) {
                                    if (isBn) "(সম্পূর্ণ)" else "(Cleared)"
                                } else {
                                    if (isBn) "(আংশিক)" else "(Partial)"
                                },
                                fontSize = 10.sp,
                                color = if (cleared.isFullyCleared) appColors.successGreen else appColors.infoAccent
                            )
                        }
                        Text(
                            text = "₹${LedgerCalculator.formatMoney(cleared.appliedAmount)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                    }
                }
            }
        }

        if (entryProofPhotos.isNotEmpty()) {
            SupplierEntryProofPhotosBlock(
                photos = entryProofPhotos,
                isBn = isBn,
                onOpenPhotos = onOpenBillPhotos
            )
        }
    }
}

@Composable
private fun SupplierNoBillDetailsSection(
    entry: LedgerEntry,
    runningSnapshot: LedgerBalanceSnapshot?,
    isBn: Boolean,
    onOpenBillPhotos: (List<String>, Int) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val entryProofPhotos = remember(entry.proofPhotoUri) {
        BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
            .background(
                color = appColors.elevatedSurface.copy(alpha = 0.55f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(10.dp)
            .testTag("supplier_ledger_no_bill_details_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = appColors.textMuted,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (isBn) "এই এন্ট্রির জন্য কোনো বিলের বিবরণ নেই" else "No bill details for this entry",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = appColors.textSecondary
            )
        }
        if (entry.note.isNotBlank()) {
            Text(
                text = if (isBn) "নোট: ${entry.note}" else "Note: ${entry.note}",
                fontSize = 11.sp,
                color = appColors.textSecondary
            )
        }
        if (runningSnapshot != null) {
            DetailKeyValueRow(
                label = if (isBn) "ব্যালেন্স (আগে → পরে)" else "Balance (before → after)",
                value = "${SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceBefore)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceAfter)}",
                valueColor = appColors.textPrimary
            )
        }
        if (entryProofPhotos.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            SupplierEntryProofPhotosBlock(
                photos = entryProofPhotos,
                isBn = isBn,
                onOpenPhotos = onOpenBillPhotos
            )
        }
    }
}

@Composable
private fun SupplierRefundDetailsSection(
    entry: LedgerEntry,
    runningSnapshot: LedgerBalanceSnapshot?,
    isBn: Boolean,
    onOpenBillPhotos: (List<String>, Int) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val pocketLabel = remember(entry.cashSource, isBn) {
        if (entry.cashSource.isNotBlank()) SupplierKhataHelper.refundPocketLabel(entry.cashSource, isBn) else ""
    }
    val entryProofPhotos = remember(entry.proofPhotoUri) {
        BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
            .background(
                color = Color(0xFFF0F9FF),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(10.dp)
            .testTag("supplier_ledger_refund_details_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        DetailKeyValueRow(
            label = if (isBn) "ধরন" else "Type",
            value = if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier",
            valueColor = Color(0xFF0369A1),
            bold = true
        )
        if (pocketLabel.isNotBlank()) {
            DetailKeyValueRow(
                label = if (isBn) "টাকা এসেছে" else "Received In",
                value = pocketLabel,
                valueColor = appColors.textPrimary
            )
        }
        if (entry.note.isNotBlank()) {
            Text(
                text = if (isBn) "নোট: ${entry.note}" else "Note: ${entry.note}",
                fontSize = 11.sp,
                color = appColors.textSecondary
            )
        }
        if (runningSnapshot != null) {
            DetailKeyValueRow(
                label = if (isBn) "ব্যালেন্স (আগে → পরে)" else "Balance (before → after)",
                value = "${SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceBefore)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(runningSnapshot.balanceAfter)}",
                valueColor = appColors.textPrimary
            )
        }
        if (entryProofPhotos.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            SupplierEntryProofPhotosBlock(
                photos = entryProofPhotos,
                isBn = isBn,
                onOpenPhotos = onOpenBillPhotos
            )
        }
    }
}

@Composable
private fun SupplierEntryProofPhotosBlock(
    photos: List<String>,
    isBn: Boolean,
    onOpenPhotos: (List<String>, Int) -> Unit
) {
    val appColors = MaterialTheme.appColors
    Text(
        text = if (isBn) {
            "রসিদ / প্রমাণের ছবি (${photos.size}) — দেখতে ট্যাপ করুন:"
        } else {
            "Receipt / Proof Photos (${photos.size}) — tap to view:"
        },
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = appColors.textPrimary
    )
    BillPhotoThumbnailStrip(
        photos = photos,
        isBn = isBn,
        thumbnailSize = 68.dp,
        onPhotoClick = { photoIndex ->
            onOpenPhotos(photos, photoIndex)
        }
    )
}

@Composable
private fun DetailKeyValueRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    val appColors = MaterialTheme.appColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) appColors.textPrimary else appColors.textSecondary,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}
