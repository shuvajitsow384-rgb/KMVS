package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.ui.screens.StorePreferences

@Immutable
data class AppExtendedColors(
    val isDark: Boolean,
    val navyPrimary: Color,
    val primaryButtonBg: Color,
    val successGreen: Color,
    val accentMaroon: Color,
    val accentGold: Color,
    val background: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val subtleSurface: Color,
    val cardBorder: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val lightGreenTint: Color,
    val lightRedTint: Color,
    val lightGoldTint: Color,
    val restockAlertTint: Color,
    val infoTint: Color,
    val infoAccent: Color,
    val dangerAccent: Color,
    val warningAccent: Color,
    val returnTint: Color,
    val returnBorder: Color,
    val tierAccent: Color,
    val selectedQuickCashBg: Color,
    val bottomBarBg: Color,
    val bottomBarSelectedPill: Color
)

val LightAppExtendedColors = AppExtendedColors(
    isDark = false,
    navyPrimary = ThemeNavyPrimary,
    primaryButtonBg = ThemeNavyPrimary,
    successGreen = ThemeSuccessGreen,
    accentMaroon = ThemeAccentMaroon,
    accentGold = ThemeAccentGold,
    background = ThemeBackground,
    cardSurface = ThemeCardSurface,
    elevatedSurface = Color(0xFFF8FAFC),
    subtleSurface = ThemeBottomBarSelectedPill,
    cardBorder = ThemeCardBorder,
    divider = Color(0xFFE2E8F0),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    lightGreenTint = ThemeLightGreenTint,
    lightRedTint = ThemeLightRedTint,
    lightGoldTint = ThemeLightGoldTint,
    restockAlertTint = ThemeRestockAlertTint,
    infoTint = Color(0xFFEFF6FF),
    infoAccent = Color(0xFF2563EB),
    dangerAccent = Color(0xFFDC2626),
    warningAccent = Color(0xFFB45309),
    returnTint = PosReturnBg,
    returnBorder = PosReturnBorder,
    tierAccent = PosTierBlue,
    selectedQuickCashBg = PosSelectedQuickCashBg,
    bottomBarBg = ThemeBottomBarBg,
    bottomBarSelectedPill = ThemeBottomBarSelectedPill
)

val DarkAppExtendedColors = AppExtendedColors(
    isDark = true,
    navyPrimary = Color(0xFFE2E8F0),
    primaryButtonBg = Color(0xFF2563EB),
    successGreen = DarkGreenAccent,
    accentMaroon = DarkMaroonAccent,
    accentGold = DarkGoldAccent,
    background = CharcoalBackgroundDark,
    cardSurface = CharcoalSurfaceDark,
    elevatedSurface = CharcoalElevatedSurfaceDark,
    subtleSurface = CharcoalSubtleSurfaceDark,
    cardBorder = CharcoalBorderDark,
    divider = CharcoalDividerDark,
    textPrimary = CharcoalTextPrimaryDark,
    textSecondary = CharcoalTextSecondaryDark,
    textMuted = CharcoalTextMutedDark,
    lightGreenTint = DarkGreenTint,
    lightRedTint = DarkRedTint,
    lightGoldTint = DarkGoldTint,
    restockAlertTint = DarkRestockAlertTint,
    infoTint = DarkInfoTint,
    infoAccent = DarkInfoAccent,
    dangerAccent = DarkRedAccent,
    warningAccent = DarkGoldAccent,
    returnTint = DarkReturnTint,
    returnBorder = DarkReturnBorder,
    tierAccent = DarkInfoAccent,
    selectedQuickCashBg = DarkSelectedQuickCashBg,
    bottomBarBg = CharcoalBottomBarDark,
    bottomBarSelectedPill = CharcoalBottomBarPillDark
)

val LocalAppColors = staticCompositionLocalOf { LightAppExtendedColors }

val MaterialTheme.appColors: AppExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current

enum class AppThemeMode(val id: String, val labelEn: String, val labelBn: String, val descEn: String) {
    LIGHT("LIGHT", "Light", "লাইট", "Light Mode"),
    DARK("DARK", "Dark", "ডার্ক", "Dark Mode"),
    AUTO("AUTO", "Auto", "অটো", "Auto (System)");

    companion object {
        fun fromId(id: String?): AppThemeMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: LIGHT
    }
}

