package com.example.data.store

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.firestore.StoreSettingsProfile
import com.example.ui.screens.StorePreferences
import com.example.util.ReceiptStoreProfile
import com.example.util.ThermalPrintingService
import com.example.util.UpiQrUrlBuilder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

private val Context.storeInfoDataStore by preferencesDataStore(name = "amar_dukan_store_info")

data class StoreInfoState(
    val storeName: String = "",
    val storeNameBn: String = "",
    val address: String = "",
    val phone: String = "",
    val upiVpa: String = "",
    val footerFeedMm: Int = ThermalPrintingService.DEFAULT_FOOTER_FEED_MM,
    val feedCommandMode: ThermalPrintingService.PaperFeedCommandMode =
        ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
    val dynamicUpiQrEnabled: Boolean = true,
    val cloudSynced: Boolean = false,
    val dataStoreLoaded: Boolean = false,
    val productCategories: List<String> = emptyList(),
    val categoriesCustomized: Boolean = false,
    val paymentModes: List<com.example.data.model.PaymentModeOption> = com.example.data.model.PaymentModeRegistry.BUILT_IN_MODES,
    val paymentModeBehaviorHistory: Map<String, String> = emptyMap(),
    val shop2Name: String = "",
    val shop2Phone: String = "",
    val reviewedOldSupplierRefundIds: Set<String> = emptySet(),
    val pendingReviewedOldSupplierRefundIds: Set<String> = emptySet()
)

/**
 * Single source of truth for store profile, UPI VPA, and thermal feed preferences synced from
 * Firestore `store_settings/main_store_profile` and persisted locally in Jetpack Preferences DataStore.
 * Never hardcodes or accepts placeholder UPI VPAs.
 */
object StoreInfoManager {

    private val KEY_STORE_NAME = stringPreferencesKey("store_name")
    private val KEY_STORE_NAME_BN = stringPreferencesKey("store_name_bn")
    private val KEY_STORE_ADDRESS = stringPreferencesKey("store_address")
    private val KEY_STORE_PHONE = stringPreferencesKey("store_phone")
    private val KEY_UPI_VPA = stringPreferencesKey("upi_vpa")
    private val KEY_FOOTER_FEED_MM = intPreferencesKey("footer_feed_mm")
    private val KEY_FEED_COMMAND_MODE = stringPreferencesKey("feed_command_mode")
    private val KEY_FEED_MODE_V2_EXPLICIT = booleanPreferencesKey("feed_mode_v2_explicit")
    private val KEY_DYNAMIC_UPI_QR_ENABLED = booleanPreferencesKey("dynamic_upi_qr_enabled")
    private val KEY_CLOUD_SYNCED = booleanPreferencesKey("cloud_synced")
    private val KEY_PRODUCT_CATEGORIES_JSON = stringPreferencesKey("product_categories_json")
    private val KEY_CATEGORIES_CUSTOMIZED = booleanPreferencesKey("categories_customized")
    private val KEY_PAYMENT_MODES_JSON = stringPreferencesKey("payment_modes_json")
    private val KEY_PAYMENT_MODE_BEHAVIOR_HISTORY_JSON = stringPreferencesKey("payment_mode_behavior_history_json")
    private val KEY_SHOP2_NAME = stringPreferencesKey("shop2_name")
    private val KEY_SHOP2_PHONE = stringPreferencesKey("shop2_phone")
    private val KEY_REVIEWED_OLD_REFUND_IDS_JSON = stringPreferencesKey("reviewed_old_supplier_refund_ids_json")
    private val KEY_PENDING_REVIEWED_OLD_REFUND_IDS_JSON = stringPreferencesKey("pending_reviewed_old_supplier_refund_ids_json")

    private val _state = MutableStateFlow(StoreInfoState())
    val state: StateFlow<StoreInfoState> = _state.asStateFlow()

    val currentPaymentModes: List<com.example.data.model.PaymentModeOption>
        get() = _state.value.paymentModes
    val currentPaymentModeBehaviorHistory: Map<String, String>
        get() = _state.value.paymentModeBehaviorHistory

    val currentUpiVpa: String get() = _state.value.upiVpa
    val currentStoreName: String get() = _state.value.storeName
    val currentStoreNameBn: String get() = _state.value.storeNameBn
    val currentAddress: String get() = _state.value.address
    val currentPhone: String get() = _state.value.phone
    val currentFooterFeedMm: Int get() = _state.value.footerFeedMm

