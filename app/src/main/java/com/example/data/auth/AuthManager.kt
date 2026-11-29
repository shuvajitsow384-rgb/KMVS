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
import com.example.data.sync.SyncWorker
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
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
                SyncWorker.cancelPeriodicSync(appContext)
                clearCachedUser()
                _currentUser.value = null
                _authState.value = AuthUiState.Idle
            }
        }
    }

    init {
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

                // Verify the cached Firebase Auth session is still valid when online.
                try {
                    currentFbUser.reload().await()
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
                    // Offline or transient reload failure: proceed to Firestore check (uses local cache if available).
                    Log.w(TAG, "FirebaseUser.reload() skipped (possibly offline): ${e.message}")
                }

                val verifiedFbUser = auth.currentUser
                if (verifiedFbUser != null) {
                    loadUserRoleAndDispatch(verifiedFbUser)
                } else {
                    clearCachedUser()
                    _currentUser.value = null
                    _authState.value = AuthUiState.Idle
                }
            } catch (e: Exception) {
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

    fun isAuthorizedStaff(): Boolean {
        return hasActiveFirebaseSession() && _authState.value is AuthUiState.Authenticated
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

    suspend fun signInWithEmail(email: String, pass: String): Result<AuthUser> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) {
            val err = "Firebase is not configured. Add app/google-services.json to connect."
            recordDiagnostic("Firebase Missing Error", Exception(err))
            _authState.value = AuthUiState.Error(err, "Missing google-services.json")
            return@withContext Result.failure(Exception(err))
        }

        _authState.value = AuthUiState.Loading
        try {
            val auth = FirebaseAuth.getInstance()
            val result = auth.signInWithEmailAndPassword(email.trim(), pass).await()
            val user = result.user ?: throw Exception("Authentication returned null user")
            val authUser = loadUserRoleAndDispatch(user)
            Result.success(authUser)
        } catch (e: Exception) {
            Log.e(TAG, "Email sign-in failed", e)
            val detailMsg = parseFirebaseAuthError(e)
            recordDiagnostic("Email Sign-In Error", e, detailMsg)
            _authState.value = AuthUiState.Error(detailMsg, e.stackTraceToString(), e)
            Result.failure(e)
        }
    }

    suspend fun registerWithEmail(email: String, pass: String, name: String): Result<AuthUser> = withContext(Dispatchers.IO) {
        if (!isFirebaseInitialized()) {
            val err = "Firebase is not configured. Add app/google-services.json to connect."
            recordDiagnostic("Firebase Missing Error", Exception(err))
            _authState.value = AuthUiState.Error(err, "Missing google-services.json")
            return@withContext Result.failure(Exception(err))
        }

        _authState.value = AuthUiState.Loading
        try {
            val auth = FirebaseAuth.getInstance()
            val result = auth.createUserWithEmailAndPassword(email.trim(), pass).await()
            val user = result.user ?: throw Exception("User creation returned null user")
            val authUser = loadUserRoleAndDispatch(user, customDisplayName = name)
            Result.success(authUser)
        } catch (e: Exception) {
            Log.e(TAG, "Email registration failed", e)
            val detailMsg = parseFirebaseAuthError(e)
            recordDiagnostic("Email Registration Error", e, detailMsg)
            _authState.value = AuthUiState.Error(detailMsg, e.stackTraceToString(), e)
            Result.failure(e)
        }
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

            currentStep = "Verifying staff authorization"
            val authUser = loadUserRoleAndDispatch(fbUser)
            Result.success(authUser)

        } catch (e: GetCredentialCancellationException) {
            Log.d(TAG, "Google sign-in cancelled by user during $currentStep")
            val cancelMsg = "Google Sign-In was cancelled. Tap Sign in with Google to try again or use Email & Password."
            recordDiagnostic("Google Sign-In Cancelled", e, cancelMsg)
            _authState.value = AuthUiState.Error(cancelMsg, e.message ?: "Cancelled by user", e)
            Result.failure(e)
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credential found during $currentStep", e)
            val msg = "No Google account available on this device. Add a Google account in device settings or sign in with Email & Password."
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

    private fun currentFirebaseProjectId(): String {
        return try {
            FirebaseApp.getInstance().options.projectId?.ifBlank { null } ?: "amar-dukan-test"
        } catch (_: Exception) {
            "amar-dukan-test"
        }
    }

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
                "Google Sign-In configuration error [16]: Register this app's SHA-1 & SHA-256 in Firebase project $pid, or sign in with Email & Password."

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

        val db = FirebaseFirestore.getInstance()
        var userDoc: DocumentSnapshot? = null
        var lookupNetworkError: Exception? = null

        // Step 1: Direct lookup users/{lowercaseEmail}
        try {
            val direct = db.collection("users").document(email).get().await()
            if (direct.exists()) {
                userDoc = direct
            }
        } catch (e: FirebaseFirestoreException) {
            Log.w(TAG, "users/$email lookup failed (${e.code}): ${e.message}")
            if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                e.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
            ) {
                lookupNetworkError = e
            }
        } catch (e: Exception) {
            Log.w(TAG, "users/$email lookup failed: ${e.message}")
            lookupNetworkError = e
        }

        // Step 2: Query users where email == lowercaseEmail (supports docs keyed by UID or auto-ID)
        if (userDoc == null) {
            try {
                val querySnap = db.collection("users")
                    .whereEqualTo("email", email)
                    .limit(1)
                    .get()
                    .await()
                userDoc = querySnap.documents.firstOrNull()
            } catch (e: Exception) {
                Log.w(TAG, "users whereEqualTo(email) lookup failed: ${e.message}")
            }
        }

        // Step 3: Fallback lookup users/{uid}
        if (userDoc == null) {
            try {
                val byUid = db.collection("users").document(uid).get().await()
                if (byUid.exists()) {
                    userDoc = byUid
                }
            } catch (e: Exception) {
                Log.w(TAG, "users/$uid lookup failed: ${e.message}")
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

            // Best-effort touch of uid/lastSignInAt on the matched staff doc
            try {
                userDoc.reference.set(
                    mapOf(
                        "uid" to uid,
                        "email" to email,
                        "name" to authUser.displayName,
                        "lastSignInAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                ).await()
            } catch (e: Exception) {
                Log.d(TAG, "Skipping non-critical lastSignInAt update: ${e.message}")
            }

            saveCachedUser(authUser)
            dispatchUserRole(authUser)
            return@withContext authUser
        }

        // User was not found in `users` collection.
        // If lookup failed purely due to network unavailability, show a clear error rather than mislabeling.
        if (lookupNetworkError != null) {
            val msg = "Unable to verify staff account with Firestore (network unavailable). Please check your connection and try again."
            recordDiagnostic("Staff Authorization Network Error", lookupNetworkError, msg)
            _currentUser.value = null
            _authState.value = AuthUiState.Error(msg, lookupNetworkError.stackTraceToString(), lookupNetworkError)
            return@withContext AuthUser(uid = uid, email = email, displayName = name, photoUrl = photo, role = UserRole.UNRECOGNIZED)
        }

        // Step 4: Check if the `users` collection is empty; if so, bootstrap the first signed-in user as Owner.
        val isUsersCollectionEmpty = try {
            db.collection("users").limit(1).get().await().isEmpty
        } catch (e: Exception) {
            Log.w(TAG, "Cannot list users collection for owner bootstrap: ${e.message}")
            false
        }

        if (isUsersCollectionEmpty) {
            val now = System.currentTimeMillis()
            val ownerPayload = mapOf(
                "role" to "owner",
                "email" to email,
                "name" to name,
                "uid" to uid,
                "active" to true,
                "canMakeSales" to true,
                "canViewCostPrice" to true,
                "canManageInventory" to true,
                "canViewKhata" to true,
                "canManageExpenses" to true,
                "canViewReports" to true,
                "canAccessSettings" to true,
                "canGiveDiscount" to true,
                "canDeleteSales" to true,
                "createdAt" to now,
                "updatedAt" to now,
                "lastSignInAt" to now
            )
            try {
                db.collection("users").document(email).set(ownerPayload).await()
                Log.i(TAG, "Bootstrapped first store owner document in users/$email with role=owner")
                val ownerUser = AuthUser(
                    uid = uid,
                    email = email,
                    displayName = name,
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
                saveCachedUser(ownerUser)
                dispatchUserRole(ownerUser)
                return@withContext ownerUser
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bootstrap first owner user document", e)
                val msg = "Could not create initial owner profile in Firestore: ${e.message ?: "Permission denied"}"
                recordDiagnostic("Owner Bootstrap Error", e, msg)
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
        }

        // Step 5: Optional check for preassigned_roles/{email} created by an admin
        val preassignedDoc = try {
            db.collection("preassigned_roles").document(email).get().await()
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
                try {
                    db.collection("users").document(email).set(
                        mapOf(
                            "role" to roleValue,
                            "email" to email,
                            "name" to name,
                            "uid" to uid,
                            "active" to true,
                            "createdAt" to now,
                            "lastSignInAt" to now
                        ),
                        SetOptions.merge()
                    ).await()
                    val promotedUser = AuthUser(
                        uid = uid,
                        email = email,
                        displayName = name,
                        photoUrl = photo,
                        role = preRole,
                        canMakeSales = true,
                        canViewCostPrice = isManagerOrHigher,
                        canManageInventory = isManagerOrHigher,
                        canViewKhata = isManagerOrHigher,
                        canManageExpenses = isManagerOrHigher,
                        canViewReports = isOwnerOrAdmin,
                        canAccessSettings = isOwnerOrAdmin,
                        canGiveDiscount = isOwnerOrAdmin,
                        canDeleteSales = isOwnerOrAdmin
                    )
                    saveCachedUser(promotedUser)
                    dispatchUserRole(promotedUser)
                    return@withContext promotedUser
                } catch (e: Exception) {
                    Log.w(TAG, "Failed activating preassigned staff doc", e)
                }
            }
        }

        // Not in users collection (and users collection is not empty) -> Not Authorized.
        val unauthorizedUser = AuthUser(
            uid = uid,
            email = email,
            displayName = name,
            photoUrl = photo,
            role = UserRole.UNRECOGNIZED
        )
        clearCachedUser()
        dispatchUserRole(unauthorizedUser)
        unauthorizedUser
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
            SyncWorker.cancelPeriodicSync(appContext)
        }
        _authState.value = nextState
    }

    suspend fun refreshCurrentRole(): Result<AuthUser> = withContext(Dispatchers.IO) {
        val currentFbUser = if (isFirebaseInitialized()) FirebaseAuth.getInstance().currentUser else null
        if (currentFbUser != null) {
            try {
                val updated = loadUserRoleAndDispatch(currentFbUser)
                Result.success(updated)
            } catch (e: Exception) {
                recordDiagnostic("Role Refresh Error", e)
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
            val db = FirebaseFirestore.getInstance()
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

    fun observePendingAccessRequests(): Flow<List<StaffAccessRequest>> = callbackFlow {
        if (!isFirebaseInitialized() || FirebaseAuth.getInstance().currentUser == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val db = FirebaseFirestore.getInstance()
        val reqMap = linkedMapOf<String, StaffAccessRequest>()
        val userPendingMap = linkedMapOf<String, StaffAccessRequest>()

        fun emitMerged() {
            val merged = linkedMapOf<String, StaffAccessRequest>()
            userPendingMap.forEach { (k, v) -> merged[k] = v }
            reqMap.forEach { (k, v) -> merged[k] = v }
            trySend(merged.values.sortedByDescending { it.requestedAt })
        }

        val reqListener = db.collection("staff_access_requests")
            .whereEqualTo("status", "PENDING")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "staff_access_requests listener error: ${err.message}")
                    return@addSnapshotListener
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

        val usersListener = db.collection("users")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "users pending listener error: ${err.message}")
                    return@addSnapshotListener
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

        awaitClose {
            reqListener.remove()
            usersListener.remove()
        }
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
            val db = FirebaseFirestore.getInstance()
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
            val db = FirebaseFirestore.getInstance()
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
                val userDoc = db.collection("users").document(normalized).get().await()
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

    suspend fun fetchAllAppUsers(): Result<List<AppUserRecord>> = withContext(Dispatchers.IO) {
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

        return@withContext try {
            val db = FirebaseFirestore.getInstance()
            val usersSnap = db.collection("users").get().await()
            val preSnap = try {
                db.collection("preassigned_roles").get().await()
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
            val db = FirebaseFirestore.getInstance()
            val payload = mutableMapOf<String, Any>(
                "email" to normalized,
                "role" to assignedRole.name,
                "approvedBy" to current.email,
                "approvedAt" to System.currentTimeMillis(),
                "updatedAt" to System.currentTimeMillis()
            )
            permissions?.forEach { (k, v) -> payload[k] = v }
            db.collection("users").document(normalized).set(payload, SetOptions.merge()).await()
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
                val db = FirebaseFirestore.getInstance()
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
        SyncWorker.cancelPeriodicSync(appContext)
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