enum class BrandColorTheme(
    val id: String,
    val titleEn: String,
    val titleBn: String,
    val primaryColor: Color,
    val accentColor: Color
) {
    ROYAL_MAROON_GOLD(
        id = "ROYAL_MAROON_GOLD",
        titleEn = "Royal Maroon & Gold",
        titleBn = "রয়্যাল মেরুন ও গোল্ড",
        primaryColor = ThemeAccentMaroon,
        accentColor = ThemeAccentGold
    ),
    MODERN_MINT_TEAL(
        id = "MODERN_MINT_TEAL",
        titleEn = "Forest Green & Gold",
        titleBn = "ফরেস্ট গ্রিন ও গোল্ড",
        primaryColor = ThemeSuccessGreen,
        accentColor = ThemeAccentGold
    ),
    ROYAL_INDIGO_SUNSET(
        id = "ROYAL_INDIGO_SUNSET",
        titleEn = "Royal Indigo & Sunset",
        titleBn = "রয়্যাল ইন্ডিগো ও সানসেট",
        primaryColor = Color(0xFF3730A3),
        accentColor = Color(0xFFEA580C)
    ),
    SLEEK_CHARCOAL_GOLD(
        id = "SLEEK_CHARCOAL_GOLD",
        titleEn = "Sleek Navy & Gold",
        titleBn = "স্লিক নেভি ও গোল্ড",
        primaryColor = ThemeNavyPrimary,
        accentColor = ThemeAccentGold
    );

    companion object {
        fun fromId(id: String?): BrandColorTheme =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SLEEK_CHARCOAL_GOLD
    }
}

object ThemeState {
    var themeMode by mutableStateOf(AppThemeMode.LIGHT)
        private set
    var brandTheme by mutableStateOf(BrandColorTheme.SLEEK_CHARCOAL_GOLD)
        private set

    fun init(context: Context) {
        themeMode = AppThemeMode.fromId(StorePreferences.getAppThemeMode(context))
        brandTheme = BrandColorTheme.fromId(StorePreferences.getBrandColorTheme(context))
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        themeMode = mode
        StorePreferences.setAppThemeMode(context, mode.id)
    }

    fun setBrandTheme(context: Context, brand: BrandColorTheme) {
        brandTheme = brand
        StorePreferences.setBrandColorTheme(context, brand.id)
    }
}