    fun sanitizeVpa(raw: String?): String = UpiQrUrlBuilder.sanitizeValidUpiVpa(raw)

    /**
     * Loads persisted store profile & thermal printing settings from local DataStore on startup.
     */
    suspend fun loadFromDataStore(context: Context): StoreInfoState {
        val appCtx = context.applicationContext
        val prefs = appCtx.storeInfoDataStore.data.first()
        val legacyProfile = StorePreferences.getReceiptStoreProfile(appCtx)
        val storedVpa = sanitizeVpa(prefs[KEY_UPI_VPA])
        val storedName = (prefs[KEY_STORE_NAME] ?: legacyProfile.storeName).trim()
        val storedNameBn = (prefs[KEY_STORE_NAME_BN] ?: legacyProfile.storeNameBn).trim()
        val storedAddress = (prefs[KEY_STORE_ADDRESS] ?: legacyProfile.address).trim()
        val storedPhone = (prefs[KEY_STORE_PHONE] ?: legacyProfile.phone).trim()
        val feedMm = prefs[KEY_FOOTER_FEED_MM] ?: StorePreferences.getPaperFeedMm(appCtx)
        val explicitFeedV2 = prefs[KEY_FEED_MODE_V2_EXPLICIT] ?: false
        val rawFeedMode = prefs[KEY_FEED_COMMAND_MODE]
        val feedMode = if (!explicitFeedV2 && (
                rawFeedMode.isNullOrBlank() ||
                    rawFeedMode.equals(
                        ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS.prefKey,
                        ignoreCase = true
                    )
                )
        ) {
            StorePreferences.getPaperFeedCommandMode(appCtx)
        } else {
            ThermalPrintingService.PaperFeedCommandMode.fromKey(rawFeedMode)
        }
        val dynamicQr = prefs[KEY_DYNAMIC_UPI_QR_ENABLED] ?: StorePreferences.isPrintDynamicUpiQrEnabled(appCtx)
        val cloudSynced = prefs[KEY_CLOUD_SYNCED] ?: false
        val storedCategories = prefs[KEY_PRODUCT_CATEGORIES_JSON]?.let { decodeCategoriesJson(it) }
            ?: StorePreferences.getProductCategories(appCtx)
        val storedCustomized = prefs[KEY_CATEGORIES_CUSTOMIZED]
            ?: StorePreferences.isCategoriesCustomized(appCtx)
        val storedPaymentModes = com.example.data.model.PaymentModeRegistry.decodeModesJson(
            prefs[KEY_PAYMENT_MODES_JSON]
        )
        val storedBehaviorHistory = com.example.data.model.PaymentModeRegistry.buildUpdatedBehaviorHistory(
            existing = com.example.data.model.PaymentModeRegistry.decodeBehaviorHistoryJson(
                prefs[KEY_PAYMENT_MODE_BEHAVIOR_HISTORY_JSON]
            ),
            modes = storedPaymentModes
        )

        val storedShop2Name = (prefs[KEY_SHOP2_NAME] ?: "").trim()
        val storedShop2Phone = (prefs[KEY_SHOP2_PHONE] ?: "").trim()
        val storedPendingReviewedIds = decodeStringSetJson(prefs[KEY_PENDING_REVIEWED_OLD_REFUND_IDS_JSON])
        val storedReviewedIds = decodeStringSetJson(prefs[KEY_REVIEWED_OLD_REFUND_IDS_JSON]) + storedPendingReviewedIds

        val loaded = StoreInfoState(
            storeName = storedName,
            storeNameBn = storedNameBn,
            address = storedAddress,
            phone = storedPhone,
            upiVpa = storedVpa,
            footerFeedMm = ThermalPrintingService.normalizeFeedMm(feedMm),
            feedCommandMode = feedMode,
            dynamicUpiQrEnabled = dynamicQr,
            cloudSynced = cloudSynced,
            dataStoreLoaded = true,
            productCategories = storedCategories,
            categoriesCustomized = storedCustomized,
            paymentModes = storedPaymentModes,
            paymentModeBehaviorHistory = storedBehaviorHistory,
            shop2Name = storedShop2Name,
            shop2Phone = storedShop2Phone,
            reviewedOldSupplierRefundIds = storedReviewedIds,
            pendingReviewedOldSupplierRefundIds = storedPendingReviewedIds
        )
        _state.value = loaded
        syncToLegacyPrefs(appCtx, loaded)
        return loaded
    }

