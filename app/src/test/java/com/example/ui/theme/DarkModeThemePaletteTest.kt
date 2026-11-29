package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class DarkModeThemePaletteTest {

    private fun linearizeChannel(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = linearizeChannel(color.red)
        val g = linearizeChannel(color.green)
        val b = linearizeChannel(color.blue)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertWcagAA(label: String, fg: Color, bg: Color, minRatio: Double = 4.5) {
        val ratio = contrastRatio(fg, bg)
        assertTrue(
            "$label failed contrast: %.2f < %.2f".format(ratio, minRatio),
            ratio >= minRatio
        )
    }

    @Test
    fun darkPalette_followsElevatedCharcoalSurfaceHierarchy() {
        assertTrue(DarkAppExtendedColors.isDark)
        assertFalse(LightAppExtendedColors.isDark)

        val l0 = relativeLuminance(DarkAppExtendedColors.background)
        val l1 = relativeLuminance(DarkAppExtendedColors.cardSurface)
        val l2 = relativeLuminance(DarkAppExtendedColors.elevatedSurface)
        val l3 = relativeLuminance(DarkAppExtendedColors.subtleSurface)

        assertTrue("Level 0 canvas should be darker than Level 1 card surface", l0 < l1)
        assertTrue("Level 1 card surface should be darker than Level 2 elevated surface", l1 < l2)
        assertTrue("Level 2 elevated surface should be darker than Level 3 subtle surface", l2 < l3)
    }

    @Test
    fun darkExtendedColors_meetWcagAAContrastOnCharcoalSurfaces() {
        val dark = DarkAppExtendedColors
        val surfaces = listOf("background" to dark.background, "cardSurface" to dark.cardSurface)

        for ((name, surface) in surfaces) {
            assertWcagAA("dark textPrimary on $name", dark.textPrimary, surface)
            assertWcagAA("dark textSecondary on $name", dark.textSecondary, surface)
            assertWcagAA("dark navyPrimary ink on $name", dark.navyPrimary, surface)
            assertWcagAA("dark successGreen ink on $name", dark.successGreen, surface)
            assertWcagAA("dark dangerAccent ink on $name", dark.dangerAccent, surface)
            assertWcagAA("dark infoAccent ink on $name", dark.infoAccent, surface)
            assertWcagAA("dark warningAccent ink on $name", dark.warningAccent, surface)
            assertWcagAA("dark accentMaroon ink on $name", dark.accentMaroon, surface)
        }

        // White text on primary filled button must pass WCAG AA
        assertWcagAA("white text on dark primaryButtonBg", Color.White, dark.primaryButtonBg)

        // Semantic inks on their matching dark tint chips/banners
        assertWcagAA("dark successGreen on lightGreenTint", dark.successGreen, dark.lightGreenTint)
        assertWcagAA("dark dangerAccent on lightRedTint", dark.dangerAccent, dark.lightRedTint)
        assertWcagAA("dark warningAccent on lightGoldTint", dark.warningAccent, dark.lightGoldTint)
        assertWcagAA("dark infoAccent on infoTint", dark.infoAccent, dark.infoTint)
    }

    @Test
    fun lightExtendedColors_preserveReadableContrast() {
        val light = LightAppExtendedColors
        assertWcagAA("light textPrimary on background", light.textPrimary, light.background)
        assertWcagAA("light textPrimary on cardSurface", light.textPrimary, light.cardSurface)
        assertWcagAA("light textSecondary on cardSurface", light.textSecondary, light.cardSurface)
        assertWcagAA("light navyPrimary on cardSurface", light.navyPrimary, light.cardSurface)
        assertWcagAA("white text on light primaryButtonBg", Color.White, light.primaryButtonBg)
        assertWcagAA("light successGreen on cardSurface", light.successGreen, light.cardSurface)
        assertWcagAA("light dangerAccent on cardSurface", light.dangerAccent, light.cardSurface)
    }

    @Test
    fun allBrandThemes_meetContrastInDarkAndLightColorSchemes() {
        for (brand in BrandColorTheme.entries) {
            val darkScheme = buildDarkColorScheme(brand)
            assertEquals(CharcoalBackgroundDark, darkScheme.background)
            assertEquals(CharcoalSurfaceDark, darkScheme.surface)
            assertEquals(CharcoalElevatedSurfaceDark, darkScheme.surfaceVariant)

            assertWcagAA("dark ${brand.id} onBackground/background", darkScheme.onBackground, darkScheme.background)
            assertWcagAA("dark ${brand.id} onSurface/surface", darkScheme.onSurface, darkScheme.surface)
            assertWcagAA("dark ${brand.id} onSurfaceVariant/surface", darkScheme.onSurfaceVariant, darkScheme.surface)
            assertWcagAA("dark ${brand.id} onPrimary/primary", darkScheme.onPrimary, darkScheme.primary)
            assertWcagAA("dark ${brand.id} onPrimaryContainer/primaryContainer", darkScheme.onPrimaryContainer, darkScheme.primaryContainer)
            assertWcagAA("dark ${brand.id} onErrorContainer/errorContainer", darkScheme.onErrorContainer, darkScheme.errorContainer)

            val lightScheme = buildLightColorScheme(brand)
            assertWcagAA("light ${brand.id} onBackground/background", lightScheme.onBackground, lightScheme.background)
            assertWcagAA("light ${brand.id} onSurface/surface", lightScheme.onSurface, lightScheme.surface)
            assertWcagAA("light ${brand.id} onSurfaceVariant/surface", lightScheme.onSurfaceVariant, lightScheme.surface)
            assertWcagAA("light ${brand.id} onPrimary/primary", lightScheme.onPrimary, lightScheme.primary)
            assertWcagAA("light ${brand.id} onPrimaryContainer/primaryContainer", lightScheme.onPrimaryContainer, lightScheme.primaryContainer)
            assertWcagAA("light ${brand.id} onErrorContainer/errorContainer", lightScheme.onErrorContainer, lightScheme.errorContainer)
        }
    }

    @Test
    fun themeEnums_parseIdsWithSafeDefaults() {
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromId("dark"))
        assertEquals(AppThemeMode.AUTO, AppThemeMode.fromId("AUTO"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromId("unknown"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromId(null))

        assertEquals(BrandColorTheme.ROYAL_MAROON_GOLD, BrandColorTheme.fromId("royal_maroon_gold"))
        assertEquals(BrandColorTheme.SLEEK_CHARCOAL_GOLD, BrandColorTheme.fromId(null))
    }
}
