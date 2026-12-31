package com.example.data.firestore

import android.content.Context
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Single source of truth for resolving the active Cloud Firestore database instance.
 * Reads `R.string.firestore_database_id` from `firebase_applet_config.xml` (configured to
 * `(default)` for the Spark plan) so both staff authentication (`AuthManager`) and store sync
 * (`FirestoreManager`) always bind to the same database instance.
 */
object FirestoreProvider {
    const val DEFAULT_DATABASE_ID = "(default)"
    const val DEFAULT_PROJECT_ID = "kmvs-49221"

    fun normalizeDatabaseId(configuredDatabaseId: String?): String {
        val clean = configuredDatabaseId?.trim().orEmpty()
        return clean.ifBlank { DEFAULT_DATABASE_ID }
    }

    fun resolveDatabaseId(context: Context): String {
        val raw = runCatching {
            context.getString(R.string.firestore_database_id)
        }.getOrNull()
        return normalizeDatabaseId(raw)
    }

    fun isDefaultDatabase(databaseId: String): Boolean {
        return normalizeDatabaseId(databaseId) == DEFAULT_DATABASE_ID
    }

    fun formatDatabaseBadgeLabel(databaseId: String, isBn: Boolean = false): String {
        val clean = normalizeDatabaseId(databaseId)
        if (clean == DEFAULT_DATABASE_ID) {
            return if (isBn) "(default) • Spark" else "(default) • Spark"
        }
        val shortSuffix = if (clean.length > 10) "…${clean.takeLast(7)}" else clean
        return if (isBn) {
            "Named DB ($shortSuffix)"
        } else {
            "Named DB ($shortSuffix)"
        }
    }

    fun wipeEpochPrefsKey(databaseId: String): String {
        val clean = normalizeDatabaseId(databaseId)
        return if (clean == DEFAULT_DATABASE_ID) {
            "last_applied_data_wipe_epoch"
        } else {
            "last_applied_data_wipe_epoch_$clean"
        }
    }

    fun getConnectedProjectId(): String {
        return runCatching {
            FirebaseApp.getInstance().options.projectId?.trim()?.ifBlank { null }
        }.getOrNull() ?: DEFAULT_PROJECT_ID
    }

    private val configuredInstances = java.util.concurrent.ConcurrentHashMap<String, FirebaseFirestore>()

    fun getDatabase(context: Context): FirebaseFirestore {
        val app = FirebaseApp.getInstance()
        val databaseId = resolveDatabaseId(context)
        val cacheKey = "${app.name}:$databaseId"
        return configuredInstances.getOrPut(cacheKey) {
            val instance = if (databaseId == DEFAULT_DATABASE_ID) {
                FirebaseFirestore.getInstance(app)
            } else {
                FirebaseFirestore.getInstance(app, databaseId)
            }
            runCatching {
                val settings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(
                        com.google.firebase.firestore.PersistentCacheSettings.newBuilder()
                            .setSizeBytes(100L * 1024L * 1024L)
                            .build()
                    )
                    .build()
                instance.firestoreSettings = settings
            }
            instance
        }
    }
}
