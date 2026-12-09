package com.example.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.auth.AuthManager
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.store.AppNotificationCategory
import com.example.data.store.NotificationPreferencesStore
import com.example.util.ExpiryUtils
import com.example.util.OnlineOrderAlertNotifier
import java.util.Locale
import kotlin.math.abs

enum class NotificationDestination {
    ORDERS,
    PAYMENT_CLAIMS,
    LOW_STOCK,
    KHATA_ALERTS
}

object AppNotificationHelper {
    const val EXTRA_NOTIFICATION_DESTINATION = "notification_destination"

    private const val ORDER_NOTIFICATION_ID_BASE = 10_000
    private const val CLAIM_NOTIFICATION_ID_BASE = 110_000
    private const val ID_MODULO = 89_000
    private const val LOW_STOCK_SUMMARY_ID = 200_001
    private const val TEST_NOTIFICATION_ID = 200_002

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channels = listOf(
            NotificationChannel(
                AppNotificationCategory.ONLINE_ORDERS.channelId,
                "New Online Orders / নতুন অনলাইন অর্ডার",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a customer places a new online order / গ্রাহক নতুন অনলাইন অর্ডার করলে সতর্কতা"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 220L, 120L, 260L)
                setSound(soundUri, audioAttributes)
            },
            NotificationChannel(
                AppNotificationCategory.PAYMENT_CLAIMS.channelId,
                "Payment Claims / পেমেন্ট দাবি",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a customer sends an I've Paid Khata claim / গ্রাহক পেমেন্ট দাবি পাঠালে সতর্কতা"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 200L, 100L, 200L)
                setSound(soundUri, audioAttributes)
            },
            NotificationChannel(
                AppNotificationCategory.LOW_STOCK.channelId,
                "Low Stock / কম স্টক",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily summary of low stock and out of stock items / কম স্টক পণ্যের দৈনিক সারাংশ"
            },
            NotificationChannel(
                AppNotificationCategory.KHATA_ALERTS.channelId,
                "Khata Dues & Alerts / বাকি সতর্কতা",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Overdue customer dues and Khata alert notifications / বকেয়া বাকি ও সতর্কতা"
            },
            NotificationChannel(
                AppNotificationCategory.SYNC_BACKUP.channelId,
                "Sync & Backup / সিঙ্ক",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Silent cloud sync and backup status updates / নীরব ক্লাউড সিঙ্ক ও ব্যাকআপ"
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
            }
        )

        manager.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val managerEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!managerEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isXiaomiOrMiuiDevice(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty()
    ): Boolean {
        val combined = "$manufacturer $brand".lowercase(Locale.US)
        return combined.contains("xiaomi") ||
            combined.contains("redmi") ||
            combined.contains("poco")
    }

