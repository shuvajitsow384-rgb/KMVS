package com.example.data.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SyncStatus {
    LIVE_ACTIVE, // Live Firestore Sync Active
    SYNCING,     // Sync in progress
    OFFLINE,     // Network offline
    ERROR        // Encountered Firestore or sync error
}

data class SyncLog(
    val timestamp: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false,
    val details: String = ""
)

object DataSyncManager {
    private val _syncStatus = MutableStateFlow(SyncStatus.OFFLINE)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _pendingSyncCount = MutableStateFlow(0)
    val pendingSyncCount: StateFlow<Int> = _pendingSyncCount.asStateFlow()

    private val _lastSyncTimestamp = MutableStateFlow<Long?>(null)
    val lastSyncTimestamp: StateFlow<Long?> = _lastSyncTimestamp.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _isServingFromCache = MutableStateFlow(true)
    val isServingFromCache: StateFlow<Boolean> = _isServingFromCache.asStateFlow()

    private val _logs = MutableStateFlow<List<SyncLog>>(emptyList())
    val logs: StateFlow<List<SyncLog>> = _logs.asStateFlow()

    fun setStatus(status: SyncStatus) {
        _syncStatus.value = status
    }

    fun setPendingCount(count: Int) {
        _pendingSyncCount.value = count
    }

    fun recordCacheOnly(
        message: String = "Serving cached data (awaiting cloud server)",
        clearError: Boolean = false
    ) {
        _isServingFromCache.value = true
        if (clearError) {
            _lastError.value = null
            _syncStatus.value = SyncStatus.OFFLINE
        } else if (_syncStatus.value == SyncStatus.LIVE_ACTIVE || _syncStatus.value == SyncStatus.SYNCING) {
            _syncStatus.value = SyncStatus.OFFLINE
        }
        val latest = _logs.value.firstOrNull()
        if (latest == null || latest.message != message) {
            addLog(message, isError = false)
        }
    }

    fun recordCloudReachable(message: String = "Connected to Firebase Cloud server") {
        _isServingFromCache.value = false
        _lastError.value = null
        _lastSyncTimestamp.value = System.currentTimeMillis()
        if (_syncStatus.value != SyncStatus.SYNCING) {
            _syncStatus.value = SyncStatus.LIVE_ACTIVE
        }
        val latest = _logs.value.firstOrNull()
        if (latest == null || latest.message != message) {
            addLog(message, isError = false)
        }
    }

    fun recordSuccess(message: String = "Sync completed successfully") {
        _isServingFromCache.value = false
        _lastSyncTimestamp.value = System.currentTimeMillis()
        _lastError.value = null
        _syncStatus.value = SyncStatus.LIVE_ACTIVE
        addLog(message, isError = false)
    }

    fun recordError(errorMsg: String, details: String = "", error: Throwable? = null) {
        if (com.example.util.FirestoreSyncErrorHelper.isCancellationError(error) ||
            com.example.util.FirestoreSyncErrorHelper.isCancellationMessage(errorMsg)
        ) {
            return
        }
        _isServingFromCache.value = true
        _lastError.value = errorMsg
        _syncStatus.value = SyncStatus.ERROR
        addLog(errorMsg, isError = true, details = details)
    }

    fun clearError() {
        _lastError.value = null
        if (_syncStatus.value == SyncStatus.ERROR) {
            _syncStatus.value = if (_isServingFromCache.value) SyncStatus.OFFLINE else SyncStatus.LIVE_ACTIVE
        }
    }

    private fun addLog(message: String, isError: Boolean, details: String = "") {
        val newLog = SyncLog(message = message, isError = isError, details = details)
        val current = _logs.value.toMutableList()
        current.add(0, newLog)
        if (current.size > 50) {
            current.removeAt(current.size - 1)
        }
        _logs.value = current
    }
}
