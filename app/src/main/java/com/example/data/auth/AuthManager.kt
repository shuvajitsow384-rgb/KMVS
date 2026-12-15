package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.data.repository.StoreRepository
import com.example.data.sync.SingletonListenerGuard
import com.example.data.sync.SyncWorker
import com.example.util.FirestoreReadTelemetry
import com.example.util.ListenerRestartReason
import com.example.util.getDocumentTracked
import com.example.util.getQueryTracked
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.PrintWriter
import java.io.StringWriter

class AuthManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _authState = MutableStateFlow<AuthUiState>(AuthUiState.Loading)
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    private val _isInitialCheckComplete = MutableStateFlow(false)
    val isInitialCheckComplete: StateFlow<Boolean> = _isInitialCheckComplete.asStateFlow()

    private val _currentUser = MutableStateFlow<AuthUser?>(null)
    val currentUser: StateFlow<AuthUser?> = _currentUser.asStateFlow()

    private val _lastDiagnostic = MutableStateFlow<DiagnosticReport?>(null)
    val lastDiagnostic: StateFlow<DiagnosticReport?> = _lastDiagnostic.asStateFlow()

    private val _pendingAccessRequests = MutableStateFlow<List<StaffAccessRequest>>(emptyList())
    val pendingAccessRequests: StateFlow<List<StaffAccessRequest>> = _pendingAccessRequests.asStateFlow()

    private val accessRequestsGuard = SingletonListenerGuard()
    private val accessListenerLock = Any()
    @Volatile
    private var reqListenerReg: ListenerRegistration? = null
    @Volatile
    private var usersListenerReg: ListenerRegistration? = null

    @Volatile
    private var cachedAppUsers: List<AppUserRecord>? = null
    @Volatile
    private var cachedAppUsersScopeKey: String? = null

    private val prefs = appContext.getSharedPreferences("amar_dukan_auth_prefs", Context.MODE_PRIVATE)
    private val uiPrefs = appContext.getSharedPreferences("amar_dukan_auth_ui_prefs", Context.MODE_PRIVATE)

    private val firebaseAuthStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        if (firebaseAuth.currentUser == null && _isInitialCheckComplete.value) {
            val current = _authState.value
            if (current is AuthUiState.Authenticated ||
                current is AuthUiState.Unassigned ||
                current is AuthUiState.Unrecognized
            ) {
                Log.i(TAG, "FirebaseAuth session ended; stopping sync and returning to Protected Store Gate.")
                StoreRepository.stopSyncIfInitialized()
                stopAccessRequestListener()
                invalidateAppUsersCache()
                SyncWorker.cancelPeriodicSync(appContext)
                clearCachedUser()
                _currentUser.value = null
                _authState.value = AuthUiState.Idle
            }
        }
    }

    init {
        FirestoreReadTelemetry.init(appContext)
        if (isFirebaseInitialized()) {
            try {
                FirebaseAuth.getInstance().addAuthStateListener(firebaseAuthStateListener)
            } catch (e: Exception) {
                Log.w(TAG, "Could not attach AuthStateListener", e)
            }
        }
        checkInitialAuth()
    }

    private fun checkInitialAuth() {
        scope.launch {
            try {
                if (!isFirebaseInitialized()) {
                    Log.w(TAG, "FirebaseApp is not initialized yet.")
                    val msg = "Firebase is not configured. Add app/google-services.json to sign in."
                    _lastDiagnostic.value = DiagnosticReport(
                        title = "Firebase Not Initialized",
                        message = msg,
                        details = "Firebase cannot start without google-services.json."
                    )
                    clearCachedUser()
                    _currentUser.value = null
                    _authState.value = AuthUiState.Error(msg, "Missing google-services.json")
                    return@launch
                }

                val auth = FirebaseAuth.getInstance()
                val currentFbUser = auth.currentUser
                if (currentFbUser == null) {
                    // Never bypass the Protected Store Gate using stale SharedPreferences cache.
                    clearCachedUser()
                    _currentUser.value = null
                    StoreRepository.stopSyncIfInitialized()
                    SyncWorker.cancelPeriodicSync(appContext)
                    _authState.value = AuthUiState.Idle
                    return@launch
                }

                // Verify the cached Firebase Auth session is still valid when online (bounded timeout so slow networks never freeze startup).
                try {
                    withTimeout(STARTUP_AUTH_NETWORK_TIMEOUT_MS) {
                        currentFbUser.reload().await()
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.w(TAG, "FirebaseUser.reload() timed out on startup; continuing with cached session.")
                } catch (e: FirebaseAuthException) {
                    val code = e.errorCode.uppercase()
                    if (code.contains("USER_NOT_FOUND") ||
                        code.contains("USER_DISABLED") ||
                        code.contains("USER_TOKEN_EXPIRED") ||
                        code.contains("INVALID_USER_TOKEN")
                    ) {
                        Log.w(TAG, "Stored Firebase session is no longer valid ($code); signing out.", e)
                        runCatching { auth.signOut() }
                        clearCachedUser()
                        _currentUser.value = null
                        StoreRepository.stopSyncIfInitialized()
                        SyncWorker.cancelPeriodicSync(appContext)
                        val msg = "Session expired [$code]. Please sign in again."
                        recordDiagnostic("Session Expired", e, msg)
                        _authState.value = AuthUiState.Error(msg, e.stackTraceToString(), e)
                        return@launch
                    }
                } catch (e: Exception) {
                    // Offline or transient reload failure: proceed to role check (uses cached session/owner fast-path).
                    Log.w(TAG, "FirebaseUser.reload() skipped (possibly offline): ${e.message}")
                }

                val verifiedFbUser = auth.currentUser
                if (verifiedFbUser != null) {
                    // Refresh ID token in the background if slow; wait briefly so fresh claims are ready when online.
                    try {
                        withTimeout(STARTUP_AUTH_NETWORK_TIMEOUT_MS) {
                            verifiedFbUser.getIdToken(true).await()
                        }
                    } catch (e: TimeoutCancellationException) {
                        Log.w(TAG, "ID token force-refresh timed out on startup; refreshing in background.")
                        scope.launch { runCatching { verifiedFbUser.getIdToken(true).await() } }
                    } catch (e: Exception) {
                        Log.w(TAG, "ID token force-refresh skipped on startup: ${e.message}")
                    }

                    val resolved = withTimeoutOrNull(STARTUP_ROLE_CHECK_HARD_CAP_MS) {
                        loadUserRoleAndDispatch(verifiedFbUser)
                    }
                    if (resolved == null) {
                        Log.w(TAG, "Startup role check hit ${STARTUP_ROLE_CHECK_HARD_CAP_MS}ms safety cap.")
                        val fallbackEmail = verifiedFbUser.email?.trim()?.lowercase().orEmpty()
                        val cached = loadCachedUserForSession(verifiedFbUser.uid, fallbackEmail)
                        if (cached != null) {
                            dispatchUserRole(cached)
                        } else {
                            val msg = "Startup verification timed out on slow network. Tap Retry to connect."
                            _authState.value = AuthUiState.Error(msg, "Timed out after ${STARTUP_ROLE_CHECK_HARD_CAP_MS}ms")
                        }
                    }
                } else {
                    clearCachedUser()
                    _currentUser.value = null
                    _authState.value = AuthUiState.Idle
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Failed during initial auth check", e)
                val msg = parseFirebaseAuthError(e)
                recordDiagnostic("Initial Auth Check Error", e, msg)
                _currentUser.value = null
                _authState.value = AuthUiState.Error(msg, e.stackTraceToString(), e)
            } finally {
                _isInitialCheckComplete.value = true
            }
        }
    }

    fun isFirebaseInitialized(): Boolean {
        return try {
            FirebaseApp.getApps(appContext).isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }

    fun hasActiveFirebaseSession(): Boolean {
        return isFirebaseInitialized() && try {
            FirebaseAuth.getInstance().currentUser != null
        } catch (_: Exception) {
            false
        }
    }

    fun getActiveSessionEmail(): String {
        return if (isFirebaseInitialized()) {
            try {
                FirebaseAuth.getInstance().currentUser?.email?.trim().orEmpty()
            } catch (_: Exception) {
                ""
            }
        } else {
            ""
        }
    }

    fun isAuthorizedStaff(): Boolean {
        return hasActiveFirebaseSession() && _authState.value is AuthUiState.Authenticated
    }

    fun isOwnerOrAdminDevice(): Boolean {
        if (!isAuthorizedStaff()) return false
        val user = (_authState.value as? AuthUiState.Authenticated)?.user ?: _currentUser.value
        return user != null && (user.role == UserRole.ADMIN || user.isPermanentAdmin)
    }

    suspend fun verifyOwnerOrAdminDevice(): Boolean {
        if (!isInitialCheckComplete.value) {
            isInitialCheckComplete.first { it }
        }
        return isOwnerOrAdminDevice()
    }

    suspend fun verifyAuthorizedStaff(): Boolean {
        if (!isInitialCheckComplete.value) {
            isInitialCheckComplete.first { it }
        }
        return isAuthorizedStaff()
    }

    fun reportUiError(message: String) {
        _authState.value = AuthUiState.Error(message)
    }

    fun clearUiError() {
        if (_authState.value is AuthUiState.Error) {
            _authState.value = AuthUiState.Idle
        }
    }

    data class AuthTokenClaims(
        val email: String = "",
        val uid: String = "",
        val emailVerified: Boolean? = null,
        val signInProvider: String = "",
        val tokenRefreshWarning: String? = null
    )

    suspend fun inspectCurrentTokenClaims(forceRefresh: Boolean = false): AuthTokenClaims = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) return@withContext AuthTokenClaims()
        val fbUser = FirebaseAuth.getInstance().currentUser ?: return@withContext AuthTokenClaims()
        var warning: String? = null
        val tokenResult = try {
            fbUser.getIdToken(forceRefresh).await()
        } catch (e: Exception) {
            warning = e.message
            runCatching { fbUser.getIdToken(false).await() }.getOrNull()
        }
        val claims = tokenResult?.claims.orEmpty()
        val verifiedClaim = (claims["email_verified"] as? Boolean) ?: fbUser.isEmailVerified
        val provider = tokenResult?.signInProvider
            ?.takeIf { it.isNotBlank() }
            ?: fbUser.providerData.firstOrNull { it.providerId != "firebase" }?.providerId
            ?: "unknown"
        AuthTokenClaims(
            email = (claims["email"] as? String)?.trim()?.ifBlank { null } ?: fbUser.email?.trim().orEmpty(),
            uid = fbUser.uid,
            emailVerified = verifiedClaim,
            signInProvider = provider,
            tokenRefreshWarning = warning
        )
    }

    suspend fun signInWithGoogle(context: Context, serverClientId: String = ""): Result<AuthUser> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) {
            val err = "Firebase is not initialized. Please add app/google-services.json to connect."
            recordDiagnostic("Google Sign-In Error (No Firebase)", Exception(err))
            _authState.value = AuthUiState.Error(err, "google-services.json missing in project")
            return@withContext Result.failure(Exception(err))
        }

        var currentStep = "Initializing Credential Manager"
        _authState.value = AuthUiState.Loading
        try {
            val activity = context.findActivity()
                ?: throw IllegalStateException("Google Sign-In requires an Activity context.")
            val credentialManager = CredentialManager.create(activity)

            // Resolve Web Client ID strictly from google-services.json default_web_client_id resource
            val webClientId = if (serverClientId.isNotBlank()) {
                serverClientId.trim()
            } else {
                resolveDefaultWebClientId(context)
            }
            if (webClientId.isBlank()) {
                val pid = currentFirebaseProjectId()
                throw IllegalStateException(
                    "Google Sign-In configuration error [16]: default_web_client_id is missing for Firebase project $pid."
                )
            }

            currentStep = "GetSignInWithGoogleOption"
            val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId)
                .build()
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build()

            val response: GetCredentialResponse = try {
                withContext(Dispatchers.Main) {
                    credentialManager.getCredential(context = activity, request = primaryRequest)
                }
            } catch (e: NoCredentialException) {
                Log.w(TAG, "NoCredentialException in $currentStep, trying GetGoogleIdOption fallback", e)
                currentStep = "GetGoogleIdOption (fallback)"
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                withContext(Dispatchers.Main) {
                    credentialManager.getCredential(context = activity, request = fallbackRequest)
                }
            }

            currentStep = "Parsing Google ID Token"
            val credential = response.credential
            val idToken = when {
                credential is CustomCredential && (
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL
                ) -> {
                    try {
                        val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                        googleIdTokenCredential.idToken
                    } catch (e: GoogleIdTokenParsingException) {
                        throw Exception("Failed to parse Google ID token in $currentStep: ${e.message}", e)
                    }
                }
                else -> {
                    try {
                        GoogleIdTokenCredential.createFrom(credential.data).idToken
                    } catch (e: Exception) {
                        throw Exception("Unrecognized credential type '${credential.type}' in $currentStep")
                    }
                }
            }

            currentStep = "Firebase signInWithCredential"
            val auth = FirebaseAuth.getInstance()
            val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
            val authResult = auth.signInWithCredential(firebaseCredential).await()
            val fbUser = authResult.user ?: throw Exception("Firebase returned null user in $currentStep")

            currentStep = "Refreshing Firebase ID token"
            runCatching { fbUser.getIdToken(true).await() }
                .onFailure { Log.w(TAG, "Post-Google-Sign-In token refresh warning: ${it.message}") }

            currentStep = "Verifying staff authorization"
            val authUser = loadUserRoleAndDispatch(fbUser)
            Result.success(authUser)

        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google sign-in cancelled by user during $currentStep", e)
            val cancelMsg = "Google Sign-In was cancelled. Tap Sign in with Google to try again."
            recordDiagnostic("Google Sign-In Cancelled", e, cancelMsg)
            _authState.value = AuthUiState.Error(cancelMsg, e.message ?: "Cancelled by user", e)
            Result.failure(e)
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credential found during $currentStep", e)
            val msg = "No Google account available on this device. Add your Store Owner Google account in Android settings and tap Sign in with Google."
            recordDiagnostic("Google Sign-In (No Account)", e, msg)
            _authState.value = AuthUiState.Error(msg, e.stackTraceToString(), e)
            Result.failure(e)
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Google Sign-In GetCredentialException at $currentStep", e)
            val diagMessage = formatGoogleSignInError(currentStep, e)
            recordDiagnostic("Google Sign-In Error ($currentStep)", e, diagMessage)
            _authState.value = AuthUiState.Error(diagMessage, e.stackTraceToString(), e)
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-in failed at $currentStep", e)
            val diagMessage = formatGoogleSignInError(currentStep, e)
            recordDiagnostic("Google Sign-In Error ($currentStep)", e, diagMessage)
            _authState.value = AuthUiState.Error(diagMessage, e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    private fun resolveDefaultWebClientId(context: Context): String {
        val byName = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (byName != 0) {
            val value = runCatching { context.getString(byName) }.getOrDefault("").trim()
            if (value.isNotBlank()) return value
        }
        return runCatching { context.getString(com.example.R.string.default_web_client_id).trim() }
            .getOrDefault("")
    }

    private fun currentFirebaseProjectId(): String =
        com.example.data.firestore.FirestoreProvider.getConnectedProjectId()

    private fun formatGoogleSignInError(step: String, e: Throwable): String {
        val raw = buildString {
            if (e is GetCredentialException) {
                append(e.type)
                append(" ")
                append(e.errorMessage ?: "")
                append(" ")
            }
            append(e.message ?: "")
        }
        val pid = currentFirebaseProjectId()
        return when {
            raw.contains("[16]") ||
                raw.contains("16:") ||
                raw.contains("code=16") ||
                raw.contains("Account reauth failed", ignoreCase = true) ||
                raw.contains("Cannot find a matching credential", ignoreCase = true) ->
                "Google Sign-In configuration error [16]: Register this build's SHA-1 & SHA-256 fingerprint in Firebase project $pid, then tap Sign in with Google again."

            raw.contains("[10]") ||
                raw.contains("10:") ||
                raw.contains("DEVELOPER_ERROR", ignoreCase = true) ->
                "Google Sign-In configuration error [10]: OAuth client / SHA-1 mismatch in Firebase project $pid."

            raw.contains("default_web_client_id", ignoreCase = true) ->
                raw.trim()

            else -> {
                val baseMsg = parseFirebaseAuthError(e)
                "Google Sign-In failed ($step): $baseMsg"
            }
        }
    }

    /**
     * Checks staff authorization strictly against Firestore's `users` collection by email.
     * - If an active staff/owner document exists -> Authenticated.
     * - If no document exists AND the `users` collection is empty -> creates the owner document
     *   with `"role" to "owner"` and authenticates as Owner (Admin).
     * - Otherwise -> denies access and transitions to the "Not authorized" screen (AuthUiState.Unrecognized).
     */
    suspend fun loadUserRoleAndDispatch(
        fbUser: FirebaseUser,
        customDisplayName: String = ""
    ): AuthUser = withContext(Dispatchers.IO) {
        val email = fbUser.email?.trim()?.lowercase() ?: ""
        val uid = fbUser.uid
        val name = customDisplayName.ifBlank {
            fbUser.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@")
        }
        val photo = fbUser.photoUrl?.toString() ?: ""

        if (email.isBlank() || !isFirebaseInitialized()) {
            val unauthorizedUser = AuthUser(
                uid = uid,
                email = email,
                displayName = name,
                photoUrl = photo,
                role = UserRole.UNRECOGNIZED
            )
            clearCachedUser()
            dispatchUserRole(unauthorizedUser)
            return@withContext unauthorizedUser
        }

        val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
        val isPermanentOwner = email in AuthUser.PERMANENT_ADMIN_EMAILS
        val isVerifiedSession = fbUser.isEmailVerified ||
            fbUser.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }

        if (isPermanentOwner && isVerifiedSession) {
            val cachedOwner = loadCachedUserForSession(uid, email)
            val initialName = cachedOwner?.displayName?.takeIf { it.isNotBlank() } ?: name
            val ownerUser = AuthUser(
                uid = uid,
                email = email,
                displayName = initialName,
                photoUrl = photo,
                role = UserRole.ADMIN,
                canMakeSales = true,
                canViewCostPrice = true,
                canManageInventory = true,
                canViewKhata = true,
                canManageExpenses = true,
                canViewReports = true,
                canAccessSettings = true,
                canGiveDiscount = true,
                canDeleteSales = true
            )
            // Unlock the app IMMEDIATELY for the verified store owner so a slow network or
            // backed-up Firestore write queue can NEVER freeze app launch on the loading spinner.
            saveCachedUser(ownerUser)
            dispatchUserRole(ownerUser)

            // Sync users/{email} profile asynchronously in the background with strict timeouts.
            scope.launch {
                val now = System.currentTimeMillis()
                var resolvedName = initialName
                try {
                    val existingOwnerDoc = withTimeout(FIRESTORE_ROLE_READ_TIMEOUT_MS) {
                        db.collection("users").document(email)
                            .getDocumentTracked(appContext, "users/$email")
                    }
                    if (existingOwnerDoc.exists()) {
                        resolvedName = existingOwnerDoc.getString("name")?.takeIf { it.isNotBlank() } ?: initialName
                        if (resolvedName != ownerUser.displayName && _currentUser.value?.uid == uid) {
                            val updated = ownerUser.copy(displayName = resolvedName)
                            saveCachedUser(updated)
                            dispatchUserRole(updated)
                        }
                    }
                    val ownerPayload = mapOf(
                        "role" to "owner",
                        "email" to email,
                        "name" to resolvedName,
                        "uid" to uid,
                        "active" to true,
                        "disabled" to false,
                        "isPermanentAdmin" to true,
                        "canMakeSales" to true,
                        "canViewCostPrice" to true,
                        "canManageInventory" to true,
                        "canViewKhata" to true,
                        "canManageExpenses" to true,
                        "canViewReports" to true,
                        "canAccessSettings" to true,
                        "canGiveDiscount" to true,
                        "canDeleteSales" to true,
                        "updatedAt" to now,
                        "lastSignInAt" to now
                    )
                    withTimeout(FIRESTORE_ROLE_WRITE_TIMEOUT_MS) {
                        db.collection("users").document(email).set(ownerPayload, SetOptions.merge()).await()
                    }
                    Log.i(TAG, "Verified permanent owner profile synced in background for users/$email")
                } catch (e: TimeoutCancellationException) {
                    Log.w(TAG, "Background owner profile sync timed out for users/$email (app remains open)")
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.w(TAG, "Background owner profile sync warning (continuing as Owner): ${e.message}")
                    val rawErr = if (e is FirebaseFirestoreException) {
                        "${e.code.name}: ${e.message ?: "Firestore rejected users/$email"}"
                    } else {
                        e.message ?: "Unknown error"
                    }
                    recordDiagnostic(
                        "Owner Profile Sync Error (users/$email)",
                        e,
                        "Signed in as permanent store owner ($email), but Firestore users/$email returned: $rawErr"
                    )
                    com.example.data.sync.DataSyncManager.recordError(
                        "users/$email: $rawErr",
                        e.stackTraceToString(),
                        e
                    )
                }
            }

            return@withContext ownerUser
        }

        var userDoc: DocumentSnapshot? = null
        var lookupFirestoreError: FirebaseFirestoreException? = null
        var lookupGenericError: Exception? = null
        var lookupTimedOut = false

        // Step 1: Direct lookup users/{lowercaseEmail}
        try {
            val direct = withTimeout(FIRESTORE_ROLE_READ_TIMEOUT_MS) {
                db.collection("users").document(email)
                    .getDocumentTracked(appContext, "users/$email")
            }
            if (direct.exists()) {
                userDoc = direct
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "users/$email lookup timed out after ${FIRESTORE_ROLE_READ_TIMEOUT_MS}ms")
            lookupTimedOut = true
            lookupGenericError = Exception("Firestore authorization check timed out. Check your internet connection and retry.", e)
        } catch (e: FirebaseFirestoreException) {
            Log.w(TAG, "users/$email lookup failed (${e.code}): ${e.message}")
            lookupFirestoreError = e
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "users/$email lookup failed: ${e.message}")
            lookupGenericError = e
        }

        // Step 2: Check preassigned_roles/{email} if users/{email} did not exist yet
        if (userDoc == null && !lookupTimedOut) {
            val preassignedDoc = try {
                withTimeout(FIRESTORE_ROLE_READ_TIMEOUT_MS) {
                    db.collection("preassigned_roles").document(email)
                        .getDocumentTracked(appContext, "preassigned_roles/$email")
                }
            } catch (e: FirebaseFirestoreException) {
                Log.w(TAG, "preassigned_roles/$email lookup failed (${e.code}): ${e.message}")
                if (lookupFirestoreError == null) lookupFirestoreError = e
                null
            } catch (_: Exception) {
                null
            }
            if (preassignedDoc != null && preassignedDoc.exists()) {
                val preRole = parseAuthorizedRole(preassignedDoc.getString("role"))
                if (preRole == UserRole.ADMIN || preRole == UserRole.STORE_MANAGER || preRole == UserRole.EMPLOYEE) {
                    val now = System.currentTimeMillis()
                    val isOwnerOrAdmin = preRole == UserRole.ADMIN
                    val isManagerOrHigher = isOwnerOrAdmin || preRole == UserRole.STORE_MANAGER
                    val roleValue = if (preRole == UserRole.ADMIN) "owner" else preRole.name.lowercase()
                    val canMakeSales = preassignedDoc.getBoolean("canMakeSales") ?: true
                    val canViewCostPrice = preassignedDoc.getBoolean("canViewCostPrice") ?: isManagerOrHigher
                    val canManageInventory = preassignedDoc.getBoolean("canManageInventory") ?: isManagerOrHigher
                    val canViewKhata = preassignedDoc.getBoolean("canViewKhata") ?: isManagerOrHigher
                    val canManageExpenses = preassignedDoc.getBoolean("canManageExpenses") ?: isManagerOrHigher
                    val canViewReports = preassignedDoc.getBoolean("canViewReports") ?: isOwnerOrAdmin
                    val canAccessSettings = preassignedDoc.getBoolean("canAccessSettings") ?: isOwnerOrAdmin
                    val canGiveDiscount = preassignedDoc.getBoolean("canGiveDiscount") ?: isOwnerOrAdmin
                    val canDeleteSales = preassignedDoc.getBoolean("canDeleteSales") ?: isOwnerOrAdmin
                    try {
                        withTimeout(FIRESTORE_ROLE_WRITE_TIMEOUT_MS) {
                            db.collection("users").document(email).set(
                                mapOf(
                                    "role" to roleValue,
                                    "email" to email,
                                    "name" to name,
                                    "uid" to uid,
                                    "active" to true,
                                    "disabled" to false,
                                    "canMakeSales" to canMakeSales,
                                    "canViewCostPrice" to canViewCostPrice,
                                    "canManageInventory" to canManageInventory,
                                    "canViewKhata" to canViewKhata,
                                    "canManageExpenses" to canManageExpenses,
                                    "canViewReports" to canViewReports,
                                    "canAccessSettings" to canAccessSettings,
                                    "canGiveDiscount" to canGiveDiscount,
                                    "canDeleteSales" to canDeleteSales,
                                    "createdAt" to now,
                                    "updatedAt" to now,
                                    "lastSignInAt" to now
                                ),
                                SetOptions.merge()
                            ).await()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Best-effort activation of preassigned staff doc users/$email warning: ${e.message}")
                    }
                    val promotedUser = AuthUser(
                        uid = uid,
                        email = email,
                        displayName = name,
                        photoUrl = photo,
                        role = preRole,
                        canMakeSales = canMakeSales,
                        canViewCostPrice = canViewCostPrice,
                        canManageInventory = canManageInventory,
                        canViewKhata = canViewKhata,
                        canManageExpenses = canManageExpenses,
                        canViewReports = canViewReports,
                        canAccessSettings = canAccessSettings,
                        canGiveDiscount = canGiveDiscount,
                        canDeleteSales = canDeleteSales
                    )
                    saveCachedUser(promotedUser)
                    dispatchUserRole(promotedUser)
                    return@withContext promotedUser
                }
            }
        }

        if (userDoc != null && userDoc.exists()) {
            val isDisabled = (userDoc.getBoolean("disabled") == true) ||
                (userDoc.getBoolean("active") == false)
            val rawRole = userDoc.getString("role")
            val parsedRole = if (isDisabled) UserRole.UNRECOGNIZED else parseAuthorizedRole(rawRole)

            val isStaff = parsedRole == UserRole.ADMIN ||
                parsedRole == UserRole.STORE_MANAGER ||
                parsedRole == UserRole.EMPLOYEE

            if (!isStaff) {
                val deniedUser = AuthUser(
                    uid = uid,
                    email = email,
                    displayName = name,
                    photoUrl = photo,
                    role = UserRole.UNRECOGNIZED
                )
                clearCachedUser()
                dispatchUserRole(deniedUser)
                return@withContext deniedUser
            }

            val isOwnerOrAdmin = parsedRole == UserRole.ADMIN
            val isManagerOrHigher = isOwnerOrAdmin || parsedRole == UserRole.STORE_MANAGER

            val authUser = AuthUser(
                uid = uid,
                email = email,
                displayName = userDoc.getString("name")?.takeIf { it.isNotBlank() } ?: name,
                photoUrl = photo,
                role = parsedRole,
                canMakeSales = userDoc.getBoolean("canMakeSales") ?: true,
                canViewCostPrice = userDoc.getBoolean("canViewCostPrice") ?: isManagerOrHigher,
                canManageInventory = userDoc.getBoolean("canManageInventory") ?: isManagerOrHigher,
                canViewKhata = userDoc.getBoolean("canViewKhata") ?: isManagerOrHigher,
                canManageExpenses = userDoc.getBoolean("canManageExpenses") ?: isManagerOrHigher,
                canViewReports = userDoc.getBoolean("canViewReports") ?: isOwnerOrAdmin,
                canAccessSettings = userDoc.getBoolean("canAccessSettings") ?: isOwnerOrAdmin,
                canGiveDiscount = userDoc.getBoolean("canGiveDiscount") ?: isOwnerOrAdmin,
                canDeleteSales = userDoc.getBoolean("canDeleteSales") ?: isOwnerOrAdmin
            )

            // Best-effort background touch of uid/lastSignInAt (never block app startup on a Firestore write)
            val matchedDocRef = userDoc.reference
            scope.launch {
                try {
                    withTimeout(FIRESTORE_ROLE_WRITE_TIMEOUT_MS) {
                        matchedDocRef.set(
                            mapOf(
                                "uid" to uid,
                                "email" to email,
                                "name" to authUser.displayName,
                                "lastSignInAt" to System.currentTimeMillis()
                            ),
                            SetOptions.merge()
                        ).await()
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "Skipping non-critical lastSignInAt update: ${e.message}")
                }
            }

            saveCachedUser(authUser)
            dispatchUserRole(authUser)
            return@withContext authUser
        }

        // If the network timed out while checking Firestore, allow a verified cached staff session to open locally.
        if (lookupTimedOut) {
            val cachedStaff = loadCachedUserForSession(uid, email)
            if (cachedStaff != null) {
                Log.w(TAG, "Firestore role check timed out; using cached authorized session for $email")
                dispatchUserRole(cachedStaff)
                return@withContext cachedStaff
            }
        }

        // If a non-permission network/server error occurred and we couldn't check the role, surface it;
        // if it was PERMISSION_DENIED on an unapproved staff email, transition to Unassigned/Unrecognized
        // so the user can tap "Request Store Access" cleanly instead of seeing a raw crash banner.
        val isPermissionDeniedOnly = lookupFirestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        val blockingError: Exception? = if (isPermissionDeniedOnly) null else (lookupFirestoreError ?: lookupGenericError)
        if (blockingError != null) {
            val errMsg = if (lookupFirestoreError != null) {
                val rawMessage = lookupFirestoreError.message?.trim().orEmpty()
                val codePrefix = lookupFirestoreError.code.name
                if (rawMessage.startsWith(codePrefix, ignoreCase = true)) {
                    rawMessage
                } else {
                    "$codePrefix: ${rawMessage.ifBlank { "Firestore rejected authorization check." }}"
                }
            } else {
                blockingError.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to verify authorization with Firestore. Please check your connection and retry."
            }
            recordDiagnostic("Firestore Authorization Error", blockingError, errMsg)
            StoreRepository.stopSyncIfInitialized()
            SyncWorker.cancelPeriodicSync(appContext)
            clearCachedUser()
            _currentUser.value = null
            _authState.value = AuthUiState.Error(errMsg, blockingError.stackTraceToString(), blockingError)
            return@withContext AuthUser(uid = uid, email = email, displayName = name, photoUrl = photo, role = UserRole.UNRECOGNIZED)
        }

        // Not yet in users or preassigned_roles -> show UnrecognizedAccountScreen where they can Request Store Access
        val unassignedUser = AuthUser(
            uid = uid,
            email = email,
            displayName = name,
            photoUrl = photo,
            role = UserRole.UNASSIGNED
        )
        clearCachedUser()
        dispatchUserRole(unassignedUser)
        unassignedUser
    }

    private fun parseAuthorizedRole(rawRole: String?): UserRole {
        return when (rawRole?.trim()?.uppercase()) {
            "OWNER", "ADMIN" -> UserRole.ADMIN
            "STORE_MANAGER", "MANAGER" -> UserRole.STORE_MANAGER
            "EMPLOYEE", "STAFF", "CASHIER" -> UserRole.EMPLOYEE
            else -> UserRole.UNRECOGNIZED
        }
    }

    private fun dispatchUserRole(authUser: AuthUser) {
        _currentUser.value = authUser
        val nextState = when (authUser.role) {
            UserRole.ADMIN, UserRole.STORE_MANAGER, UserRole.EMPLOYEE -> {
                AuthUiState.Authenticated(authUser)
            }
            UserRole.UNASSIGNED -> {
                AuthUiState.Unrecognized(authUser)
            }
            UserRole.UNRECOGNIZED -> {
                AuthUiState.Unrecognized(authUser)
            }
        }
        if (nextState !is AuthUiState.Authenticated) {
            StoreRepository.stopSyncIfInitialized()
            stopAccessRequestListener()
            SyncWorker.cancelPeriodicSync(appContext)
        }
        _authState.value = nextState
    }

    suspend fun refreshCurrentRole(): Result<AuthUser> = withContext(Dispatchers.IO) {
        val currentFbUser = if (isFirebaseInitialized()) FirebaseAuth.getInstance().currentUser else null
        if (currentFbUser != null) {
            _authState.value = AuthUiState.Loading
            try {
                runCatching { currentFbUser.reload().await() }
                runCatching { currentFbUser.getIdToken(true).await() }
                val updated = loadUserRoleAndDispatch(currentFbUser)
                Result.success(updated)
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "Authorization retry failed."
                recordDiagnostic("Role Refresh Error", e, msg)
                _authState.value = AuthUiState.Error(msg, e.stackTraceToString(), e)
                Result.failure(e)
            }
        } else {
            clearCachedUser()
            _currentUser.value = null
            StoreRepository.stopSyncIfInitialized()
            SyncWorker.cancelPeriodicSync(appContext)
            _authState.value = AuthUiState.Idle
            Result.failure(Exception("No active Firebase session"))
        }
    }

    suspend fun submitAccessRequest(note: String = ""): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) {
            return@withContext Result.failure(Exception("Firebase is not initialized."))
        }
        val fbUser = FirebaseAuth.getInstance().currentUser
            ?: return@withContext Result.failure(Exception("Please sign in with Google first."))
        val email = fbUser.email?.trim()?.lowercase()
            ?: return@withContext Result.failure(Exception("Account email is missing."))
        val displayName = fbUser.displayName?.trim().orEmpty().ifBlank { email.substringBefore("@") }
        val now = System.currentTimeMillis()
        return@withContext try {
            val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
            val payload = mapOf(
                "email" to email,
                "uid" to fbUser.uid,
                "name" to displayName,
                "status" to "PENDING",
                "note" to note.trim(),
                "requestedAt" to now,
                "updatedAt" to now
            )
            db.collection("staff_access_requests").document(email).set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            recordDiagnostic("Submit Access Request Error", e)
            Result.failure(e)
        }
    }

    /**
     * Starts app-wide singleton listeners for `staff_access_requests` and `users` ONCE per authorized
     * owner/settings-admin session. Never restarted on Settings screen navigation or recomposition.
     */
    fun startAccessRequestListenerIfAuthorized(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ) {
        if (!isFirebaseInitialized() || !isAuthorizedStaff()) {
            stopAccessRequestListener()
            return
        }
        val fbUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() ?: return
        val current = _currentUser.value
        val canAuditRequests = current != null && (
            current.role == UserRole.ADMIN || current.isPermanentAdmin || current.canAccessSettings
        )
        if (!canAuditRequests) {
            // Non-admin/cashier devices never audit staff requests — skip attaching these two listeners completely.
            stopAccessRequestListener()
            return
        }

        val dbId = com.example.data.firestore.FirestoreProvider.resolveDatabaseId(appContext)
        val scopeKey = "${fbUser.uid}_${dbId}_${current?.role?.name.orEmpty()}"

        synchronized(accessListenerLock) {
            val isRunning = reqListenerReg != null || usersListenerReg != null
            val decision = accessRequestsGuard.acquire(
                scopeKey = scopeKey,
                isActuallyRunning = isRunning
            )
            if (decision is SingletonListenerGuard.AcquireDecision.AlreadyActive) {
                return
            }

            // Tear down any previous scope's listeners cleanly before attaching new ones
            runCatching { reqListenerReg?.remove() }
            runCatching { usersListenerReg?.remove() }
            reqListenerReg = null
            usersListenerReg = null

            val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
            val reqMap = linkedMapOf<String, StaffAccessRequest>()
            val userPendingMap = linkedMapOf<String, StaffAccessRequest>()
            var reqInitialServerDone = false
            var usersInitialServerDone = false

            fun emitMerged() {
                val merged = linkedMapOf<String, StaffAccessRequest>()
                userPendingMap.forEach { (k, v) -> merged[k] = v }
                reqMap.forEach { (k, v) -> merged[k] = v }
                _pendingAccessRequests.value = merged.values.sortedByDescending { it.requestedAt }
            }

            FirestoreReadTelemetry.recordListenerRestart(
                context = appContext,
                listenerName = "staff_access_requests",
                reason = restartReason,
                detail = "singleton start #${(decision as SingletonListenerGuard.AcquireDecision.StartNew).startCountForScope}"
            )
            reqListenerReg = db.collection("staff_access_requests")
                .whereEqualTo("status", "PENDING")
                .addSnapshotListener(MetadataChanges.EXCLUDE) { snap, err ->
                    if (err != null) {
                        Log.w(TAG, "staff_access_requests listener error: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap != null) {
                        val fromCache = snap.metadata.isFromCache
                        val isInitial = !fromCache && !reqInitialServerDone
                        if (!fromCache) reqInitialServerDone = true
                        FirestoreReadTelemetry.recordListenerSnapshot(
                            context = appContext,
                            listenerName = "staff_access_requests",
                            docCount = snap.documents.size,
                            changeCount = snap.documentChanges.size,
                            isInitialServerSnapshot = isInitial,
                            isFromCache = fromCache
                        )
                    }
                    reqMap.clear()
                    snap?.documents?.forEach { doc ->
                        val email = (doc.getString("email") ?: doc.id).trim().lowercase()
                        if (email.isNotBlank()) {
                            reqMap[email] = StaffAccessRequest(
                                email = email,
                                uid = doc.getString("uid") ?: "",
                                displayName = doc.getString("name")?.takeIf { it.isNotBlank() } ?: email.substringBefore("@"),
                                requestedAt = doc.getLong("requestedAt") ?: doc.getLong("updatedAt") ?: 0L,
                                status = doc.getString("status") ?: "PENDING",
                                note = doc.getString("note") ?: ""
                            )
                        }
                    }
                    emitMerged()
                }

            FirestoreReadTelemetry.recordListenerRestart(
                context = appContext,
                listenerName = "users",
                reason = restartReason,
                detail = "singleton start #${decision.startCountForScope}"
            )
            usersListenerReg = db.collection("users")
                .addSnapshotListener(MetadataChanges.EXCLUDE) { snap, err ->
                    if (err != null) {
                        Log.w(TAG, "users pending listener error: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap != null) {
                        val fromCache = snap.metadata.isFromCache
                        val isInitial = !fromCache && !usersInitialServerDone
                        if (!fromCache) usersInitialServerDone = true
                        FirestoreReadTelemetry.recordListenerSnapshot(
                            context = appContext,
                            listenerName = "users",
                            docCount = snap.documents.size,
                            changeCount = snap.documentChanges.size,
                            isInitialServerSnapshot = isInitial,
                            isFromCache = fromCache
                        )
                    }
                    userPendingMap.clear()
                    snap?.documents?.forEach { doc ->
                        val rawRole = doc.getString("role")?.trim()?.uppercase() ?: ""
                        val isPendingRole = rawRole.isBlank() || rawRole == "UNASSIGNED" || rawRole == "PENDING"
                        val isDisabled = doc.getBoolean("disabled") == true || doc.getBoolean("active") == false
                        if (isPendingRole && !isDisabled) {
                            val email = (doc.getString("email") ?: doc.id).trim().lowercase()
                            if (email.isNotBlank() && email !in AuthUser.PERMANENT_ADMIN_EMAILS) {
                                userPendingMap[email] = StaffAccessRequest(
                                    email = email,
                                    uid = doc.getString("uid") ?: "",
                                    displayName = doc.getString("name")?.takeIf { it.isNotBlank() } ?: email.substringBefore("@"),
                                    requestedAt = doc.getLong("createdAt") ?: doc.getLong("lastSignInAt") ?: 0L,
                                    status = "PENDING",
                                    note = ""
                                )
                            }
                        }
                    }
                    emitMerged()
                }
        }
    }

    fun stopAccessRequestListener() {
        synchronized(accessListenerLock) {
            runCatching { reqListenerReg?.remove() }
            runCatching { usersListenerReg?.remove() }
            reqListenerReg = null
            usersListenerReg = null
            accessRequestsGuard.resetScope()
            _pendingAccessRequests.value = emptyList()
        }
    }

    fun invalidateAppUsersCache() {
        cachedAppUsers = null
        cachedAppUsersScopeKey = null
    }

    fun observePendingAccessRequests(
        restartReason: ListenerRestartReason = ListenerRestartReason.APP_START
    ): Flow<List<StaffAccessRequest>> {
        startAccessRequestListenerIfAuthorized(restartReason)
        return pendingAccessRequests
    }

    suspend fun approvePendingUser(targetEmail: String, assignedRole: UserRole): Result<Unit> =
        approveAccessRequest(targetEmail, assignedRole)

    suspend fun approveAccessRequest(
        targetEmail: String,
        assignedRole: UserRole,
        permissions: Map<String, Boolean>? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val current = _currentUser.value
        if (current?.role != UserRole.ADMIN) {
            return@withContext Result.failure(Exception("Only ADMIN can approve staff access"))
        }
        val normalized = targetEmail.trim().lowercase()
        if (normalized.isBlank() || !normalized.contains("@")) {
            return@withContext Result.failure(Exception("Enter a valid email address"))
        }
        val isOwnerOrAdmin = assignedRole == UserRole.ADMIN
        val isManagerOrHigher = isOwnerOrAdmin || assignedRole == UserRole.STORE_MANAGER
        val resolvedPerms = permissions ?: mapOf(
            "canMakeSales" to true,
            "canViewCostPrice" to isManagerOrHigher,
            "canManageInventory" to isManagerOrHigher,
            "canViewKhata" to isManagerOrHigher,
            "canManageExpenses" to isManagerOrHigher,
            "canViewReports" to isOwnerOrAdmin,
            "canAccessSettings" to isOwnerOrAdmin,
            "canGiveDiscount" to isManagerOrHigher,
            "canDeleteSales" to isOwnerOrAdmin
        )
        val roleResult = updateUserRoleAndPermissions(normalized, assignedRole, resolvedPerms)
        if (roleResult.isFailure) return@withContext roleResult

        // Best-effort mark access request doc as APPROVED and ensure active=true
        try {
            val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
            val now = System.currentTimeMillis()
            db.collection("users").document(normalized).set(
                mapOf("active" to true, "disabled" to false),
                SetOptions.merge()
            ).await()
            db.collection("staff_access_requests").document(normalized).set(
                mapOf(
                    "email" to normalized,
                    "status" to "APPROVED",
                    "assignedRole" to assignedRole.name,
                    "approvedBy" to current.email,
                    "updatedAt" to now
                ),
                SetOptions.merge()
            ).await()
        } catch (e: Exception) {
            Log.w(TAG, "Non-critical staff_access_requests approval update skipped: ${e.message}")
        }
        invalidateAppUsersCache()
        Result.success(Unit)
    }

    suspend fun rejectAccessRequest(
        targetEmail: String,
        reason: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val current = _currentUser.value
        if (current?.role != UserRole.ADMIN) {
            return@withContext Result.failure(Exception("Only ADMIN can reject staff requests"))
        }
        val normalized = targetEmail.trim().lowercase()
        if (normalized.isBlank()) {
            return@withContext Result.failure(Exception("Invalid email"))
        }
        if (normalized in AuthUser.PERMANENT_ADMIN_EMAILS) {
            return@withContext Result.failure(Exception("Permanent Admin account cannot be rejected."))
        }
        return@withContext try {
            val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
            val now = System.currentTimeMillis()
            db.collection("staff_access_requests").document(normalized).set(
                mapOf(
                    "email" to normalized,
                    "status" to "REJECTED",
                    "rejectedBy" to current.email,
                    "reason" to reason.trim(),
                    "updatedAt" to now
                ),
                SetOptions.merge()
            ).await()
            // If an UNASSIGNED/PENDING user doc exists, mark it disabled so it leaves the queue
            try {
                val userDoc = db.collection("users").document(normalized)
                    .getDocumentTracked(appContext, "users/$normalized")
                if (userDoc.exists()) {
                    val r = userDoc.getString("role")?.trim()?.uppercase() ?: ""
                    if (r.isBlank() || r == "UNASSIGNED" || r == "PENDING") {
                        userDoc.reference.set(
                            mapOf("active" to false, "disabled" to true, "role" to "UNRECOGNIZED", "updatedAt" to now),
                            SetOptions.merge()
                        ).await()
                    }
                }
            } catch (_: Exception) {
            }
            invalidateAppUsersCache()
            Result.success(Unit)
        } catch (e: Exception) {
            recordDiagnostic("Reject Access Request Error", e)
            Result.failure(e)
        }
    }

    fun isPasswordProviderLinked(): Boolean {
        return try {
            if (!isFirebaseInitialized()) false
            else FirebaseAuth.getInstance().currentUser?.providerData?.any {
                it.providerId == EmailAuthProvider.PROVIDER_ID
            } == true
        } catch (_: Exception) {
            false
        }
    }

    fun shouldShowBackupPasswordPrompt(uid: String): Boolean {
        if (uid.isBlank() || !isFirebaseInitialized()) return false
        val fbUser = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        } ?: return false
        if (fbUser.uid != uid || fbUser.email.isNullOrBlank()) return false
        if (isPasswordProviderLinked()) return false
        return !uiPrefs.getBoolean(backupPasswordSkipKey(uid), false)
    }

    fun markBackupPasswordPromptSkipped(uid: String) {
        if (uid.isBlank()) return
        uiPrefs.edit().putBoolean(backupPasswordSkipKey(uid), true).apply()
    }

    private fun backupPasswordSkipKey(uid: String): String = "backup_pwd_prompt_skipped_$uid"

    suspend fun setOrUpdatePassword(newPassword: String, currentPassword: String = ""): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) {
            return@withContext Result.failure(Exception("Firebase authentication is not initialized."))
        }
        val fbUser = FirebaseAuth.getInstance().currentUser
            ?: return@withContext Result.failure(Exception("No active Firebase session. Please sign in first."))
        val email = fbUser.email?.trim()
            ?: return@withContext Result.failure(Exception("No email address associated with this account."))

        try {
            if (currentPassword.isNotBlank() && isPasswordProviderLinked()) {
                val reauthCred = EmailAuthProvider.getCredential(email, currentPassword)
                fbUser.reauthenticate(reauthCred).await()
            }
            if (isPasswordProviderLinked()) {
                fbUser.updatePassword(newPassword).await()
            } else {
                val linkCred = EmailAuthProvider.getCredential(email, newPassword)
                fbUser.linkWithCredential(linkCred).await()
            }
            runCatching { fbUser.reload().await() }
            Result.success(Unit)
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            val msg = "For security, please enter your current password or sign out and sign back in before changing password."
            recordDiagnostic("Password Re-Auth Required", e, msg)
            Result.failure(Exception(msg, e))
        } catch (e: Exception) {
            val parsed = parseFirebaseAuthError(e)
            recordDiagnostic("Password Update Error", e, parsed)
            Result.failure(Exception(parsed, e))
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) {
            return@withContext Result.failure(Exception("Firebase is not initialized."))
        }
        val trimmed = email.trim()
        if (trimmed.isBlank()) {
            return@withContext Result.failure(Exception("Email address is required."))
        }
        return@withContext try {
            FirebaseAuth.getInstance().sendPasswordResetEmail(trimmed).await()
            Result.success(Unit)
        } catch (e: Exception) {
            val parsed = parseFirebaseAuthError(e)
            recordDiagnostic("Password Reset Error", e, parsed)
            Result.failure(Exception(parsed, e))
        }
    }

    suspend fun fetchAllAppUsers(forceRefresh: Boolean = false): Result<List<AppUserRecord>> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) {
            val current = _currentUser.value
            return@withContext Result.success(
                if (current != null) {
                    listOf(
                        AppUserRecord(
                            uid = current.uid,
                            email = current.email,
                            displayName = current.displayName,
                            role = current.role,
                            isPermanentAdmin = current.isPermanentAdmin
                        )
                    )
                } else emptyList()
            )
        }

        val currentUid = _currentUser.value?.uid ?: ""
        val dbId = com.example.data.firestore.FirestoreProvider.resolveDatabaseId(appContext)
        val cacheScope = "${currentUid}_$dbId"
        if (!forceRefresh && cachedAppUsersScopeKey == cacheScope) {
            cachedAppUsers?.let { cached ->
                return@withContext Result.success(cached)
            }
        }

        return@withContext try {
            val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
            val usersSnap = db.collection("users").getQueryTracked(appContext, "users")
            val preSnap = try {
                db.collection("preassigned_roles").getQueryTracked(appContext, "preassigned_roles")
            } catch (_: Exception) {
                null
            }

            val byEmail = linkedMapOf<String, AppUserRecord>()
            for (doc in usersSnap.documents) {
                val email = (doc.getString("email") ?: doc.id).trim().lowercase()
                val role = if (email in AuthUser.PERMANENT_ADMIN_EMAILS) {
                    UserRole.ADMIN
                } else {
                    UserRole.fromString(doc.getString("role"))
                }
                byEmail[email] = AppUserRecord(
                    uid = doc.getString("uid") ?: "",
                    email = email,
                    displayName = doc.getString("name") ?: email.substringBefore("@"),
                    role = role,
                    isPermanentAdmin = (doc.getBoolean("isPermanentAdmin") == true) || (email in AuthUser.PERMANENT_ADMIN_EMAILS),
                    createdAt = doc.getLong("createdAt") ?: 0L,
                    updatedAt = doc.getLong("updatedAt") ?: 0L,
                    lastSignInAt = doc.getLong("lastSignInAt") ?: 0L,
                    approvedBy = doc.getString("approvedBy") ?: "",
                    isPreassignedOnly = false
                )
            }

            preSnap?.documents?.forEach { doc ->
                val email = doc.id.trim().lowercase()
                if (!byEmail.containsKey(email)) {
                    byEmail[email] = AppUserRecord(
                        uid = "",
                        email = email,
                        displayName = doc.getString("name") ?: email.substringBefore("@"),
                        role = UserRole.fromString(doc.getString("role")),
                        isPermanentAdmin = email in AuthUser.PERMANENT_ADMIN_EMAILS,
                        createdAt = doc.getLong("createdAt") ?: 0L,
                        approvedBy = doc.getString("approvedBy") ?: "",
                        isPreassignedOnly = true
                    )
                }
            }

            val sorted = byEmail.values.sortedWith(
                compareBy<AppUserRecord> {
                    when (it.role) {
                        UserRole.ADMIN -> 0
                        UserRole.STORE_MANAGER -> 1
                        UserRole.EMPLOYEE -> 2
                        UserRole.UNASSIGNED -> 3
                        UserRole.UNRECOGNIZED -> 4
                    }
                }.thenByDescending { maxOf(it.lastSignInAt, it.updatedAt, it.createdAt) }
            )
            cachedAppUsers = sorted
            cachedAppUsersScopeKey = cacheScope
            Result.success(sorted)
        } catch (e: Exception) {
            recordDiagnostic("Fetch App Users Error", e)
            Result.failure(e)
        }
    }

    suspend fun updateUserRoleAndPermissions(
        targetEmail: String,
        assignedRole: UserRole,
        permissions: Map<String, Boolean>? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val current = _currentUser.value
        if (current?.role != UserRole.ADMIN) {
            return@withContext Result.failure(Exception("Only ADMIN can manage user roles"))
        }
        val normalized = targetEmail.trim().lowercase()
        if (normalized in AuthUser.PERMANENT_ADMIN_EMAILS && assignedRole != UserRole.ADMIN) {
            return@withContext Result.failure(Exception("Permanent Admin account cannot be demoted."))
        }

        return@withContext try {
            val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
            val payload = mutableMapOf<String, Any>(
                "email" to normalized,
                "role" to assignedRole.name,
                "approvedBy" to current.email,
                "approvedAt" to System.currentTimeMillis(),
                "updatedAt" to System.currentTimeMillis()
            )
            permissions?.forEach { (k, v) -> payload[k] = v }
            db.collection("users").document(normalized).set(payload, SetOptions.merge()).await()
            invalidateAppUsersCache()
            Result.success(Unit)
        } catch (e: Exception) {
            recordDiagnostic("Update User Role Error", e)
            Result.failure(e)
        }
    }

    suspend fun selfHealAdminPrivileges(): Result<AuthUser> = withContext(Dispatchers.IO) {
        val current = _currentUser.value
            ?: return@withContext Result.failure(Exception("No active user session"))
        val fbUser = if (isFirebaseInitialized()) FirebaseAuth.getInstance().currentUser else null

        if (isFirebaseInitialized() && (current.isPermanentAdmin || current.role == UserRole.ADMIN)) {
            val email = (fbUser?.email ?: current.email).trim().lowercase()
            val uid = fbUser?.uid ?: current.uid
            try {
                val db = com.example.data.firestore.FirestoreProvider.getDatabase(appContext)
                db.collection("users").document(email).set(
                    mapOf(
                        "email" to email,
                        "uid" to uid,
                        "name" to current.displayName,
                        "role" to UserRole.ADMIN.name,
                        "isPermanentAdmin" to current.isPermanentAdmin,
                        "canMakeSales" to true,
                        "canViewCostPrice" to true,
                        "canManageInventory" to true,
                        "canViewKhata" to true,
                        "canManageExpenses" to true,
                        "canViewReports" to true,
                        "canAccessSettings" to true,
                        "canGiveDiscount" to true,
                        "canDeleteSales" to true,
                        "updatedAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                ).await()
            } catch (e: Exception) {
                recordDiagnostic("Admin Self-Heal Error", e)
                return@withContext Result.failure(e)
            }
        }
        refreshCurrentRole()
    }

    fun signOut() {
        // Stop Firestore sync and background workers immediately BEFORE signing out to avoid PERMISSION_DENIED races
        StoreRepository.stopSyncIfInitialized()
        stopAccessRequestListener()
        invalidateAppUsersCache()
        SyncWorker.cancelPeriodicSync(appContext)
        com.example.notifications.LowStockSummaryWorker.cancelDaily(appContext)
        clearCachedUser()
        _currentUser.value = null
        _authState.value = AuthUiState.Idle

        scope.launch {
            try {
                if (isFirebaseInitialized()) {
                    FirebaseAuth.getInstance().signOut()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error during Firebase signOut", e)
            }
            try {
                CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.d(TAG, "CredentialManager clearCredentialState skipped: ${e.message}")
            }
        }
    }

    private fun saveCachedUser(user: AuthUser) {
        prefs.edit()
            .putString("uid", user.uid)
            .putString("email", user.email)
            .putString("displayName", user.displayName)
            .putString("role", user.role.name)
            .putBoolean("canMakeSales", user.canMakeSales)
            .putBoolean("canViewCostPrice", user.canViewCostPrice)
            .putBoolean("canManageInventory", user.canManageInventory)
            .putBoolean("canViewKhata", user.canViewKhata)
            .putBoolean("canManageExpenses", user.canManageExpenses)
            .putBoolean("canViewReports", user.canViewReports)
            .putBoolean("canAccessSettings", user.canAccessSettings)
            .putBoolean("canGiveDiscount", user.canGiveDiscount)
            .putBoolean("canDeleteSales", user.canDeleteSales)
            .apply()
    }

    private fun loadCachedUserForSession(uid: String, email: String): AuthUser? {
        if (uid.isBlank() || email.isBlank()) return null
        val cachedUid = prefs.getString("uid", null)?.trim().orEmpty()
        val cachedEmail = prefs.getString("email", null)?.trim()?.lowercase().orEmpty()
        if (cachedUid != uid || cachedEmail != email.trim().lowercase()) return null
        val roleName = prefs.getString("role", null) ?: return null
        val role = runCatching { UserRole.valueOf(roleName) }.getOrNull() ?: return null
        if (role != UserRole.ADMIN && role != UserRole.STORE_MANAGER && role != UserRole.EMPLOYEE) {
            return null
        }
        return AuthUser(
            uid = cachedUid,
            email = cachedEmail,
            displayName = prefs.getString("displayName", "").orEmpty().ifBlank { cachedEmail.substringBefore("@") },
            role = role,
            canMakeSales = prefs.getBoolean("canMakeSales", true),
            canViewCostPrice = prefs.getBoolean("canViewCostPrice", role != UserRole.EMPLOYEE),
            canManageInventory = prefs.getBoolean("canManageInventory", role != UserRole.EMPLOYEE),
            canViewKhata = prefs.getBoolean("canViewKhata", role != UserRole.EMPLOYEE),
            canManageExpenses = prefs.getBoolean("canManageExpenses", role != UserRole.EMPLOYEE),
            canViewReports = prefs.getBoolean("canViewReports", role == UserRole.ADMIN),
            canAccessSettings = prefs.getBoolean("canAccessSettings", role == UserRole.ADMIN),
            canGiveDiscount = prefs.getBoolean("canGiveDiscount", role == UserRole.ADMIN),
            canDeleteSales = prefs.getBoolean("canDeleteSales", role == UserRole.ADMIN)
        )
    }

    private fun clearCachedUser() {
        prefs.edit().clear().apply()
    }

    fun recordDiagnostic(title: String, exception: Throwable, customMessage: String? = null) {
        val sw = StringWriter()
        exception.printStackTrace(PrintWriter(sw))
        val stackTrace = sw.toString()

        _lastDiagnostic.value = DiagnosticReport(
            title = title,
            message = customMessage ?: exception.localizedMessage ?: exception.message ?: "Unknown error",
            details = stackTrace,
            timestamp = System.currentTimeMillis()
        )
    }

    private fun parseFirebaseAuthError(e: Throwable): String {
        val codePrefix = if (e is FirebaseAuthException && e.errorCode.isNotBlank()) "[${e.errorCode}] " else ""
        val msg = e.message ?: return "An unknown sign-in error occurred."
        return when {
            msg.contains("ERROR_WRONG_PASSWORD") || msg.contains("invalid-credential") || msg.contains("INVALID_LOGIN_CREDENTIALS") ->
                "${codePrefix}Incorrect email or password."
            msg.contains("ERROR_USER_NOT_FOUND") || msg.contains("user-not-found") ->
                "${codePrefix}No account found with this email. Check the email or ask the store owner."
            msg.contains("ERROR_EMAIL_ALREADY_IN_USE") || msg.contains("email-already-in-use") ->
                "${codePrefix}An account with this email already exists. Sign in with Google or your existing password."
            msg.contains("ERROR_WEAK_PASSWORD") || msg.contains("weak-password") ->
                "${codePrefix}Password is too weak. Use at least 6 characters."
            msg.contains("ERROR_INVALID_EMAIL") || msg.contains("invalid-email") ->
                "${codePrefix}Please enter a valid email address."
            msg.contains("ERROR_TOO_MANY_REQUESTS") || msg.contains("too-many-requests") ->
                "${codePrefix}Too many attempts. Please wait a moment and try again."
            msg.contains("ERROR_NETWORK_REQUEST_FAILED") || msg.contains("network-request-failed") ->
                "${codePrefix}Network error. Check your internet connection."
            msg.contains("[16]") || msg.contains("16:") || msg.contains("Account reauth failed", ignoreCase = true) ->
                "Google Sign-In configuration error [16]: Account reauth failed (SHA-1 / SHA-256 fingerprint mismatch in Firebase Console)."
            else -> "${codePrefix}$msg"
        }
    }

    companion object {
        private const val TAG = "AmarDukanAuth"
        private const val STARTUP_AUTH_NETWORK_TIMEOUT_MS = 3_500L
        private const val STARTUP_ROLE_CHECK_HARD_CAP_MS = 10_000L
        private const val FIRESTORE_ROLE_READ_TIMEOUT_MS = 6_000L
        private const val FIRESTORE_ROLE_WRITE_TIMEOUT_MS = 8_000L

        @Volatile
        private var INSTANCE: AuthManager? = null

        fun getInstance(context: Context): AuthManager {
            return INSTANCE ?: synchronized(this) {
                val instance = AuthManager(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }
    }
}

data class DiagnosticReport(
    val title: String,
    val message: String,
    val details: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}
