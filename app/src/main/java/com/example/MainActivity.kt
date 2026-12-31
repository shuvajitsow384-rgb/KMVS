package com.example

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUiState
import com.example.data.repository.StoreRepository
import com.example.data.sync.SyncWorker
import com.example.ui.screens.MainAppScreen
import com.example.ui.screens.NavTab
import com.example.ui.screens.auth.LoginScreen
import com.example.ui.screens.auth.SignInDiagnosticsDialog
import com.example.ui.screens.auth.UnrecognizedAccountScreen
import com.example.ui.theme.AmarDukanTheme
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.LocalWindowHeightSizeClass
import com.example.ui.theme.LocalWindowWidthSizeClass
import com.example.ui.theme.ThemeState
import com.example.ui.viewmodel.AuthViewModel
import com.example.notifications.AppNotificationHelper
import com.example.notifications.LowStockSummaryWorker
import com.example.notifications.NotificationDestination
import com.example.util.FirestoreReadTelemetry
import com.example.util.HardwareScannerManager
import com.example.util.ListenerRestartReason
import com.example.util.configureAppCheck
import com.example.widget.AmarDukanWidgetProvider

class MainActivity : ComponentActivity() {
    private val requestedTabState = mutableStateOf<NavTab?>(null)
    private val requestedNotificationDestinationState = mutableStateOf<NotificationDestination?>(null)

    private fun parseTab(intent: Intent?): NavTab? {
        val name = intent?.getStringExtra(AmarDukanWidgetProvider.EXTRA_OPEN_TAB) ?: return null
        return NavTab.entries.firstOrNull { it.name == name }
    }

    private fun parseNotificationDestination(intent: Intent?): NotificationDestination? {
        val name = intent?.getStringExtra(AppNotificationHelper.EXTRA_NOTIFICATION_DESTINATION) ?: return null
        return runCatching { NotificationDestination.valueOf(name) }.getOrNull()
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val notifDest = parseNotificationDestination(intent)
        if (notifDest != null) {
            requestedNotificationDestinationState.value = notifDest
            requestedTabState.value = when (notifDest) {
                NotificationDestination.ORDERS -> NavTab.POS_BILL
                NotificationDestination.PAYMENT_CLAIMS,
                NotificationDestination.KHATA_ALERTS -> NavTab.KHATA
                NotificationDestination.LOW_STOCK -> NavTab.STOCK
            }
            return
        }
        parseTab(intent)?.let { requestedTabState.value = it }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        com.example.data.ai.AiServiceConfig.init(this)
        com.example.data.ai.VoiceAliasStore.init(this)
        FirestoreReadTelemetry.init(this)
        HardwareScannerManager.init(this)
        ThemeState.init(this)
        if (savedInstanceState == null) {
            handleDeepLinkIntent(intent)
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
                    // App-wide SingletonListenerGuard inside StoreRepository & AuthManager guarantees listeners
                    // are attached once per (uid, db) session and NEVER restarted on Activity rotation or recomposition.
                    LaunchedEffect(isInitialDone, authState) {
                        if (!isInitialDone) return@LaunchedEffect
                        if (authState is AuthUiState.Authenticated && authManager.isAuthorizedStaff()) {
                            StoreRepository.getInstance(this@MainActivity)
                                .startAuthorizedSync(ListenerRestartReason.APP_START)
                            authManager.startAccessRequestListenerIfAuthorized(ListenerRestartReason.APP_START)
                            SyncWorker.schedulePeriodicSync(this@MainActivity)
                            if (authManager.isOwnerOrAdminDevice()) {
                                LowStockSummaryWorker.scheduleDaily(this@MainActivity)
                            } else {
                                LowStockSummaryWorker.cancelDaily(this@MainActivity)
                            }
                        } else {
                            StoreRepository.stopSyncIfInitialized(stoppedForAuthChange = true)
                            authManager.stopAccessRequestListener()
                            SyncWorker.cancelPeriodicSync(this@MainActivity)
                            LowStockSummaryWorker.cancelDaily(this@MainActivity)
                        }
                    }

                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner, isInitialDone, authState) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME &&
                                isInitialDone &&
                                authState is AuthUiState.Authenticated &&
                                authManager.isAuthorizedStaff()
                            ) {
                                StoreRepository.getInstance(this@MainActivity)
                                    .refreshHistoricalDeltasIfStale(minIntervalMs = 2 * 60_000L)
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularProgressIndicator(color = BrandGreen)
                                Text(
                                    text = "Opening store...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        when (val state = authState) {
                            is AuthUiState.Authenticated -> {
                                if (authManager.hasActiveFirebaseSession()) {
                                    key(state.user.uid) {
                                        MainAppScreen(
                                            currentUser = state.user,
                                            authManager = authManager,
                                            initialTab = requestedTabState.value ?: NavTab.POS_BILL,
                                            requestedTab = requestedTabState.value,
                                            onRequestedTabHandled = { requestedTabState.value = null },
                                            requestedNotificationDestination = requestedNotificationDestinationState.value,
                                            onNotificationDestinationHandled = {
                                                requestedNotificationDestinationState.value = null
                                            }
                                        )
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
        handleDeepLinkIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (HardwareScannerManager.onDispatchKeyEvent(event, this)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
