package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.HomeWork
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.example.data.auth.AuthUser
import com.example.data.model.Expense
import com.example.data.model.StockOutEntry
import com.example.ui.components.GallaRegisterDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.screens.expense.LogExpenseDialog
import com.example.ui.screens.expense.ReceiptPhotoViewerDialog
import com.example.ui.screens.expense.StockOutExpenseDetailDialog
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.ExpenseDateUtils
import com.example.util.ExpensePeriod
import com.example.util.StockOutAccountingHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ExpenseCategory(
    val key: String,
    val enLabel: String,
    val bnLabel: String,
    val emoji: String,
    val icon: ImageVector,
    val color: Color,
    val badgeBg: Color,
    val enPresets: List<String>,
    val bnPresets: List<String>
) {
    FOOD_TEA(
        key = "FOOD_TEA",
        enLabel = "Food & Tea",
        bnLabel = "খাবার ও চা",
        emoji = "🍲",
        icon = Icons.Default.Restaurant,
        color = Color(0xFFD97706),
        badgeBg = Color(0xFFFEF3C7),
        enPresets = listOf("Staff Lunch / Meal", "Tea & Biscuits", "Daily Tiffin", "Snacks & Water"),
        bnPresets = listOf("দুপুরের খাবার", "চা ও বিস্কুট", "সকালের টিফিন", "পানি ও নাস্তা")
    ),
    DAILY_MISC(
        key = "DAILY_MISC",
        enLabel = "Daily Misc",
        bnLabel = "দৈনিক খুচরা",
        emoji = "📝",
        icon = Icons.Default.EditNote,
        color = Color(0xFF2563EB),
        badgeBg = Color(0xFFDBEAFE),
        enPresets = listOf("Drinking Water", "Cleaning Supplies", "Shop Stationery", "Poly Bags"),
        bnPresets = listOf("খাবার পানি", "পরিষ্কার-পরিচ্ছন্নতা", "স্টেশনারি", "পলি ব্যাগ")
    ),
    RENT(
        key = "RENT",
        enLabel = "Rent",
        bnLabel = "দোকান ভাড়া",
        emoji = "🏠",
        icon = Icons.Default.HomeWork,
        color = Color(0xFF5C6BC0),
        badgeBg = Color(0xFFE8EAF6),
        enPresets = listOf("Monthly Shop Rent", "Godown Rent"),
        bnPresets = listOf("মাসিক দোকান ভাড়া", "গুদাম ভাড়া")
    ),
    ELECTRICITY(
        key = "ELECTRICITY",
        enLabel = "Electricity",
        bnLabel = "বিদ্যুৎ বিল",
        emoji = "⚡",
        icon = Icons.Default.Bolt,
        color = Color(0xFFD97706),
        badgeBg = Color(0xFFFEF3C7),
        enPresets = listOf("Electricity", "Generator / Inverter", "WiFi / Recharge"),
        bnPresets = listOf("বিদ্যুৎ বিল", "জেনারেটর / ইনভার্টার", "ওয়াইফাই / রিচার্জ")
    ),
    TRANSPORT(
        key = "TRANSPORT",
        enLabel = "Transport",
        bnLabel = "পরিবহন",
        emoji = "🚚",
        icon = Icons.Default.LocalShipping,
        color = Color(0xFF0284C7),
        badgeBg = Color(0xFFE0F2FE),
        enPresets = listOf("Van / Auto Fare", "Porter / Coolie", "Delivery Fuel"),
        bnPresets = listOf("ভ্যান / অটো ভাড়া", "কুলি খরচ", "গাড়ির তেল")
    ),
    PACKAGING(
        key = "PACKAGING",
        enLabel = "Packaging",
        bnLabel = "প্যাকেজিং",
        emoji = "📦",
        icon = Icons.Default.ShoppingBag,
        color = Color(0xFF9333EA),
        badgeBg = Color(0xFFF3E8FF),
        enPresets = listOf("Carry Bags", "Packing Tape / Roll"),
        bnPresets = listOf("ক্যারি ব্যাগ", "টেপ ও প্যাকিং রোল")
    ),
    SALARY(
        key = "SALARY",
        enLabel = "Wages",
        bnLabel = "বেতন / মজুরি",
        emoji = "💰",
        icon = Icons.Default.Badge,
        color = Color(0xFF2563EB),
        badgeBg = Color(0xFFDBEAFE),
        enPresets = listOf("Staff Weekly Wage", "Staff Monthly Salary", "Helper Bonus"),
        bnPresets = listOf("সাপ্তাহিক মজুরি", "মাসিক বেতন", "বোনাস")
    ),
    MAINTENANCE(
        key = "MAINTENANCE",
        enLabel = "Maintenance",
        bnLabel = "মেরামত",
        emoji = "🔧",
        icon = Icons.Default.Build,
        color = Color(0xFF475569),
        badgeBg = Color(0xFFF1F5F9),
        enPresets = listOf("Shop Repair", "Fridge / Scale Service"),
        bnPresets = listOf("দোকান মেরামত", "ফ্রিজ / মেশিন সার্ভিস")
    ),
    STOCK_LOSS(
        key = "STOCK_LOSS",
        enLabel = "Stock Loss",
        bnLabel = "স্টক ক্ষতি",
        emoji = "📉",
        icon = Icons.Default.Warning,
        color = Color(0xFFDC2626),
        badgeBg = Color(0xFFFEE2E2),
        enPresets = emptyList(),
        bnPresets = emptyList()
    ),
    SHOP_USE(
        key = "SHOP_USE",
        enLabel = "Shop Use",
        bnLabel = "দোকান খরচ",
        emoji = "🏪",
        icon = Icons.Default.Storefront,
        color = Color(0xFF0D9488),
        badgeBg = Color(0xFFCCFBF1),
        enPresets = listOf("Packaging / Carry Bags", "Cleaning Supplies", "Staff Tea / Snacks", "Shop Display"),
        bnPresets = listOf("প্যাকেজিং / ব্যাগ", "পরিষ্কার-পরিচ্ছন্নতা", "স্টাফ চা / নাস্তা", "দোকান ডিসপ্লে")
    ),
    PERSONAL_USE(
        key = "PERSONAL_USE",
        enLabel = "Personal Use",
        bnLabel = "নিজস্ব ব্যবহার",
        emoji = "👤",
        icon = Icons.Default.Person,
        color = Color(0xFF64748B),
        badgeBg = Color(0xFFE2E8F0),
        enPresets = listOf("Personal Cash Draw", "Home Grocery", "Family Expense", "Personal Item"),
        bnPresets = listOf("ব্যক্তিগত নগদ", "সংসারের বাজার", "পারিবারিক খরচ", "ব্যক্তিগত পণ্য")
    ),
    OTHER(
        key = "OTHER",
        enLabel = "Misc",
        bnLabel = "অন্যান্য",
        emoji = "🧾",
        icon = Icons.Default.ReceiptLong,
        color = Color(0xFF7E57C2),
        badgeBg = Color(0xFFEDE9FE),
        enPresets = listOf("Misc Expense", "Bank / UPI Fee"),
        bnPresets = listOf("অন্যান্য খরচ", "ব্যাংক চার্জ")
    );

    companion object {
        fun fromKey(key: String): ExpenseCategory {
            val norm = key.trim().uppercase(Locale.ROOT)
            return when (norm) {
                "FOOD_TEA", "TEA_SNACKS", "FOOD", "FOOD & TEA" -> FOOD_TEA
                "DAILY_MISC", "DAILY MISC" -> DAILY_MISC
                "SALARY", "WAGES", "STAFF WAGES" -> SALARY
                "STOCK_LOSS", "STOCK LOSS" -> STOCK_LOSS
                "SHOP_USE", "SHOP USE", "SHOP_EXPENSE", "SHOP EXPENSE", "SHOP EXPENSE USE" -> SHOP_USE
                "PERSONAL_USE", "PERSONAL", "PERSONAL USE", "PERSONAL_DRAW",
                "OWNER'S DRAWING", "OWNERS_DRAWING", "OWNERS DRAWING", "OWNER DRAWING" -> PERSONAL_USE
                "OTHER", "MISC", "MISCELLANEOUS" -> OTHER
                else -> entries.find {
                    it.key.equals(key, ignoreCase = true) ||
                        it.enLabel.equals(key, ignoreCase = true)
                } ?: OTHER
            }
        }
    }
}

