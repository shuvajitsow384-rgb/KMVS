package com.example.util

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Persists a snapshot of pre-existing local Room record IDs on non-tablet devices (phones) when
 * bound to `(default)` before migration completes so phones never mark or upload old records
 * carried over from the previous named Firestore database.
 */
object PhoneOldRecordGuard {
    private const val TAG = "PhoneOldRecordGuard"
    private const val SNAPSHOT_FILE_NAME = "phone_pre_default_migration_old_ids.json"

    private val lock = Any()

    @Volatile
    private var cachedSnapshot: Snapshot? = null

    data class Snapshot(
        val capturedAtMs: Long = 0L,
        val idsByTable: Map<String, Set<String>> = emptyMap()
    ) {
        val isActive: Boolean
            get() = capturedAtMs > 0L

        val totalBlockedCount: Int
            get() = idsByTable.values.sumOf { it.size }
    }

    private fun snapshotFile(context: Context): File =
        File(context.applicationContext.filesDir, SNAPSHOT_FILE_NAME)

    fun hasSnapshot(context: Context): Boolean {
        return loadSnapshot(context).isActive
    }

    fun loadSnapshot(context: Context): Snapshot {
        cachedSnapshot?.let { return it }
        synchronized(lock) {
            cachedSnapshot?.let { return it }
            val file = snapshotFile(context)
            if (!file.exists()) {
                return Snapshot().also { cachedSnapshot = it }
            }
            val parsed = runCatching {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                val capturedAt = root.optLong("capturedAtMs", 0L)
                val tablesObj = root.optJSONObject("idsByTable") ?: JSONObject()
                val map = LinkedHashMap<String, Set<String>>()
                val keys = tablesObj.keys()
                while (keys.hasNext()) {
                    val table = keys.next()
                    val arr = tablesObj.optJSONArray(table) ?: continue
                    val set = HashSet<String>(arr.length())
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i, "").trim()
                        if (id.isNotEmpty()) set.add(id)
                    }
                    if (set.isNotEmpty()) {
                        map[table] = set
                    }
                }
                Snapshot(capturedAtMs = capturedAt, idsByTable = map)
            }.getOrElse { err ->
                Log.w(TAG, "Failed to read PhoneOldRecordGuard snapshot: ${err.message}")
                Snapshot()
            }
            cachedSnapshot = parsed
            return parsed
        }
    }

    fun saveSnapshotIfAbsent(
        context: Context,
        idsByTable: Map<String, Set<String>>,
        capturedAtMs: Long = System.currentTimeMillis()
    ): Boolean {
        synchronized(lock) {
            val file = snapshotFile(context)
            if (file.exists() && loadSnapshot(context).isActive) {
                return false
            }
            val cleanMap = LinkedHashMap<String, Set<String>>()
            for ((table, ids) in idsByTable) {
                val filtered = ids.mapNotNull { it.trim().takeIf { s -> s.isNotEmpty() } }.toSet()
                if (filtered.isNotEmpty()) {
                    cleanMap[table] = filtered
                }
            }
            val root = JSONObject().apply {
                put("capturedAtMs", capturedAtMs)
                put("idsByTable", JSONObject().apply {
                    for ((table, ids) in cleanMap) {
                        put(table, JSONArray().apply { ids.forEach { put(it) } })
                    }
                })
            }
            val tempFile = File(file.parentFile, "$SNAPSHOT_FILE_NAME.tmp")
            tempFile.writeText(root.toString(), Charsets.UTF_8)
            if (!tempFile.renameTo(file)) {
                file.writeText(root.toString(), Charsets.UTF_8)
                tempFile.delete()
            }
            cachedSnapshot = Snapshot(capturedAtMs = capturedAtMs, idsByTable = cleanMap)
            return true
        }
    }

    fun isOldRecordBlocked(context: Context, table: String, id: String): Boolean {
        if (DeviceRoleHelper.isTabletDevice(context)) return false
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return false
        val snap = loadSnapshot(context)
        if (!snap.isActive) return false
        return snap.idsByTable[table]?.contains(cleanId) == true
    }

    fun clearSnapshot(context: Context) {
        synchronized(lock) {
            cachedSnapshot = Snapshot()
            runCatching { snapshotFile(context).delete() }
        }
    }

    fun resetCacheForTest() {
        synchronized(lock) {
            cachedSnapshot = null
        }
    }
}
