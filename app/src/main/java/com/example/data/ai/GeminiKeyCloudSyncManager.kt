package com.example.data.ai

import android.content.Context
import android.util.Log
import com.example.data.auth.AuthManager
import com.example.data.firestore.FirestoreProvider
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Locale

data class RemoteGeminiKeySnapshot(
    val exists: Boolean,
    val apiKey: String? = null,
    val updatedByEmail: String = "",
    val updatedByName: String = "",
    val updatedAtMs: Long = 0L,
    val isFromCache: Boolean = false
)

sealed interface RemoteSnapshotAction {
    data class ApplyCloudKey(
        val apiKey: String,
        val updatedByEmail: String,
        val updatedByName: String,
        val updatedAtMs: Long,
        val isFromServer: Boolean
    ) : RemoteSnapshotAction

    data class AutoMigrateLocalKey(val localKey: String) : RemoteSnapshotAction
    data object ClearLocalSyncedKey : RemoteSnapshotAction
    data object NoOp : RemoteSnapshotAction
}

sealed interface GeminiKeyCloudWriteResult {
    data class Synced(val apiKey: String, val updatedAtMs: Long) : GeminiKeyCloudWriteResult
    data class SavedLocallyPendingCloud(val apiKey: String, val reason: String) : GeminiKeyCloudWriteResult
    data class InvalidKey(val reason: String) : GeminiKeyCloudWriteResult
    data class PermissionDenied(val reason: String) : GeminiKeyCloudWriteResult
}

sealed interface GeminiKeyCloudClearResult {
    data object ClearedEverywhere : GeminiKeyCloudClearResult
    data class ClearedLocallyPendingCloud(val reason: String) : GeminiKeyCloudClearResult
    data class PermissionDenied(val reason: String) : GeminiKeyCloudClearResult
}

/**
 * Manages secure real-time Firestore sync of the store's free Gemini API key at
 * `private_ai_config/gemini` on the app's configured named Firestore database.
 *
 * Security invariants mirrored 1:1 with `firestore.rules`:
 * - Single-document reads (`get` / doc snapshot listener) are allowed only for signed-in
 *   authorized staff; collection listing and public/customer access are strictly blocked.
 * - Writes (`create`, `update`) and `delete` are allowed strictly for verified Admin / Owner
 *   accounts and enforce exact field allowlist + length + server timestamp bounds.
 * - Never logs or surfaces the raw API key in errors or diagnostics.
 */
object GeminiKeyCloudSyncManager {
    private const val TAG = "GeminiKeyCloudSync"

    const val COLLECTION_PRIVATE_AI_CONFIG = "private_ai_config"
    const val DOC_GEMINI = "gemini"

    const val FIELD_GEMINI_API_KEY = "geminiApiKey"
    const val FIELD_UPDATED_AT = "updatedAt"
    const val FIELD_UPDATED_BY_EMAIL = "updatedByEmail"
    const val FIELD_UPDATED_BY_NAME = "updatedByName"

    private const val MAX_EMAIL_LENGTH = 254
    private const val MAX_NAME_LENGTH = 120

    @Volatile
    private var lastAutoMigratedKey: String? = null

    /**
     * Builds the exact Firestore write map matching `isValidPrivateAiConfig(data)` in `firestore.rules`.
     * Omits blank/null optional fields so explicit `null` values are never sent to Firestore.
     */
    fun buildCloudPayload(
        rawKey: String,
        updatedByEmail: String? = null,
        updatedByName: String? = null,
        updatedAtValue: Any = FieldValue.serverTimestamp()
    ): Map<String, Any> {
        val validKey = AiServiceConfig.validateUserApiKeyForCloudSync(rawKey)
            ?: throw IllegalArgumentException(
                "Gemini API key must be between ${AiServiceConfig.MIN_CLOUD_KEY_LENGTH} and ${AiServiceConfig.MAX_CLOUD_KEY_LENGTH} characters."
            )

        val payload = linkedMapOf<String, Any>(
            FIELD_GEMINI_API_KEY to validKey,
            FIELD_UPDATED_AT to updatedAtValue
        )

        val cleanEmail = updatedByEmail?.trim()?.lowercase(Locale.ROOT)?.take(MAX_EMAIL_LENGTH).orEmpty()
        if (cleanEmail.isNotBlank()) {
            payload[FIELD_UPDATED_BY_EMAIL] = cleanEmail
        }

        val cleanName = updatedByName?.trim()?.take(MAX_NAME_LENGTH).orEmpty()
        if (cleanName.isNotBlank()) {
            payload[FIELD_UPDATED_BY_NAME] = cleanName
        }

        return payload
    }

