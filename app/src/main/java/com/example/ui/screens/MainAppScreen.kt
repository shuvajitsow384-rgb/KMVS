package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.sync.SyncStatus
import android.widget.Toast
import com.example.ui.components.ActiveStaffBanner
import com.example.ui.components.FullScreenOverlayHostState
import com.example.ui.components.LocalFullScreenOverlayHost
import com.example.ui.components.OwnerPinPromptDialog
import com.example.ui.components.SmsRuntimeCoordinator
import com.example.ui.components.SyncStatusBadge
import com.example.ui.screens.settings.SwitchStaffProfileDialog
import com.example.data.store.NotificationPreferencesStore
import com.example.data.store.NotificationSettingsState
import com.example.notifications.AppNotificationHelper
import com.example.notifications.NotificationDestination
import com.example.ui.screens.settings.NotificationPermissionRationaleDialog
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.KhataLinkHelper
import com.example.util.StaffAccessEngine
import com.example.util.StaffPermission
import kotlinx.coroutines.launch

enum class NavTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTagId: String
) {
    POS_BILL(Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale, "tab_pos_bill"),
    STOCK(Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "tab_stock"),
    KHATA(Icons.Filled.MenuBook, Icons.Outlined.MenuBook, "tab_khata"),
    EXPENSE(Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "tab_expense"),
    PNL(Icons.Filled.Assessment, Icons.Outlined.Assessment, "tab_pnl"),
    SETTINGS(Icons.Filled.Settings, Icons.Outlined.Settings, "tab_settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen(
    currentUser: AuthUser? = null,
    authManager: AuthManager? = null,
    initialTab: NavTab = NavTab.POS_BILL,
    requestedTab: NavTab? = null,
    onRequestedTabHandled: () -> Unit = {},
    requestedNotificationDestination: NotificationDestination? = null,
    onNotificationDestinationHandled: () -> Unit = {},
    storeViewModel: StoreViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            selectedTab = requestedTab
            onRequestedTabHandled()
        }
    }
    LaunchedEffect(requestedNotificationDestination) {
        when (requestedNotificationDestination) {
            NotificationDestination.ORDERS -> {
                selectedTab = NavTab.POS_BILL
                storeViewModel.requestOpenOrdersDialog()
                onNotificationDestinationHandled()
            }
            NotificationDestination.PAYMENT_CLAIMS -> {
                selectedTab = NavTab.KHATA
                storeViewModel.requestOpenPaymentClaims()
                onNotificationDestinationHandled()
            }
            NotificationDestination.LOW_STOCK -> {
                selectedTab = NavTab.STOCK
                storeViewModel.requestOpenLowStockFilter()
                onNotificationDestinationHandled()
            }
            NotificationDestination.KHATA_ALERTS -> {
                selectedTab = NavTab.KHATA
                onNotificationDestinationHandled()
            }
            null -> Unit
        }
    }
    val currentLang = LanguageState.currentLanguage
    val isBn = currentLang == AppLanguage.BN

    val syncStatus by storeViewModel.syncStatus.collectAsState()
    val pendingCount by storeViewModel.pendingSyncCount.collectAsState()
    val lastSyncTime by storeViewModel.lastSyncTimestamp.collectAsState()
    val lastError by storeViewModel.lastError.collectAsState()
    val defaultDbMigrationProgress by storeViewModel.defaultDbMigrationProgress.collectAsState()
    val isExportingFullLocalDb by storeViewModel.isExportingFullLocalDb.collectAsState()
    val syncLogs by storeViewModel.syncLogs.collectAsState()

    val paymentClaims by storeViewModel.paymentClaims.collectAsState()
    val pendingKhataRequests by storeViewModel.pendingKhataRequests.collectAsState()
    val pendingClaimsCount = remember(paymentClaims) {
        paymentClaims.count { KhataLinkHelper.isClaimPending(it.status) }
    }
    val khataBadgeCount = pendingClaimsCount + pendingKhataRequests.size

    val employees by storeViewModel.employees.collectAsState()
    val activeStaffId by storeViewModel.activeStaffId.collectAsState()
    val activeStaffName by storeViewModel.activeStaffName.collectAsState()
    val activeStaffRole by storeViewModel.activeStaffRole.collectAsState()
    val ownerPinEnabled by storeViewModel.ownerPinEnabled.collectAsState()
    val ownerPin by storeViewModel.ownerPin.collectAsState()
    val ownerTempUnlocked by storeViewModel.ownerTempUnlocked.collectAsState()

    val isOwnerProfile = activeStaffId == StaffAccessEngine.OWNER_PROFILE_ID
    val effectiveUser = remember(currentUser, activeStaffId, employees, ownerTempUnlocked) {
        StaffAccessEngine.resolveEffectiveUser(
            signedInUser = currentUser,
            activeStaffId = activeStaffId,
            employees = employees,
            ownerTempUnlocked = ownerTempUnlocked
        )
    }

    val context = LocalContext.current
    LaunchedEffect(Unit) {
        com.example.util.BarcodeScannerWarmup.warmUp(context)
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val notifPrefsStore = remember(context) { NotificationPreferencesStore.getInstance(context) }
    val notificationSettings by notifPrefsStore.settingsFlow.collectAsState(initial = NotificationSettingsState())
    var showNotificationRationaleDialog by remember { mutableStateOf(false) }
    var showSmsPermissionRationaleDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        scope.launch {
            notifPrefsStore.markPermissionPromptHandled(true)
        }
        if (granted) {
            AppNotificationHelper.createNotificationChannels(context)
        }
    }

    val smsPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { _ ->
        StorePreferences.setSmsPermissionPromptShown(context, true)
    }

    LaunchedEffect(notificationSettings.loaded, notificationSettings.permissionPromptHandled) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            notificationSettings.loaded &&
            !notificationSettings.permissionPromptHandled &&
            !AppNotificationHelper.hasNotificationPermission(context)
        ) {
            showNotificationRationaleDialog = true
        }
    }

    val widgetSales by storeViewModel.sales.collectAsState()
    val widgetSaleItems by storeViewModel.allSaleItems.collectAsState()
    val widgetSaleReturns by storeViewModel.saleReturns.collectAsState()
    val widgetReturnItems by storeViewModel.allReturnItems.collectAsState()
    val widgetProducts by storeViewModel.products.collectAsState()
    val widgetLowStock by storeViewModel.lowStockProducts.collectAsState()
    val widgetStoreInfo by com.example.data.store.StoreInfoManager.state.collectAsState()
    LaunchedEffect(
        widgetSales,
        widgetSaleItems,
        widgetSaleReturns,
        widgetReturnItems,
        widgetProducts,
        widgetLowStock,
        widgetStoreInfo.paymentModes,
        widgetStoreInfo.paymentModeBehaviorHistory
    ) {
        val dailyGoal = StorePreferences.getWidgetDailyGoal(context)
        val snap = com.example.ui.screens.settings.computeTodayWidgetSnapshot(
            sales = widgetSales,
            saleItems = widgetSaleItems,
            products = widgetProducts,
            lowStockProducts = widgetLowStock,
            dailyGoal = dailyGoal,
            configuredModes = widgetStoreInfo.paymentModes,
            behaviorHistory = widgetStoreInfo.paymentModeBehaviorHistory,
            saleReturns = widgetSaleReturns,
            allReturnItems = widgetReturnItems
        )
        com.example.widget.AmarDukanWidgetProvider.persistSnapshot(
            context = context,
            todaySales = snap.todaySalesTotal,
            deltaAmount = snap.deltaAmount,
            deltaPct = snap.deltaPct,
            billCount = snap.billCount,
            cashTotal = snap.cashTotal,
            upiTotal = snap.upiTotal,
            profitAmount = snap.profitAmount,
            profitMarginPct = snap.profitMarginPct,
            lowStockCount = snap.lowStockCount,
            creditTotal = snap.creditTotal,
            customModeSummary = snap.customModeSummary
        )
        com.example.widget.AmarDukanWidgetProvider.updateAllWidgets(context)
    }

    LaunchedEffect(Unit) {
        if (StorePreferences.isAutoSendKhataSmsEnabled(context) &&
            !StorePreferences.isSmsPermissionPromptShown(context) &&
            !com.example.util.CustomerNotificationService.hasSendSmsPermission(context)
        ) {
            showSmsPermissionRationaleDialog = true
        }
    }

    var showApprovalDialog by remember { mutableStateOf(false) }
    var pendingEmailToApprove by remember { mutableStateOf("") }
    var selectedRoleToAssign by remember { mutableStateOf(UserRole.EMPLOYEE) }
    var pendingOwnerPinUnlock by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showGlobalSwitchProfileDialog by remember { mutableStateOf(false) }
    val orderAlertSnackbarHostState = remember { SnackbarHostState() }

    fun permissionForTab(tab: NavTab): StaffPermission = when (tab) {
        NavTab.POS_BILL -> StaffPermission.POS_SALES
        NavTab.STOCK -> StaffPermission.MANAGE_INVENTORY
        NavTab.KHATA -> StaffPermission.VIEW_KHATA
        NavTab.EXPENSE -> StaffPermission.MANAGE_EXPENSES
        NavTab.PNL -> StaffPermission.VIEW_REPORTS
        NavTab.SETTINGS -> StaffPermission.ACCESS_SETTINGS
    }

    fun labelForTab(tab: NavTab): String = when (tab) {
        NavTab.POS_BILL -> AppStrings.posBill(currentLang)
        NavTab.STOCK -> AppStrings.stock(currentLang)
        NavTab.KHATA -> AppStrings.khata(currentLang)
        NavTab.EXPENSE -> AppStrings.expense(currentLang)
        NavTab.PNL -> AppStrings.pnl(currentLang)
        NavTab.SETTINGS -> AppStrings.settings(currentLang)
    }

    fun requestOwnerPinOrRun(reason: String, action: () -> Unit) {
        if (ownerPinEnabled && !isOwnerProfile && !ownerTempUnlocked) {
            pendingOwnerPinUnlock = reason to action
        } else {
            action()
        }
    }

    fun navigateToTabWithPermission(tab: NavTab) {
        val perm = permissionForTab(tab)
        if (StaffAccessEngine.hasPermission(effectiveUser, perm, isOwnerProfile, ownerTempUnlocked)) {
            selectedTab = tab
        } else if (ownerPinEnabled) {
            requestOwnerPinOrRun(labelForTab(tab)) {
                selectedTab = tab
            }
        } else {
            Toast.makeText(
                context,
                if (isBn) {
                    "$activeStaffName-এর '${labelForTab(tab)}' দেখার অনুমতি নেই"
                } else {
                    "$activeStaffName does not have permission to open ${labelForTab(tab)}"
                },
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // Automatically exit restricted tabs when switching into a restricted staff profile or locking temp access
    LaunchedEffect(activeStaffId, ownerTempUnlocked, employees) {
        val currentPerm = permissionForTab(selectedTab)
        if (!StaffAccessEngine.hasPermission(effectiveUser, currentPerm, isOwnerProfile, ownerTempUnlocked)) {
            val fallbackTab = NavTab.entries.firstOrNull { tab ->
                StaffAccessEngine.hasPermission(effectiveUser, permissionForTab(tab), isOwnerProfile, ownerTempUnlocked)
            } ?: NavTab.POS_BILL
            selectedTab = fallbackTab
        }
    }

    // Alert on every newly arrived unseen PENDING online order (sound + vibration + snackbar with View)
    LaunchedEffect(storeViewModel) {
        storeViewModel.newPendingOrderAlerts.collect { newOrder ->
            val systemNotifPosted = AppNotificationHelper.hasNotificationPermission(context) &&
                notificationSettings.onlineOrdersEnabled &&
                authManager?.isOwnerOrAdminDevice() == true
            if (!systemNotifPosted) {
                com.example.util.OnlineOrderAlertNotifier.playNotificationSoundAndVibrate(context)
            }
            val snackbarResult = orderAlertSnackbarHostState.showSnackbar(
                message = com.example.util.OnlineOrderAlertNotifier.formatSnackbarMessage(newOrder),
                actionLabel = "View",
                duration = SnackbarDuration.Long,
                withDismissAction = true
            )
            if (snackbarResult == SnackbarResult.ActionPerformed) {
                selectedTab = NavTab.POS_BILL
                storeViewModel.requestOpenOrdersDialog()
            }
        }
    }

    // Notify staff/other devices cleanly when the Store Owner resets store data remotely
    LaunchedEffect(storeViewModel, isBn) {
        storeViewModel.remoteWipeAppliedEvents.collect {
            val msg = if (isBn) {
                "মালিকের স্টোর ডেটা রিসেট এই ডিভাইসে সিঙ্ক হয়েছে"
            } else {
                "Store data reset synced from Owner"
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    if (showApprovalDialog) {
        AlertDialog(
            onDismissRequest = { showApprovalDialog = false },
            title = {
                Text(if (isBn) "নতুন কর্মী অনুমোদন করুন" else "Approve Pending Staff")
            },
            text = {
                Column {
                    Text(
                        text = if (isBn) {
                            "অনুমোদন দিতে কর্মীর ইমেইল লিখুন এবং ভূমিকা নির্ধারণ করুন:"
                        } else {
                            "Enter the staff email to approve and assign their operational role:"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = pendingEmailToApprove,
                        onValueChange = { pendingEmailToApprove = it },
                        label = { Text(if (isBn) "কর্মীর ইমেইল" else "Staff Email") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedRoleToAssign == UserRole.EMPLOYEE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedRoleToAssign = UserRole.EMPLOYEE }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = if (isBn) "ক্যাশিয়ার (Employee)" else "Employee",
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (selectedRoleToAssign == UserRole.EMPLOYEE) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedRoleToAssign == UserRole.STORE_MANAGER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedRoleToAssign = UserRole.STORE_MANAGER }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = if (isBn) "ম্যানেজার (Manager)" else "Store Manager",
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (selectedRoleToAssign == UserRole.STORE_MANAGER) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (pendingEmailToApprove.isNotBlank() && authManager != null) {
                            scope.launch {
                                authManager.approvePendingUser(pendingEmailToApprove, selectedRoleToAssign)
                                showApprovalDialog = false
                                pendingEmailToApprove = ""
                            }
                        }
                    }
                ) {
                    Text(if (isBn) "অনুমোদন করুন" else "Approve")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApprovalDialog = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    val fullScreenOverlayHost = remember { FullScreenOverlayHostState() }

    CompositionLocalProvider(LocalFullScreenOverlayHost provides fullScreenOverlayHost) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                snackbarHost = {
                    SnackbarHost(
                        hostState = orderAlertSnackbarHostState,
                        modifier = Modifier.testTag("online_order_alert_snackbar_host")
                    )
                },
        topBar = {
                if (selectedTab != NavTab.POS_BILL && selectedTab != NavTab.STOCK && selectedTab != NavTab.KHATA && selectedTab != NavTab.EXPENSE && selectedTab != NavTab.PNL && selectedTab != NavTab.SETTINGS) {
                Surface(
                    color = MaterialTheme.appColors.successGreen,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left: Store Icon + App Name + Role Badge
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (currentUser?.role == UserRole.ADMIN) {
                                    IconButton(
                                        onClick = { showApprovalDialog = true },
                                        modifier = Modifier
                                            .size(24.dp)
                                            .testTag("admin_approval_icon")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Group,
                                            contentDescription = "Manage Approvals",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Icon(
                                    imageVector = Icons.Default.Storefront,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = Color.White
                                )

                                Text(
                                    text = AppStrings.appName(currentLang),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp
                                    ),
                                    color = Color.White
                                )

                                val roleName = currentUser?.role?.name ?: "STORE_MANAGER"
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.25f)
                                ) {
                                    Text(
                                        text = roleName,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            // Right: Sync Badge + Language Toggle + Logout Button
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Live Sync Status Badge
                                SyncStatusBadge(
                                    status = syncStatus,
                                    pendingCount = pendingCount,
                                    lastSyncTime = lastSyncTime,
                                    lastError = lastError,
                                    logs = syncLogs,
                                    onTriggerSync = { storeViewModel.triggerManualSync() },
                                    onClearError = { storeViewModel.clearSyncError() },
                                    defaultDbMigrationProgress = defaultDbMigrationProgress,
                                    onResumeDefaultDbMigration = {
                                        storeViewModel.startOrResumeDefaultDbMigrationUpload { res ->
                                            val msg = res.fold(
                                                onSuccess = { it },
                                                onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                                            )
                                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    onTestDefaultDbWriteRead = {
                                        storeViewModel.testDefaultDbWriteAndRead { res ->
                                            val msg = res.fold(
                                                onSuccess = { probe ->
                                                    if (isBn) {
                                                        "${probe.databaseId} এ ১টি রাইট ও ১টি রিড সফল হয়েছে"
                                                    } else {
                                                        "1 write & 1 read succeeded on ${probe.databaseId}"
                                                    }
                                                },
                                                onFailure = { it.message ?: if (isBn) "পরীক্ষা ব্যর্থ হয়েছে" else "Preflight test failed" }
                                            )
                                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    onExportFullLocalDatabaseToUri = { uri ->
                                        storeViewModel.exportFullLocalDatabaseToUri(uri = uri) { res ->
                                            val msg = res.fold(
                                                onSuccess = { summary ->
                                                    if (isBn) {
                                                        "সম্পূর্ণ লোকাল ডাটাবেজ সেভ হয়েছে: ${summary.tableCount}টি টেবিল, ${summary.totalRecords}টি রেকর্ড"
                                                    } else {
                                                        "Full local database saved: ${summary.totalRecords} records across ${summary.tableCount} tables"
                                                    }
                                                },
                                                onFailure = { it.message ?: if (isBn) "এক্সপোর্ট ব্যর্থ হয়েছে" else "Full local DB export failed" }
                                            )
                                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    isExportingLocalDb = isExportingFullLocalDb
                                )

                                // English / Bengali Toggle Button
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.White.copy(alpha = 0.2f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            LanguageState.toggleLanguage()
                                        }
                                        .testTag("language_toggle_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Language,
                                            contentDescription = "Language toggle",
                                            modifier = Modifier.size(14.dp),
                                            tint = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (currentLang == AppLanguage.EN) "বাংলা" else "EN",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                    }
                                }

                                if (authManager != null && currentUser != null) {
                                    IconButton(
                                        onClick = { authManager.signOut() },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("top_bar_sign_out_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Logout,
                                            contentDescription = "Sign Out",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Subtitle line (e.g. "Kali Mata Variety Store")
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = AppStrings.storeSubtitle(currentLang),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(start = 26.dp)
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.appColors.bottomBarBg,
                tonalElevation = 0.dp,
                modifier = Modifier.testTag("bottom_nav_bar")
            ) {
                NavTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val labelText = when (tab) {
                        NavTab.POS_BILL -> AppStrings.posBill(currentLang)
                        NavTab.STOCK -> AppStrings.stock(currentLang)
                        NavTab.KHATA -> AppStrings.khata(currentLang)
                        NavTab.EXPENSE -> AppStrings.expense(currentLang)
                        NavTab.PNL -> AppStrings.pnl(currentLang)
                        NavTab.SETTINGS -> AppStrings.settings(currentLang)
                    }

                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { navigateToTabWithPermission(tab) },
                        icon = {
                            if (tab == NavTab.KHATA && khataBadgeCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = Color(0xFFDC2626),
                                            contentColor = Color.White,
                                            modifier = Modifier.testTag("khata_pending_claims_badge")
                                        ) {
                                            Text(if (khataBadgeCount > 99) "99+" else khataBadgeCount.toString())
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = labelText,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = labelText,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        label = {
                            Text(
                                text = labelText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                ),
                                maxLines = 1
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.appColors.bottomBarSelectedPill,
                            unselectedIconColor = MaterialTheme.appColors.textMuted,
                            unselectedTextColor = MaterialTheme.appColors.textMuted
                        ),
                        modifier = Modifier.testTag(tab.testTagId)
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (!isOwnerProfile) {
                ActiveStaffBanner(
                    isBn = isBn,
                    staffName = activeStaffName,
                    staffRole = activeStaffRole,
                    ownerTempUnlocked = ownerTempUnlocked,
                    onLockTempAccess = {
                        storeViewModel.setOwnerTempUnlocked(false)
                        Toast.makeText(
                            context,
                            if (isBn) "মালিক অস্থায়ী অ্যাক্সেস লক করা হয়েছে" else "Owner temporary unlock locked",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onSwitchProfileClick = { showGlobalSwitchProfileDialog = true }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (selectedTab) {
                    NavTab.POS_BILL -> {
                        PosScreen(
                            viewModel = storeViewModel,
                            currentUserOverride = effectiveUser,
                            onRequestOwnerPinUnlock = ::requestOwnerPinOrRun
                        )
                    }
                    NavTab.STOCK -> {
                        StockScreen(
                            viewModel = storeViewModel,
                            currentUserOverride = effectiveUser
                        )
                    }
                    NavTab.KHATA -> {
                        KhataScreen(viewModel = storeViewModel, currentUser = effectiveUser)
                    }
                    NavTab.EXPENSE -> {
                        ExpenseScreen(viewModel = storeViewModel, currentUser = effectiveUser)
                    }
                    NavTab.PNL -> {
                        PnlScreen(
                            viewModel = storeViewModel,
                            currentUser = effectiveUser,
                            onRequestOwnerPinUnlock = ::requestOwnerPinOrRun
                        )
                    }
                    NavTab.SETTINGS -> {
                        SettingsScreen(
                            viewModel = storeViewModel,
                            currentUser = effectiveUser,
                            authManager = authManager,
                            onNavigateToTab = { navigateToTabWithPermission(it) },
                            onRequestOwnerPinUnlock = ::requestOwnerPinOrRun
                        )
                    }
                }
            }
        }
    }

            if (pendingOwnerPinUnlock != null) {
                val (reason, action) = pendingOwnerPinUnlock!!
                OwnerPinPromptDialog(
                    isBn = isBn,
                    reasonTitle = reason,
                    ownerPin = ownerPin,
                    onVerified = {
                        pendingOwnerPinUnlock = null
                        storeViewModel.setOwnerTempUnlocked(true, reason)
                        action()
                        Toast.makeText(
                            context,
                            if (isBn) "মালিক পিন দিয়ে অস্থায়ীভাবে আনলক হয়েছে" else "Temporarily unlocked with Owner PIN",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onFailedAttempt = { msg ->
                        storeViewModel.logStaffActivity(msg, "ACCESS")
                    },
                    onDismiss = { pendingOwnerPinUnlock = null }
                )
            }

            if (showGlobalSwitchProfileDialog) {
                SwitchStaffProfileDialog(
                    isBn = isBn,
                    activeStaffId = activeStaffId,
                    employees = employees,
                    ownerPinEnabled = ownerPinEnabled,
                    ownerPin = ownerPin,
                    onSwitchProfile = { id, name, roleLabel ->
                        storeViewModel.switchActiveStaffProfile(id, name, roleLabel)
                        Toast.makeText(
                            context,
                            if (isBn) "সক্রিয় প্রোফাইল: $name" else "Active profile: $name",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onFailedAttempt = { msg ->
                        storeViewModel.logStaffActivity(msg, "ACCESS")
                    },
                    onDismiss = { showGlobalSwitchProfileDialog = false }
                )
            }

            fullScreenOverlayHost.overlays.forEach { (overlayToken, overlayContent) ->
                androidx.compose.runtime.key(overlayToken) {
                    overlayContent()
                }
            }

            if (showNotificationRationaleDialog) {
                NotificationPermissionRationaleDialog(
                    isBn = isBn,
                    onAllowClick = {
                        showNotificationRationaleDialog = false
                        scope.launch {
                            notifPrefsStore.markPermissionPromptHandled(true)
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onDismissClick = {
                        showNotificationRationaleDialog = false
                        scope.launch {
                            notifPrefsStore.markPermissionPromptHandled(true)
                        }
                    }
                )
            }

            if (showSmsPermissionRationaleDialog && !showNotificationRationaleDialog) {
                AlertDialog(
                    onDismissRequest = {
                        showSmsPermissionRationaleDialog = false
                        StorePreferences.setSmsPermissionPromptShown(context, true)
                    },
                    title = {
                        Text(
                            text = if (isBn) "স্বয়ংক্রিয় খাতা SMS চালু করুন" else "Enable Automatic Khata SMS",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isBn) {
                                    "খাতায় বাকি যোগ বা পেমেন্ট সেভ করার সাথে সাথে কোনো পপআপ ছাড়াই ব্যাকগ্রাউন্ডে গ্রাহককে স্বয়ংক্রিয়ভাবে SMS পাঠাতে 'Send SMS' অনুমতি দিন।"
                                } else {
                                    "Allow 'Send SMS' permission so Khata credit and payment entries automatically send an SMS in the background with no extra popup."
                                },
                                fontSize = 13.sp
                            )
                            Text(
                                text = if (isBn) {
                                    "Xiaomi / MIUI টিপস: App permissions-এ 'Send SMS' অনুমতি দিন, Battery saver-এ 'No restrictions' রাখুন এবং MIUI যদি 'may cost money' প্রম্পট দেখায় তবে 'Always allow' বেছে নিন।"
                                } else {
                                    "Xiaomi / MIUI tip: Allow 'Send SMS' in App permissions, set battery to 'No restrictions', and if MIUI shows a 'may cost money' prompt, choose 'Always allow'."
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        androidx.compose.material3.Button(
                            onClick = {
                                showSmsPermissionRationaleDialog = false
                                StorePreferences.setSmsPermissionPromptShown(context, true)
                                smsPermissionLauncher.launch(android.Manifest.permission.SEND_SMS)
                            },
                            modifier = Modifier.testTag("allow_auto_sms_permission_button")
                        ) {
                            Text(if (isBn) "অনুমতি দিন" else "Allow Send SMS")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                showSmsPermissionRationaleDialog = false
                                StorePreferences.setSmsPermissionPromptShown(context, true)
                            },
                            modifier = Modifier.testTag("later_auto_sms_permission_button")
                        ) {
                            Text(if (isBn) "পরে" else "Later")
                        }
                    }
                )
            }

            SmsRuntimeCoordinator(
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
fun EmptyTabScreenContent(
    tab: NavTab,
    currentLang: AppLanguage,
    syncStatus: SyncStatus,
    productsCount: Int,
    customersCount: Int,
    salesCount: Int,
    expensesCount: Int
) {
    val title = when (tab) {
        NavTab.POS_BILL -> AppStrings.posBill(currentLang)
        NavTab.STOCK -> AppStrings.stock(currentLang)
        NavTab.KHATA -> AppStrings.khata(currentLang)
        NavTab.EXPENSE -> AppStrings.expense(currentLang)
        NavTab.PNL -> AppStrings.pnl(currentLang)
        NavTab.SETTINGS -> AppStrings.settings(currentLang)
    }

    val subtitle = when (tab) {
        NavTab.POS_BILL -> if (currentLang == AppLanguage.EN) {
            "Point of Sale terminal for quick billing, barcode scanner, cart calculations & thermal receipt printing."
        } else {
            "দ্রুত বিলিং, বারকোড স্ক্যানার, কার্ট ক্যালকুলেশন ও থার্মাল প্রিন্টারের পিওএস টার্মিনাল।"
        }
        NavTab.STOCK -> if (currentLang == AppLanguage.EN) {
            "Real-time inventory management with piece/packet units, decimal quantities, low stock alerts & batch expiry."
        } else {
            "পিস/প্যাকেট ইউনিট, দশমিক মজুদ, কম স্টকের সতর্কতা ও ব্যাচ মেয়াদসহ ইনভেন্টরি ব্যবস্থাপনা।"
        }
        NavTab.KHATA -> if (currentLang == AppLanguage.EN) {
            "Customer credit ledger, outstanding balance tracking, credit limit alerts, interest rules & digital payment claims."
        } else {
            "গ্রাহকের বাকি খাতা, মোট বকেয়ার হিসাব, ক্রেডিট লিমিট সতর্কতা, সুদ ও পেমেন্ট দাবি যাচাই।"
        }
        NavTab.EXPENSE -> if (currentLang == AppLanguage.EN) {
            "Daily shop expenditure tracker, recurring operational bills & categorical expense breakdown."
        } else {
            "দোকানের দৈনন্দিন খরচ, মাসিক রিকারিং বিল ও ক্যাটাগরিভিত্তিক খরচের ট্র্যাকার।"
        }
        NavTab.PNL -> if (currentLang == AppLanguage.EN) {
            "Financial intelligence, daily gross profit, weekly revenue analysis & multi-period P&L reporting."
        } else {
            "ব্যবসায়িক অন্তর্দৃষ্টি, দৈনিক মোট লাভ, সাপ্তাহিক বিক্রি ও বহু-সময়ের লাভ-ক্ষতির পূর্ণাঙ্গ রিপোর্ট।"
        }
        NavTab.SETTINGS -> if (currentLang == AppLanguage.EN) {
            "Store configuration, Bluetooth printer setup, Google Drive & local backups, staff permissions & sync diagnostic."
        } else {
            "দোকানের তথ্য, ব্লুটুথ প্রিন্টার জোড়া, গুগল ড্রাইভ ও ব্যাকআপ, কর্মী অনুমতি ও সিঙ্ক ডায়াগনস্টিক।"
        }
    }

    val phaseNote = when (tab) {
        NavTab.POS_BILL -> if (currentLang == AppLanguage.EN) "Ready for Phase 4 (POS & Receipts)" else "ফেজ ৪ (পিওএস ও রসিদ) এর জন্য প্রস্তুত"
        NavTab.STOCK -> if (currentLang == AppLanguage.EN) "Ready for Phase 3 (Stock & Batches)" else "ফেজ ৩ (স্টক ও ব্যাচ) এর জন্য প্রস্তুত"
        NavTab.KHATA -> if (currentLang == AppLanguage.EN) "Ready for Phase 5 (Khata & Claims)" else "ফেজ ৫ (খাতা ও পেমেন্ট) এর জন্য প্রস্তুত"
        NavTab.EXPENSE -> if (currentLang == AppLanguage.EN) "Ready for Phase 6 (Purchases & Expenses)" else "ফেজ ৬ (ক্রয় ও খরচ) এর জন্য প্রস্তুত"
        NavTab.PNL -> if (currentLang == AppLanguage.EN) "Ready for Phase 8 (P&L Reports)" else "ফেজ ৮ (লাভ-ক্ষতি রিপোর্ট) এর জন্য প্রস্তুত"
        NavTab.SETTINGS -> if (currentLang == AppLanguage.EN) "Ready for Phase 10 (Settings & Backup)" else "ফেজ ১০ (সেটিংস ও ব্যাকআপ) এর জন্য প্রস্তুত"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        // Large icon circle
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = tab.selectedIcon,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Title
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Foundation badge
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = AppStrings.phase2Badge(currentLang),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Subtitle description
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(
                lineHeight = 22.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(28.dp))

        // Information card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    text = if (currentLang == AppLanguage.EN) "Data Layer & Sync Status" else "ডাটা লেয়ার ও সিঙ্ক স্থিতি",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                StatusItem(
                    label = if (currentLang == AppLanguage.EN) "Firestore Live Sync" else "ফায়ারবেস লাইভ সিঙ্ক",
                    status = when (syncStatus) {
                        SyncStatus.LIVE_ACTIVE -> if (currentLang == AppLanguage.EN) "Active (Default DB)" else "সক্রিয়"
                        SyncStatus.SYNCING -> if (currentLang == AppLanguage.EN) "Syncing..." else "সিঙ্ক চলছে..."
                        SyncStatus.ERROR -> if (currentLang == AppLanguage.EN) "Error (Check badge)" else "ত্রুটি"
                        SyncStatus.OFFLINE -> if (currentLang == AppLanguage.EN) "Offline Cache" else "অফলাইন ক্যাশ"
                    }
                )
                StatusItem(
                    label = if (currentLang == AppLanguage.EN) "Products in Room" else "রুম-এ প্রোডাক্ট",
                    status = "$productsCount ${if (currentLang == AppLanguage.EN) "items" else "টি"}"
                )
                StatusItem(
                    label = if (currentLang == AppLanguage.EN) "Customers in Room" else "রুম-এ কাস্টমার",
                    status = "$customersCount ${if (currentLang == AppLanguage.EN) "accounts" else "জন"}"
                )
                StatusItem(
                    label = if (currentLang == AppLanguage.EN) "Sales in Room" else "রুম-এ বিক্রির বিল",
                    status = "$salesCount ${if (currentLang == AppLanguage.EN) "bills" else "টি"}"
                )
                StatusItem(
                    label = if (currentLang == AppLanguage.EN) "Expenses in Room" else "রুম-এ মোট খরচ",
                    status = "$expensesCount ${if (currentLang == AppLanguage.EN) "entries" else "টি"}"
                )
                StatusItem(
                    label = if (currentLang == AppLanguage.EN) "Next Milestone" else "পরবর্তী ধাপ",
                    status = phaseNote
                )
            }
        }
    }
}

@Composable
private fun StatusItem(label: String, status: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = status,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
