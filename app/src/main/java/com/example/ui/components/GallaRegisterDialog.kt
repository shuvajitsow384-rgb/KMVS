package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthManager
import com.example.data.auth.UserRole
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.data.store.StoreInfoManager
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isExpandedTabletWidth
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillDiscountCalculator
import com.example.util.GallaCashEntryMode
import com.example.util.GallaCategory
import com.example.util.GallaDenominationCount
import com.example.util.GallaHistoryDateFilter
import com.example.util.GallaRegisterCalculator
import com.example.util.ReceiptStoreProfile
import com.example.util.StaffAccessEngine
import com.example.util.ThermalPrintingService
import kotlinx.coroutines.launch
import java.util.UUID

@SuppressLint("MissingPermission")
@Composable
fun GallaRegisterDialog(
    viewModel: StoreViewModel,
    staffId: String = "",
    staffName: String = "",
    isOwnerOrAdminOverride: Boolean? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()
    val isExpanded = isExpandedTabletWidth()

    val authCurrentUser by AuthManager.getInstance(context).currentUser.collectAsState()
    val activeStaffId by viewModel.activeStaffId.collectAsState()
    val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
    val isOwnerActive = activeStaffId == StaffAccessEngine.OWNER_PROFILE_ID
    val isAdminAuth = authCurrentUser == null ||
        authCurrentUser?.role == UserRole.ADMIN ||
        authCurrentUser?.isPermanentAdmin == true
    val isOwnerOrAdmin = isOwnerOrAdminOverride ?: ((isOwnerActive && isAdminAuth) || ownerTempUnlocked)

    // Subscribe to reactive dependencies so live ledger refreshes automatically
    val sales by viewModel.sales.collectAsState()
    val saleReturns by viewModel.saleReturns.collectAsState()
    val ledgerEntries by viewModel.ledgerEntries.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val salaryPayments by viewModel.salaryPayments.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
    val lastRetainedFloat by viewModel.lastGallaRetainedFloat.collectAsState()
    val storeInfoState by StoreInfoManager.state.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Today's Closing (3-step), 1 = Movements, 2 = History
    var currentStep by remember { mutableIntStateOf(0) } // 0 = Review, 1 = Count Cash, 2 = Handover & Close
    var showQuickGuide by remember { mutableStateOf(false) }
    var inspectedCategory by remember { mutableStateOf<GallaCategory?>(null) }

    var openingFloatOverrideText by remember { mutableStateOf("") }
    var cashEntryMode by remember { mutableStateOf(GallaCashEntryMode.DIRECT_TOTAL) }
    var directTotalText by remember { mutableStateOf("") }
    val denomCounts = remember { mutableStateMapOf<Int, Int>() }
    var coinsText by remember { mutableStateOf("") }
    var retainedFloatText by remember(lastRetainedFloat) {
        mutableStateOf(
            if (lastRetainedFloat > 0.005) formatGallaAmount(lastRetainedFloat) else ""
        )
    }
    var closingNotes by remember { mutableStateOf("") }
    var isSavingClosing by remember { mutableStateOf(false) }
    var lastSavedClosing by remember { mutableStateOf<CashRegisterClosing?>(null) }

    // Movement form & edit/delete state
    var movementType by remember { mutableStateOf(GallaRegisterCalculator.MOVEMENT_CASH_DROP) }
    var movementAmountText by remember { mutableStateOf("") }
    var movementNote by remember { mutableStateOf("") }
    var isSavingMovement by remember { mutableStateOf(false) }
    var movementToEdit by remember { mutableStateOf<CashDrawerMovement?>(null) }
    var movementToDelete by remember { mutableStateOf<CashDrawerMovement?>(null) }

    // History filter, detail, edit & delete state
    var historySearchQuery by remember { mutableStateOf("") }
    var historyFilter by remember { mutableStateOf(GallaHistoryDateFilter.ALL) }
    var detailClosing by remember { mutableStateOf<CashRegisterClosing?>(null) }
    var closingToEdit by remember { mutableStateOf<CashRegisterClosing?>(null) }
    var closingToDelete by remember { mutableStateOf<CashRegisterClosing?>(null) }
    var isUpdatingHistoryClosing by remember { mutableStateOf(false) }

    // Z-Report print state
    var isPrintingZReport by remember { mutableStateOf(false) }
    var pendingPrintClosing by remember { mutableStateOf<CashRegisterClosing?>(null) }

    val customOpeningFloat = openingFloatOverrideText.trim().toDoubleOrNull()?.coerceAtLeast(0.0)
    val liveSummary = remember(
        sales,
        saleReturns,
        ledgerEntries,
        expenses,
        purchases,
        salaryPayments,
        cashDrawerMovements,
        cashRegisterClosings,
        lastRetainedFloat,
        customOpeningFloat,
        storeInfoState.paymentModes,
        storeInfoState.paymentModeBehaviorHistory
    ) {
        viewModel.buildLiveGallaSummary(customOpeningFloat = customOpeningFloat)
    }

    val denomCountSnapshot = GallaDenominationCount(
        counts = denomCounts.toMap(),
        coinsRupees = coinsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
        entryMode = cashEntryMode,
        directTotalRupees = directTotalText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    )
    val countedCash = denomCountSnapshot.totalCounted
    val variance = BillDiscountCalculator.round2(countedCash - liveSummary.expectedCash)
    val varianceStatus = GallaRegisterCalculator.classifyVariance(variance)

    val retainedInput = retainedFloatText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val (resolvedRetainedFloat, resolvedHandedOver) = GallaRegisterCalculator.resolveHandoverAndRetained(
        countedCash = countedCash,
        retainedFloatInput = retainedInput
    )

    fun shareZReport(closing: CashRegisterClosing) {
        val text = GallaRegisterCalculator.buildBilingualZReportText(
            closing = closing,
            isBn = isBn,
            storeName = storeInfoState.storeName
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(
                    intent,
                    if (isBn) "Z-রিপোর্ট শেয়ার করুন" else "Share Z-Report"
                )
            )
        }
    }

    fun executeThermalZPrint(closing: CashRegisterClosing) {
        if (isPrintingZReport) return
        val printers = ThermalPrintingService.getPairedPrinters(context)
        val defaultMac = StorePreferences.getDefaultPrinterAddress(context)
        val chosen: BluetoothDevice? = printers.firstOrNull {
            defaultMac.isNotBlank() && it.address.equals(defaultMac, ignoreCase = true)
        } ?: printers.firstOrNull { ThermalPrintingService.isLikelyPrinter(it) }
            ?: printers.firstOrNull()

        if (chosen == null) {
            Toast.makeText(
                context,
                if (isBn) "কোনো জোড়া লাগানো ব্লুটুথ প্রিন্টার পাওয়া যায়নি" else "No paired Bluetooth thermal printer found",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        isPrintingZReport = true
        val profile = ReceiptStoreProfile(
            storeName = storeInfoState.storeName.ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
            storeNameBn = BengaliReceiptTranslator.STORE_NAME_BN,
            address = storeInfoState.address,
            phone = storeInfoState.phone,
            upiVpa = storeInfoState.upiVpa
        )
        val tuning = ThermalPrintingService.PrintTuningConfig(
            paperWidth = StorePreferences.getPaperWidth(context),
            darkness = StorePreferences.getPrintDarkness(context),
            isBengali = StorePreferences.isReceiptBengali(context),
            feedMm = StoreInfoManager.getFooterFeedMm(context),
            feedCommandMode = StorePreferences.getPaperFeedCommandMode(context),
            speedMode = StorePreferences.getPrintSpeedMode(context),
            includeDynamicUpiQr = false
        )
        scope.launch {
            val res = ThermalPrintingService.printZReportOverBluetooth(
                device = chosen,
                closing = closing,
                storeProfile = profile,
                tuning = tuning
            )
            isPrintingZReport = false
            res.onSuccess {
                Toast.makeText(
                    context,
                    if (isBn) "Z-রিপোর্ট প্রিন্ট হয়েছে" else "Z-Report printed",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.message ?: if (isBn) "প্রিন্ট ব্যর্থ হয়েছে" else "Print failed",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val btPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
    } else {
        arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
    }
    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it }
        val target = pendingPrintClosing
        pendingPrintClosing = null
        if (granted && target != null) {
            executeThermalZPrint(target)
        } else if (!granted) {
            Toast.makeText(
                context,
                if (isBn) "প্রিন্টের জন্য ব্লুটুথ অনুমতি প্রয়োজন" else "Bluetooth permission required to print",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun requestPrintZReport(closing: CashRegisterClosing) {
        if (ThermalPrintingService.hasBluetoothPermission(context)) {
            executeThermalZPrint(closing)
        } else {
            pendingPrintClosing = closing
            btPermissionLauncher.launch(btPermissions)
        }
    }

    fun buildClosingFromCurrentInputs(): CashRegisterClosing {
        val now = System.currentTimeMillis()
        return CashRegisterClosing(
            id = UUID.randomUUID().toString(),
            shiftDate = liveSummary.shiftDate,
            openedAt = liveSummary.shiftWindowStartMs,
            closedAt = now,
            openingFloat = liveSummary.openingFloat,
            expectedCash = liveSummary.expectedCash,
            countedCash = countedCash,
            variance = variance,
            cashSalesTotal = liveSummary.cashSalesTotal,
            upiSalesTotal = liveSummary.upiSalesTotal,
            creditSalesTotal = liveSummary.creditSalesTotal,
            khataCashCollected = liveSummary.khataCashCollected,
            cashRefundsTotal = liveSummary.cashRefundsTotal,
            cashExpensesTotal = liveSummary.cashExpensesTotal,
            cashPurchasesTotal = liveSummary.cashPurchasesTotal,
            cashPayrollTotal = liveSummary.cashPayrollTotal,
            cashAddedTotal = liveSummary.cashAddedTotal,
            cashDroppedTotal = liveSummary.cashDroppedTotal,
            retainedFloatForNextDay = resolvedRetainedFloat,
            handedOverAmount = resolvedHandedOver,
            denominationsJson = denomCountSnapshot.toJson(),
            closedByStaffId = staffId,
            closedByStaffName = staffName,
            deviceId = StorePreferences.getOrCreateDeviceId(context),
            deviceName = StorePreferences.getDeviceDisplayName(),
            notes = closingNotes.trim(),
            updatedAt = now,
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true
        )
    }

    if (showQuickGuide) {
        GallaQuickGuideDialog(
            isBn = isBn,
            onDismiss = { showQuickGuide = false }
        )
    }

    if (inspectedCategory != null) {
        val cat = inspectedCategory!!
        val catTotal = when (cat) {
            GallaCategory.CASH_SALES -> liveSummary.cashSalesTotal
            GallaCategory.KHATA_CASH -> liveSummary.khataCashCollected
            GallaCategory.FLOAT_IN -> liveSummary.cashAddedTotal
            GallaCategory.CASH_REFUNDS -> liveSummary.cashRefundsTotal
            GallaCategory.CASH_EXPENSES -> liveSummary.cashExpensesTotal
            GallaCategory.CASH_PURCHASES -> liveSummary.cashPurchasesTotal
            GallaCategory.CASH_PAYROLL -> liveSummary.cashPayrollTotal
            GallaCategory.CASH_DROPS -> liveSummary.cashDroppedTotal
            GallaCategory.UPI_SALES -> liveSummary.upiSalesTotal
            GallaCategory.CREDIT_SALES -> liveSummary.creditSalesTotal
        }
        GallaCategoryDrilldownDialog(
            category = cat,
            items = liveSummary.itemsFor(cat),
            totalAmount = catTotal,
            isBn = isBn,
            onLogMovementClick = {
                selectedTab = 1
                if (cat == GallaCategory.FLOAT_IN) {
                    movementType = GallaRegisterCalculator.MOVEMENT_FLOAT_IN
                } else {
                    movementType = GallaRegisterCalculator.MOVEMENT_CASH_DROP
                }
            },
            onDismiss = { inspectedCategory = null }
        )
    }

    if (movementToEdit != null) {
        val targetMove = movementToEdit!!
        GallaEditMovementDialog(
            movement = targetMove,
            isSaving = isSavingMovement,
            isBn = isBn,
            onSave = { updatedMovement ->
                if (!isSavingMovement) {
                    isSavingMovement = true
                    viewModel.updateCashDrawerMovement(updatedMovement) { res ->
                        isSavingMovement = false
                        res.onSuccess {
                            movementToEdit = null
                            Toast.makeText(
                                context,
                                if (isBn) "ড্রয়ার লেনদেন আপডেট হয়েছে" else "Drawer movement updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "আপডেট ব্যর্থ হয়েছে" else "Update failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { movementToEdit = null }
        )
    }

    if (movementToDelete != null) {
        val target = movementToDelete!!
        AlertDialog(
            onDismissRequest = { movementToDelete = null },
            title = {
                Text(
                    text = if (isBn) "লেনদেন মুছুন?" else "Delete Drawer Entry?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "₹${formatGallaAmount(target.amount)} (${target.note.ifBlank { target.type }}) মুছে ফেলতে চান?"
                    } else {
                        "Remove ₹${formatGallaAmount(target.amount)} (${target.note.ifBlank { target.type }}) from today's Galla log?"
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { movementToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCashDrawerMovement(target.id) { res ->
                            movementToDelete = null
                            res.onFailure {
                                Toast.makeText(
                                    context,
                                    it.message ?: if (isBn) "মুছতে ব্যর্থ হয়েছে" else "Delete failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(if (isBn) "মুছুন" else "Delete")
                }
            }
        )
    }

    if (detailClosing != null) {
        val activeDetail = detailClosing!!
        GallaClosingDetailDialog(
            closing = activeDetail,
            isOwnerOrAdmin = isOwnerOrAdmin,
            isPrintingZReport = isPrintingZReport,
            isBn = isBn,
            onPrint = { requestPrintZReport(activeDetail) },
            onShare = { shareZReport(activeDetail) },
            onEdit = {
                if (isOwnerOrAdmin) {
                    closingToEdit = activeDetail
                }
            },
            onDelete = {
                if (isOwnerOrAdmin) {
                    closingToDelete = activeDetail
                }
            },
            onDismiss = { detailClosing = null }
        )
    }

    if (isOwnerOrAdmin && closingToEdit != null) {
        val targetClosing = closingToEdit!!
        GallaEditClosingDialog(
            closing = targetClosing,
            isSaving = isUpdatingHistoryClosing,
            isBn = isBn,
            onSave = { updatedClosing ->
                if (!isUpdatingHistoryClosing) {
                    isUpdatingHistoryClosing = true
                    viewModel.saveCashRegisterClosing(updatedClosing) { res ->
                        isUpdatingHistoryClosing = false
                        res.onSuccess {
                            closingToEdit = null
                            if (detailClosing?.id == updatedClosing.id) {
                                detailClosing = updatedClosing
                            }
                            if (lastSavedClosing?.id == updatedClosing.id) {
                                lastSavedClosing = updatedClosing
                            }
                            Toast.makeText(
                                context,
                                if (isBn) "গাল্লা ক্লোজিং আপডেট হয়েছে" else "Galla closing updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "আপডেট ব্যর্থ হয়েছে" else "Update failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { closingToEdit = null }
        )
    }

    if (isOwnerOrAdmin && closingToDelete != null) {
        val targetClosing = closingToDelete!!
        AlertDialog(
            onDismissRequest = { closingToDelete = null },
            title = {
                Text(
                    text = if (isBn) "গাল্লা ক্লোজিং মুছুন?" else "Delete Galla Closing?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "${targetClosing.shiftDate} তারিখের ₹${formatGallaAmount(targetClosing.countedCash)} ক্লোজিং হিসাব মুছে ফেলতে চান? আগের ক্লোজিং অনুযায়ী ওপেনিং ফ্লোট আপডেট হবে।"
                    } else {
                        "Delete the ${targetClosing.shiftDate} closing record (Counted ₹${formatGallaAmount(targetClosing.countedCash)})? Carried-over float will update automatically."
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { closingToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCashRegisterClosing(targetClosing) { res ->
                            closingToDelete = null
                            res.onSuccess {
                                if (detailClosing?.id == targetClosing.id) {
                                    detailClosing = null
                                }
                                if (lastSavedClosing?.id == targetClosing.id) {
                                    lastSavedClosing = null
                                }
                                Toast.makeText(
                                    context,
                                    if (isBn) "গাল্লা ক্লোজিং মুছে ফেলা হয়েছে" else "Galla closing deleted",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: if (isBn) "মুছতে ব্যর্থ হয়েছে" else "Delete failed",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("galla_confirm_delete_closing_btn")
                ) {
                    Text(if (isBn) "মুছুন" else "Delete", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(if (isTablet) 0.90f else 0.94f)
                    .padding(vertical = 8.dp)
                    .testTag("galla_register_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.lightGoldTint,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.PointOfSale,
                                        contentDescription = null,
                                        tint = appColors.warningAccent,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBn) "দৈনিক গাল্লা ও ক্যাশ রেজিস্টার" else "Daily Galla & Cash Register",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = adaptiveBodySize(15.5.sp, 17.5.sp),
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isBn) {
                                        "${liveSummary.shiftDate} • প্রত্যাশিত নগদ: ₹${formatGallaAmount(liveSummary.expectedCash)}"
                                    } else {
                                        "${liveSummary.shiftDate} • Expected: ₹${formatGallaAmount(liveSummary.expectedCash)}"
                                    },
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showQuickGuide = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("galla_help_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.HelpOutline,
                                    contentDescription = if (isBn) "ব্যবহারবিধি" else "How Galla works",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = onDismissRequest,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("galla_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "বন্ধ করুন" else "Close"
                                )
                            }
                        }
                    }

                    // 3 Mode Tabs: Today's Closing | Movements | History
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = appColors.cardSurface
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = {
                                Text(
                                    text = if (isBn) "আজকের ক্লোজিং" else "Today's Closing",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("galla_tab_count")
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = {
                                Text(
                                    text = if (isBn) {
                                        "ড্রয়ার লেনদেন (${liveSummary.movementsInShift.size})"
                                    } else {
                                        "Movements (${liveSummary.movementsInShift.size})"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("galla_tab_movements")
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = {
                                val activeCount = cashRegisterClosings.count { !it.isDeleted }
                                Text(
                                    text = if (isBn) "পূর্বের হিসাব ($activeCount)" else "History ($activeCount)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("galla_tab_history")
                        )
                    }

                    when (selectedTab) {
                        0 -> {
                            GallaStepProgressBar(
                                currentStep = currentStep,
                                isBn = isBn,
                                onSelectStep = { currentStep = it }
                            )

                            val reviewPane: @Composable () -> Unit = {
                                GallaReviewStepPane(
                                    summary = liveSummary,
                                    openingFloatOverrideText = openingFloatOverrideText,
                                    isBn = isBn,
                                    onOpeningFloatTextChange = { raw ->
                                        openingFloatOverrideText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onInspectCategory = { category -> inspectedCategory = category },
                                    onOpenMovementsTab = { selectedTab = 1 },
                                    onNextStep = { currentStep = 1 }
                                )
                            }

                            val countPane: @Composable () -> Unit = {
                                GallaCountCashStepPane(
                                    entryMode = cashEntryMode,
                                    directTotalText = directTotalText,
                                    denomCounts = denomCounts,
                                    coinsText = coinsText,
                                    expectedCash = liveSummary.expectedCash,
                                    countedCash = countedCash,
                                    variance = variance,
                                    varianceStatus = varianceStatus,
                                    isBn = isBn,
                                    onEntryModeChange = { nextMode ->
                                        if (nextMode == GallaCashEntryMode.DIRECT_TOTAL &&
                                            cashEntryMode == GallaCashEntryMode.DENOMINATIONS
                                        ) {
                                            val currentNoteTotal = GallaDenominationCount(
                                                counts = denomCounts.toMap(),
                                                coinsRupees = coinsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                                                entryMode = GallaCashEntryMode.DENOMINATIONS
                                            ).totalCounted
                                            if (currentNoteTotal > 0.005 && directTotalText.isBlank()) {
                                                directTotalText = formatGallaAmount(currentNoteTotal)
                                            }
                                        }
                                        cashEntryMode = nextMode
                                    },
                                    onDirectTotalChange = { raw ->
                                        directTotalText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onCoinsChange = { raw ->
                                        coinsText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onBackToReview = { currentStep = 0 },
                                    onNextStep = { currentStep = 2 }
                                )
                            }

                            val handoverClosePane: @Composable () -> Unit = {
                                GallaHandoverCloseStepPane(
                                    expectedCash = liveSummary.expectedCash,
                                    countedCash = countedCash,
                                    variance = variance,
                                    varianceStatus = varianceStatus,
                                    retainedFloatText = retainedFloatText,
                                    resolvedRetainedFloat = resolvedRetainedFloat,
                                    resolvedHandedOver = resolvedHandedOver,
                                    closingNotes = closingNotes,
                                    isSavingClosing = isSavingClosing,
                                    isPrintingZReport = isPrintingZReport,
                                    lastSavedClosing = lastSavedClosing ?: liveSummary.latestClosingToday,
                                    isBn = isBn,
                                    onRetainedFloatChange = { raw ->
                                        retainedFloatText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onNotesChange = { closingNotes = it },
                                    onBackToCount = { currentStep = 1 },
                                    onCloseRegister = {
                                        if (!isSavingClosing) {
                                            isSavingClosing = true
                                            val record = buildClosingFromCurrentInputs()
                                            viewModel.saveCashRegisterClosing(record) { res ->
                                                isSavingClosing = false
                                                res.onSuccess {
                                                    lastSavedClosing = record
                                                    Toast.makeText(
                                                        context,
                                                        if (isBn) "আজকের গাল্লা সফলভাবে বন্ধ হয়েছে" else "Today's Galla register closed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }.onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        err.message ?: if (isBn) "সংরক্ষণ ব্যর্থ হয়েছে" else "Save failed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        }
                                    },
                                    onPrintReport = {
                                        val target = lastSavedClosing ?: buildClosingFromCurrentInputs()
                                        requestPrintZReport(target)
                                    },
                                    onShareReport = {
                                        val target = lastSavedClosing ?: buildClosingFromCurrentInputs()
                                        shareZReport(target)
                                    }
                                )
                            }

                            if (isExpanded && currentStep > 0) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(0.95f)
                                            .verticalScroll(rememberScrollState())
                                            .padding(bottom = 14.dp)
                                    ) {
                                        reviewPane()
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1.05f)
                                            .verticalScroll(rememberScrollState())
                                            .padding(bottom = 14.dp)
                                    ) {
                                        if (currentStep == 1) countPane() else handoverClosePane()
                                    }
                                }
                            } else {
                                AnimatedContent(
                                    targetState = currentStep,
                                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                                    label = "galla_step_transition",
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) { step ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                            .padding(bottom = 16.dp)
                                    ) {
                                        when (step) {
                                            0 -> reviewPane()
                                            1 -> countPane()
                                            else -> handoverClosePane()
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            GallaMovementsTabPane(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                movements = liveSummary.movementsInShift,
                                movementType = movementType,
                                movementAmountText = movementAmountText,
                                movementNote = movementNote,
                                isSaving = isSavingMovement,
                                isBn = isBn,
                                onTypeChange = { movementType = it },
                                onAmountChange = { raw ->
                                    movementAmountText = raw.filter { it.isDigit() || it == '.' }
                                },
                                onNoteChange = { movementNote = it },
                                onSaveMovement = {
                                    val amt = movementAmountText.trim().toDoubleOrNull() ?: 0.0
                                    if (amt <= 0.005) {
                                        Toast.makeText(
                                            context,
                                            if (isBn) "সঠিক টাকার পরিমাণ লিখুন" else "Enter a valid cash amount",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else if (!isSavingMovement) {
                                        isSavingMovement = true
                                        val now = System.currentTimeMillis()
                                        val entry = CashDrawerMovement(
                                            id = UUID.randomUUID().toString(),
                                            datetime = now,
                                            type = movementType,
                                            amount = BillDiscountCalculator.round2(amt),
                                            note = movementNote.trim(),
                                            staffId = staffId,
                                            staffName = staffName,
                                            deviceId = StorePreferences.getOrCreateDeviceId(context),
                                            deviceName = StorePreferences.getDeviceDisplayName(),
                                            updatedAt = now,
                                            isDeleted = false,
                                            deletedAt = 0L,
                                            needsSync = true
                                        )
                                        viewModel.addCashDrawerMovement(entry) { res ->
                                            isSavingMovement = false
                                            res.onSuccess {
                                                movementAmountText = ""
                                                movementNote = ""
                                                Toast.makeText(
                                                    context,
                                                    if (isBn) "ড্রয়ার লেনদেন সংরক্ষিত হয়েছে" else "Drawer movement saved",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: if (isBn) "সংরক্ষণ ব্যর্থ হয়েছে" else "Failed to save",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                },
                                onRequestEdit = { movementToEdit = it },
                                onRequestDelete = { movementToDelete = it }
                            )
                        }

                        else -> {
                            GallaClosingHistoryTabPane(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                closings = cashRegisterClosings,
                                searchQuery = historySearchQuery,
                                selectedFilter = historyFilter,
                                isOwnerOrAdmin = isOwnerOrAdmin,
                                isPrintingZReport = isPrintingZReport,
                                isBn = isBn,
                                onSearchQueryChange = { historySearchQuery = it },
                                onFilterChange = { historyFilter = it },
                                onOpenDetail = { detailClosing = it },
                                onEditClosing = {
                                    if (isOwnerOrAdmin) closingToEdit = it
                                },
                                onDeleteClosing = {
                                    if (isOwnerOrAdmin) closingToDelete = it
                                },
                                onPrintClosing = { requestPrintZReport(it) },
                                onShareClosing = { shareZReport(it) }
                            )
                        }
                    }
                }
            }
        }
    }
}
