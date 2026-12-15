package com.example.data.ai

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerationConfig
import com.google.firebase.ai.type.ThinkingLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.ceil

enum class GeminiKeySource {
    DEFAULT_FIREBASE,
    LOCAL_ONLY,
    CLOUD_SYNCED
}

data class GeminiKeyState(
    val activeKey: String = "",
    val source: GeminiKeySource = GeminiKeySource.DEFAULT_FIREBASE,
    val updatedByEmail: String = "",
    val updatedByName: String = "",
    val updatedAtMs: Long = 0L,
    val isCloudListenerActive: Boolean = false,
    val hasReceivedServerSnapshot: Boolean = false,
    val lastSyncError: String? = null
) {
    val hasActiveKey: Boolean get() = activeKey.isNotBlank()
    val maskedPreview: String get() = AiServiceConfig.maskApiKeyForPreview(activeKey)
}

/**
 * Single centralized configuration for all Gemini AI features in the app.
 *
 * - When an Admin/Owner saves a free-tier Google AI Studio API key in Settings → App & System,
 *   the key syncs in real time via Firestore (`private_ai_config/gemini`, readable by authorized
 *   staff only and writable/deletable by Admin & Owner only) and is cached locally in
 *   `MODE_PRIVATE` SharedPreferences so AI Business Advisor, Ask AI, and Smart Voice Billing work
 *   across phone and tablet even offline.
 * - If no key is configured (or after Admin clears it), all AI features fall back automatically
 *   to Firebase AI Logic (`Firebase.ai`) + App Check.
 * - [PRIMARY_FAST_MODEL] is the single default model constant so it can be changed in one place.
 */
object AiServiceConfig {
    // Single default model constant for AI Business Advisor, Ask AI, and Voice Billing — change here to switch models.
    const val PRIMARY_FAST_MODEL = "gemini-3.5-flash-lite"
    const val PRIMARY_MODEL_DISPLAY_NAME = "Gemini 3.5 Flash-Lite"
    const val FALLBACK_MODEL = "gemini-4-hydrogen"

    const val GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    const val VOICE_PRIMARY_TIMEOUT_MS = 15_000L
    const val VOICE_FALLBACK_TIMEOUT_MS = 25_000L

    const val ADVISOR_PRIMARY_TIMEOUT_MS = 25_000L
    const val ADVISOR_FALLBACK_TIMEOUT_MS = 35_000L

    const val FAILURE_COOLDOWN_SECONDS = 60
    const val FAILURE_COOLDOWN_MS = FAILURE_COOLDOWN_SECONDS * 1_000L

    const val MIN_CLOUD_KEY_LENGTH = 12
    const val MAX_CLOUD_KEY_LENGTH = 256

    val sharedCooldownGuard: AiFailureCooldownGuard = AiFailureCooldownGuard(FAILURE_COOLDOWN_MS)

    // Dedicated device-local private preferences (excluded from cloud JSON backups).
    private const val PRIVATE_KEY_PREFS_NAME = "gemini_user_key_prefs"
    private const val KEY_USER_GEMINI_API_KEY = "user_gemini_api_key"
    private const val KEY_SOURCE = "user_gemini_api_key_source"
    private const val KEY_UPDATED_BY_EMAIL = "user_gemini_api_key_updated_by_email"
    private const val KEY_UPDATED_BY_NAME = "user_gemini_api_key_updated_by_name"
    private const val KEY_UPDATED_AT_MS = "user_gemini_api_key_updated_at_ms"

    @Volatile
    private var cachedUserGeminiApiKey: String? = null

    @Volatile
    private var isKeyStoreInitialized: Boolean = false

    private val _keyState = MutableStateFlow(GeminiKeyState())
    val keyState: StateFlow<GeminiKeyState> = _keyState.asStateFlow()