private val VisibleFilterCategories = listOf(
    ExpenseCategory.STOCK_LOSS,
    ExpenseCategory.SHOP_USE,
    ExpenseCategory.FOOD_TEA,
    ExpenseCategory.DAILY_MISC,
    ExpenseCategory.RENT,
    ExpenseCategory.ELECTRICITY,
    ExpenseCategory.SALARY,
    ExpenseCategory.TRANSPORT,
    ExpenseCategory.PERSONAL_USE,
    ExpenseCategory.OTHER
)

private data class QuickExpenseShortcut(
    val label: String,
    val bnLabel: String,
    val category: ExpenseCategory,
    val presetNote: String,
    val lightBgColor: Color,
    val darkBgColor: Color
)

private val QuickDailyShortcuts = listOf(
    QuickExpenseShortcut("🍲 Food / Lunch", "🍲 খাবার / দুপুর", ExpenseCategory.FOOD_TEA, "Staff Lunch / Meal", Color(0xFFFCE7F3), Color(0xFF33202A)),
    QuickExpenseShortcut("☕ Tea & Snacks", "☕ চা ও নাস্তা", ExpenseCategory.FOOD_TEA, "Tea & Biscuits", Color(0xFFFDF2F8), Color(0xFF2F212B)),
    QuickExpenseShortcut("📝 Daily Misc", "📝 দৈনিক খুচরা", ExpenseCategory.DAILY_MISC, "", Color(0xFFE0E7FF), Color(0xFF20283D)),
    QuickExpenseShortcut("🧹 Water / Cleaning", "🧹 পানি / পরিষ্কার", ExpenseCategory.DAILY_MISC, "Drinking Water & Cleaning", Color(0xFFE0F2FE), Color(0xFF1D2C3A))
)

