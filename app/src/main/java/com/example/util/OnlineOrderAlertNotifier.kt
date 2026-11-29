package com.example.util

import android.content.Context
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.model.OnlineOrder
import java.util.Locale

/**
 * Plays the system notification sound, triggers haptic vibration, and formats snackbar copy
 * when a new unseen PENDING online order arrives.
 */
object OnlineOrderAlertNotifier {

    fun formatSnackbarMessage(order: OnlineOrder): String {
        val orderNum = order.orderNumber.trim().ifBlank { order.id.trim() }.removePrefix("#")
        val amountText = formatAmount(order.totalAmount)
        return "New online order #$orderNum - ₹$amountText"
    }

    fun formatAmount(amount: Double): String {
        val safe = if (amount.isFinite()) amount.coerceAtLeast(0.0) else 0.0
        return if (kotlin.math.abs(safe - safe.toLong()) < 0.005) {
            safe.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", safe)
        }
    }

    fun playNotificationSoundAndVibrate(context: Context) {
        playNotificationSound(context)
        vibrateOrderAlert(context)
    }

    private fun playNotificationSound(context: Context) {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = if (uri != null) RingtoneManager.getRingtone(context.applicationContext, uri) else null
            if (ringtone != null) {
                ringtone.play()
                return
            }
        } catch (_: Exception) {
        }

        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 260)
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateOrderAlert(context: Context) {
        try {
            val appCtx = context.applicationContext
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return

            val timings = longArrayOf(0L, 180L, 90L, 220L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                vibrator.vibrate(timings, -1)
            }
        } catch (_: Exception) {
        }
    }
}
