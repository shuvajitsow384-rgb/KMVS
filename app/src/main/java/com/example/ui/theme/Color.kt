package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Core Theme Tokens
val ThemeNavyPrimary = Color(0xFF1E293B)
val ThemeSuccessGreen = Color(0xFF2F7D32)
val ThemeAccentMaroon = Color(0xFF8B1E3E)
val ThemeAccentGold = Color(0xFFC9971C)
val ThemeBackground = Color(0xFFFAF9F5)
val ThemeCardSurface = Color(0xFFFFFFFF)
val ThemeCardBorder = Color(0xFFE5E2DC)

val ThemeLightGreenTint = Color(0xFFE5EFE6)
val ThemeLightRedTint = Color(0xFFFAEAEA)
val ThemeLightGoldTint = Color(0xFFF8F4E8)
val ThemeRestockAlertTint = Color(0xFFF6E7E4)

val ThemeBottomBarBg = Color(0xFFE5E6E8)
val ThemeBottomBarSelectedPill = Color(0xFFF1F4F9)

// Light Palette (Forest Green & Gold secondary preset tokens - zero teal)
val EmeraldPrimaryLight = ThemeSuccessGreen
val EmeraldOnPrimaryLight = Color(0xFFFFFFFF)
val EmeraldPrimaryContainerLight = ThemeLightGreenTint
val EmeraldOnPrimaryContainerLight = Color(0xFF143D16)

val EmeraldSecondaryLight = ThemeAccentGold
val EmeraldOnSecondaryLight = Color(0xFFFFFFFF)
val EmeraldSecondaryContainerLight = ThemeLightGoldTint
val EmeraldOnSecondaryContainerLight = Color(0xFF5C4308)

val EmeraldBackgroundLight = ThemeBackground
val EmeraldOnBackgroundLight = Color(0xFF111827)
val EmeraldSurfaceLight = ThemeCardSurface
val EmeraldOnSurfaceLight = Color(0xFF111827)
val EmeraldSurfaceVariantLight = ThemeBottomBarSelectedPill
val EmeraldOutlineLight = ThemeCardBorder

// Dark Palette (Elevated Charcoal Surface Hierarchy)
val CharcoalBackgroundDark = Color(0xFF111418)        // Level 0: Canvas
val CharcoalSurfaceDark = Color(0xFF1B2028)           // Level 1: Primary Cards & Panels
val CharcoalElevatedSurfaceDark = Color(0xFF242B35)   // Level 2: Inputs, Chips, Footers
val CharcoalSubtleSurfaceDark = Color(0xFF2E3744)     // Level 3: Selected Pills, Sticky Headers
val CharcoalBorderDark = Color(0xFF323C4A)            // Hairline Card & Input Borders
val CharcoalDividerDark = Color(0xFF2A3340)           // Subtle Dividers
val CharcoalBottomBarDark = Color(0xFF171B22)         // Navigation Bar / Rail
val CharcoalBottomBarPillDark = Color(0xFF283140)     // Active Nav Pill

val CharcoalTextPrimaryDark = Color(0xFFF1F5F9)       // Crisp off-white primary ink
val CharcoalTextSecondaryDark = Color(0xFFA8B3C5)     // Balanced slate secondary ink
val CharcoalTextMutedDark = Color(0xFF7C889B)         // Muted captions & placeholders

val DarkGreenTint = Color(0xFF162C20)
val DarkGreenAccent = Color(0xFF4ADE80)
val DarkSelectedQuickCashBg = Color(0xFF1F4730)
val DarkRedTint = Color(0xFF331B1F)
val DarkRedAccent = Color(0xFFF87171)
val DarkGoldTint = Color(0xFF2E2513)
val DarkGoldAccent = Color(0xFFF5C451)
val DarkRestockAlertTint = Color(0xFF331F1E)
val DarkInfoTint = Color(0xFF17263B)
val DarkInfoAccent = Color(0xFF60A5FA)
val DarkReturnTint = Color(0xFF322015)
val DarkReturnBorder = Color(0xFFFB923C)
val DarkMaroonAccent = Color(0xFFF4729A)

// Dark Palette (Forest Green & Gold preset tokens on Elevated Charcoal)
val EmeraldPrimaryDark = Color(0xFF66BB6A)
val EmeraldOnPrimaryDark = Color(0xFF0A290D)
val EmeraldPrimaryContainerDark = Color(0xFF1A4322)
val EmeraldOnPrimaryContainerDark = Color(0xFFC8E6C9)

val EmeraldSecondaryDark = DarkGoldAccent
val EmeraldOnSecondaryDark = Color(0xFF3F2E00)
val EmeraldSecondaryContainerDark = Color(0xFF4A380E)
val EmeraldOnSecondaryContainerDark = Color(0xFFF8F4E8)

val EmeraldBackgroundDark = CharcoalBackgroundDark
val EmeraldOnBackgroundDark = CharcoalTextPrimaryDark
val EmeraldSurfaceDark = CharcoalSurfaceDark
val EmeraldOnSurfaceDark = CharcoalTextPrimaryDark
val EmeraldSurfaceVariantDark = CharcoalElevatedSurfaceDark
val EmeraldOutlineDark = CharcoalBorderDark

// Brand specific accents
val BrandGreen = ThemeSuccessGreen
val BrandGold = ThemeAccentGold
val BrandRed = Color(0xFFEF4444)
val BrandBlue = Color(0xFF2563EB)

// POS & Navigation Theme Semantic Tokens
val PosNavyPrimary = ThemeNavyPrimary
val PosSuccessGreen = ThemeSuccessGreen
val PosTodayBannerBg = ThemeLightGreenTint
val PosSelectedQuickCashBg = Color(0xFFC0E5C3)
val PosWarmBackground = ThemeBackground
val PosCardBorder = ThemeCardBorder
val PosBottomBarBg = ThemeBottomBarBg
val PosBottomBarSelectedPill = ThemeBottomBarSelectedPill
val PosReturnBg = Color(0xFFFDEFE6)
val PosReturnBorder = Color(0xFFEA580C)
val PosTierBlue = Color(0xFF1D4ED8)
