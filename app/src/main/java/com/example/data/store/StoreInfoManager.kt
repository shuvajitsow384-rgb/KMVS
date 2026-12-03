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
        ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS,
    val dynamicUpiQrEnabled: Boolean = true,
    val cloudSynced: Boolean = false,
    val dataStoreLoaded: Boolean = false,
    val productCategories: List<String> = emptyList(),
    val categoriesCustomized: Boolean = false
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
    private val KEY_DYNAMIC_UPI_QR_ENABLED = booleanPreferencesKey("dynamic_upi_qr_enabled")
    private val KEY_CLOUD_SYNCED = booleanPreferencesKey("cloud_synced")
    private val KEY_PRODUCT_CATEGORIES_JSON = stringPreferencesKey("product_categories_json")
    private val KEY_CATEGORIES_CUSTOMIZED = booleanPreferencesKey("categories_customized")

    private val _state = MutableStateFlow(StoreInfoState())
    val state: StateFlow<StoreInfoState> = _state.asStateFlow()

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
        val feedMode = ThermalPrintingService.PaperFeedCommandMode.fromKey(
            prefs[KEY_FEED_COMMAND_MODE] ?: StorePreferences.getPaperFeedCommandMode(appCtx).prefKey
        )
        val dynamicQr = prefs[KEY_DYNAMIC_UPI_QR_ENABLED] ?: StorePreferences.isPrintDynamicUpiQrEnabled(appCtx)
        val cloudSynced = prefs[KEY_CLOUD_SYNCED] ?: false
        val storedCategories = prefs[KEY_PRODUCT_CATEGORIES_JSON]?.let { decodeCategoriesJson(it) }
            ?: StorePreferences.getProductCategories(appCtx)
        val storedCustomized = prefs[KEY_CATEGORIES_CUSTOMIZED]
            ?: StorePreferences.isCategoriesCustomized(appCtx)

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
            categoriesCustomized = storedCustomized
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
        val cleanName = profile.storeName.trim()
        val cleanNameBn = profile.storeNameBn.trim()
        val cleanAddress = profile.address.trim()
        val cleanPhone = profile.phone.trim()
        val cleanVpa = sanitizeVpa(profile.upiVpa)
        val shouldApplyRemoteCategories = profile.hasCategoriesMetadata &&
            !StorePreferences.isCategoriesPendingSync(appCtx)
        val nextCategories = if (shouldApplyRemoteCategories) {
            com.example.util.CategoryPolicy.deduplicateCaseInsensitive(profile.productCategories)
        } else {
            _state.value.productCategories
        }
        val nextCustomized = if (shouldApplyRemoteCategories) {
            profile.categoriesCustomized
        } else {
            _state.value.categoriesCustomized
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
        }

        val updated = _state.value.copy(
            storeName = cleanName,
            storeNameBn = cleanNameBn,
            address = cleanAddress,
            phone = cleanPhone,
            upiVpa = cleanVpa,
            cloudSynced = true,
            productCategories = nextCategories,
            categoriesCustomized = nextCustomized
        )
        _state.value = updated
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
        }
        _state.value = _state.value.copy(feedCommandMode = mode)
        StorePreferences.setPaperFeedCommandMode(appCtx, mode)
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
        StorePreferences.setPaperFeedCommandMode(context, state.feedCommandMode)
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
}
