package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentModesSettingsCard(
    isBn: Boolean,
    paymentModes: List<PaymentModeOption>,
    onOpenManager: () -> Unit
) {
    val visibleModes = remember(paymentModes) { PaymentModeRegistry.visibleModes(paymentModes) }
    val customCount = remember(paymentModes) { PaymentModeRegistry.customModesOnly(paymentModes).size }
    val hiddenCount = remember(paymentModes) { PaymentModeRegistry.customModesOnly(paymentModes).count { it.isHidden } }

    SettingsCardContainer(modifier = Modifier.testTag("payment_modes_settings_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Default.Payments,
                bgColor = SettingsPalette.GreenSoftBg,
                iconTint = SettingsPalette.Green
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "পেমেন্ট মাধ্যম (Payment Modes)" else "Payment Modes",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) {
                        "Cash, UPI, Credit ও কাস্টম মাধ্যম ($customCount টি যোগ করা হয়েছে)"
                    } else {
                        "Built-in Cash, UPI, Credit + $customCount custom" +
                            if (hiddenCount > 0) " ($hiddenCount hidden)" else ""
                    },
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            Button(
                onClick = onOpenManager,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SettingsPalette.Maroon,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("manage_payment_modes_btn")
            ) {
                Text(
                    text = if (isBn) "পরিচালনা" else "Manage",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            visibleModes.forEach { mode ->
                val (bg, fg) = when (mode.behavior) {
                    PaymentModeBehavior.CASH_LIKE -> SettingsPalette.GreenSoftBg to SettingsPalette.Green
                    PaymentModeBehavior.UPI_LIKE -> SettingsPalette.BlueSoftBg to SettingsPalette.Blue
                    PaymentModeBehavior.CREDIT -> SettingsPalette.AmberBg to Color(0xFFB45309)
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = bg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(fg)
                        )
                        Text(
                            text = mode.displayLabel(isBn),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = fg
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PaymentModesManagerDialog(
    isBn: Boolean,
    initialModes: List<PaymentModeOption>,
    onSaveModes: (List<PaymentModeOption>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var modes by remember(initialModes) {
        mutableStateOf(PaymentModeRegistry.normalizeModes(initialModes))
    }
    var editingMode by remember { mutableStateOf<PaymentModeOption?>(null) }
    var showAddForm by remember { mutableStateOf(false) }
    var modePendingDelete by remember { mutableStateOf<PaymentModeOption?>(null) }

    val builtIns = remember(modes) { modes.filter { it.isBuiltIn } }
    val customs = remember(modes) { modes.filter { !it.isBuiltIn }.sortedBy { it.sortOrder } }

    fun persistNext(nextCustomList: List<PaymentModeOption>, toastMsg: String? = null) {
        val normalized = PaymentModeRegistry.normalizeModes(
            builtIns + nextCustomList.mapIndexed { idx, m -> m.copy(sortOrder = builtIns.size + idx) }
        )
        modes = normalized
        onSaveModes(normalized)
        if (!toastMsg.isNullOrBlank()) {
            Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 560.dp)
                .heightIn(max = 720.dp)
                .testTag("payment_modes_manager_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = SettingsPalette.CardSurface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsLeadingBadge(
                        icon = Icons.Default.Payments,
                        bgColor = SettingsPalette.GreenSoftBg,
                        iconTint = SettingsPalette.Green
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "পেমেন্ট মাধ্যম সেটিংস" else "Payment Modes",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "সব কাউন্টার ডিভাইসে এক সাথে সিঙ্ক হয়"
                            } else {
                                "Synced across counter devices via Store Settings"
                            },
                            fontSize = 11.5.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = SettingsPalette.TextSecondary
                        )
                    }
                }

                HorizontalDivider(color = SettingsPalette.CardBorder)

                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Text(
                            text = if (isBn) "বিল্ট-ইন মাধ্যম (মুছে ফেলা যাবে না)" else "BUILT-IN MODES (LOCKED)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextSecondary,
                            letterSpacing = 0.5.sp
                        )
                    }

                    itemsIndexed(builtIns, key = { _, m -> m.id }) { _, mode ->
                        val icon = when (mode.id) {
                            PaymentModeRegistry.ID_CASH -> Icons.Default.Payments
                            PaymentModeRegistry.ID_UPI -> Icons.Default.QrCode
                            else -> Icons.Default.PointOfSale
                        }
                        val (badgeBg, badgeFg) = when (mode.behavior) {
                            PaymentModeBehavior.CASH_LIKE -> SettingsPalette.GreenSoftBg to SettingsPalette.Green
                            PaymentModeBehavior.UPI_LIKE -> SettingsPalette.BlueSoftBg to SettingsPalette.Blue
                            PaymentModeBehavior.CREDIT -> SettingsPalette.AmberBg to Color(0xFFB45309)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SettingsPalette.ScreenBg,
                            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = badgeBg,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = badgeFg,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (mode.nameBn.isNotBlank()) "${mode.nameEn} (${mode.nameBn})" else mode.nameEn,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                    Text(
                                        text = if (isBn) mode.behavior.labelBn else mode.behavior.labelEn,
                                        fontSize = 11.5.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = SettingsPalette.CardSurface,
                                    border = BorderStroke(1.dp, SettingsPalette.CardBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = SettingsPalette.TextSecondary,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = if (isBn) "বিল্ট-ইন" else "Built-in",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SettingsPalette.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "কাস্টম পেমেন্ট মাধ্যম (${customs.size})" else "CUSTOM PAYMENT MODES (${customs.size})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextSecondary,
                                letterSpacing = 0.5.sp
                            )
                            Button(
                                onClick = { showAddForm = true },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SettingsPalette.Maroon,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("add_custom_payment_mode_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "নতুন যোগ করুন" else "Add Mode",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (customs.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SettingsPalette.ScreenBg,
                                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (isBn) "কোনো কাস্টম মাধ্যম যোগ করা হয়নি" else "No custom payment modes yet",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (isBn) {
                                            "যেমন: PhonePe, GPay, Cheque, Bank Transfer যোগ করুন"
                                        } else {
                                            "Add modes like PhonePe, Cheque, or Bank Transfer"
                                        },
                                        fontSize = 11.5.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(customs, key = { _, m -> m.id }) { idx, mode ->
                            val isCashLike = mode.behavior == PaymentModeBehavior.CASH_LIKE
                            val badgeBg = if (isCashLike) SettingsPalette.GreenSoftBg else SettingsPalette.BlueSoftBg
                            val badgeFg = if (isCashLike) SettingsPalette.Green else SettingsPalette.Blue
                            val icon = if (isCashLike) Icons.Default.Payments else Icons.Default.AccountBalance

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SettingsPalette.CardSurface,
                                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (mode.isHidden) 0.62f else 1f)
                                    .testTag("custom_payment_mode_row_${mode.id}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = badgeBg,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = null,
                                                    tint = badgeFg,
                                                    modifier = Modifier.size(18.dp)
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
                                                    text = mode.nameEn,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SettingsPalette.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (mode.isHidden) {
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = SettingsPalette.ScreenBg
                                                    ) {
                                                        Text(
                                                            text = if (isBn) "লুকানো" else "Hidden",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = SettingsPalette.TextSecondary,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            val subtitle = buildString {
                                                if (mode.nameBn.isNotBlank()) {
                                                    append(mode.nameBn)
                                                    append(" • ")
                                                }
                                                append(if (isBn) mode.behavior.labelBn else mode.behavior.labelEn)
                                            }
                                            Text(
                                                text = subtitle,
                                                fontSize = 11.5.sp,
                                                color = badgeFg,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    HorizontalDivider(color = SettingsPalette.CardBorder.copy(alpha = 0.6f))
                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Reorder arrows
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                enabled = idx > 0,
                                                onClick = {
                                                    val mutable = customs.toMutableList()
                                                    val moved = mutable.removeAt(idx)
                                                    mutable.add(idx - 1, moved)
                                                    persistNext(mutable)
                                                },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowUp,
                                                    contentDescription = "Move up",
                                                    tint = if (idx > 0) SettingsPalette.TextPrimary else SettingsPalette.TextSecondary.copy(alpha = 0.35f)
                                                )
                                            }
                                            IconButton(
                                                enabled = idx < customs.lastIndex,
                                                onClick = {
                                                    val mutable = customs.toMutableList()
                                                    val moved = mutable.removeAt(idx)
                                                    mutable.add(idx + 1, moved)
                                                    persistNext(mutable)
                                                },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowDown,
                                                    contentDescription = "Move down",
                                                    tint = if (idx < customs.lastIndex) SettingsPalette.TextPrimary else SettingsPalette.TextSecondary.copy(alpha = 0.35f)
                                                )
                                            }
                                        }

                                        // Hide/Show, Edit, Delete
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    val next = customs.map {
                                                        if (it.id == mode.id) it.copy(isHidden = !it.isHidden) else it
                                                    }
                                                    persistNext(
                                                        next,
                                                        if (!mode.isHidden) {
                                                            if (isBn) "${mode.nameEn} লুকানো হয়েছে" else "${mode.nameEn} hidden from checkout"
                                                        } else {
                                                            if (isBn) "${mode.nameEn} সক্রিয় করা হয়েছে" else "${mode.nameEn} shown in checkout"
                                                        }
                                                    )
                                                },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (mode.isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                    contentDescription = if (mode.isHidden) "Show mode" else "Hide mode",
                                                    tint = SettingsPalette.TextSecondary,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { editingMode = mode },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = "Edit mode",
                                                    tint = SettingsPalette.Blue,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { modePendingDelete = mode },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = "Delete mode",
                                                    tint = Color(0xFFDC2626),
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = SettingsPalette.CardBorder)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text(if (isBn) "সম্পন্ন" else "Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showAddForm || editingMode != null) {
        PaymentModeEditDialog(
            isBn = isBn,
            existing = editingMode,
            existingModes = modes,
            onConfirm = { nameEn, nameBn, behavior ->
                val target = editingMode
                if (target == null) {
                    val created = PaymentModeRegistry.createCustomMode(
                        nameEn = nameEn,
                        nameBn = nameBn,
                        behavior = behavior,
                        sortOrder = builtIns.size + customs.size
                    )
                    persistNext(
                        customs + created,
                        if (isBn) "${created.nameEn} যোগ হয়েছে" else "Added ${created.nameEn}"
                    )
                } else {
                    val updated = customs.map {
                        if (it.id == target.id) {
                            it.copy(
                                nameEn = nameEn.trim(),
                                nameBn = nameBn.trim(),
                                behavior = behavior
                            )
                        } else it
                    }
                    persistNext(
                        updated,
                        if (isBn) "${nameEn.trim()} আপডেট হয়েছে" else "Updated ${nameEn.trim()}"
                    )
                }
                showAddForm = false
                editingMode = null
            },
            onDismiss = {
                showAddForm = false
                editingMode = null
            }
        )
    }

    val deleteTarget = modePendingDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { modePendingDelete = null },
            title = {
                Text(
                    text = if (isBn) "'${deleteTarget.nameEn}' মুছবেন?" else "Delete '${deleteTarget.nameEn}'?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "এই পেমেন্ট মাধ্যমটি নতুন বিলের তালিকা থেকে সরে যাবে। পুরনো বিল, রসিদ ও রিপোর্টে এর নাম ও হিসাব সম্পূর্ণ নিরাপদ থাকবে।"
                    } else {
                        "This mode will be removed from checkout. Past bills, receipts, and reports will keep its name and behavior grouping safely."
                    },
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val remaining = customs.filterNot { it.id == deleteTarget.id }
                        persistNext(
                            remaining,
                            if (isBn) "${deleteTarget.nameEn} মুছে ফেলা হয়েছে" else "Deleted ${deleteTarget.nameEn}"
                        )
                        modePendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White
                    )
                ) {
                    Text(if (isBn) "মুছে ফেলুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { modePendingDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun PaymentModeEditDialog(
    isBn: Boolean,
    existing: PaymentModeOption?,
    existingModes: List<PaymentModeOption>,
    onConfirm: (nameEn: String, nameBn: String, behavior: PaymentModeBehavior) -> Unit,
    onDismiss: () -> Unit
) {
    var nameEn by remember(existing) { mutableStateOf(existing?.nameEn ?: "") }
    var nameBn by remember(existing) { mutableStateOf(existing?.nameBn ?: "") }
    var behavior by remember(existing) {
        mutableStateOf(
            if (existing?.behavior == PaymentModeBehavior.CASH_LIKE) {
                PaymentModeBehavior.CASH_LIKE
            } else {
                PaymentModeBehavior.UPI_LIKE
            }
        )
    }

    val trimmedEn = nameEn.trim()
    val duplicateError = remember(trimmedEn, existing, existingModes) {
        when {
            trimmedEn.isBlank() -> null
            PaymentModeRegistry.isReservedBuiltInName(trimmedEn) ->
                if (isBn) "এটি বিল্ট-ইন মাধ্যমের নাম, অন্য নাম দিন" else "Reserved built-in mode name"
            existingModes.any {
                it.id != existing?.id && it.nameEn.equals(trimmedEn, ignoreCase = true)
            } -> if (isBn) "এই নামে আরেকটি মাধ্যম আছে" else "A payment mode with this name already exists"
            else -> null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existing == null) {
                    if (isBn) "নতুন পেমেন্ট মাধ্যম যোগ করুন" else "Add Payment Mode"
                } else {
                    if (isBn) "পেমেন্ট মাধ্যম সম্পাদনা করুন" else "Edit Payment Mode"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameEn,
                    onValueChange = { if (it.length <= 28) nameEn = it },
                    label = { Text(if (isBn) "নাম (English) *" else "Mode Name (English) *") },
                    placeholder = { Text("e.g. PhonePe, Cheque, Bank Transfer") },
                    singleLine = true,
                    isError = duplicateError != null,
                    supportingText = duplicateError?.let { err -> { Text(err) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("payment_mode_name_en_input")
                )

                OutlinedTextField(
                    value = nameBn,
                    onValueChange = { if (it.length <= 32) nameBn = it },
                    label = { Text(if (isBn) "বাংলা নাম (ঐচ্ছিক)" else "Bengali Name (Optional)") },
                    placeholder = { Text("যেমন: ফোনপে, চেক, ব্যাংক ট্রান্সফার") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("payment_mode_name_bn_input")
                )

                Text(
                    text = if (isBn) "হিসাবের ধরন (Behavior Type)" else "Behavior Type",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextSecondary
                )

                listOf(
                    Triple(
                        PaymentModeBehavior.CASH_LIKE,
                        if (isBn) "নগদ-ধরনের (পরিশোধিত)" else "Cash-like (paid)",
                        if (isBn) "নগদ ক্যাশ গ্রুপে যোগ হবে" else "Grouped with Cash drawer sales"
                    ),
                    Triple(
                        PaymentModeBehavior.UPI_LIKE,
                        if (isBn) "ব্যাংক/UPI-ধরনের (পরিশোধিত)" else "Bank/UPI-like (paid)",
                        if (isBn) "ফোনপে, চেক, ব্যাংক ট্রান্সফার ইত্যাদি" else "For PhonePe, GPay, Cheque, Bank Transfer"
                    )
                ).forEach { (option, title, subtitle) ->
                    val selected = behavior == option
                    val accent = if (option == PaymentModeBehavior.CASH_LIKE) SettingsPalette.Green else SettingsPalette.Blue
                    val tint = if (option == PaymentModeBehavior.CASH_LIKE) SettingsPalette.GreenSoftBg else SettingsPalette.BlueSoftBg
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) tint else SettingsPalette.ScreenBg,
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) accent else SettingsPalette.CardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { behavior = option }
                            .testTag("payment_mode_behavior_${option.key}")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(
                                text = title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) accent else SettingsPalette.TextPrimary
                            )
                            Text(
                                text = subtitle,
                                fontSize = 11.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = trimmedEn.isNotBlank() && duplicateError == null,
                onClick = { onConfirm(trimmedEn, nameBn.trim(), behavior) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SettingsPalette.Maroon,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("save_payment_mode_confirm_btn")
            ) {
                Text(if (isBn) "সংরক্ষণ করুন" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}
