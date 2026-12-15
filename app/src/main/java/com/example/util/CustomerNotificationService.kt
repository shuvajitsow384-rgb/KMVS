package com.example.util

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.telephony.ServiceState
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.database.AppDatabase
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.store.StoreInfoManager
import com.example.notifications.KhataSmsRetryWorker
import com.example.ui.screens.StorePreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.round

enum class CustomerNotificationEventType {
    CREDIT_SALE,
    CASH_SALE_WITH_KHATA_EFFECT,
    PAYMENT_RECEIVED,
    MANUAL_DEBIT,
    MANUAL_CREDIT,
    BALANCE_REMINDER
}

enum class NotificationChannel {
    SMS,
    WHATSAPP
}

data class NotificationItem(
    val name: String,
    val quantity: Double
)

data class SimSlotInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String
)

data class CustomerNotificationEvent(
    val type: CustomerNotificationEventType,
    val shopName: String = BengaliReceiptTranslator.STORE_NAME_EN,
    val customerName: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val newTotalDue: Double = 0.0,
    val previousDue: Double = 0.0,
    val billAmount: Double = 0.0,
    val paidNow: Double = 0.0,
    val cashReceived: Double = 0.0,
    val khataDeposit: Double = 0.0,
    val amount: Double = 0.0,
    val paymentMode: String = "",
    val note: String = "",
    val items: List<NotificationItem> = emptyList(),
    val creditDays: Int = KhataUtils.DEFAULT_GLOBAL_GRACE_DAYS,
    val monthlyInterestRate: Double = KhataUtils.DEFAULT_GLOBAL_INTEREST_RATE,
    val upiVpa: String = "",
    val shareToken: String? = null
)

data class PendingNotificationPrompt(
    val id: Int,
    val customerName: String,
    val phone: String,
    val message: String,
    val eventType: CustomerNotificationEventType,
    val isBn: Boolean,
    val label: String,
    val entryId: String? = null
)

data class RetryableSmsPayload(
    val entryId: String?,
    val targetEntryIds: List<String> = listOfNotNull(entryId?.takeIf { it.isNotBlank() }),
    val customerId: String,
    val customerName: String,
    val phone: String,
    val message: String,
    val isBn: Boolean,
    val label: String
)

data class SmsDispatchOutcome(
    val succeeded: Boolean,
    val resultCode: Int,
    val reason: String,
    val simLabel: String
)

data class TestSmsResult(
    val requestId: Int,
    val phone: String,
    val simLabel: String,
    val subscriptionId: Int,
    val isPending: Boolean,
    val succeeded: Boolean? = null,
    val resultCode: Int? = null,
    val resultCodeName: String = "",
    val readableReason: String = "",
    val partsCount: Int = 1,
    val timestampMillis: Long = System.currentTimeMillis()
)

sealed interface NotificationSendResult {
    data class Launched(
        val normalizedPhone: String,
        val channel: NotificationChannel
    ) : NotificationSendResult

    data class SentInBackground(
        val normalizedPhone: String,
        val partsCount: Int
    ) : NotificationSendResult

    data class Skipped(val reason: String) : NotificationSendResult
    data class MissingPhone(val reason: String) : NotificationSendResult
    data class InvalidPhone(val rawPhone: String, val reason: String) : NotificationSendResult
    data class EmptyMessage(val reason: String) : NotificationSendResult
    data class NoAppInstalled(
        val channel: NotificationChannel,
        val normalizedPhone: String,
        val reason: String
    ) : NotificationSendResult

    data class LaunchFailed(
        val channel: NotificationChannel,
        val normalizedPhone: String,
        val reason: String
    ) : NotificationSendResult

    data class Cancelled(val reason: String) : NotificationSendResult
}

sealed interface NotificationUiFeedback {
    val id: Int
    val isBn: Boolean

    data class Info(
        override val id: Int,
        val message: String,
        override val isBn: Boolean,
        val retryPhone: String? = null,
        val retryMessage: String? = null,
        val retryChannel: NotificationChannel? = null,
        val retryEntryId: String? = null,
        val retryCustomerName: String? = null
    ) : NotificationUiFeedback

    data class Error(
        override val id: Int,
        val reason: String,
        override val isBn: Boolean,
        val fallbackPhone: String? = null,
        val fallbackMessage: String? = null,
        val fallbackChannel: NotificationChannel? = null,
        val retryEntryId: String? = null,
        val retryCustomerId: String? = null,
        val retryCustomerName: String? = null,
        val useBackgroundSmsRetry: Boolean = false
    ) : NotificationUiFeedback
}

/**
 * Single shared builder and sender for all customer Khata & receipt SMS / WhatsApp notifications.
 *
 * - Builds Short SMS (default ON, 1–2 UCS-2 parts) and Full SMS (4–5 UCS-2 parts) with strict
 *   2-decimal money formatting (`₹1.00`, `₹174.50`).
 * - Sends Khata entry & POS credit sale SMS automatically in the background via Android's
 *   `SmsManager.sendMultipartTextMessage` (with `divideMessage`), dual-SIM support, and
 *   `SENT`/`DELIVERY` PendingIntent result tracking.
 * - Falls back to the confirmation dialog only when "Auto-send SMS" is turned OFF in Settings
 *   or while `SEND_SMS` runtime permission is missing.
 */
object CustomerNotificationService {

    private const val TAG = "CustomerNotificationSvc"
    private const val AMOUNT_EPSILON = 0.005

    const val ACTION_KHATA_SMS_SENT = "com.example.sms.ACTION_KHATA_SMS_SENT"
    const val ACTION_KHATA_SMS_DELIVERED = "com.example.sms.ACTION_KHATA_SMS_DELIVERED"

    private const val EXTRA_DISPATCH_ID = "extra_dispatch_id"
    private const val EXTRA_PART_INDEX = "extra_part_index"
    private const val EXTRA_PART_COUNT = "extra_part_count"
    private const val EXTRA_ENTRY_ID = "extra_entry_id"
    private const val EXTRA_CUSTOMER_ID = "extra_customer_id"
    private const val EXTRA_CUSTOMER_NAME = "extra_customer_name"
    private const val EXTRA_PHONE = "extra_phone"
    private const val EXTRA_IS_BN = "extra_is_bn"

    const val SMS_STATUS_SENDING = "SENDING"
    const val SMS_STATUS_SENT = "SENT"
    const val SMS_STATUS_FAILED = "FAILED"
    const val SMS_STATUS_SKIPPED = "SKIPPED"

    const val ERROR_NO_SIGNAL = "no signal"
    const val ERROR_RADIO_OFF = "airplane/radio off"
    const val ERROR_LIMIT_EXCEEDED = "SMS limit exceeded (Android blocked)"
    const val ERROR_NULL_PDU = "null PDU"
    const val ERROR_GENERIC_FAILURE = "generic failure"
    const val ERROR_NO_SIM = "no SIM"
    const val ERROR_MISSING_PERMISSION = "missing permission"

    private val idGenerator = AtomicInteger(1000)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val receiverRegistered = AtomicBoolean(false)

    private data class ResolvedSimTarget(
        val smsManager: SmsManager,
        val subscriptionId: Int,
        val displayLabel: String,
        val fallbackSubscriptionId: Int?,
        val fallbackDisplayLabel: String?
    )

    private data class InFlightMultipartDispatch(
        val dispatchId: Int,
        val entryId: String?,
        val targetEntryIds: List<String>,
        val customerId: String,
        val customerName: String,
        val phone: String,
        val message: String,
        val totalParts: Int,
        val isBn: Boolean,
        val label: String,
        val subscriptionId: Int,
        val simLabel: String,
        val fallbackSubscriptionId: Int? = null,
        val fallbackSimLabel: String? = null,
        val hasTriedFallbackSim: Boolean = false,
        val isAutoRetry: Boolean = false,
        val emitUiFeedback: Boolean = true,
        val isTestSms: Boolean = false,
        val testRequestId: Int = -1,
        val completionDeferred: CompletableDeferred<SmsDispatchOutcome>? = null,
        val completedParts: AtomicInteger = AtomicInteger(0),
        val anyFailed: AtomicBoolean = AtomicBoolean(false),
        val firstFailureCode: AtomicInteger = AtomicInteger(Activity.RESULT_OK),
        val finalized: AtomicBoolean = AtomicBoolean(false)
    )

    private val inFlightDispatches = ConcurrentHashMap<Int, InFlightMultipartDispatch>()
    private val failedPayloadsByEntryId = ConcurrentHashMap<String, RetryableSmsPayload>()
    private val failedPayloadsByCustomerId = ConcurrentHashMap<String, RetryableSmsPayload>()

    private val _pendingPrompt = MutableStateFlow<PendingNotificationPrompt?>(null)
    val pendingPrompt: StateFlow<PendingNotificationPrompt?> = _pendingPrompt.asStateFlow()

    private val _uiFeedback = MutableStateFlow<NotificationUiFeedback?>(null)
    val uiFeedback: StateFlow<NotificationUiFeedback?> = _uiFeedback.asStateFlow()

    private val _lastTestSmsResult = MutableStateFlow<TestSmsResult?>(null)
    val lastTestSmsResult: StateFlow<TestSmsResult?> = _lastTestSmsResult.asStateFlow()

    fun clearTestSmsResult() {
        _lastTestSmsResult.value = null
    }

    private fun nextId(): Int = idGenerator.incrementAndGet()

    fun dismissFeedback(feedbackId: Int? = null) {
        val current = _uiFeedback.value ?: return
        if (feedbackId == null || current.id == feedbackId) {
            _uiFeedback.value = null
        }
    }

    fun clearPrompt(promptId: Int? = null) {
        val current = _pendingPrompt.value ?: return
        if (promptId == null || current.id == promptId) {
            _pendingPrompt.value = null
        }
    }

    /**
     * Maps an Android [SmsManager] sent-callback [resultCode] into a short, readable failure reason
     * persisted on [LedgerEntry.smsError] and displayed on the Customer Card & Transaction History.
     */
    fun mapSmsResultCodeToReason(resultCode: Int): String {
        return when (resultCode) {
            Activity.RESULT_OK -> ""
            SmsManager.RESULT_ERROR_NO_SERVICE -> ERROR_NO_SIGNAL
            SmsManager.RESULT_ERROR_RADIO_OFF -> ERROR_RADIO_OFF
            SmsManager.RESULT_ERROR_NULL_PDU -> ERROR_NULL_PDU
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED,
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED,
            SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED,
            18, // RESULT_SMS_BLOCKED_DUE_TO_LIMIT / RESULT_MODEM_ERROR variants blocked by OS
            22, // RESULT_USER_NOT_ALLOWED
            30, // RESULT_CANCELLED / blocked
            31 -> ERROR_LIMIT_EXCEEDED
            21, // RESULT_NO_RESOURCES
            17, // RESULT_NO_DEFAULT_SMS_APP
            29 -> ERROR_NO_SIM
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> ERROR_GENERIC_FAILURE
            else -> ERROR_GENERIC_FAILURE
        }
    }

    fun formatSmsResultCodeName(resultCode: Int): String {
        return when (resultCode) {
            Activity.RESULT_OK -> "RESULT_OK"
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "RESULT_ERROR_GENERIC_FAILURE"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "RESULT_ERROR_RADIO_OFF"
            SmsManager.RESULT_ERROR_NULL_PDU -> "RESULT_ERROR_NULL_PDU"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "RESULT_ERROR_NO_SERVICE"
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "RESULT_ERROR_LIMIT_EXCEEDED"
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "RESULT_ERROR_SHORT_CODE_NOT_ALLOWED"
            SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED -> "RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED"
            21 -> "RESULT_NO_RESOURCES"
            else -> "RESULT_ERROR_$resultCode"
        }
    }

    fun isNoServiceResultCode(resultCode: Int): Boolean {
        return resultCode == SmsManager.RESULT_ERROR_NO_SERVICE ||
            resultCode == SmsManager.RESULT_ERROR_RADIO_OFF
    }

