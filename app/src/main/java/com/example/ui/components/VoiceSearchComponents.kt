package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.util.PosCartLogic
import com.example.util.StagedVoiceLine
import com.example.util.VoiceCartUndoBatch
import com.example.util.VoiceMatchConfidence
import com.example.util.VoiceProductMatch
import java.util.Locale

/**
 * Live 5-bar RMS audio level indicator driven by SpeechRecognizer.onRmsChanged.
 */
@Composable
fun VoiceRmsWaveformBars(
    rmsLevel: Float,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    val clamped = rmsLevel.coerceIn(0f, 1f)
    val multipliers = listOf(0.55f, 0.85f, 1.0f, 0.82f, 0.58f)
    Row(
        modifier = modifier.height(26.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        multipliers.forEachIndexed { idx, mult ->
            val targetHeight = if (isListening) {
                (6f + (18f * clamped * mult) + if (idx == 2) 2f else 0f).dp
            } else {
                5.dp
            }
            val barHeight by animateDpAsState(
                targetValue = targetHeight,
                animationSpec = tween(durationMillis = 90),
                label = "voice_rms_bar_$idx"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(barHeight)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        if (isListening) MaterialTheme.colorScheme.primary
                        else MaterialTheme.appColors.textMuted.copy(alpha = 0.45f)
                    )
            )
        }
    }
}

/**
 * Horizontal pill strip for quick rush-hour counter toggles:
 * Hands-Free, Auto-Add, Sound, Speak, and Gemini AI Boost.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceQuickToggleStrip(
    continuousMode: Boolean,
    autoAddSingleMatch: Boolean,
    soundFeedbackEnabled: Boolean,
    spokenConfirmEnabled: Boolean,
    aiBoostEnabled: Boolean,
    isBn: Boolean,
    onToggleContinuousMode: (Boolean) -> Unit,
    onToggleAutoAdd: (Boolean) -> Unit,
    onToggleSoundFeedback: (Boolean) -> Unit,
    onToggleSpokenConfirm: (Boolean) -> Unit,
    onToggleAiBoost: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        VoiceToggleChip(
            label = if (isBn) "একটানা" else "Hands-Free",
            icon = Icons.Default.Loop,
            checked = continuousMode,
            onClick = { onToggleContinuousMode(!continuousMode) },
            testTag = "voice_toggle_continuous"
        )
        VoiceToggleChip(
            label = if (isBn) "অটো যোগ" else "Auto-Add",
            icon = Icons.Default.FlashOn,
            checked = autoAddSingleMatch,
            onClick = { onToggleAutoAdd(!autoAddSingleMatch) },
            testTag = "voice_auto_add_switch"
        )
        VoiceToggleChip(
            label = if (isBn) "AI বুস্ট" else "AI Boost",
            icon = Icons.Default.AutoAwesome,
            checked = aiBoostEnabled,
            onClick = { onToggleAiBoost(!aiBoostEnabled) },
            testTag = "voice_toggle_ai_boost"
        )
        VoiceToggleChip(
            label = if (isBn) "শব্দ" else "Sound",
            icon = if (soundFeedbackEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
            checked = soundFeedbackEnabled,
            onClick = { onToggleSoundFeedback(!soundFeedbackEnabled) },
            testTag = "voice_toggle_sound"
        )
        VoiceToggleChip(
            label = if (isBn) "বলবে" else "Speak",
            icon = Icons.Default.RecordVoiceOver,
            checked = spokenConfirmEnabled,
            onClick = { onToggleSpokenConfirm(!spokenConfirmEnabled) },
            testTag = "voice_toggle_speak"
        )
    }
}

@Composable
private fun VoiceToggleChip(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (checked) MaterialTheme.colorScheme.secondaryContainer else appColors.elevatedSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) MaterialTheme.colorScheme.primary else appColors.cardBorder
        ),
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (checked) MaterialTheme.colorScheme.onSecondaryContainer else appColors.textSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                color = if (checked) MaterialTheme.colorScheme.onSecondaryContainer else appColors.textSecondary,
                maxLines = 1
            )
        }
    }
}

/**
 * Floating confirmation strip with 1-tap Undo for the last committed single or multi-item voice order.
 */
