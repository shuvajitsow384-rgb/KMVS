package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUser
import com.example.data.model.Employee
import com.example.ui.components.KhataInterestSettingsDialog
import com.example.ui.components.OfflineLocalModeDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.screens.settings.AppSystemTab
import com.example.ui.screens.settings.BillingHardwareTab
import com.example.ui.screens.settings.CloudBackupTab
import com.example.ui.screens.settings.EditStoreInformationDialog
import com.example.ui.screens.settings.OwnerPinDialog
import com.example.ui.screens.settings.SettingsPalette
import com.example.ui.screens.settings.StaffActivityLogsDialog
import com.example.ui.screens.settings.StaffApprovalRequestsDialog
import com.example.ui.screens.settings.StaffAttendanceDialog
import com.example.ui.screens.settings.StaffListManagementDialog
import com.example.ui.screens.settings.StaffPayrollDialog
import com.example.ui.screens.settings.StoreQrCodeDialog
import com.example.ui.screens.settings.StoreStaffTab
import com.example.ui.screens.settings.SwitchStaffProfileDialog
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveCenteredPage
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel

private enum class SettingsSubTab(
    val titleEn: String,
    val titleBn: String,
    val icon: ImageVector,
    val tag: String
) {
    STORE_STAFF("Store & Staff", "স্টোর ও কর্মী", Icons.Outlined.Storefront, "settings_subtab_store_staff"),
    BILLING_HARDWARE("Billing & Hardware", "বিলিং ও প্রিন্টার", Icons.Outlined.Print, "settings_subtab_billing_hardware"),
    CLOUD_BACKUP("Cloud & Backup", "ক্লাউড ও ব্যাকআপ", Icons.Outlined.CloudUpload, "settings_subtab_cloud_backup"),
    APP_SYSTEM("App & System", "অ্যাপ ও সিস্টেম", Icons.Outlined.Tune, "settings_subtab_app_system")
}

