package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.OutlinedTextField
import com.example.ui.screens.StorePreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AdaptiveTwoCardRow
import com.example.util.UpiQrUrlBuilder
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveCenteredPage
import com.example.ui.theme.isTabletWidth

@Composable
fun StoreStaffTab(
    isBn: Boolean,
    storeName: String,
    address: String,
    phone: String,
    proprietor: String,
    upiId: String,
    onlineOrderingEnabled: Boolean,
    homeDeliveryEnabled: Boolean,
    ownerPinEnabled: Boolean,
    activeStaffName: String,
    activeStaffRole: String,
    staffCount: Int,
    pendingRequestsCount: Int,
    visibleCatalogProductsCount: Int,
    totalCatalogProductsCount: Int,
    webReadyPhotosCount: Int,
    photosNeedingUpgradeCount: Int,
    hiddenCatalogProductNames: List<String> = emptyList(),
    lastCatalogPublishResult: com.example.util.PublishCatalogResult? = null,
    lastCatalogPublishedTimestamp: Long,
    isPublishingCatalog: Boolean,
    publishCatalogProgress: Pair<Int, Int>,
    onPublishOnlineCatalogClick: () -> Unit,
    onShowAllHiddenOnlineClick: () -> Unit = {},
    onEditStoreClick: () -> Unit,
    onSaveUpiId: (String) -> Unit,
    onCopyStoreLinkClick: () -> Unit,
    onToggleOnlineOrdering: (Boolean) -> Unit,
    onToggleHomeDelivery: (Boolean) -> Unit,
    onShareOnlineStoreClick: () -> Unit,
    onOpenStoreQrClick: () -> Unit,
    onOpenRequestsClick: () -> Unit,
    onOpenStaffListClick: () -> Unit,
    onOpenAttendanceClick: () -> Unit,
    onOpenPayrollClick: () -> Unit,
    onOpenLogsClick: () -> Unit,
    onChangePinClick: () -> Unit,
    onSwitchProfileClick: () -> Unit
) {
    val isTablet = isTabletWidth()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SettingsPalette.ScreenBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .adaptiveCenteredPage()
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. STORE INFORMATION Maroon Hero Card
            item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("store_information_hero_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    SettingsPalette.Maroon,
                                    SettingsPalette.MaroonDark
                                )
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "দোকানের তথ্য (STORE INFORMATION)" else "STORE INFORMATION",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp,
                                    fontSize = 11.sp
                                ),
                                color = Color.White.copy(alpha = 0.88f)
                            )

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onEditStoreClick() }
                                    .testTag("edit_store_profile_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Edit Store Information",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "সম্পাদনা" else "Edit",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = storeName.ifBlank { "Kali Mata Variety Store" },
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(3.dp))

                        Text(
                            text = address.ifBlank { if (isBn) "ঠিকানা সেট করা নেই" else "No address set" },
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        val ownerDisplay = proprietor.ifBlank { "Store Owner" }
                            .removePrefix("Owner:")
                            .removePrefix("মালিক:")
                            .trim()
                        val phoneTrimmed = phone.trim()
                        val ownerMetaLine = buildString {
                            append(if (isBn) "মালিক: $ownerDisplay" else "Owner: $ownerDisplay")
                            if (phoneTrimmed.isNotBlank()) {
                                append("  •  ")
                                append(if (isBn) "ফোন: $phoneTrimmed" else "Ph: $phoneTrimmed")
                            }
                        }
                        Text(
                            text = ownerMetaLine,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.Gold
                        )
                    }
                }
            }
        }

        // 1b. Store Profile UPI Payment QR Settings (reads/saves directly to store_settings/main_store_profile)
        item {
            var editableUpi by remember(upiId) { mutableStateOf(upiId) }
            LaunchedEffect(upiId) {
                editableUpi = upiId
            }
            val savedVpaValid = UpiQrUrlBuilder.isValidUpiVpa(upiId)
            val trimmedInput = editableUpi.trim()
            val inputValidOrBlank = trimmedInput.isBlank() || UpiQrUrlBuilder.isValidUpiVpa(trimmedInput)
            val hasUnsavedChange = trimmedInput != upiId.trim()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("store_profile_upi_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SettingsPalette.CardSurface),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (savedVpaValid) SettingsPalette.CardBorder else SettingsPalette.AmberText.copy(alpha = 0.5f)
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (savedVpaValid) SettingsPalette.GreenSoftBg else SettingsPalette.AmberBg,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.QrCode2,
                                    contentDescription = null,
                                    tint = if (savedVpaValid) SettingsPalette.Green else SettingsPalette.AmberText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "দোকানের UPI আইডি (পেমেন্ট QR)" else "Store UPI ID (Payment QR)",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            Text(
                                text = if (savedVpaValid) {
                                    if (isBn) "রসিদে QR ও UPI লাইন প্রিন্টের জন্য সক্রিয়" else "Active on printed receipts & payment QR codes"
                                } else {
                                    if (isBn) "সঠিক UPI VPA (name@handle) দিন" else "Saved in Store Profile (store_settings/main_store_profile)"
                                },
                                fontSize = 11.5.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }
                        if (savedVpaValid) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Valid UPI ID",
                                tint = SettingsPalette.Green,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (!savedVpaValid) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SettingsPalette.AmberBg,
                            border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("store_profile_upi_missing_warning")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = SettingsPalette.AmberText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isBn) {
                                        "পেমেন্ট QR কোড প্রিন্ট করতে আপনার UPI ID সেট করুন"
                                    } else {
                                        "Set your UPI ID to print payment QR codes"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.AmberText
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = editableUpi,
                        onValueChange = { editableUpi = it },
                        label = { Text(if (isBn) "UPI ID (যেমন: name@bank)" else "UPI ID (format: name@handle)") },
                        placeholder = { Text("yourname@okaxis") },
                        singleLine = true,
                        isError = !inputValidOrBlank,
                        supportingText = if (!inputValidOrBlank) {
                            {
                                Text(
                                    text = if (isBn) {
                                        "সঠিক ফরম্যাট দিন (যেমন: name@okaxis), প্লেসহোল্ডার গ্রহণযোগ্য নয়"
                                    } else {
                                        "Enter a valid UPI ID (name@handle); placeholder values are not allowed"
                                    },
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 11.sp
                                )
                            }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("store_profile_upi_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = { onSaveUpiId(trimmedInput) },
                        enabled = inputValidOrBlank && hasUnsavedChange,
                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("store_profile_upi_save_button")
                    ) {
                        Text(
                            text = if (isBn) "UPI ID সংরক্ষণ করুন" else "Save UPI ID",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // 2 & 3. Online Store & Delivery + Staff & Access Control (2 columns on Expanded tablet)
        item {
            AdaptiveTwoCardRow(
                spacing = 14.dp,
                first = {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_store_delivery_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SettingsPalette.CardSurface),
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = SettingsPalette.BlueSoftBg,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.ShoppingBag,
                                    contentDescription = null,
                                    tint = SettingsPalette.Blue,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "অনলাইন স্টোর ও ডেলিভারি" else "Online Store & Delivery",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            Text(
                                text = if (isBn) "ওয়েব শপ ও কাস্টমার চেকআউট নিয়ন্ত্রণ" else "Web shop & customer checkout controls",
                                fontSize = 12.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }

                        OutlinedButton(
                            onClick = onCopyStoreLinkClick,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(if (isTablet) 48.dp else 36.dp)
                                .testTag("copy_online_store_link_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy Link",
                                tint = SettingsPalette.Blue,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isBn) "লিঙ্ক" else "Link",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.Blue
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Online Ordering Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (isBn) "অনলাইন অর্ডারিং" else "Online Ordering",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.TextPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPillBadge(
                                    text = if (onlineOrderingEnabled) {
                                        if (isBn) "সক্রিয়" else "ACTIVE"
                                    } else {
                                        if (isBn) "বিরতি" else "PAUSED"
                                    },
                                    bgColor = if (onlineOrderingEnabled) SettingsPalette.GreenSoftBg else SettingsPalette.AmberBg,
                                    textColor = if (onlineOrderingEnabled) SettingsPalette.Green else SettingsPalette.AmberText
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = if (isBn) {
                                    "বন্ধ করলে ওয়েব শপে অনলাইন অর্ডার সাময়িকভাবে স্থগিত থাকবে।"
                                } else {
                                    "When turned off, online ordering on the web shop is temporarily paused."
                                },
                                fontSize = 12.sp,
                                color = SettingsPalette.TextSecondary,
                                lineHeight = 16.sp
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Switch(
                            checked = onlineOrderingEnabled,
                            onCheckedChange = onToggleOnlineOrdering,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = SettingsPalette.Green,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = SettingsPalette.CardBorder,
                                uncheckedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier.testTag("online_ordering_switch")
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 14.dp),
                        color = SettingsPalette.Divider
                    )

                    // Home Delivery Service Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.LocalShipping,
                                    contentDescription = null,
                                    tint = SettingsPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "হোম ডেলিভারি পরিষেবা" else "Home Delivery Service",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.TextPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPillBadge(
                                    text = if (homeDeliveryEnabled) {
                                        if (isBn) "ডেলিভারি চালু" else "DELIVERY ON"
                                    } else {
                                        if (isBn) "শুধু পিকআপ" else "PICKUP ONLY"
                                    },
                                    bgColor = if (homeDeliveryEnabled) SettingsPalette.GreenSoftBg else SettingsPalette.AmberBg,
                                    textColor = if (homeDeliveryEnabled) SettingsPalette.Green else SettingsPalette.AmberText
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = if (isBn) {
                                    "বন্ধ থাকলে চেকআউটে হোম ডেলিভারি লুকানো থাকবে এবং গ্রাহক শুধু স্টোর পিকআপ বেছে নিতে পারবেন।"
                                } else {
                                    "When disabled, home delivery is hidden at checkout and customers can only choose Store Pickup."
                                },
                                fontSize = 12.sp,
                                color = SettingsPalette.TextSecondary,
                                lineHeight = 16.sp
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Switch(
                            checked = homeDeliveryEnabled,
                            onCheckedChange = onToggleHomeDelivery,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = SettingsPalette.Green,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = Color(0xFFE5E7EB),
                                uncheckedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier.testTag("home_delivery_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bottom Action Buttons: Share Online Store & Store QR Code
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onShareOnlineStoreClick,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Blue),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("share_online_store_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "অনলাইন স্টোর শেয়ার" else "Share Online Store",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenStoreQrClick,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("store_qr_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCode2,
                                contentDescription = null,
                                tint = SettingsPalette.Blue,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "স্টোর QR কোড" else "Store QR Code",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.Blue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
                },
                second = {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("staff_access_control_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SettingsPalette.CardSurface),
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // Tier 1: Icon + Title + Full Active Profile Status (never squeezed/truncated)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = SettingsPalette.SubtleSurface,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Badge,
                                    contentDescription = null,
                                    tint = SettingsPalette.NavyIcon,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "কর্মচারী ও অ্যাক্সেস নিয়ন্ত্রণ" else "Staff & Access Control",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SettingsPalette.AmberSoftBg
                            ) {
                                Text(
                                    text = "$activeStaffName ($activeStaffRole)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.AmberText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Tier 2: Balanced Requests (with live pending badge) & Staff List actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenRequestsClick,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (pendingRequestsCount > 0) SettingsPalette.Maroon else Color(0xFFD1D5DB)
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("staff_requests_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.HowToReg,
                                contentDescription = null,
                                tint = if (pendingRequestsCount > 0) SettingsPalette.Maroon else SettingsPalette.Navy,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "অনুরোধ" else "Requests",
                                fontSize = adaptiveBodySize(12.5.sp, 14.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = if (pendingRequestsCount > 0) SettingsPalette.Maroon else SettingsPalette.Navy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (pendingRequestsCount > 0) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = SettingsPalette.Maroon
                                ) {
                                    Text(
                                        text = if (pendingRequestsCount > 99) "99+" else pendingRequestsCount.toString(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onOpenStaffListClick,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("staff_list_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GroupAdd,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (staffCount > 0) {
                                    "${if (isBn) "কর্মী" else "Staff List"} ($staffCount)"
                                } else {
                                    if (isBn) "কর্মী তালিকা" else "Staff List"
                                },
                                fontSize = adaptiveBodySize(12.5.sp, 14.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Quick Action Row: Attendance | Payroll | Logs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StaffQuickActionTile(
                            icon = Icons.Outlined.EventAvailable,
                            iconTint = SettingsPalette.Green,
                            label = if (isBn) "হাজিরা" else "Attendance",
                            onClick = onOpenAttendanceClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("staff_attendance_button")
                        )
                        StaffQuickActionTile(
                            icon = Icons.Outlined.Payments,
                            iconTint = Color(0xFFCA8A04),
                            label = if (isBn) "বেতন" else "Payroll",
                            onClick = onOpenPayrollClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("staff_payroll_button")
                        )
                        StaffQuickActionTile(
                            icon = Icons.Outlined.History,
                            iconTint = SettingsPalette.Navy,
                            label = if (isBn) "লগস" else "Logs",
                            onClick = onOpenLogsClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("staff_logs_button")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Owner PIN Protection inner box
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SettingsPalette.SubtleSurface,
                        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (ownerPinEnabled) Icons.Default.Lock else Icons.Outlined.LockOpen,
                                contentDescription = null,
                                tint = if (ownerPinEnabled) SettingsPalette.Green else SettingsPalette.AmberText,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (ownerPinEnabled) {
                                        if (isBn) "মালিক পিন সুরক্ষা: সক্রিয়" else "Owner PIN Protection: Active"
                                    } else {
                                        if (isBn) "মালিক পিন সুরক্ষা: নিষ্ক্রিয়" else "Owner PIN Protection: Inactive"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.TextPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "লাভ দেখা, সেটিংস, ছাড় ও ইতিহাস সম্পাদনা মালিকের পিনে সুরক্ষিত"
                                    } else {
                                        "Prompts for Owner PIN before profit view, settings, discounts & bill deletes"
                                    },
                                    fontSize = 11.sp,
                                    color = SettingsPalette.TextSecondary,
                                    lineHeight = 14.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onChangePinClick,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("change_owner_pin_button")
                            ) {
                                Text(
                                    text = if (ownerPinEnabled) {
                                        if (isBn) "পিন বদলান" else "Change PIN"
                                    } else {
                                        if (isBn) "পিন সেট করুন" else "Set PIN"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Switch Active Staff / Employee Profile button
                    OutlinedButton(
                        onClick = onSwitchProfileClick,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF94A3B8)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("switch_staff_profile_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwitchAccount,
                            contentDescription = null,
                            tint = SettingsPalette.Navy,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "সক্রিয় কর্মী / প্রোফাইল পরিবর্তন করুন" else "Switch Active Staff / Employee Profile",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                }
            }
                }
            )
        }

        // 4. Online Store Catalog Publisher Card
        item {
            val (doneCount, totalCount) = publishCatalogProgress
            val lastPublishedText = if (lastCatalogPublishedTimestamp <= 0L) {
                if (isBn) "কখনও না" else "Never"
            } else {
                StorePreferences.formatTimestamp(lastCatalogPublishedTimestamp)
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_store_catalog_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = SettingsPalette.CardSurface),
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = SettingsPalette.GreenSoftBg,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Storefront,
                                    contentDescription = null,
                                    tint = SettingsPalette.Green,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "অনলাইন স্টোর" else "Online Store",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "পাবলিক ক্যাটালগে পণ্য, দাম ও স্টক সিঙ্ক করুন"
                                } else {
                                    "Sync safe public catalog (no cost or supplier fields)"
                                },
                                fontSize = 12.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }

                        StatusPillBadge(
                            text = if (isBn) "${visibleCatalogProductsCount}টি দৃশ্যমান" else "$visibleCatalogProductsCount VISIBLE",
                            bgColor = SettingsPalette.GreenSoftBg,
                            textColor = SettingsPalette.Green
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SettingsPalette.SubtleSurface,
                        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("online_catalog_visible_count"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.Visibility,
                                        contentDescription = null,
                                        tint = SettingsPalette.Green,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "দৃশ্যমান পণ্য" else "Visible products",
                                        fontSize = 12.5.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                                Text(
                                    text = if (isBn) {
                                        "${visibleCatalogProductsCount}টি / মোট ${totalCatalogProductsCount}টি"
                                    } else {
                                        "$visibleCatalogProductsCount of $totalCatalogProductsCount"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SettingsPalette.TextPrimary
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("online_catalog_photos_count"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.PhotoLibrary,
                                        contentDescription = null,
                                        tint = if (photosNeedingUpgradeCount > 0) SettingsPalette.Gold else SettingsPalette.Green,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "ক্যাটালগ ছবি" else "Catalog photos",
                                        fontSize = 12.5.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                                Text(
                                    text = if (photosNeedingUpgradeCount > 0) {
                                        if (isBn) {
                                            "${webReadyPhotosCount}টি প্রস্তুত · ${photosNeedingUpgradeCount}টি সিঙ্ক বাকি"
                                        } else {
                                            "$webReadyPhotosCount ready · $photosNeedingUpgradeCount to sync"
                                        }
                                    } else {
                                        if (isBn) {
                                            "${webReadyPhotosCount}টি / মোট ${totalCatalogProductsCount}টি"
                                        } else {
                                            "$webReadyPhotosCount of $totalCatalogProductsCount ready"
                                        }
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (photosNeedingUpgradeCount > 0) SettingsPalette.Gold else SettingsPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("online_catalog_last_published"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.Schedule,
                                        contentDescription = null,
                                        tint = SettingsPalette.Blue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "সর্বশেষ প্রকাশ" else "Last published",
                                        fontSize = 12.5.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                                Text(
                                    text = lastPublishedText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (lastCatalogPublishResult?.cloudVerified == true) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("online_catalog_cloud_verified_row"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = SettingsPalette.Green,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isBn) "ক্লাউডে যাচাইকৃত" else "Verified in cloud",
                                            fontSize = 12.5.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                    }
                                    Text(
                                        text = if (isBn) {
                                            "${lastCatalogPublishResult.cloudVisibleCount} দৃশ্যমান • ${lastCatalogPublishResult.cloudPhotoCount} ছবি লাইভ"
                                        } else {
                                            "${lastCatalogPublishResult.cloudVisibleCount} live • ${lastCatalogPublishResult.cloudPhotoCount} photos"
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.Green,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (hiddenCatalogProductNames.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val previewNames = hiddenCatalogProductNames.take(3).joinToString(", ")
                        val extraHidden = hiddenCatalogProductNames.size - 3
                        val namesSummary = if (extraHidden > 0) "$previewNames (+$extraHidden)" else previewNames
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SettingsPalette.AmberBg,
                            border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hidden_catalog_products_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = SettingsPalette.AmberText,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) {
                                            "ওয়েব শপে লুকানো: $namesSummary"
                                        } else {
                                            "Hidden from web shop: $namesSummary"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.AmberText
                                    )
                                }
                                OutlinedButton(
                                    onClick = onShowAllHiddenOnlineClick,
                                    enabled = !isPublishingCatalog,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.55f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("show_all_hidden_online_button")
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "সব লুকানো পণ্য অনলাইনে দেখান (${hiddenCatalogProductNames.size})"
                                        } else {
                                            "Make All Visible Online (${hiddenCatalogProductNames.size})"
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.AmberText
                                    )
                                }
                            }
                        }
                    }

                    val failedPhotoNames = lastCatalogPublishResult?.unreadablePhotoProductNames.orEmpty()
                    if (failedPhotoNames.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val photoNamesSummary = failedPhotoNames.take(3).joinToString(", ") +
                            if (failedPhotoNames.size > 3) " (+${failedPhotoNames.size - 3})" else ""
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SettingsPalette.AmberBg,
                            border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unreadable_catalog_photos_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = SettingsPalette.AmberText,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isBn) {
                                        "স্টক থেকে ছবি পুনরায় নির্বাচন করুন: $photoNamesSummary"
                                    } else {
                                        "Photo permission expired — re-pick in Stock: $photoNamesSummary"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SettingsPalette.AmberText
                                )
                            }
                        }
                    }

                    if (isPublishingCatalog) {
                        Spacer(modifier = Modifier.height(12.dp))
                        if (totalCount > 0) {
                            LinearProgressIndicator(
                                progress = { (doneCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) },
                                color = SettingsPalette.Green,
                                trackColor = Color(0xFFE2E8F0),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .testTag("publish_online_catalog_progress")
                            )
                        } else {
                            LinearProgressIndicator(
                                color = SettingsPalette.Green,
                                trackColor = Color(0xFFE2E8F0),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .testTag("publish_online_catalog_progress")
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isBn) {
                                "প্রকাশ করা হচ্ছে ($doneCount / $totalCount)..."
                            } else {
                                "Publishing ($doneCount / $totalCount)..."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.Green
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = onPublishOnlineCatalogClick,
                        enabled = !isPublishingCatalog,
                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("publish_online_catalog_button")
                    ) {
                        if (isPublishingCatalog) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Default.CloudUpload,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (isBn) "অনলাইন ক্যাটালগ প্রকাশ করুন" else "Publish online catalog",
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun StatusPillBadge(
    text: String,
    bgColor: Color,
    textColor: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun StaffQuickActionTile(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTablet = isTabletWidth()
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SettingsPalette.ElevatedSurface,
        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
        modifier = modifier
            .height(if (isTablet) 48.dp else 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = SettingsPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
