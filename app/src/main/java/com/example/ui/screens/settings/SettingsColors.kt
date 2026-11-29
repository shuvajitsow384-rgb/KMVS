package com.example.ui.screens.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.appColors

/**
 * Theme-aware palette for all Settings tabs, cards, and dialogs.
 * Automatically switches between Light Mode and Elevated Charcoal Dark Mode.
 */
object SettingsPalette {
    val Maroon: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.accentMaroon

    val MaroonDark: Color
        @Composable @ReadOnlyComposable get() =
            if (MaterialTheme.appColors.isDark) Color(0xFFC0265B) else Color(0xFF6B152E)

    val MaroonLight: Color
        @Composable @ReadOnlyComposable get() =
            if (MaterialTheme.appColors.isDark) Color(0xFFF9A8C9) else Color(0xFFA2294B)

    val MaroonSoftBg: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.restockAlertTint

    val Gold: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.accentGold

    val GoldButton: Color
        @Composable @ReadOnlyComposable get() =
            if (MaterialTheme.appColors.isDark) Color(0xFFB4820C) else MaterialTheme.appColors.accentGold

    val AmberText: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.warningAccent

    val AmberBg: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.lightGoldTint

    val AmberSoftBg: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.lightGoldTint

    val Blue: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.infoAccent

    val BlueSoftBg: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.infoTint

    // Primary filled button / switch track accent — readable with white text in BOTH Light & Dark modes
    val Navy: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.primaryButtonBg

    val NavyIcon: Color
        @Composable @ReadOnlyComposable get() =
            if (MaterialTheme.appColors.isDark) MaterialTheme.appColors.infoAccent else MaterialTheme.appColors.navyPrimary

    val Green: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.successGreen

    val GreenSoftBg: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.lightGreenTint

    val RedText: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.dangerAccent

    val RedSoftBg: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.lightRedTint

    val ScreenBg: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.background

    val CardSurface: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.cardSurface

    val ElevatedSurface: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.elevatedSurface

    val CardBorder: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.cardBorder

    val Divider: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.divider

    val SubtleSurface: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.elevatedSurface

    val TextPrimary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.textPrimary

    val TextSecondary: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.textSecondary

    val UnselectedTab: Color
        @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.textMuted
}
