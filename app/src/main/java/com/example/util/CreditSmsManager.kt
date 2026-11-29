package com.example.util

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class PendingSmsRequest(
    val requestId: Int,
    val normalizedPhone: String,
    val message: String,
    val isBn: Boolean,
    val label: String
)

sealed interface SmsUiFeedback {
    val id: Int

    data class Sent(
        override val id: Int,
        val phone: String,
        val isBn: Boolean
    ) : SmsUiFeedback

    data class Failed(
        override val id: Int,
        val reason: String,
        val phone: String,
        val message: String,
        val isBn: Boolean
    ) : SmsUiFeedback

    data class PermissionDenied(
        override val id: Int,
        val phone: String,
        val message: String,
        val isBn: Boolean
    ) : SmsUiFeedback

    data class MissingPhone(
        override val id: Int,
        val isBn: Boolean
    ) : SmsUiFeedback
}

/**
 * Application-scoped SMS manager for Credit (Udhar) sales, receipt SMS, and Settings test SMS.
 *
 * - Runs on an application-level CoroutineScope (never tied to a Dialog or ViewModel).
 * - Normalizes Indian & international phone numbers and surfaces clear errors on missing numbers.
 * - Uses API 31+ Context.getSystemService(SmsManager::class.java) + SubscriptionManager default SMS subId
 *   via createForSubscriptionId(id), and SmsManager.getSmsManagerForSubscriptionId / getDefault on older APIs.
 * - Always splits with divideMessage and sends with sendMultipartTextMessage so long/Bengali Unicode works.
 * - Tracks every part via FLAG_IMMUTABLE sentIntent & deliveryIntent PendingIntents and BroadcastReceiver.
 * - Never throws back to callers or rolls back a completed sale.
 */
object CreditSmsManager {

    private const val TAG = "CreditSmsManager"

    private const val ACTION_SMS_SENT = "com.example.action.CREDIT_SMS_SENT"
    private const val ACTION_SMS_DELIVERED = "com.example.action.CREDIT_SMS_DELIVERED"

    private const val EXTRA_SMS_ID = "extra_sms_id"
    private const val EXTRA_PART_INDEX = "extra_part_index"
    private const val EXTRA_PART_COUNT = "extra_part_count"
    private const val EXTRA_PHONE = "extra_phone"
    private const val EXTRA_MESSAGE = "extra_message"
    private const val EXTRA_IS_BN = "extra_is_bn"

    // Application-level scope: survives Dialog dismissal, tab switches, and ViewModel resets.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val idGenerator = AtomicInteger(1000)
    private val pendingIntentCodeGenerator = AtomicInteger(20000)
    private val receiverRegistered = AtomicBoolean(false)

    private data class InFlightSms(
        val smsId: Int,
        val phone: String,
        val message: String,
        val isBn: Boolean,
        val totalParts: Int,
        val remainingParts: AtomicInteger,
        val failed: AtomicBoolean = AtomicBoolean(false)
    )

    private val inFlightTracker = ConcurrentHashMap<Int, InFlightSms>()

    private val _pendingPermissionRequest = MutableStateFlow<PendingSmsRequest?>(null)
    val pendingPermissionRequest: StateFlow<PendingSmsRequest?> = _pendingPermissionRequest.asStateFlow()

    private val _uiFeedback = MutableStateFlow<SmsUiFeedback?>(null)
    val uiFeedback: StateFlow<SmsUiFeedback?> = _uiFeedback.asStateFlow()

    private val smsStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val action = intent.action ?: return
            val smsId = intent.getIntExtra(EXTRA_SMS_ID, -1)
            val partIndex = intent.getIntExtra(EXTRA_PART_INDEX, 0)
            val partCount = intent.getIntExtra(EXTRA_PART_COUNT, 1)
            val phone = intent.getStringExtra(EXTRA_PHONE).orEmpty()
            val message = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
            val isBn = intent.getBooleanExtra(EXTRA_IS_BN, false)
            val code = resultCode

