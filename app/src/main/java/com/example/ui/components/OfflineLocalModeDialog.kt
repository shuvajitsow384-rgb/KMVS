package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthUser
import com.example.data.sync.SyncStatus
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OfflineLocalModeDialog(
    syncStatus: SyncStatus,
    currentUser: AuthUser?,
    lastSyncTimestamp: Long,
    onSyncNow: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    val isOnline = syncStatus == SyncStatus.LIVE_ACTIVE
    val dateFormat = SimpleDateFormat("hh:mm:ss a, dd MMM", Locale.getDefault())
    val lastSyncFormatted = if (lastSyncTimestamp > 0) dateFormat.format(Date(lastSyncTimestamp)) else "Never"

    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .then(if (tabletWidth) Modifier.heightIn(max = 740.dp) else Modifier)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                // Circular Cloud Icon (matching Screenshot 22-04-26)
                Surface(
                    shape = CircleShape,
                    color = if (isOnline) appColors.lightGreenTint else appColors.lightGoldTint,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isOnline) Icons.Default.CloudDone else Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = if (isOnline) appColors.successGreen else appColors.accentGold,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = if (isOnline) {
                        if (isBn) "অনলাইন ক্লাউড সিঙ্ক সক্রিয়" else "Online Cloud Sync Active"
                    } else {
                        if (isBn) "অফলাইন লোকাল মোড" else "Offline Local Mode"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (isOnline) appColors.successGreen else appColors.accentGold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = if (isOnline) {
                        if (isBn) "রুম ডাটাবেজ এবং ফায়ারস্টোর ক্লাউডের মধ্যে রিয়েল-টাইম ডাটা সিঙ্ক হচ্ছে।"
                        else "Operating with live Firestore cloud connection. All local SQLite changes are synchronised."
                    } else {
                        if (isBn) "স্থানীয় অফলাইন মোডে (Room SQLite) নিরবচ্ছিন্নভাবে চলছে। ইন্টারনেট সংযোগ পেলে সমস্ত পরিবর্তন স্বয়ংক্রিয়ভাবে ফায়ারস্টোরে সিঙ্ক হবে।"
                        else "Operating seamlessly in local offline mode (Room SQLite). All changes will automatically sync to Firebase once internet connects."
                    },
                    fontSize = adaptiveBodySize(13.sp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Details Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "ইন্টারনেট স্ট্যাটাস:" else "Internet Status:",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(if (isOnline) appColors.successGreen else appColors.dangerAccent, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isOnline) (if (isBn) "সংযুক্ত" else "Connected") else (if (isBn) "সংযোগ নেই" else "No Connection"),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isOnline) appColors.successGreen else appColors.dangerAccent
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "ফায়ারবেস একাউন্ট:" else "Firebase Account:",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = currentUser?.email ?: (if (isBn) "লগইন নেই" else "Not logged in"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "সিকিউরিটি রোল:" else "Security Role:",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = currentUser?.role?.name ?: "ADMIN",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.navyPrimary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "সর্বশেষ পূর্ণ সিঙ্ক:" else "Last Full Sync:",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = lastSyncFormatted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Bottom Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismissRequest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                    ) {
                        Text(if (isBn) "বন্ধ করুন" else "Close", fontSize = adaptiveBodySize(14.sp))
                    }

                    Button(
                        onClick = {
                            onSyncNow()
                            onDismissRequest()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                    ) {
                        Icon(imageVector = Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (isBn) "এখনই সিঙ্ক করুন" else "Sync All Now",
                            fontSize = adaptiveBodySize(14.sp),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            }
        }
    }
}
