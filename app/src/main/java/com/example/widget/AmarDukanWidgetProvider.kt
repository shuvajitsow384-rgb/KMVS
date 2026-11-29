package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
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
            lowStockCount: Int
        ) {
            context.getSharedPreferences(WIDGET_CACHE_PREFS, Context.MODE_PRIVATE).edit()
                .putFloat("today_sales", todaySales.toFloat())
                .putFloat("delta_amount", deltaAmount.toFloat())
                .putInt("delta_pct", deltaPct)
                .putInt("bill_count", billCount)
                .putFloat("cash_total", cashTotal.toFloat())
                .putFloat("upi_total", upiTotal.toFloat())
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

        private fun formatRupeeCompact(amount: Double): String {
            val rounded = amount.roundToInt()
            return if (abs(amount - rounded) < 0.05) {
                "₹$rounded"
            } else {
                "₹" + String.format(Locale.ENGLISH, "%.2f", amount)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_amar_dukan)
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
            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
            views.setTextViewText(R.id.widget_store_name, storeName)

            val todaySales = cache.getFloat("today_sales", 0f).toDouble()
            val deltaAmount = cache.getFloat("delta_amount", 0f).toDouble()
            val deltaPct = cache.getInt("delta_pct", 0)
            val billCount = cache.getInt("bill_count", 0)
            val cashTotal = cache.getFloat("cash_total", 0f).toDouble()
            val upiTotal = cache.getFloat("upi_total", 0f).toDouble()
            val profitAmount = cache.getFloat("profit_amount", 0f).toDouble()
            val profitMarginPct = cache.getInt("profit_margin_pct", 0)
            val lowStockCount = cache.getInt("low_stock_count", 0)
            val updatedTs = cache.getLong("updated_ts", 0L)

            val updatedLabel = if (updatedTs <= 0L || System.currentTimeMillis() - updatedTs < 60_000L) {
                "Updated: Just now"
            } else {
                "Updated: " + SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date(updatedTs))
            }
            views.setTextViewText(R.id.widget_updated_at, updatedLabel)

            views.setTextViewText(
                R.id.widget_today_sales,
                if (privacyHidden) "₹••••" else formatRupeeCompact(todaySales)
            )
            val deltaPrefix = if (deltaAmount >= 0) "▲ +" else "▼ -"
            val signedPct = if (deltaPct >= 0) "+$deltaPct%" else "$deltaPct%"
            views.setInt(
                R.id.widget_delta_pill,
                "setBackgroundResource",
                if (deltaAmount >= 0) R.drawable.widget_pill_green else R.drawable.widget_pill_red
            )
            views.setTextViewText(
                R.id.widget_delta_pill,
                if (privacyHidden) "••%" else "$deltaPrefix${formatRupeeCompact(abs(deltaAmount))} ($signedPct)"
            )

            views.setTextViewText(R.id.widget_bills_pill, "$billCount Bills")
            views.setTextViewText(
                R.id.widget_payment_split_pill,
                if (privacyHidden) "Cash ₹•• | UPI ₹••" else "Cash ₹${cashTotal.roundToInt()} | UPI ₹${upiTotal.roundToInt()}"
            )

            views.setViewVisibility(
                R.id.widget_secondary_pills_row,
                if (showProfit || showLowStock) View.VISIBLE else View.GONE
            )
            views.setViewVisibility(R.id.widget_profit_pill, if (showProfit) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_low_stock_pill, if (showLowStock) View.VISIBLE else View.GONE)

            views.setTextViewText(
                R.id.widget_profit_pill,
                if (privacyHidden) "Profit: ₹•• ($profitMarginPct%)" else "Profit: ₹${profitAmount.roundToInt()} ($profitMarginPct%)"
            )
            views.setTextViewText(R.id.widget_low_stock_pill, "⚠ $lowStockCount Low Stock")

            views.setViewVisibility(R.id.widget_goal_container, if (showGoalBar) View.VISIBLE else View.GONE)
            val goalPct = ((todaySales / dailyGoal.toDouble()) * 100.0).roundToInt().coerceAtLeast(0)
            views.setTextViewText(
                R.id.widget_goal_text,
                if (privacyHidden) "Goal: ₹•• / ₹$dailyGoal ($goalPct%)" else "Goal: ₹${todaySales.roundToInt()} / ₹$dailyGoal ($goalPct%)"
            )
            views.setProgressBar(R.id.widget_goal_progress, 100, goalPct.coerceIn(0, 100), false)

            // Privacy toggle broadcast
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

            // Quick navigation PendingIntents
            views.setOnClickPendingIntent(R.id.widget_btn_pos, navPendingIntent(context, 101, "POS_BILL"))
            views.setOnClickPendingIntent(R.id.widget_btn_khata, navPendingIntent(context, 102, "KHATA"))
            views.setOnClickPendingIntent(R.id.widget_btn_stock, navPendingIntent(context, 103, "STOCK"))
            views.setOnClickPendingIntent(R.id.widget_btn_pnl, navPendingIntent(context, 104, "PNL"))

            appWidgetManager.updateAppWidget(appWidgetId, views)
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
