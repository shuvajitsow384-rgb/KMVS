package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import com.example.ui.screens.StorePreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class WidgetSizeTier {
    SMALL,
    MEDIUM,
    LARGE
}

private data class WidgetRenderData(
    val storeName: String,
    val bgRes: Int,
    val dailyGoal: Int,
    val showProfit: Boolean,
    val showLowStock: Boolean,
    val showGoalBar: Boolean,
    val privacyHidden: Boolean,
    val todaySales: Double,
    val deltaAmount: Double,
    val deltaPct: Int,
    val billCount: Int,
    val cashTotal: Double,
    val upiTotal: Double,
    val creditTotal: Double,
    val customModeSummary: String,
    val profitAmount: Double,
    val profitMarginPct: Int,
    val lowStockCount: Int,
    val updatedLabel: String
)

class AmarDukanWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateSingleWidget(context, appWidgetManager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_PRIVACY) {
            val currentlyHidden = StorePreferences.isWidgetPrivacyHidden(context)
            StorePreferences.setWidgetPrivacyHidden(context, !currentlyHidden)
            updateAllWidgets(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE_PRIVACY = "com.example.widget.ACTION_TOGGLE_PRIVACY"
        const val EXTRA_OPEN_TAB = "open_tab"
        private const val WIDGET_CACHE_PREFS = "amar_dukan_widget_snapshot"

        fun persistSnapshot(
            context: Context,
            todaySales: Double,
            deltaAmount: Double,
            deltaPct: Int,
            billCount: Int,
            cashTotal: Double,
            upiTotal: Double,
            profitAmount: Double,
            profitMarginPct: Int,
            lowStockCount: Int,
            creditTotal: Double = (todaySales - cashTotal - upiTotal).coerceAtLeast(0.0),
            customModeSummary: String = ""
        ) {
            context.getSharedPreferences(WIDGET_CACHE_PREFS, Context.MODE_PRIVATE).edit()
                .putFloat("today_sales", todaySales.toFloat())
                .putFloat("delta_amount", deltaAmount.toFloat())
                .putInt("delta_pct", deltaPct)
                .putInt("bill_count", billCount)
                .putFloat("cash_total", cashTotal.toFloat())
                .putFloat("upi_total", upiTotal.toFloat())
                .putFloat("credit_total", creditTotal.toFloat())
                .putString("custom_mode_summary", customModeSummary)
                .putFloat("profit_amount", profitAmount.toFloat())
                .putInt("profit_margin_pct", profitMarginPct)
                .putInt("low_stock_count", lowStockCount)
                .putLong("updated_ts", System.currentTimeMillis())
                .apply()
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, AmarDukanWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                for (id in ids) {
                    updateSingleWidget(context, manager, id)
                }
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            updateAllWidgets(context)
            val manager = AppWidgetManager.getInstance(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported) {
                val component = ComponentName(context, AmarDukanWidgetProvider::class.java)
                val success = manager.requestPinAppWidget(component, null, null)
                if (!success) {
                    Toast.makeText(
                        context,
                        "Open your launcher widget drawer and add KMVS.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return success
            } else {
                Toast.makeText(
                    context,
                    "Add KMVS widget from your launcher's widget picker.",
                    Toast.LENGTH_SHORT
                ).show()
                return false
            }
        }

        internal fun mediumHeightCutoffDp(fontScale: Float, isTablet: Boolean): Float {
            val safeFontScale = fontScale.coerceAtLeast(1.0f)
            val base = if (isTablet) 205f else 148f
            return base + (safeFontScale - 1.0f) * 32f
        }

        internal fun largeHeightCutoffDp(fontScale: Float, isTablet: Boolean): Float {
            val safeFontScale = fontScale.coerceAtLeast(1.0f)
            val base = if (isTablet) 258f else 210f
            return base + (safeFontScale - 1.0f) * 48f
        }

        internal fun resolveWidgetSizeTier(
            heightDp: Float,
            fontScale: Float = 1.0f,
            isTablet: Boolean = false
        ): WidgetSizeTier {
            val largeCutoff = largeHeightCutoffDp(fontScale = fontScale, isTablet = isTablet)
            val mediumCutoff = mediumHeightCutoffDp(fontScale = fontScale, isTablet = isTablet)
            return when {
                heightDp >= largeCutoff -> WidgetSizeTier.LARGE
                heightDp >= mediumCutoff -> WidgetSizeTier.MEDIUM
                else -> WidgetSizeTier.SMALL
            }
        }

        private fun formatRupeeCompact(amount: Double): String {
            val rounded = amount.roundToInt()
            return if (abs(amount - rounded) < 0.05) {
                "₹$rounded"
            } else {
                "₹" + String.format(Locale.ENGLISH, "%.2f", amount)
            }
        }

        private fun loadRenderData(context: Context): WidgetRenderData {
            val cache = context.getSharedPreferences(WIDGET_CACHE_PREFS, Context.MODE_PRIVATE)

            val storeName = StorePreferences.getStoreName(context)
            val themeId = StorePreferences.getWidgetThemeId(context)
            val dailyGoal = StorePreferences.getWidgetDailyGoal(context).coerceAtLeast(1)
            val showProfit = StorePreferences.isWidgetShowProfitEnabled(context)
            val showLowStock = StorePreferences.isWidgetShowLowStockEnabled(context)
            val showGoalBar = StorePreferences.isWidgetShowGoalBarEnabled(context)
            val privacyHidden = StorePreferences.isWidgetPrivacyHidden(context)

            val bgRes = when (themeId) {
                "MIDNIGHT_DARK" -> R.drawable.widget_bg_midnight_dark
                "SAPPHIRE_BLUE" -> R.drawable.widget_bg_sapphire_blue
                else -> R.drawable.widget_bg_royal_crimson
            }

            val todaySales = cache.getFloat("today_sales", 0f).toDouble()
            val deltaAmount = cache.getFloat("delta_amount", 0f).toDouble()
            val deltaPct = cache.getInt("delta_pct", 0)
            val billCount = cache.getInt("bill_count", 0)
            val cashTotal = cache.getFloat("cash_total", 0f).toDouble()
            val upiTotal = cache.getFloat("upi_total", 0f).toDouble()
            val creditTotal = if (cache.contains("credit_total")) {
                cache.getFloat("credit_total", 0f).toDouble().coerceAtLeast(0.0)
            } else {
                (todaySales - cashTotal - upiTotal).coerceAtLeast(0.0)
            }
            val customModeSummary = cache.getString("custom_mode_summary", "") ?: ""
            val profitAmount = cache.getFloat("profit_amount", 0f).toDouble()
            val profitMarginPct = cache.getInt("profit_margin_pct", 0)
            val lowStockCount = cache.getInt("low_stock_count", 0)
            val updatedTs = cache.getLong("updated_ts", 0L)

            val updatedLabel = if (updatedTs <= 0L || System.currentTimeMillis() - updatedTs < 60_000L) {
                "Updated: Just now"
            } else {
                "Updated: " + SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date(updatedTs))
            }

            return WidgetRenderData(
                storeName = storeName,
                bgRes = bgRes,
                dailyGoal = dailyGoal,
                showProfit = showProfit,
                showLowStock = showLowStock,
                showGoalBar = showGoalBar,
                privacyHidden = privacyHidden,
                todaySales = todaySales,
                deltaAmount = deltaAmount,
                deltaPct = deltaPct,
                billCount = billCount,
                cashTotal = cashTotal,
                upiTotal = upiTotal,
                creditTotal = creditTotal,
                customModeSummary = customModeSummary,
                profitAmount = profitAmount,
                profitMarginPct = profitMarginPct,
                lowStockCount = lowStockCount,
                updatedLabel = updatedLabel
            )
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val data = loadRenderData(context)
            val config = context.resources.configuration
            val fontScale = config.fontScale.coerceAtLeast(1.0f)
            val isTablet = config.smallestScreenWidthDp >= 600
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                }

                if (!sizes.isNullOrEmpty()) {
                    val viewMapping = sizes.associateWith { size ->
                        val tier = resolveWidgetSizeTier(
                            heightDp = size.height,
                            fontScale = fontScale,
                            isTablet = isTablet
                        )
                        buildRemoteViewsForTier(context, tier, data)
                    }
                    appWidgetManager.updateAppWidget(appWidgetId, RemoteViews(viewMapping))
                    return
                }

                val mediumH = mediumHeightCutoffDp(fontScale = fontScale, isTablet = isTablet)
                val largeH = largeHeightCutoffDp(fontScale = fontScale, isTablet = isTablet)
                val viewMapping = mapOf(
                    SizeF(160f, 100f) to buildRemoteViewsForTier(context, WidgetSizeTier.SMALL, data),
                    SizeF(160f, mediumH) to buildRemoteViewsForTier(context, WidgetSizeTier.MEDIUM, data),
                    SizeF(160f, largeH) to buildRemoteViewsForTier(context, WidgetSizeTier.LARGE, data)
                )
                appWidgetManager.updateAppWidget(appWidgetId, RemoteViews(viewMapping))
                return
            }

            val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            val effectiveHeightDp = when {
                isLandscape && minH > 0 -> minH.toFloat()
                !isLandscape && maxH > 0 -> maxH.toFloat()
                maxH > 0 -> maxH.toFloat()
                minH > 0 -> minH.toFloat()
                else -> largeHeightCutoffDp(fontScale = fontScale, isTablet = isTablet)
            }
            val tier = resolveWidgetSizeTier(
                heightDp = effectiveHeightDp,
                fontScale = fontScale,
                isTablet = isTablet
            )
            appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViewsForTier(context, tier, data))
        }

        private fun buildRemoteViewsForTier(
            context: Context,
            tier: WidgetSizeTier,
            data: WidgetRenderData
        ): RemoteViews {
            val layoutRes = when (tier) {
                WidgetSizeTier.SMALL -> R.layout.widget_amar_dukan_small
                WidgetSizeTier.MEDIUM -> R.layout.widget_amar_dukan_medium
                WidgetSizeTier.LARGE -> R.layout.widget_amar_dukan
            }
            val views = RemoteViews(context.packageName, layoutRes)

            // Common header + Today's Sales + Bills
            views.setInt(R.id.widget_root, "setBackgroundResource", data.bgRes)
            views.setTextViewText(R.id.widget_store_name, data.storeName)
            views.setTextViewText(R.id.widget_updated_at, data.updatedLabel)

            views.setTextViewText(
                R.id.widget_today_sales,
                if (data.privacyHidden) "₹••••" else formatRupeeCompact(data.todaySales)
            )
            val deltaPrefix = if (data.deltaAmount >= 0) "▲ +" else "▼ -"
            val signedPct = if (data.deltaPct >= 0) "+${data.deltaPct}%" else "${data.deltaPct}%"
            views.setInt(
                R.id.widget_delta_pill,
                "setBackgroundResource",
                if (data.deltaAmount >= 0) R.drawable.widget_pill_green else R.drawable.widget_pill_red
            )
            views.setTextViewText(
                R.id.widget_delta_pill,
                if (data.privacyHidden) "••%" else "$deltaPrefix${formatRupeeCompact(abs(data.deltaAmount))} ($signedPct)"
            )

            views.setTextViewText(R.id.widget_bills_pill, "${data.billCount} Bills")

            // Privacy eye toggle on every tier
            val toggleIntent = Intent(context, AmarDukanWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_PRIVACY
            }
            val togglePending = PendingIntent.getBroadcast(
                context,
                100,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_privacy_toggle, togglePending)

            // Medium & Large: payment split + credit chip + optional custom modes chip + profit/low stock + goal bar
            if (tier == WidgetSizeTier.MEDIUM || tier == WidgetSizeTier.LARGE) {
                val upiLabel = if (data.customModeSummary.isNotBlank()) "Bank/UPI" else "UPI"
                views.setTextViewText(
                    R.id.widget_payment_split_pill,
                    if (data.privacyHidden) {
                        "Cash ₹•• | $upiLabel ₹••"
                    } else {
                        "Cash ₹${data.cashTotal.roundToInt()} | $upiLabel ₹${data.upiTotal.roundToInt()}"
                    }
                )
                views.setTextViewText(
                    R.id.widget_credit_pill,
                    if (data.privacyHidden) "Credit ₹••" else "Credit ₹${data.creditTotal.roundToInt()}"
                )
                val hasCustom = data.customModeSummary.isNotBlank()
                views.setViewVisibility(
                    R.id.widget_custom_modes_pill,
                    if (hasCustom) View.VISIBLE else View.GONE
                )
                if (hasCustom) {
                    views.setTextViewText(
                        R.id.widget_custom_modes_pill,
                        if (data.privacyHidden) "Custom: •••" else data.customModeSummary
                    )
                }

                views.setViewVisibility(
                    R.id.widget_secondary_pills_row,
                    if (data.showProfit || data.showLowStock) View.VISIBLE else View.GONE
                )
                views.setViewVisibility(R.id.widget_profit_pill, if (data.showProfit) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_low_stock_pill, if (data.showLowStock) View.VISIBLE else View.GONE)

                views.setTextViewText(
                    R.id.widget_profit_pill,
                    if (data.privacyHidden) {
                        "Profit: ₹•• (${data.profitMarginPct}%)"
                    } else {
                        "Profit: ₹${data.profitAmount.roundToInt()} (${data.profitMarginPct}%)"
                    }
                )
                views.setTextViewText(R.id.widget_low_stock_pill, "⚠ ${data.lowStockCount} Low Stock")

                val goalVis = if (data.showGoalBar) View.VISIBLE else View.GONE
                views.setViewVisibility(R.id.widget_spacer_before_goal, goalVis)
                views.setViewVisibility(R.id.widget_goal_container, goalVis)
                val goalPct = ((data.todaySales / data.dailyGoal.toDouble()) * 100.0).roundToInt().coerceAtLeast(0)
                views.setTextViewText(
                    R.id.widget_goal_text,
                    if (data.privacyHidden) {
                        "Goal: ₹•• / ₹${data.dailyGoal} ($goalPct%)"
                    } else {
                        "Goal: ₹${data.todaySales.roundToInt()} / ₹${data.dailyGoal} ($goalPct%)"
                    }
                )
                views.setProgressBar(R.id.widget_goal_progress, 100, goalPct.coerceIn(0, 100), false)
            }

            // Large only: bottom quick navigation PendingIntents
            if (tier == WidgetSizeTier.LARGE) {
                views.setOnClickPendingIntent(R.id.widget_btn_pos, navPendingIntent(context, 101, "POS_BILL"))
                views.setOnClickPendingIntent(R.id.widget_btn_khata, navPendingIntent(context, 102, "KHATA"))
                views.setOnClickPendingIntent(R.id.widget_btn_stock, navPendingIntent(context, 103, "STOCK"))
                views.setOnClickPendingIntent(R.id.widget_btn_pnl, navPendingIntent(context, 104, "PNL"))
            }

            return views
        }

        private fun navPendingIntent(context: Context, requestCode: Int, tabName: String): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, tabName)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
