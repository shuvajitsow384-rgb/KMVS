package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.StorePreferences
import com.example.util.CompleteOrderCheckoutLogic
import com.example.util.HostingProjectAlignment
import com.example.util.PublicBillHelper

/**
 * Settings > Billing card controlling Delivery Charge policy (applies to Delivery orders only)
 * and the post-completion WhatsApp bill link offer toggle.
 */
@Composable
fun DeliveryChargeSettingsCard(
    isBn: Boolean,
    onDeliveryChargeSettingsChanged: (enabled: Boolean, chargePaise: Long, freeAbovePaise: Long) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(StorePreferences.isDeliveryChargeEnabled(context)) }
    var chargeText by remember {
        mutableStateOf(
            formatPaiseInputClean(StorePreferences.getDeliveryChargePaise(context))
        )
    }
    var freeAboveText by remember {
        mutableStateOf(
            formatPaiseInputClean(StorePreferences.getFreeDeliveryAbovePaise(context))
        )
    }
    var offerWhatsappAfterCompletion by remember {
        mutableStateOf(StorePreferences.isOfferWhatsappBillAfterCompletion(context))
    }

    SettingsCardContainer(modifier = Modifier.testTag("delivery_charge_settings_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Default.LocalShipping,
                bgColor = SettingsPalette.MaroonSoftBg,
                iconTint = SettingsPalette.Maroon
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "ডেলিভারি চার্জ" else "Delivery Charge",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) {
                        "শুধুমাত্র ডেলিভারি অর্ডারে প্রযোজ্য (পিকআপে নয়)"
                    } else {
                        "Applies only to Delivery orders (never Pickup)"
                    },
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    enabled = checked
                    StorePreferences.setDeliveryChargeEnabled(context, checked)
                    val curCharge = CompleteOrderCheckoutLogic.parseNonNegativeRupeesToPaise(
                        chargeText.ifBlank { "0" }
                    ) ?: StorePreferences.getDeliveryChargePaise(context)
                    val curFreeAbove = CompleteOrderCheckoutLogic.parseNonNegativeRupeesToPaise(
                        freeAboveText.ifBlank { "0" }
                    ) ?: StorePreferences.getFreeDeliveryAbovePaise(context)
                    onDeliveryChargeSettingsChanged(checked, curCharge, curFreeAbove)
                },
                colors = SwitchDefaults.colors(checkedTrackColor = SettingsPalette.Maroon),
                modifier = Modifier.testTag("delivery_charge_enabled_switch")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = chargeText,
                onValueChange = { raw ->
                    if (CompleteOrderCheckoutLogic.isAcceptableDecimalInput(raw)) {
                        chargeText = raw
                    }
                },
                label = { Text(if (isBn) "ডেলিভারি চার্জ (₹)" else "Delivery charge (₹)", fontSize = 12.sp) },
                placeholder = { Text("20") },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("delivery_charge_amount_input")
            )
            OutlinedTextField(
                value = freeAboveText,
                onValueChange = { raw ->
                    if (CompleteOrderCheckoutLogic.isAcceptableDecimalInput(raw)) {
                        freeAboveText = raw
                    }
                },
                label = { Text(if (isBn) "ফ্রি ডেলিভারি (₹ এর উপরে)" else "Free delivery above (₹)", fontSize = 12.sp) },
                placeholder = { Text("500") },
                supportingText = {
                    Text(
                        text = if (isBn) "0 = কখনোই ফ্রি নয়" else "0 = never free",
                        fontSize = 10.sp
                    )
                },
                singleLine = true,
                enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("free_delivery_above_input")
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Button(
            onClick = {
                val parsedCharge = CompleteOrderCheckoutLogic.parseNonNegativeRupeesToPaise(
                    chargeText.ifBlank { "0" }
                ) ?: 2_000L
                val parsedFreeAbove = CompleteOrderCheckoutLogic.parseNonNegativeRupeesToPaise(
                    freeAboveText.ifBlank { "0" }
                ) ?: 0L
                StorePreferences.setDeliveryChargePaise(context, parsedCharge)
                StorePreferences.setFreeDeliveryAbovePaise(context, parsedFreeAbove)
                chargeText = formatPaiseInputClean(parsedCharge)
                freeAboveText = formatPaiseInputClean(parsedFreeAbove)
                onDeliveryChargeSettingsChanged(enabled, parsedCharge, parsedFreeAbove)
                Toast.makeText(
                    context,
                    if (isBn) "ডেলিভারি চার্জ সেটিংস সংরক্ষিত হয়েছে" else "Delivery charge settings saved",
                    Toast.LENGTH_SHORT
                ).show()
            },
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_delivery_charge_settings_button")
        ) {
            Text(
                text = if (isBn) "ডেলিভারি চার্জ সংরক্ষণ করুন" else "Save Delivery Settings",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 12.dp),
            color = SettingsPalette.Divider
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "বিলের পর WhatsApp লিংক দেখান" else "Offer WhatsApp bill link after completion",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) {
                        "অর্ডার সম্পন্ন হলে গ্রাহকের সাথে ডিজিটাল বিল লিংক শেয়ার করুন"
                    } else {
                        "Show 'Send bill on WhatsApp' after completing an online order"
                    },
                    fontSize = 11.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            Switch(
                checked = offerWhatsappAfterCompletion,
                onCheckedChange = { checked ->
                    offerWhatsappAfterCompletion = checked
                    StorePreferences.setOfferWhatsappBillAfterCompletion(context, checked)
                },
                colors = SwitchDefaults.colors(checkedTrackColor = SettingsPalette.Green),
                modifier = Modifier.testTag("offer_whatsapp_bill_switch")
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 12.dp),
            color = SettingsPalette.Divider
        )

        var defaultRoundOffMode by remember {
            mutableStateOf(StorePreferences.getDefaultPosRoundOffMode(context))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("default_pos_round_off_section")
        ) {
            Text(
                text = if (isBn) "নতুন বিলের ডিফল্ট রাউন্ড-অফ মোড" else "Default POS Round-Off Mode (New Bills)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SettingsPalette.TextPrimary
            )
            Text(
                text = if (isBn) {
                    "প্রতিটি বিল সম্পন্ন হওয়ার পর রাউন্ড-অফ এই ডিফল্ট মোডে রিসেট হবে"
                } else {
                    "Each completed, held, or cleared POS bill resets Round-Off to this default mode"
                },
                fontSize = 11.sp,
                color = SettingsPalette.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.example.util.RoundOffMode.entries.forEach { modeOpt ->
                    val isSelected = defaultRoundOffMode == modeOpt
                    Surface(
                        onClick = {
                            defaultRoundOffMode = modeOpt
                            StorePreferences.setDefaultPosRoundOffMode(context, modeOpt)
                            Toast.makeText(
                                context,
                                if (isBn) {
                                    "ডিফল্ট রাউন্ড-অফ: ${modeOpt.label(true)}"
                                } else {
                                    "Default Round-Off: ${modeOpt.label(false)}"
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) SettingsPalette.MaroonSoftBg else SettingsPalette.CardSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) SettingsPalette.Maroon else SettingsPalette.CardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("default_round_off_mode_${modeOpt.key.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = modeOpt.label(isBn),
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) SettingsPalette.Maroon else SettingsPalette.TextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Startup check banner shown in Settings whenever the public hosting site and the app's
 * Firebase project do not match.
 */
@Composable
fun HostingProjectMismatchBanner(
    isBn: Boolean,
    modifier: Modifier = Modifier
) {
    val alignment: HostingProjectAlignment = remember {
        val appProjectId = runCatching {
            com.google.firebase.FirebaseApp.getInstance().options.projectId
        }.getOrNull()
        PublicBillHelper.checkProjectAlignment(
            appProjectId = appProjectId,
            hostingBaseUrl = PublicBillHelper.DEFAULT_HOSTING_BASE_URL
        )
    }

    if (alignment.isAligned) return

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFFFFBEB),
        border = BorderStroke(1.5.dp, Color(0xFFF59E0B)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("firebase_project_mismatch_banner")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = "Project mismatch warning",
                tint = Color(0xFFB45309),
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "Firebase প্রজেক্ট মিলছে না" else "Firebase Project Mismatch",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF92400E)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isBn) alignment.warningMessageBn else alignment.warningMessageEn,
                    fontSize = 11.5.sp,
                    color = Color(0xFF78350F),
                    lineHeight = 16.sp
                )
            }
        }
    }
}

private fun formatPaiseInputClean(paise: Long): String {
    val safe = paise.coerceAtLeast(0L)
    return if (safe % 100L == 0L) {
        (safe / 100L).toString()
    } else {
        CompleteOrderCheckoutLogic.formatPaisePlain(safe)
    }
}