    private val PLACEHOLDER_API_KEYS = setOf(
        "",
        "GEMINI_API_KEY_DEFAULT_VALUE",
        "YOUR_GEMINI_API_KEY",
        "YOUR_API_KEY",
        "REPLACE_ME"
    )

    private val APP_CHECK_PHRASES = listOf(
        "app check",
        "appcheck",
        "attestation",
        "app attestation",
        "placeholder token",
        "invalid app check",
        "firebase app check"
    )
    private val AUTH_ERROR_CODE_REGEX = Regex("""\b(?:401|403)\b""")
    private val SENSITIVE_KEY_PARAM_REGEX = Regex(
        """(?i)(x-goog-api-key|api[_-]?key|key|token|authorization)\s*([=:])\s*([^\s&,"'\}]+)"""
    )
    private val GOOGLE_API_KEY_REGEX = Regex("""AIza[0-9A-Za-z\-_]{16,}""")
    private val STUDIO_API_KEY_REGEX = Regex("""AQ\.[0-9A-Za-z\-_.]{12,}""")

    /**
     * Loads the cached Gemini API key and sync metadata into memory.
     * Call once during [com.example.MainActivity.onCreate]. Never logs the key.
     */
    fun init(context: Context) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(
                PRIVATE_KEY_PREFS_NAME,
                Context.MODE_PRIVATE
            )
            val savedKey = sanitizeUserApiKey(prefs.getString(KEY_USER_GEMINI_API_KEY, null))
            val savedSourceName = prefs.getString(KEY_SOURCE, null)
            val resolvedSource = when {
                savedKey.isNullOrBlank() -> GeminiKeySource.DEFAULT_FIREBASE
                savedSourceName == GeminiKeySource.CLOUD_SYNCED.name -> GeminiKeySource.CLOUD_SYNCED
                else -> GeminiKeySource.LOCAL_ONLY
            }
            val updatedByEmail = prefs.getString(KEY_UPDATED_BY_EMAIL, "").orEmpty()
            val updatedByName = prefs.getString(KEY_UPDATED_BY_NAME, "").orEmpty()
            val updatedAtMs = prefs.getLong(KEY_UPDATED_AT_MS, 0L)