fun buildLightColorScheme(brand: BrandColorTheme): ColorScheme = when (brand) {
    BrandColorTheme.ROYAL_MAROON_GOLD -> lightColorScheme(
        primary = ThemeAccentMaroon,
        onPrimary = Color.White,
        primaryContainer = ThemeRestockAlertTint,
        onPrimaryContainer = Color(0xFF4C0D18),
        secondary = ThemeAccentGold,
        onSecondary = Color.White,
        secondaryContainer = ThemeLightGoldTint,
        onSecondaryContainer = Color(0xFF78350F),
        background = ThemeBackground,
        onBackground = Color(0xFF111827),
        surface = ThemeCardSurface,
        onSurface = Color(0xFF111827),
        surfaceVariant = ThemeBottomBarSelectedPill,
        onSurfaceVariant = Color(0xFF475569),
        outline = ThemeCardBorder,
        outlineVariant = ThemeCardBorder,
        error = Color(0xFFDC2626),
        errorContainer = ThemeLightRedTint,
        onErrorContainer = Color(0xFF7F1D1D)
    )
    BrandColorTheme.MODERN_MINT_TEAL -> lightColorScheme(
        primary = EmeraldPrimaryLight,
        onPrimary = EmeraldOnPrimaryLight,
        primaryContainer = EmeraldPrimaryContainerLight,
        onPrimaryContainer = EmeraldOnPrimaryContainerLight,
        secondary = EmeraldSecondaryLight,
        onSecondary = EmeraldOnSecondaryLight,
        secondaryContainer = EmeraldSecondaryContainerLight,
        onSecondaryContainer = EmeraldOnSecondaryContainerLight,
        background = EmeraldBackgroundLight,
        onBackground = EmeraldOnBackgroundLight,
        surface = EmeraldSurfaceLight,
        onSurface = EmeraldOnSurfaceLight,
        surfaceVariant = EmeraldSurfaceVariantLight,
        onSurfaceVariant = Color(0xFF475569),
        outline = EmeraldOutlineLight,
        outlineVariant = EmeraldOutlineLight,
        error = Color(0xFFDC2626),
        errorContainer = ThemeLightRedTint,
        onErrorContainer = Color(0xFF7F1D1D)
    )
    BrandColorTheme.ROYAL_INDIGO_SUNSET -> lightColorScheme(
        primary = Color(0xFF3730A3),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE0E7FF),
        onPrimaryContainer = Color(0xFF1E1B4B),
        secondary = Color(0xFFEA580C),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFEDD5),
        onSecondaryContainer = Color(0xFF7C2D12),
        background = ThemeBackground,
        onBackground = Color(0xFF0F172A),
        surface = ThemeCardSurface,
        onSurface = Color(0xFF0F172A),
        surfaceVariant = ThemeBottomBarSelectedPill,
        onSurfaceVariant = Color(0xFF475569),
        outline = ThemeCardBorder,
        outlineVariant = ThemeCardBorder,
        error = Color(0xFFDC2626),
        errorContainer = ThemeLightRedTint,
        onErrorContainer = Color(0xFF7F1D1D)
    )
    BrandColorTheme.SLEEK_CHARCOAL_GOLD -> lightColorScheme(
        primary = ThemeNavyPrimary,
        onPrimary = Color.White,
        primaryContainer = ThemeBottomBarSelectedPill,
        onPrimaryContainer = ThemeNavyPrimary,
        secondary = ThemeAccentGold,
        onSecondary = Color.White,
        secondaryContainer = ThemeLightGoldTint,
        onSecondaryContainer = Color(0xFF78350F),
        tertiary = ThemeAccentMaroon,
        onTertiary = Color.White,
        tertiaryContainer = ThemeRestockAlertTint,
        onTertiaryContainer = Color(0xFF4C0D18),
        background = ThemeBackground,
        onBackground = Color(0xFF111827),
        surface = ThemeCardSurface,
        onSurface = Color(0xFF111827),
        surfaceVariant = ThemeBottomBarSelectedPill,
        onSurfaceVariant = Color(0xFF475569),
        outline = ThemeCardBorder,
        outlineVariant = ThemeCardBorder,
        error = Color(0xFFDC2626),
        errorContainer = ThemeLightRedTint,
        onErrorContainer = Color(0xFF7F1D1D)
    )
}