@Composable
fun SettingsScreen(
    viewModel: StoreViewModel,
    currentUser: AuthUser? = null,
    authManager: AuthManager? = null,
    onNavigateToTab: (NavTab) -> Unit = {},
    onRequestOwnerPinUnlock: ((reason: String, onUnlocked: () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val isBn = LanguageState.currentLanguage == AppLanguage.BN

    var selectedSubTabKey by rememberSaveable { mutableStateOf(SettingsSubTab.STORE_STAFF.name) }
    val selectedSubTab = remember(selectedSubTabKey) {
        runCatching { SettingsSubTab.valueOf(selectedSubTabKey) }.getOrDefault(SettingsSubTab.STORE_STAFF)
    }
    val isTablet = isTabletWidth()

    // ViewModel state flows
    val syncStatus by viewModel.syncStatus.collectAsState()
    val pendingCount by viewModel.pendingSyncCount.collectAsState()
    val lastSyncTime by viewModel.lastSyncTimestamp.collectAsState()
    val lastError by viewModel.lastError.collectAsState()
    val syncLogs by viewModel.syncLogs.collectAsState()
    val missingBillsReport by viewModel.missingBillsReport.collectAsState()
    val isCheckingMissingBills by viewModel.isCheckingMissingBills.collectAsState()

    val products by viewModel.products.collectAsState()
    val lowStockProducts by viewModel.lowStockProducts.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val sales by viewModel.sales.collectAsState()
    val allSaleItems by viewModel.allSaleItems.collectAsState()
    val saleReturns by viewModel.saleReturns.collectAsState()
    val allReturnItems by viewModel.allReturnItems.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val onlineOrders by viewModel.onlineOrders.collectAsState()
    val isWipingStoreData by viewModel.isWipingStoreData.collectAsState()
    val wipeProgressMessage by viewModel.wipeProgressMessage.collectAsState()
    val migrationState by viewModel.migrationState.collectAsState()
    val legacyConfig by viewModel.legacyConfig.collectAsState()
    val legacySignedInAccount by viewModel.legacySignedInAccount.collectAsState()
    val legacyServiceAccount by viewModel.legacyServiceAccount.collectAsState()
    val isRepairingProducts by viewModel.isRepairingProducts.collectAsState()
    val recoveryInspection by viewModel.productRecoveryInspection.collectAsState()
    val recoverableProductsCount = recoveryInspection.activeCount

    val employees by viewModel.employees.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val salaryDues by viewModel.salaryDues.collectAsState()
    val salaryPayments by viewModel.salaryPayments.collectAsState()
    val advances by viewModel.employeeAdvances.collectAsState()

    val settingsScope = rememberCoroutineScope()
    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()

    // Persisted Store & Staff state
    var storeName by remember { mutableStateOf(StorePreferences.getStoreName(context)) }
    var proprietor by remember { mutableStateOf(StorePreferences.getProprietor(context)) }
    var phone by remember { mutableStateOf(StorePreferences.getPhone(context)) }
    var address by remember { mutableStateOf(StorePreferences.getAddress(context)) }
    var upiId by remember { mutableStateOf(com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context).upiVpa) }
    var receiptFooter by remember { mutableStateOf(StorePreferences.getReceiptFooter(context)) }
    var paperSize by remember { mutableStateOf(StorePreferences.getPaperSize(context)) }
    var storeSlug by remember { mutableStateOf(StorePreferences.getOnlineStoreSlug(context)) }
    var onlineOrderingEnabled by remember { mutableStateOf(StorePreferences.isOnlineOrderingEnabled(context)) }
    var homeDeliveryEnabled by remember { mutableStateOf(StorePreferences.isHomeDeliveryEnabled(context)) }

    LaunchedEffect(storeInfoState) {
        if (storeInfoState.storeName.isNotBlank()) storeName = storeInfoState.storeName
        if (storeInfoState.cloudSynced || storeInfoState.address.isNotBlank()) address = storeInfoState.address
        if (storeInfoState.cloudSynced || storeInfoState.phone.isNotBlank()) phone = storeInfoState.phone
        if (storeInfoState.cloudSynced || storeInfoState.upiVpa.isNotBlank()) upiId = storeInfoState.upiVpa
    }

    val ownerPinEnabled by viewModel.ownerPinEnabled.collectAsState()
    val ownerPin by viewModel.ownerPin.collectAsState()
    val activeStaffId by viewModel.activeStaffId.collectAsState()
    val activeStaffName by viewModel.activeStaffName.collectAsState()
    val activeStaffRole by viewModel.activeStaffRole.collectAsState()
    val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
    val activityLogs by viewModel.staffActivityLogs.collectAsState()

    val emptyPendingRequestsFlow = remember { kotlinx.coroutines.flow.MutableStateFlow<List<com.example.data.auth.StaffAccessRequest>>(emptyList()) }
    val pendingRequests by (authManager?.pendingAccessRequests ?: emptyPendingRequestsFlow).collectAsState()

    val isOwnerProfile = activeStaffId == com.example.util.StaffAccessEngine.OWNER_PROFILE_ID
    val activeEmployeesCount = remember(employees) { employees.count { it.isActive } }

    // Dialog toggles
    var showEditStoreDialog by remember { mutableStateOf(false) }
    var showStoreQrDialog by remember { mutableStateOf(false) }
    var showRequestsDialog by remember { mutableStateOf(false) }
    var showStaffListDialog by remember { mutableStateOf(false) }
    var showAttendanceDialog by remember { mutableStateOf(false) }
    var showPayrollDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showOwnerPinDialog by remember { mutableStateOf(false) }
    var showSwitchProfileDialog by remember { mutableStateOf(false) }
    var showInterestDialog by remember { mutableStateOf(false) }
    var interestSettingsVersion by remember { mutableIntStateOf(0) }
    var showOfflineSyncDetailsDialog by remember { mutableStateOf(false) }
    var showRecoveryReviewDialog by remember { mutableStateOf(false) }
    var recoveryInitialShowDismissed by remember { mutableStateOf(false) }
    var employeeToDelete by remember { mutableStateOf<Employee?>(null) }

    fun pushStoreCloud(
        newName: String = storeName,
        newProp: String = proprietor,
        newPhone: String = phone,
        newAddr: String = address,
        newUpi: String = upiId,
        newOrdering: Boolean = onlineOrderingEnabled,
        newDelivery: Boolean = homeDeliveryEnabled
    ) {
        viewModel.pushStoreSettingsToCloud(
            storeName = newName,
            proprietor = newProp,
            phone = newPhone,
            address = newAddr,
            upiId = newUpi,
            onlineOrderingEnabled = newOrdering,
            homeDeliveryEnabled = newDelivery
        )
    }

    fun recordLog(action: String, category: String = "GENERAL") {
        viewModel.logStaffActivity(action = action, category = category)
    }

    fun guardOwnerAction(reason: String, action: () -> Unit) {
        if (!isOwnerProfile && !ownerTempUnlocked && ownerPinEnabled && onRequestOwnerPinUnlock != null) {
            onRequestOwnerPinUnlock(reason, action)
        } else {
            action()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SettingsPalette.ScreenBg)
    ) {
        // Top 4-Tab Bar matching reference screenshot
        Surface(
            color = SettingsPalette.CardSurface,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                com.example.ui.screens.settings.HostingProjectMismatchBanner(
                    isBn = isBn,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                Row(
                    modifier = Modifier
                        .adaptiveCenteredPage()
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SettingsSubTab.entries.forEach { tab ->
                        val isSelected = selectedSubTab == tab
                        val tintColor = if (isSelected) SettingsPalette.Maroon else SettingsPalette.UnselectedTab

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .then(if (isTablet) Modifier.defaultMinSize(minHeight = 48.dp) else Modifier)
                                .clickable { selectedSubTabKey = tab.name }
                                .testTag(tab.tag)
                                .padding(top = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.titleEn,
                                tint = tintColor,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isBn) tab.titleBn else tab.titleEn,
                                fontSize = adaptiveBodySize(11.sp, 14.sp),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = tintColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .height(2.5.dp)
                                    .background(if (isSelected) SettingsPalette.Maroon else Color.Transparent)
                            )
                        }
                    }
                }
                HorizontalDivider(color = SettingsPalette.CardBorder, thickness = 1.dp)
            }
        }

        // Active Sub-Tab Body
        Box(modifier = Modifier.weight(1f)) {
            when (selectedSubTab) {
                SettingsSubTab.STORE_STAFF -> {
                    val storeUrl = StorePreferences.getOnlineStoreUrl(context)
                    val isPublishingCatalog by viewModel.isPublishingCatalog.collectAsState()
                    val publishCatalogProgress by viewModel.publishCatalogProgress.collectAsState()
                    val lastCatalogPublishedTs by viewModel.lastCatalogPublishedTimestamp.collectAsState()
                    val lastCatalogPublishResult by viewModel.lastCatalogPublishResult.collectAsState()
                    val visibleCatalogCount = remember(products) {
                        com.example.util.OnlineCatalogPublisher.countVisibleProducts(products)
                    }
                    val hiddenCatalogProductNames = remember(products) {
                        com.example.util.OnlineCatalogPublisher.findHiddenProductNames(products)
                    }
                    val webReadyPhotosCount = remember(products) {
                        com.example.util.OnlineCatalogPublisher.countWebReadyPhotos(products)
                    }
                    val photosNeedingUpgradeCount = remember(products) {
                        com.example.util.OnlineCatalogPublisher.countPhotosNeedingUpgrade(products)
                    }
                    StoreStaffTab(
                        isBn = isBn,
                        storeName = storeName,
                        address = address,
                        phone = phone,
                        proprietor = proprietor,
                        upiId = upiId,
                        onlineOrderingEnabled = onlineOrderingEnabled,
                        homeDeliveryEnabled = homeDeliveryEnabled,
                        ownerPinEnabled = ownerPinEnabled,
                        activeStaffName = activeStaffName,
                        activeStaffRole = activeStaffRole,
                        staffCount = activeEmployeesCount,
                        pendingRequestsCount = pendingRequests.size,
                        visibleCatalogProductsCount = visibleCatalogCount,
                        totalCatalogProductsCount = products.size,
                        webReadyPhotosCount = webReadyPhotosCount,
                        photosNeedingUpgradeCount = photosNeedingUpgradeCount,
                        hiddenCatalogProductNames = hiddenCatalogProductNames,
                        lastCatalogPublishResult = lastCatalogPublishResult,
                        lastCatalogPublishedTimestamp = lastCatalogPublishedTs,
                        isPublishingCatalog = isPublishingCatalog,
                        publishCatalogProgress = publishCatalogProgress,
                        onPublishOnlineCatalogClick = {
                            viewModel.publishOnlineCatalog { result ->
                                if (result.isSuccess) {
                                    val summary = result.getOrThrow()
                                    val msg = com.example.util.OnlineCatalogPublisher.formatCloudVerifiedToastMessage(
                                        result = summary,
                                        isBn = isBn
                                    )
                                    recordLog(
                                        "Published ${summary.publishedCount} products (${summary.photosSyncedCount} with photos; cloud live ${summary.cloudVisibleCount}) to online catalog"
                                    )
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                } else {
                                    val errMsg = result.exceptionOrNull()?.message
                                        ?: if (isBn) "অনলাইন ক্যাটালগ প্রকাশ করা যায়নি" else "Failed to publish online catalog"
                                    Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onShowAllHiddenOnlineClick = {
                            viewModel.makeAllProductsVisibleOnline { result ->
                                if (result.isSuccess) {
                                    val summary = result.getOrThrow()
                                    val msg = com.example.util.OnlineCatalogPublisher.formatCloudVerifiedToastMessage(
                                        result = summary,
                                        isBn = isBn
                                    )
                                    recordLog("Enabled online visibility for all products (${summary.cloudVisibleCount} live)")
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                } else {
                                    val errMsg = result.exceptionOrNull()?.message
                                        ?: if (isBn) "অনলাইন দৃশ্যমানতা আপডেট ব্যর্থ" else "Failed to enable online visibility"
                                    Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onEditStoreClick = { showEditStoreDialog = true },
                        onSaveUpiId = { newUpi ->
                            val cleanVpa = com.example.util.UpiQrUrlBuilder.sanitizeValidUpiVpa(newUpi)
                            upiId = cleanVpa
                            StorePreferences.setUpiId(context, cleanVpa)
                            settingsScope.launch {
                                com.example.data.store.StoreInfoManager.saveLocalStoreProfile(
                                    context = context,
                                    storeName = storeName,
                                    address = address,
                                    phone = phone,
                                    upiVpa = cleanVpa
                                )
                            }
                            pushStoreCloud(newUpi = cleanVpa)
                            recordLog("Updated Store UPI ID: ${cleanVpa.ifBlank { "(cleared)" }}")
                            Toast.makeText(
                                context,
                                if (isBn) "UPI ID সংরক্ষিত হয়েছে" else "UPI ID saved",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onCopyStoreLinkClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Online Store Link", storeUrl))
                            Toast.makeText(
                                context,
                                if (isBn) "স্টোর লিঙ্ক কপি হয়েছে" else "Store link copied!",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onToggleOnlineOrdering = { enabled ->
                            onlineOrderingEnabled = enabled
                            StorePreferences.setOnlineOrderingEnabled(context, enabled)
                            pushStoreCloud(newOrdering = enabled)
                            recordLog(if (enabled) "Enabled Online Ordering" else "Paused Online Ordering")
                        },
                        onToggleHomeDelivery = { enabled ->
                            homeDeliveryEnabled = enabled
                            StorePreferences.setHomeDeliveryEnabled(context, enabled)
                            pushStoreCloud(newDelivery = enabled)
                            recordLog(if (enabled) "Enabled Home Delivery" else "Switched Delivery to Pickup Only")
                        },
                        onShareOnlineStoreClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Order online from $storeName: $storeUrl"
                                )
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Online Store"))
                        },
                        onOpenStoreQrClick = { showStoreQrDialog = true },
                        onOpenRequestsClick = {
                            guardOwnerAction(if (isBn) "কর্মী অনুমোদন অনুরোধ" else "Staff Access Requests") {
                                showRequestsDialog = true
                            }
                        },
                        onOpenStaffListClick = {
                            guardOwnerAction(if (isBn) "কর্মচারী তালিকা" else "Staff List & Permissions") {
                                showStaffListDialog = true
                            }
                        },
                        onOpenAttendanceClick = { showAttendanceDialog = true },
                        onOpenPayrollClick = {
                            guardOwnerAction(if (isBn) "কর্মচারী বেতন ও অগ্রিম" else "Staff Payroll") {
                                showPayrollDialog = true
                            }
                        },
                        onOpenLogsClick = { showLogsDialog = true },
                        onChangePinClick = {
                            guardOwnerAction(if (isBn) "মালিক পিন পরিবর্তন" else "Change Owner PIN") {
                                showOwnerPinDialog = true
                            }
                        },
                        onSwitchProfileClick = { showSwitchProfileDialog = true }
                    )
                }

                SettingsSubTab.BILLING_HARDWARE -> {
                    val khataItemsBackfillProgress by viewModel.khataItemsBackfillProgress.collectAsState()
                    val loyaltyConfig by viewModel.loyaltyConfig.collectAsState()
                    val voiceLocaleOption by viewModel.voiceLocaleOption.collectAsState()
                    val voiceAutoAddSingleMatch by viewModel.voiceAutoAddSingleMatch.collectAsState()
                    val voiceContinuousMode by viewModel.voiceContinuousMode.collectAsState()
                    val voiceSoundFeedbackEnabled by viewModel.voiceSoundFeedbackEnabled.collectAsState()
                    val voiceSpokenConfirmEnabled by viewModel.voiceSpokenConfirmEnabled.collectAsState()
                    val voiceAiBoostEnabled by viewModel.voiceAiBoostEnabled.collectAsState()
                    val rewardCoupons by viewModel.rewardCoupons.collectAsState()
                    LaunchedEffect(Unit) {
                        viewModel.refreshKhataItemsBackfillProgress()
                    }
                    BillingHardwareTab(
                        isBn = isBn,
                        storeName = storeName,
                        address = address,
                        phone = phone,
                        upiId = upiId,
                        receiptFooter = receiptFooter,
                        paperSize = paperSize,
                        onPaperSizeChange = { newPaper ->
                            paperSize = newPaper
                            recordLog("Updated receipt paper width to $newPaper")
                        },
                        onOpenStoreEdit = { showEditStoreDialog = true },
                        onOpenKhataInterestSettings = { showInterestDialog = true },
                        interestSettingsVersion = interestSettingsVersion,
                        onUpiOrFooterUpdated = { newUpi, newFooter ->
                            val cleanVpa = com.example.util.UpiQrUrlBuilder.sanitizeValidUpiVpa(newUpi)
                            upiId = cleanVpa
                            receiptFooter = newFooter
                            settingsScope.launch {
                                com.example.data.store.StoreInfoManager.saveLocalStoreProfile(
                                    context = context,
                                    storeName = storeName,
                                    address = address,
                                    phone = phone,
                                    upiVpa = cleanVpa
                                )
                            }
                            pushStoreCloud(newUpi = cleanVpa)
                            recordLog("Updated PDF/UPI QR settings: $cleanVpa")
                        },
                        onSavePaymentModes = { updatedModes ->
                            viewModel.saveCustomPaymentModes(updatedModes)
                            val customCount = com.example.data.model.PaymentModeRegistry.customModesOnly(updatedModes).size
                            recordLog("Updated Payment Modes ($customCount custom)", category = "SETTINGS")
                        },
                        onDeliveryChargeSettingsChanged = { enabled, chargePaise, freeAbovePaise ->
                            viewModel.pushDeliveryChargeSettingsToCloud(
                                deliveryChargeEnabled = enabled,
                                deliveryChargePaise = chargePaise,
                                freeDeliveryAbovePaise = freeAbovePaise
                            )
                            recordLog(
                                "Updated delivery charge settings: enabled=$enabled, charge=${chargePaise / 100.0}, freeAbove=${freeAbovePaise / 100.0}",
                                category = "SETTINGS"
                            )
                        },
                        khataItemsBackfillProgress = khataItemsBackfillProgress,
                        onRunKhataItemsBackfill = {
                            settingsScope.launch {
                                val res = viewModel.runKhataItemsBackfillBatch(maxWritesPerRun = 200)
                                res.onSuccess { p ->
                                    val msg = if (p.lastBatchEntries == 0) {
                                        if (isBn) "সব বাকি বিলে পণ্যের বিবরণ আগে থেকেই সিঙ্ক আছে।"
                                        else "All itemized credit bills are already synced."
                                    } else {
                                        if (isBn) {
                                            "${p.lastBatchEntries}টি বিল সিঙ্ক হয়েছে (${p.lastBatchWrites} রাইট) • বাকি: ${p.remainingCount}"
                                        } else {
                                            "Synced ${p.lastBatchEntries} bills (${p.lastBatchWrites} writes) • Remaining: ${p.remainingCount}"
                                        }
                                    }
                                    recordLog("Web Khata item backfill: ${p.completedCount}/${p.eligibleTotal} (${p.lastBatchWrites} writes)", category = "OPERATIONS")
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: if (isBn) "ব্যাকফিল ব্যর্থ হয়েছে" else "Backfill failed",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        loyaltyConfig = loyaltyConfig,
                        onSaveLoyaltyConfig = { updatedConfig ->
                            viewModel.updateLoyaltyConfig(updatedConfig)
                            recordLog("Updated loyalty rules: enabled=${updatedConfig.enabled}, Rs/${updatedConfig.rupeesPerPoint}", category = "SETTINGS")
                        },
                        voiceLocaleOption = voiceLocaleOption,
                        onVoiceLocaleChange = { option ->
                            viewModel.setVoiceLocaleOption(option)
                            recordLog("Updated voice search locale: ${option.key}", category = "SETTINGS")
                        },
                        voiceAutoAddSingleMatch = voiceAutoAddSingleMatch,
                        onVoiceAutoAddChange = { enabled ->
                            viewModel.setVoiceAutoAddSingleMatch(enabled)
                        },
                        voiceContinuousMode = voiceContinuousMode,
                        onVoiceContinuousModeChange = { enabled ->
                            viewModel.setVoiceContinuousMode(enabled)
                        },
                        voiceSoundFeedbackEnabled = voiceSoundFeedbackEnabled,
                        onVoiceSoundFeedbackChange = { enabled ->
                            viewModel.setVoiceSoundFeedbackEnabled(enabled)
                        },
                        voiceSpokenConfirmEnabled = voiceSpokenConfirmEnabled,
                        onVoiceSpokenConfirmChange = { enabled ->
                            viewModel.setVoiceSpokenConfirmEnabled(enabled)
                        },
                        voiceAiBoostEnabled = voiceAiBoostEnabled,
                        onVoiceAiBoostChange = { enabled ->
                            viewModel.setVoiceAiBoostEnabled(enabled)
                        },
                        rewardCoupons = rewardCoupons,
                        onSaveCoupon = { coupon ->
                            viewModel.saveRewardCoupon(coupon) { res ->
                                res.onSuccess {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "কুপন '${coupon.code}' সংরক্ষিত" else "Coupon '${coupon.code}' saved",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Failed to save coupon", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onDeleteCoupon = { couponId ->
                            viewModel.deleteRewardCoupon(couponId)
                        }
                    )
                }

                SettingsSubTab.CLOUD_BACKUP -> {
                    val isDirectionalSyncBusy by viewModel.isDirectionalCloudSyncRunning.collectAsState()
                    val defaultDbMigrationProgress by viewModel.defaultDbMigrationProgress.collectAsState()
                    val isExportingFullLocalDb by viewModel.isExportingFullLocalDb.collectAsState()
                    CloudBackupTab(
                        isBn = isBn,
                        storeName = storeName,
                        currentUser = currentUser,
                        authManager = authManager,
                        activityLogs = activityLogs,
                        syncStatus = syncStatus,
                        pendingCount = pendingCount,
                        lastSyncTimestamp = lastSyncTime,
                        lastError = lastError,
                        products = products,
                        customers = customers,
                        suppliers = suppliers,
                        sales = sales,
                        expenses = expenses,
                        employees = employees,
                        onSyncNow = { viewModel.triggerManualSync() },
                        onRetryAfterQuotaError = { viewModel.retrySyncAfterQuotaPause() },
                        onOpenSyncDetails = { showOfflineSyncDetailsDialog = true },
                        onClearSyncError = { viewModel.clearSyncError() },
                        onBackfillPublicKhata = { viewModel.backfillPublicKhataHistory() },
                        onUploadCloudSnapshot = { backupId, accountEmail, folderName, json ->
                            viewModel.uploadCloudBackupSnapshot(
                                backupId = backupId,
                                storeName = storeName,
                                accountEmail = accountEmail,
                                folderName = folderName,
                                payloadJson = json
                            )
                        },
                        onFetchCloudSnapshots = { viewModel.fetchCloudBackupSnapshots() },
                        onRestoreBackup = { data ->
                            viewModel.restoreBackup(data)
                            recordLog("Restored backup (${data.products.size} products, ${data.productBatches.size} batches, ${data.customers.size} customers, ${data.sales.size} bills)")
                        },
                        onRecordActivity = { action -> recordLog(action) },
                        isOwnerProfile = isOwnerProfile,
                        onlineOrdersCount = onlineOrders.size,
                        isWipingStoreData = isWipingStoreData,
                        wipeProgressMessage = wipeProgressMessage,
                        onWipeAllStoreData = { onResult ->
                            viewModel.wipeAllBusinessData(isBn = isBn, onResult = onResult)
                        },
                        onWipeLocalDeviceOnly = { onResult ->
                            viewModel.wipeLocalDeviceDataOnly(isBn = isBn, onResult = onResult)
                        },
                        onClearCacheAndPullCloud = { onResult ->
                            viewModel.clearPhoneCacheAndPullFromCloud(onResult = onResult)
                        },
                        onForceUploadToCloud = { onResult ->
                            viewModel.forceUploadLocalDataToCloud(onResult = onResult)
                        },
                        onPullFromCloud = { onResult ->
                            viewModel.pullAllDataFromCloud(onResult = onResult)
                        },
                        isDirectionalSyncBusy = isDirectionalSyncBusy,
                        onBuildFullBackupJson = { viewModel.buildFullBackupJson(storeName) },
                        migrationState = migrationState,
                        legacyConfig = legacyConfig,
                        legacySignedInAccount = legacySignedInAccount,
                        legacyServiceAccount = legacyServiceAccount,
                        onUpdateLegacyConfig = { cfg -> viewModel.updateLegacyConfig(cfg) },
                        onLoadGoogleServicesJson = { raw, onRes ->
                            viewModel.loadLegacyGoogleServicesJson(raw, onRes)
                        },
                        onLoadServiceAccountJson = { raw, onRes ->
                            viewModel.loadLegacyServiceAccountJson(raw, onRes)
                        },
                        onClearServiceAccount = { viewModel.clearLegacyServiceAccount() },
                        onSignInToLegacyFirebase = { onRes ->
                            viewModel.signInToLegacyFirebase(context, onRes)
                        },
                        onFetchLegacyFirebasePreview = { scopeSel ->
                            viewModel.fetchLegacyFirebasePreview(context, scopeSel)
                        },
                        onLoadBackupJsonForTransfer = { rawJson ->
                            viewModel.loadBackupJsonForTransfer(rawJson)
                        },
                        onExecuteTransfer = { scopeSel, policy ->
                            viewModel.executeStoreDataTransfer(scopeSel, policy)
                        },
                        onFinishTransferLocally = {
                            viewModel.finishTransferLocallyAndSyncLater()
                        },
                        onClearTransferPreview = { viewModel.clearMigrationPreviewToIdle() },
                        onResetTransferWizard = { viewModel.resetMigrationWizard(context) },
                        isRepairingProducts = isRepairingProducts,
                        recoverableProductsCount = recoverableProductsCount,
                        dismissedRecoveryCount = recoveryInspection.dismissedCount,
                        onOpenRecoveryReview = { openDismissed ->
                            recoveryInitialShowDismissed = openDismissed
                            showRecoveryReviewDialog = true
                        },
                        onRepairBlankOrZeroProducts = { onRes ->
                            viewModel.repairBlankAndZeroStockProducts(onRes)
                        },
                        defaultDbMigrationProgress = defaultDbMigrationProgress,
                        onResumeDefaultDbMigration = { onRes ->
                            viewModel.startOrResumeDefaultDbMigrationUpload(onResult = onRes)
                        },
                        onTestDefaultDbWriteRead = { onRes ->
                            viewModel.testDefaultDbWriteAndRead(onResult = onRes)
                        },
                        onExportFullLocalDatabaseToUri = { uri, onRes ->
                            viewModel.exportFullLocalDatabaseToUri(uri = uri, storeName = storeName, onResult = onRes)
                        },
                        isExportingFullLocalDb = isExportingFullLocalDb,
                        missingBillsReport = missingBillsReport,
                        isCheckingMissingBills = isCheckingMissingBills,
                        onCheckMissingBills = { onRes ->
                            viewModel.checkMissingBillsAgainstCloud(onResult = onRes)
                        },
                        onUploadMissingBills = { ids, onRes ->
                            viewModel.uploadVerifiedMissingBills(saleIds = ids, onResult = onRes)
                        },
                        onCheckTabletMigrationStatus = { onRes ->
                            viewModel.checkTabletMigrationStatus(onResult = onRes)
                        },
                        onUnlockPhoneAfterTabletMigration = { onRes ->
                            viewModel.unlockPhoneAfterTabletMigration(onResult = onRes)
                        }
                    )
                }

                SettingsSubTab.APP_SYSTEM -> {
                    AppSystemTab(
                        isBn = isBn,
                        storeName = storeName,
                        sales = sales,
                        saleItems = allSaleItems,
                        products = products,
                        lowStockProducts = lowStockProducts,
                        currentUser = currentUser,
                        authManager = authManager,
                        onNavigateToTab = onNavigateToTab,
                        saleReturns = saleReturns,
                        allReturnItems = allReturnItems
                    )
                }
            }
        }
    }

    // Dialogs
    if (showRecoveryReviewDialog) {
        com.example.ui.components.ProductRecoveryReviewDialog(
            inspection = recoveryInspection,
            isBn = isBn,
            isBusy = isRepairingProducts,
            initialShowDismissed = recoveryInitialShowDismissed,
            onApplyCandidateFix = { candidate, restoreStock ->
                viewModel.applyProductRecoveryCandidate(
                    candidate = candidate,
                    restoreStockFromBatches = restoreStock
                ) { res ->
                    res.onSuccess { updated ->
                        val msg = if (restoreStock && candidate.hasZeroStockWithBatch) {
                            if (isBn) "${candidate.displayName}-এর স্টক ফেরত এসেছে" else "Restored stock for ${candidate.displayName}"
                        } else {
                            if (isBn) "${updated.nameEn.ifBlank { candidate.displayName }} মেরামত হয়েছে" else "Fixed ${candidate.displayName}"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Fix failed", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onKeepZeroAndClearBatches = { candidate ->
                viewModel.keepZeroStockAndClearBatches(candidate) { res ->
                    res.onSuccess { cleared ->
                        val msg = if (isBn) {
                            "${candidate.displayName}-এর স্টক ০ রাখা হয়েছে ($cleared টি পুরনো ব্যাচ পরিষ্কার)"
                        } else {
                            "Kept 0 stock & cleared $cleared old batch(es) for ${candidate.displayName}"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to clear batches", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onEditProduct = null,
            onDismissCandidate = { candidate ->
                viewModel.dismissProductRecovery(candidate)
                Toast.makeText(
                    context,
                    if (isBn) "${candidate.displayName} উপেক্ষা করা হয়েছে" else "Dismissed ${candidate.displayName}",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onUndismissCandidate = { candidate ->
                viewModel.undismissProductRecovery(candidate.productId)
            },
            onFixSafeAll = { safeCandidates ->
                viewModel.repairSafeProductMetadata(safeCandidates) { res ->
                    res.onSuccess { report ->
                        Toast.makeText(context, report.toSummaryText(isBn), Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Repair failed", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismissAll = { candidates ->
                viewModel.dismissAllProductRecoveries(candidates)
                Toast.makeText(
                    context,
                    if (isBn) "${candidates.size} টি আইটেম উপেক্ষা করা হয়েছে" else "Dismissed ${candidates.size} item(s)",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismissRequest = { showRecoveryReviewDialog = false }
        )
    }

    if (showEditStoreDialog) {
        EditStoreInformationDialog(
            isBn = isBn,
            initialName = storeName,
            initialProprietor = proprietor,
            initialPhone = phone,
            initialAddress = address,
            initialUpi = upiId,
            initialFooter = receiptFooter,
            initialSlug = storeSlug,
            onDismiss = { showEditStoreDialog = false },
            onSave = { newName, newProp, newPhone, newAddr, newUpi, newFooter, newSlug ->
                val cleanVpa = com.example.util.UpiQrUrlBuilder.sanitizeValidUpiVpa(newUpi)
                StorePreferences.saveStoreInfo(
                    context = context,
                    name = newName,
                    proprietor = newProp,
                    phone = newPhone,
                    address = newAddr,
                    upiId = cleanVpa,
                    receiptFooter = newFooter,
                    paperSize = paperSize
                )
                StorePreferences.setOnlineStoreSlug(context, newSlug)
                storeName = newName.trim()
                proprietor = newProp.trim()
                phone = newPhone.trim()
                address = newAddr.trim()
                upiId = cleanVpa
                receiptFooter = newFooter.trim()
                storeSlug = StorePreferences.getOnlineStoreSlug(context)
                settingsScope.launch {
                    com.example.data.store.StoreInfoManager.saveLocalStoreProfile(
                        context = context,
                        storeName = storeName,
                        address = address,
                        phone = phone,
                        upiVpa = upiId
                    )
                }
                pushStoreCloud(
                    newName = storeName,
                    newProp = proprietor,
                    newPhone = phone,
                    newAddr = address,
                    newUpi = upiId
                )
                recordLog("Updated store profile: $storeName")
                showEditStoreDialog = false
                Toast.makeText(
                    context,
                    if (isBn) "দোকানের তথ্য সংরক্ষিত হয়েছে" else "Store information saved",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showStoreQrDialog) {
        StoreQrCodeDialog(
            isBn = isBn,
            storeName = storeName,
            storeUrl = StorePreferences.getOnlineStoreUrl(context),
            onlineOrderingEnabled = onlineOrderingEnabled,
            homeDeliveryEnabled = homeDeliveryEnabled,
            onDismiss = { showStoreQrDialog = false }
        )
    }

    if (showRequestsDialog) {
        StaffApprovalRequestsDialog(
            isBn = isBn,
            authManager = authManager,
            pendingRequests = pendingRequests,
            onApproved = { email, role ->
                recordLog("Approved $email as ${role.name}", "ACCESS")
            },
            onRejected = { email ->
                recordLog("Rejected access request from $email", "ACCESS")
            },
            onDismiss = { showRequestsDialog = false }
        )
    }

    if (showStaffListDialog) {
        StaffListManagementDialog(
            isBn = isBn,
            employees = employees,
            activeStaffId = activeStaffId,
            onAddEmployee = { emp ->
                viewModel.saveEmployee(emp)
                recordLog("Saved staff member ${emp.name} (${emp.role})", "STAFF")
            },
            onDeleteEmployee = { emp -> employeeToDelete = emp },
            onDismiss = { showStaffListDialog = false }
        )
    }

    if (employeeToDelete != null) {
        val emp = employeeToDelete!!
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { employeeToDelete = null },
            title = { Text(if (isBn) "কর্মী অপসারণ করবেন?" else "Remove Staff Member?") },
            text = {
                Text(
                    if (isBn) "আপনি কি '${emp.name}'-কে কর্মী তালিকা থেকে মুছে ফেলতে চান?"
                    else "Remove '${emp.name}' from staff access list?"
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        viewModel.deleteEmployee(emp.id)
                        recordLog("Removed staff member ${emp.name}", "STAFF")
                        employeeToDelete = null
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626)
                    )
                ) {
                    Text(if (isBn) "মুছে ফেলুন" else "Remove")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { employeeToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    if (showAttendanceDialog) {
        StaffAttendanceDialog(
            isBn = isBn,
            employees = employees,
            attendanceList = attendance,
            onMarkAttendance = { entry ->
                viewModel.recordAttendance(entry)
                recordLog("Marked ${entry.employeeName}: ${entry.status} (${entry.date})", "STAFF")
            },
            onDismiss = { showAttendanceDialog = false }
        )
    }

    if (showPayrollDialog) {
        StaffPayrollDialog(
            isBn = isBn,
            employees = employees,
            attendanceList = attendance,
            salaryDues = salaryDues,
            salaryPayments = salaryPayments,
            advances = advances,
            onDisburseSalary = { employee, monthYear, grossEarned, alreadyPaid, payoutAmount, deductAdvances, pendingAdvances, paymentMode, note ->
                viewModel.disburseStaffSalary(
                    employee = employee,
                    monthYear = monthYear,
                    grossEarnedForMonth = grossEarned,
                    alreadyPaidBefore = alreadyPaid,
                    payoutAmount = payoutAmount,
                    deductPendingAdvances = deductAdvances,
                    pendingAdvancesAmount = pendingAdvances,
                    paymentMode = paymentMode,
                    note = note
                )
            },
            onIssueAdvance = { employee, amount, note ->
                viewModel.issueStaffAdvance(employee = employee, amount = amount, note = note)
            },
            onDismiss = { showPayrollDialog = false }
        )
    }

    if (showLogsDialog) {
        StaffActivityLogsDialog(
            isBn = isBn,
            activityLogs = activityLogs,
            syncLogs = syncLogs,
            canClearLogs = isOwnerProfile || ownerTempUnlocked,
            onClearLogs = { viewModel.clearStaffActivityLogs() },
            onDismiss = { showLogsDialog = false }
        )
    }

    if (showOwnerPinDialog) {
        OwnerPinDialog(
            isBn = isBn,
            currentlyEnabled = ownerPinEnabled,
            currentPin = ownerPin,
            onSavePin = { enabled, newPin ->
                viewModel.updateOwnerPinSettings(enabled = enabled, newPin = newPin)
                Toast.makeText(
                    context,
                    if (enabled) {
                        if (isBn) "মালিক পিন সংরক্ষিত হয়েছে" else "Owner PIN updated"
                    } else {
                        if (isBn) "পিন সুরক্ষা বন্ধ হয়েছে" else "Owner PIN protection disabled"
                    },
                    Toast.LENGTH_SHORT
                ).show()
            },
            onFailedAttempt = { msg -> recordLog(msg, "ACCESS") },
            onDismiss = { showOwnerPinDialog = false }
        )
    }

    if (showSwitchProfileDialog) {
        SwitchStaffProfileDialog(
            isBn = isBn,
            activeStaffId = activeStaffId,
            employees = employees,
            ownerPinEnabled = ownerPinEnabled,
            ownerPin = ownerPin,
            onSwitchProfile = { id, name, roleLabel ->
                viewModel.switchActiveStaffProfile(id, name, roleLabel)
                Toast.makeText(
                    context,
                    if (isBn) "সক্রিয় প্রোফাইল: $name" else "Active profile: $name",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onFailedAttempt = { msg -> recordLog(msg, "ACCESS") },
            onDismiss = { showSwitchProfileDialog = false }
        )
    }

    if (showInterestDialog) {
        KhataInterestSettingsDialog(
            onDismiss = { showInterestDialog = false },
            onSaved = {
                interestSettingsVersion++
                recordLog("Updated global Khata interest settings")
                showInterestDialog = false
            }
        )
    }

    if (showOfflineSyncDetailsDialog) {
        val cloudDiagnosticsState by viewModel.cloudDiagnosticsState.collectAsState()
        val isDirectionalSyncBusy by viewModel.isDirectionalCloudSyncRunning.collectAsState()
        val defaultDbMigrationProgress by viewModel.defaultDbMigrationProgress.collectAsState()
        val isExportingFullLocalDb by viewModel.isExportingFullLocalDb.collectAsState()
        OfflineLocalModeDialog(
            syncStatus = syncStatus,
            currentUser = currentUser,
            lastSyncTimestamp = lastSyncTime ?: 0L,
            onSyncNow = { viewModel.triggerManualSync() },
            onDismissRequest = { showOfflineSyncDetailsDialog = false },
            lastError = lastError,
            diagnosticsState = cloudDiagnosticsState,
            onVerifyCloud = { viewModel.verifyCloudServerCounts(force = true, bypassQuotaPause = true) },
            onResumeFromQuotaPause = { viewModel.resumeFromQuotaPauseAndSync() },
            onForceUploadToCloud = {
                viewModel.forceUploadLocalDataToCloud { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onPullFromCloud = {
                viewModel.pullAllDataFromCloud { res ->
                    val msg = res.fold(
                        onSuccess = { s ->
                            if (isBn) {
                                "ক্লাউড থেকে আনা হয়েছে: ${s.products} পণ্য, ${s.batches} ব্যাচ, ${s.customers} গ্রাহক, ${s.suppliers} মহাজন, ${s.sales} বিল, ${s.ledgers} খাতা এন্ট্রি"
                            } else {
                                "Pulled from cloud: ${s.products} products, ${s.batches} batches, ${s.customers} customers, ${s.suppliers} suppliers, ${s.sales} bills, ${s.ledgers} ledgers"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "ডাউনলোড ব্যর্থ হয়েছে" else "Pull from cloud failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isDirectionalSyncBusy = isDirectionalSyncBusy,
            defaultDbMigrationProgress = defaultDbMigrationProgress,
            onResumeDefaultDbMigration = {
                viewModel.startOrResumeDefaultDbMigrationUpload { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onTestDefaultDbWriteRead = {
                viewModel.testDefaultDbWriteAndRead { res ->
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
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onExportFullLocalDatabaseToUri = { uri ->
                viewModel.exportFullLocalDatabaseToUri(uri = uri, storeName = storeName) { res ->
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
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onCheckTabletStatus = {
                viewModel.checkTabletMigrationStatus { res ->
                    val msg = res.fold(
                        onSuccess = { unlocked ->
                            if (unlocked) {
                                if (isBn) "ট্যাবলেট মাইগ্রেশন নিশ্চিত হয়েছে! ফোন আনলক হয়েছে।" else "Tablet migration confirmed! Phone unlocked safely."
                            } else {
                                if (isBn) "ট্যাবলেট ফ্ল্যাগ এখনো পাওয়া যায়নি। ট্যাবলেটে Sync Now চাপুন অথবা ফোন আনলক করুন।" else "Tablet completion flag not found yet. Tap Sync Now on tablet or Unlock Phone."
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "স্ট্যাটাস যাচাই ব্যর্থ হয়েছে" else "Status check failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onUnlockPhoneAfterTabletMigration = {
                viewModel.unlockPhoneAfterTabletMigration { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "ফোন আনলক ব্যর্থ হয়েছে" else "Unlock failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isExportingLocalDb = isExportingFullLocalDb,
            storeName = storeName
        )
    }
}