    /**
     * Pure decision logic for reconciling a Firestore snapshot of `private_ai_config/gemini`
     * with the device's current [GeminiKeyState] and role.
     */
    fun decideRemoteSnapshotAction(
        snapshot: RemoteGeminiKeySnapshot,
        currentState: GeminiKeyState,
        isAdminOrOwner: Boolean,
        alreadyAutoMigratedKey: String? = null,
        allowAutoMigrateFromCloudSynced: Boolean = false
    ): RemoteSnapshotAction {
        val remoteKey = AiServiceConfig.validateUserApiKeyForCloudSync(snapshot.apiKey)
        if (snapshot.exists && remoteKey != null) {
            return RemoteSnapshotAction.ApplyCloudKey(
                apiKey = remoteKey,
                updatedByEmail = snapshot.updatedByEmail,
                updatedByName = snapshot.updatedByName,
                updatedAtMs = snapshot.updatedAtMs,
                isFromServer = !snapshot.isFromCache
            )
        }

        // Ignore empty cache-only snapshots before the server confirms absence so offline devices
        // keep working with their cached key until connectivity returns.
        if (snapshot.isFromCache) {
            return RemoteSnapshotAction.NoOp
        }

        // Server definitively reports no cloud document exists yet.
        val localValidKey = AiServiceConfig.validateUserApiKeyForCloudSync(currentState.activeKey)
        val canMigrateCurrentSource = currentState.source == GeminiKeySource.LOCAL_ONLY ||
            (allowAutoMigrateFromCloudSynced && currentState.source == GeminiKeySource.CLOUD_SYNCED)
        if (
            isAdminOrOwner &&
            canMigrateCurrentSource &&
            localValidKey != null &&
            alreadyAutoMigratedKey != localValidKey
        ) {
            return RemoteSnapshotAction.AutoMigrateLocalKey(localValidKey)
        }

        if (allowAutoMigrateFromCloudSynced && currentState.hasActiveKey) {
            // Preserve local key during pending (default) DB migration on non-admin devices until an owner uploads
            return RemoteSnapshotAction.NoOp
        }

        if (currentState.source == GeminiKeySource.CLOUD_SYNCED || (!isAdminOrOwner && currentState.hasActiveKey)) {
            return RemoteSnapshotAction.ClearLocalSyncedKey
        }

        return RemoteSnapshotAction.NoOp
    }

    /**
     * Streams the single private document `private_ai_config/gemini` for signed-in authorized staff.
     * Caller MUST only collect while Firebase Auth session is active and staff role is verified.
     */
    fun streamGeminiKeyConfig(context: Context): Flow<RemoteGeminiKeySnapshot> = callbackFlow {
        val appContext = context.applicationContext
        val isReady = runCatching {
            FirebaseApp.getApps(appContext).isNotEmpty() &&
                FirebaseAuth.getInstance().currentUser != null
        }.getOrDefault(false)

        if (!isReady) {
            close()
            return@callbackFlow
        }

        val firestore = runCatching { FirestoreProvider.getDatabase(appContext) }.getOrNull()
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        AiServiceConfig.setCloudListenerActive(true)
        val registration: ListenerRegistration = firestore
            .collection(COLLECTION_PRIVATE_AI_CONFIG)
            .document(DOC_GEMINI)
            .addSnapshotListener(MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    val safeMsg = AiServiceConfig.redactForLog(error.message)
                    Log.w(TAG, "private_ai_config/gemini snapshot error: $safeMsg")
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        AiServiceConfig.setLastSyncError("Cloud AI key sync requires authorized staff sign-in.")
                    } else {
                        AiServiceConfig.setLastSyncError(safeMsg.ifBlank { "Cloud sync temporarily unavailable." })
                    }
                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener
                val fromCache = snapshot.metadata.isFromCache
                if (!snapshot.exists()) {
                    trySend(RemoteGeminiKeySnapshot(exists = false, isFromCache = fromCache))
                    return@addSnapshotListener
                }

                val key = AiServiceConfig.sanitizeUserApiKey(snapshot.getString(FIELD_GEMINI_API_KEY))
                val updatedByEmail = snapshot.getString(FIELD_UPDATED_BY_EMAIL)?.trim().orEmpty()
                val updatedByName = snapshot.getString(FIELD_UPDATED_BY_NAME)?.trim().orEmpty()
                val updatedAtMs = snapshot
                    .getTimestamp(FIELD_UPDATED_AT, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()
                    ?.time
                    ?: 0L

                trySend(
                    RemoteGeminiKeySnapshot(
                        exists = true,
                        apiKey = key,
                        updatedByEmail = updatedByEmail,
                        updatedByName = updatedByName,
                        updatedAtMs = updatedAtMs,
                        isFromCache = fromCache
                    )
                )
            }

        awaitClose {
            registration.remove()
            AiServiceConfig.setCloudListenerActive(false)
        }
    }

