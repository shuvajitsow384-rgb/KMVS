package com.example.ui.components

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.OnlineOrder
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.appColors
import com.example.util.ThermalPrintingService
import java.util.Locale

/**
 * Compact fallback dialog shown when one-tap thermal printing has no saved/paired printer
 * or encounters a Bluetooth connection error. Selecting any paired device saves it as the
 * default thermal printer and immediately prints the order slip; users can also fall back
 * to printing the full Online Order PDF slip.
 */
@SuppressLint("MissingPermission")
@Composable
fun OnlineOrderPrintFallbackDialog(
    order: OnlineOrder,
    errorMessage: String?,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSelectPrinterAndPrint: (BluetoothDevice) -> Unit,
    onPrintPdfFallback: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors

    var refreshTick by remember { mutableIntStateOf(0) }
    val savedAddress = remember(refreshTick) { StorePreferences.getDefaultPrinterAddress(context) }
    val hasBtPermission = remember(refreshTick) { ThermalPrintingService.hasBluetoothPermission(context) }
    val isBtEnabled = remember(refreshTick) {
        try {
            BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
        } catch (_: Exception) {
            false
        }
    }

    val pairedDevices = remember(refreshTick) {
        ThermalPrintingService.getPairedPrinters(context)
            .sortedWith(
                compareByDescending<BluetoothDevice> {
                    savedAddress.isNotBlank() && it.address.equals(savedAddress, ignoreCase = true)
                }.thenByDescending {
                    ThermalPrintingService.isLikelyPrinter(it)
                }.thenBy {
                    try { it.name ?: "" } catch (_: Exception) { "" }
                }
            )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 16.dp)
                .testTag("online_order_print_fallback_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = appColors.cardSurface,
            border = BorderStroke(1.dp, appColors.cardBorder),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.infoTint
                        ) {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = null,
                                tint = appColors.infoAccent,
                                modifier = Modifier
                                    .padding(9.dp)
                                    .size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "থার্মাল প্রিন্টার নির্বাচন" else "Select Thermal Printer",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = "#${order.orderNumber} • ${order.customerName} • ₹${
                                    String.format(Locale.US, "%.2f", order.effectiveFinalTotal)
                                }",
                                style = MaterialTheme.typography.bodySmall,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("fallback_close_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                            tint = appColors.textSecondary
                        )
                    }
                }

                // Error Banner (when Bluetooth connection or print failed)
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.lightRedTint,
                        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = appColors.dangerAccent,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Device list or Bluetooth empty state
                if (!isBtEnabled || !hasBtPermission || pairedDevices.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (!isBtEnabled) Icons.Default.BluetoothDisabled else Icons.Default.Bluetooth,
                                contentDescription = null,
                                tint = appColors.textSecondary,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = when {
                                    !hasBtPermission -> if (isBn) "ব্লুটুথ অনুমতি দেওয়া হয়নি" else "Bluetooth permission not granted"
                                    !isBtEnabled -> if (isBn) "ব্লুটুথ বন্ধ আছে" else "Bluetooth is turned off"
                                    else -> if (isBn) "কোনো পেয়ার করা ব্লুটুথ প্রিন্টার পাওয়া যায়নি" else "No paired Bluetooth printers found"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "ব্লুটুথ চালু করে আপনার থার্মাল প্রিন্টার পেয়ার করুন, অথবা নিচে থেকে PDF স্লিপ প্রিন্ট করুন।"
                                } else {
                                    "Turn on Bluetooth and pair your thermal printer in Settings, or print a PDF slip below."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = appColors.textSecondary
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                        } catch (_: Exception) {
                                            Toast.makeText(
                                                context,
                                                if (isBn) "ব্লুটুথ সেটিংস খোলা যায়নি" else "Could not open Bluetooth settings",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("fallback_bt_settings_button"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "ব্লুটুথ সেটিংস" else "Bluetooth Settings",
                                        fontSize = 12.sp
                                    )
                                }

                                OutlinedButton(
                                    onClick = { refreshTick++ },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("fallback_refresh_bt_button"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "রিফ্রেশ" else "Refresh",
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isBn) {
                                "প্রিন্ট করতে একটি প্রিন্টারে ট্যাপ করুন (ডিফল্ট হিসেবে সংরক্ষিত হবে)"
                            } else {
                                "Tap a printer to save as default & print immediately"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { refreshTick++ },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("fallback_refresh_list_icon")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = if (isBn) "রিফ্রেশ" else "Refresh printers",
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .testTag("fallback_printer_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(pairedDevices, key = { it.address }) { device ->
                            val deviceName = remember(device) {
                                try {
                                    device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Device"
                                } catch (_: Exception) {
                                    "Bluetooth Device"
                                }
                            }
                            val isSavedDefault = savedAddress.isNotBlank() &&
                                device.address.equals(savedAddress, ignoreCase = true)
                            val isPrinter = remember(device) { ThermalPrintingService.isLikelyPrinter(device) }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        StorePreferences.setDefaultPrinter(context, deviceName, device.address)
                                        onSelectPrinterAndPrint(device)
                                    }
                                    .testTag("fallback_printer_item_${device.address}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSavedDefault) appColors.lightGreenTint else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (isSavedDefault) 1.5.dp else 1.dp,
                                    color = if (isSavedDefault) appColors.successGreen else appColors.cardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPrinter) Icons.Default.Print else Icons.Default.Bluetooth,
                                        contentDescription = null,
                                        tint = if (isSavedDefault) appColors.successGreen else appColors.infoAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = deviceName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isSavedDefault) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = appColors.successGreen.copy(alpha = 0.16f)
                                                ) {
                                                    Text(
                                                        text = if (isBn) "ডিফল্ট" else "Default",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = appColors.successGreen,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = device.address,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = appColors.textSecondary
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isSavedDefault) Icons.Default.CheckCircle else Icons.Default.Print,
                                        contentDescription = if (isBn) "প্রিন্ট করুন" else "Print",
                                        tint = if (isSavedDefault) appColors.successGreen else appColors.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = appColors.cardBorder)

                // Footer actions: Print PDF Fallback + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("fallback_cancel_button")
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel")
                    }

                    Button(
                        onClick = onPrintPdfFallback,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("fallback_print_pdf_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "PDF স্লিপ প্রিন্ট" else "Print PDF Slip",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
