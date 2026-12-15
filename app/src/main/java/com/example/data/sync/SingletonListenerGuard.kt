package com.example.data.sync

/**
 * Pure-Kotlin app-wide singleton guard ensuring Firestore snapshot listeners are registered
 * strictly once per active `(uid, databaseId)` session and are NEVER torn down or restarted
 * on screen navigation, Compose recomposition, Activity rotation, or lifecycle resume.
 */
class SingletonListenerGuard {

    sealed class AcquireDecision {
        data class AlreadyActive(val activeScopeKey: String) : AcquireDecision()
        data class StartNew(
            val scopeKey: String,
            val previousScopeKey: String?,
            val startCountForScope: Int
        ) : AcquireDecision()
    }

    private val lock = Any()
    private var activeScopeKey: String? = null
    private var isSessionActive: Boolean = false
    private val startsByScope = LinkedHashMap<String, Int>()

    fun acquire(
        scopeKey: String,
        isActuallyRunning: Boolean,
        forceRestart: Boolean = false
    ): AcquireDecision = synchronized(lock) {
        val normalized = scopeKey.trim()
        require(normalized.isNotBlank()) { "scopeKey must not be blank" }

        if (!forceRestart && isSessionActive && activeScopeKey == normalized && isActuallyRunning) {
            return@synchronized AcquireDecision.AlreadyActive(normalized)
        }

        val previous = activeScopeKey
        val nextCount = (startsByScope[normalized] ?: 0) + 1
        startsByScope[normalized] = nextCount
        activeScopeKey = normalized
        isSessionActive = true
        AcquireDecision.StartNew(
            scopeKey = normalized,
            previousScopeKey = previous,
            startCountForScope = nextCount
        )
    }

    fun release(expectedScopeKey: String? = null) = synchronized(lock) {
        if (expectedScopeKey == null || activeScopeKey == expectedScopeKey.trim()) {
            isSessionActive = false
        }
    }

    fun resetScope(scopeKey: String? = null) = synchronized(lock) {
        if (scopeKey == null) {
            activeScopeKey = null
            isSessionActive = false
            startsByScope.clear()
        } else {
            val clean = scopeKey.trim()
            if (activeScopeKey == clean) {
                activeScopeKey = null
                isSessionActive = false
            }
        }
    }

    fun activeScope(): String? = synchronized(lock) {
        if (isSessionActive) activeScopeKey else null
    }

    fun startCount(scopeKey: String): Int = synchronized(lock) {
        startsByScope[scopeKey.trim()] ?: 0
    }
}