    /**
     * Reconciles a received remote snapshot into [AiServiceConfig] and triggers one-time migration
     * if an Admin/Owner device had a pre-existing local key before cloud sync existed.
     */
    suspend fun applyRemoteSnapshot(
        context: Context,
        snapshot: RemoteGeminiKeySnapshot,
        isAdminOrOwner: Boolean
    ) {
        val appContext = context.applicationContext
        val action = decideRemoteSnapshotAction(
            snapshot = snapshot,
            currentState = AiServiceConfig.keyState.value,
            isAdminOrOwner = isAdminOrOwner,
            alreadyAutoMigratedKey = lastAutoMigratedKey,
            allowAutoMigrateFromCloudSynced = com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(appContext) &&
                com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(appContext) &&
                com.example.util.DeviceRoleHelper.isTabletDevice(appContext)
        )

        when (action) {
            is RemoteSnapshotAction.ApplyCloudKey -> {
                lastAutoMigratedKey = action.apiKey
                AiServiceConfig.applyCloudSyncedKey(
                    context = appContext,
                    rawKey = action.apiKey,
                    updatedByEmail = action.updatedByEmail,
                    updatedByName = action.updatedByName,
                    updatedAtMs = action.updatedAtMs,
                    isFromServer = action.isFromServer
                )
            }

            is RemoteSnapshotAction.AutoMigrateLocalKey -> {
                lastAutoMigratedKey = action.localKey
                val auth = AuthManager.getInstance(appContext)
                val email = auth.getActiveSessionEmail().ifBlank { auth.currentUser.value?.email.orEmpty() }
                val name = auth.currentUser.value?.displayName.orEmpty()
                Log.i(TAG, "Auto-syncing existing Admin/Owner local Gemini key to private_ai_config/gemini")
                saveAndSyncGeminiKey(
                    context = appContext,
                    rawKey = action.localKey,
                    updatedByEmail = email,
                    updatedByName = name
                )
            }

            RemoteSnapshotAction.ClearLocalSyncedKey -> {
                lastAutoMigratedKey = null
                AiServiceConfig.clearSyncedKeyFromServer(appContext)
            }

            RemoteSnapshotAction.NoOp -> {
                if (!snapshot.isFromCache) {
                    AiServiceConfig.markServerSnapshotReceived()
                }
            }
        }
    }