    fun hasSendSmsPermission(context: Context): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.SEND_SMS
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isAirplaneModeOn(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)
    }

    /**
     * Best-effort check of whether a specific SIM subscription currently has cellular service.
     * Returns `true` if in service, `false` if definitively out of service / radio off / SIM absent,
     * or `null` if Android withholds ServiceState (e.g. without READ_PHONE_STATE).
     */
    @Suppress("MissingPermission")
    fun isSimInService(context: Context, subscriptionId: Int): Boolean? {
        if (isAirplaneModeOn(context)) return false
        return runCatching {
            val baseTm = context.getSystemService(TelephonyManager::class.java) ?: return@runCatching null
            val tm = if (subscriptionId > 0) {
                runCatching { baseTm.createForSubscriptionId(subscriptionId) }.getOrDefault(baseTm)
            } else {
                baseTm
            }
            if (tm.simState == TelephonyManager.SIM_STATE_ABSENT) {
                return@runCatching false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ss = runCatching { tm.serviceState }.getOrNull()
                if (ss != null) {
                    return@runCatching ss.state == ServiceState.STATE_IN_SERVICE
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Returns `false` when the device definitely has no cellular service (airplane mode on,
     * no SIM inserted, or every active SIM reports out-of-service/power-off).
     */
    fun hasDeviceCellularService(context: Context): Boolean {
        if (isAirplaneModeOn(context)) return false
        val slots = getAvailableSimSlots(context)
        if (slots.isNotEmpty()) {
            val states = slots.map { isSimInService(context, it.subscriptionId) }
            if (states.any { it == true }) return true
            if (states.all { it == false }) return false
            return true
        }
        val baseState = isSimInService(context, getDefaultSmsSubscriptionId())
        return baseState != false
    }

    fun isXiaomiOrMiuiDevice(): Boolean {
        val manufacturer = (Build.MANUFACTURER ?: "").lowercase(Locale.US)
        val brand = (Build.BRAND ?: "").lowercase(Locale.US)
        return manufacturer.contains("xiaomi") ||
            brand.contains("xiaomi") ||
            brand.contains("redmi") ||
            brand.contains("poco")
    }

    @Suppress("MissingPermission")
    fun getAvailableSimSlots(context: Context): List<SimSlotInfo> {
        return runCatching {
            val subManager = context.getSystemService(SubscriptionManager::class.java)
                ?: return@runCatching emptyList()
            val list = subManager.activeSubscriptionInfoList ?: emptyList()
            list.map { info ->
                val slotNum = info.simSlotIndex + 1
                val carrier = info.carrierName?.toString()?.trim().orEmpty()
                val disp = info.displayName?.toString()?.trim().orEmpty()
                val label = when {
                    disp.isNotBlank() && carrier.isNotBlank() && !disp.equals(carrier, ignoreCase = true) ->
                        "SIM $slotNum ($disp • $carrier)"
                    carrier.isNotBlank() -> "SIM $slotNum ($carrier)"
                    disp.isNotBlank() -> "SIM $slotNum ($disp)"
                    else -> "SIM $slotNum"
                }
                SimSlotInfo(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex,
                    displayName = label,
                    carrierName = carrier.ifBlank { disp }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun getDefaultSmsSubscriptionId(): Int {
        return runCatching {
            SubscriptionManager.getDefaultSmsSubscriptionId()
        }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
    }

    private fun createSmsManagerForSubId(context: Context, subId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
                ?: @Suppress("DEPRECATION") SmsManager.getDefault()
            if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && subId > 0) {
                runCatching { base.createForSubscriptionId(subId) }.getOrDefault(base)
            } else {
                base
            }
        } else {
            if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && subId > 0) {
                runCatching {
                    @Suppress("DEPRECATION")
                    SmsManager.getSmsManagerForSubscriptionId(subId)
                }.getOrElse {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
        }
    }

    /**
     * Resolves the SmsManager and SIM metadata for sending:
     * 1. Uses the SIM explicitly chosen in Settings (or [forcedSubId] during fallback).
     * 2. Identifies the alternate SIM for single failover if the primary SIM has no service.
     * 3. If the chosen SIM is definitively out-of-service right now and the other SIM has service,
     *    switches immediately to the other SIM.
     */
    private fun resolveSmsTarget(
        context: Context,
        forcedSubId: Int? = null,
        alreadyTriedFallback: Boolean = false
    ): ResolvedSimTarget {
        val availableSlots = getAvailableSimSlots(context)
        val preferredSubId = StorePreferences.getPreferredSmsSubscriptionId(context)
        val defaultSubId = getDefaultSmsSubscriptionId()

        val initialSubId = when {
            forcedSubId != null && forcedSubId > 0 -> forcedSubId
            preferredSubId > 0 && (availableSlots.isEmpty() || availableSlots.any { it.subscriptionId == preferredSubId }) ->
                preferredSubId
            defaultSubId > 0 -> defaultSubId
            availableSlots.isNotEmpty() -> availableSlots.first().subscriptionId
            else -> SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }

        val initialSlot = availableSlots.firstOrNull { it.subscriptionId == initialSubId }
        val otherSlot = if (!alreadyTriedFallback) {
            availableSlots.firstOrNull { it.subscriptionId != initialSubId && it.subscriptionId > 0 }
        } else {
            null
        }

        // Proactive failover if the chosen SIM is definitively out of service and the other SIM is usable
        if (forcedSubId == null && !alreadyTriedFallback && otherSlot != null) {
            val primaryService = isSimInService(context, initialSubId)
            val otherService = isSimInService(context, otherSlot.subscriptionId)
            if (primaryService == false && otherService != false) {
                Log.i(
                    TAG,
                    "Primary SIM (${initialSlot?.displayName ?: "subId=$initialSubId"}) has no service; failing over to ${otherSlot.displayName}"
                )
                return ResolvedSimTarget(
                    smsManager = createSmsManagerForSubId(context, otherSlot.subscriptionId),
                    subscriptionId = otherSlot.subscriptionId,
                    displayLabel = "${otherSlot.displayName} (fallback)",
                    fallbackSubscriptionId = null,
                    fallbackDisplayLabel = null
                )
            }
        }

        val primaryLabel = initialSlot?.displayName ?: if (initialSubId > 0) {
            "SIM (subId=$initialSubId)"
        } else {
            "System Default SIM"
        }

        return ResolvedSimTarget(
            smsManager = createSmsManagerForSubId(context, initialSubId),
            subscriptionId = initialSubId,
            displayLabel = primaryLabel,
            fallbackSubscriptionId = otherSlot?.subscriptionId,
            fallbackDisplayLabel = otherSlot?.displayName
        )
    }

    private fun ensureSmsResultReceiverRegistered(context: Context) {
        if (receiverRegistered.compareAndSet(false, true)) {
            val appCtx = context.applicationContext
            val filter = IntentFilter().apply {
                addAction(ACTION_KHATA_SMS_SENT)
                addAction(ACTION_KHATA_SMS_DELIVERED)
            }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val safeCtx = ctx ?: appCtx
                    val action = intent?.action ?: return
                    val dispatchId = intent.getIntExtra(EXTRA_DISPATCH_ID, -1)
                    when (action) {
                        ACTION_KHATA_SMS_SENT -> handleSmsPartSentResult(safeCtx, dispatchId, resultCode, intent)
                        ACTION_KHATA_SMS_DELIVERED -> {
                            val custName = intent.getStringExtra(EXTRA_CUSTOMER_NAME).orEmpty()
                            Log.d(TAG, "SMS delivered callback received for $custName (dispatchId=$dispatchId, resultCode=$resultCode)")
                        }
                    }
                }
            }
            runCatching {
                ContextCompat.registerReceiver(
                    appCtx,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            }.onFailure { e ->
                receiverRegistered.set(false)
                Log.e(TAG, "Failed to register SMS result BroadcastReceiver", e)
            }
        }
    }

    private fun handleSmsPartSentResult(
        context: Context,
        dispatchId: Int,
        resultCode: Int,
        intent: Intent
    ) {
        val dispatch = inFlightDispatches[dispatchId]
        if (dispatch == null) {
            val entryId = intent.getStringExtra(EXTRA_ENTRY_ID)
            val customerId = intent.getStringExtra(EXTRA_CUSTOMER_ID).orEmpty()
            val customerName = intent.getStringExtra(EXTRA_CUSTOMER_NAME).orEmpty().ifBlank { "Customer" }
            val phone = intent.getStringExtra(EXTRA_PHONE).orEmpty()
            val isBn = intent.getBooleanExtra(EXTRA_IS_BN, false)
            if (resultCode == Activity.RESULT_OK) {
                if (!entryId.isNullOrBlank()) {
                    updateEntriesSmsResultInDb(context, listOf(entryId), SMS_STATUS_SENT, "", scheduleRetryOnFailure = false)
                }
                _uiFeedback.value = NotificationUiFeedback.Info(
                    id = nextId(),
                    message = "SMS sent to $customerName",
                    isBn = isBn
                )
            } else {
                val readableReason = mapSmsResultCodeToReason(resultCode)
                if (!entryId.isNullOrBlank()) {
                    updateEntriesSmsResultInDb(context, listOf(entryId), SMS_STATUS_FAILED, readableReason, scheduleRetryOnFailure = true)
                }
                _uiFeedback.value = NotificationUiFeedback.Error(
                    id = nextId(),
                    reason = if (isBn) "SMS ব্যর্থ: $readableReason" else "SMS failed: $readableReason",
                    isBn = isBn,
                    fallbackPhone = phone,
                    fallbackMessage = "",
                    fallbackChannel = NotificationChannel.SMS,
                    retryEntryId = entryId,
                    retryCustomerId = customerId,
                    retryCustomerName = customerName,
                    useBackgroundSmsRetry = true
                )
            }
            return
        }

        if (resultCode != Activity.RESULT_OK) {
            dispatch.anyFailed.set(true)
            dispatch.firstFailureCode.compareAndSet(Activity.RESULT_OK, resultCode)
            val radioErr = intent.getIntExtra("errorCode", -1)
            Log.w(
                TAG,
                "[${dispatch.label}] SMS part send failed for ${dispatch.customerName} " +
                    "(resultCode=$resultCode [${formatSmsResultCodeName(resultCode)}], errorCode=$radioErr, sim=${dispatch.simLabel})"
            )
        }

        val doneCount = dispatch.completedParts.incrementAndGet()
        if (doneCount >= dispatch.totalParts && dispatch.finalized.compareAndSet(false, true)) {
            inFlightDispatches.remove(dispatchId)
            val failed = dispatch.anyFailed.get()
            if (!failed) {
                if (dispatch.targetEntryIds.isNotEmpty()) {
                    dispatch.targetEntryIds.forEach { failedPayloadsByEntryId.remove(it) }
                    updateEntriesSmsResultInDb(
                        context = context,
                        entryIds = dispatch.targetEntryIds,
                        status = SMS_STATUS_SENT,
                        error = "",
                        scheduleRetryOnFailure = false
                    )
                }
                if (dispatch.customerId.isNotBlank()) {
                    failedPayloadsByCustomerId.remove(dispatch.customerId)
                }
                Log.i(
                    TAG,
                    "[${dispatch.label}] Background SMS sent to ${dispatch.customerName} " +
                        "(${dispatch.phone}, parts=${dispatch.totalParts}, sim=${dispatch.simLabel})"
                )
                dispatch.completionDeferred?.complete(
                    SmsDispatchOutcome(
                        succeeded = true,
                        resultCode = Activity.RESULT_OK,
                        reason = "",
                        simLabel = dispatch.simLabel
                    )
                )
                if (dispatch.isTestSms) {
                    _lastTestSmsResult.value = TestSmsResult(
                        requestId = dispatch.testRequestId,
                        phone = dispatch.phone,
                        simLabel = dispatch.simLabel,
                        subscriptionId = dispatch.subscriptionId,
                        isPending = false,
                        succeeded = true,
                        resultCode = Activity.RESULT_OK,
                        resultCodeName = formatSmsResultCodeName(Activity.RESULT_OK),
                        readableReason = "",
                        partsCount = dispatch.totalParts
                    )
                } else if (dispatch.emitUiFeedback) {
                    _uiFeedback.value = NotificationUiFeedback.Info(
                        id = nextId(),
                        message = if (dispatch.isBn) {
                            "${dispatch.customerName}-কে SMS পাঠানো হয়েছে"
                        } else {
                            "SMS sent to ${dispatch.customerName}"
                        },
                        isBn = dispatch.isBn
                    )
                }
            } else {
                val failCode = dispatch.firstFailureCode.get().let {
                    if (it == Activity.RESULT_OK) SmsManager.RESULT_ERROR_GENERIC_FAILURE else it
                }

                // Dual-SIM failover ONCE when the chosen SIM fails with no signal / radio off
                if (
                    isNoServiceResultCode(failCode) &&
                    !dispatch.hasTriedFallbackSim &&
                    dispatch.fallbackSubscriptionId != null &&
                    !isAirplaneModeOn(context)
                ) {
                    Log.i(
                        TAG,
                        "[${dispatch.label}] ${dispatch.simLabel} failed with ${formatSmsResultCodeName(failCode)}; " +
                            "retrying once on ${dispatch.fallbackSimLabel ?: "subId=${dispatch.fallbackSubscriptionId}"}"
                    )
                    sendBackgroundSmsInternal(
                        context = context,
                        customerId = dispatch.customerId,
                        customerName = dispatch.customerName,
                        normalizedPhone = dispatch.phone,
                        message = dispatch.message,
                        targetEntryIds = dispatch.targetEntryIds,
                        isBn = dispatch.isBn,
                        label = "${dispatch.label}_SimFallback",
                        forcedSubId = dispatch.fallbackSubscriptionId,
                        hasTriedFallbackSim = true,
                        isAutoRetry = dispatch.isAutoRetry,
                        emitUiFeedback = dispatch.emitUiFeedback,
                        isTestSms = dispatch.isTestSms,
                        testRequestId = dispatch.testRequestId,
                        completionDeferred = dispatch.completionDeferred
                    )
                    return
                }

                val readableReason = mapSmsResultCodeToReason(failCode)
                val retryPayload = RetryableSmsPayload(
                    entryId = dispatch.entryId,
                    targetEntryIds = dispatch.targetEntryIds,
                    customerId = dispatch.customerId,
                    customerName = dispatch.customerName,
                    phone = dispatch.phone,
                    message = dispatch.message,
                    isBn = dispatch.isBn,
                    label = dispatch.label
                )
                if (dispatch.targetEntryIds.isNotEmpty()) {
                    dispatch.targetEntryIds.forEach { eid -> failedPayloadsByEntryId[eid] = retryPayload }
                    updateEntriesSmsResultInDb(
                        context = context,
                        entryIds = dispatch.targetEntryIds,
                        status = SMS_STATUS_FAILED,
                        error = readableReason,
                        scheduleRetryOnFailure = !dispatch.isAutoRetry && !dispatch.isTestSms
                    )
                }
                if (dispatch.customerId.isNotBlank()) {
                    failedPayloadsByCustomerId[dispatch.customerId] = retryPayload
                }
                dispatch.completionDeferred?.complete(
                    SmsDispatchOutcome(
                        succeeded = false,
                        resultCode = failCode,
                        reason = readableReason,
                        simLabel = dispatch.simLabel
                    )
                )
                if (dispatch.isTestSms) {
                    _lastTestSmsResult.value = TestSmsResult(
                        requestId = dispatch.testRequestId,
                        phone = dispatch.phone,
                        simLabel = dispatch.simLabel,
                        subscriptionId = dispatch.subscriptionId,
                        isPending = false,
                        succeeded = false,
                        resultCode = failCode,
                        resultCodeName = formatSmsResultCodeName(failCode),
                        readableReason = readableReason,
                        partsCount = dispatch.totalParts
                    )
                } else if (dispatch.emitUiFeedback) {
                    _uiFeedback.value = NotificationUiFeedback.Error(
                        id = nextId(),
                        reason = if (dispatch.isBn) {
                            "SMS পাঠানো যায়নি: $readableReason"
                        } else {
                            "SMS failed: $readableReason"
                        },
                        isBn = dispatch.isBn,
                        fallbackPhone = dispatch.phone,
                        fallbackMessage = dispatch.message,
                        fallbackChannel = NotificationChannel.SMS,
                        retryEntryId = dispatch.entryId,
                        retryCustomerId = dispatch.customerId,
                        retryCustomerName = dispatch.customerName,
                        useBackgroundSmsRetry = true
                    )
                }
            }
        }
    }

    private fun updateEntrySmsStatusInDb(
        context: Context,
        entryId: String,
        status: String,
        error: String = "",
        sentAt: Long = System.currentTimeMillis(),
        scheduleRetryOnFailure: Boolean = false
    ) {
        if (entryId.isBlank()) return
        updateEntriesSmsResultInDb(
            context = context,
            entryIds = listOf(entryId),
            status = status,
            error = error,
            sentAt = sentAt,
            scheduleRetryOnFailure = scheduleRetryOnFailure
        )
    }

    private fun updateEntriesSmsResultInDb(
        context: Context,
        entryIds: List<String>,
        status: String,
        error: String = "",
        sentAt: Long = System.currentTimeMillis(),
        scheduleRetryOnFailure: Boolean = false
    ) {
        val cleanIds = entryIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return
        val appCtx = context.applicationContext
        serviceScope.launch {
            runCatching {
                val dao = AppDatabase.getDatabase(appCtx).ledgerDao()
                dao.updateLedgerEntriesSmsResult(cleanIds, status, error, sentAt)
                if (scheduleRetryOnFailure && status.equals(SMS_STATUS_FAILED, ignoreCase = true)) {
                    val minRetryCount = cleanIds.mapNotNull { dao.getLedgerEntryById(it)?.smsRetryCount }
                        .minOrNull() ?: 0
                    if (minRetryCount < KhataSmsRetryWorker.MAX_AUTO_RETRIES) {
                        KhataSmsRetryWorker.scheduleNextRetry(appCtx, minRetryCount)
                    }
                }
            }.onFailure { e ->
                Log.e(TAG, "Failed to update smsStatus=$status (error=$error) for entryIds=$cleanIds", e)
            }
        }
    }

    /**
     * Single unified Indian E.164 phone normalizer used across the Customer Card, Khata share links,
     * WhatsApp, dialer, and SMS dispatch:
     * - Strips spaces, hyphens, parentheses, leading '+', leading '0's, '91', '+91', '0091', '+91 0...'.
     * - Always returns "+91" + the last 10 digits when valid.
     * - Returns null if empty, fewer than 10 digits, or all zeroes.
     */
    fun normalizePhoneNumber(rawPhone: String?): String? {
        if (rawPhone.isNullOrBlank()) return null
        val digitsOnly = rawPhone.replace(Regex("[^0-9]"), "")
        if (digitsOnly.length < 10 || digitsOnly.all { it == '0' }) return null

        var working = digitsOnly.trimStart('0')
        if (working.length < 10) return null
        if (working.length > 10 && working.startsWith("91")) {
            working = working.substring(2).trimStart('0')
        }
        if (working.length < 10) return null

        val last10 = working.takeLast(10)
        if (last10.length != 10 || last10.all { it == '0' }) return null
        return "+91$last10"
    }

    /**
     * Formats any stored customer phone into unified E.164 (`+91XXXXXXXXXX`) for display on cards,
     * dialer links, and share actions, falling back to trimmed raw text if not a valid 10-digit number.
     */
    fun formatDisplayPhone(rawPhone: String?): String {
        val raw = rawPhone?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return normalizePhoneNumber(raw) ?: raw
    }

    /**
     * Formats currency amounts with strict 2 decimals (`1.0` -> `"1.00"`, `174.5` -> `"174.50"`),
     * matching the Khata screen using [com.example.utils.LedgerCalculator.formatMoney].
     */
    fun formatAmount(amount: Double): String {
        val safe = if (amount.isFinite()) amount.coerceAtLeast(0.0) else 0.0
        return com.example.utils.LedgerCalculator.formatMoney(safe)
    }

    /**
     * Formats item quantity cleanly (e.g. 2.0 -> "2", 0.5 -> "0.5", 1.25 -> "1.25").
     */
    fun formatQuantity(quantity: Double): String {
        val safe = if (quantity.isFinite()) quantity.coerceAtLeast(0.0) else 0.0
        val rounded = round(safe * 100.0).toLong()
        return when {
            rounded % 100L == 0L -> (rounded / 100L).toString()
            rounded % 10L == 0L -> String.format(Locale.US, "%.1f", rounded / 100.0)
            else -> String.format(Locale.US, "%.2f", rounded / 100.0)
        }
    }

    /**
     * Formats monthly interest rate percentage without trailing ".0" (e.g. 2.0 -> "2", 2.5 -> "2.5").
     */
    fun formatInterestRate(rate: Double): String {
        val safe = if (rate.isFinite()) rate.coerceAtLeast(0.0) else 0.0
        val rounded = round(safe * 100.0).toLong()
        return when {
            rounded % 100L == 0L -> (rounded / 100L).toString()
            rounded % 10L == 0L -> String.format(Locale.US, "%.1f", rounded / 100.0)
            else -> String.format(Locale.US, "%.2f", rounded / 100.0)
        }
    }

    /**
     * Estimates how many SMS segments a message uses (UCS-2 Unicode: 70 single / 67 multipart;
     * GSM-7 ASCII: 160 single / 153 multipart).
     */
    fun estimateSmsParts(message: String): Int {
        if (message.isEmpty()) return 0
        val isAsciiOnly = message.all { it.code in 0..127 }
        val singleLimit = if (isAsciiOnly) 160 else 70
        val multiSegment = if (isAsciiOnly) 153 else 67
        return if (message.length <= singleLimit) {
            1
        } else {
            (message.length + multiSegment - 1) / multiSegment
        }
    }

    /**
     * Properly capitalises each whitespace-separated word of a customer name
     * (e.g. "Amal kaka" -> "Amal Kaka"), while preserving non-Latin scripts like Bengali.
     */
    fun capitalizeCustomerName(rawName: String): String {
        val trimmed = rawName.trim()
        if (trimmed.isBlank()) return "গ্রাহক"
        return trimmed.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                }
            }
    }

    fun computeDueDateMillis(timestampMillis: Long, creditDays: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = timestampMillis
            add(Calendar.DAY_OF_YEAR, creditDays.coerceAtLeast(0))
        }.timeInMillis
    }

    fun formatPaymentModeLabel(paymentMode: String): String {
        return when (paymentMode.trim().uppercase(Locale.US)) {
            "UPI", "ONLINE" -> "UPI"
            "CASH", "" -> "Cash"
            "SPLIT" -> "Cash + UPI"
            "CARD" -> "Card"
            "BANK", "BANK_TRANSFER" -> "Bank"
            else -> paymentMode.trim()
        }
    }

    fun toNotificationItems(items: List<SaleItem>): List<NotificationItem> {
        return items.mapNotNull { item ->
            val label = item.productNameBn.trim().ifBlank { item.productNameEn.trim() }
            if (label.isBlank()) null else NotificationItem(name = label, quantity = item.quantity)
        }
    }

    fun resolveSaleKhataDeposit(sale: Sale): Double {
        if (sale.customerId.isBlank()) return 0.0
        if (sale.khataDeposit > AMOUNT_EPSILON) return sale.khataDeposit
        return 0.0
    }

    fun resolveSaleCashReceived(sale: Sale): Double {
        val netBill = (sale.finalAmount.takeIf { it > 0.0 } ?: sale.totalAmount).coerceAtLeast(0.0)
        val deposit = resolveSaleKhataDeposit(sale)
        if (deposit > AMOUNT_EPSILON) {
            return netBill + deposit
        }
        val isCredit = sale.paymentMode.equals("CREDIT", ignoreCase = true) || sale.dueAmount > AMOUNT_EPSILON
        return if (isCredit) {
            sale.receivedAmount.coerceAtLeast(0.0)
        } else {
            if (sale.receivedAmount > AMOUNT_EPSILON) sale.receivedAmount else netBill
        }
    }

    fun resolveSaleNewDue(sale: Sale, customerBalanceOverride: Double? = null): Double {
        if (customerBalanceOverride != null && customerBalanceOverride.isFinite()) {
            return customerBalanceOverride.coerceAtLeast(0.0)
        }
        val deposit = resolveSaleKhataDeposit(sale)
        return (sale.previousBalance + sale.dueAmount - deposit).coerceAtLeast(0.0)
    }

    /**
     * Builds the compact Short SMS (default ON in Settings):
     * - Store name
     * - Bengali "বাকি যোগ: ₹..." or "পেমেন্ট পেয়েছি: ₹..." with 2-decimal amount
     * - Total due ("মোট বকেয়া: ₹...") with 2-decimal amount
     * - Khata link only (no UPI line, no 2% interest sentence)
     * Uses 1 UCS-2 SMS part without link (~59 chars) or 2 UCS-2 SMS parts with link (~128 chars).
     */
    fun buildShortMessage(event: CustomerNotificationEvent): String {
        val safeShop = event.shopName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val safeNewTotalDue = if (event.newTotalDue.isFinite()) event.newTotalDue.coerceAtLeast(0.0) else 0.0

        val lines = mutableListOf<String>()
        lines.add(safeShop)

        when (event.type) {
            CustomerNotificationEventType.CREDIT_SALE -> {
                val safeBill = if (event.billAmount.isFinite()) event.billAmount.coerceAtLeast(0.0) else 0.0
                val safePaid = (if (event.paidNow.isFinite()) event.paidNow else 0.0).coerceIn(0.0, safeBill)
                val todayDue = (safeBill - safePaid).coerceAtLeast(0.0)
                lines.add("বাকি যোগ: ₹${formatAmount(todayDue)}")
            }

            CustomerNotificationEventType.MANUAL_DEBIT -> {
                val safeAmount = if (event.amount.isFinite()) event.amount.coerceAtLeast(0.0) else 0.0
                lines.add("বাকি যোগ: ₹${formatAmount(safeAmount)}")
            }

            CustomerNotificationEventType.PAYMENT_RECEIVED -> {
                val safeAmount = if (event.amount.isFinite()) event.amount.coerceAtLeast(0.0) else 0.0
                lines.add("পেমেন্ট পেয়েছি: ₹${formatAmount(safeAmount)}")
            }

            CustomerNotificationEventType.CASH_SALE_WITH_KHATA_EFFECT -> {
                val safeBill = if (event.billAmount.isFinite()) event.billAmount.coerceAtLeast(0.0) else 0.0
                val safeDeposit = if (event.khataDeposit.isFinite()) event.khataDeposit.coerceAtLeast(0.0) else 0.0
                val shownPaid = if (safeDeposit > AMOUNT_EPSILON) safeDeposit else safeBill
                lines.add("পেমেন্ট পেয়েছি: ₹${formatAmount(shownPaid)}")
            }

            CustomerNotificationEventType.MANUAL_CREDIT -> {
                val safeAmount = if (event.amount.isFinite()) event.amount.coerceAtLeast(0.0) else 0.0
                lines.add("পেমেন্ট পেয়েছি: ₹${formatAmount(safeAmount)}")
            }

            CustomerNotificationEventType.BALANCE_REMINDER -> {
                // Balance reminder shows store name, মোট বকেয়া, and Khata link
            }
        }

        lines.add("মোট বকেয়া: ₹${formatAmount(safeNewTotalDue)}")

        val cleanShareToken = event.shareToken?.trim().orEmpty().takeIf { token ->
            KhataLinkHelper.isValidShareToken(token)
        }
        val khataUrl = cleanShareToken?.let { KhataLinkHelper.buildWebKhataUrl(it) }
        if (!khataUrl.isNullOrBlank()) {
            lines.add(khataUrl)
        }

        return lines.joinToString("\n")
    }

    /**
     * Builds the unified Bengali-first notification message for any Khata / receipt event.
     * When [shortSms] is true, delegates to [buildShortMessage]; otherwise builds the Full message.
     * All amounts are formatted with 2 decimals (`₹1.00`, `₹174.50`).
     */
    fun buildMessage(
        event: CustomerNotificationEvent,
        shortSms: Boolean = false
    ): String {
        if (shortSms) {
            return buildShortMessage(event)
        }
        val safeShop = event.shopName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val safeCustomer = capitalizeCustomerName(event.customerName)
        val safeNewTotalDue = if (event.newTotalDue.isFinite()) event.newTotalDue.coerceAtLeast(0.0) else 0.0
        val safePreviousDue = if (event.previousDue.isFinite()) event.previousDue.coerceAtLeast(0.0) else 0.0
        val safeCreditDays = event.creditDays.coerceAtLeast(0)
        val safeRate = if (event.monthlyInterestRate.isFinite()) event.monthlyInterestRate.coerceAtLeast(0.0) else 0.0

        val dateFmt = SimpleDateFormat("dd/MM/yy", Locale.US)
        val eventDateStr = dateFmt.format(Date(event.timestampMillis))
        val dueDateStr = dateFmt.format(Date(computeDueDateMillis(event.timestampMillis, safeCreditDays)))

        val lines = mutableListOf<String>()
        lines.add(safeShop)
        lines.add("নমস্কার $safeCustomer ($eventDateStr),")
        lines.add("")

        when (event.type) {
            CustomerNotificationEventType.CREDIT_SALE -> {
                val safeBill = if (event.billAmount.isFinite()) event.billAmount.coerceAtLeast(0.0) else 0.0
                val safePaid = (if (event.paidNow.isFinite()) event.paidNow else 0.0).coerceIn(0.0, safeBill)
                val todayDue = (safeBill - safePaid).coerceAtLeast(0.0)

                lines.add("আজকের বিল: ₹${formatAmount(safeBill)}")
                lines.add("জমা: ₹${formatAmount(safePaid)}")
                lines.add("আজকের বাকি: ₹${formatAmount(todayDue)}")

                val cleanItems = event.items.mapNotNull { item ->
                    val name = item.name.trim()
                    if (name.isBlank()) null else NotificationItem(name, item.quantity)
                }
                if (cleanItems.isNotEmpty()) {
                    val shown = cleanItems.take(3).joinToString(", ") { item ->
                        "${item.name} ×${formatQuantity(item.quantity)}"
                    }
                    val extraCount = (cleanItems.size - 3).coerceAtLeast(0)
                    val suffix = if (extraCount > 0) ", + আরও $extraCount টি" else ""
                    lines.add("আইটেম: $shown$suffix")
                }
            }

            CustomerNotificationEventType.CASH_SALE_WITH_KHATA_EFFECT -> {
                val safeBill = if (event.billAmount.isFinite()) event.billAmount.coerceAtLeast(0.0) else 0.0
                val safeDeposit = if (event.khataDeposit.isFinite()) event.khataDeposit.coerceAtLeast(0.0) else 0.0
                val rawReceived = if (event.cashReceived.isFinite()) event.cashReceived.coerceAtLeast(0.0) else 0.0
                val reconciledCashReceived = if (safeDeposit > AMOUNT_EPSILON) {
                    safeBill + safeDeposit
                } else {
                    if (rawReceived > AMOUNT_EPSILON) rawReceived else safeBill
                }

                lines.add("আজকের বিল: ₹${formatAmount(safeBill)}")
                lines.add("নগদ পেয়েছি: ₹${formatAmount(reconciledCashReceived)}")
                if (safeDeposit > AMOUNT_EPSILON) {
                    lines.add("খাতায় জমা: ₹${formatAmount(safeDeposit)}")
                }
                if (safePreviousDue > AMOUNT_EPSILON) {
                    lines.add("আগের বকেয়া: ₹${formatAmount(safePreviousDue)}")
                }
            }

            CustomerNotificationEventType.PAYMENT_RECEIVED -> {
                val safeAmount = if (event.amount.isFinite()) event.amount.coerceAtLeast(0.0) else 0.0
                val modeLabel = formatPaymentModeLabel(event.paymentMode)
                lines.add("পেমেন্ট পেয়েছি: ₹${formatAmount(safeAmount)} ($modeLabel)")
                if (safePreviousDue > AMOUNT_EPSILON) {
                    lines.add("আগের বকেয়া: ₹${formatAmount(safePreviousDue)}")
                }
            }

            CustomerNotificationEventType.MANUAL_DEBIT -> {
                val safeAmount = if (event.amount.isFinite()) event.amount.coerceAtLeast(0.0) else 0.0
                val cleanNote = event.note.trim()
                lines.add("বাকি যোগ হয়েছে: ₹${formatAmount(safeAmount)}")
                if (cleanNote.isNotBlank()) {
                    lines.add("নোট: $cleanNote")
                }
                if (safePreviousDue > AMOUNT_EPSILON) {
                    lines.add("আগের বকেয়া: ₹${formatAmount(safePreviousDue)}")
                }
            }

            CustomerNotificationEventType.MANUAL_CREDIT -> {
                val safeAmount = if (event.amount.isFinite()) event.amount.coerceAtLeast(0.0) else 0.0
                val cleanNote = event.note.trim()
                lines.add("জমা/সমন্বয়: ₹${formatAmount(safeAmount)}")
                if (cleanNote.isNotBlank()) {
                    lines.add("নোট: $cleanNote")
                }
                if (safePreviousDue > AMOUNT_EPSILON) {
                    lines.add("আগের বকেয়া: ₹${formatAmount(safePreviousDue)}")
                }
            }

            CustomerNotificationEventType.BALANCE_REMINDER -> {
                // Direct balance summary; মোট বকেয়া is appended immediately below.
            }
        }

        lines.add("মোট বকেয়া: ₹${formatAmount(safeNewTotalDue)}")

        if (safeNewTotalDue > AMOUNT_EPSILON) {
            val dueDateLine = if (safeRate > 0.0) {
                "পরিশোধের শেষ তারিখ: $dueDateStr ($safeCreditDays দিন পর মাসিক ${formatInterestRate(safeRate)}% বিলম্ব সুদ)"
            } else {
                "পরিশোধের শেষ তারিখ: $dueDateStr"
            }
            lines.add(dueDateLine)
        }

        val cleanUpiVpa = UpiQrUrlBuilder.sanitizeValidUpiVpa(event.upiVpa)
        val cleanShareToken = event.shareToken?.trim().orEmpty().takeIf { token ->
            KhataLinkHelper.isValidShareToken(token)
        }
        val khataUrl = cleanShareToken?.let { KhataLinkHelper.buildWebKhataUrl(it) }

        val paymentLines = mutableListOf<String>()
        if (safeNewTotalDue > AMOUNT_EPSILON && cleanUpiVpa.isNotBlank()) {
            paymentLines.add("💳 UPI ID: $cleanUpiVpa")
        }
        if (!khataUrl.isNullOrBlank()) {
            paymentLines.add("🔗 খাতা ও পেমেন্ট: $khataUrl")
        }
        if (paymentLines.isNotEmpty()) {
            lines.add("")
            lines.addAll(paymentLines)
        }

        lines.add("")
        lines.add("ধন্যবাদ!")

        return lines.joinToString("\n")
    }

    /**
     * Constructs the appropriate [CustomerNotificationEvent] for a [Sale], or returns null
     * when the sale is a walk-in with no Khata involvement.
     */
    fun buildEventForSale(
        context: Context,
        sale: Sale,
        items: List<SaleItem>,
        customer: Customer? = null,
        customerBalanceOverride: Double? = null,
        shareTokenOverride: String? = null
    ): CustomerNotificationEvent? {
        val profile = StoreInfoManager.getReceiptStoreProfile(context)
        val shopName = profile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val (creditDays, monthlyRate) = KhataUtils.resolveEffectiveCreditTerms(context, customer)
        val resolvedToken = shareTokenOverride?.trim()?.takeIf { KhataLinkHelper.isValidShareToken(it) }
            ?: customer?.shareToken?.trim()?.takeIf { KhataLinkHelper.isValidShareToken(it) }
        return buildEventForSalePure(
            sale = sale,
            items = items,
            customer = customer,
            shopName = shopName,
            upiVpa = profile.upiVpa,
            creditDays = creditDays,
            monthlyInterestRate = monthlyRate,
            customerBalanceOverride = customerBalanceOverride,
            shareTokenOverride = resolvedToken
        )
    }

    /**
     * Pure JVM-testable builder that maps a [Sale] to a [CustomerNotificationEvent]
     * (CREDIT_SALE or CASH_SALE_WITH_KHATA_EFFECT), or null for a walk-in with no Khata effect.
     */
    fun buildEventForSalePure(
        sale: Sale,
        items: List<SaleItem>,
        customer: Customer? = null,
        shopName: String = BengaliReceiptTranslator.STORE_NAME_EN,
        upiVpa: String = "",
        creditDays: Int = KhataUtils.DEFAULT_GLOBAL_GRACE_DAYS,
        monthlyInterestRate: Double = KhataUtils.DEFAULT_GLOBAL_INTEREST_RATE,
        customerBalanceOverride: Double? = null,
        shareTokenOverride: String? = null
    ): CustomerNotificationEvent? {
        val hasCustomer = sale.customerId.isNotBlank() || customer != null
        val isCredit = sale.paymentMode.equals("CREDIT", ignoreCase = true) || sale.dueAmount > AMOUNT_EPSILON
        val khataDeposit = resolveSaleKhataDeposit(sale)
        val previousDue = sale.previousBalance.coerceAtLeast(0.0)
        val newDue = resolveSaleNewDue(sale, customerBalanceOverride)

        if (!hasCustomer && !isCredit && khataDeposit <= AMOUNT_EPSILON && previousDue <= AMOUNT_EPSILON && newDue <= AMOUNT_EPSILON) {
            return null
        }

        val resolvedName = customer?.name?.trim()?.takeIf { it.isNotBlank() } ?: sale.customerName
        val netBill = (sale.finalAmount.takeIf { it > 0.0 } ?: sale.totalAmount).coerceAtLeast(0.0)
        val resolvedToken = shareTokenOverride?.trim()?.takeIf { KhataLinkHelper.isValidShareToken(it) }
            ?: customer?.shareToken?.trim()?.takeIf { KhataLinkHelper.isValidShareToken(it) }

        return if (isCredit) {
            val paidNow = sale.receivedAmount.coerceIn(0.0, netBill)
            CustomerNotificationEvent(
                type = CustomerNotificationEventType.CREDIT_SALE,
                shopName = shopName,
                customerName = resolvedName,
                timestampMillis = sale.datetime,
                newTotalDue = newDue,
                previousDue = previousDue,
                billAmount = netBill,
                paidNow = paidNow,
                items = toNotificationItems(items),
                creditDays = creditDays,
                monthlyInterestRate = monthlyInterestRate,
                upiVpa = upiVpa,
                shareToken = resolvedToken
            )
        } else {
            val cashReceived = resolveSaleCashReceived(sale)
            CustomerNotificationEvent(
                type = CustomerNotificationEventType.CASH_SALE_WITH_KHATA_EFFECT,
                shopName = shopName,
                customerName = resolvedName,
                timestampMillis = sale.datetime,
                newTotalDue = newDue,
                previousDue = previousDue,
                billAmount = netBill,
                cashReceived = cashReceived,
                khataDeposit = khataDeposit,
                creditDays = creditDays,
                monthlyInterestRate = monthlyInterestRate,
                upiVpa = upiVpa,
                shareToken = resolvedToken
            )
        }
    }

    fun buildEventForKhataEntry(
        context: Context,
        type: CustomerNotificationEventType,
        customer: Customer,
        amount: Double,
        previousDue: Double,
        newTotalDue: Double,
        paymentMode: String = "CASH",
        note: String = "",
        timestampMillis: Long = System.currentTimeMillis(),
        shareTokenOverride: String? = null
    ): CustomerNotificationEvent {
        val profile = StoreInfoManager.getReceiptStoreProfile(context)
        val shopName = profile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val (creditDays, monthlyRate) = KhataUtils.resolveEffectiveCreditTerms(context, customer)
        val resolvedToken = shareTokenOverride?.trim()?.takeIf { KhataLinkHelper.isValidShareToken(it) }
            ?: customer.shareToken.trim().takeIf { KhataLinkHelper.isValidShareToken(it) }

        return CustomerNotificationEvent(
            type = type,
            shopName = shopName,
            customerName = customer.name,
            timestampMillis = timestampMillis,
            newTotalDue = newTotalDue.coerceAtLeast(0.0),
            previousDue = previousDue.coerceAtLeast(0.0),
            amount = amount.coerceAtLeast(0.0),
            paymentMode = paymentMode,
            note = note,
            creditDays = creditDays,
            monthlyInterestRate = monthlyRate,
            upiVpa = profile.upiVpa,
            shareToken = resolvedToken
        )
    }

    fun buildTestMessage(
        shopName: String,
        upiVpa: String = "",
        creditDays: Int = KhataUtils.DEFAULT_GLOBAL_GRACE_DAYS,
        monthlyInterestRate: Double = KhataUtils.DEFAULT_GLOBAL_INTEREST_RATE,
        shareToken: String? = "sampleKhataPreviewToken000000000001",
        timestampMillis: Long = System.currentTimeMillis(),
        shortSms: Boolean = false
    ): String {
        return buildMessage(
            event = CustomerNotificationEvent(
                type = CustomerNotificationEventType.CREDIT_SALE,
                shopName = shopName,
                customerName = "Amal Kaka",
                timestampMillis = timestampMillis,
                billAmount = 500.0,
                paidNow = 100.0,
                newTotalDue = 1200.0,
                items = listOf(
                    NotificationItem("চাল", 2.0),
                    NotificationItem("সরষের তেল", 1.0),
                    NotificationItem("চিনি", 1.5),
                    NotificationItem("বিস্কুট", 2.0)
                ),
                creditDays = creditDays,
                monthlyInterestRate = monthlyInterestRate,
                upiVpa = upiVpa,
                shareToken = shareToken
            ),
            shortSms = shortSms
        )
    }

    /**
     * Decides whether a post-checkout Khata SMS applies for a sale.
     */
    fun shouldPromptAfterSale(
        sale: Sale,
        customer: Customer?,
        askToggleEnabled: Boolean
    ): Boolean {
        if (!askToggleEnabled || customer == null || sale.customerId.isBlank()) return false
        if (customer.dontSendSms) return false
        if (normalizePhoneNumber(customer.phone) == null) return false
        val khataDeposit = resolveSaleKhataDeposit(sale)
        return sale.dueAmount > AMOUNT_EPSILON || khataDeposit > AMOUNT_EPSILON
    }

    /**
     * Decides whether a post-Khata-entry SMS applies.
     */
    fun shouldPromptAfterKhataChange(
        customer: Customer?,
        previousDue: Double,
        newDue: Double,
        askToggleEnabled: Boolean
    ): Boolean {
        if (!askToggleEnabled || customer == null) return false
        if (customer.dontSendSms) return false
        if (normalizePhoneNumber(customer.phone) == null) return false
        return abs(newDue - previousDue) > AMOUNT_EPSILON
    }

    /**
     * Main entry point after a Khata entry (credit added / payment received / adjustment / claim approval)
     * or POS credit sale is saved on THIS device.
     *
     * Rules:
     * 1. Never resends if [entryId] was already dispatched on this device (duplicate prevention).
     * 2. Skips silently when the customer has "Don't send SMS to this customer" enabled.
     * 3. Skips with a small notice snackbar (never a dialog) when the customer has no valid phone number.
     * 4. When "Auto-send SMS" is ON (default) and `SEND_SMS` permission is granted:
     *    sends directly in the background using `SmsManager.sendMultipartTextMessage` with `divideMessage`.
     * 5. Falls back to the old "Send SMS to <name>?" dialog ONLY if the user turned "Auto-send SMS" OFF
     *    in Settings or while `SEND_SMS` permission is missing.
     */
    fun dispatchPostEntrySms(
        context: Context,
        customer: Customer,
        event: CustomerNotificationEvent,
        entryId: String? = null,
        isBn: Boolean = true,
        label: String = "KhataEntryAutoSms"
    ): NotificationSendResult {
        val cleanEntryId = entryId?.trim()?.takeIf { it.isNotEmpty() }

        // 1. Duplicate check: never send twice for the same entry
        if (cleanEntryId != null && StorePreferences.hasEntrySmsBeenDispatched(context, cleanEntryId)) {
            Log.d(TAG, "[$label] Skipping duplicate SMS dispatch for entryId=$cleanEntryId")
            return NotificationSendResult.Skipped("Duplicate entry $cleanEntryId")
        }

        // 2. Per-customer opt-out ("Don't send SMS to this customer")
        if (customer.dontSendSms || StorePreferences.isCustomerSmsDisabled(context, customer.id)) {
            Log.i(TAG, "[$label] Skipping SMS for ${customer.name}: per-customer SMS disabled")
            if (cleanEntryId != null) {
                StorePreferences.markEntrySmsDispatched(context, cleanEntryId)
                updateEntrySmsStatusInDb(context, cleanEntryId, SMS_STATUS_SKIPPED)
            }
            return NotificationSendResult.Skipped("Customer opted out of SMS")
        }

        val displayName = capitalizeCustomerName(customer.name)

        // 3. Silent skip (small notice snackbar, NEVER a dialog) when customer has no valid phone
        val normalizedPhone = normalizePhoneNumber(customer.phone)
        if (normalizedPhone == null) {
            Log.i(TAG, "[$label] Skipping SMS for $displayName: no valid phone ('${customer.phone}')")
            if (cleanEntryId != null) {
                StorePreferences.markEntrySmsDispatched(context, cleanEntryId)
                updateEntrySmsStatusInDb(context, cleanEntryId, SMS_STATUS_SKIPPED)
            }
            val skipNotice = if (isBn) {
                "SMS পাঠানো হয়নি — $displayName-এর সঠিক ফোন নম্বর নেই"
            } else {
                "SMS skipped – no valid phone for $displayName"
            }
            _uiFeedback.value = NotificationUiFeedback.Info(
                id = nextId(),
                message = skipNotice,
                isBn = isBn
            )
            return NotificationSendResult.Skipped(skipNotice)
        }

        val shortSms = StorePreferences.isShortKhataSmsEnabled(context)
        val message = buildMessage(event, shortSms = shortSms)
        val autoSendEnabled = StorePreferences.isAutoSendKhataSmsEnabled(context)
        val hasPerm = hasSendSmsPermission(context)

        if (cleanEntryId != null) {
            StorePreferences.markEntrySmsDispatched(context, cleanEntryId)
        }

        // 4. Default behavior: Auto-send ON + SEND_SMS permission granted -> background SmsManager
        if (autoSendEnabled && hasPerm) {
            return sendBackgroundSms(
                context = context,
                customerId = customer.id,
                customerName = displayName,
                normalizedPhone = normalizedPhone,
                message = message,
                entryId = cleanEntryId,
                isBn = isBn,
                label = label
            )
        }

        // 5. Fallback to the old popup ONLY when Auto-send is turned OFF or while SEND_SMS permission is missing
        Log.i(TAG, "[$label] Falling back to confirmation popup (autoSend=$autoSendEnabled, hasPerm=$hasPerm)")
        _pendingPrompt.value = PendingNotificationPrompt(
            id = nextId(),
            customerName = displayName,
            phone = normalizedPhone,
            message = message,
            eventType = event.type,
            isBn = isBn,
            label = label,
            entryId = cleanEntryId
        )
        return NotificationSendResult.Launched(normalizedPhone, NotificationChannel.SMS)
    }

    /**
     * Sends an SMS directly in the background using [SmsManager.sendMultipartTextMessage]
     * and [SmsManager.divideMessage] so Bengali/Unicode text is split and delivered properly.
     */
    fun sendBackgroundSms(
        context: Context,
        customerId: String,
        customerName: String,
        normalizedPhone: String,
        message: String,
        entryId: String? = null,
        isBn: Boolean = true,
        label: String = "BackgroundSms",
        targetEntryIds: List<String> = listOfNotNull(entryId?.takeIf { it.isNotBlank() })
    ): NotificationSendResult {
        return sendBackgroundSmsInternal(
            context = context,
            customerId = customerId,
            customerName = customerName,
            normalizedPhone = normalizedPhone,
            message = message,
            targetEntryIds = targetEntryIds,
            isBn = isBn,
            label = label
        )
    }

    private fun sendBackgroundSmsInternal(
        context: Context,
        customerId: String,
        customerName: String,
        normalizedPhone: String,
        message: String,
        targetEntryIds: List<String> = emptyList(),
        isBn: Boolean = true,
        label: String = "BackgroundSms",
        forcedSubId: Int? = null,
        hasTriedFallbackSim: Boolean = false,
        isAutoRetry: Boolean = false,
        emitUiFeedback: Boolean = true,
        isTestSms: Boolean = false,
        testRequestId: Int = -1,
        completionDeferred: CompletableDeferred<SmsDispatchOutcome>? = null
    ): NotificationSendResult {
        val displayName = capitalizeCustomerName(customerName)
        val e164Phone = normalizePhoneNumber(normalizedPhone)
        val cleanTargetIds = targetEntryIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val primaryEntryId = cleanTargetIds.firstOrNull()

        if (e164Phone == null) {
            val reason = "Invalid phone number"
            completionDeferred?.complete(SmsDispatchOutcome(false, SmsManager.RESULT_ERROR_GENERIC_FAILURE, reason, ""))
            if (isTestSms) {
                _lastTestSmsResult.value = TestSmsResult(
                    requestId = testRequestId,
                    phone = normalizedPhone,
                    simLabel = "N/A",
                    subscriptionId = -1,
                    isPending = false,
                    succeeded = false,
                    resultCode = -99,
                    resultCodeName = "INVALID_PHONE",
                    readableReason = reason
                )
            }
            return NotificationSendResult.InvalidPhone(normalizedPhone, reason)
        }

        if (!hasSendSmsPermission(context)) {
            if (cleanTargetIds.isNotEmpty()) {
                updateEntriesSmsResultInDb(
                    context = context,
                    entryIds = cleanTargetIds,
                    status = SMS_STATUS_FAILED,
                    error = ERROR_MISSING_PERMISSION,
                    scheduleRetryOnFailure = false
                )
            }
            completionDeferred?.complete(
                SmsDispatchOutcome(false, -2, ERROR_MISSING_PERMISSION, "N/A")
            )
            if (isTestSms) {
                _lastTestSmsResult.value = TestSmsResult(
                    requestId = testRequestId,
                    phone = e164Phone,
                    simLabel = "N/A",
                    subscriptionId = -1,
                    isPending = false,
                    succeeded = false,
                    resultCode = -2,
                    resultCodeName = "MISSING_PERMISSION",
                    readableReason = ERROR_MISSING_PERMISSION
                )
            } else if (emitUiFeedback) {
                _uiFeedback.value = NotificationUiFeedback.Error(
                    id = nextId(),
                    reason = if (isBn) "SMS ব্যর্থ: $ERROR_MISSING_PERMISSION" else "SMS failed: $ERROR_MISSING_PERMISSION",
                    isBn = isBn,
                    fallbackPhone = e164Phone,
                    fallbackMessage = message,
                    fallbackChannel = NotificationChannel.SMS,
                    retryEntryId = primaryEntryId,
                    retryCustomerId = customerId,
                    retryCustomerName = displayName,
                    useBackgroundSmsRetry = false
                )
            }
            return NotificationSendResult.LaunchFailed(NotificationChannel.SMS, e164Phone, ERROR_MISSING_PERMISSION)
        }

        if (isAirplaneModeOn(context)) {
            if (cleanTargetIds.isNotEmpty()) {
                updateEntriesSmsResultInDb(
                    context = context,
                    entryIds = cleanTargetIds,
                    status = SMS_STATUS_FAILED,
                    error = ERROR_RADIO_OFF,
                    scheduleRetryOnFailure = !isAutoRetry && !isTestSms
                )
            }
            completionDeferred?.complete(
                SmsDispatchOutcome(false, SmsManager.RESULT_ERROR_RADIO_OFF, ERROR_RADIO_OFF, "Airplane Mode")
            )
            if (isTestSms) {
                _lastTestSmsResult.value = TestSmsResult(
                    requestId = testRequestId,
                    phone = e164Phone,
                    simLabel = "Airplane Mode",
                    subscriptionId = -1,
                    isPending = false,
                    succeeded = false,
                    resultCode = SmsManager.RESULT_ERROR_RADIO_OFF,
                    resultCodeName = formatSmsResultCodeName(SmsManager.RESULT_ERROR_RADIO_OFF),
                    readableReason = ERROR_RADIO_OFF
                )
            } else if (emitUiFeedback) {
                _uiFeedback.value = NotificationUiFeedback.Error(
                    id = nextId(),
                    reason = if (isBn) "SMS ব্যর্থ: $ERROR_RADIO_OFF" else "SMS failed: $ERROR_RADIO_OFF",
                    isBn = isBn,
                    fallbackPhone = e164Phone,
                    fallbackMessage = message,
                    fallbackChannel = NotificationChannel.SMS,
                    retryEntryId = primaryEntryId,
                    retryCustomerId = customerId,
                    retryCustomerName = displayName,
                    useBackgroundSmsRetry = true
                )
            }
            return NotificationSendResult.LaunchFailed(NotificationChannel.SMS, e164Phone, ERROR_RADIO_OFF)
        }

        val simTarget = resolveSmsTarget(context, forcedSubId = forcedSubId, alreadyTriedFallback = hasTriedFallbackSim)

        return try {
            ensureSmsResultReceiverRegistered(context)
            val smsManager = simTarget.smsManager
            val parts = smsManager.divideMessage(message)
            val partCount = parts.size.coerceAtLeast(1)
            val dispatchId = nextId()

            if (cleanTargetIds.isNotEmpty()) {
                updateEntriesSmsResultInDb(
                    context = context,
                    entryIds = cleanTargetIds,
                    status = SMS_STATUS_SENDING,
                    error = "",
                    scheduleRetryOnFailure = false
                )
            }

            if (isTestSms) {
                _lastTestSmsResult.value = TestSmsResult(
                    requestId = testRequestId,
                    phone = e164Phone,
                    simLabel = simTarget.displayLabel,
                    subscriptionId = simTarget.subscriptionId,
                    isPending = true,
                    partsCount = partCount
                )
            }

            inFlightDispatches[dispatchId] = InFlightMultipartDispatch(
                dispatchId = dispatchId,
                entryId = primaryEntryId,
                targetEntryIds = cleanTargetIds,
                customerId = customerId,
                customerName = displayName,
                phone = e164Phone,
                message = message,
                totalParts = partCount,
                isBn = isBn,
                label = label,
                subscriptionId = simTarget.subscriptionId,
                simLabel = simTarget.displayLabel,
                fallbackSubscriptionId = simTarget.fallbackSubscriptionId,
                fallbackSimLabel = simTarget.fallbackDisplayLabel,
                hasTriedFallbackSim = hasTriedFallbackSim || simTarget.fallbackSubscriptionId == null,
                isAutoRetry = isAutoRetry,
                emitUiFeedback = emitUiFeedback,
                isTestSms = isTestSms,
                testRequestId = testRequestId,
                completionDeferred = completionDeferred
            )

            val appCtx = context.applicationContext
            val sentIntents = ArrayList<PendingIntent>(partCount)
            val deliveryIntents = ArrayList<PendingIntent>(partCount)
            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            for (i in 0 until partCount) {
                val sentIntent = Intent(ACTION_KHATA_SMS_SENT).apply {
                    setPackage(appCtx.packageName)
                    putExtra(EXTRA_DISPATCH_ID, dispatchId)
                    putExtra(EXTRA_PART_INDEX, i)
                    putExtra(EXTRA_PART_COUNT, partCount)
                    putExtra(EXTRA_ENTRY_ID, primaryEntryId ?: "")
                    putExtra(EXTRA_CUSTOMER_ID, customerId)
                    putExtra(EXTRA_CUSTOMER_NAME, displayName)
                    putExtra(EXTRA_PHONE, e164Phone)
                    putExtra(EXTRA_IS_BN, isBn)
                }
                val deliveryIntent = Intent(ACTION_KHATA_SMS_DELIVERED).apply {
                    setPackage(appCtx.packageName)
                    putExtra(EXTRA_DISPATCH_ID, dispatchId)
                    putExtra(EXTRA_PART_INDEX, i)
                    putExtra(EXTRA_PART_COUNT, partCount)
                    putExtra(EXTRA_ENTRY_ID, primaryEntryId ?: "")
                    putExtra(EXTRA_CUSTOMER_ID, customerId)
                    putExtra(EXTRA_CUSTOMER_NAME, displayName)
                }
                sentIntents.add(
                    PendingIntent.getBroadcast(
                        appCtx,
                        dispatchId * 10 + i,
                        sentIntent,
                        piFlags
                    )
                )
                deliveryIntents.add(
                    PendingIntent.getBroadcast(
                        appCtx,
                        dispatchId * 10 + i + 100_000,
                        deliveryIntent,
                        piFlags
                    )
                )
            }

            Log.i(
                TAG,
                "[$label] Sending background multipart SMS to $displayName ($e164Phone) via ${simTarget.displayLabel}: parts=$partCount, len=${message.length}"
            )
            smsManager.sendMultipartTextMessage(
                e164Phone,
                null,
                parts,
                sentIntents,
                deliveryIntents
            )
            NotificationSendResult.SentInBackground(e164Phone, partCount)
        } catch (e: SecurityException) {
            Log.e(TAG, "[$label] SecurityException in sendMultipartTextMessage for $displayName ($e164Phone)", e)
            if (cleanTargetIds.isNotEmpty()) {
                updateEntriesSmsResultInDb(context, cleanTargetIds, SMS_STATUS_FAILED, ERROR_MISSING_PERMISSION, scheduleRetryOnFailure = false)
            }
            completionDeferred?.complete(SmsDispatchOutcome(false, -2, ERROR_MISSING_PERMISSION, simTarget.displayLabel))
            if (isTestSms) {
                _lastTestSmsResult.value = TestSmsResult(
                    requestId = testRequestId,
                    phone = e164Phone,
                    simLabel = simTarget.displayLabel,
                    subscriptionId = simTarget.subscriptionId,
                    isPending = false,
                    succeeded = false,
                    resultCode = -2,
                    resultCodeName = "SECURITY_EXCEPTION",
                    readableReason = ERROR_MISSING_PERMISSION
                )
            } else if (emitUiFeedback) {
                _uiFeedback.value = NotificationUiFeedback.Error(
                    id = nextId(),
                    reason = if (isBn) "SMS ব্যর্থ: $ERROR_MISSING_PERMISSION" else "SMS failed: $ERROR_MISSING_PERMISSION",
                    isBn = isBn,
                    fallbackPhone = e164Phone,
                    fallbackMessage = message,
                    fallbackChannel = NotificationChannel.SMS,
                    retryEntryId = primaryEntryId,
                    retryCustomerId = customerId,
                    retryCustomerName = displayName,
                    useBackgroundSmsRetry = false
                )
            }
            NotificationSendResult.LaunchFailed(NotificationChannel.SMS, e164Phone, ERROR_MISSING_PERMISSION)
        } catch (e: Exception) {
            val isNoSim = (e.message ?: "").contains("sim", ignoreCase = true) ||
                (e.message ?: "").contains("subscription", ignoreCase = true)
            val mappedReason = if (isNoSim) ERROR_NO_SIM else ERROR_GENERIC_FAILURE
            Log.e(TAG, "[$label] Exception in sendMultipartTextMessage for $displayName ($e164Phone): $mappedReason", e)
            val retryPayload = RetryableSmsPayload(
                entryId = primaryEntryId,
                targetEntryIds = cleanTargetIds,
                customerId = customerId,
                customerName = displayName,
                phone = e164Phone,
                message = message,
                isBn = isBn,
                label = label
            )
            if (cleanTargetIds.isNotEmpty()) {
                cleanTargetIds.forEach { failedPayloadsByEntryId[it] = retryPayload }
                updateEntriesSmsResultInDb(
                    context = context,
                    entryIds = cleanTargetIds,
                    status = SMS_STATUS_FAILED,
                    error = mappedReason,
                    scheduleRetryOnFailure = !isAutoRetry && !isTestSms
                )
            }
            if (customerId.isNotBlank()) {
                failedPayloadsByCustomerId[customerId] = retryPayload
            }
            completionDeferred?.complete(SmsDispatchOutcome(false, SmsManager.RESULT_ERROR_GENERIC_FAILURE, mappedReason, simTarget.displayLabel))
            if (isTestSms) {
                _lastTestSmsResult.value = TestSmsResult(
                    requestId = testRequestId,
                    phone = e164Phone,
                    simLabel = simTarget.displayLabel,
                    subscriptionId = simTarget.subscriptionId,
                    isPending = false,
                    succeeded = false,
                    resultCode = SmsManager.RESULT_ERROR_GENERIC_FAILURE,
                    resultCodeName = "EXCEPTION_${e.javaClass.simpleName}",
                    readableReason = mappedReason
                )
            } else if (emitUiFeedback) {
                _uiFeedback.value = NotificationUiFeedback.Error(
                    id = nextId(),
                    reason = if (isBn) "SMS ব্যর্থ: $mappedReason" else "SMS failed: $mappedReason",
                    isBn = isBn,
                    fallbackPhone = e164Phone,
                    fallbackMessage = message,
                    fallbackChannel = NotificationChannel.SMS,
                    retryEntryId = primaryEntryId,
                    retryCustomerId = customerId,
                    retryCustomerName = displayName,
                    useBackgroundSmsRetry = true
                )
            }
            NotificationSendResult.LaunchFailed(NotificationChannel.SMS, e164Phone, mappedReason)
        }
    }

    /**
     * Pure builder for a single combined Khata update SMS carrying the customer's CURRENT total due
     * (used by "Retry all failed" and WorkManager auto-retries so we never send stale old balances).
     */
    fun buildCombinedRetryMessagePure(
        shopName: String,
        customerName: String,
        currentTotalDue: Double,
        shareToken: String?,
        upiVpa: String = "",
        creditDays: Int = KhataUtils.DEFAULT_GLOBAL_GRACE_DAYS,
        monthlyInterestRate: Double = KhataUtils.DEFAULT_GLOBAL_INTEREST_RATE,
        shortSms: Boolean = true,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val safeDue = if (currentTotalDue.isFinite()) currentTotalDue.coerceAtLeast(0.0) else 0.0
        val event = CustomerNotificationEvent(
            type = CustomerNotificationEventType.BALANCE_REMINDER,
            shopName = shopName,
            customerName = customerName,
            timestampMillis = timestampMillis,
            previousDue = safeDue,
            newTotalDue = safeDue,
            amount = safeDue,
            creditDays = creditDays,
            monthlyInterestRate = monthlyInterestRate,
            upiVpa = upiVpa,
            shareToken = shareToken
        )
        return buildMessage(event, shortSms = shortSms)
    }

    /**
     * Sends ONE combined SMS with the customer's live current total due covering ALL failed entries
     * for this customer (strictly filtering to entries in FAILED status so we never double-send).
     * When the sent callback returns RESULT_OK, all included entries are marked SENT together.
     */
    fun retryAllFailedSmsForCustomer(
        context: Context,
        customer: Customer,
        failedEntries: List<LedgerEntry>,
        currentTotalDueOverride: Double? = null,
        isBn: Boolean = true
    ): NotificationSendResult {
        val eligibleFailed = failedEntries.filter {
            it.smsStatus.equals(SMS_STATUS_FAILED, ignoreCase = true) && it.id.isNotBlank()
        }
        if (eligibleFailed.isEmpty()) {
            return NotificationSendResult.Skipped("No FAILED SMS entries to retry")
        }

        val normalizedPhone = normalizePhoneNumber(customer.phone)
        if (normalizedPhone == null) {
            val reason = if (isBn) {
                "${customer.name}-এর সঠিক ফোন নম্বর নেই"
            } else {
                "No valid phone number for ${customer.name}"
            }
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn
            )
            return NotificationSendResult.InvalidPhone(customer.phone, reason)
        }

        val currentDue = (currentTotalDueOverride ?: customer.balance).coerceAtLeast(0.0)
        val shortSms = StorePreferences.isShortKhataSmsEnabled(context)
        val profile = StoreInfoManager.getReceiptStoreProfile(context)
        val (creditDays, rate) = KhataUtils.resolveEffectiveCreditTerms(context, customer)

        // If only 1 failed entry exists, include its amount with the current live total due;
        // if multiple failed entries exist, send ONE combined SMS with the current total due.
        val message = if (eligibleFailed.size == 1) {
            val single = eligibleFailed.first()
            val eventType = if (LedgerCalculator.customerEntryDelta(single) > 0.0) {
                CustomerNotificationEventType.MANUAL_DEBIT
            } else {
                CustomerNotificationEventType.PAYMENT_RECEIVED
            }
            val amt = single.amount.coerceAtLeast(0.0)
            val prevDue = if (eventType == CustomerNotificationEventType.MANUAL_DEBIT) {
                (currentDue - amt).coerceAtLeast(0.0)
            } else {
                (currentDue + amt).coerceAtLeast(0.0)
            }
            val event = buildEventForKhataEntry(
                context = context,
                type = eventType,
                customer = customer,
                amount = amt,
                previousDue = prevDue,
                newTotalDue = currentDue,
                note = single.note,
                timestampMillis = single.datetime
            )
            buildMessage(event, shortSms = shortSms)
        } else {
            buildCombinedRetryMessagePure(
                shopName = profile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
                customerName = customer.name,
                currentTotalDue = currentDue,
                shareToken = customer.shareToken,
                upiVpa = profile.upiVpa,
                creditDays = creditDays,
                monthlyInterestRate = rate,
                shortSms = shortSms
            )
        }

        return sendBackgroundSmsInternal(
            context = context,
            customerId = customer.id,
            customerName = customer.name,
            normalizedPhone = normalizedPhone,
            message = message,
            targetEntryIds = eligibleFailed.map { it.id },
            isBn = isBn,
            label = if (eligibleFailed.size > 1) "RetryAllFailedCombinedSms" else "RetrySingleFailedSms"
        )
    }

    /**
     * Coroutine variant used by [KhataSmsRetryWorker] to send ONE combined retry SMS and await
     * the real SmsManager sent-callback result (up to 30 seconds).
     */
    suspend fun retryAllFailedSmsForCustomerAndAwait(
        context: Context,
        customer: Customer,
        failedEntries: List<LedgerEntry>,
        currentTotalDueOverride: Double? = null,
        isBn: Boolean = false,
        isAutoRetry: Boolean = true
    ): SmsDispatchOutcome {
        val eligibleFailed = failedEntries.filter {
            it.smsStatus.equals(SMS_STATUS_FAILED, ignoreCase = true) && it.id.isNotBlank()
        }
        if (eligibleFailed.isEmpty()) {
            return SmsDispatchOutcome(true, Activity.RESULT_OK, "", "")
        }
        val normalizedPhone = normalizePhoneNumber(customer.phone)
            ?: return SmsDispatchOutcome(false, -99, "Invalid phone number", "N/A")

        val currentDue = (currentTotalDueOverride ?: customer.balance).coerceAtLeast(0.0)
        val shortSms = StorePreferences.isShortKhataSmsEnabled(context)
        val profile = StoreInfoManager.getReceiptStoreProfile(context)
        val (creditDays, rate) = KhataUtils.resolveEffectiveCreditTerms(context, customer)

        val message = if (eligibleFailed.size == 1) {
            val single = eligibleFailed.first()
            val eventType = if (LedgerCalculator.customerEntryDelta(single) > 0.0) {
                CustomerNotificationEventType.MANUAL_DEBIT
            } else {
                CustomerNotificationEventType.PAYMENT_RECEIVED
            }
            val amt = single.amount.coerceAtLeast(0.0)
            val prevDue = if (eventType == CustomerNotificationEventType.MANUAL_DEBIT) {
                (currentDue - amt).coerceAtLeast(0.0)
            } else {
                (currentDue + amt).coerceAtLeast(0.0)
            }
            val event = buildEventForKhataEntry(
                context = context,
                type = eventType,
                customer = customer,
                amount = amt,
                previousDue = prevDue,
                newTotalDue = currentDue,
                note = single.note,
                timestampMillis = single.datetime
            )
            buildMessage(event, shortSms = shortSms)
        } else {
            buildCombinedRetryMessagePure(
                shopName = profile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
                customerName = customer.name,
                currentTotalDue = currentDue,
                shareToken = customer.shareToken,
                upiVpa = profile.upiVpa,
                creditDays = creditDays,
                monthlyInterestRate = rate,
                shortSms = shortSms
            )
        }

        val deferred = CompletableDeferred<SmsDispatchOutcome>()
        sendBackgroundSmsInternal(
            context = context,
            customerId = customer.id,
            customerName = customer.name,
            normalizedPhone = normalizedPhone,
            message = message,
            targetEntryIds = eligibleFailed.map { it.id },
            isBn = isBn,
            label = "AutoRetryCombinedSms",
            isAutoRetry = isAutoRetry,
            emitUiFeedback = false,
            completionDeferred = deferred
        )

        return withTimeoutOrNull(30_000L) { deferred.await() }
            ?: SmsDispatchOutcome(false, SmsManager.RESULT_ERROR_GENERIC_FAILURE, ERROR_GENERIC_FAILURE, "Timeout")
    }

    /**
     * Sends a diagnostic Test SMS from Settings -> Khata SMS and publishes the exact resultCode
     * and SIM used into [lastTestSmsResult].
     */
    fun sendTestSms(
        context: Context,
        rawPhone: String,
        message: String,
        isBn: Boolean = false
    ): NotificationSendResult {
        val requestId = nextId()
        val normalized = normalizePhoneNumber(rawPhone)
        if (normalized == null) {
            _lastTestSmsResult.value = TestSmsResult(
                requestId = requestId,
                phone = rawPhone,
                simLabel = "N/A",
                subscriptionId = -1,
                isPending = false,
                succeeded = false,
                resultCode = -99,
                resultCodeName = "INVALID_PHONE",
                readableReason = if (isBn) "অবৈধ ফোন নম্বর" else "Invalid 10-digit phone number"
            )
            return NotificationSendResult.InvalidPhone(rawPhone, "Invalid phone number")
        }

        return sendBackgroundSmsInternal(
            context = context,
            customerId = "",
            customerName = "Test SMS",
            normalizedPhone = normalized,
            message = message,
            targetEntryIds = emptyList(),
            isBn = isBn,
            label = "SettingsTestSms",
            emitUiFeedback = false,
            isTestSms = true,
            testRequestId = requestId
        )
    }

    /**
     * Retries a failed background SMS from the snackbar, Transaction History, or Customer Card.
     * Reconstructs the message from [entry] and [customer] using the customer's live balance
     * so retries never send stale balances or double-send already SENT entries.
     */
    fun retryFailedSms(
        context: Context,
        entry: LedgerEntry? = null,
        customer: Customer? = null,
        currentTotalDueOverride: Double? = null,
        isBn: Boolean = true
    ): NotificationSendResult {
        if (entry != null && !entry.smsStatus.equals(SMS_STATUS_FAILED, ignoreCase = true) && entry.smsStatus.isNotBlank()) {
            return NotificationSendResult.Skipped("Entry ${entry.id} is already ${entry.smsStatus}")
        }
        if (customer != null && entry != null) {
            return retryAllFailedSmsForCustomer(
                context = context,
                customer = customer,
                failedEntries = listOf(entry),
                currentTotalDueOverride = currentTotalDueOverride ?: customer.balance,
                isBn = isBn
            )
        }

        val entryId = entry?.id?.takeIf { it.isNotBlank() }
        val cached = (if (entryId != null) failedPayloadsByEntryId[entryId] else null)
            ?: (if (customer != null) failedPayloadsByCustomerId[customer.id] else null)

        if (cached != null) {
            return sendBackgroundSmsInternal(
                context = context,
                customerId = cached.customerId,
                customerName = cached.customerName,
                normalizedPhone = cached.phone,
                message = cached.message,
                targetEntryIds = cached.targetEntryIds.ifEmpty { listOfNotNull(cached.entryId ?: entryId) },
                isBn = isBn,
                label = "RetryCachedSms"
            )
        }

        if (customer == null) {
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = if (isBn) "গ্রাহক পাওয়া যায়নি" else "Customer not found for retry",
                isBn = isBn
            )
            return NotificationSendResult.MissingPhone("Customer missing")
        }

        val normalizedPhone = normalizePhoneNumber(customer.phone)
        if (normalizedPhone == null) {
            val reason = if (isBn) {
                "${customer.name}-এর সঠিক ফোন নম্বর নেই"
            } else {
                "No valid phone number for ${customer.name}"
            }
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn
            )
            return NotificationSendResult.InvalidPhone(customer.phone, reason)
        }

        val totalDue = (currentTotalDueOverride ?: customer.balance).coerceAtLeast(0.0)
        val shortSms = StorePreferences.isShortKhataSmsEnabled(context)
        val profile = StoreInfoManager.getReceiptStoreProfile(context)
        val (creditDays, rate) = KhataUtils.resolveEffectiveCreditTerms(context, customer)
        val message = buildCombinedRetryMessagePure(
            shopName = profile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
            customerName = customer.name,
            currentTotalDue = totalDue,
            shareToken = customer.shareToken,
            upiVpa = profile.upiVpa,
            creditDays = creditDays,
            monthlyInterestRate = rate,
            shortSms = shortSms
        )

        return sendBackgroundSmsInternal(
            context = context,
            customerId = customer.id,
            customerName = customer.name,
            normalizedPhone = normalizedPhone,
            message = message,
            targetEntryIds = listOfNotNull(entryId),
            isBn = isBn,
            label = "RetryLedgerEntrySms"
        )
    }

    /**
     * Queues the confirmation dialog ("Send SMS to {name}?").
     * Used when "Auto-send SMS" is OFF, when `SEND_SMS` permission is missing, or when
     * the shopkeeper explicitly taps the manual "SMS" button on a customer card.
     */
    fun requestPrompt(
        customerName: String,
        rawPhone: String?,
        event: CustomerNotificationEvent,
        isBn: Boolean,
        label: String,
        shortSms: Boolean = false,
        entryId: String? = null
    ): Boolean {
        val normalized = normalizePhoneNumber(rawPhone)
        if (normalized == null) {
            Log.d(TAG, "[$label] Skipping prompt for '$customerName': missing or invalid phone ('${rawPhone.orEmpty()}')")
            return false
        }
        val message = buildMessage(event, shortSms = shortSms)
        val displayName = capitalizeCustomerName(customerName)
        Log.d(TAG, "[$label] Showing one-tap notification prompt for $displayName ($normalized), type=${event.type}")
        _pendingPrompt.value = PendingNotificationPrompt(
            id = nextId(),
            customerName = displayName,
            phone = normalized,
            message = message,
            eventType = event.type,
            isBn = isBn,
            label = label,
            entryId = entryId
        )
        return true
    }

    fun confirmPrompt(
        context: Context,
        channel: NotificationChannel
    ): NotificationSendResult {
        val prompt = _pendingPrompt.value ?: return NotificationSendResult.Cancelled("No pending prompt")
        _pendingPrompt.value = null
        if (channel == NotificationChannel.SMS && hasSendSmsPermission(context)) {
            return sendBackgroundSms(
                context = context,
                customerId = "",
                customerName = prompt.customerName,
                normalizedPhone = prompt.phone,
                message = prompt.message,
                entryId = prompt.entryId,
                isBn = prompt.isBn,
                label = prompt.label
            )
        }
        return send(
            context = context,
            message = prompt.message,
            rawPhone = prompt.phone,
            channel = channel,
            isBn = prompt.isBn,
            label = prompt.label
        )
    }

    fun skipPrompt(): NotificationSendResult {
        val prompt = _pendingPrompt.value ?: return NotificationSendResult.Cancelled("No pending prompt")
        _pendingPrompt.value = null
        val reason = if (prompt.isBn) {
            "${prompt.customerName}-কে SMS পাঠানো বাতিল করা হয়েছে"
        } else {
            "Skipped sending SMS to ${prompt.customerName}"
        }
        Log.i(TAG, "[${prompt.label}] User cancelled/skipped notification prompt for ${prompt.customerName}")
        _uiFeedback.value = NotificationUiFeedback.Info(
            id = nextId(),
            message = reason,
            isBn = prompt.isBn,
            retryPhone = prompt.phone,
            retryMessage = prompt.message,
            retryChannel = NotificationChannel.SMS,
            retryEntryId = prompt.entryId,
            retryCustomerName = prompt.customerName
        )
        return NotificationSendResult.Cancelled(reason)
    }

    /**
     * Manual sender for opening the external SMS app or WhatsApp.
     */
    fun send(
        context: Context,
        message: String,
        rawPhone: String?,
        channel: NotificationChannel = NotificationChannel.SMS,
        isBn: Boolean = true,
        label: String = "Notification"
    ): NotificationSendResult {
        if (message.isBlank()) {
            val reason = if (isBn) "মেসেজ খালি, পাঠানো যায়নি" else "Cannot send empty message"
            Log.w(TAG, "[$label] Send aborted: empty message")
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn
            )
            return NotificationSendResult.EmptyMessage(reason)
        }

        if (rawPhone.isNullOrBlank()) {
            val reason = if (isBn) {
                "গ্রাহকের ফোন নম্বর সংরক্ষিত নেই। প্রথমে নম্বর যোগ করুন।"
            } else {
                "Customer has no phone number saved. Add a phone number first."
            }
            Log.w(TAG, "[$label] Send aborted: missing phone number")
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn
            )
            return NotificationSendResult.MissingPhone(reason)
        }

        val normalizedPhone = normalizePhoneNumber(rawPhone)
        if (normalizedPhone == null) {
            val reason = if (isBn) {
                "ফোন নম্বরটি সঠিক নয় ($rawPhone)। ১০ সংখ্যার মোবাইল নম্বর দিন।"
            } else {
                "Invalid phone number ($rawPhone). Enter a valid 10-digit number."
            }
            Log.w(TAG, "[$label] Send aborted: invalid phone '$rawPhone'")
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn
            )
            return NotificationSendResult.InvalidPhone(rawPhone, reason)
        }

        return when (channel) {
            NotificationChannel.SMS -> launchSmsIntent(context, normalizedPhone, message, isBn, label)
            NotificationChannel.WHATSAPP -> launchWhatsAppIntent(context, normalizedPhone, message, isBn, label)
        }
    }

    private fun launchSmsIntent(
        context: Context,
        normalizedPhone: String,
        message: String,
        isBn: Boolean,
        label: String
    ): NotificationSendResult {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(normalizedPhone)}")
            putExtra("sms_body", message)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val canResolve = runCatching {
            intent.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)

        if (!canResolve) {
            val reason = if (isBn) {
                "এই ফোনে কোনো SMS অ্যাপ পাওয়া যায়নি"
            } else {
                "No SMS app found on this device"
            }
            Log.e(TAG, "[$label] No SMS app resolved for smsto:$normalizedPhone")
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn,
                fallbackPhone = normalizedPhone,
                fallbackMessage = message,
                fallbackChannel = NotificationChannel.WHATSAPP
            )
            return NotificationSendResult.NoAppInstalled(NotificationChannel.SMS, normalizedPhone, reason)
        }

        return try {
            Log.i(TAG, "[$label] Opening SMS app for $normalizedPhone (len=${message.length})")
            context.startActivity(intent)
            NotificationSendResult.Launched(normalizedPhone, NotificationChannel.SMS)
        } catch (e: ActivityNotFoundException) {
            val reason = if (isBn) "কোনো SMS অ্যাপ খোলা যায়নি" else "No SMS app available to open"
            Log.e(TAG, "[$label] ActivityNotFoundException opening SMS app", e)
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn,
                fallbackPhone = normalizedPhone,
                fallbackMessage = message,
                fallbackChannel = NotificationChannel.WHATSAPP
            )
            NotificationSendResult.NoAppInstalled(NotificationChannel.SMS, normalizedPhone, reason)
        } catch (e: Exception) {
            val reason = if (isBn) {
                "SMS অ্যাপ খোলা যায়নি: ${e.localizedMessage ?: e.javaClass.simpleName}"
            } else {
                "Could not open SMS app: ${e.localizedMessage ?: e.javaClass.simpleName}"
            }
            Log.e(TAG, "[$label] Failed to open SMS app", e)
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn,
                fallbackPhone = normalizedPhone,
                fallbackMessage = message,
                fallbackChannel = NotificationChannel.WHATSAPP
            )
            NotificationSendResult.LaunchFailed(NotificationChannel.SMS, normalizedPhone, reason)
        }
    }

    private fun launchWhatsAppIntent(
        context: Context,
        normalizedPhone: String,
        message: String,
        isBn: Boolean,
        label: String
    ): NotificationSendResult {
        val waDigits = normalizedPhone.removePrefix("+")
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$waDigits&text=${Uri.encode(message)}")
        val installedPackage = findInstalledWhatsAppPackage(context)

        if (installedPackage == null) {
            val reason = if (isBn) {
                "এই ফোনে WhatsApp ইনস্টল করা নেই"
            } else {
                "WhatsApp is not installed on this device"
            }
            Log.w(TAG, "[$label] Neither WhatsApp nor WhatsApp Business is installed")
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn,
                fallbackPhone = normalizedPhone,
                fallbackMessage = message,
                fallbackChannel = NotificationChannel.SMS
            )
            return NotificationSendResult.NoAppInstalled(NotificationChannel.WHATSAPP, normalizedPhone, reason)
        }

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(installedPackage)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        return try {
            Log.i(TAG, "[$label] Opening WhatsApp ($installedPackage) for $normalizedPhone (len=${message.length})")
            context.startActivity(intent)
            NotificationSendResult.Launched(normalizedPhone, NotificationChannel.WHATSAPP)
        } catch (e: Exception) {
            val reason = if (isBn) {
                "WhatsApp খোলা যায়নি: ${e.localizedMessage ?: e.javaClass.simpleName}"
            } else {
                "Could not open WhatsApp: ${e.localizedMessage ?: e.javaClass.simpleName}"
            }
            Log.e(TAG, "[$label] Failed to open WhatsApp ($installedPackage)", e)
            _uiFeedback.value = NotificationUiFeedback.Error(
                id = nextId(),
                reason = reason,
                isBn = isBn,
                fallbackPhone = normalizedPhone,
                fallbackMessage = message,
                fallbackChannel = NotificationChannel.SMS
            )
            NotificationSendResult.LaunchFailed(NotificationChannel.WHATSAPP, normalizedPhone, reason)
        }
    }

    private fun findInstalledWhatsAppPackage(context: Context): String? {
        val pm = context.packageManager
        val candidates = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in candidates) {
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
            if (installed) return pkg
        }
        return null
    }
}
