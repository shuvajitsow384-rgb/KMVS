package com.example.data.ai

import android.content.Context
import android.util.Log
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.Product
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

data class VoiceAliasEntry(
    val id: String,
    val phraseNormalized: String,
    val displayPhrase: String,
    val productId: String,
    val productName: String,
    val useCount: Int = 1,
    val updatedAtMs: Long = 0L
)

/**
 * Stores shop-specific learned voice pronunciations ("spoken phrase -> productId") locally in
 * private app storage for instant offline matching and syncs them live via Firestore
 * (`voice_aliases/{aliasId}`) across all authorized staff phones and tablets.
 */
object VoiceAliasStore {
    private const val TAG = "VoiceAliasStore"

    const val COLLECTION_VOICE_ALIASES = "voice_aliases"
    private const val PREFS_NAME = "voice_billing_aliases_v1"
    private const val KEY_ALIASES_JSON = "aliases_json"

    const val FIELD_PHRASE_NORMALIZED = "phraseNormalized"
    const val FIELD_DISPLAY_PHRASE = "displayPhrase"
    const val FIELD_PRODUCT_ID = "productId"
    const val FIELD_PRODUCT_NAME = "productName"
    const val FIELD_USE_COUNT = "useCount"
    const val FIELD_UPDATED_AT = "updatedAt"

    const val MIN_PHRASE_LENGTH = 2
    const val MAX_PHRASE_LENGTH = 80
    const val MAX_PRODUCT_ID_LENGTH = 128
    const val MAX_PRODUCT_NAME_LENGTH = 160
    const val MAX_USE_COUNT = 100_000
    const val MAX_LOCAL_ALIASES = 300

    private val _aliases = MutableStateFlow<Map<String, VoiceAliasEntry>>(emptyMap())
    val aliases: StateFlow<Map<String, VoiceAliasEntry>> = _aliases.asStateFlow()