            when (action) {
                ACTION_SMS_SENT -> {
                    val errorCode = intent.getIntExtra("errorCode", -1)
                    Log.d(
                        TAG,
                        "SMS_SENT broadcast: smsId=$smsId part=${partIndex + 1}/$partCount resultCode=$code errorCode=$errorCode phone=$phone"
                    )
                    val tracker = inFlightTracker[smsId]
                    if (code == Activity.RESULT_OK) {
                        if (tracker == null) {
                            emitFeedback(SmsUiFeedback.Sent(id = nextId(), phone = phone, isBn = isBn))
                        } else {
                            val left = tracker.remainingParts.decrementAndGet()
                            if (left <= 0) {
                                inFlightTracker.remove(smsId)
                                if (!tracker.failed.get()) {
                                    Log.d(TAG, "All $partCount SMS part(s) sent successfully for smsId=$smsId")
                                    emitFeedback(
                                        SmsUiFeedback.Sent(
                                            id = nextId(),
                                            phone = tracker.phone,
                                            isBn = tracker.isBn
                                        )
                                    )
                                }
                            }
                        }
                    } else {
                        val reason = mapSmsResultCodeToReason(code, errorCode)
                        Log.d(TAG, "SMS send failed for smsId=$smsId part=${partIndex + 1}/$partCount: $reason")
                        val alreadyFailed = tracker?.failed?.getAndSet(true) ?: false
                        val left = tracker?.remainingParts?.decrementAndGet() ?: 0
                        if (left <= 0) {
                            inFlightTracker.remove(smsId)
                        }
                        if (!alreadyFailed) {
                            emitFeedback(
                                SmsUiFeedback.Failed(
                                    id = nextId(),
                                    reason = reason,
                                    phone = tracker?.phone ?: phone,
                                    message = tracker?.message ?: message,
                                    isBn = tracker?.isBn ?: isBn
                                )
                            )
                        }
                    }
                }

                ACTION_SMS_DELIVERED -> {
                    val deliveredOk = code == Activity.RESULT_OK
                    Log.d(
                        TAG,
                        "SMS_DELIVERED broadcast: smsId=$smsId part=${partIndex + 1}/$partCount delivered=$deliveredOk resultCode=$code phone=$phone"
                    )
                }
            }
        }
    }

    private fun nextId(): Int = idGenerator.incrementAndGet()

    private fun emitFeedback(feedback: SmsUiFeedback) {
        _uiFeedback.value = feedback
    }

    fun dismissFeedback(feedbackId: Int? = null) {
        val current = _uiFeedback.value ?: return
        if (feedbackId == null || current.id == feedbackId) {
            _uiFeedback.value = null
        }
    }

    /**
     * Normalizes a customer phone number:
     * - Removes spaces, dashes, parentheses, dots, and other non-digit separators.
     * - Removes leading '0' (or '00' international prefix).
     * - Adds '+91' if the cleaned number is 10 digits.
     * - Preserves valid international numbers (e.g. +91XXXXXXXXXX).
     * - Returns null if empty or invalid (not a callable phone number).
     */
    fun normalizePhoneNumber(rawPhone: String?): String? {
        if (rawPhone.isNullOrBlank()) return null
        val trimmed = rawPhone.trim()
        val hasLeadingPlus = trimmed.startsWith("+")
        val digitsOnly = trimmed.replace(Regex("[^0-9]"), "")
        if (digitsOnly.isEmpty() || digitsOnly.all { it == '0' }) return null

        if (hasLeadingPlus) {
            val cleanedIntl = if (digitsOnly.startsWith("91") && digitsOnly.length == 13 && digitsOnly[2] == '0') {
                "91" + digitsOnly.substring(3)
            } else {
                digitsOnly
            }
            return if (cleanedIntl.length in 10..15) "+$cleanedIntl" else null
        }

        var working = if (digitsOnly.startsWith("00") && digitsOnly.length >= 12) {
            digitsOnly.substring(2)
        } else {
            digitsOnly
        }

        if (working.startsWith("0")) {
            working = working.trimStart('0')
        }

        return when {
            working.length == 10 -> "+91$working"
            working.length == 12 && working.startsWith("91") -> "+$working"
            working.length in 11..15 -> "+$working"
            else -> null
        }
    }

    /**
     * Builds the concise Credit (Udhar) SMS containing:
     * shop name, customer name, bill amount, total due, and date.
     */
    fun buildCreditSaleMessage(
        shopName: String,
        customerName: String,
        billAmount: Double,
        totalDue: Double,
        timestampMillis: Long,
        isBn: Boolean
    ): String {
        val safeShop = shopName.trim().ifBlank {
            if (isBn) BengaliReceiptTranslator.STORE_NAME_BN else BengaliReceiptTranslator.STORE_NAME_EN
        }
        val safeCustomer = customerName.trim().ifBlank {
            if (isBn) "গ্রাহক" else "Customer"
        }
        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(timestampMillis))
        val billStr = String.format(Locale.US, "%.2f", billAmount.coerceAtLeast(0.0))
        val dueStr = String.format(Locale.US, "%.2f", totalDue.coerceAtLeast(0.0))

        return if (isBn) {
            "$safeShop: $safeCustomer, বিল ₹$billStr, মোট বকেয়া: ₹$dueStr, তারিখ: $dateStr"
        } else {
            "$safeShop: $safeCustomer, Bill ₹$billStr, Total Due: ₹$dueStr, Date: $dateStr"
        }
    }

    /**
     * Builds a short test SMS for the Settings "Send test SMS" tool.
     */
    fun buildTestSmsMessage(
        shopName: String,
        isBn: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val safeShop = shopName.trim().ifBlank {
            if (isBn) BengaliReceiptTranslator.STORE_NAME_BN else BengaliReceiptTranslator.STORE_NAME_EN
        }
        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(timestampMillis))
        return if (isBn) {
            "$safeShop: টেস্ট SMS সফল। বিল ₹100.00, মোট বকেয়া: ₹100.00, তারিখ: $dateStr"
        } else {
            "$safeShop: Test SMS OK. Bill ₹100.00, Total Due: ₹100.00, Date: $dateStr"
        }
    }

    /**
     * Maps Android SmsManager / Activity result codes to concise human-readable failure reasons.
     */
    fun mapSmsResultCodeToReason(resultCode: Int, errorCode: Int = -1): String {
        return when (resultCode) {
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> {
                if (errorCode >= 0) "Generic failure (code $errorCode)" else "Generic failure"
            }
            SmsManager.RESULT_ERROR_NO_SERVICE -> "No cellular service"
            SmsManager.RESULT_ERROR_NULL_PDU -> "Null PDU"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "Radio off (Airplane mode)"
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "SMS rate limit exceeded"
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "Short code not allowed"
            SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED -> "Short code blocked"
            else -> "Error code $resultCode"
        }
    }

    /**
     * Entry point after a Credit (Udhar) sale Firestore batch succeeds.
     * Validates phone, checks SEND_SMS runtime permission (requesting via Activity Result API if needed),
     * and sends on the application-level scope.
     */
    fun requestSendCreditSaleSms(
        context: Context,
        rawPhone: String?,
        shopName: String,
        customerName: String,
        billAmount: Double,
        totalDue: Double,
        timestampMillis: Long,
        isBn: Boolean
    ) {
        val message = buildCreditSaleMessage(
            shopName = shopName,
            customerName = customerName,
            billAmount = billAmount,
            totalDue = totalDue,
            timestampMillis = timestampMillis,
            isBn = isBn
        )
        requestSendCustomSms(
            context = context,
            rawPhone = rawPhone,
            message = message,
            isBn = isBn,
            label = "CreditSale"
        )
    }

    /**
     * Generic entry point for Credit SMS, Receipt SMS, and Settings Test SMS.
     */
    fun requestSendCustomSms(
        context: Context,
        rawPhone: String?,
        message: String,
        isBn: Boolean,
        label: String = "SMS"
    ) {
        val appContext = context.applicationContext
        Log.d(TAG, "[$label] SMS requested. rawPhone='${rawPhone.orEmpty()}', msgLen=${message.length}")

        if (message.isBlank()) {
            Log.d(TAG, "[$label] Aborting: message is blank")
            emitFeedback(
                SmsUiFeedback.Failed(
                    id = nextId(),
                    reason = "Empty message",
                    phone = rawPhone.orEmpty(),
                    message = message,
                    isBn = isBn
                )
            )
            return
        }

        val normalizedPhone = normalizePhoneNumber(rawPhone)
        if (normalizedPhone == null) {
            Log.d(TAG, "[$label] Invalid or missing customer phone number: '${rawPhone.orEmpty()}'")
            emitFeedback(SmsUiFeedback.MissingPhone(id = nextId(), isBn = isBn))
            return
        }

        Log.d(TAG, "[$label] Normalized phone: $normalizedPhone")

        val hasPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            Log.d(TAG, "[$label] SEND_SMS not granted; requesting runtime permission via Activity Result API")
            _pendingPermissionRequest.value = PendingSmsRequest(
                requestId = nextId(),
                normalizedPhone = normalizedPhone,
                message = message,
                isBn = isBn,
                label = label
            )
            return
        }

        Log.d(TAG, "[$label] SEND_SMS permission already granted; dispatching on application scope")
        dispatchOnAppScope(
            appContext = appContext,
            normalizedPhone = normalizedPhone,
            message = message,
            isBn = isBn,
            label = label
        )
    }

    /**
     * Called by the Activity-level ActivityResultContracts.RequestPermission launcher.
     */
    fun onPermissionResult(context: Context, granted: Boolean) {
        val pending = _pendingPermissionRequest.value
        _pendingPermissionRequest.value = null
        if (pending == null) {
            Log.d(TAG, "Permission result received ($granted) with no pending SMS request")
            return
        }
        Log.d(TAG, "[${pending.label}] SEND_SMS runtime permission result: granted=$granted")
        if (granted) {
            dispatchOnAppScope(
                appContext = context.applicationContext,
                normalizedPhone = pending.normalizedPhone,
                message = pending.message,
                isBn = pending.isBn,
                label = pending.label
            )
        } else {
            emitFeedback(
                SmsUiFeedback.PermissionDenied(
                    id = nextId(),
                    phone = pending.normalizedPhone,
                    message = pending.message,
                    isBn = pending.isBn
                )
            )
        }
    }

    private fun dispatchOnAppScope(
        appContext: Context,
        normalizedPhone: String,
        message: String,
        isBn: Boolean,
        label: String
    ) {
        appScope.launch {
            sendMultipartSmsInternal(
                appContext = appContext,
                normalizedPhone = normalizedPhone,
                message = message,
                isBn = isBn,
                label = label
            )
        }
    }

    private fun ensureReceiverRegistered(appContext: Context) {
        if (receiverRegistered.compareAndSet(false, true)) {
            try {
                val filter = IntentFilter().apply {
                    addAction(ACTION_SMS_SENT)
                    addAction(ACTION_SMS_DELIVERED)
                }
                ContextCompat.registerReceiver(
                    appContext,
                    smsStatusReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                Log.d(TAG, "Registered SMS sent/delivered BroadcastReceiver on applicationContext")
            } catch (e: Exception) {
                receiverRegistered.set(false)
                Log.e(TAG, "Failed to register SMS BroadcastReceiver", e)
            }
        }
    }

    /**
     * Resolves the correct SmsManager for the Android version and multi-SIM default SMS subscription.
     */
    private fun resolveSmsManager(appContext: Context): SmsManager? {
        val defaultSubId = runCatching {
            SubscriptionManager.getDefaultSmsSubscriptionId()
        }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)

        Log.d(
            TAG,
            "Resolving SmsManager: sdk=${Build.VERSION.SDK_INT}, defaultSmsSubId=$defaultSubId"
        )

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val baseManager = appContext.getSystemService(SmsManager::class.java)
            if (baseManager == null) {
                Log.d(TAG, "API 31+: getSystemService(SmsManager::class.java) returned null")
                null
            } else if (defaultSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                runCatching {
                    Log.d(TAG, "API 31+: creating SmsManager via createForSubscriptionId($defaultSubId)")
                    baseManager.createForSubscriptionId(defaultSubId)
                }.getOrElse { err ->
                    Log.d(TAG, "API 31+: createForSubscriptionId failed (${err.message}); falling back to base SmsManager")
                    baseManager
                }
            } else {
                Log.d(TAG, "API 31+: using base system SmsManager")
                baseManager
            }
        } else {
            if (defaultSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                runCatching {
                    Log.d(TAG, "API <31: using SmsManager.getSmsManagerForSubscriptionId($defaultSubId)")
                    @Suppress("DEPRECATION")
                    SmsManager.getSmsManagerForSubscriptionId(defaultSubId)
                }.getOrElse { err ->
                    Log.d(TAG, "API <31: getSmsManagerForSubscriptionId failed (${err.message}); falling back to getDefault()")
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
            } else {
                Log.d(TAG, "API <31: using SmsManager.getDefault()")
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
        }
    }

    private fun sendMultipartSmsInternal(
        appContext: Context,
        normalizedPhone: String,
        message: String,
        isBn: Boolean,
        label: String
    ) {
        try {
            if (ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.SEND_SMS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                Log.d(TAG, "[$label] SEND_SMS permission missing inside appScope send")
                emitFeedback(
                    SmsUiFeedback.PermissionDenied(
                        id = nextId(),
                        phone = normalizedPhone,
                        message = message,
                        isBn = isBn
                    )
                )
                return
            }

            ensureReceiverRegistered(appContext)

            val smsManager = resolveSmsManager(appContext)
            if (smsManager == null) {
                Log.d(TAG, "[$label] SmsManager unavailable on this device")
                emitFeedback(
                    SmsUiFeedback.Failed(
                        id = nextId(),
                        reason = "SMS service unavailable on this device",
                        phone = normalizedPhone,
                        message = message,
                        isBn = isBn
                    )
                )
                return
            }

            val parts: ArrayList<String> = smsManager.divideMessage(message)
            if (parts.isEmpty()) {
                Log.d(TAG, "[$label] divideMessage returned empty parts list")
                emitFeedback(
                    SmsUiFeedback.Failed(
                        id = nextId(),
                        reason = "Empty SMS message",
                        phone = normalizedPhone,
                        message = message,
                        isBn = isBn
                    )
                )
                return
            }

            val smsId = nextId()
            inFlightTracker[smsId] = InFlightSms(
                smsId = smsId,
                phone = normalizedPhone,
                message = message,
                isBn = isBn,
                totalParts = parts.size,
                remainingParts = AtomicInteger(parts.size)
            )

            val sentIntents = ArrayList<PendingIntent>(parts.size)
            val deliveryIntents = ArrayList<PendingIntent>(parts.size)
            val pendingFlags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

            for (idx in parts.indices) {
                val sentIntent = Intent(ACTION_SMS_SENT).apply {
                    setPackage(appContext.packageName)
                    putExtra(EXTRA_SMS_ID, smsId)
                    putExtra(EXTRA_PART_INDEX, idx)
                    putExtra(EXTRA_PART_COUNT, parts.size)
                    putExtra(EXTRA_PHONE, normalizedPhone)
                    putExtra(EXTRA_MESSAGE, message)
                    putExtra(EXTRA_IS_BN, isBn)
                }
                val deliveredIntent = Intent(ACTION_SMS_DELIVERED).apply {
                    setPackage(appContext.packageName)
                    putExtra(EXTRA_SMS_ID, smsId)
                    putExtra(EXTRA_PART_INDEX, idx)
                    putExtra(EXTRA_PART_COUNT, parts.size)
                    putExtra(EXTRA_PHONE, normalizedPhone)
                    putExtra(EXTRA_MESSAGE, message)
                    putExtra(EXTRA_IS_BN, isBn)
                }

                sentIntents.add(
                    PendingIntent.getBroadcast(
                        appContext,
                        pendingIntentCodeGenerator.incrementAndGet(),
                        sentIntent,
                        pendingFlags
                    )
                )
                deliveryIntents.add(
                    PendingIntent.getBroadcast(
                        appContext,
                        pendingIntentCodeGenerator.incrementAndGet(),
                        deliveredIntent,
                        pendingFlags
                    )
                )
            }

            Log.d(
                TAG,
                "[$label] Calling sendMultipartTextMessage: smsId=$smsId phone=$normalizedPhone parts=${parts.size}"
            )
            smsManager.sendMultipartTextMessage(
                normalizedPhone,
                null,
                parts,
                sentIntents,
                deliveryIntents
            )
            Log.d(TAG, "[$label] Handed off smsId=$smsId to carrier; awaiting sent/delivery broadcasts")
        } catch (se: SecurityException) {
            Log.e(TAG, "[$label] SecurityException sending SMS", se)
            emitFeedback(
                SmsUiFeedback.PermissionDenied(
                    id = nextId(),
                    phone = normalizedPhone,
                    message = message,
                    isBn = isBn
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "[$label] Exception sending SMS", e)
            emitFeedback(
                SmsUiFeedback.Failed(
                    id = nextId(),
                    reason = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName,
                    phone = normalizedPhone,
                    message = message,
                    isBn = isBn
                )
            )
        }
    }

    /**
     * Zero-permission fallback: opens the default SMS app with recipient & message pre-filled
     * using Intent.ACTION_SENDTO with a smsto: URI.
     */
    fun openSmsAppFallback(context: Context, rawOrNormalizedPhone: String?, message: String): Boolean {
        val targetPhone = normalizePhoneNumber(rawOrNormalizedPhone)
            ?: rawOrNormalizedPhone?.trim().orEmpty()
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(targetPhone)}")
            putExtra("sms_body", message)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            Log.d(TAG, "Opening default SMS app fallback via ACTION_SENDTO smsto:$targetPhone")
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not launch default SMS app fallback", e)
            false
        }
    }

    /**
     * Opens the Android App Details Settings screen so the user can grant SEND_SMS permission.
     */
    fun openAppSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            Log.d(TAG, "Opening App Details Settings for SEND_SMS permission")
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not open App Settings", e)
            false
        }
    }
}
