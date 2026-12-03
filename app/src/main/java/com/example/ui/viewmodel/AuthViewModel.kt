package com.example.ui.viewmodel

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUiState
import com.example.data.auth.AuthUser
import com.example.data.auth.DiagnosticReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    val authManager: AuthManager = AuthManager.getInstance(application)

    val authState: StateFlow<AuthUiState> = authManager.authState
    val lastDiagnostic: StateFlow<DiagnosticReport?> = authManager.lastDiagnostic
    val currentUser: StateFlow<AuthUser?> = authManager.currentUser

    private val _isGoogleLoading = MutableStateFlow(false)
    val isGoogleLoading: StateFlow<Boolean> = _isGoogleLoading.asStateFlow()

    fun signInWithGoogle(activity: Activity) {
        if (_isGoogleLoading.value) return
        viewModelScope.launch {
            _isGoogleLoading.value = true
            try {
                authManager.signInWithGoogle(activity)
            } finally {
                _isGoogleLoading.value = false
            }
        }
    }

    fun isFirebaseInitialized(): Boolean = authManager.isFirebaseInitialized()

    fun hasActiveFirebaseSession(): Boolean = authManager.hasActiveFirebaseSession()

    fun activeSessionEmail(): String = authManager.getActiveSessionEmail()

    fun retryAuthorization() {
        viewModelScope.launch {
            authManager.refreshCurrentRole()
        }
    }

    fun reportValidationError(message: String) {
        authManager.reportUiError(message)
    }

    fun clearError() {
        authManager.clearUiError()
    }

    fun signOut() {
        authManager.signOut()
    }
}
