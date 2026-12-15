package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private const val APP_CHECK_PROBE_CACHE_TTL_MS = 60_000L
private const val APP_CHECK_RATE_LIMIT_BACKOFF_MS = 300_000L
private const val APP_CHECK_ATTESTATION_FAIL_BACKOFF_MS = 600_000L

private val appCheckProviderInstalled = AtomicBoolean(false)

@Volatile
private var appCheckProviderLabel: String = "Not Configured"

@Volatile
private var appCheckIntentTokenProvided: Boolean = false

private val probeCacheLock = Any()
@Volatile
private var cachedProbeResult: AppCheckDiagnosticsResult? = null
@Volatile
private var cachedProbeAtMs: Long = 0L
@Volatile
private var rateLimitBackoffUntilMs: Long = 0L

data class AppCheckDiagnosticsResult(
    val buildVariant: String,
    val providerName: String,
    val intentTokenProvided: Boolean,
    val localDebugToken: String?,
    val isTokenValid: Boolean,
    val statusSummary: String,
    val errorDetail: String? = null
)

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            var updatedSecret = false

            if (!debugToken.isNullOrEmpty()) {
                appCheckIntentTokenProvided = true
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                val previousSecret = prefs.getString(DEBUG_SECRET_KEY, null)
                if (previousSecret != debugToken) {
                    // Synchronous commit() ensures DebugAppCheckProviderFactory reads the secret immediately.
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, debugToken)
                        .commit()
                    updatedSecret = true
                }
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else if (!appCheckProviderInstalled.get()) {
                appCheckIntentTokenProvided = false
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            if (updatedSecret || appCheckProviderInstalled.compareAndSet(false, true)) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                appCheckProviderLabel = "DebugAppCheckProviderFactory"
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
        } else {
            if (appCheckProviderInstalled.get()) return
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    if (appCheckProviderInstalled.compareAndSet(false, true)) {
                        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                            RecaptchaAppCheckProviderFactory.getInstance()
                        )
                        appCheckProviderLabel = "RecaptchaAppCheckProviderFactory"
                        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    }
                } else {
                    appCheckProviderLabel = "Missing recaptcha_site_key"
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                appCheckProviderLabel = "Missing recaptcha_site_key"
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        appCheckProviderLabel = "Init Failed: ${e.message ?: e.javaClass.simpleName}"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun readLocalAppCheckDebugToken(context: Context): String? {
    if (!BuildConfig.DEBUG) return null
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) return null
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        prefs.getString(DEBUG_SECRET_KEY, null)?.trim()?.ifBlank { null }
    }.getOrNull()
}

/**
 * Probes App Check diagnostic status with a 60-second in-memory cache, a 5-minute backoff on
 * 429 "Too many attempts" responses, and a 10-minute backoff on 403 attestation failures so
 * repeated diagnostics refreshes on unregistered local DEBUG builds never hammer the endpoint.
 */
suspend fun probeAppCheckDiagnostics(
    context: Context,
    forceRefresh: Boolean = false
): AppCheckDiagnosticsResult = withContext(Dispatchers.IO) {
    val nowMs = System.currentTimeMillis()
    synchronized(probeCacheLock) {
        val cached = cachedProbeResult
        if (cached != null) {
            if (nowMs < rateLimitBackoffUntilMs) {
                return@withContext cached
            }
            if (!forceRefresh && (nowMs - cachedProbeAtMs) < APP_CHECK_PROBE_CACHE_TTL_MS) {
                return@withContext cached
            }
        }
    }

    val variant = if (BuildConfig.DEBUG) "DEBUG" else "RELEASE"
    val provider = appCheckProviderLabel
    if (FirebaseApp.getApps(context).isEmpty()) {
        return@withContext AppCheckDiagnosticsResult(
            buildVariant = variant,
            providerName = provider,
            intentTokenProvided = appCheckIntentTokenProvided,
            localDebugToken = null,
            isTokenValid = false,
            statusSummary = "FirebaseApp not initialized",
            errorDetail = "FirebaseApp not initialized"
        )
    }

    var tokenValid = false
    var statusSummary = "Unknown"
    var errorDetail: String? = null
    var hitRateLimit = false
    var hitAttestationDenied = false

    try {
        val tokenResult = withTimeoutOrNull(4500L) {
            FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
        }
        if (tokenResult == null) {
            statusSummary = "Timed out checking App Check token"
            errorDetail = "App Check token request timed out after 4.5s"
        } else if (tokenResult.token.isNotBlank()) {
            tokenValid = true
            statusSummary = "Valid token ($provider)"
        } else {
            statusSummary = "Empty App Check token returned"
            errorDetail = "Token string was blank"
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val msg = e.message?.trim().orEmpty().ifBlank { e.javaClass.simpleName }
        tokenValid = false
        hitRateLimit = msg.contains("too many attempts", ignoreCase = true) ||
            msg.contains("429", ignoreCase = true) ||
            msg.contains("rate limit", ignoreCase = true)
        hitAttestationDenied = !hitRateLimit && (
            msg.contains("403", ignoreCase = true) ||
                msg.contains("attestation failed", ignoreCase = true) ||
                msg.contains("app attestation", ignoreCase = true)
            )
        statusSummary = when {
            hitRateLimit -> "Rate-limited (Too many attempts — cooling down for 5 min)"
            hitAttestationDenied -> "Attestation not registered (403 — cooling down for 10 min)"
            else -> "Attestation FAILED: $msg"
        }
        errorDetail = msg
    }

    val debugToken = readLocalAppCheckDebugToken(context)
    val result = AppCheckDiagnosticsResult(
        buildVariant = variant,
        providerName = provider,
        intentTokenProvided = appCheckIntentTokenProvided,
        localDebugToken = debugToken,
        isTokenValid = tokenValid,
        statusSummary = statusSummary,
        errorDetail = errorDetail
    )
    synchronized(probeCacheLock) {
        cachedProbeResult = result
        cachedProbeAtMs = System.currentTimeMillis()
        when {
            hitRateLimit -> rateLimitBackoffUntilMs = cachedProbeAtMs + APP_CHECK_RATE_LIMIT_BACKOFF_MS
            hitAttestationDenied -> rateLimitBackoffUntilMs = cachedProbeAtMs + APP_CHECK_ATTESTATION_FAIL_BACKOFF_MS
            tokenValid -> rateLimitBackoffUntilMs = 0L
        }
    }
    result
}
