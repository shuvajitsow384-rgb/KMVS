package com.example.ui.screens.pnl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.data.model.Product
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.CompleteOrderCheckoutLogic
import com.example.util.DailyDiscountReport
import com.example.util.DailyDiscountReportEngine
import com.example.util.DiscountedSaleDetail
import com.example.util.StaffDiscountSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Entry card displayed on Reports (PnlScreen) strictly for Owner/Admin users.
 */
@Composable
fun DiscountsByStaffEntryCard(
    isBn: Boolean,
    onOpenClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenClick)
            .testTag("open_discounts_by_staff_report_card"),
        shape = RoundedCornerShape(16.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f)),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = appColors.lightGoldTint,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.LocalOffer,
                        contentDescription = null,
                        tint = appColors.warningAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (isBn) "স্টাফ অনুযায়ী ছাড় রিপোর্ট" else "Discounts by Staff",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                Text(
                    text = if (isBn) {
                        "মালিক/অ্যাডমিন — দৈনিক ছাড়, অনুমোদন, কারণ ও রাউন্ড-অফ অডিট"
                    } else {
                        "Owner/Admin — Daily staff discounts, approvals, reasons & round-off audit"
                    },
                    fontSize = 12.sp,
                    color = appColors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (isBn) "খুলুন" else "Open",
                tint = appColors.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Full-screen Owner/Admin-only Daily Discount Report ("Discounts by Staff").
 *
 * Strictly reads from local Room DB via `viewModel.loadRoomSalesForDiscountReport` — ZERO Firestore
 * reads, writes, or listeners.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailyDiscountReportDialog(
    viewModel: StoreViewModel,
    products: List<Product>,
    isOwnerOrAdmin: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val canAccess = DailyDiscountReportEngine.canAccessDailyDiscountReport(isOwnerOrAdmin)
    val productsById = remember(products) { products.associateBy { it.id } }
    val maxDiscountNoApprovalPct = remember(context) {
        StorePreferences.getMaxDiscountPct(context)
    }

    var dayOffset by remember { mutableIntStateOf(0) } // 0 = Today, -1 = Yesterday, ...
    var isLoading by remember { mutableStateOf(true) }
    var report by remember { mutableStateOf<DailyDiscountReport?>(null) }
    var selectedStaff by remember { mutableStateOf<StaffDiscountSummary?>(null) }

    val (dayStartMs, dayEndMs, baselineStartMs) = remember(dayOffset) {
        DailyDiscountReportEngine.resolveDayWindow(dayOffsetFromToday = dayOffset)
    }

    LaunchedEffect(canAccess, dayStartMs, dayEndMs, baselineStartMs, productsById, maxDiscountNoApprovalPct) {
        if (!canAccess) {
            isLoading = false
            report = null
            return@LaunchedEffect
        }
        isLoading = true
        viewModel.loadRoomSalesForDiscountReport(
            dayStartMs = dayStartMs,
            dayEndMs = dayEndMs,
            baselineStartMs = baselineStartMs
        ) { (daySales, baselineSales, itemsBySale) ->
            report = DailyDiscountReportEngine.buildReport(
                dayStartMs = dayStartMs,
                dayEndMs = dayEndMs,
                daySales = daySales,
                baselineSales = baselineSales,
                saleItemsBySaleId = itemsBySale,
                productsById = productsById,
                maxDiscountWithoutApprovalPct = maxDiscountNoApprovalPct
            )
            isLoading = false
        }
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy (EEE)", Locale.ENGLISH) }
    val dateLabel = remember(dayOffset, dayStartMs, isBn) {
        when (dayOffset) {
            0 -> if (isBn) "আজ · ${dateFormatter.format(Date(dayStartMs))}" else "Today · ${dateFormatter.format(Date(dayStartMs))}"
            -1 -> if (isBn) "গতকাল · ${dateFormatter.format(Date(dayStartMs))}" else "Yesterday · ${dateFormatter.format(Date(dayStartMs))}"
            else -> dateFormatter.format(Date(dayStartMs))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("daily_discount_report_dialog"),
            containerColor = appColors.background,
            topBar = {
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 2.dp
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "স্টাফ অনুযায়ী ছাড়" else "Discounts by Staff",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) "মালিক/অ্যাডমিন রিপোর্ট (অফলাইন লোকাল ডেটা)" else "Owner/Admin Report · Local Room Data",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("close_discount_report_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                    tint = appColors.textPrimary
                                )
                            }
                        }

                        if (canAccess) {
                            // Date Picker Row (Prev / Current Date / Next)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = { dayOffset -= 1 },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("discount_report_prev_day_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = if (isBn) "আগের দিন" else "Previous day",
                                        tint = appColors.navyPrimary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                ) {
                                    Text(
                                        text = dateLabel,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { if (dayOffset < 0) dayOffset += 1 },
                                    enabled = dayOffset < 0,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("discount_report_next_day_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = if (isBn) "পরের দিন" else "Next day",
                                        tint = if (dayOffset < 0) appColors.navyPrimary else appColors.textSecondary.copy(alpha = 0.35f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            if (!canAccess) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = if (isBn) "শুধুমাত্র মালিক/অ্যাডমিনের জন্য" else "Owner / Admin Access Only",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "স্টাফ অ্যাকাউন্ট থেকে দৈনিক ছাড় রিপোর্ট দেখা যাবে না।"
                                } else {
                                    "Staff accounts cannot open the Daily Discount Report."
                                },
                                fontSize = 13.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }
                }
            } else if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = appColors.navyPrimary)
                }
            } else {
                val data = report
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (data != null) {
                        // Top Day Total + Separate Round-off Line
                        item {
                            DayTotalsSummaryCard(report = data, isBn = isBn)
                        }

                        if (data.staffSummaries.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = appColors.cardSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) "এই দিনে কোনো ছাড় দেওয়া হয়নি" else "No discounts recorded on this day",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.textPrimary
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "মোট সম্পন্ন বিল: ${data.totalCompletedSalesCount}"
                                            } else {
                                                "Completed bills on this day: ${data.totalCompletedSalesCount}"
                                            },
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }
                            }
                        } else {
                            items(data.staffSummaries, key = { it.staffId }) { staff ->
                                StaffDiscountCard(
                                    summary = staff,
                                    report = data,
                                    isBn = isBn,
                                    onClick = { selectedStaff = staff }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Drill-down dialog when tapping a staff card
    val activeStaff = selectedStaff
    if (activeStaff != null) {
        StaffDiscountSalesDrillDownDialog(
            summary = activeStaff,
            isBn = isBn,
            onDismiss = { selectedStaff = null }
        )
    }
}

@Composable
private fun DayTotalsSummaryCard(
    report: DailyDiscountReport,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    val roundOffSign = when {
        report.totalRoundOffPaise > 0L -> "+"
        report.totalRoundOffPaise < 0L -> "-"
        else -> ""
    }
    val roundOffAbs = kotlin.math.abs(report.totalRoundOffPaise)
    val roundOffFormatted = "$roundOffSign${CompleteOrderCheckoutLogic.formatPaiseRupee(roundOffAbs)}"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discount_report_day_totals_card"),
        shape = RoundedCornerShape(16.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.navyPrimary.copy(alpha = 0.25f)),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isBn) "দিনের মোট ছাড়" else "Day Total Discount",
                        fontSize = 12.5.sp,
                        color = appColors.textSecondary
                    )
                    Text(
                        text = CompleteOrderCheckoutLogic.formatPaiseRupee(report.totalDiscountPaise),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = appColors.textPrimary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.elevatedSurface
                ) {
                    Text(
                        text = if (isBn) {
                            "${report.totalDiscountedSalesCount} / ${report.totalCompletedSalesCount} বিল"
                        } else {
                            "${report.totalDiscountedSalesCount} / ${report.totalCompletedSalesCount} bills"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.navyPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            HorizontalDivider(color = appColors.cardBorder)

            // Separate Round-off Total line (explicitly NOT counted as discount)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isBn) "মোট রাউন্ড-অফ (আলাদা)" else "Round-off Total (Separate)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = if (isBn) "ছাড়ের মধ্যে গণ্য নয়" else "Not counted as discount",
                        fontSize = 11.sp,
                        color = appColors.textSecondary
                    )
                }
                Text(
                    text = roundOffFormatted,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.infoAccent
                )
            }

            if (report.store30DayAvgStaffDiscountPaise > 0L) {
                Text(
                    text = if (isBn) {
                        "গত ৩০ দিনের গড় (প্রতি স্টাফ/দিন): ${CompleteOrderCheckoutLogic.formatPaiseRupee(report.store30DayAvgStaffDiscountPaise)} · সর্বোচ্চ গড় ${String.format(Locale.US, "%.1f", report.store30DayAvgHighestPct)}%"
                    } else {
                        "30-day store avg (per staff/day): ${CompleteOrderCheckoutLogic.formatPaiseRupee(report.store30DayAvgStaffDiscountPaise)} · avg high ${String.format(Locale.US, "%.1f", report.store30DayAvgHighestPct)}%"
                    },
                    fontSize = 11.sp,
                    color = appColors.textSecondary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffDiscountCard(
    summary: StaffDiscountSummary,
    report: DailyDiscountReport,
    isBn: Boolean,
    onClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val amberBg = if (appColors.isDark) Color(0xFF3A2A10) else Color(0xFFFFFBEB)
    val amberBorder = if (appColors.isDark) Color(0xFFF59E0B) else Color(0xFFD97706)
    val amberInk = if (appColors.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("staff_discount_card_${summary.staffId}"),
        shape = RoundedCornerShape(14.dp),
        color = if (summary.isFlaggedAmber) amberBg else appColors.cardSurface,
        border = BorderStroke(
            width = if (summary.isFlaggedAmber) 1.5.dp else 1.dp,
            color = if (summary.isFlaggedAmber) amberBorder else appColors.cardBorder
        ),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.staffName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isBn) {
                            "${summary.discountedSalesCount} টি ছাড়যুক্ত বিল · অনুমোদন: ${summary.needingApprovalCount}"
                        } else {
                            "${summary.discountedSalesCount} discounted sales · ${summary.needingApprovalCount} needed approval"
                        },
                        fontSize = 12.sp,
                        color = appColors.textSecondary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = CompleteOrderCheckoutLogic.formatPaiseRupee(summary.totalDiscountPaise),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (summary.isFlaggedAmber) amberInk else appColors.textPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "গড় ${String.format(Locale.US, "%.1f", summary.averageDiscountPercent)}% · সর্বোচ্চ ${String.format(Locale.US, "%.1f", summary.highestDiscountPercent)}%"
                        } else {
                            "Avg ${String.format(Locale.US, "%.1f", summary.averageDiscountPercent)}% · High ${String.format(Locale.US, "%.1f", summary.highestDiscountPercent)}%"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = appColors.textSecondary
                    )
                }
            }

            if (summary.isFlaggedAmber) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (summary.hasBelowCostSale) {
                        AmberFlagChip(
                            label = if (isBn) "ক্রয়মূল্যের নিচে ছাড়" else "Below-cost discount",
                            ink = appColors.dangerAccent,
                            bg = appColors.lightRedTint
                        )
                    }
                    if (summary.isDiscountTotalAbove30DayAvg) {
                        AmberFlagChip(
                            label = if (isBn) {
                                "মোট ছাড় ৩০ দিনের গড়ের উপরে (${CompleteOrderCheckoutLogic.formatPaiseRupee(report.store30DayAvgStaffDiscountPaise)})"
                            } else {
                                "Total well above 30-day avg (${CompleteOrderCheckoutLogic.formatPaiseRupee(report.store30DayAvgStaffDiscountPaise)})"
                            },
                            ink = amberInk,
                            bg = amberBorder.copy(alpha = 0.16f)
                        )
                    }
                    if (summary.isHighestPctAbove30DayAvg) {
                        AmberFlagChip(
                            label = if (isBn) {
                                "সর্বোচ্চ % ৩০ দিনের গড়ের উপরে"
                            } else {
                                "Highest % well above 30-day avg"
                            },
                            ink = amberInk,
                            bg = amberBorder.copy(alpha = 0.16f)
                        )
                    }
                }
            }

            // Reason breakdown chips
            if (summary.reasonBreakdown.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.reasonBreakdown.forEach { (reason, count) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Text(
                                text = "$reason: $count",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.textSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = if (isBn) "বিস্তারিত বিল দেখতে ট্যাপ করুন →" else "Tap to view discounted sales →",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = appColors.navyPrimary
            )
        }
    }
}