    /**
     * Applies the live Firestore `store_settings/main_store_profile` snapshot to DataStore & memory.
     */
    suspend fun updateFromFirestoreProfile(
        context: Context,
        profile: StoreSettingsProfile
    ): StoreInfoState {
        val appCtx = context.applicationContext
        val current = _state.value
        val migrationPending = StorePreferences.isDefaultDbMigrationPending(appCtx) ||
            StorePreferences.isStoreSettingsPendingSync(appCtx)
        if (profile.isEmptyRemoteSnapshot && (
                migrationPending ||
                    current.storeName.isNotBlank() ||
                    current.phone.isNotBlank() ||
                    current.upiVpa.isNotBlank() ||
                    current.productCategories.isNotEmpty() ||
                    current.reviewedOldSupplierRefundIds.isNotEmpty()
                )
        ) {
            return current
        }
        val cleanName = profile.storeName.trim().let {
            if (migrationPending && it.isBlank()) current.storeName else it
        }
        val cleanNameBn = profile.storeNameBn.trim().let {
            if (migrationPending && it.isBlank()) current.storeNameBn else it
        }
        val cleanAddress = profile.address.trim().let {
            if (migrationPending && it.isBlank()) current.address else it
        }
        val cleanPhone = profile.phone.trim().let {
            if (migrationPending && it.isBlank()) current.phone else it
        }
        val cleanVpa = sanitizeVpa(profile.upiVpa).let {
            if (migrationPending && it.isBlank()) sanitizeVpa(current.upiVpa) else it
        }
        val shouldApplyRemoteCategories = profile.hasCategoriesMetadata &&
            !StorePreferences.isCategoriesPendingSync(appCtx)
        val nextCategories = if (shouldApplyRemoteCategories) {
            com.example.util.CategoryPolicy.deduplicateCaseInsensitive(profile.productCategories)
        } else {
            current.productCategories
        }
        val nextCustomized = if (shouldApplyRemoteCategories) {
            profile.categoriesCustomized
        } else {
            current.categoriesCustomized
        }
        val nextPaymentModes = if (profile.hasPaymentModesMetadata) {
            com.example.data.model.PaymentModeRegistry.normalizeModes(profile.paymentModes)
        } else {
            current.paymentModes
        }
        val nextBehaviorHistory = com.example.data.model.PaymentModeRegistry.buildUpdatedBehaviorHistory(
            existing = _state.value.paymentModeBehaviorHistory + profile.paymentModeBehaviorHistory,
            modes = nextPaymentModes
        )

        val nextShop2Name = if (profile.hasShop2Metadata) profile.shop2Name.trim() else _state.value.shop2Name
        val nextShop2Phone = if (profile.hasShop2Metadata) profile.shop2Phone.trim() else _state.value.shop2Phone
        val currentPendingReviewed = _state.value.pendingReviewedOldSupplierRefundIds
        val nextPendingReviewed = if (profile.hasReviewedOldSupplierRefundsMetadata && !profile.isFromCache) {
            currentPendingReviewed - profile.reviewedOldSupplierRefundIds
        } else {
            currentPendingReviewed
        }
        val nextReviewedOldRefundIds = if (profile.hasReviewedOldSupplierRefundsMetadata) {
            profile.reviewedOldSupplierRefundIds + nextPendingReviewed
        } else {
            _state.value.reviewedOldSupplierRefundIds + nextPendingReviewed
        }

        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_STORE_NAME] = cleanName
            prefs[KEY_STORE_NAME_BN] = cleanNameBn
            prefs[KEY_STORE_ADDRESS] = cleanAddress
            prefs[KEY_STORE_PHONE] = cleanPhone
            prefs[KEY_UPI_VPA] = cleanVpa
            prefs[KEY_CLOUD_SYNCED] = true
            if (shouldApplyRemoteCategories) {
                prefs[KEY_PRODUCT_CATEGORIES_JSON] = encodeCategoriesJson(nextCategories)
                prefs[KEY_CATEGORIES_CUSTOMIZED] = nextCustomized
            }
            if (profile.hasPaymentModesMetadata) {
                prefs[KEY_PAYMENT_MODES_JSON] = com.example.data.model.PaymentModeRegistry.encodeModesJson(nextPaymentModes)
                prefs[KEY_PAYMENT_MODE_BEHAVIOR_HISTORY_JSON] =
                    com.example.data.model.PaymentModeRegistry.encodeBehaviorHistoryJson(nextBehaviorHistory)
            }
            if (profile.hasShop2Metadata) {
                prefs[KEY_SHOP2_NAME] = nextShop2Name
                prefs[KEY_SHOP2_PHONE] = nextShop2Phone
            }
            if (profile.hasReviewedOldSupplierRefundsMetadata) {
                prefs[KEY_REVIEWED_OLD_REFUND_IDS_JSON] = encodeStringSetJson(nextReviewedOldRefundIds)
                prefs[KEY_PENDING_REVIEWED_OLD_REFUND_IDS_JSON] = encodeStringSetJson(nextPendingReviewed)
            }
        }

        val updated = _state.value.copy(
            storeName = cleanName,
            storeNameBn = cleanNameBn,
            address = cleanAddress,
            phone = cleanPhone,
            upiVpa = cleanVpa,
            cloudSynced = true,
            productCategories = nextCategories,
            categoriesCustomized = nextCustomized,
            paymentModes = nextPaymentModes,
            paymentModeBehaviorHistory = nextBehaviorHistory,
            shop2Name = nextShop2Name,
            shop2Phone = nextShop2Phone,
            reviewedOldSupplierRefundIds = nextReviewedOldRefundIds,
            pendingReviewedOldSupplierRefundIds = nextPendingReviewed
        )
        _state.value = updated
        if (profile.deliveryChargeEnabled != null) {
            StorePreferences.setDeliveryChargeEnabled(appCtx, profile.deliveryChargeEnabled)
        }
        if (profile.deliveryChargePaise != null) {
            StorePreferences.setDeliveryChargePaise(appCtx, profile.deliveryChargePaise)
        }
        if (profile.freeDeliveryAbovePaise != null) {
            StorePreferences.setFreeDeliveryAbovePaise(appCtx, profile.freeDeliveryAbovePaise)
        }
        StorePreferences.saveCloudStoreProfile(
            context = appCtx,
            storeName = cleanName,
            storeNameBn = cleanNameBn,
            address = cleanAddress,
            phone = cleanPhone,
            upiVpa = cleanVpa
        )
        if (shouldApplyRemoteCategories) {
            StorePreferences.saveProductCategories(appCtx, nextCategories, nextCustomized)
        }
        return updated
    }

    suspend fun saveLocalPaymentModes(
        context: Context,
        modes: List<com.example.data.model.PaymentModeOption>
    ): StoreInfoState {
        val appCtx = context.applicationContext
        val normalized = com.example.data.model.PaymentModeRegistry.normalizeModes(modes)
        val mergedHistory = com.example.data.model.PaymentModeRegistry.buildUpdatedBehaviorHistory(
            existing = _state.value.paymentModeBehaviorHistory,
            modes = normalized
        )
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_PAYMENT_MODES_JSON] = com.example.data.model.PaymentModeRegistry.encodeModesJson(normalized)
            prefs[KEY_PAYMENT_MODE_BEHAVIOR_HISTORY_JSON] =
                com.example.data.model.PaymentModeRegistry.encodeBehaviorHistoryJson(mergedHistory)
        }
        val updated = _state.value.copy(
            paymentModes = normalized,
            paymentModeBehaviorHistory = mergedHistory,
            dataStoreLoaded = true
        )
        _state.value = updated
        return updated
    }

    suspend fun saveLocalShop2Profile(
        context: Context,
        shop2Name: String,
        shop2Phone: String
    ): StoreInfoState {
        val appCtx = context.applicationContext
        val cleanName = shop2Name.trim()
        val cleanPhone = shop2Phone.trim()
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_SHOP2_NAME] = cleanName
            prefs[KEY_SHOP2_PHONE] = cleanPhone
        }
        val updated = _state.value.copy(
            shop2Name = cleanName,
            shop2Phone = cleanPhone,
            dataStoreLoaded = true
        )
        _state.value = updated
        return updated
    }

    suspend fun addLocalReviewedOldSupplierRefundId(
        context: Context,
        candidateId: String
    ): StoreInfoState {
        val cleanId = candidateId.trim()
        if (cleanId.isBlank()) return _state.value
        val appCtx = context.applicationContext
        val nextReviewed = _state.value.reviewedOldSupplierRefundIds + cleanId
        val nextPending = _state.value.pendingReviewedOldSupplierRefundIds + cleanId
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_REVIEWED_OLD_REFUND_IDS_JSON] = encodeStringSetJson(nextReviewed)
            prefs[KEY_PENDING_REVIEWED_OLD_REFUND_IDS_JSON] = encodeStringSetJson(nextPending)
        }
        val updated = _state.value.copy(
            reviewedOldSupplierRefundIds = nextReviewed,
            pendingReviewedOldSupplierRefundIds = nextPending,
            dataStoreLoaded = true
        )
        _state.value = updated
        return updated
    }

    suspend fun markReviewedOldSupplierRefundIdsSynced(
        context: Context,
        syncedIds: Set<String>
    ): StoreInfoState {
        val appCtx = context.applicationContext
        val nextPending = _state.value.pendingReviewedOldSupplierRefundIds - syncedIds
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_PENDING_REVIEWED_OLD_REFUND_IDS_JSON] = encodeStringSetJson(nextPending)
        }
        val updated = _state.value.copy(
            pendingReviewedOldSupplierRefundIds = nextPending,
            dataStoreLoaded = true
        )
        _state.value = updated
        return updated
    }

    suspend fun saveLocalProductCategories(
        context: Context,
        categories: List<String>,
        customized: Boolean
    ): StoreInfoState {
        val appCtx = context.applicationContext
        val cleanList = com.example.util.CategoryPolicy.deduplicateCaseInsensitive(categories)
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_PRODUCT_CATEGORIES_JSON] = encodeCategoriesJson(cleanList)
            prefs[KEY_CATEGORIES_CUSTOMIZED] = customized
        }
        val updated = _state.value.copy(
            productCategories = cleanList,
            categoriesCustomized = customized,
            dataStoreLoaded = true
        )
        _state.value = updated
        StorePreferences.saveProductCategories(appCtx, cleanList, customized)
        return updated
    }

    /**
     * Saves store profile edits made in Settings into DataStore and mirrors them to StorePreferences.
     */
    suspend fun saveLocalStoreProfile(
        context: Context,
        storeName: String,
        address: String,
        phone: String,
        upiVpa: String,
        storeNameBn: String? = null
    ): StoreInfoState {
        val appCtx = context.applicationContext
        val cleanName = storeName.trim()
        val cleanNameBn = storeNameBn?.trim() ?: _state.value.storeNameBn
        val cleanAddress = address.trim()
        val cleanPhone = phone.trim()
        val cleanVpa = sanitizeVpa(upiVpa)

        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_STORE_NAME] = cleanName
            prefs[KEY_STORE_NAME_BN] = cleanNameBn
            prefs[KEY_STORE_ADDRESS] = cleanAddress
            prefs[KEY_STORE_PHONE] = cleanPhone
            prefs[KEY_UPI_VPA] = cleanVpa
        }

        val updated = _state.value.copy(
            storeName = cleanName,
            storeNameBn = cleanNameBn,
            address = cleanAddress,
            phone = cleanPhone,
            upiVpa = cleanVpa
        )
        _state.value = updated
        syncToLegacyPrefs(appCtx, updated)
        return updated
    }

    suspend fun saveFooterFeedMm(context: Context, feedMm: Int) {
        val appCtx = context.applicationContext
        val normalized = ThermalPrintingService.normalizeFeedMm(feedMm)
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_FOOTER_FEED_MM] = normalized
        }
        _state.value = _state.value.copy(footerFeedMm = normalized, dataStoreLoaded = true)
        StorePreferences.setPaperFeedMm(appCtx, normalized)
    }

    /**
     * Returns the DataStore-persisted footer feed in mm (default 20 mm), falling back to
     * StorePreferences only before DataStore has finished its initial load.
     */
    fun getFooterFeedMm(context: Context): Int {
        val current = _state.value
        return if (current.dataStoreLoaded) {
            ThermalPrintingService.normalizeFeedMm(current.footerFeedMm)
        } else {
            StorePreferences.getPaperFeedMm(context)
        }
    }

    suspend fun readPersistedFooterFeedMm(context: Context): Int {
        val appCtx = context.applicationContext
        val prefs = appCtx.storeInfoDataStore.data.first()
        val raw = prefs[KEY_FOOTER_FEED_MM] ?: StorePreferences.getPaperFeedMm(appCtx)
        val normalized = ThermalPrintingService.normalizeFeedMm(raw)
        _state.value = _state.value.copy(footerFeedMm = normalized, dataStoreLoaded = true)
        return normalized
    }

    suspend fun saveFeedCommandMode(
        context: Context,
        mode: ThermalPrintingService.PaperFeedCommandMode
    ) {
        val appCtx = context.applicationContext
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_FEED_COMMAND_MODE] = mode.prefKey
            prefs[KEY_FEED_MODE_V2_EXPLICIT] = true
        }
        _state.value = _state.value.copy(feedCommandMode = mode)
        StorePreferences.setPaperFeedCommandMode(appCtx, mode, explicit = true)
    }

    suspend fun saveDynamicUpiQrEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        appCtx.storeInfoDataStore.edit { prefs ->
            prefs[KEY_DYNAMIC_UPI_QR_ENABLED] = enabled
        }
        _state.value = _state.value.copy(dynamicUpiQrEnabled = enabled)
        StorePreferences.setPrintDynamicUpiQrEnabled(appCtx, enabled)
    }

    /**
     * Returns the validated receipt store profile sourced from `store_settings/main_store_profile`
     * via [StoreInfoManager]. Any missing, invalid, or placeholder VPA resolves to `""`.
     */
    fun getReceiptStoreProfile(context: Context): ReceiptStoreProfile {
        val current = _state.value
        val prefsProfile = StorePreferences.getReceiptStoreProfile(context)
        val resolvedVpa = if (current.cloudSynced) {
            sanitizeVpa(current.upiVpa)
        } else {
            sanitizeVpa(current.upiVpa.ifBlank { prefsProfile.upiVpa })
        }
        return ReceiptStoreProfile(
            storeName = current.storeName.ifBlank { prefsProfile.storeName },
            storeNameBn = if (current.cloudSynced) {
                current.storeNameBn
            } else {
                current.storeNameBn.ifBlank { prefsProfile.storeNameBn }
            },
            address = if (current.cloudSynced) current.address else current.address.ifBlank { prefsProfile.address },
            phone = if (current.cloudSynced) current.phone else current.phone.ifBlank { prefsProfile.phone },
            upiVpa = resolvedVpa
        )
    }

    private fun syncToLegacyPrefs(context: Context, state: StoreInfoState) {
        if (state.cloudSynced) {
            StorePreferences.saveCloudStoreProfile(
                context = context,
                storeName = state.storeName,
                storeNameBn = state.storeNameBn,
                address = state.address,
                phone = state.phone,
                upiVpa = state.upiVpa
            )
        } else {
            StorePreferences.setUpiId(context, state.upiVpa)
        }
        StorePreferences.setPaperFeedMm(context, state.footerFeedMm)
        StorePreferences.setPaperFeedCommandMode(context, state.feedCommandMode, explicit = false)
        StorePreferences.setPrintDynamicUpiQrEnabled(context, state.dynamicUpiQrEnabled)
        if (state.categoriesCustomized || state.productCategories.isNotEmpty()) {
            StorePreferences.saveProductCategories(context, state.productCategories, state.categoriesCustomized)
        }
    }

    private fun encodeCategoriesJson(categories: List<String>): String {
        val arr = org.json.JSONArray()
        categories.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeCategoriesJson(raw: String): List<String> {
        return try {
            val arr = org.json.JSONArray(raw)
            val parsed = (0 until arr.length()).mapNotNull { i ->
                arr.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }
            com.example.util.CategoryPolicy.deduplicateCaseInsensitive(parsed)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeStringSetJson(values: Set<String>): String {
        val arr = org.json.JSONArray()
        values.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.sorted().forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeStringSetJson(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return try {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }
}