fun buildDarkColorScheme(brand: BrandColorTheme): ColorScheme = when (brand) {
    BrandColorTheme.ROYAL_MAROON_GOLD -> darkColorScheme(
        primary = DarkMaroonAccent,
        onPrimary = Color(0xFF3A0916),
        primaryContainer = Color(0xFF5D142B),
        onPrimaryContainer = Color(0xFFFDE8EF),
        secondary = DarkGoldAccent,
        onSecondary = Color(0xFF3A2400),
        secondaryContainer = DarkGoldTint,
        onSecondaryContainer = Color(0xFFFEF3C7),
        background = CharcoalBackgroundDark,
        onBackground = CharcoalTextPrimaryDark,
        surface = CharcoalSurfaceDark,
        onSurface = CharcoalTextPrimaryDark,
        surfaceVariant = CharcoalElevatedSurfaceDark,
        onSurfaceVariant = CharcoalTextSecondaryDark,
        surfaceContainerLowest = Color(0xFF0D1014),
        surfaceContainerLow = Color(0xFF161A20),
        surfaceContainer = CharcoalSurfaceDark,
        surfaceContainerHigh = CharcoalElevatedSurfaceDark,
        surfaceContainerHighest = CharcoalSubtleSurfaceDark,
        outline = CharcoalBorderDark,
        outlineVariant = CharcoalDividerDark,
        error = DarkRedAccent,
        onError = Color(0xFF450A0A),
        errorContainer = DarkRedTint,
        onErrorContainer = Color(0xFFFECACA)
    )
    BrandColorTheme.MODERN_MINT_TEAL -> darkColorScheme(
        primary = EmeraldPrimaryDark,
        onPrimary = EmeraldOnPrimaryDark,
        primaryContainer = EmeraldPrimaryContainerDark,
        onPrimaryContainer = EmeraldOnPrimaryContainerDark,
        secondary = EmeraldSecondaryDark,
        onSecondary = EmeraldOnSecondaryDark,
        secondaryContainer = EmeraldSecondaryContainerDark,
        onSecondaryContainer = EmeraldOnSecondaryContainerDark,
        background = CharcoalBackgroundDark,
        onBackground = CharcoalTextPrimaryDark,
        surface = CharcoalSurfaceDark,
        onSurface = CharcoalTextPrimaryDark,
        surfaceVariant = CharcoalElevatedSurfaceDark,
        onSurfaceVariant = CharcoalTextSecondaryDark,
        surfaceContainerLowest = Color(0xFF0D1014),
        surfaceContainerLow = Color(0xFF161A20),
        surfaceContainer = CharcoalSurfaceDark,
        surfaceContainerHigh = CharcoalElevatedSurfaceDark,
        surfaceContainerHighest = CharcoalSubtleSurfaceDark,
        outline = CharcoalBorderDark,
        outlineVariant = CharcoalDividerDark,
        error = DarkRedAccent,
        onError = Color(0xFF450A0A),
        errorContainer = DarkRedTint,
        onErrorContainer = Color(0xFFFECACA)
    )
    BrandColorTheme.ROYAL_INDIGO_SUNSET -> darkColorScheme(
        primary = Color(0xFFA5B4FC),
        onPrimary = Color(0xFF1E1B4B),
        primaryContainer = Color(0xFF312E81),
        onPrimaryContainer = Color(0xFFE0E7FF),
        secondary = Color(0xFFFB923C),
        onSecondary = Color(0xFF431407),
        secondaryContainer = DarkReturnTint,
        onSecondaryContainer = Color(0xFFFFEDD5),
        background = CharcoalBackgroundDark,
        onBackground = CharcoalTextPrimaryDark,
        surface = CharcoalSurfaceDark,
        onSurface = CharcoalTextPrimaryDark,
        surfaceVariant = CharcoalElevatedSurfaceDark,
        onSurfaceVariant = CharcoalTextSecondaryDark,
        surfaceContainerLowest = Color(0xFF0D1014),
        surfaceContainerLow = Color(0xFF161A20),
        surfaceContainer = CharcoalSurfaceDark,
        surfaceContainerHigh = CharcoalElevatedSurfaceDark,
        surfaceContainerHighest = CharcoalSubtleSurfaceDark,
        outline = CharcoalBorderDark,
        outlineVariant = CharcoalDividerDark,
        error = DarkRedAccent,
        onError = Color(0xFF450A0A),
        errorContainer = DarkRedTint,
        onErrorContainer = Color(0xFFFECACA)
    )
    BrandColorTheme.SLEEK_CHARCOAL_GOLD -> darkColorScheme(
        primary = Color(0xFFCBD5E1),
        onPrimary = Color(0xFF0F172A),
        primaryContainer = Color(0xFF2B3544),
        onPrimaryContainer = Color(0xFFF8FAFC),
        secondary = DarkGoldAccent,
        onSecondary = Color(0xFF3A2400),
        secondaryContainer = DarkGoldTint,
        onSecondaryContainer = Color(0xFFFEF3C7),
        tertiary = DarkMaroonAccent,
        onTertiary = Color(0xFF3A0916),
        background = CharcoalBackgroundDark,
        onBackground = CharcoalTextPrimaryDark,
        surface = CharcoalSurfaceDark,
        onSurface = CharcoalTextPrimaryDark,
        surfaceVariant = CharcoalElevatedSurfaceDark,
        onSurfaceVariant = CharcoalTextSecondaryDark,
        surfaceContainerLowest = Color(0xFF0D1014),
        surfaceContainerLow = Color(0xFF161A20),
        surfaceContainer = CharcoalSurfaceDark,
        surfaceContainerHigh = CharcoalElevatedSurfaceDark,
        surfaceContainerHighest = CharcoalSubtleSurfaceDark,
        outline = CharcoalBorderDark,
        outlineVariant = CharcoalDividerDark,
        error = DarkRedAccent,
        onError = Color(0xFF450A0A),
        errorContainer = DarkRedTint,
        onErrorContainer = Color(0xFFFECACA)
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AmarDukanTheme(
    darkTheme: Boolean = when (ThemeState.themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.AUTO -> isSystemInDarkTheme()
    },
    brandTheme: BrandColorTheme = ThemeState.brandTheme,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> buildDarkColorScheme(brandTheme)
        else -> buildLightColorScheme(brandTheme)
    }

    val extendedColors = if (darkTheme) DarkAppExtendedColors else LightAppExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity()
            if (activity is ComponentActivity) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                activity.enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }
            activity?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalAppColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