@Composable
private fun AmberFlagChip(
    label: String,
    ink: Color,
    bg: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, ink.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ink
            )
        }
    }
}

@Composable
private fun StaffDiscountSalesDrillDownDialog(
    summary: StaffDiscountSummary,
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.ENGLISH) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(20.dp),
            color = appColors.cardSurface,
            border = BorderStroke(1.dp, appColors.cardBorder),
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = summary.staffName,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "${summary.discountedSalesCount} টি বিল · মোট ছাড় ${CompleteOrderCheckoutLogic.formatPaiseRupee(summary.totalDiscountPaise)}"
                            } else {
                                "${summary.discountedSalesCount} discounted sales · Total ${CompleteOrderCheckoutLogic.formatPaiseRupee(summary.totalDiscountPaise)}"
                            },
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                            tint = appColors.textSecondary
                        )
                    }
                }

                HorizontalDivider(color = appColors.cardBorder)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(summary.sales, key = { it.saleId }) { sale ->
                        DiscountedSaleItemRow(sale = sale, timeFmt = timeFmt, isBn = isBn)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscountedSaleItemRow(
    sale: DiscountedSaleDetail,
    timeFmt: SimpleDateFormat,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (sale.isBelowCost) appColors.lightRedTint.copy(alpha = 0.5f) else appColors.elevatedSurface,
        border = BorderStroke(
            1.dp,
            if (sale.isBelowCost) appColors.dangerAccent.copy(alpha = 0.6f) else appColors.cardBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${sale.billNo} · ${timeFmt.format(Date(sale.datetime))}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                Text(
                    text = "-${CompleteOrderCheckoutLogic.formatPaiseRupee(sale.discountPaise)} (${String.format(Locale.US, "%.1f", sale.discountPercent)}%)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (sale.isBelowCost) appColors.dangerAccent else appColors.warningAccent
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isBn) {
                        "পণ্যের মোট: ${CompleteOrderCheckoutLogic.formatPaiseRupee(sale.itemTotalPaise)}"
                    } else {
                        "Item total: ${CompleteOrderCheckoutLogic.formatPaiseRupee(sale.itemTotalPaise)}"
                    },
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )
                if (sale.isBelowCost) {
                    Text(
                        text = if (isBn) "ক্রয়মূল্যের নিচে" else "Below cost",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.dangerAccent
                    )
                }
            }
            if (sale.discountReason.isNotBlank() || !sale.approvedBy.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (sale.discountReason.isNotBlank()) {
                            "${if (isBn) "কারণ:" else "Reason:"} ${sale.discountReason}"
                        } else "",
                        fontSize = 11.5.sp,
                        color = appColors.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    if (!sale.approvedBy.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${if (isBn) "অনুমোদন:" else "Approved by:"} ${sale.approvedBy}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.navyPrimary
                        )
                    }
                }
            }
        }
    }
}