    /**
     * Admin / Owner action: validates, saves locally for immediate use, and pushes to Firestore
     * (`private_ai_config/gemini`) so all authorized phone and tablet devices receive it live.
     */
    suspend fun saveAndSyncGeminiKey(
        context: Context,
        rawKey: String,
        updatedByEmail: String? = null,
        updatedByName: String? = null
    ): GeminiKeyCloudWriteResult {
        val appContext = context.applicationContext
        val authManager = AuthManager.getInstance(appContext)
        if (!authManager.isOwnerOrAdminDevice()) {
            return GeminiKeyCloudWriteResult.PermissionDenied(
                "Only Store Owner or Admin can save or change the synced Gemini API key."
            )
        }

        val validKey = AiServiceConfig.validateUserApiKeyForCloudSync(rawKey)
            ?: return GeminiKeyCloudWriteResult.InvalidKey(
                "Please paste a valid Google AI Studio Gemini API key (${AiServiceConfig.MIN_CLOUD_KEY_LENGTH}–${AiServiceConfig.MAX_CLOUD_KEY_LENGTH} chars)."
            )

        val resolvedEmail = (updatedByEmail?.takeIf { it.isNotBlank() }
            ?: authManager.getActiveSessionEmail()
            ?: authManager.currentUser.value?.email.orEmpty())
            .trim()
            .lowercase(Locale.ROOT)
        val resolvedName = (updatedByName?.takeIf { it.isNotBlank() }
            ?: authManager.currentUser.value?.displayName.orEmpty())
            .trim()

        // Always save locally first so AI features on this device start working immediately.
        AiServiceConfig.setUserGeminiApiKey(
            context = appContext,
            rawKey = validKey,
            source = GeminiKeySource.LOCAL_ONLY,
            updatedByEmail = resolvedEmail,
            updatedByName = resolvedName,
            updatedAtMs = System.currentTimeMillis(),
            clearSyncError = true
        )

        val firestore = runCatching {
            if (FirebaseApp.getApps(appContext).isNotEmpty() && FirebaseAuth.getInstance().currentUser != null) {
                FirestoreProvider.getDatabase(appContext)
            } else {
                null
            }
        }.getOrNull()

        if (firestore == null) {
            val msg = "Saved on this device. Sign in online to sync to your other devices."
            AiServiceConfig.setLastSyncError(msg)
            return GeminiKeyCloudWriteResult.SavedLocallyPendingCloud(validKey, msg)
        }

        return try {
            val payload = buildCloudPayload(
                rawKey = validKey,
                updatedByEmail = resolvedEmail,
                updatedByName = resolvedName
            )
            firestore.collection(COLLECTION_PRIVATE_AI_CONFIG)
                .document(DOC_GEMINI)
                .set(payload)
                .await()

            val nowMs = System.currentTimeMillis()
            lastAutoMigratedKey = validKey
            AiServiceConfig.applyCloudSyncedKey(
                context = appContext,
                rawKey = validKey,
                updatedByEmail = resolvedEmail,
                updatedByName = resolvedName,
                updatedAtMs = nowMs,
                isFromServer = true
            )
            GeminiKeyCloudWriteResult.Synced(apiKey = validKey, updatedAtMs = nowMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fsError = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                val msg = "Permission denied: only Store Owner or Admin can sync the AI key."
                Log.w(TAG, "saveAndSyncGeminiKey denied by Firestore rules.")
                AiServiceConfig.setLastSyncError(msg)
                GeminiKeyCloudWriteResult.PermissionDenied(msg)
            } else {
                val safeMsg = AiServiceConfig.redactForLog(e.message, explicitSecret = validKey)
                    .ifBlank { "Saved on this device; will sync when internet reconnects." }
                Log.w(TAG, "saveAndSyncGeminiKey cloud write failed: $safeMsg")
                AiServiceConfig.setLastSyncError(safeMsg)
                GeminiKeyCloudWriteResult.SavedLocallyPendingCloud(validKey, safeMsg)
            }
        }
    }

    /**
     * Admin / Owner action: deletes `private_ai_config/gemini` in Firestore and clears the local
     * key so every connected phone and tablet automatically reverts to Firebase AI Logic.
     */
    suspend fun clearSyncedGeminiKey(context: Context): GeminiKeyCloudClearResult {
        val appContext = context.applicationContext
        val authManager = AuthManager.getInstance(appContext)
        if (!authManager.isOwnerOrAdminDevice()) {
            return GeminiKeyCloudClearResult.PermissionDenied(
                "Only Store Owner or Admin can clear the synced Gemini API key."
            )
        }

        lastAutoMigratedKey = null
        val firestore = runCatching {
            if (FirebaseApp.getApps(appContext).isNotEmpty() && FirebaseAuth.getInstance().currentUser != null) {
                FirestoreProvider.getDatabase(appContext)
            } else {
                null
            }
        }.getOrNull()

        if (firestore == null) {
            AiServiceConfig.clearUserGeminiApiKey(appContext)
            val msg = "Cleared on this device. Connect to internet to clear other devices."
            AiServiceConfig.setLastSyncError(msg)
            return GeminiKeyCloudClearResult.ClearedLocallyPendingCloud(msg)
        }

        return try {
            firestore.collection(COLLECTION_PRIVATE_AI_CONFIG)
                .document(DOC_GEMINI)
                .delete()
                .await()
            AiServiceConfig.clearSyncedKeyFromServer(appContext)
            GeminiKeyCloudClearResult.ClearedEverywhere
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fsError = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError?.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                AiServiceConfig.clearSyncedKeyFromServer(appContext)
                GeminiKeyCloudClearResult.ClearedEverywhere
            } else if (fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                val msg = "Permission denied: only Store Owner or Admin can clear the synced AI key."
                Log.w(TAG, "clearSyncedGeminiKey denied by Firestore rules.")
                AiServiceConfig.setLastSyncError(msg)
                GeminiKeyCloudClearResult.PermissionDenied(msg)
            } else {
                AiServiceConfig.clearUserGeminiApiKey(appContext)
                val safeMsg = AiServiceConfig.redactForLog(e.message)
                    .ifBlank { "Cleared on this device; could not reach cloud right now." }
                Log.w(TAG, "clearSyncedGeminiKey cloud delete failed: $safeMsg")
                AiServiceConfig.setLastSyncError(safeMsg)
                GeminiKeyCloudClearResult.ClearedLocallyPendingCloud(safeMsg)
            }
        }
    }

    internal fun resetAutoMigrationStateForTest() {
        lastAutoMigratedKey = null
    }
}