    @Volatile
    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            val appContext = context.applicationContext
            _aliases.value = readLocalCache(appContext)
            isInitialized = true
        }
    }

    /**
     * Normalizes a spoken phrase (English, Bengali, or Banglish) into a canonical lookup key.
     */
    fun normalizePhrase(rawPhrase: String): String {
        val cleaned = rawPhrase
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\u0980-\\u09FF\\s]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.take(MAX_PHRASE_LENGTH).trim()
    }

    /**
     * Builds a deterministic Firestore document ID matching `^[a-zA-Z0-9_-]{1,96}$` for both
     * Latin and Bengali phrases.
     */
    fun buildDeterministicAliasId(rawPhrase: String): String? {
        val normalized = normalizePhrase(rawPhrase)
        if (normalized.length < MIN_PHRASE_LENGTH) return null

        val asciiSlug = normalized
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(48)

        val hashSuffix = sha256Hex(normalized).take(12)
        val combined = if (asciiSlug.isNotBlank()) {
            "va_${asciiSlug}_$hashSuffix"
        } else {
            "va_bn_$hashSuffix"
        }
        return combined.take(96)
    }

    /**
     * Builds the exact Firestore write map matching `isValidVoiceAlias(data)` in `firestore.rules`.
     */
    fun buildCloudPayload(
        rawPhrase: String,
        productId: String,
        productName: String,
        useCount: Int = 1,
        updatedAtValue: Any = FieldValue.serverTimestamp()
    ): Pair<String, Map<String, Any>>? {
        val normalized = normalizePhrase(rawPhrase)
        if (normalized.length < MIN_PHRASE_LENGTH) return null
        val aliasId = buildDeterministicAliasId(normalized) ?: return null

        val cleanDisplay = rawPhrase.trim().replace(Regex("\\s+"), " ").take(MAX_PHRASE_LENGTH).trim()
        val display = if (cleanDisplay.length >= MIN_PHRASE_LENGTH) cleanDisplay else normalized
        val cleanProductId = productId.trim().take(MAX_PRODUCT_ID_LENGTH)
        val cleanProductName = productName.trim().take(MAX_PRODUCT_NAME_LENGTH)
        if (cleanProductId.isBlank() || cleanProductName.isBlank()) return null

        val safeUseCount = useCount.coerceIn(1, MAX_USE_COUNT)
        val payload = linkedMapOf<String, Any>(
            FIELD_PHRASE_NORMALIZED to normalized,
            FIELD_DISPLAY_PHRASE to display,
            FIELD_PRODUCT_ID to cleanProductId,
            FIELD_PRODUCT_NAME to cleanProductName,
            FIELD_USE_COUNT to safeUseCount,
            FIELD_UPDATED_AT to updatedAtValue
        )
        return aliasId to payload
    }

    /**
     * Finds the best learned alias matching a spoken product phrase (exact or contained phrase match).
     */
    fun findMatchingAlias(
        spokenPhrase: String,
        aliasMap: Map<String, VoiceAliasEntry> = _aliases.value
    ): VoiceAliasEntry? {
        if (aliasMap.isEmpty()) return null
        val normalized = normalizePhrase(spokenPhrase)
        if (normalized.length < MIN_PHRASE_LENGTH) return null

        // 1. Direct normalized phrase match
        aliasMap.values.firstOrNull { it.phraseNormalized == normalized }?.let { return it }

        // 2. Deterministic ID lookup
        buildDeterministicAliasId(normalized)?.let { id ->
            aliasMap[id]?.let { return it }
        }

        // 3. Token-boundary containment (longest learned phrase wins)
        val paddedInput = " $normalized "
        return aliasMap.values
            .filter { entry ->
                entry.phraseNormalized.length >= 3 &&
                    paddedInput.contains(" ${entry.phraseNormalized} ")
            }
            .maxByOrNull { it.phraseNormalized.length * 10 + it.useCount.coerceAtMost(50) }
    }

    /**
     * Saves a learned alias locally immediately and syncs it to Firestore `voice_aliases/{aliasId}`
     * when online and authenticated. Returns the saved [VoiceAliasEntry] (or null if invalid).
     */
    suspend fun learnAlias(
        context: Context,
        spokenPhrase: String,
        product: Product
    ): VoiceAliasEntry? {
        val appContext = context.applicationContext
        init(appContext)

        val normalized = normalizePhrase(spokenPhrase)
        val aliasId = buildDeterministicAliasId(normalized) ?: return null
        val existing = _aliases.value[aliasId]
        val nextCount = ((existing?.useCount ?: 0) + 1).coerceIn(1, MAX_USE_COUNT)
        val productName = product.nameEn.ifBlank { product.nameBn }.trim().ifBlank { "Item" }

        val built = buildCloudPayload(
            rawPhrase = spokenPhrase,
            productId = product.id,
            productName = productName,
            useCount = nextCount
        ) ?: return null

        val nowMs = System.currentTimeMillis()
        val displayPhrase = (built.second[FIELD_DISPLAY_PHRASE] as? String) ?: normalized
        val entry = VoiceAliasEntry(
            id = aliasId,
            phraseNormalized = normalized,
            displayPhrase = displayPhrase,
            productId = product.id.trim().take(MAX_PRODUCT_ID_LENGTH),
            productName = productName.take(MAX_PRODUCT_NAME_LENGTH),
            useCount = nextCount,
            updatedAtMs = nowMs
        )

        upsertLocal(appContext, entry)

        val firestore = getAuthenticatedFirestoreOrNull(appContext) ?: return entry
        try {
            firestore.collection(COLLECTION_VOICE_ALIASES)
                .document(built.first)
                .set(built.second)
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud save for voice alias failed (kept locally): ${e.message}")
        }
        return entry
    }

    /**
     * Deletes a learned alias locally immediately and removes it from Firestore across devices.
     */
    suspend fun deleteAlias(context: Context, aliasId: String): Boolean {
        val appContext = context.applicationContext
        init(appContext)
        val cleanId = aliasId.trim()
        if (cleanId.isBlank()) return false

        removeLocal(appContext, cleanId)

        val firestore = getAuthenticatedFirestoreOrNull(appContext) ?: return true
        return try {
            firestore.collection(COLLECTION_VOICE_ALIASES)
                .document(cleanId)
                .delete()
                .await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fsError = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError?.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                true
            } else {
                Log.w(TAG, "Cloud delete for voice alias failed: ${e.message}")
                false
            }
        }
    }

    /**
     * Streams the staff-only `voice_aliases` collection live for authorized devices.
     */
    fun streamVoiceAliases(context: Context): Flow<Map<String, VoiceAliasEntry>> = callbackFlow {
        val appContext = context.applicationContext
        init(appContext)
        val firestore = getAuthenticatedFirestoreOrNull(appContext)
        if (firestore == null) {
            close()
            return@callbackFlow
        }

        val registration: ListenerRegistration = firestore
            .collection(COLLECTION_VOICE_ALIASES)
            .addSnapshotListener(MetadataChanges.EXCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "voice_aliases snapshot listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                if (snapshot.metadata.isFromCache && snapshot.isEmpty && _aliases.value.isNotEmpty()) {
                    return@addSnapshotListener
                }

                val mapped = linkedMapOf<String, VoiceAliasEntry>()
                snapshot.documents.forEach { doc ->
                    parseDocument(doc)?.let { entry ->
                        mapped[entry.id] = entry
                    }
                }
                trySend(mapped)
            }

        awaitClose {
            registration.remove()
        }
    }

    fun applyRemoteAliases(context: Context, remote: Map<String, VoiceAliasEntry>) {
        val appContext = context.applicationContext
        init(appContext)
        val merged = if (com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(appContext) || remote.isEmpty()) {
            // Protect local aliases while (default) DB migration upload is pending or remote is still empty
            val combined = LinkedHashMap<String, VoiceAliasEntry>(_aliases.value)
            combined.putAll(remote)
            combined
        } else {
            remote
        }
        val trimmed = merged.values
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_LOCAL_ALIASES)
            .associateBy { it.id }
        _aliases.value = trimmed
        writeLocalCache(appContext, trimmed)
    }

    suspend fun repushAllLocalAliasesToCloud(context: Context): Result<Int> {
        val appContext = context.applicationContext
        init(appContext)
        val localEntries = _aliases.value.values.toList()
        if (localEntries.isEmpty()) return Result.success(0)
        val firestore = getAuthenticatedFirestoreOrNull(appContext)
            ?: return Result.failure(IllegalStateException("Not authenticated for voice alias sync"))
        return try {
            var uploaded = 0
            for (chunk in localEntries.chunked(100)) {
                val batch = firestore.batch()
                var chunkOps = 0
                for (entry in chunk) {
                    val built = buildCloudPayload(
                        rawPhrase = entry.displayPhrase.ifBlank { entry.phraseNormalized },
                        productId = entry.productId,
                        productName = entry.productName,
                        useCount = entry.useCount
                    ) ?: continue
                    batch.set(
                        firestore.collection(COLLECTION_VOICE_ALIASES).document(built.first),
                        built.second,
                        com.google.firebase.firestore.SetOptions.merge()
                    )
                    chunkOps++
                }
                if (chunkOps > 0) {
                    batch.commit().await()
                    uploaded += chunkOps
                }
            }
            Result.success(uploaded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "repushAllLocalAliasesToCloud failed: ${e.message}")
            Result.failure(e)
        }
    }

    fun clearSessionOnSignOut(context: Context) {
        _aliases.value = emptyMap()
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ALIASES_JSON)
                .apply()
        }
    }

    internal fun setAliasesForTest(entries: Map<String, VoiceAliasEntry>) {
        _aliases.value = entries
    }

    private fun parseDocument(doc: DocumentSnapshot): VoiceAliasEntry? {
        val phraseNormalized = doc.getString(FIELD_PHRASE_NORMALIZED)?.trim().orEmpty()
        val displayPhrase = doc.getString(FIELD_DISPLAY_PHRASE)?.trim().orEmpty()
        val productId = doc.getString(FIELD_PRODUCT_ID)?.trim().orEmpty()
        val productName = doc.getString(FIELD_PRODUCT_NAME)?.trim().orEmpty()
        if (phraseNormalized.length < MIN_PHRASE_LENGTH || productId.isBlank()) return null

        val useCount = (doc.getLong(FIELD_USE_COUNT)?.toInt() ?: 1).coerceIn(1, MAX_USE_COUNT)
        val updatedAtMs = doc
            .getTimestamp(FIELD_UPDATED_AT, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()
            ?.time
            ?: 0L

        return VoiceAliasEntry(
            id = doc.id,
            phraseNormalized = phraseNormalized,
            displayPhrase = displayPhrase.ifBlank { phraseNormalized },
            productId = productId,
            productName = productName.ifBlank { productId },
            useCount = useCount,
            updatedAtMs = updatedAtMs
        )
    }

    private fun upsertLocal(context: Context, entry: VoiceAliasEntry) {
        val next = _aliases.value.toMutableMap()
        next[entry.id] = entry
        val trimmed = next.values
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_LOCAL_ALIASES)
            .associateBy { it.id }
        _aliases.value = trimmed
        writeLocalCache(context, trimmed)
    }

    private fun removeLocal(context: Context, aliasId: String) {
        val next = _aliases.value.toMutableMap()
        next.remove(aliasId)
        _aliases.value = next
        writeLocalCache(context, next)
    }

    private fun getAuthenticatedFirestoreOrNull(appContext: Context) = runCatching {
        if (FirebaseApp.getApps(appContext).isNotEmpty() && FirebaseAuth.getInstance().currentUser != null) {
            FirestoreProvider.getDatabase(appContext)
        } else {
            null
        }
    }.getOrNull()

    private fun readLocalCache(appContext: Context): Map<String, VoiceAliasEntry> {
        return runCatching {
            val raw = appContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ALIASES_JSON, null)
                .orEmpty()
            if (raw.isBlank()) return emptyMap()
            val array = JSONArray(raw)
            val result = linkedMapOf<String, VoiceAliasEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val phraseNorm = obj.optString(FIELD_PHRASE_NORMALIZED).trim()
                val productId = obj.optString(FIELD_PRODUCT_ID).trim()
                if (id.isBlank() || phraseNorm.length < MIN_PHRASE_LENGTH || productId.isBlank()) continue
                result[id] = VoiceAliasEntry(
                    id = id,
                    phraseNormalized = phraseNorm,
                    displayPhrase = obj.optString(FIELD_DISPLAY_PHRASE).trim().ifBlank { phraseNorm },
                    productId = productId,
                    productName = obj.optString(FIELD_PRODUCT_NAME).trim().ifBlank { productId },
                    useCount = obj.optInt(FIELD_USE_COUNT, 1).coerceIn(1, MAX_USE_COUNT),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun writeLocalCache(appContext: Context, entries: Map<String, VoiceAliasEntry>) {
        runCatching {
            val array = JSONArray()
            entries.values.forEach { entry ->
                array.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put(FIELD_PHRASE_NORMALIZED, entry.phraseNormalized)
                        put(FIELD_DISPLAY_PHRASE, entry.displayPhrase)
                        put(FIELD_PRODUCT_ID, entry.productId)
                        put(FIELD_PRODUCT_NAME, entry.productName)
                        put(FIELD_USE_COUNT, entry.useCount)
                        put("updatedAtMs", entry.updatedAtMs)
                    }
                )
            }
            appContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ALIASES_JSON, array.toString())
                .apply()
        }
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
