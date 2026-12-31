package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Customer
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.KhataLinkHelper
import com.example.util.KhataUtils
import com.example.util.QrCodeGenerator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CustomerKhataCard(
    customer: Customer,
    agingInfo: KhataUtils.CustomerAgingInfo,
    isBn: Boolean,
    isTablet: Boolean = false,
    modifier: Modifier = Modifier,
    failedSmsEntries: List<com.example.data.model.LedgerEntry> = emptyList(),
    linkedOnlineAccounts: List<com.example.data.model.CustomerAccountLink> = emptyList(),
    onRevokeOnlineKhata: ((com.example.data.model.CustomerAccountLink) -> Unit)? = null,
    onRetrySmsClick: (() -> Unit)? = null,
    onToggleDontSendSms: ((Boolean) -> Unit)? = null,
    onCardClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteRequest: () -> Unit,
    onOpenPaymentDialog: () -> Unit,
    onCopyKhataLink: () -> Unit,
    onShowKhataQr: () -> Unit,
    onShareKhataLink: () -> Unit,
    onRegenerateKhataLink: () -> Unit,
    onSendSmsClick: () -> Unit,
    onSendWhatsAppClick: () -> Unit,
    sharedShortDateFormat: SimpleDateFormat? = null
) {
    val context = LocalContext.current
    val roundedBalance = com.example.utils.LedgerCalculator.roundMoney(customer.balance)
    val isDue = roundedBalance > 0.0
    val isAdvance = roundedBalance < 0.0
    val isOverdue = isDue && agingInfo.oldestUnpaidDays > 0L
    val hasActiveLink = KhataLinkHelper.isValidShareToken(customer.shareToken)
    val shortDateFormat = sharedShortDateFormat ?: remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }

    val limit = customer.creditLimit.coerceAtLeast(1.0)
    val usedRatio = (customer.balance / limit).coerceIn(0.0, 1.0)
    val usedPercent = (usedRatio * 100).toInt()
    val availAmount = (limit - customer.balance).coerceAtLeast(0.0)
    val availRatio = (availAmount / limit * 100).toInt()

    val appColors = MaterialTheme.appColors

    // Dynamic credit utilization color: Green (<60%), Amber (60%-85%), Red (>85%)
    val creditColor = when {
        usedRatio >= 0.85 -> appColors.dangerAccent
        usedRatio >= 0.60 -> appColors.warningAccent
        else -> appColors.successGreen
    }
    val creditTrackColor = when {
        usedRatio >= 0.85 -> appColors.lightRedTint
        usedRatio >= 0.60 -> appColors.lightGoldTint
        else -> appColors.lightGreenTint
    }

    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onCardClick() }
            .testTag("customer_card_${customer.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(
            width = if (isOverdue) 1.5.dp else 1.dp,
            color = when {
                isOverdue -> appColors.dangerAccent
                isDue -> appColors.dangerAccent.copy(alpha = 0.45f)
                else -> appColors.cardBorder
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Overdue Banner (when applicable)
            if (isOverdue) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = appColors.lightRedTint,
                    border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = appColors.dangerAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "বকেয়া মেয়াদোত্তীর্ণ (${agingInfo.oldestUnpaidDays} দিন)" else "Overdue (${agingInfo.oldestUnpaidDays}d unpaid)",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = agingInfo.lastPaidMillis?.let {
                                if (isBn) "শেষ পেমেন্ট: ${shortDateFormat.format(Date(it))}" else "Paid: ${shortDateFormat.format(Date(it))}"
                            } ?: if (isBn) "পেমেন্ট নেই" else "No payments",
                            fontSize = 10.sp,
                            color = appColors.textSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // 1. Clean Fintech Header: Avatar, Name + Status Badges, Phone + Call, Overflow Menu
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
                        color = if (isDue) appColors.lightRedTint else appColors.subtleSurface,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = customer.name.trim().take(2).uppercase().ifBlank { "CU" },
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = if (isDue) appColors.dangerAccent else appColors.navyPrimary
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
                                text = customer.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (hasActiveLink) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = appColors.lightGreenTint,
                                    border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.4f)),
                                    modifier = Modifier.testTag("khata_link_active_badge_${customer.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .background(appColors.successGreen, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isBn) "লিঙ্ক সক্রিয়" else "Link Active",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.successGreen,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            if (linkedOnlineAccounts.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = appColors.infoTint,
                                    border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                                    modifier = Modifier.testTag("online_khata_linked_badge_${customer.id}")
                                ) {
                                    Text(
                                        text = if (isBn) "অনলাইন খাতা" else "Online Khata",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.infoAccent,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (customer.dontSendSms) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = appColors.subtleSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier.testTag("sms_disabled_badge_${customer.id}")
                                ) {
                                    Text(
                                        text = if (isBn) "SMS বন্ধ" else "SMS Off",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        val displayPhone = remember(customer.phone) {
                            com.example.util.CustomerNotificationService.formatDisplayPhone(customer.phone)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (displayPhone.isNotBlank()) displayPhone else if (isBn) "ফোন নম্বর নেই" else "No phone",
                                fontSize = 12.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (displayPhone.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = appColors.infoTint,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            try {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:$displayPhone"))
                                                )
                                            } catch (_: Exception) {
                                            }
                                        }
                                        .testTag("call_customer_${customer.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Call,
                                            contentDescription = "Call ${customer.name}",
                                            tint = appColors.infoAccent,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = if (isBn) "কল" else "Call",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.infoAccent
                                        )
                                    }
                                }
                            }
                        }

                        if (customer.loyaltyPoints > 0.0 || customer.lifetimeLoyaltyPoints > 0.0) {
                            Spacer(modifier = Modifier.height(4.dp))
                            LoyaltyTierBadge(
                                tier = com.example.util.LoyaltyCouponCalculator.resolveTier(customer),
                                points = customer.loyaltyPoints,
                                isBn = isBn,
                                modifier = Modifier.testTag("khata_card_loyalty_badge_${customer.id}")
                            )
                        }
                    }
                }

                // Overflow Menu (Edit, Regenerate Link, Delete with confirmation)
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("customer_overflow_menu_${customer.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options for ${customer.name}",
                            tint = appColors.textSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isBn) "তথ্য সম্পাদনা করুন" else "Edit Customer") },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = appColors.textPrimary)
                            },
                            onClick = {
                                menuExpanded = false
                                onEditClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isBn) "নতুন খাতা লিঙ্ক তৈরি" else "Regenerate Khata Link") },
                            leadingIcon = {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = appColors.infoAccent)
                            },
                            onClick = {
                                menuExpanded = false
                                onRegenerateKhataLink()
                            }
                        )
                        if (onToggleDontSendSms != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (customer.dontSendSms) {
                                            if (isBn) "স্বয়ংক্রিয় SMS চালু করুন" else "Enable auto-SMS for this customer"
                                        } else {
                                            if (isBn) "এই গ্রাহককে SMS পাঠাবেন না" else "Don't send SMS to this customer"
                                        }
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Sms, contentDescription = null, tint = appColors.navyPrimary)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleDontSendSms(!customer.dontSendSms)
                                }
                            )
                        }
                        if (linkedOnlineAccounts.isNotEmpty() && onRevokeOnlineKhata != null) {
                            linkedOnlineAccounts.forEach { linkedAccount ->
                                val acctLabel = linkedAccount.email.ifBlank { linkedAccount.phone.ifBlank { linkedAccount.name } }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isBn) "অনলাইন খাতা বাতিল করুন ($acctLabel)" else "Revoke Online Khata ($acctLabel)",
                                            color = appColors.dangerAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Close, contentDescription = null, tint = appColors.dangerAccent)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRevokeOnlineKhata(linkedAccount)
                                    }
                                )
                            }
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isBn) "গ্রাহক মুছে ফেলুন" else "Delete Customer",
                                    color = appColors.dangerAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = appColors.dangerAccent)
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteRequest()
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Balance Summary Panel with clear "View Ledger ›" Tap Cue
            val balanceBg = when {
                isDue -> appColors.lightRedTint
                isAdvance -> appColors.infoTint
                else -> appColors.lightGreenTint
            }
            val balanceBorder = when {
                isDue -> appColors.dangerAccent.copy(alpha = 0.35f)
                isAdvance -> appColors.infoAccent.copy(alpha = 0.35f)
                else -> appColors.successGreen.copy(alpha = 0.35f)
            }
            val balanceDotColor = when {
                isDue -> appColors.dangerAccent
                isAdvance -> appColors.infoAccent
                else -> appColors.successGreen
            }
            val balanceLabel = when {
                isDue -> if (isBn) "বকেয়া (পাবো)" else "Due Balance (পাবো)"
                isAdvance -> if (isBn) "অগ্রিম জমা" else "Advance Credit"
                else -> if (isBn) "হিসাব পরিশোধিত" else "Settled"
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("view_ledger_cue_${customer.id}"),
                shape = RoundedCornerShape(12.dp),
                color = balanceBg,
                border = BorderStroke(1.dp, balanceBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(balanceDotColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = balanceLabel,
                                fontSize = adaptiveBodySize(12.5.sp, 14.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isBn) "সম্পূর্ণ খাতা দেখুন" else "View Ledger",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.textSecondary
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = appColors.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", kotlin.math.abs(customer.balance))}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = balanceDotColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Semantic Green / Amber / Red Credit Utilization Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "ক্রেডিট সীমা: ₹${customer.creditLimit.toInt()}" else "Credit Limit: ₹${customer.creditLimit.toInt()}",
                    fontSize = adaptiveBodySize(11.sp, 13.sp),
                    color = appColors.textSecondary
                )
                Text(
                    text = if (isBn) {
                        "বাকি আছে: ₹${availAmount.toInt()} ($availRatio%)"
                    } else {
                        "Avail: ₹${availAmount.toInt()} • ${usedPercent}% Used"
                    },
                    fontSize = adaptiveBodySize(11.sp, 13.sp),
                    fontWeight = FontWeight.Bold,
                    color = creditColor
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { usedRatio.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = creditColor,
                trackColor = creditTrackColor
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 4. Unified Digital Khata Link Strip (uniform heights: Copy, QR, Share)
            val qrTint = if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)
            val qrBg = if (appColors.isDark) Color(0xFF132C2A) else Color(0xFFF0FDFA)
            val qrBorder = if (appColors.isDark) Color(0xFF1F4E4A) else Color(0xFF99F6E4)

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = appColors.elevatedSurface,
                border = BorderStroke(1.dp, appColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KhataStripChipButton(
                        icon = Icons.Default.ContentCopy,
                        label = if (isBn) "লিঙ্ক কপি" else "Copy Link",
                        tint = appColors.navyPrimary,
                        bgColor = appColors.cardSurface,
                        borderColor = appColors.cardBorder,
                        onClick = onCopyKhataLink,
                        testTag = "copy_khata_link_${customer.id}",
                        modifier = Modifier.weight(1.1f)
                    )
                    KhataStripChipButton(
                        icon = Icons.Default.QrCode2,
                        label = if (isBn) "QR দেখুন" else "Counter QR",
                        tint = qrTint,
                        bgColor = qrBg,
                        borderColor = qrBorder,
                        onClick = onShowKhataQr,
                        testTag = "qr_khata_link_${customer.id}",
                        modifier = Modifier.weight(1.15f)
                    )
                    KhataStripChipButton(
                        icon = Icons.Default.Link,
                        label = if (isBn) "শেয়ার" else "Share",
                        tint = appColors.infoAccent,
                        bgColor = appColors.infoTint,
                        borderColor = appColors.infoAccent.copy(alpha = 0.35f),
                        onClick = onShareKhataLink,
                        testTag = "share_khata_link_${customer.id}",
                        modifier = Modifier.weight(0.95f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (failedSmsEntries.isNotEmpty() && onRetrySmsClick != null) {
                val failedTimeFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightRedTint,
                    border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("failed_sms_panel_customer_${customer.id}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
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
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = appColors.dangerAccent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) {
                                        if (failedSmsEntries.size == 1) "১টি SMS পাঠানো যায়নি"
                                        else "${failedSmsEntries.size}টি SMS পাঠানো যায়নি"
                                    } else {
                                        if (failedSmsEntries.size == 1) "1 SMS failed"
                                        else "${failedSmsEntries.size} SMS failed"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.dangerAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = appColors.dangerAccent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onRetrySmsClick() }
                                    .testTag("retry_sms_customer_${customer.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (failedSmsEntries.size > 1) {
                                            if (isBn) "সব আবার পাঠান" else "Retry all failed"
                                        } else {
                                            if (isBn) "আবার পাঠান" else "Retry SMS"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        failedSmsEntries.forEach { failedEntry ->
                            val reasonText = failedEntry.smsError.trim()
                                .ifBlank { com.example.util.CustomerNotificationService.ERROR_GENERIC_FAILURE }
                            val timeText = failedTimeFormat.format(Date(failedEntry.datetime))
                            val retryNote = when {
                                failedEntry.smsRetryCount >= com.example.notifications.KhataSmsRetryWorker.MAX_AUTO_RETRIES ->
                                    if (isBn) " • চেষ্টা শেষ (3/3)" else " • 3/3 retries"
                                failedEntry.smsRetryCount > 0 ->
                                    if (isBn) " • অটো-চেষ্টা ${failedEntry.smsRetryCount}/3" else " • retry ${failedEntry.smsRetryCount}/3"
                                else -> ""
                            }
                            Text(
                                text = "• ₹${com.example.utils.LedgerCalculator.formatMoney(failedEntry.amount)} ($timeText) — " +
                                    (if (isBn) "ব্যর্থ: $reasonText" else "Failed: $reasonText") + retryNote,
                                fontSize = 11.sp,
                                lineHeight = 14.5.sp,
                                color = appColors.dangerAccent,
                                modifier = Modifier.testTag("failed_sms_item_${failedEntry.id}")
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // 5. Unified Bottom Action Row: SMS, WhatsApp, Payment
            val actionHeight = if (isTablet) 48.dp else 44.dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSendSmsClick,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(actionHeight)
                        .testTag("sms_customer_${customer.id}")
                ) {
                    Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "SMS",
                        fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                OutlinedButton(
                    onClick = onSendWhatsAppClick,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(actionHeight)
                        .testTag("whatsapp_customer_${customer.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = appColors.successGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "WhatsApp",
                        fontSize = adaptiveBodySize(11.5.sp, 13.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.successGreen,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Button(
                    onClick = onOpenPaymentDialog,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ThemeSuccessGreen,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(actionHeight)
                        .testTag("payment_customer_${customer.id}")
                ) {
                    Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isBn) "পেমেন্ট" else "Payment",
                        fontSize = adaptiveBodySize(12.sp, 14.sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun KhataStripChipButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    bgColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CustomerKhataQrDialog(
    customer: Customer,
    isBn: Boolean,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val khataUrl = remember(customer.shareToken) {
        KhataUtils.getWebKhataUrl(customer.shareToken)
    }
    val qrBitmap = remember(khataUrl) {
        QrCodeGenerator.generateBitmap(text = khataUrl, pixelSize = 560, quietZone = 4)
    }
    val isDue = customer.balance > 0.01

    val appColors = MaterialTheme.appColors
    val qrAccent = if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)
    val qrTintBg = if (appColors.isDark) Color(0xFF132C2A) else Color(0xFFF0FDFA)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .padding(vertical = 12.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.cardSurface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = CircleShape,
                                color = qrTintBg,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.QrCode2,
                                        contentDescription = null,
                                        tint = qrAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBn) "কাউন্টার খাতা QR" else "Counter Khata QR",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = customer.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isDue) appColors.lightRedTint else appColors.lightGreenTint,
                        border = BorderStroke(
                            1.dp,
                            if (isDue) appColors.dangerAccent.copy(alpha = 0.4f) else appColors.successGreen.copy(alpha = 0.4f)
                        )
                    ) {
                        Text(
                            text = if (isDue) {
                                if (isBn) "মোট বকেয়া: ₹${String.format(Locale.US, "%.2f", customer.balance)}"
                                else "Due Balance: ₹${String.format(Locale.US, "%.2f", customer.balance)}"
                            } else {
                                if (isBn) "কোনো বকেয়া নেই" else "All Settled (₹0.00)"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDue) appColors.dangerAccent else appColors.successGreen,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Keep QR bitmap container pure white for reliable camera scanning in dark mode
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        shadowElevation = 1.dp
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Digital Khata QR for ${customer.name}",
                            modifier = Modifier
                                .padding(14.dp)
                                .size(216.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = khataUrl,
                        fontSize = 11.sp,
                        color = qrAccent,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = if (isBn) {
                            "গ্রাহককে ফোনের ক্যামেরা দিয়ে স্ক্যান করে লাইভ খাতা দেখতে ও UPI পেমেন্ট করতে বলুন"
                        } else {
                            "Ask the customer to scan with their phone camera to view live Khata & pay via UPI"
                        },
                        fontSize = 12.sp,
                        color = appColors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCopyLink,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("qr_dialog_copy_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "লিঙ্ক কপি" else "Copy Link",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Button(
                            onClick = onShareLink,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = appColors.primaryButtonBg,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("qr_dialog_share_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "শেয়ার" else "Share",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}