    fun buildAppNotificationSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            buildAppInfoSettingsIntent(context)
        }
    }

    fun buildAppInfoSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }

    fun stableOrderNotificationId(orderId: String): Int {
        val hash = abs(orderId.trim().hashCode().let { if (it == Int.MIN_VALUE) 0 else it })
        return ORDER_NOTIFICATION_ID_BASE + (hash % ID_MODULO)
    }

    fun stableClaimNotificationId(claimId: String): Int {
        val hash = abs(claimId.trim().hashCode().let { if (it == Int.MIN_VALUE) 0 else it })
        return CLAIM_NOTIFICATION_ID_BASE + (hash % ID_MODULO)
    }

    suspend fun notifyNewOnlineOrderIfAllowed(context: Context, order: OnlineOrder): Boolean {
        if (!isOwnerOrAdminAndEnabled(context, AppNotificationCategory.ONLINE_ORDERS)) return false
        val appCtx = context.applicationContext
        createNotificationChannels(appCtx)

        val orderNum = order.orderNumber.trim().ifBlank { order.id.trim() }.removePrefix("#")
        val amountText = OnlineOrderAlertNotifier.formatAmount(order.totalAmount)
        val customerLabel = order.customerName.trim().ifBlank { "Online Customer" }
        val title = "New Online Order #$orderNum / নতুন অর্ডার"
        val body = "$customerLabel • ₹$amountText (${order.items.size} items)"

        val pendingIntent = buildDeepLinkPendingIntent(
            context = appCtx,
            requestCode = stableOrderNotificationId(order.id),
            destination = NotificationDestination.ORDERS
        )

        val builder = NotificationCompat.Builder(appCtx, AppNotificationCategory.ONLINE_ORDERS.channelId)
            .setSmallIcon(R.drawable.ic_stat_store)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        return postSafely(appCtx, "order:${order.id}", stableOrderNotificationId(order.id), builder)
    }

    suspend fun notifyNewPaymentClaimIfAllowed(context: Context, claim: PaymentClaim): Boolean {
        if (!isOwnerOrAdminAndEnabled(context, AppNotificationCategory.PAYMENT_CLAIMS)) return false
        val appCtx = context.applicationContext
        createNotificationChannels(appCtx)

        val customerLabel = claim.customerName.trim().ifBlank { "Customer" }
        val amountText = OnlineOrderAlertNotifier.formatAmount(claim.claimedAmount)
        val title = "New Payment Claim / নতুন পেমেন্ট দাবি"
        val body = "$customerLabel claims ₹$amountText paid" +
            if (claim.note.isNotBlank()) " • ${claim.note.trim()}" else ""

        val pendingIntent = buildDeepLinkPendingIntent(
            context = appCtx,
            requestCode = stableClaimNotificationId(claim.id),
            destination = NotificationDestination.PAYMENT_CLAIMS
        )

        val builder = NotificationCompat.Builder(appCtx, AppNotificationCategory.PAYMENT_CLAIMS.channelId)
            .setSmallIcon(R.drawable.ic_stat_store)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        return postSafely(appCtx, "claim:${claim.id}", stableClaimNotificationId(claim.id), builder)
    }

    suspend fun notifyLowStockSummaryIfAllowed(context: Context, lowStockProducts: List<Product>): Boolean {
        if (lowStockProducts.isEmpty()) return false
        if (!isOwnerOrAdminAndEnabled(context, AppNotificationCategory.LOW_STOCK)) return false
        val appCtx = context.applicationContext
        createNotificationChannels(appCtx)

        val count = lowStockProducts.size
        val outOfStockCount = lowStockProducts.count { it.currentStock <= 0.0 }
        val title = if (count == 1) {
            "1 item low on stock / ১টি পণ্যের স্টক কম"
        } else {
            "$count items low on stock / $count টি পণ্যের স্টক কম"
        }
        val previewItems = lowStockProducts.take(3).joinToString(", ") { product ->
            val stockText = if (product.currentStock <= 0.0) {
                "OUT"
            } else {
                "${ExpiryUtils.formatCompactQty(product.currentStock)} ${product.unitType}"
            }
            "${product.nameEn.ifBlank { product.nameBn }} ($stockText)"
        }
        val extraSuffix = if (count > 3) " +${count - 3} more" else ""
        val outPrefix = if (outOfStockCount > 0) "$outOfStockCount out of stock • " else ""
        val body = "$outPrefix$previewItems$extraSuffix"

        val pendingIntent = buildDeepLinkPendingIntent(
            context = appCtx,
            requestCode = LOW_STOCK_SUMMARY_ID,
            destination = NotificationDestination.LOW_STOCK
        )

        val builder = NotificationCompat.Builder(appCtx, AppNotificationCategory.LOW_STOCK.channelId)
            .setSmallIcon(R.drawable.ic_stat_store)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        return postSafely(appCtx, "low_stock_daily", LOW_STOCK_SUMMARY_ID, builder)
    }

    fun sendTestNotification(context: Context, isBn: Boolean): Boolean {
        val appCtx = context.applicationContext
        if (!hasNotificationPermission(appCtx)) return false
        createNotificationChannels(appCtx)

        val title = if (isBn) {
            "টেস্ট বিজ্ঞপ্তি — কালী মাতা ভ্যারাইটি স্টোর"
        } else {
            "Test Alert — Kali Mata Variety Store"
        }
        val body = if (isBn) {
            "অর্ডার, পেমেন্ট দাবি এবং কম স্টক সতর্কতা সঠিকভাবে কাজ করছে।"
        } else {
            "Notifications are working! Orders, payment claims & low stock alerts are ready."
        }

        val pendingIntent = buildDeepLinkPendingIntent(
            context = appCtx,
            requestCode = TEST_NOTIFICATION_ID,
            destination = NotificationDestination.ORDERS
        )

        val builder = NotificationCompat.Builder(appCtx, AppNotificationCategory.ONLINE_ORDERS.channelId)
            .setSmallIcon(R.drawable.ic_stat_store)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        return postSafely(appCtx, "test_alert", TEST_NOTIFICATION_ID, builder)
    }

    private suspend fun isOwnerOrAdminAndEnabled(
        context: Context,
        category: AppNotificationCategory
    ): Boolean {
        val appCtx = context.applicationContext
        if (!hasNotificationPermission(appCtx)) return false
        if (!AuthManager.getInstance(appCtx).verifyOwnerOrAdminDevice()) return false
        return NotificationPreferencesStore.getInstance(appCtx).isCategoryEnabled(category)
    }

    private fun buildDeepLinkPendingIntent(
        context: Context,
        requestCode: Int,
        destination: NotificationDestination
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NOTIFICATION_DESTINATION, destination.name)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @SuppressLint("MissingPermission")
    private fun postSafely(
        context: Context,
        tag: String,
        notificationId: Int,
        builder: NotificationCompat.Builder
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        return try {
            NotificationManagerCompat.from(context).notify(tag, notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