@Composable
fun ExpenseScreen(
    viewModel: StoreViewModel,
    @Suppress("UNUSED_PARAMETER") currentUser: AuthUser? = null
) {
    val context = LocalContext.current
    val isBn = LanguageState.currentLanguage == AppLanguage.BN
    val expenses by viewModel.expenses.collectAsState()
    val stockOutEntries by viewModel.stockOutEntries.collectAsState()
    val stockOutById = remember(stockOutEntries) { stockOutEntries.associateBy { it.id } }

    var selectedPeriodName by rememberSaveable { mutableStateOf(ExpensePeriod.MONTH.name) }
    val selectedPeriod = ExpensePeriod.entries.find { it.name == selectedPeriodName } ?: ExpensePeriod.MONTH
    var periodOffset by rememberSaveable { mutableIntStateOf(0) }
    var selectedCategoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategoryFilter = selectedCategoryKey?.let { key ->
        ExpenseCategory.entries.find { it.key == key }
    }

    // Dialog states
    var showLogDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var quickDialogCategory by remember { mutableStateOf(ExpenseCategory.FOOD_TEA) }
    var quickDialogPresetNote by remember { mutableStateOf("") }
    var viewingPhotoExpense by remember { mutableStateOf<Expense?>(null) }
    var viewingStockOutExpense by remember { mutableStateOf<Expense?>(null) }
    var expenseToDelete by remember { mutableStateOf<Expense?>(null) }
    var showGallaDialog by remember { mutableStateOf(false) }

    val periodLabel = remember(selectedPeriod, periodOffset, isBn) {
        ExpenseDateUtils.formatPeriodLabel(selectedPeriod, periodOffset, isBn)
    }

    val periodExpenses = remember(expenses, selectedPeriod, periodOffset) {
        ExpenseDateUtils.filterExpensesByPeriod(expenses, selectedPeriod, periodOffset)
    }

    val personalTotal = remember(periodExpenses) {
        periodExpenses.filter { ExpenseDateUtils.isPersonalUseExpense(it) }.sumOf { it.amount }
    }
    val shopExpenses = remember(periodExpenses) {
        periodExpenses.filterNot { ExpenseDateUtils.isPersonalUseExpense(it) }
    }
    val shopTotal = remember(shopExpenses) { shopExpenses.sumOf { it.amount } }
    val totalInclPersonal = shopTotal + personalTotal

    val foodTeaTotal = remember(shopExpenses) {
        shopExpenses.filter { ExpenseCategory.fromKey(it.category) == ExpenseCategory.FOOD_TEA }.sumOf { it.amount }
    }
    val otherShopTotal = (shopTotal - foodTeaTotal).coerceAtLeast(0.0)

    val categoryTotals = remember(periodExpenses) {
        val map = mutableMapOf<ExpenseCategory, Double>()
        for (cat in ExpenseCategory.entries) map[cat] = 0.0
        for (exp in periodExpenses) {
            val cat = if (ExpenseDateUtils.isPersonalUseExpense(exp)) {
                ExpenseCategory.PERSONAL_USE
            } else {
                ExpenseCategory.fromKey(exp.category)
            }
            map[cat] = (map[cat] ?: 0.0) + exp.amount
        }
        map
    }

    val displayedExpenses = remember(periodExpenses, selectedCategoryFilter) {
        val target = selectedCategoryFilter ?: return@remember periodExpenses
        periodExpenses.filter { exp ->
            val resolvedCat = if (ExpenseDateUtils.isPersonalUseExpense(exp)) {
                ExpenseCategory.PERSONAL_USE
            } else {
                ExpenseCategory.fromKey(exp.category)
            }
            resolvedCat == target
        }
    }

    val dayGroups = remember(displayedExpenses, isBn) {
        ExpenseDateUtils.groupExpensesByDay(displayedExpenses, isBn = isBn)
    }

    val appColors = MaterialTheme.appColors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appColors.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 92.dp)
        ) {
            // 1. Top Period Summary Card
            item {
                ExpenseSummaryHeaderCard(
                    periodLabel = periodLabel,
                    selectedPeriod = selectedPeriod,
                    shopTotal = shopTotal,
                    personalTotal = personalTotal,
                    totalInclPersonal = totalInclPersonal,
                    foodTeaTotal = foodTeaTotal,
                    otherShopTotal = otherShopTotal,
                    isPersonalFilterActive = selectedCategoryFilter == ExpenseCategory.PERSONAL_USE,
                    isBn = isBn,
                    onSelectPeriod = { newPeriod ->
                        selectedPeriodName = newPeriod.name
                        periodOffset = 0
                    },
                    onTogglePersonalFilter = {
                        selectedCategoryKey = if (selectedCategoryFilter == ExpenseCategory.PERSONAL_USE) {
                            null
                        } else {
                            ExpenseCategory.PERSONAL_USE.key
                        }
                    },
                    onOpenGalla = { showGallaDialog = true }
                )
            }

                // 2. Date Navigation Bar Card (< Calendar Label > Today)
                item {
                    PeriodNavigationBar(
                        periodLabel = periodLabel,
                        isAtToday = periodOffset == 0,
                        isBn = isBn,
                        onPrev = { periodOffset -= 1 },
                        onNext = { periodOffset += 1 },
                        onToday = { periodOffset = 0 }
                    )
                }

                // 3. Quick Daily Expenses (Tap to Log)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isBn) "দ্রুত দৈনিক খরচ (ট্যাপ করে লিখুন):" else "Quick Daily Expenses (Tap to Log):",
                            fontSize = adaptiveBodySize(12.sp, 14.sp),
                            fontWeight = FontWeight.Medium,
                            color = appColors.textSecondary
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("quick_daily_expenses_row")
                        ) {
                            items(QuickDailyShortcuts) { shortcut ->
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            editingExpense = null
                                            quickDialogCategory = shortcut.category
                                            quickDialogPresetNote = shortcut.presetNote
                                            showLogDialog = true
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (appColors.isDark) shortcut.darkBgColor else shortcut.lightBgColor,
                                    border = if (appColors.isDark) BorderStroke(1.dp, appColors.cardBorder) else null
                                ) {
                                    Text(
                                        text = if (isBn) shortcut.bnLabel else shortcut.label,
                                        fontSize = adaptiveBodySize(12.sp, 14.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Category Filter Chips with Period Totals
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("expense_category_chips_row")
                    ) {
                        item {
                            val allSelected = selectedCategoryFilter == null
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedCategoryKey = null }
                                    .testTag("filter_cat_all"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (allSelected) appColors.accentMaroon else appColors.cardSurface,
                                border = if (allSelected) null else BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Text(
                                    text = "${if (isBn) "সব" else "All"} ₹${ExpenseDateUtils.formatMoney(totalInclPersonal)}",
                                    fontSize = adaptiveBodySize(12.sp, 14.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = if (allSelected) Color.White else appColors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }

                        items(VisibleFilterCategories) { cat ->
                            val isSelected = selectedCategoryFilter == cat
                            val catSum = categoryTotals[cat] ?: 0.0
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedCategoryKey = if (isSelected) null else cat.key
                                    }
                                    .testTag("filter_cat_${cat.key}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) appColors.accentMaroon else appColors.cardSurface,
                                border = if (isSelected) null else BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Text(
                                    text = "${if (isBn) cat.bnLabel else cat.enLabel} ${cat.emoji} ₹${ExpenseDateUtils.formatMoney(catSum)}",
                                    fontSize = adaptiveBodySize(12.sp, 14.sp),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else appColors.textPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                // 5. Grouped-by-Date Timeline
                if (dayGroups.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp)
                                .testTag("expense_empty_state_card"),
                            shape = RoundedCornerShape(16.dp),
                            color = appColors.cardSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    tint = appColors.textSecondary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (isBn) "এই সময়ে কোনো খরচ লিপিবদ্ধ নেই" else "No expenses logged for this period",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    dayGroups.forEach { group ->
                        item(key = "header_${group.dayKey}") {
                            DayGroupHeaderCard(group = group, isBn = isBn)
                        }
                        items(group.items, key = { it.id }) { expense ->
                            val isAutoStockOut = StockOutAccountingHelper.isAutoGeneratedStockOutExpense(expense)
                            val linkedMovementId = expense.stockMovementId.ifBlank { expense.id.removePrefix("stockout_") }
                            val linkedStockOut = if (isAutoStockOut) stockOutById[linkedMovementId] else null
                            ExpenseTimelineCard(
                                expense = expense,
                                linkedStockOut = linkedStockOut,
                                isAutoStockOut = isAutoStockOut,
                                isBn = isBn,
                                onClick = {
                                    if (isAutoStockOut) {
                                        viewingStockOutExpense = expense
                                    } else {
                                        editingExpense = expense
                                        showLogDialog = true
                                    }
                                },
                                onViewPhoto = { viewingPhotoExpense = expense },
                                onEdit = {
                                    if (!isAutoStockOut) {
                                        editingExpense = expense
                                        showLogDialog = true
                                    }
                                },
                                onDuplicate = {
                                    if (!isAutoStockOut) {
                                        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
                                        val duplicated = expense.copy(
                                            id = UUID.randomUUID().toString(),
                                            date = nowStr,
                                            needsSync = true
                                        )
                                        viewModel.recordExpense(duplicated)
                                    }
                                },
                                onDelete = {
                                    if (!isAutoStockOut) {
                                        expenseToDelete = expense
                                    }
                                },
                                onOpenStockOutDetail = { viewingStockOutExpense = expense }
                            )
                        }
                    }
                }
            }

            // Maroon Rounded-Square FAB matching screenshot
            FloatingActionButton(
                onClick = {
                    editingExpense = null
                    quickDialogCategory = ExpenseCategory.FOOD_TEA
                    quickDialogPresetNote = ""
                    showLogDialog = true
                },
                containerColor = appColors.accentMaroon,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("add_expense_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = if (isBn) "খরচ যোগ করুন" else "Log New Expense"
                )
            }
        }

    if (showLogDialog) {
        LogExpenseDialog(
            isBn = isBn,
            initialExpense = editingExpense,
            initialCategory = quickDialogCategory,
            initialPresetNote = quickDialogPresetNote,
            onDismiss = {
                showLogDialog = false
                editingExpense = null
            },
            onSave = { savedExpense ->
                viewModel.recordExpense(savedExpense)
                showLogDialog = false
                editingExpense = null
            }
        )
    }

    if (viewingPhotoExpense != null) {
        ReceiptPhotoViewerDialog(
            expense = viewingPhotoExpense!!,
            isBn = isBn,
            onDismiss = { viewingPhotoExpense = null }
        )
    }

    if (viewingStockOutExpense != null) {
        val targetExpense = viewingStockOutExpense!!
        val movementId = targetExpense.stockMovementId.ifBlank { targetExpense.id.removePrefix("stockout_") }
        StockOutExpenseDetailDialog(
            expense = targetExpense,
            linkedStockOut = stockOutById[movementId],
            isBn = isBn,
            onUndoStockOut = { exp, onResult ->
                viewModel.undoStockOut(exp) { result ->
                    onResult(result)
                    if (result.isSuccess) {
                        Toast.makeText(
                            context,
                            if (isBn) "স্টক ফিরিয়ে আনা হয়েছে এবং খরচ মুছে ফেলা হয়েছে" else "Stock restored and entry removed",
                            Toast.LENGTH_SHORT
                        ).show()
                        viewingStockOutExpense = null
                    }
                }
            },
            onDismiss = { viewingStockOutExpense = null }
        )
    }


    if (expenseToDelete != null) {
        val exp = expenseToDelete!!
        AlertDialog(
            onDismissRequest = { expenseToDelete = null },
            title = { Text(if (isBn) "খরচ ডিলিট করবেন?" else "Delete Expense?") },
            text = {
                Text(
                    if (isBn) {
                        "আপনি কি নিশ্চিত যে ₹${ExpenseDateUtils.formatMoney(exp.amount)} টাকার এই খরচটি মুছে ফেলতে চান?"
                    } else {
                        "Are you sure you want to delete this expense of ₹${ExpenseDateUtils.formatMoney(exp.amount)}?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteExpense(exp.id)
                        expenseToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isBn) "মুছে ফেলুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { expenseToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
    if (showGallaDialog) {
        GallaRegisterDialog(
            viewModel = viewModel,
            staffId = currentUser?.email ?: "",
            staffName = currentUser?.displayName ?: "",
            onDismissRequest = { showGallaDialog = false }
        )
    }
}

@Composable
private fun ExpenseSummaryHeaderCard(
    periodLabel: String,
    selectedPeriod: ExpensePeriod,
    shopTotal: Double,
    personalTotal: Double,
    totalInclPersonal: Double,
    foodTeaTotal: Double,
    otherShopTotal: Double,
    isPersonalFilterActive: Boolean,
    isBn: Boolean,
    onSelectPeriod: (ExpensePeriod) -> Unit,
    onTogglePersonalFilter: () -> Unit,
    onOpenGalla: () -> Unit = {}
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_summary_header_card"),
        shape = RoundedCornerShape(18.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Row 1: Period label & Day | Week | Month segmented switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = periodLabel,
                    color = appColors.accentMaroon,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.elevatedSurface
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        ExpensePeriod.entries.forEach { period ->
                            val isSelected = selectedPeriod == period
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectPeriod(period) }
                                    .testTag("period_tab_${period.name}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) appColors.accentMaroon else Color.Transparent
                            ) {
                                Text(
                                    text = if (isBn) period.bnLabel else period.enLabel,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else appColors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Row 2: Shop Expense big number & Personal Use pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Column {
                        Text(
                            text = if (isBn) "দোকান খরচ" else "Shop Expense",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = if (isBn) "(ব্যক্তিগত বাদে)" else "(excludes personal use)",
                            fontSize = 10.sp,
                            color = appColors.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "₹${ExpenseDateUtils.formatMoney(shopTotal)}",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = appColors.accentMaroon,
                        maxLines = 1
                    )
                }

                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onTogglePersonalFilter)
                        .testTag("personal_use_summary_pill"),
                    shape = RoundedCornerShape(20.dp),
                    color = if (isPersonalFilterActive) appColors.subtleSurface else appColors.elevatedSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isPersonalFilterActive) appColors.accentMaroon else appColors.cardBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${if (isBn) "ব্যক্তিগত" else "Personal Use"} ₹${ExpenseDateUtils.formatMoney(personalTotal)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                    }
                }
            }

            // Row 3: Total incl. personal
            Text(
                text = if (isBn) {
                    "ব্যক্তিগত সহ মোট ₹${ExpenseDateUtils.formatMoney(totalInclPersonal)}"
                } else {
                    "Total incl. personal ₹${ExpenseDateUtils.formatMoney(totalInclPersonal)}"
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = appColors.textPrimary
            )

            // Row 4: Food & Tea vs Other breakdown + Galla Register button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) {
                        "খাবার ও চা ₹${ExpenseDateUtils.formatMoney(foodTeaTotal)} • অন্যান্য ₹${ExpenseDateUtils.formatMoney(otherShopTotal)}"
                    } else {
                        "Food & Tea ₹${ExpenseDateUtils.formatMoney(foodTeaTotal)} • Other ₹${ExpenseDateUtils.formatMoney(otherShopTotal)}"
                    },
                    fontSize = 12.sp,
                    color = appColors.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightGoldTint,
                    border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenGalla() }
                        .testTag("expense_open_galla_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PointOfSale,
                            contentDescription = if (isBn) "গাল্লা হিসাব" else "Galla Register",
                            tint = appColors.warningAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isBn) "গাল্লা হিসাব" else "Galla",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.warningAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodNavigationBar(
    periodLabel: String,
    isAtToday: Boolean,
    isBn: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onPrev,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("period_prev_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = if (isBn) "পূর্ববর্তী" else "Previous period",
                    tint = appColors.textPrimary
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = null,
                    tint = appColors.accentMaroon,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = periodLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("period_next_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = if (isBn) "পরবর্তী" else "Next period",
                    tint = appColors.textPrimary
                )
            }

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isAtToday, onClick = onToday)
                    .padding(end = 6.dp)
                    .testTag("period_today_button"),
                shape = RoundedCornerShape(10.dp),
                color = appColors.restockAlertTint.copy(alpha = if (isAtToday) 0.55f else 1f)
            ) {
                Text(
                    text = if (isBn) "আজ" else "Today",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.accentMaroon,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun DayGroupHeaderCard(
    group: com.example.util.ExpenseDayGroup,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = appColors.elevatedSurface,
        border = if (appColors.isDark) BorderStroke(1.dp, appColors.cardBorder) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = group.headerLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = appColors.textPrimary
            )
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "₹${ExpenseDateUtils.formatMoney(group.grandTotal)} ${if (isBn) "মোট" else "total"}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.accentMaroon
                )
                Text(
                    text = "${if (isBn) "দোকান" else "Shop"} ₹${ExpenseDateUtils.formatMoney(group.shopTotal)} • ${if (isBn) "ব্যক্তিগত" else "Personal"} ₹${ExpenseDateUtils.formatMoney(group.personalTotal)}",
                    fontSize = 11.sp,
                    color = appColors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun ExpenseTimelineCard(
    expense: Expense,
    linkedStockOut: StockOutEntry?,
    isAutoStockOut: Boolean,
    isBn: Boolean,
    onClick: () -> Unit,
    onViewPhoto: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onOpenStockOutDetail: () -> Unit
) {
    val isPersonal = remember(expense) { ExpenseDateUtils.isPersonalUseExpense(expense) }
    val isStockLoss = remember(expense) { ExpenseDateUtils.isStockLossExpense(expense) }
    val isShopUse = remember(expense) { ExpenseDateUtils.isShopUseExpense(expense) }
    val category = remember(expense, isPersonal, isStockLoss, isShopUse) {
        when {
            isStockLoss -> ExpenseCategory.STOCK_LOSS
            isShopUse -> ExpenseCategory.SHOP_USE
            isPersonal -> ExpenseCategory.PERSONAL_USE
            else -> ExpenseCategory.fromKey(expense.category)
        }
    }
    val stockOutProductName = remember(expense, linkedStockOut) {
        expense.productName.ifBlank { linkedStockOut?.productName ?: "" }
    }
    val stockOutSubReason = remember(expense, linkedStockOut) {
        expense.subReason.ifBlank { linkedStockOut?.reason ?: "" }
    }
    val displayTitle = remember(expense, category, isPersonal, isShopUse, isAutoStockOut, stockOutProductName, isBn) {
        when {
            isAutoStockOut && isShopUse && expense.note.isNotBlank() -> expense.note.trim()
            isAutoStockOut && stockOutProductName.isNotBlank() -> stockOutProductName
            isPersonal -> {
                val raw = expense.note.trim()
                when {
                    raw.startsWith("Personal use:", ignoreCase = true) -> raw
                    raw.equals("Personal use", ignoreCase = true) -> if (isBn) "নিজস্ব ব্যবহার" else "Personal use: Item"
                    raw.startsWith("Personal use", ignoreCase = true) -> "Personal use: ${raw.removePrefix("Personal use").removePrefix("personal use").trimStart(':', '-', ' ')}"
                    raw.isNotEmpty() -> "Personal use: $raw"
                    else -> if (isBn) "নিজস্ব ব্যবহার" else "Personal use: Item"
                }
            }
            else -> expense.note.trim().ifBlank { if (isBn) category.bnLabel else category.enLabel }
        }
    }
    val timeText = remember(expense.date) { ExpenseDateUtils.formatTimeLower12h(expense.date) }
    var menuExpanded by remember { mutableStateOf(false) }

    val appColors = MaterialTheme.appColors
    val purpleTintBg = if (appColors.isDark) Color(0xFF2B2340) else Color(0xFFEDE9FE)
    val purpleAccent = if (appColors.isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)
    val tealTintBg = if (appColors.isDark) Color(0xFF132F2C) else Color(0xFFCCFBF1)
    val tealAccent = if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("expense_card_${expense.id}"),
        shape = RoundedCornerShape(14.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = when {
                    isStockLoss -> appColors.lightRedTint
                    isShopUse -> tealTintBg
                    isAutoStockOut && isPersonal -> purpleTintBg
                    else -> appColors.elevatedSurface
                },
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = category.icon,
                        contentDescription = null,
                        tint = when {
                            isStockLoss -> appColors.dangerAccent
                            isShopUse -> tealAccent
                            isAutoStockOut && isPersonal -> purpleAccent
                            else -> appColors.textSecondary
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = displayTitle,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isStockLoss) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = appColors.lightRedTint,
                            modifier = Modifier.testTag("stock_loss_tag_${expense.id}")
                        ) {
                            Text(
                                text = if (stockOutSubReason.isNotBlank()) "Stock Loss • $stockOutSubReason" else "Stock Loss",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.dangerAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (isShopUse) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = tealTintBg,
                            modifier = Modifier.testTag("shop_use_tag_${expense.id}")
                        ) {
                            Text(
                                text = if (isBn) "দোকান খরচ (Shop Use)" else "Shop Use",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = tealAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (isAutoStockOut && isPersonal) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = purpleTintBg,
                            modifier = Modifier.testTag("owners_drawing_tag_${expense.id}")
                        ) {
                            Text(
                                text = "Owner's Drawing",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = purpleAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (timeText.isNotBlank()) {
                        Text(
                            text = timeText,
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                    } else if (!isStockLoss && !isShopUse && !(isAutoStockOut && isPersonal)) {
                        Text(
                            text = if (isBn) category.bnLabel else category.enLabel,
                            fontSize = 11.sp,
                            color = appColors.textSecondary
                        )
                    }

                    if (expense.billPhotoUri.isNotBlank()) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onViewPhoto)
                                .testTag("bill_photo_badge_${expense.id}"),
                            shape = RoundedCornerShape(6.dp),
                            color = appColors.lightGreenTint
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    tint = appColors.successGreen,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = if (isBn) "বিল" else "Bill",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.successGreen
                                )
                                Icon(
                                    imageVector = Icons.Default.PhotoCamera,
                                    contentDescription = null,
                                    tint = appColors.successGreen,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }

                    if (expense.isRecurring) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = purpleTintBg
                        ) {
                            Text(
                                text = if (isBn) "মাসিক" else "Monthly",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = purpleAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (!isAutoStockOut) {
                        val normalizedMode = expense.paymentMode.trim().uppercase(Locale.ROOT).ifBlank { "CASH" }
                        val (modeLabel, modeBg, modeFg) = when {
                            normalizedMode == "UPI" -> Triple("UPI", appColors.infoTint, appColors.infoAccent)
                            normalizedMode == "BANK" || normalizedMode == "BANK TRANSFER" -> Triple(
                                if (isBn) "ব্যাংক" else "Bank",
                                appColors.navyPrimary.copy(alpha = 0.12f),
                                appColors.navyPrimary
                            )
                            else -> Triple(
                                if (isBn) "নগদ" else "Cash",
                                appColors.lightGreenTint,
                                appColors.successGreen
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = modeBg,
                            modifier = Modifier.testTag("expense_mode_badge_${expense.id}")
                        ) {
                            Text(
                                text = modeLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = modeFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = "₹${ExpenseDateUtils.formatMoney(expense.amount)}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAutoStockOut && isPersonal) purpleAccent else appColors.accentMaroon
            )

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("expense_menu_${expense.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = if (isBn) "বিকল্প" else "Expense options",
                        tint = appColors.textSecondary
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (isAutoStockOut) {
                        DropdownMenuItem(
                            text = { Text(if (isBn) "বিস্তারিত দেখুন" else "View Details") },
                            leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenStockOutDetail()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isBn) "স্টক-আউট বাতিল করুন (Undo)" else "Undo stock-out",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Restore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenStockOutDetail()
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(if (isBn) "পরিবর্তন করুন" else "Edit Expense") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        if (expense.billPhotoUri.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text(if (isBn) "বিলের ছবি দেখুন" else "View Bill Photo") },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onViewPhoto()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(if (isBn) "আবার লিখুন (কপি)" else "Duplicate Today") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDuplicate()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isBn) "মুছে ফেলুন" else "Delete",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}