@Composable
fun VoiceUndoBanner(
    batch: VoiceCartUndoBatch?,
    isBn: Boolean,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    AnimatedVisibility(
        visible = batch != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        if (batch != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = appColors.lightGreenTint,
                border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_undo_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = appColors.successGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (isBn) batch.summaryBn else batch.summaryEn,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onUndo,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.successGreen),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("voice_undo_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = if (isBn) "বাতিল" else "Undo",
                            tint = appColors.successGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "বাতিল" else "Undo",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.successGreen
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বার্তা সরান" else "Dismiss notice",
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Editable staged card for a single clause in a single-item or multi-item voice order.
 * Supports rupee-amount display badges, inline qty −/+, alternate match switching,
 * per-item +Add, and unmatched clause recovery actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StagedVoiceLineCard(
    line: StagedVoiceLine,
    isGlobalWholesaleMode: Boolean,
    isBn: Boolean,
    canTriggerAi: Boolean,
    onAdjustQty: (Int) -> Unit,
    onSelectAlternate: (VoiceProductMatch) -> Unit,
    onAddLine: () -> Unit,
    onRemoveLine: () -> Unit,
    onFilterClause: (String) -> Unit,
    onRequestAiBoost: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val match = line.selectedMatch

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (match == null) appColors.elevatedSurface else appColors.cardSurface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = when (line.confidence) {
                VoiceMatchConfidence.HIGH -> appColors.successGreen.copy(alpha = 0.45f)
                VoiceMatchConfidence.MEDIUM -> appColors.warningAccent.copy(alpha = 0.45f)
                VoiceMatchConfidence.UNMATCHED -> appColors.dangerAccent.copy(alpha = 0.45f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("voice_staged_card_${line.clauseId}")
    ) {
        if (match == null) {
            // Unmatched clause recovery card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = appColors.dangerAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "কোনো পণ্য মেলেনি" else "Couldn't match item",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = appColors.dangerAccent
                        )
                        Text(
                            text = "\"${line.rawClause}\"",
                            fontSize = 12.sp,
                            color = appColors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onRemoveLine,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("voice_remove_line_${line.clauseId}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বাদ দিন" else "Remove clause",
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canTriggerAi) {
                        Button(
                            onClick = onRequestAiBoost,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("voice_unmatched_ai_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "AI দিয়ে খুঁজুন" else "Try AI Boost",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onFilterClause(line.parsedClause.productQuery.ifBlank { line.rawClause }) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "POS-এ খুঁজুন" else "Filter POS",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        } else {
            val prod = match.product
            val primaryName = if (isBn && prod.nameBn.isNotBlank()) prod.nameBn else prod.nameEn.ifBlank { prod.nameBn }
            val secondaryName = if (primaryName == prod.nameBn) prod.nameEn else prod.nameBn
            val effectiveUnitPrice = PosCartLogic.resolveEffectiveUnitPrice(
                product = prod,
                unitType = line.unitType,
                isWholesale = isGlobalWholesaleMode
            )
            val readableQty = formatVoiceLineQuantity(line)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header row: Product name + badges + remove button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = primaryName,
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(13.5.sp, 14.5.sp),
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (match.matchedField == "learned_alias") {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = appColors.lightGreenTint,
                                    border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = if (isBn) "শেখা" else "Learned",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.successGreen,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            } else if (line.resolvedByAi) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = appColors.infoTint,
                                    border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = "AI",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.infoAccent,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (secondaryName.isNotBlank()) {
                            Text(
                                text = secondaryName,
                                fontSize = 11.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = "₹${PosCartLogic.formatCleanNumber(effectiveUnitPrice)}/${prod.unitType} • " +
                                "${if (isBn) "স্টক" else "Stock"}: ${PosCartLogic.formatCleanNumber(prod.currentStock)} • " +
                                "${if (isBn) "মোট" else "Est"}: ₹${PosCartLogic.formatCleanNumber(line.estimatedTotal)}",
                            fontSize = 11.sp,
                            color = if (prod.currentStock <= 0.0) appColors.dangerAccent else appColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onRemoveLine,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("voice_remove_line_${line.clauseId}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "আইটেম সরান" else "Remove item",
                            tint = appColors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Rupee-amount order badge (e.g. ₹50 → 1 kg 42 g)
                if (line.targetRupeeAmount != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.lightGoldTint,
                        border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = if (isBn) {
                                "₹${PosCartLogic.formatCleanNumber(line.targetRupeeAmount)} টাকার অর্ডার → $readableQty"
                            } else {
                                "₹${PosCartLogic.formatCleanNumber(line.targetRupeeAmount)} budget → $readableQty"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.warningAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Controls row: Qty stepper (− qty +) and single-item +Add button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onAdjustQty(-1) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("voice_qty_minus_${line.clauseId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = if (isBn) "পরিমাণ কমান" else "Decrease quantity",
                                    tint = appColors.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = readableQty,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = { onAdjustQty(1) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("voice_qty_plus_${line.clauseId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = if (isBn) "পরিমাণ বাড়ান" else "Increase quantity",
                                    tint = appColors.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onAddLine,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("voice_add_match_${prod.id}")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (line.targetRupeeAmount != null) {
                                "+₹${PosCartLogic.formatCleanNumber(line.estimatedTotal)}"
                            } else {
                                if (isBn) "যোগ করুন" else "Add"
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Alternate match switcher chips
                if (line.alternateMatches.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isBn) "বিকল্প:" else "Or:",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = appColors.textMuted,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        line.alternateMatches.take(3).forEach { alt ->
                            val altName = if (isBn && alt.product.nameBn.isNotBlank()) {
                                alt.product.nameBn
                            } else {
                                alt.product.nameEn.ifBlank { alt.product.nameBn }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = appColors.subtleSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelectAlternate(alt) }
                                    .testTag("voice_alt_chip_${alt.product.id}")
                            ) {
                                Text(
                                    text = "$altName (₹${PosCartLogic.formatCleanNumber(alt.product.sellingPrice)})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatVoiceLineQuantity(line: StagedVoiceLine): String {
    if (line.targetRupeeAmount != null) {
        val qtyStr = String.format(Locale.US, "%.4f", line.quantity)
            .trimEnd('0')
            .trimEnd('.')
        return "$qtyStr ${line.unitType}"
    }
    return PosCartLogic.formatReadableWeightOrVolume(line.quantity, line.unitType)
        ?: "${PosCartLogic.formatCleanNumber(line.quantity)} ${line.unitType}"
}
