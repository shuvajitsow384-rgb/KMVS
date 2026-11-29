package com.example.ui.screens.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveMaxControlWidth
import com.example.ui.theme.isTabletWidth
import com.example.util.ReceiptStoreProfile
import com.example.util.ThermalPrintingService

@Composable
fun PrinterTuningSection(
    isBn: Boolean,
    storeProfile: ReceiptStoreProfile,
    tuning: ThermalPrintingService.PrintTuningConfig,
    isPrinting: Boolean,
    onPaperWidthChange: (ThermalPrintingService.PaperWidth) -> Unit,
    onReceiptLanguageChange: (Boolean) -> Unit,
    onDarknessChange: (ThermalPrintingService.PrintDarkness) -> Unit,
    onFeedMmChange: (Int) -> Unit,
    onFeedCommandModeChange: (ThermalPrintingService.PaperFeedCommandMode) -> Unit,
    onSpeedModeChange: (String) -> Unit,
    onTestFeedClick: () -> Unit,
    onPrintTestReceiptClick: () -> Unit,
    onPrintTestQrClick: () -> Unit = {}
) {
    val previewBitmap = remember(storeProfile, tuning) {
        ThermalPrintingService.createTestReceiptBitmap(
            storeProfile = storeProfile,
            tuning = tuning,
            includeTearBarPreview = true
        )
    }

    val is58 = tuning.paperWidth == ThermalPrintingService.PaperWidth.WIDTH_58MM
    val paperLabel = if (is58) "58mm" else "80mm"
    val isTablet = isTabletWidth()

    Column(modifier = Modifier.fillMaxWidth()) {
        // Section header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = null,
                tint = SettingsPalette.Maroon,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isBn) "থার্মাল রসিদ প্রিন্ট সেটিংস" else "THERMAL RECEIPT PRINT SETTINGS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = SettingsPalette.Navy
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 1. Paper Width Setting: 58mm (384 dots) vs 80mm (576 dots)
        Text(
            text = if (isBn) "কাগজের প্রস্থ (Paper Width):" else "Paper Width:",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = SettingsPalette.TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegmentedChoiceButton(
                label = "58mm (384 dots)",
                selected = is58,
                onClick = { onPaperWidthChange(ThermalPrintingService.PaperWidth.WIDTH_58MM) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("paper_size_58mm")
            )
            SegmentedChoiceButton(
                label = "80mm (576 dots)",
                selected = !is58,
                onClick = { onPaperWidthChange(ThermalPrintingService.PaperWidth.WIDTH_80MM) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("paper_size_80mm")
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Receipt Language Setting: Bengali / English (default Bengali, ONE language only)
        Text(
            text = if (isBn) "রসিদের ভাষা (একটি ভাষা):" else "Receipt Language:",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = SettingsPalette.TextPrimary
        )
        Text(
            text = if (isBn) "প্রতি রসিদে শুধুমাত্র নির্বাচিত ভাষায় ১ কপি প্রিন্ট হবে" else "Prints ONE copy in the selected language only (default Bengali)",
            fontSize = 11.sp,
            color = SettingsPalette.TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegmentedChoiceButton(
                label = if (tuning.isBengali) "✓ বাংলা (Bengali)" else "বাংলা (Bengali)",
                selected = tuning.isBengali,
                onClick = { onReceiptLanguageChange(true) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("receipt_lang_bengali")
            )
            SegmentedChoiceButton(
                label = if (!tuning.isBengali) "✓ English" else "English",
                selected = !tuning.isBengali,
                onClick = { onReceiptLanguageChange(false) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("receipt_lang_english")
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. Print Darkness Setting: Light / Medium / Dark
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "প্রিন্ট ডার্কনেস (Print Darkness):" else "Print Darkness:",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) "সাদা কাগজে খাঁটি কালো ১-বিট রেন্ডারিং (কোনো ঝাপসা গ্রে নেই)" else "Pure black-on-white 1-bit threshold (no blurry anti-aliasing)",
                    fontSize = 11.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = SettingsPalette.MaroonSoftBg
            ) {
                Text(
                    text = tuning.darkness.label(isBn),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.Maroon,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ThermalPrintingService.PrintDarkness.entries.forEach { level ->
                SegmentedChoiceButton(
                    label = level.label(isBn),
                    selected = tuning.darkness == level,
                    onClick = { onDarknessChange(level) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("print_darkness_${level.prefKey.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Footer Feed Setting in millimetres (10 / 15 / 20 / 25 / 30 mm, default 20 mm ≈ 160 dots at 203 dpi)
        val feedDots = ThermalPrintingService.mmToDots(tuning.feedMm)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "ফুটার ফিড (Footer Feed):" else "Footer Feed (mm):",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) {
                        "টিয়ার-বারের বাইরে কাগজ ঠেলে দিতে কাটার আগে ফিড (ডিফল্ট ২০ মিমি ≈ ১৬০ ডট)"
                    } else {
                        "Advances past tear bar after footer before cut (default 20 mm ≈ 160 dots at 203 dpi)"
                    },
                    fontSize = 11.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = SettingsPalette.MaroonSoftBg
            ) {
                Text(
                    text = "${tuning.feedMm} mm • $feedDots dots",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.Maroon,
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("footer_feed_value")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ThermalPrintingService.FOOTER_FEED_MM_OPTIONS.forEach { mm ->
                val label = if (mm == ThermalPrintingService.DEFAULT_FOOTER_FEED_MM) {
                    "${mm}mm ★"
                } else {
                    "${mm}mm"
                }
                SegmentedChoiceButton(
                    label = label,
                    selected = tuning.feedMm == mm,
                    onClick = { onFeedMmChange(mm) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("feed_mm_$mm")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // ESC J (Dots) primary vs ESC d (Fallback) command selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ThermalPrintingService.PaperFeedCommandMode.entries.forEach { mode ->
                SegmentedChoiceButton(
                    label = mode.label(isBn),
                    selected = tuning.feedCommandMode == mode,
                    onClick = { onFeedCommandModeChange(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("feed_cmd_${mode.prefKey.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) {
                        "রসিদের শেষে ${tuning.feedMm} মিমি ($feedDots ডট) ফিড পাঠানো হবে (${tuning.feedCommandMode.label(true)})।"
                    } else {
                        "Sends ${tuning.feedMm} mm ($feedDots dots) feed after raster bytes via ${tuning.feedCommandMode.label(false)}."
                    },
                    fontSize = 11.sp,
                    color = SettingsPalette.TextSecondary,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onTestFeedClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(if (isTablet) 48.dp else 40.dp)
                        .testTag("test_feed_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = SettingsPalette.Maroon,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isBn) "টেস্ট ফিড" else "Test Feed",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.Maroon
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5. Print Speed / Bluetooth Buffer Safety
        Text(
            text = if (isBn) "ব্লুটুথ প্রিন্ট স্পিড:" else "Bluetooth Print Speed:",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = SettingsPalette.TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "SLOW" to if (isBn) "ধীরে (নিরাপদ)" else "Slow (Safe)",
                "NORMAL" to if (isBn) "সাধারণ" else "Normal",
                "FAST" to if (isBn) "দ্রুত" else "Fast"
            ).forEach { (code, label) ->
                SegmentedChoiceButton(
                    label = label,
                    selected = tuning.speedMode == code,
                    onClick = { onSpeedModeChange(code) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("print_speed_$code")
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 6. Live 1-Bit Monochrome Receipt Preview (thermal paper stays crisp white inside dark tray)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SettingsPalette.CardSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_print_preview_card")
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Visibility,
                            contentDescription = null,
                            tint = SettingsPalette.Maroon,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "লাইভ রসিদ প্রিভিউ (১-বিট মনো)" else "LIVE RECEIPT PREVIEW (1-BIT MONO)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                    Text(
                        text = "$paperLabel • ${tuning.paperWidth.dotsWidth} dots",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.Maroon
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = if (isBn) {
                        "হুবহু ${tuning.paperWidth.dotsWidth} ডট প্রস্থে প্রিন্ট হওয়া ১-বিট সাদা-কালো প্রিভিউ (${if (tuning.isBengali) "বাংলা" else "English"}, ${tuning.darkness.label(true)})।"
                    } else {
                        "Exact ${tuning.paperWidth.dotsWidth}-dot pure black-on-white preview (${if (tuning.isBengali) "Bengali" else "English"}, ${tuning.darkness.label(false)})."
                    },
                    fontSize = 11.sp,
                    color = SettingsPalette.TextSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SettingsPalette.ElevatedSurface)
                        .padding(vertical = 14.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
                        shadowElevation = 2.dp,
                        modifier = Modifier.widthIn(max = if (is58) 256.dp else 320.dp)
                    ) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "1-Bit Monochrome Thermal Receipt Preview",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Prominent "Print test receipt" and "Print test QR" buttons in Settings
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPrintTestReceiptClick,
                        enabled = !isPrinting,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                        modifier = Modifier
                            .adaptiveMaxControlWidth()
                            .fillMaxWidth()
                            .height(if (isTablet) 48.dp else 46.dp)
                            .testTag("print_test_receipt_button")
                    ) {
                        if (isPrinting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "টেস্ট রসিদ প্রিন্ট হচ্ছে..." else "Printing Test Receipt...",
                                fontSize = adaptiveBodySize(13.sp, 14.sp),
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Print,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "টেস্ট রসিদ প্রিন্ট করুন" else "Print Test Receipt",
                                fontSize = adaptiveBodySize(13.sp, 14.sp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onPrintTestQrClick,
                        enabled = !isPrinting,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SettingsPalette.Maroon),
                        modifier = Modifier
                            .adaptiveMaxControlWidth()
                            .fillMaxWidth()
                            .height(if (isTablet) 48.dp else 46.dp)
                            .testTag("print_test_qr_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode2,
                            contentDescription = null,
                            tint = SettingsPalette.Maroon,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "টেস্ট QR প্রিন্ট করুন (লিংকসহ)" else "Print Test QR",
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.Maroon
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SettingsPalette.GreenSoftBg,
            border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = SettingsPalette.Green,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (is58) {
                        if (isBn) {
                            "৫৮ মিমি (৩৮৪ ডট) সক্রিয়: ২৪–৪০px স্পষ্ট ১-বিট ফন্ট, এক ভাষায় ১ কপি, ফুটারের পরে ${tuning.feedMm} মিমি ফিড।"
                        } else {
                            "58mm (384 dots) active: crisp 24–40px 1-bit rendering, single language, ${tuning.feedMm} mm footer feed."
                        }
                    } else {
                        if (isBn) {
                            "৮০ মিমি (৫৭৬ ডট) সক্রিয়: ২৮–৪৬px স্পষ্ট ১-বিট ফন্ট, এক ভাষায় ১ কপি, ফুটারের পরে ${tuning.feedMm} মিমি ফিড।"
                        } else {
                            "80mm (576 dots) active: crisp 28–46px 1-bit rendering, single language, ${tuning.feedMm} mm footer feed."
                        }
                    },
                    fontSize = 11.sp,
                    color = SettingsPalette.Green,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
internal fun SegmentedChoiceButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTablet = isTabletWidth()
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) SettingsPalette.Maroon else SettingsPalette.ElevatedSurface,
        border = BorderStroke(1.dp, if (selected) SettingsPalette.Maroon else SettingsPalette.CardBorder),
        modifier = modifier
            .height(if (isTablet) 48.dp else 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Text(
                text = label,
                fontSize = adaptiveBodySize(10.sp, 13.sp),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else SettingsPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
