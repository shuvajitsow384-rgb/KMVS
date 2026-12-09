package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.store.StoreInfoManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.appColors
import com.example.util.BengaliReceiptTranslator
import com.example.util.CompleteOrderCheckoutLogic
import com.example.util.PublicBillHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Post-completion / order-details dialog for generating a privacy-safe `public_bills/{token}` link
 * and opening WhatsApp (`wa.me/91<phone>`) with a prefilled bilingual bill message.
 *
 * Never claims a WhatsApp message was delivered/sent; records "link shared" strictly as staff
 * tapping the share or copy button.
 */
@Composable
fun WhatsAppBillShareDialog(
    sale: Sale,
    items: List<SaleItem>,
    customerPhone: String,
    orderId: String?,
    isBn: Boolean,
    showOfferAfterCompletionToggle: Boolean = true,
    initialSharedAtMs: Long = sale.billLinkSharedAtMs,
    onEnsurePublicBillLink: (
        sale: Sale,
        items: List<SaleItem>,
        storeName: String,
        orderId: String?,
        onResult: (Result<Pair<String, String>>) -> Unit
    ) -> Unit,
    onMarkLinkShared: (saleId: String, orderId: String?, onResult: (Result<Long>) -> Unit) -> Unit,
    onOpenReceipt: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val storeProfile = remember(context) { StoreInfoManager.getReceiptStoreProfile(context) }

    val billNo = remember(sale.id) { BengaliReceiptTranslator.formatBillNumber(sale.id) }
    val totalPaise = remember(sale.finalAmount) {
        CompleteOrderCheckoutLogic.rupeesToPaise(sale.finalAmount).coerceAtLeast(0L)
    }
    val duePaise = remember(sale.dueAmount) {
        CompleteOrderCheckoutLogic.rupeesToPaise(sale.dueAmount).coerceAtLeast(0L)
    }
    val paidPaise = remember(totalPaise, duePaise, sale.receivedAmount) {
        when {
            duePaise > 0L -> (totalPaise - duePaise).coerceAtLeast(0L)
            sale.receivedAmount > 0.005 -> minOf(
                CompleteOrderCheckoutLogic.rupeesToPaise(sale.receivedAmount).coerceAtLeast(0L),
                totalPaise
            )
            else -> totalPaise
        }
    }

    val normalizedPhone = remember(customerPhone) {
        PublicBillHelper.normalizeIndianWhatsappPhone(customerPhone)
    }
    val isPhoneValid = normalizedPhone != null

    var isWorking by remember { mutableStateOf(false) }
    var generatedUrl by remember(sale.publicBillToken) {
        mutableStateOf(
            sale.publicBillToken.trim()
                .takeIf { it.length >= PublicBillHelper.PUBLIC_BILL_TOKEN_LENGTH }
                ?.let { PublicBillHelper.buildPublicBillUrl(it) }
                ?: ""
        )
    }
    var sharedAtMs by remember(initialSharedAtMs) { mutableLongStateOf(initialSharedAtMs) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var offerAfterCompletion by remember {
        mutableStateOf(StorePreferences.isOfferWhatsappBillAfterCompletion(context))
    }

    fun copyToClipboard(url: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Public Bill Link", url))
        Toast.makeText(
            context,
            if (isBn) "বিল লিংক কপি করা হয়েছে" else "Bill link copied to clipboard",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun handleShareOnWhatsApp() {
        if (isWorking) return
        if (!isPhoneValid) {
            errorMessage = if (isBn) {
                "গ্রাহকের ফোন নম্বর নেই বা সঠিক নয়। নিচের 'লিংক কপি করুন' বাটন ব্যবহার করুন।"
            } else {
                "Customer phone number is missing or invalid. Use 'Copy link' below."
            }
            return
        }
        errorMessage = null
        isWorking = true
        onEnsurePublicBillLink(sale, items, storeProfile.storeName, orderId) { res ->
            isWorking = false
            res.onSuccess { (_, url) ->
                generatedUrl = url
                val message = PublicBillHelper.buildBilingualBillMessage(
                    storeNameEn = storeProfile.storeName,
                    storeNameBn = storeProfile.storeNameBn,
                    billNo = billNo,
                    totalPaise = totalPaise,
                    paidPaise = paidPaise,
                    duePaise = duePaise,
                    billUrl = url
                )
                val waUrl = PublicBillHelper.buildWhatsAppBillUri(customerPhone, message)
                if (waUrl == null) {
                    errorMessage = if (isBn) {
                        "ফোন নম্বর সঠিক নয়। লিংক কপি করে পাঠান।"
                    } else {
                        "Invalid phone number. Copy the bill link instead."
                    }
                    return@onSuccess
                }
                // Record strictly that staff tapped the share button (never claim WhatsApp delivered it)
                onMarkLinkShared(sale.id, orderId) { shareRes ->
                    shareRes.onSuccess { ts -> sharedAtMs = ts }
                }
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                    copyToClipboard(url)
                    errorMessage = if (isBn) {
                        "WhatsApp খোলা যায়নি — লিংক কপি করা হয়েছে।"
                    } else {
                        "Could not open WhatsApp — bill link copied instead."
                    }
                }
            }.onFailure { err ->
                errorMessage = err.message ?: if (isBn) {
                    "পাবলিক বিল লিংক তৈরি করা যায়নি।"
                } else {
                    "Could not create public bill link."
                }
            }
        }
    }

    fun handleCopyLink() {
        if (isWorking) return
        errorMessage = null
        if (generatedUrl.isNotBlank()) {
            copyToClipboard(generatedUrl)
            onMarkLinkShared(sale.id, orderId) { shareRes ->
                shareRes.onSuccess { ts -> sharedAtMs = ts }
            }
            return
        }
        isWorking = true
        onEnsurePublicBillLink(sale, items, storeProfile.storeName, orderId) { res ->
            isWorking = false
            res.onSuccess { (_, url) ->
                generatedUrl = url
                copyToClipboard(url)
                onMarkLinkShared(sale.id, orderId) { shareRes ->
                    shareRes.onSuccess { ts -> sharedAtMs = ts }
                }
            }.onFailure { err ->
                errorMessage = err.message ?: if (isBn) {
                    "পাবলিক বিল লিংক তৈরি করা যায়নি।"
                } else {
                    "Could not create public bill link."
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(20.dp),
            color = appColors.cardSurface,
            border = BorderStroke(1.dp, appColors.cardBorder),
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = appColors.successGreen,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = if (isBn) "বিল তৈরি হয়েছে — WhatsApp-এ পাঠান" else "Bill Created — Share via WhatsApp",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = "${if (isBn) "বিল" else "Bill"} $billNo",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("whatsapp_bill_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                            tint = appColors.textSecondary
                        )
                    }
                }

                // Bill summary card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.elevatedSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isBn) "মোট বিল" else "Bill Total",
                                fontSize = 13.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = CompleteOrderCheckoutLogic.formatPaiseRupee(totalPaise),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isBn) "পরিশোধিত / বাকি" else "Paid / Due",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = "${CompleteOrderCheckoutLogic.formatPaiseRupee(paidPaise)} / ${CompleteOrderCheckoutLogic.formatPaiseRupee(duePaise)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (duePaise > 0L) appColors.dangerAccent else appColors.successGreen
                            )
                        }
                        if (sharedAtMs > 0L) {
                            val timeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH) }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = appColors.infoAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (isBn) {
                                        "লিংক শেয়ার করা হয়েছে (বাটন ট্যাপ): ${timeFmt.format(Date(sharedAtMs))}"
                                    } else {
                                        "Link shared (staff tapped): ${timeFmt.format(Date(sharedAtMs))}"
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.infoAccent,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Missing / invalid phone warning
                if (!isPhoneValid) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.lightGoldTint,
                        border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = appColors.warningAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "গ্রাহকের সঠিক ১০-সংখ্যার ফোন নম্বর পাওয়া যায়নি। WhatsApp-এর বদলে নিচের 'লিংক কপি করুন' বাটন ব্যবহার করে পাঠান।"
                                } else {
                                    "Customer phone number is missing or invalid. Use 'Copy link' below to share the read-only bill manually."
                                },
                                fontSize = 12.sp,
                                color = appColors.textPrimary
                            )
                        }
                    }
                }

                // Error notice
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightRedTint
                    ) {
                        Text(
                            text = errorMessage!!,
                            fontSize = 12.sp,
                            color = appColors.dangerAccent,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Generated link preview
                if (generatedUrl.isNotBlank()) {
                    Text(
                        text = generatedUrl,
                        fontSize = 11.sp,
                        color = appColors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Primary action: Send bill on WhatsApp (when phone is valid)
                if (isPhoneValid) {
                    Button(
                        onClick = { handleShareOnWhatsApp() },
                        enabled = !isWorking,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF15803D),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("send_bill_whatsapp_button")
                    ) {
                        if (isWorking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "WhatsApp-এ বিল পাঠান" else "Send bill on WhatsApp",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                // Copy link button (prominent fallback when phone missing/invalid, always available)
                if (!isPhoneValid) {
                    Button(
                        onClick = { handleCopyLink() },
                        enabled = !isWorking,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.navyPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("copy_public_bill_link_button")
                    ) {
                        if (isWorking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "বিল লিংক কপি করুন" else "Copy link",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { handleCopyLink() },
                        enabled = !isWorking,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .testTag("copy_public_bill_link_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "লিংক কপি করুন" else "Copy link",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }

                Text(
                    text = if (isBn) {
                        "WhatsApp খুলবে — স্টাফকে Send ট্যাপ করতে হবে। লিংকে কোনো ফোন নম্বর, স্টাফের নাম বা ক্রয়মূল্য থাকে না।"
                    } else {
                        "Opens WhatsApp with a prefilled message — staff taps Send. Link never exposes phone, staff names, or cost prices."
                    },
                    fontSize = 11.sp,
                    color = appColors.textSecondary
                )

                if (showOfferAfterCompletionToggle) {
                    HorizontalDivider(color = appColors.cardBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "প্রতিটি অর্ডার সম্পন্নের পর দেখান" else "Offer after every completion",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = appColors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = offerAfterCompletion,
                            onCheckedChange = { enabled ->
                                offerAfterCompletion = enabled
                                StorePreferences.setOfferWhatsappBillAfterCompletion(context, enabled)
                            },
                            modifier = Modifier.testTag("offer_whatsapp_after_completion_toggle")
                        )
                    }
                }

                // Secondary row: Open / Print Final Bill & Done
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onOpenReceipt != null) {
                        OutlinedButton(
                            onClick = onOpenReceipt,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, appColors.navyPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp)
                                .testTag("whatsapp_dialog_open_bill_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = null,
                                tint = appColors.navyPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "বিল প্রিন্ট" else "Print Bill",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.navyPrimary
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .testTag("whatsapp_dialog_done_button")
                    ) {
                        Text(
                            text = if (isBn) "সম্পন্ন" else "Done",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