            cachedUserGeminiApiKey = savedKey
            isKeyStoreInitialized = true
            _keyState.value = _keyState.value.copy(
                activeKey = savedKey.orEmpty(),
                source = resolvedSource,
                updatedByEmail = if (savedKey.isNullOrBlank()) "" else updatedByEmail,
                updatedByName = if (savedKey.isNullOrBlank()) "" else updatedByName,
                updatedAtMs = if (savedKey.isNullOrBlank()) 0L else updatedAtMs
            )
        }
    }

    /**
     * Normalizes a user-pasted key by stripping surrounding whitespace/newlines and ignoring placeholders.
     */
    fun sanitizeUserApiKey(rawKey: String?): String? {
        val cleaned = rawKey?.replace("\r", "")?.replace("\n", "")?.trim().orEmpty()
        if (cleaned.isEmpty() || cleaned.uppercase(Locale.ROOT) in PLACEHOLDER_API_KEYS) {
            return null
        }
        return cleaned
    }

    /**
     * Validates a user-pasted key against the exact length bounds enforced in Firestore security rules.
     */
    fun validateUserApiKeyForCloudSync(rawKey: String?): String? {
        val cleaned = sanitizeUserApiKey(rawKey) ?: return null
        if (cleaned.length < MIN_CLOUD_KEY_LENGTH || cleaned.length > MAX_CLOUD_KEY_LENGTH) {
            return null
        }
        return cleaned
    }

    /**
     * Returns the active Gemini API key (cloud-synced or locally cached), or null if not set.
     */
    fun getUserGeminiApiKey(context: Context? = null): String? {
        if (!isKeyStoreInitialized && context != null) {
            init(context)
        }
        return cachedUserGeminiApiKey
    }

    fun hasUserGeminiApiKey(context: Context? = null): Boolean =
        !getUserGeminiApiKey(context).isNullOrBlank()

    /**
     * Saves (or clears if blank) the Gemini API key in private device storage, updates reactive
     * state, and resets the shared AI cooldown guard whenever the effective key changes.
     */
    fun setUserGeminiApiKey(
        context: Context,
        rawKey: String?,
        source: GeminiKeySource? = null,
        updatedByEmail: String = "",
        updatedByName: String = "",
        updatedAtMs: Long = 0L,
        clearSyncError: Boolean = true
    ) {
        val cleaned = sanitizeUserApiKey(rawKey)
        val resolvedSource = when {
            cleaned == null -> GeminiKeySource.DEFAULT_FIREBASE
            source != null -> source
            else -> GeminiKeySource.LOCAL_ONLY
        }
        val keyChanged = cachedUserGeminiApiKey != cleaned
        val prefs = context.applicationContext.getSharedPreferences(
            PRIVATE_KEY_PREFS_NAME,
            Context.MODE_PRIVATE
        )
        prefs.edit().apply {
            if (cleaned == null) {
                remove(KEY_USER_GEMINI_API_KEY)
                remove(KEY_SOURCE)
                remove(KEY_UPDATED_BY_EMAIL)
                remove(KEY_UPDATED_BY_NAME)
                remove(KEY_UPDATED_AT_MS)
            } else {
                putString(KEY_USER_GEMINI_API_KEY, cleaned)
                putString(KEY_SOURCE, resolvedSource.name)
                putString(KEY_UPDATED_BY_EMAIL, updatedByEmail.trim())
                putString(KEY_UPDATED_BY_NAME, updatedByName.trim())
                putLong(KEY_UPDATED_AT_MS, updatedAtMs)
            }
        }.commit()

        cachedUserGeminiApiKey = cleaned
        isKeyStoreInitialized = true
        _keyState.value = _keyState.value.copy(
            activeKey = cleaned.orEmpty(),
            source = resolvedSource,
            updatedByEmail = if (cleaned == null) "" else updatedByEmail.trim(),
            updatedByName = if (cleaned == null) "" else updatedByName.trim(),
            updatedAtMs = if (cleaned == null) 0L else updatedAtMs,
            lastSyncError = if (clearSyncError) null else _keyState.value.lastSyncError
        )
        if (keyChanged) {
            sharedCooldownGuard.reset()
        }
    }

    /**
     * Applies an authoritative cloud-synced key snapshot received from `private_ai_config/gemini`.
     */
    fun applyCloudSyncedKey(
        context: Context,
        rawKey: String,
        updatedByEmail: String = "",
        updatedByName: String = "",
        updatedAtMs: Long = 0L,
        isFromServer: Boolean = true
    ) {
        val cleaned = sanitizeUserApiKey(rawKey) ?: return
        setUserGeminiApiKey(
            context = context,
            rawKey = cleaned,
            source = GeminiKeySource.CLOUD_SYNCED,
            updatedByEmail = updatedByEmail,
            updatedByName = updatedByName,
            updatedAtMs = updatedAtMs,
            clearSyncError = true
        )
        if (isFromServer) {
            _keyState.value = _keyState.value.copy(hasReceivedServerSnapshot = true)
        }
    }

    /**
     * Clears the cached key when the authoritative Firestore server reports that `private_ai_config/gemini`
     * was deleted by an Admin/Owner.
     */
    fun clearSyncedKeyFromServer(context: Context) {
        setUserGeminiApiKey(
            context = context,
            rawKey = null,
            source = GeminiKeySource.DEFAULT_FIREBASE,
            clearSyncError = true
        )
        _keyState.value = _keyState.value.copy(hasReceivedServerSnapshot = true)
    }

    /**
     * Clears any cloud-synced key on sign-out / account switch so unauthorized or signed-out
     * sessions do not retain a previously synced store key.
     */
    fun clearCloudSyncedKeyOnSignOut(context: Context) {
        val current = _keyState.value
        if (current.source == GeminiKeySource.CLOUD_SYNCED) {
            setUserGeminiApiKey(
                context = context,
                rawKey = null,
                source = GeminiKeySource.DEFAULT_FIREBASE,
                clearSyncError = true
            )
        }
        _keyState.value = _keyState.value.copy(
            isCloudListenerActive = false,
            hasReceivedServerSnapshot = false,
            lastSyncError = null
        )
    }

    fun setCloudListenerActive(active: Boolean) {
        _keyState.value = _keyState.value.copy(
            isCloudListenerActive = active,
            hasReceivedServerSnapshot = if (active) _keyState.value.hasReceivedServerSnapshot else false
        )
    }

    fun markServerSnapshotReceived() {
        if (!_keyState.value.hasReceivedServerSnapshot) {
            _keyState.value = _keyState.value.copy(hasReceivedServerSnapshot = true)
        }
    }

    fun setLastSyncError(errorMessage: String?) {
        _keyState.value = _keyState.value.copy(
            lastSyncError = errorMessage?.let { redactForLog(it) }?.takeIf { it.isNotBlank() }
        )
    }

    fun clearUserGeminiApiKey(context: Context) {
        setUserGeminiApiKey(context, null)
    }

    internal fun setUserGeminiApiKeyForTest(
        rawKey: String?,
        source: GeminiKeySource? = null,
        updatedByEmail: String = "",
        updatedByName: String = "",
        updatedAtMs: Long = 0L
    ) {
        val cleaned = sanitizeUserApiKey(rawKey)
        val resolvedSource = when {
            cleaned == null -> GeminiKeySource.DEFAULT_FIREBASE
            source != null -> source
            else -> GeminiKeySource.LOCAL_ONLY
        }
        cachedUserGeminiApiKey = cleaned
        isKeyStoreInitialized = true
        _keyState.value = GeminiKeyState(
            activeKey = cleaned.orEmpty(),
            source = resolvedSource,
            updatedByEmail = if (cleaned == null) "" else updatedByEmail,
            updatedByName = if (cleaned == null) "" else updatedByName,
            updatedAtMs = if (cleaned == null) 0L else updatedAtMs
        )
        sharedCooldownGuard.reset()
    }

    /**
     * Returns a masked preview like `AIzaSy••••7890` safe for displaying in status text.
     */
    fun maskApiKeyForPreview(rawKey: String?): String {
        val cleaned = sanitizeUserApiKey(rawKey) ?: return ""
        return if (cleaned.length <= 10) {
            "••••••"
        } else {
            "${cleaned.take(6)}••••${cleaned.takeLast(4)}"
        }
    }

    /**
     * Picks the safest lowest-latency [ThinkingLevel] supported by [modelName]:
     * - `gemini-3.5-flash-lite` supports `ThinkingLevel.MINIMAL`.
     * - `gemini-4-hydrogen`, `gemini-3.8-flash`, and `gemini-4-argon` reject `MINIMAL` with
     *   HTTP 400 and require `ThinkingLevel.LOW` or higher.
     */
    fun recommendedFastThinkingLevel(modelName: String): ThinkingLevel {
        val lower = modelName.lowercase(Locale.ROOT)
        return if (lower.contains("flash-lite")) {
            ThinkingLevel.MINIMAL
        } else {
            ThinkingLevel.LOW
        }
    }

    fun createGenerativeModel(
        modelName: String,
        generationConfig: GenerationConfig,
        systemInstruction: Content? = null
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig,
        systemInstruction = systemInstruction
    )

    fun collectCausalChain(e: Throwable): List<Throwable> {
        val chain = mutableListOf<Throwable>()
        var current: Throwable? = e
        var depth = 0
        while (current != null && depth < 8) {
            chain.add(current)
            current = current.cause
            depth++
        }
        return chain
    }

    fun combinedCauseMessage(e: Throwable): String {
        return collectCausalChain(e)
            .mapNotNull { it.message?.trim()?.takeIf { msg -> msg.isNotEmpty() } }
            .distinct()
            .joinToString(" | ")
    }

    fun isAppCheckFailure(e: Throwable): Boolean {
        val lower = combinedCauseMessage(e).lowercase(Locale.ROOT)
        return APP_CHECK_PHRASES.any { it in lower } ||
            AUTH_ERROR_CODE_REGEX.containsMatchIn(lower) ||
            "unauthenticated" in lower ||
            "unauthorized" in lower
    }

    /**
     * Redacts any saved user API key, explicit secret, Google API key (`AIza...` / `AQ....`), or
     * secret query/header parameter so credentials can never appear in UI, logcat, or crash traces.
     */
    fun redactForLog(raw: String?, explicitSecret: String? = null): String {
        if (raw.isNullOrBlank()) return ""
        var sanitized = raw
        val activeUserKey = cachedUserGeminiApiKey
        if (!activeUserKey.isNullOrBlank() && activeUserKey.length >= 6) {
            sanitized = sanitized.replace(activeUserKey, "[REDACTED_KEY]")
        }
        val extraSecret = explicitSecret?.trim()
        if (!extraSecret.isNullOrBlank() && extraSecret.length >= 6) {
            sanitized = sanitized.replace(extraSecret, "[REDACTED_KEY]")
        }
        return sanitized
            .replace(GOOGLE_API_KEY_REGEX, "[REDACTED_KEY]")
            .replace(STUDIO_API_KEY_REGEX, "[REDACTED_KEY]")
            .replace(SENSITIVE_KEY_PARAM_REGEX, "$1$2[REDACTED]")
    }

    fun voiceUnavailableMessage(isBn: Boolean): String = if (isBn) {
        "এই মুহূর্তে AI উপলব্ধ নয়, সাধারণ ম্যাচিং ব্যবহার করা হচ্ছে।"
    } else {
        "AI is unavailable right now, using basic matching."
    }

    fun advisorUnavailableMessage(hasSavedAdvice: Boolean, isBn: Boolean): String = when {
        hasSavedAdvice && isBn ->
            "এই মুহূর্তে AI পরামর্শ উপলব্ধ নয়। আপনার সর্বশেষ সংরক্ষিত পরামর্শ দেখানো হচ্ছে।"
        hasSavedAdvice ->
            "AI advice is unavailable right now. Showing your last saved advice."
        isBn ->
            "এই মুহূর্তে AI পরামর্শ উপলব্ধ নয়। অনুগ্রহ করে পরে আবার চেষ্টা করুন।"
        else ->
            "AI advice is unavailable right now. Please try again later."
    }
}

/**
 * Thread-safe 60-second cooldown guard triggered after any failed AI request so the app
 * never hammers Gemini with repeated retries.
 */
class AiFailureCooldownGuard(
    private val cooldownDurationMs: Long = AiServiceConfig.FAILURE_COOLDOWN_MS
) {
    private val lock = Any()

    @Volatile
    private var cooldownUntilMs: Long = 0L

    fun recordFailure(nowMillis: Long = System.currentTimeMillis()): Long {
        synchronized(lock) {
            val target = nowMillis + cooldownDurationMs
            if (target > cooldownUntilMs) {
                cooldownUntilMs = target
            }
            return cooldownUntilMs
        }
    }

    fun cooldownUntilMillis(): Long = cooldownUntilMs

    fun remainingCooldownSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
        val rem = cooldownUntilMs - nowMillis
        if (rem <= 0L) return 0
        return ceil(rem / 1000.0).toInt().coerceAtLeast(0)
    }

    fun isCoolingDown(nowMillis: Long = System.currentTimeMillis()): Boolean =
        remainingCooldownSeconds(nowMillis) > 0

    fun reset() {
        synchronized(lock) {
            cooldownUntilMs = 0L
        }
    }
}
