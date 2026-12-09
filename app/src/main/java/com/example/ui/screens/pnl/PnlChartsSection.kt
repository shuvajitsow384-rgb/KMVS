package com.example.ui.screens.pnl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveMaxControlWidth
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.ChartStyleMode
import com.example.util.MonthlyTrendResult
import com.example.util.MonthlyTrendSpan
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.SalesTrendSpan
import com.example.util.SalesTrendSummary
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonthlyProfitTrendCard(
    trend: MonthlyTrendResult,
    selectedSpan: MonthlyTrendSpan,
    chartMode: ChartStyleMode,
    isBn: Boolean,
    onSelectSpan: (MonthlyTrendSpan) -> Unit,
    onSelectChartMode: (ChartStyleMode) -> Unit
) {
    var selectedMonthIndex by remember(trend.points.size) {
        mutableIntStateOf((trend.points.size - 1).coerceAtLeast(0))
    }
    val safeIndex = selectedMonthIndex.coerceIn(0, (trend.points.size - 1).coerceAtLeast(0))
    val activeMonth = trend.points.getOrNull(safeIndex)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_monthly_trend_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.appColors.lightGreenTint,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = null,
                                tint = PnlGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isBn) "মাসিক লাভ ও প্রবণতা" else "Monthly Profit & Trend",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = PnlDarkInk
                        )
                        Text(
                            text = if (isBn) "বিক্রি ও খরচের ডাটার ভিত্তিতে" else "Based on ledger & expense data",
                            fontSize = 11.sp,
                            color = PnlSlate
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChartIconButton(
                        selected = chartMode == ChartStyleMode.LINE,
                        icon = Icons.Default.ShowChart,
                        contentDescription = "Line chart",
                        onClick = { onSelectChartMode(ChartStyleMode.LINE) }
                    )
                    ChartIconButton(
                        selected = chartMode == ChartStyleMode.BAR,
                        icon = Icons.Default.BarChart,
                        contentDescription = "Bar chart",
                        onClick = { onSelectChartMode(ChartStyleMode.BAR) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MonthlyTrendSpan.entries.forEach { span ->
                        val active = selectedSpan == span
                        val isTablet = isTabletWidth()
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.appColors.primaryButtonBg else PnlSubtleSurface,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.appColors.primaryButtonBg else PnlBorder),
                            modifier = Modifier
                                .then(if (isTablet) Modifier.defaultMinSize(minHeight = 48.dp) else Modifier)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectSpan(span) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (isBn) span.bnLabel else span.enLabel,
                                    fontSize = adaptiveBodySize(11.sp, 14.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color.White else PnlSlate,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text("Period Net Profit", fontSize = 10.sp, color = PnlSlate)
                    Text(
                        text = PnlCalculations.formatCompactInr(trend.periodNetProfit),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (trend.periodNetProfit >= 0) PnlGreen else PnlBrightRed
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SeriesLegendPill("Net Profit", PnlGreen)
                SeriesLegendPill("Revenue", MaterialTheme.appColors.infoAccent)
                SeriesLegendPill("Expenses", PnlBrightRed)
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Multi-series Interactive Canvas
            MonthlyTrendCanvas(
                points = trend.points,
                selectedIndex = safeIndex,
                chartMode = chartMode,
                onSelectIndex = { selectedMonthIndex = it }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Highlighted Selected Month Details Box
            if (activeMonth != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PnlSubtleSurface,
                    border = BorderStroke(1.dp, PnlBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = null,
                                    tint = PnlDarkInk,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = activeMonth.fullLabel,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = PnlDarkInk
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (activeMonth.marginPct >= 0) MaterialTheme.appColors.lightGreenTint else MaterialTheme.appColors.lightRedTint
                                ) {
                                    Text(
                                        text = "${if (activeMonth.marginPct >= 0) "+" else ""}${String.format(Locale.US, "%.1f", activeMonth.marginPct)}% Margin",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activeMonth.marginPct >= 0) PnlGreen else PnlBrightRed,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Net: ${PnlCalculations.formatCompactInr(activeMonth.netProfit)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeMonth.netProfit >= 0) PnlGreen else PnlBrightRed
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MonthMetricCell("Revenue", PnlCalculations.formatCompactInr(activeMonth.revenue), MaterialTheme.appColors.infoAccent, Modifier.weight(1f))
                            MonthMetricCell("Cost (COGS)", PnlCalculations.formatCompactInr(activeMonth.cogs), MaterialTheme.appColors.warningAccent, Modifier.weight(1f))
                            MonthMetricCell("Expenses", PnlCalculations.formatCompactInr(activeMonth.expenses), PnlBrightRed, Modifier.weight(1f))
                            MonthMetricCell("Orders", "${activeMonth.ordersCount}", MaterialTheme.appColors.infoAccent, Modifier.weight(0.8f))
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Stock Loss: ${PnlCalculations.formatCompactInr(activeMonth.stockLoss)}", fontSize = 10.sp, color = PnlBrightRed, fontWeight = FontWeight.SemiBold)
                            Text("Personal Use: ${PnlCalculations.formatCompactInr(activeMonth.personalUseExpense)}", fontSize = 10.sp, color = PnlSlate)
                            Text("Personal Use Withdrawal: ${PnlCalculations.formatCompactInr(activeMonth.personalUseWithdrawal)}", fontSize = 10.sp, color = PnlSlate)
                            Text("Transport: ${PnlCalculations.formatCompactInr(activeMonth.transportExpense)}", fontSize = 10.sp, color = PnlSlate)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = PnlSlate, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Avg Monthly Profit: ${PnlCalculations.formatCompactInr(trend.avgMonthlyProfit)}",
                        fontSize = 11.sp,
                        color = PnlSlate
                    )
                }
                Text(
                    text = "Peak: ${trend.peakShortLabel} (${PnlCalculations.formatCompactInr(trend.peakNetProfit)})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = PnlGreen
                )
            }
        }
    }
}

@Composable
private fun MonthlyTrendCanvas(
    points: List<com.example.util.MonthlyPnlPoint>,
    selectedIndex: Int,
    chartMode: ChartStyleMode,
    onSelectIndex: (Int) -> Unit
) {
    if (points.isEmpty()) return

    val maxVal = max(
        100.0,
        points.maxOf { maxOf(it.revenue, it.expenses, it.netProfit) } * 1.15
    )
    val minVal = min(0.0, points.minOf { it.netProfit } * 1.15)
    val span = (maxVal - minVal).coerceAtLeast(1.0)

    val gridColor = MaterialTheme.appColors.cardBorder
    val zeroLineColor = MaterialTheme.appColors.textMuted
    val highlightBandColor = MaterialTheme.appColors.navyPrimary.copy(alpha = 0.12f)
    val revColor = MaterialTheme.appColors.infoAccent
    val expColor = MaterialTheme.appColors.dangerAccent
    val profitColor = MaterialTheme.appColors.successGreen
    val dotCenterBg = MaterialTheme.appColors.cardSurface

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .pointerInput(points.size) {
                    detectTapGestures { offset ->
                        if (points.isNotEmpty() && size.width > 0) {
                            val step = size.width.toFloat() / points.size.toFloat()
                            val idx = (offset.x / step).toInt().coerceIn(0, points.lastIndex)
                            onSelectIndex(idx)
                        }
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val padTop = 10f
            val padBottom = 10f
            val usableH = (h - padTop - padBottom).coerceAtLeast(1f)

            fun yFor(value: Double): Float {
                val ratio = ((value - minVal) / span).toFloat().coerceIn(0f, 1f)
                return padTop + usableH * (1f - ratio)
            }

            // Grid lines + zero line
            val gridSteps = 3
            for (g in 0..gridSteps) {
                val gy = padTop + usableH * (g.toFloat() / gridSteps.toFloat())
                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }
            val zeroY = yFor(0.0)
            drawLine(zeroLineColor, Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 2f)

            val slotW = w / points.size.toFloat()

            // Selected column band
            if (selectedIndex in points.indices) {
                drawRoundRect(
                    color = highlightBandColor,
                    topLeft = Offset(selectedIndex * slotW + 2f, 0f),
                    size = Size(slotW - 4f, h),
                    cornerRadius = CornerRadius(8f, 8f)
                )
            }

            if (chartMode == ChartStyleMode.BAR) {
                points.forEachIndexed { idx, p ->
                    val cx = idx * slotW + slotW / 2f
                    val barW = (slotW * 0.22f).coerceIn(4f, 16f)

                    // Revenue bar (blue)
                    val revTop = yFor(p.revenue)
                    drawRect(
                        color = revColor,
                        topLeft = Offset(cx - barW * 1.55f, min(revTop, zeroY)),
                        size = Size(barW, kotlin.math.abs(zeroY - revTop).coerceAtLeast(2f))
                    )
                    // Expense bar (red)
                    val expTop = yFor(p.expenses)
                    drawRect(
                        color = expColor,
                        topLeft = Offset(cx - barW * 0.5f, min(expTop, zeroY)),
                        size = Size(barW, kotlin.math.abs(zeroY - expTop).coerceAtLeast(2f))
                    )
                    // Net Profit bar (green)
                    val netTop = yFor(p.netProfit)
                    drawRect(
                        color = profitColor,
                        topLeft = Offset(cx + barW * 0.55f, min(netTop, zeroY)),
                        size = Size(barW, kotlin.math.abs(zeroY - netTop).coerceAtLeast(2f))
                    )
                }
            } else {
                fun drawSmoothSeries(color: Color, values: List<Double>) {
                    val coords = values.mapIndexed { idx, v ->
                        Offset(idx * slotW + slotW / 2f, yFor(v))
                    }
                    if (coords.size >= 2) {
                        val path = Path().apply {
                            moveTo(coords[0].x, coords[0].y)
                            for (i in 0 until coords.lastIndex) {
                                val p0 = coords[i]
                                val p1 = coords[i + 1]
                                val midX = (p0.x + p1.x) / 2f
                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }
                        }
                        drawPath(path, color = color, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
                    }
                    coords.forEachIndexed { idx, pt ->
                        if (idx == selectedIndex) {
                            drawCircle(dotCenterBg, radius = 7f, center = pt)
                            drawCircle(color, radius = 5f, center = pt)
                        }
                    }
                }

                drawSmoothSeries(revColor, points.map { it.revenue })
                drawSmoothSeries(expColor, points.map { it.expenses })
                drawSmoothSeries(profitColor, points.map { it.netProfit })
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            points.forEachIndexed { idx, p ->
                val isSel = idx == safeIndex(idx, selectedIndex)
                Text(
                    text = p.shortLabel,
                    fontSize = 10.sp,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSel) PnlDarkInk else PnlSlate,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onSelectIndex(idx) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

private fun safeIndex(i: Int, sel: Int): Int = if (i == sel) sel else -1

@Composable
private fun MonthMetricCell(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = PnlCardSurface,
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = label, fontSize = 9.5.sp, color = PnlSlate, maxLines = 1)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = value, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = valueColor, maxLines = 1)
        }
    }
}

@Composable
private fun SeriesLegendPill(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = PnlSubtleSurface,
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(8.dp).background(color, CircleShape))
            Spacer(modifier = Modifier.width(5.dp))
            Text(text = label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = PnlDarkInk)
        }
    }
}

@Composable
private fun ChartIconButton(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val isTablet = isTabletWidth()
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.appColors.bottomBarSelectedPill else PnlSubtleSurface,
        modifier = Modifier
            .size(if (isTablet) 48.dp else 34.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = if (selected) PnlDarkInk else PnlSlate, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun WeeklySalesTrendCard(
    summary: SalesTrendSummary,
    span: SalesTrendSpan,
    chartMode: ChartStyleMode,
    isBn: Boolean,
    onSelectSpan: (SalesTrendSpan) -> Unit,
    onSelectChartMode: (ChartStyleMode) -> Unit
) {
    val revStrokeColor = MaterialTheme.appColors.infoAccent
    val profitStrokeColor = MaterialTheme.appColors.successGreen
    val dashedGridColor = MaterialTheme.appColors.cardBorder
    val dotBgColor = MaterialTheme.appColors.cardSurface

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_weekly_sales_trend_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PnlSubtleSurface,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.ShowChart, contentDescription = null, tint = PnlDarkInk, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isBn) "সাপ্তাহিক বিক্রয় প্রবণতা" else "Weekly Sales Trend",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = PnlDarkInk
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.appColors.lightGoldTint) {
                                Text(
                                    text = "ADMIN",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.warningAccent,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isBn) "ইন্টারেক্টিভ লাইন ও আয় বিশ্লেষণ" else "Interactive line & revenue analytics",
                            fontSize = 11.sp,
                            color = PnlSlate
                        )
                    }
                }

                // 7D / 4W segmented pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PnlSubtleSurface,
                    border = BorderStroke(1.dp, PnlBorder)
                ) {
                    Row(modifier = Modifier.padding(2.dp)) {
                        SalesTrendSpan.entries.forEach { s ->
                            val active = span == s
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) MaterialTheme.appColors.primaryButtonBg else Color.Transparent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectSpan(s) }
                            ) {
                                Text(
                                    text = s.enLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color.White else PnlSlate,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3 KPI Summary Boxes
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.appColors.lightGreenTint,
                    border = BorderStroke(1.dp, MaterialTheme.appColors.successGreen.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Total Revenue", fontSize = 10.sp, color = PnlGreen)
                        Text(PnlCalculations.formatCompactInr(summary.totalRevenue), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = PnlGreen)
                        Text(
                            text = "${if (summary.growthPct >= 0) "↗ +" else "↘ "}${String.format(Locale.US, "%.1f", summary.growthPct)}% vs prev",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (summary.growthPct >= 0) PnlGreen else PnlBrightRed
                        )
                    }
                }

                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = PnlSubtleSurface,
                    border = BorderStroke(1.dp, PnlBorder)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Average", fontSize = 10.sp, color = PnlSlate)
                        Text(PnlCalculations.formatCompactInr(summary.averageRevenue), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = PnlDarkInk)
                        Text("${summary.totalOrders} Orders", fontSize = 10.sp, color = PnlSlate)
                    }
                }

                Surface(
                    modifier = Modifier.weight(0.95f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.appColors.lightGoldTint,
                    border = BorderStroke(1.dp, MaterialTheme.appColors.accentGold.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Peak Day", fontSize = 10.sp, color = MaterialTheme.appColors.warningAccent)
                        Text(summary.peakLabel, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.appColors.warningAccent)
                        Text(PnlCalculations.formatCompactInr(summary.peakRevenue), fontSize = 10.sp, color = MaterialTheme.appColors.warningAccent)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(8.dp).background(revStrokeColor, CircleShape))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Revenue (₹)", fontSize = 10.5.sp, color = PnlDarkInk, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(8.dp).background(profitStrokeColor, CircleShape))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Profit (₹)", fontSize = 10.5.sp, color = PnlGreen, fontWeight = FontWeight.SemiBold)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PnlSubtleSurface,
                    border = BorderStroke(1.dp, PnlBorder)
                ) {
                    Row(modifier = Modifier.padding(2.dp)) {
                        listOf(ChartStyleMode.LINE to "Line", ChartStyleMode.BAR to "Bar").forEach { (mode, label) ->
                            val active = chartMode == mode
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) MaterialTheme.appColors.primaryButtonBg else Color.Transparent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectChartMode(mode) }
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color.White else PnlSlate,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Weekly Dual-series Canvas
            val pts = summary.points
            if (pts.isNotEmpty()) {
                val maxVal = max(100.0, pts.maxOf { maxOf(it.revenue, it.profit) } * 1.15)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val padTop = 10f
                    val padBottom = 10f
                    val usableH = (h - padTop - padBottom).coerceAtLeast(1f)
                    val slotW = w / pts.size.toFloat()

                    fun yFor(v: Double): Float {
                        val ratio = (v / maxVal).toFloat().coerceIn(0f, 1f)
                        return padTop + usableH * (1f - ratio)
                    }

                    // Horizontal subtle dashed guides
                    for (i in 0..2) {
                        val gy = padTop + usableH * (i / 2f)
                        drawLine(
                            color = dashedGridColor,
                            start = Offset(0f, gy),
                            end = Offset(w, gy),
                            strokeWidth = 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                        )
                    }

                    if (chartMode == ChartStyleMode.BAR) {
                        pts.forEachIndexed { idx, pt ->
                            val cx = idx * slotW + slotW / 2f
                            val bw = (slotW * 0.28f).coerceIn(6f, 20f)
                            val revTop = yFor(pt.revenue)
                            val profTop = yFor(pt.profit)
                            drawRoundRect(
                                color = revStrokeColor,
                                topLeft = Offset(cx - bw - 2f, revTop),
                                size = Size(bw, (padTop + usableH - revTop).coerceAtLeast(2f)),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                            drawRoundRect(
                                color = profitStrokeColor,
                                topLeft = Offset(cx + 2f, profTop),
                                size = Size(bw, (padTop + usableH - profTop).coerceAtLeast(2f)),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    } else {
                        val revCoords = pts.mapIndexed { idx, p -> Offset(idx * slotW + slotW / 2f, yFor(p.revenue)) }
                        val profCoords = pts.mapIndexed { idx, p -> Offset(idx * slotW + slotW / 2f, yFor(p.profit)) }

                        if (revCoords.size >= 2) {
                            val fillPath = Path().apply {
                                moveTo(revCoords.first().x, padTop + usableH)
                                lineTo(revCoords.first().x, revCoords.first().y)
                                for (i in 0 until revCoords.lastIndex) {
                                    val p0 = revCoords[i]
                                    val p1 = revCoords[i + 1]
                                    val mx = (p0.x + p1.x) / 2f
                                    cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
                                }
                                lineTo(revCoords.last().x, padTop + usableH)
                                close()
                            }
                            drawPath(
                                fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(revStrokeColor.copy(alpha = 0.20f), Color.Transparent),
                                    startY = padTop,
                                    endY = padTop + usableH
                                )
                            )

                            val strokePath = Path().apply {
                                moveTo(revCoords.first().x, revCoords.first().y)
                                for (i in 0 until revCoords.lastIndex) {
                                    val p0 = revCoords[i]
                                    val p1 = revCoords[i + 1]
                                    val mx = (p0.x + p1.x) / 2f
                                    cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
                                }
                            }
                            drawPath(strokePath, color = revStrokeColor, style = Stroke(width = 5.5f, cap = StrokeCap.Round))

                            val profPath = Path().apply {
                                moveTo(profCoords.first().x, profCoords.first().y)
                                for (i in 0 until profCoords.lastIndex) {
                                    val p0 = profCoords[i]
                                    val p1 = profCoords[i + 1]
                                    val mx = (p0.x + p1.x) / 2f
                                    cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
                                }
                            }
                            drawPath(
                                profPath,
                                color = profitStrokeColor,
                                style = Stroke(
                                    width = 4f,
                                    cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                                )
                            )
                        }

                        revCoords.forEach { pt ->
                            drawCircle(dotBgColor, radius = 6.5f, center = pt)
                            drawCircle(revStrokeColor, radius = 4.5f, center = pt)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    pts.forEachIndexed { idx, p ->
                        Text(
                            text = p.label,
                            fontSize = 10.sp,
                            fontWeight = if (idx == pts.lastIndex) FontWeight.Bold else FontWeight.Normal,
                            color = if (idx == pts.lastIndex) PnlDarkInk else PnlSlate
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PnlLowStockBanner(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onOpenReorderHub: () -> Unit
) {
    // Strictly shown ONLY when there are low/out-of-stock items
    if (snapshot.lowStockTotalCount <= 0) return

    val previewText = buildString {
        val shown = snapshot.lowStockPreviewNames.take(2)
        append(shown.joinToString(", "))
        val remaining = snapshot.lowStockTotalCount - shown.size
        if (remaining > 0) append(" +$remaining more")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_low_stock_alert_banner"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.lightRedTint),
        border = BorderStroke(1.dp, MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PnlCardSurface,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = PnlBrightRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val restockHeadline = if (isBn) {
                            "${snapshot.lowStockTotalCount} টি পণ্য স্টক কম"
                        } else if (snapshot.lowStockTotalCount == 1) {
                            "1 Item Needs Restocking"
                        } else {
                            "${snapshot.lowStockTotalCount} Items Need Restocking"
                        }
                        Text(
                            text = restockHeadline,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            color = PnlBrightRed,
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (snapshot.outOfStockCount > 0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = PnlFilledRed
                            ) {
                                Text(
                                    text = if (isBn) "${snapshot.outOfStockCount} শেষ" else "${snapshot.outOfStockCount} OUT",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isBn) {
                            "আনুমানিক রিস্টক খরচ: ${PnlCalculations.formatInr(snapshot.estReorderCost)}"
                        } else {
                            "Est. Reorder Cost: ${PnlCalculations.formatInr(snapshot.estReorderCost)}"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PnlBrightRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (previewText.isNotBlank()) {
                        Text(
                            text = previewText,
                            fontSize = 10.5.sp,
                            color = PnlSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onOpenReorderHub,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PnlFilledRed, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 1.dp, minHeight = 44.dp)
                    .testTag("pnl_reorder_hub_button")
            ) {
                Text(
                    text = if (isBn) "রি-অর্ডার হাব" else "Reorder Hub",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
fun ShareFullBusinessReportButton(isBn: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .adaptiveMaxControlWidth()
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .testTag("share_pnl_button"),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PnlFilledMaroon, contentColor = Color.White)
    ) {
        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (isBn) "সম্পূর্ণ ব্যবসার রিপোর্ট শেয়ার করুন" else "Share Full Business Report",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
