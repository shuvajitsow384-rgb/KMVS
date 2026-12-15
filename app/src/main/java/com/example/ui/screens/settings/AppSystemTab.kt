package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUser
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.screens.NavTab
import com.example.ui.theme.AdaptiveTwoCardRow
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.BrandColorTheme
import com.example.ui.theme.ThemeState
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveCenteredPage
import com.example.ui.theme.isTabletWidth

@Composable
fun AppSystemTab(
    isBn: Boolean,
    storeName: String,
    sales: List<Sale>,
    saleItems: List<SaleItem>,
    products: List<Product>,
    lowStockProducts: List<Product>,
    currentUser: AuthUser?,
    authManager: AuthManager?,
    onNavigateToTab: (NavTab) -> Unit,
    saleReturns: List<SaleReturn> = emptyList(),
    allReturnItems: List<ReturnItem> = emptyList()
) {
    val context = LocalContext.current

    val activeThemeMode = ThemeState.themeMode
    val activeBrandTheme = ThemeState.brandTheme
    val isTablet = isTabletWidth()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SettingsPalette.ScreenBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .adaptiveCenteredPage()
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 0. Free Gemini API Key (Synced across authorized phone & tablet; Admin/Owner edit only)
            item {
                val isAdminOrOwner = (authManager?.isOwnerOrAdminDevice() == true) ||
                    (currentUser != null && (currentUser.role == com.example.data.auth.UserRole.ADMIN || currentUser.isPermanentAdmin))
                GeminiAiSettingsCard(
                    isBn = isBn,
                    isAdminOrOwner = isAdminOrOwner,
                    currentUserEmail = currentUser?.email.orEmpty(),
                    currentUserName = currentUser?.displayName.orEmpty()
                )
            }

            // 1 & 2. App Theme Mode + Brand Color Theme (2 columns on Expanded tablet)
            item {
                AdaptiveTwoCardRow(
                    spacing = 14.dp,
                    first = {
            SettingsCardContainer(modifier = Modifier.testTag("app_theme_mode_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsLeadingBadge(
                        icon = Icons.Default.WbSunny,
                        bgColor = SettingsPalette.AmberBg,
                        iconTint = SettingsPalette.Gold
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isBn) "অ্যাপ থিম মোড" else "App Theme Mode",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) "বর্তমান: ${activeThemeMode.labelBn}" else "Current: ${activeThemeMode.descEn}",
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        val isSelected = activeThemeMode == mode
                        val modeIcon = when (mode) {
                            AppThemeMode.LIGHT -> Icons.Default.WbSunny
                            AppThemeMode.DARK -> Icons.Default.DarkMode
                            AppThemeMode.AUTO -> Icons.Default.BrightnessAuto
                        }
                        val iconTint = when (mode) {
                            AppThemeMode.LIGHT -> Color(0xFFF59E0B)
                            AppThemeMode.DARK -> Color(0xFFEAB308)
                            AppThemeMode.AUTO -> Color(0xFF0284C7)
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) SettingsPalette.AmberBg else SettingsPalette.ElevatedSurface,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) SettingsPalette.Gold else SettingsPalette.CardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(if (isTablet) 48.dp else 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { ThemeState.setThemeMode(context, mode) }
                                .testTag("theme_mode_${mode.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            ) {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = mode.labelEn,
                                    tint = iconTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) mode.labelBn else mode.labelEn,
                                    fontSize = adaptiveBodySize(12.5.sp, 14.sp),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) SettingsPalette.AmberText else SettingsPalette.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
                },
                second = {
            SettingsCardContainer(modifier = Modifier.testTag("brand_color_theme_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsLeadingBadge(
                        icon = Icons.Default.Palette,
                        bgColor = SettingsPalette.SubtleSurface,
                        iconTint = SettingsPalette.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isBn) "ব্র্যান্ড কালার থিম" else "Brand Color Theme",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "বর্তমান: ${activeBrandTheme.titleBn}"
                            } else {
                                "Current: ${activeBrandTheme.titleEn}"
                            },
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BrandColorTheme.entries.forEach { brand ->
                        val isSelected = activeBrandTheme == brand
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) SettingsPalette.ElevatedSurface else SettingsPalette.CardSurface,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) SettingsPalette.TextPrimary else SettingsPalette.CardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { ThemeState.setBrandTheme(context, brand) }
                                .testTag("brand_theme_${brand.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Dual overlapping color swatches
                                Box(
                                    modifier = Modifier
                                        .width(34.dp)
                                        .height(26.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(21.dp)
                                            .clip(CircleShape)
                                            .background(brand.primaryColor)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .offset(x = 12.dp, y = 8.dp)
                                            .clip(CircleShape)
                                            .background(brand.accentColor)
                                            .border(1.5.dp, Color.White, CircleShape)
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Text(
                                    text = if (isBn) brand.titleBn else brand.titleEn,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = SettingsPalette.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )

                                // Custom radio circle matching reference
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .border(
                                            width = 1.75.dp,
                                            color = if (isSelected) SettingsPalette.TextPrimary else Color(0xFF6B7280),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(SettingsPalette.TextPrimary)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
                }
            )
        }

        // 3. Home Screen Widget Studio Card
        item {
            WidgetStudioCard(
                isBn = isBn,
                storeName = storeName,
                sales = sales,
                saleItems = saleItems,
                products = products,
                lowStockProducts = lowStockProducts,
                onQuickNavigate = onNavigateToTab,
                saleReturns = saleReturns,
                allReturnItems = allReturnItems
            )
        }

        // 4. Notifications & Channel Controls Card
        item {
            NotificationSettingsCard(isBn = isBn)
        }

        // 4 & 5. App Language + App Diagnostics (2 columns on Expanded tablet)
        item {
            AdaptiveTwoCardRow(
                spacing = 14.dp,
                first = {
            SettingsCardContainer(modifier = Modifier.testTag("language_settings_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsLeadingBadge(
                        icon = Icons.Default.Language,
                        bgColor = SettingsPalette.BlueSoftBg,
                        iconTint = SettingsPalette.Blue
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isBn) "অ্যাপের ভাষা (Language)" else "App Language",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) "বাংলা বা ইংরেজি UI পরিবর্তন করুন" else "Switch interface between Bengali and English",
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = LanguageState.currentLanguage == AppLanguage.BN,
                        onClick = { LanguageState.setLanguage(AppLanguage.BN) },
                        label = { Text("বাংলা (Bengali)", fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(12.sp, 14.sp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SettingsPalette.Maroon,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (isTablet) Modifier.defaultMinSize(minHeight = 48.dp) else Modifier)
                            .testTag("select_lang_bn")
                    )
                    FilterChip(
                        selected = LanguageState.currentLanguage == AppLanguage.EN,
                        onClick = { LanguageState.setLanguage(AppLanguage.EN) },
                        label = { Text("English", fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(12.sp, 14.sp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SettingsPalette.Maroon,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (isTablet) Modifier.defaultMinSize(minHeight = 48.dp) else Modifier)
                            .testTag("select_lang_en")
                    )
                }
            }
                },
                second = {
            SettingsCardContainer(modifier = Modifier.testTag("app_diagnostics_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsLeadingBadge(
                        icon = Icons.Outlined.Info,
                        bgColor = SettingsPalette.SubtleSurface,
                        iconTint = SettingsPalette.NavyIcon
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isBn) "অ্যাপ ও সিস্টেম তথ্য" else "App & System Diagnostics",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} • ${BuildConfig.APPLICATION_ID}",
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                DiagnosticRow("Local Engine", "Room SQLite (Schema v2)")
                DiagnosticRow("Cloud Engine", "Firestore Offline-First Sync")
                DiagnosticRow(
                    "Active Account",
                    currentUser?.email ?: if (authManager != null) "Signed Out" else "Local Mode"
                )
            }
                }
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = adaptiveBodySize(12.sp, 14.sp), color = SettingsPalette.TextSecondary)
        Text(value, fontSize = adaptiveBodySize(12.sp, 14.sp), fontWeight = FontWeight.SemiBold, color = SettingsPalette.TextPrimary)
    }
}
