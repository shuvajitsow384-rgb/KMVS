package com.example

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUiState
import com.example.data.repository.StoreRepository
import com.example.data.sync.SyncWorker
import com.example.ui.screens.MainAppScreen
import com.example.ui.screens.NavTab
import com.example.ui.screens.auth.BackupPasswordPromptDialog
import com.example.ui.screens.auth.LoginScreen
import com.example.ui.screens.auth.SignInDiagnosticsDialog
import com.example.ui.screens.auth.UnrecognizedAccountScreen
import com.example.ui.theme.AmarDukanTheme
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.LocalWindowHeightSizeClass
import com.example.ui.theme.LocalWindowWidthSizeClass
import com.example.ui.theme.ThemeState
import com.example.ui.viewmodel.AuthViewModel
import com.example.util.HardwareScannerManager
import com.example.util.configureAppCheck
import com.example.widget.AmarDukanWidgetProvider

class MainActivity : ComponentActivity() {
    private val requestedTabState = mutableStateOf<NavTab?>(null)

    private fun parseTab(intent: Intent?): NavTab? {
        val name = intent?.getStringExtra(AmarDukanWidgetProvider.EXTRA_OPEN_TAB) ?: return null
        return NavTab.entries.firstOrNull { it.name == name }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        HardwareScannerManager.init(this)
        ThemeState.init(this)
        if (savedInstanceState == null) {
            requestedTabState.value = parseTab(intent)
        }
        enableEdgeToEdge()

        val authManager = AuthManager.getInstance(this)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            CompositionLocalProvider(
                LocalWindowWidthSizeClass provides windowSizeClass.widthSizeClass,
                LocalWindowHeightSizeClass provides windowSizeClass.heightSizeClass
            ) {
                AmarDukanTheme {
                    val authViewModel: AuthViewModel = viewModel()
                    val authState by authViewModel.authState.collectAsState()
                    val isInitialDone by authManager.isInitialCheckComplete.collectAsState()
                    val lastDiagnostic by authViewModel.lastDiagnostic.collectAsState()
                    var showDiagnosticsModal by remember { mutableStateOf(false) }

                    // Gate ALL Firestore sync & background workers strictly behind signed-in AND authorized staff state.
                    LaunchedEffect(isInitialDone, authState) {
                        if (isInitialDone &&
                            authState is AuthUiState.Authenticated &&
                            authManager.isAuthorizedStaff()
                        ) {
                            StoreRepository.getInstance(this@MainActivity).startAuthorizedSync()
                            SyncWorker.schedulePeriodicSync(this@MainActivity)
                        } else {
                            StoreRepository.stopSyncIfInitialized()
                            SyncWorker.cancelPeriodicSync(this@MainActivity)
                        }
                    }

                    if (showDiagnosticsModal) {
                        SignInDiagnosticsDialog(
                            diagnostic = lastDiagnostic,
                            isFirebaseInit = authManager.isFirebaseInitialized(),
                            onDismiss = { showDiagnosticsModal = false },
                            onRetry = { authManager.signOut() }
                        )
                    }

                    if (!isInitialDone) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = BrandGreen)
                        }
                    } else {
                        when (val state = authState) {
                            is AuthUiState.Authenticated -> {
                                if (authManager.hasActiveFirebaseSession()) {
                                    key(state.user.uid) {
                                        var showBackupPasswordPrompt by remember(state.user.uid) {
                                            mutableStateOf(
                                                authManager.shouldShowBackupPasswordPrompt(state.user.uid)
                                            )
                                        }

                                        MainAppScreen(
                                            currentUser = state.user,
                                            authManager = authManager,
                                            initialTab = requestedTabState.value ?: NavTab.POS_BILL,
                                            requestedTab = requestedTabState.value,
                                            onRequestedTabHandled = { requestedTabState.value = null }
                                        )

                                        if (showBackupPasswordPrompt) {
                                            BackupPasswordPromptDialog(
                                                user = state.user,
                                                authManager = authManager,
                                                onCompleted = { showBackupPasswordPrompt = false },
                                                onSkip = {
                                                    authManager.markBackupPasswordPromptSkipped(state.user.uid)
                                                    showBackupPasswordPrompt = false
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    LoginScreen(
                                        authManager = authManager,
                                        viewModel = authViewModel
                                    )
                                }
                            }

                            is AuthUiState.Unassigned, is AuthUiState.Unrecognized -> {
                                val deniedUser = when (state) {
                                    is AuthUiState.Unassigned -> state.user
                                    is AuthUiState.Unrecognized -> state.user
                                    else -> return@AmarDukanTheme
                                }
                                UnrecognizedAccountScreen(
                                    user = deniedUser,
                                    onSignOut = { authManager.signOut() },
                                    onViewDiagnostics = { showDiagnosticsModal = true },
                                    onRefresh = { authManager.refreshCurrentRole() },
                                    onRequestAccess = { authManager.submitAccessRequest() }
                                )
                            }

                            is AuthUiState.Loading, is AuthUiState.Idle, is AuthUiState.Error -> {
                                LoginScreen(
                                    authManager = authManager,
                                    viewModel = authViewModel
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseTab(intent)?.let { requestedTabState.value = it }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (HardwareScannerManager.onDispatchKeyEvent(event, this)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
