package com.example.ui.screens

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StaffActivityLog(
    val timestamp: Long,
    val actor: String,
    val action: String,
    val category: String = "GENERAL" // ACCESS, PAYROLL, OPERATIONS, GENERAL
)

data class SavedAiAnalysis(
    val adviceText: String,
    val generatedAtMillis: Long,
    val snapshotRevenue: Double = 0.0,
    val snapshotProfit: Double = 0.0,
    val snapshotMargin: Double = 0.0,
    val snapshotBillCount: Int = 0,
    val hasSnapshot: Boolean = false
)

object StorePreferences {
    private const val PREFS_NAME = "store_settings_prefs"
    private const val KEY_STORE_NAME = "store_name"
    private const val KEY_PROPRIETOR = "proprietor_name"
    private const val KEY_PHONE = "store_phone"
    private const val KEY_ADDRESS = "store_address"
    private const val KEY_CLOUD_STORE_NAME = "cloud_store_name"
    private const val KEY_CLOUD_STORE_NAME_BN = "cloud_store_name_bn"
    private const val KEY_CLOUD_STORE_ADDRESS = "cloud_store_address"
    private const val KEY_CLOUD_STORE_PHONE = "cloud_store_phone"
    private const val KEY_CLOUD_STORE_UPI_VPA = "cloud_store_upi_vpa"
    private const val KEY_CLOUD_STORE_SYNCED = "cloud_store_synced"
    private const val KEY_UPI_ID = "store_upi_id"
    private const val KEY_RECEIPT_FOOTER = "receipt_footer"
    private const val KEY_PAPER_SIZE = "paper_size"
    private const val KEY_EXTERNAL_SCANNER_ENABLED = "external_scanner_enabled"
    private const val KEY_LAST_SCANNED_BARCODE = "last_scanned_barcode"

    // Online store & delivery
    private const val KEY_ONLINE_ORDERING_ENABLED = "online_ordering_enabled"
    private const val KEY_HOME_DELIVERY_ENABLED = "home_delivery_enabled"
    private const val KEY_ONLINE_STORE_SLUG = "online_store_slug"

    // Owner PIN & Active staff profile
    private const val KEY_OWNER_PIN = "owner_pin"
    private const val KEY_OWNER_PIN_ENABLED = "owner_pin_enabled"
    private const val KEY_ACTIVE_STAFF_ID = "active_staff_id"
    private const val KEY_ACTIVE_STAFF_NAME = "active_staff_name"
    private const val KEY_ACTIVE_STAFF_ROLE = "active_staff_role"
    private const val KEY_STAFF_LOGS_JSON = "staff_activity_logs_json"

    // Thermal Printer & Billing hardware
    private const val KEY_DEFAULT_PRINTER_NAME = "default_printer_name"
    private const val KEY_DEFAULT_PRINTER_ADDRESS = "default_printer_address"
    private const val KEY_AUTO_PRINT_RECEIPT = "auto_print_receipt"
    private const val KEY_RECEIPT_COPIES = "receipt_copies"
    private const val KEY_RECEIPT_LANG_MODE = "receipt_lang_mode" // AUTO, EN, BN
    private const val KEY_DEFAULT_TAX_RATE = "default_tax_rate"
    private const val KEY_MAX_DISCOUNT_PCT = "max_discount_pct"
    private const val KEY_DELIVERY_CHARGE_ENABLED = "delivery_charge_enabled"
    private const val KEY_DELIVERY_CHARGE_PAISE = "delivery_charge_paise"
    private const val KEY_FREE_DELIVERY_ABOVE_PAISE = "free_delivery_above_paise"
    private const val KEY_OFFER_WHATSAPP_BILL_AFTER_COMPLETION = "offer_whatsapp_bill_after_completion"
    private const val KEY_SCANNER_BEEP_ENABLED = "scanner_beep_enabled"
    private const val KEY_SCANNER_VIBRATE_ENABLED = "scanner_vibrate_enabled"
    private const val KEY_SCANNER_CONTINUOUS_MODE = "scanner_continuous_mode"
    private const val KEY_SCANNER_DEFAULT_TORCH = "scanner_default_torch"
    private const val KEY_LAST_BACKUP_TIMESTAMP = "last_backup_timestamp"
    private const val KEY_LAST_CATALOG_PUBLISHED_TS = "last_catalog_published_timestamp"

    // Print Tuning & Hardware Settings
    private const val KEY_PRINT_DARKNESS_THRESHOLD = "print_darkness_threshold"
    private const val KEY_PRINT_DARKNESS_LEVEL = "print_darkness_level" // LIGHT, MEDIUM, DARK
    private const val KEY_PRINT_SPEED_MODE = "print_speed_mode" // SLOW, NORMAL, FAST
    private const val KEY_RECEIPT_FONT_SIZE_MODE = "receipt_font_size_mode" // STANDARD, LARGE
    private const val KEY_PAPER_FEED_LINES = "paper_feed_lines" // Legacy lines (used by barcode label printer)
    private const val KEY_PAPER_FEED_MM = "paper_feed_mm" // 10 / 15 / 20 / 25 / 30 mm, default 20 mm
    private const val KEY_PAPER_FEED_COMMAND_MODE = "paper_feed_command_mode" // UNIVERSAL (default), ESC_J, or ESC_D
    private const val KEY_PAPER_FEED_MODE_V2_EXPLICIT = "paper_feed_mode_v2_explicit"
    private const val KEY_NATIVE_BOLD_MODE = "native_bold_mode"
    private const val KEY_DILATION_3X3_ENABLED = "dilation_3x3_enabled"

    // Camera Scanner, PDF/UPI QR, Languages, Khata Policy & Profit Protection
    private const val KEY_SCANNER_CAMERA_LENS = "scanner_camera_lens" // BACK, FRONT
    private const val KEY_PRINT_DYNAMIC_UPI_QR = "print_dynamic_upi_qr"
    private const val KEY_PDF_RECEIPT_FORMAT = "pdf_receipt_format" // THERMAL_58MM, THERMAL_80MM, A4_INVOICE
    private const val KEY_BILL_RECEIPT_LANG = "bill_receipt_lang" // BN, EN
    private const val KEY_SMS_NOTIFICATION_LANG = "sms_notification_lang" // BN, EN
    private const val KEY_KHATA_CALC_MODE = "khata_calc_mode" // COMPOUNDING, SIMPLE
    private const val KEY_AUTO_SEND_KHATA_SMS = "auto_send_khata_sms"
    private const val KEY_SHORT_KHATA_SMS = "short_khata_sms_enabled"
    private const val KEY_PREFERRED_SMS_SUB_ID = "preferred_sms_sub_id"
    private const val KEY_SMS_PERM_PROMPT_SHOWN = "sms_perm_prompt_shown_v1"
    private const val KEY_MIUI_SMS_TIP_DISMISSED = "miui_sms_tip_dismissed_v1"
    private const val KEY_SMS_DISABLED_CUSTOMERS_JSON = "sms_disabled_customer_ids_json"
    private const val KEY_DISPATCHED_SMS_ENTRIES_JSON = "dispatched_sms_entry_ids_json"
    private const val KEY_COST_PRICE_PROFIT_PROTECTION = "cost_price_profit_protection"
    private const val KEY_DELETED_SALE_IDS = "deleted_sale_ids_json"
    private const val KEY_PENDING_SALE_DELETE_IDS = "pending_sale_delete_ids_json"
    private const val KEY_DELETED_RETURN_IDS = "deleted_return_ids_json"
    private const val KEY_DELETED_PRODUCT_IDS = "deleted_product_ids_json"
    private const val KEY_DELETED_HELD_SALE_IDS = "deleted_held_sale_ids_json"
    private const val KEY_PENDING_HELD_DELETE_IDS = "pending_held_delete_ids_json"
    private const val KEY_HELD_BILLS_MIGRATED_V1 = "held_bills_migrated_v1"
    private const val KEY_PURCHASE_ITEMS_EMBED_MIGRATED_V1 = "purchase_items_embed_migrated_v1"
    private const val KEY_DEVICE_ID = "pos_device_unique_id"

    // Cloud & Google Drive Backup Settings
    private const val KEY_BACKUP_ACCOUNT_EMAIL = "backup_account_email"
    private const val KEY_DRIVE_FOLDER_NAME = "drive_folder_name"
    private const val KEY_LAST_FULL_RECONCILIATION_TS = "last_full_reconciliation_ts"
    private const val KEY_FAILED_PIN_ATTEMPTS = "failed_pin_attempts"
    private const val KEY_PIN_LOCKOUT_UNTIL = "pin_lockout_until"
    private const val KEY_LAST_APPLIED_DATA_WIPE_EPOCH = "last_applied_data_wipe_epoch"
    private const val KEY_ACTIVE_FIRESTORE_DATABASE_ID = "active_firestore_database_id"
    private const val KEY_DEFAULT_DB_MIGRATION_PENDING = "default_db_migration_pending_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_PREPARED = "default_db_migration_prepared_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_COMPLETED = "default_db_migration_completed_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_COMPLETED_PUBLISHED = "default_db_migration_completed_published_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_USER_STARTED = "default_db_migration_user_started_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_TESTED = "default_db_migration_preflight_tested_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_PASSED = "default_db_migration_preflight_passed_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_BILLING = "default_db_migration_preflight_billing_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_MESSAGE = "default_db_migration_preflight_message_v1"
    private const val KEY_DEFAULT_DB_SWITCHED_AT_MS = "default_db_switched_at_ms_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_TOTAL = "default_db_migration_total_v1"
    private const val KEY_DEFAULT_DB_MIGRATION_CASH_RECONCILED = "default_db_migration_cash_reconciled_v1"
    private const val KEY_STORE_SETTINGS_PENDING_SYNC = "store_settings_pending_sync_v1"
    private const val KEY_VOICE_ALIASES_PENDING_SYNC = "voice_aliases_pending_sync_v1"

    // App Theme & Home Screen Widget Studio
    private const val KEY_APP_THEME_MODE = "app_theme_mode"
    private const val KEY_BRAND_COLOR_THEME = "brand_color_theme"
    private const val KEY_WIDGET_THEME_ID = "widget_theme_id"
    private const val KEY_WIDGET_DAILY_GOAL = "widget_daily_goal"
    private const val KEY_WIDGET_SHOW_PROFIT = "widget_show_profit"
    private const val KEY_WIDGET_SHOW_LOW_STOCK = "widget_show_low_stock"
    private const val KEY_WIDGET_SHOW_GOAL_BAR = "widget_show_goal_bar"
    private const val KEY_WIDGET_PRIVACY_HIDDEN = "widget_privacy_hidden"

    // AI Business Advisor saved analysis per P&L period + latest overall fallback
    private const val KEY_AI_ADVISOR_TEXT_PREFIX = "ai_advisor_text_"
    private const val KEY_AI_ADVISOR_TS_PREFIX = "ai_advisor_ts_"
    private const val KEY_AI_ADVISOR_LAST_TEXT = "ai_advisor_last_text"
    private const val KEY_AI_ADVISOR_LAST_TS = "ai_advisor_last_ts"

    // Managed product categories
    private const val KEY_PRODUCT_CATEGORIES_JSON = "product_categories_json"
    private const val KEY_CATEGORIES_CUSTOMIZED = "categories_customized"
    private const val KEY_CATEGORIES_PENDING_SYNC = "categories_pending_sync"

    // One-time resumable Khata itemized details backfill (~200 writes/run)
    private const val KEY_KHATA_ITEMS_BACKFILL_DONE_IDS = "khata_items_backfill_done_ids_v1"
    private const val KEY_KHATA_ITEMS_BACKFILL_LAST_RUN_TS = "khata_items_backfill_last_run_ts_v1"
    private const val KEY_KHATA_ITEMS_BACKFILL_LAST_WRITES = "khata_items_backfill_last_writes_v1"
    private const val KEY_KHATA_ITEMS_BACKFILL_LAST_ENTRIES = "khata_items_backfill_last_entries_v1"

    // Galla register, Rush-hour POS pins, Voice search & Loyalty settings
    private const val KEY_LAST_GALLA_RETAINED_FLOAT = "last_galla_retained_float_v1"
    private const val KEY_PINNED_QUICK_PRODUCT_IDS_JSON = "pinned_quick_product_ids_json_v1"
    private const val KEY_VOICE_AUTO_ADD_SINGLE_MATCH = "voice_auto_add_single_match_v1"
    private const val KEY_VOICE_LOCALE_OPTION = "voice_locale_option_v1"
    private const val KEY_VOICE_CONTINUOUS_MODE = "voice_continuous_mode_v1"
    private const val KEY_VOICE_SOUND_FEEDBACK = "voice_sound_feedback_v1"
    private const val KEY_VOICE_SPOKEN_CONFIRM = "voice_spoken_confirm_v1"
    private const val KEY_VOICE_AI_BOOST_ENABLED = "voice_ai_boost_enabled_v1"
    private const val KEY_LOYALTY_ENABLED = "loyalty_enabled_v1"
    private const val KEY_LOYALTY_RUPEES_PER_POINT = "loyalty_rupees_per_point_v1"
    private const val KEY_LOYALTY_RUPEE_VALUE_PER_POINT = "loyalty_rupee_value_per_point_v1"
    private const val KEY_LOYALTY_MAX_REDEEM_PCT = "loyalty_max_redeem_pct_v1"
    private const val KEY_LOYALTY_MIN_BILL = "loyalty_min_bill_v1"
    private const val KEY_LOYALTY_EARN_ON_CREDIT = "loyalty_earn_on_credit_v1"
    private const val KEY_RECEIPT_TEAR_OFF_COUPON_ID = "receipt_tear_off_coupon_id_v1"
    private const val KEY_RECEIPT_TEAR_OFF_ENABLED = "receipt_tear_off_enabled_v1"
    private const val KEY_POS_IS_GRID_PHONE = "pos_is_grid_phone_v1"
    private const val KEY_POS_IS_GRID_TABLET = "pos_is_grid_tablet_v1"
    private const val KEY_DISMISSED_PRODUCT_RECOVERY_JSON = "dismissed_product_recovery_signatures_v1"

    fun isExternalScannerEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_EXTERNAL_SCANNER_ENABLED, true)

    fun setExternalScannerEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_EXTERNAL_SCANNER_ENABLED, enabled)
            .apply()
    }

    fun getLastScannedBarcode(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_SCANNED_BARCODE, "") ?: ""

    fun setLastScannedBarcode(context: Context, barcode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_SCANNED_BARCODE, barcode)
            .apply()
    }

    fun getStoreName(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STORE_NAME, "Kali Mata Variety Store") ?: "Kali Mata Variety Store"

    fun getProprietor(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROPRIETOR, "Store Owner") ?: "Store Owner"

    fun getPhone(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PHONE, "") ?: ""

    fun getAddress(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ADDRESS, "") ?: ""

    /**
     * Caches the store profile synced from Firestore `store_settings/main_store_profile` so receipts
     * use ONLY saved profile values with no hard-coded fallback address, phone, or UPI VPA.
     */
    fun saveCloudStoreProfile(
        context: Context,
        storeName: String,
        address: String,
        phone: String,
        upiVpa: String = "",
        storeNameBn: String? = null
    ) {
        val cleanName = storeName.trim()
        val cleanAddress = address.trim()
        val cleanPhone = phone.trim()
        val cleanVpa = sanitizeStoredUpi(upiVpa)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString(KEY_CLOUD_STORE_NAME, cleanName)
            if (storeNameBn != null) {
                putString(KEY_CLOUD_STORE_NAME_BN, storeNameBn.trim())
            }
            putString(KEY_CLOUD_STORE_ADDRESS, cleanAddress)
            putString(KEY_CLOUD_STORE_PHONE, cleanPhone)
            putString(KEY_CLOUD_STORE_UPI_VPA, cleanVpa)
            putBoolean(KEY_CLOUD_STORE_SYNCED, true)
            if (cleanName.isNotBlank()) putString(KEY_STORE_NAME, cleanName)
            putString(KEY_ADDRESS, cleanAddress)
            putString(KEY_PHONE, cleanPhone)
            putString(KEY_UPI_ID, cleanVpa)
            apply()
        }
    }

    /**
     * Returns the saved store profile from Firestore `store_settings/main_store_profile` (cached locally).
     * Never returns hard-coded address, phone, or UPI VPA.
     */
    fun getReceiptStoreProfile(context: Context): com.example.util.ReceiptStoreProfile {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_CLOUD_STORE_SYNCED, false)) {
            return com.example.util.ReceiptStoreProfile(
                storeName = (prefs.getString(KEY_CLOUD_STORE_NAME, "") ?: "").trim(),
                storeNameBn = (prefs.getString(KEY_CLOUD_STORE_NAME_BN, "") ?: "").trim(),
                address = (prefs.getString(KEY_CLOUD_STORE_ADDRESS, "") ?: "").trim(),
                phone = (prefs.getString(KEY_CLOUD_STORE_PHONE, "") ?: "").trim(),
                upiVpa = sanitizeStoredUpi(prefs.getString(KEY_CLOUD_STORE_UPI_VPA, "") ?: "")
            )
        }
        return com.example.util.ReceiptStoreProfile(
            storeName = (prefs.getString(KEY_STORE_NAME, "") ?: "").trim(),
            storeNameBn = (prefs.getString(KEY_CLOUD_STORE_NAME_BN, "") ?: "").trim(),
            address = (prefs.getString(KEY_ADDRESS, "") ?: "").trim(),
            phone = (prefs.getString(KEY_PHONE, "") ?: "").trim(),
            upiVpa = sanitizeStoredUpi(prefs.getString(KEY_UPI_ID, "") ?: "")
        )
    }

    private fun sanitizeStoredUpi(raw: String): String =
        com.example.util.UpiQrUrlBuilder.sanitizeValidUpiVpa(raw)

    fun getUpiId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = if (prefs.getBoolean(KEY_CLOUD_STORE_SYNCED, false)) {
            prefs.getString(KEY_CLOUD_STORE_UPI_VPA, "") ?: ""
        } else {
            prefs.getString(KEY_UPI_ID, "") ?: ""
        }
        return sanitizeStoredUpi(raw)
    }

    fun setUpiId(context: Context, upiVpa: String) {
        val clean = sanitizeStoredUpi(upiVpa)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString(KEY_UPI_ID, clean)
            if (prefs.getBoolean(KEY_CLOUD_STORE_SYNCED, false)) {
                putString(KEY_CLOUD_STORE_UPI_VPA, clean)
            }
            apply()
        }
    }

    fun getReceiptFooter(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECEIPT_FOOTER, "ধন্যবাদ! আবার আসবেন। Thank you! Visit again.")
            ?: "ধন্যবাদ! আবার আসবেন। Thank you! Visit again."

    fun getPaperSize(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PAPER_SIZE, "58mm") ?: "58mm"

    fun getPaperWidth(context: Context): com.example.util.ThermalPrintingService.PaperWidth {
        return if (getPaperSize(context).equals("80mm", ignoreCase = true)) {
            com.example.util.ThermalPrintingService.PaperWidth.WIDTH_80MM
        } else {
            com.example.util.ThermalPrintingService.PaperWidth.WIDTH_58MM
        }
    }

    fun setPaperSize(context: Context, paperSize: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PAPER_SIZE, paperSize)
            .apply()
    }

    fun saveStoreInfo(
        context: Context,
        name: String,
        proprietor: String,
        phone: String,
        address: String,
        upiId: String,
        receiptFooter: String,
        paperSize: String
    ) {
        val cleanVpa = sanitizeStoredUpi(upiId)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString(KEY_STORE_NAME, name.trim())
            putString(KEY_PROPRIETOR, proprietor.trim())
            putString(KEY_PHONE, phone.trim())
            putString(KEY_ADDRESS, address.trim())
            putString(KEY_UPI_ID, cleanVpa)
            putString(KEY_RECEIPT_FOOTER, receiptFooter.trim())
            putString(KEY_PAPER_SIZE, paperSize)
            if (prefs.getBoolean(KEY_CLOUD_STORE_SYNCED, false)) {
                putString(KEY_CLOUD_STORE_NAME, name.trim())
                putString(KEY_CLOUD_STORE_ADDRESS, address.trim())
                putString(KEY_CLOUD_STORE_PHONE, phone.trim())
                putString(KEY_CLOUD_STORE_UPI_VPA, cleanVpa)
            }
            apply()
        }
    }

    // Online store & delivery controls
    fun isOnlineOrderingEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONLINE_ORDERING_ENABLED, true)

    fun setOnlineOrderingEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ONLINE_ORDERING_ENABLED, enabled)
            .apply()
    }

    fun isHomeDeliveryEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HOME_DELIVERY_ENABLED, false)

    fun setHomeDeliveryEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_HOME_DELIVERY_ENABLED, enabled)
            .apply()
    }

    fun getOnlineStoreSlug(context: Context): String {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ONLINE_STORE_SLUG, "") ?: ""
        if (raw.isNotBlank()) return raw
        val slug = getStoreName(context)
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "kali-mata-variety-store" }
        return slug
    }

    fun setOnlineStoreSlug(context: Context, slug: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ONLINE_STORE_SLUG, slug.trim())
            .apply()
    }

    fun getOnlineStoreUrl(context: Context): String =
        com.example.util.KhataLinkHelper.WEB_BASE_URL + "/shop/"

    // Owner PIN protection (default PIN "1234" active to match Owner PIN Protection: Active out of the box)
    fun isOwnerPinEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OWNER_PIN_ENABLED, true)

    fun setOwnerPinEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_OWNER_PIN_ENABLED, enabled)
            .apply()
    }

    fun getOwnerPin(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_OWNER_PIN, "1234") ?: "1234"

    fun setOwnerPin(context: Context, pin: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_OWNER_PIN, pin.trim())
            .putBoolean(KEY_OWNER_PIN_ENABLED, pin.isNotBlank())
            .apply()
    }

    fun getActiveStaffId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_STAFF_ID, "OWNER") ?: "OWNER"

    fun getActiveStaffName(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_STAFF_NAME, "Store Owner") ?: "Store Owner"

    fun getActiveStaffRole(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_STAFF_ROLE, "Full Access") ?: "Full Access"

    fun setActiveStaffProfile(context: Context, id: String, name: String, roleLabel: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE_STAFF_ID, id)
            .putString(KEY_ACTIVE_STAFF_NAME, name)
            .putString(KEY_ACTIVE_STAFF_ROLE, roleLabel)
            .apply()
    }

    fun getStaffActivityLogs(context: Context): List<StaffActivityLog> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STAFF_LOGS_JSON, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                StaffActivityLog(
                    timestamp = obj.optLong("timestamp", 0L),
                    actor = obj.optString("actor", "Owner"),
                    action = obj.optString("action", ""),
                    category = obj.optString("category", "GENERAL").ifBlank { "GENERAL" }
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun appendStaffActivityLog(
        context: Context,
        actor: String,
        action: String,
        category: String = "GENERAL"
    ) {
        val current = getStaffActivityLogs(context).toMutableList()
        current.add(0, StaffActivityLog(System.currentTimeMillis(), actor.ifBlank { "Store Owner" }, action, category))
        val trimmed = current.take(100)
        val arr = JSONArray()
        trimmed.forEach { log ->
            arr.put(
                JSONObject().apply {
                    put("timestamp", log.timestamp)
                    put("actor", log.actor)
                    put("action", log.action)
                    put("category", log.category)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_STAFF_LOGS_JSON, arr.toString())
            .apply()
    }

    fun clearStaffActivityLogs(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_STAFF_LOGS_JSON, "[]")
            .apply()
    }

    // Printer & Billing Hardware
    fun getDefaultPrinterName(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEFAULT_PRINTER_NAME, "") ?: ""

    fun getDefaultPrinterAddress(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEFAULT_PRINTER_ADDRESS, "") ?: ""

    fun setDefaultPrinter(context: Context, name: String, address: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DEFAULT_PRINTER_NAME, name)
            .putString(KEY_DEFAULT_PRINTER_ADDRESS, address)
            .apply()
    }

    fun isAutoPrintEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_PRINT_RECEIPT, false)

    fun setAutoPrintEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AUTO_PRINT_RECEIPT, enabled)
            .apply()
    }

    fun getReceiptCopies(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_RECEIPT_COPIES, 1)

    fun setReceiptCopies(context: Context, copies: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_RECEIPT_COPIES, copies.coerceIn(1, 3))
            .apply()
    }

    fun getReceiptLangMode(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECEIPT_LANG_MODE, "AUTO") ?: "AUTO"

    fun setReceiptLangMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_RECEIPT_LANG_MODE, mode)
            .apply()
    }

    fun getDefaultTaxRate(context: Context): Double =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_DEFAULT_TAX_RATE, 0f).toDouble()

    fun setDefaultTaxRate(context: Context, rate: Double) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_DEFAULT_TAX_RATE, rate.toFloat())
            .apply()
    }

    fun getMaxDiscountPct(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MAX_DISCOUNT_PCT, 10)

    fun setMaxDiscountPct(context: Context, pct: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_MAX_DISCOUNT_PCT, pct.coerceIn(0, 100))
            .apply()
    }

    fun isDeliveryChargeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DELIVERY_CHARGE_ENABLED, true)

    fun setDeliveryChargeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DELIVERY_CHARGE_ENABLED, enabled)
            .apply()
    }

    fun getDeliveryChargePaise(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_DELIVERY_CHARGE_PAISE, 2_000L) // Default Rs 20
            .coerceAtLeast(0L)

    fun setDeliveryChargePaise(context: Context, paise: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_DELIVERY_CHARGE_PAISE, paise.coerceAtLeast(0L))
            .apply()
    }

    fun getFreeDeliveryAbovePaise(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_FREE_DELIVERY_ABOVE_PAISE, 50_000L) // Default Rs 500; 0 = never free
            .coerceAtLeast(0L)

    fun setFreeDeliveryAbovePaise(context: Context, paise: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_FREE_DELIVERY_ABOVE_PAISE, paise.coerceAtLeast(0L))
            .apply()
    }

    fun isOfferWhatsappBillAfterCompletion(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OFFER_WHATSAPP_BILL_AFTER_COMPLETION, true)

    fun setOfferWhatsappBillAfterCompletion(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_OFFER_WHATSAPP_BILL_AFTER_COMPLETION, enabled)
            .apply()
    }

    fun getPrintedSlipAmountPaise(context: Context, orderId: String): Long? {
        val cleanId = orderId.trim()
        if (cleanId.isEmpty()) return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "printed_slip_amount_paise_$cleanId"
        return if (prefs.contains(key)) prefs.getLong(key, -1L).takeIf { it >= 0L } else null
    }

    fun setPrintedSlipAmountPaise(context: Context, orderId: String, amountPaise: Long) {
        val cleanId = orderId.trim()
        if (cleanId.isEmpty() || amountPaise < 0L) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong("printed_slip_amount_paise_$cleanId", amountPaise)
            .apply()
    }

    fun isScannerBeepEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SCANNER_BEEP_ENABLED, true)

    fun setScannerBeepEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SCANNER_BEEP_ENABLED, enabled)
            .apply()
    }

    fun isScannerVibrateEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SCANNER_VIBRATE_ENABLED, true)

    fun setScannerVibrateEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SCANNER_VIBRATE_ENABLED, enabled)
            .apply()
    }

    fun isScannerContinuousModeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SCANNER_CONTINUOUS_MODE, true)

    fun setScannerContinuousModeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SCANNER_CONTINUOUS_MODE, enabled)
            .apply()
    }

    fun isScannerDefaultTorchEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SCANNER_DEFAULT_TORCH, false)

    fun setScannerDefaultTorchEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SCANNER_DEFAULT_TORCH, enabled)
            .apply()
    }

    fun getLastBackupTimestamp(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_BACKUP_TIMESTAMP, 0L)

    fun setLastBackupTimestamp(context: Context, ts: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_BACKUP_TIMESTAMP, ts)
            .apply()
    }

    fun getLastCatalogPublishedTimestamp(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CATALOG_PUBLISHED_TS, 0L)

    fun setLastCatalogPublishedTimestamp(context: Context, ts: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_CATALOG_PUBLISHED_TS, ts)
            .apply()
    }

    // Print Tuning & Hardware Settings
    fun getPrintDarkness(context: Context): com.example.util.ThermalPrintingService.PrintDarkness {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedLevel = prefs.getString(KEY_PRINT_DARKNESS_LEVEL, null)
        if (!savedLevel.isNullOrBlank()) {
            return com.example.util.ThermalPrintingService.PrintDarkness.fromKey(savedLevel)
        }
        // Migrate smoothly from legacy threshold if explicitly saved earlier
        if (prefs.contains(KEY_PRINT_DARKNESS_THRESHOLD)) {
            val legacy = prefs.getInt(KEY_PRINT_DARKNESS_THRESHOLD, 175)
            return com.example.util.ThermalPrintingService.PrintDarkness.fromThreshold(legacy)
        }
        return com.example.util.ThermalPrintingService.PrintDarkness.MEDIUM
    }

    fun setPrintDarkness(
        context: Context,
        darkness: com.example.util.ThermalPrintingService.PrintDarkness
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRINT_DARKNESS_LEVEL, darkness.prefKey)
            .putInt(KEY_PRINT_DARKNESS_THRESHOLD, darkness.threshold)
            .apply()
    }

    fun getPrintDarknessThreshold(context: Context): Int =
        getPrintDarkness(context).threshold

    fun setPrintDarknessThreshold(context: Context, value: Int) {
        val mapped = com.example.util.ThermalPrintingService.PrintDarkness.fromThreshold(value)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PRINT_DARKNESS_THRESHOLD, value.coerceIn(0, 255))
            .putString(KEY_PRINT_DARKNESS_LEVEL, mapped.prefKey)
            .apply()
    }

    fun getPrintSpeedMode(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PRINT_SPEED_MODE, "SLOW") ?: "SLOW"

    fun setPrintSpeedMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRINT_SPEED_MODE, mode)
            .apply()
    }

    fun getReceiptFontSizeMode(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECEIPT_FONT_SIZE_MODE, "LARGE") ?: "LARGE"

    fun setReceiptFontSizeMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_RECEIPT_FONT_SIZE_MODE, mode)
            .apply()
    }

    fun getPaperFeedLines(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PAPER_FEED_LINES, 4)

    fun setPaperFeedLines(context: Context, lines: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PAPER_FEED_LINES, lines.coerceIn(0, 8))
            .apply()
    }

    fun getPaperFeedMm(context: Context): Int {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PAPER_FEED_MM, com.example.util.ThermalPrintingService.DEFAULT_FOOTER_FEED_MM)
        return com.example.util.ThermalPrintingService.normalizeFeedMm(raw)
    }

    fun setPaperFeedMm(context: Context, mm: Int) {
        val normalized = com.example.util.ThermalPrintingService.normalizeFeedMm(mm)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PAPER_FEED_MM, normalized)
            .apply()
    }

    fun getPaperFeedCommandMode(context: Context): com.example.util.ThermalPrintingService.PaperFeedCommandMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isExplicitV2 = prefs.getBoolean(KEY_PAPER_FEED_MODE_V2_EXPLICIT, false)
        val raw = prefs.getString(KEY_PAPER_FEED_COMMAND_MODE, null)
        if (!isExplicitV2 && (
                raw.isNullOrBlank() ||
                    raw.equals(
                        com.example.util.ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS.prefKey,
                        ignoreCase = true
                    )
                )
        ) {
            return com.example.util.ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF
        }
        return com.example.util.ThermalPrintingService.PaperFeedCommandMode.fromKey(raw)
    }

    fun setPaperFeedCommandMode(
        context: Context,
        mode: com.example.util.ThermalPrintingService.PaperFeedCommandMode,
        explicit: Boolean = true
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PAPER_FEED_COMMAND_MODE, mode.prefKey)
            .apply {
                if (explicit) putBoolean(KEY_PAPER_FEED_MODE_V2_EXPLICIT, true)
            }
            .apply()
    }

    fun isNativeBoldModeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NATIVE_BOLD_MODE, true)

    fun setNativeBoldModeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_NATIVE_BOLD_MODE, enabled)
            .apply()
    }

    fun isDilation3x3Enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DILATION_3X3_ENABLED, true)

    fun setDilation3x3Enabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DILATION_3X3_ENABLED, enabled)
            .apply()
    }

    fun getScannerCameraLens(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SCANNER_CAMERA_LENS, "BACK") ?: "BACK"

    fun setScannerCameraLens(context: Context, lens: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_SCANNER_CAMERA_LENS, lens)
            .apply()
    }

    fun isPrintDynamicUpiQrEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRINT_DYNAMIC_UPI_QR, true)

    fun setPrintDynamicUpiQrEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PRINT_DYNAMIC_UPI_QR, enabled)
            .apply()
    }

    fun getPdfReceiptFormat(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PDF_RECEIPT_FORMAT, "THERMAL_58MM") ?: "THERMAL_58MM"

    fun setPdfReceiptFormat(context: Context, format: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PDF_RECEIPT_FORMAT, format)
            .apply()
    }

    fun getBillReceiptLang(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BILL_RECEIPT_LANG, "BN") ?: "BN"

    fun isReceiptBengali(context: Context): Boolean =
        !getBillReceiptLang(context).equals("EN", ignoreCase = true)

    fun setBillReceiptLang(context: Context, lang: String) {
        val normalized = if (lang.equals("EN", ignoreCase = true)) "EN" else "BN"
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_BILL_RECEIPT_LANG, normalized)
            .apply()
    }

    fun getSmsNotificationLang(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SMS_NOTIFICATION_LANG, "BN") ?: "BN"

    fun setSmsNotificationLang(context: Context, lang: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_SMS_NOTIFICATION_LANG, lang)
            .apply()
    }

    fun getKhataCalcMode(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_KHATA_CALC_MODE, "COMPOUNDING") ?: "COMPOUNDING"

    fun setKhataCalcMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_KHATA_CALC_MODE, mode)
            .apply()
    }

    fun isAskSendSmsAfterKhataChangeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_SEND_KHATA_SMS, true)

    fun setAskSendSmsAfterKhataChangeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AUTO_SEND_KHATA_SMS, enabled)
            .apply()
    }

    fun isAutoSendKhataSmsEnabled(context: Context): Boolean =
        isAskSendSmsAfterKhataChangeEnabled(context)

    fun setAutoSendKhataSmsEnabled(context: Context, enabled: Boolean) {
        setAskSendSmsAfterKhataChangeEnabled(context, enabled)
    }

    fun isShortKhataSmsEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHORT_KHATA_SMS, true)

    fun setShortKhataSmsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SHORT_KHATA_SMS, enabled)
            .apply()
    }

    fun getPreferredSmsSubscriptionId(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PREFERRED_SMS_SUB_ID, -1)

    fun setPreferredSmsSubscriptionId(context: Context, subId: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PREFERRED_SMS_SUB_ID, subId)
            .apply()
    }

    fun isSmsPermissionPromptShown(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SMS_PERM_PROMPT_SHOWN, false)

    fun setSmsPermissionPromptShown(context: Context, shown: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SMS_PERM_PROMPT_SHOWN, shown)
            .apply()
    }

    fun isMiuiSmsTipDismissed(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MIUI_SMS_TIP_DISMISSED, false)

    fun setMiuiSmsTipDismissed(context: Context, dismissed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_MIUI_SMS_TIP_DISMISSED, dismissed)
            .apply()
    }

    fun isCustomerSmsDisabled(context: Context, customerId: String): Boolean {
        val cleanId = customerId.trim()
        if (cleanId.isEmpty()) return false
        return getStringSetFromJson(context, KEY_SMS_DISABLED_CUSTOMERS_JSON).contains(cleanId)
    }

    fun setCustomerSmsDisabled(context: Context, customerId: String, disabled: Boolean) {
        val cleanId = customerId.trim()
        if (cleanId.isEmpty()) return
        val current = getStringSetFromJson(context, KEY_SMS_DISABLED_CUSTOMERS_JSON).toMutableSet()
        if (disabled) {
            current.add(cleanId)
        } else {
            current.remove(cleanId)
        }
        saveStringSetToJson(context, KEY_SMS_DISABLED_CUSTOMERS_JSON, current)
    }

    fun hasEntrySmsBeenDispatched(context: Context, entryId: String): Boolean {
        val cleanId = entryId.trim()
        if (cleanId.isEmpty()) return false
        return getStringSetFromJson(context, KEY_DISPATCHED_SMS_ENTRIES_JSON).contains(cleanId)
    }

    fun markEntrySmsDispatched(context: Context, entryId: String) {
        val cleanId = entryId.trim()
        if (cleanId.isEmpty()) return
        val current = getStringSetFromJson(context, KEY_DISPATCHED_SMS_ENTRIES_JSON).toMutableList()
        if (!current.contains(cleanId)) {
            current.add(cleanId)
            // Keep bounded to the most recent 1000 entry IDs
            val trimmed = if (current.size > 1000) current.takeLast(1000) else current
            val arr = JSONArray()
            trimmed.forEach { arr.put(it) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_DISPATCHED_SMS_ENTRIES_JSON, arr.toString())
                .apply()
        }
    }

    fun unmarkEntrySmsDispatched(context: Context, entryId: String) {
        val cleanId = entryId.trim()
        if (cleanId.isEmpty()) return
        val current = getStringSetFromJson(context, KEY_DISPATCHED_SMS_ENTRIES_JSON).toMutableSet()
        if (current.remove(cleanId)) {
            saveStringSetToJson(context, KEY_DISPATCHED_SMS_ENTRIES_JSON, current)
        }
    }

    private fun getStringSetFromJson(context: Context, key: String): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun saveStringSetToJson(context: Context, key: String, values: Set<String>) {
        val arr = JSONArray()
        values.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(key, arr.toString())
            .apply()
    }

    fun isCostPriceProfitProtectionEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COST_PRICE_PROFIT_PROTECTION, true)

    fun setCostPriceProfitProtectionEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_COST_PRICE_PROFIT_PROTECTION, enabled)
            .apply()
    }

    fun getBackupAccountEmail(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BACKUP_ACCOUNT_EMAIL, "") ?: ""

    fun setBackupAccountEmail(context: Context, email: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_BACKUP_ACCOUNT_EMAIL, email.trim())
            .apply()
    }

    fun getDriveFolderName(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DRIVE_FOLDER_NAME, "Amar Dukan Backups")
            ?.ifBlank { "Amar Dukan Backups" } ?: "Amar Dukan Backups"

    fun setDriveFolderName(context: Context, folderName: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DRIVE_FOLDER_NAME, folderName.trim().ifBlank { "Amar Dukan Backups" })
            .apply()
    }

    fun getLastFullReconciliationTimestamp(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_FULL_RECONCILIATION_TS, 0L)

    fun setLastFullReconciliationTimestamp(context: Context, ts: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_FULL_RECONCILIATION_TS, ts)
            .apply()
    }

    fun getPinLockoutStatus(context: Context): Pair<Int, Long> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val attempts = prefs.getInt(KEY_FAILED_PIN_ATTEMPTS, 0)
        val lockoutUntil = prefs.getLong(KEY_PIN_LOCKOUT_UNTIL, 0L)
        if (lockoutUntil > 0L && System.currentTimeMillis() >= lockoutUntil) {
            prefs.edit().putLong(KEY_PIN_LOCKOUT_UNTIL, 0L).apply()
            return attempts to 0L
        }
        return attempts to lockoutUntil
    }

    fun savePinLockoutStatus(context: Context, failedAttempts: Int, lockoutUntilMs: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_FAILED_PIN_ATTEMPTS, failedAttempts.coerceAtLeast(0))
            .putLong(KEY_PIN_LOCKOUT_UNTIL, lockoutUntilMs.coerceAtLeast(0L))
            .apply()
    }

    fun resetAdminLockouts(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_FAILED_PIN_ATTEMPTS, 0)
            .putLong(KEY_PIN_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    // App Theme & Brand Color Theme
    fun getAppThemeMode(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_THEME_MODE, "LIGHT") ?: "LIGHT"

    fun setAppThemeMode(context: Context, mode: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_APP_THEME_MODE, mode)
            .apply()
    }

    fun getBrandColorTheme(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BRAND_COLOR_THEME, "SLEEK_CHARCOAL_GOLD") ?: "SLEEK_CHARCOAL_GOLD"

    fun setBrandColorTheme(context: Context, brandId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_BRAND_COLOR_THEME, brandId)
            .apply()
    }

    // Home Screen Widget Studio Preferences
    fun getWidgetThemeId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WIDGET_THEME_ID, "ROYAL_CRIMSON") ?: "ROYAL_CRIMSON"

    fun setWidgetThemeId(context: Context, themeId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_WIDGET_THEME_ID, themeId)
            .apply()
    }

    fun getWidgetDailyGoal(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_WIDGET_DAILY_GOAL, 5000)

    fun setWidgetDailyGoal(context: Context, goal: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_WIDGET_DAILY_GOAL, goal.coerceAtLeast(100))
            .apply()
    }

    fun isWidgetShowProfitEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WIDGET_SHOW_PROFIT, true)

    fun setWidgetShowProfitEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_WIDGET_SHOW_PROFIT, enabled)
            .apply()
    }

    fun isWidgetShowLowStockEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WIDGET_SHOW_LOW_STOCK, true)

    fun setWidgetShowLowStockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_WIDGET_SHOW_LOW_STOCK, enabled)
            .apply()
    }

    fun isWidgetShowGoalBarEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WIDGET_SHOW_GOAL_BAR, true)

    fun setWidgetShowGoalBarEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_WIDGET_SHOW_GOAL_BAR, enabled)
            .apply()
    }

    fun isWidgetPrivacyHidden(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WIDGET_PRIVACY_HIDDEN, false)

    fun setWidgetPrivacyHidden(context: Context, hidden: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_WIDGET_PRIVACY_HIDDEN, hidden)
            .apply()
    }

    private const val KEY_AI_ADVISOR_REV_PREFIX = "ai_advisor_rev_"
    private const val KEY_AI_ADVISOR_PROFIT_PREFIX = "ai_advisor_profit_"
    private const val KEY_AI_ADVISOR_MARGIN_PREFIX = "ai_advisor_margin_"
    private const val KEY_AI_ADVISOR_BILLS_PREFIX = "ai_advisor_bills_"
    private const val KEY_AI_ADVISOR_LAST_REV = "ai_advisor_last_rev"
    private const val KEY_AI_ADVISOR_LAST_PROFIT = "ai_advisor_last_profit"
    private const val KEY_AI_ADVISOR_LAST_MARGIN = "ai_advisor_last_margin"
    private const val KEY_AI_ADVISOR_LAST_BILLS = "ai_advisor_last_bills"
    private const val KEY_AI_ADVISOR_ZERO_REV_CLEANUP_DONE_V1 = "ai_advisor_zero_rev_cleanup_done_v1"

    /**
     * One-time cleanup: removes any saved AI advice whose stats snapshot is missing
     * or has zero revenue so stale/empty advice generated while stats were loading
     * is never shown again.
     */
    fun cleanupInvalidZeroRevenueAiAnalysesOnce(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_AI_ADVISOR_ZERO_REV_CLEANUP_DONE_V1, false)) return

        val editor = prefs.edit()
        val periodKeys = prefs.all.keys
            .filter { it.startsWith(KEY_AI_ADVISOR_TEXT_PREFIX) }
            .map { it.removePrefix(KEY_AI_ADVISOR_TEXT_PREFIX) }

        for (periodKey in periodKeys) {
            val revKey = "$KEY_AI_ADVISOR_REV_PREFIX$periodKey"
            val hasSnap = prefs.contains(revKey)
            val savedRev = if (hasSnap) prefs.getFloat(revKey, 0f).toDouble() else 0.0
            if (!hasSnap || savedRev <= 0.0) {
                editor.remove("$KEY_AI_ADVISOR_TEXT_PREFIX$periodKey")
                editor.remove("$KEY_AI_ADVISOR_TS_PREFIX$periodKey")
                editor.remove(revKey)
                editor.remove("$KEY_AI_ADVISOR_PROFIT_PREFIX$periodKey")
                editor.remove("$KEY_AI_ADVISOR_MARGIN_PREFIX$periodKey")
                editor.remove("$KEY_AI_ADVISOR_BILLS_PREFIX$periodKey")
            }
        }

        val hasLastSnap = prefs.contains(KEY_AI_ADVISOR_LAST_REV)
        val lastRev = if (hasLastSnap) prefs.getFloat(KEY_AI_ADVISOR_LAST_REV, 0f).toDouble() else 0.0
        if (!hasLastSnap || lastRev <= 0.0) {
            editor.remove(KEY_AI_ADVISOR_LAST_TEXT)
            editor.remove(KEY_AI_ADVISOR_LAST_TS)
            editor.remove(KEY_AI_ADVISOR_LAST_REV)
            editor.remove(KEY_AI_ADVISOR_LAST_PROFIT)
            editor.remove(KEY_AI_ADVISOR_LAST_MARGIN)
            editor.remove(KEY_AI_ADVISOR_LAST_BILLS)
        }

        editor.putBoolean(KEY_AI_ADVISOR_ZERO_REV_CLEANUP_DONE_V1, true)
        editor.apply()
    }

    fun getSavedAiAnalysis(context: Context, periodKey: String): SavedAiAnalysis? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val text = prefs.getString("$KEY_AI_ADVISOR_TEXT_PREFIX$periodKey", null)
        val ts = prefs.getLong("$KEY_AI_ADVISOR_TS_PREFIX$periodKey", 0L)
        if (text.isNullOrBlank()) return null
        val revKey = "$KEY_AI_ADVISOR_REV_PREFIX$periodKey"
        val hasSnap = prefs.contains(revKey)
        return SavedAiAnalysis(
            adviceText = text,
            generatedAtMillis = ts,
            snapshotRevenue = if (hasSnap) prefs.getFloat(revKey, 0f).toDouble() else 0.0,
            snapshotProfit = if (hasSnap) prefs.getFloat("$KEY_AI_ADVISOR_PROFIT_PREFIX$periodKey", 0f).toDouble() else 0.0,
            snapshotMargin = if (hasSnap) prefs.getFloat("$KEY_AI_ADVISOR_MARGIN_PREFIX$periodKey", 0f).toDouble() else 0.0,
            snapshotBillCount = if (hasSnap) prefs.getInt("$KEY_AI_ADVISOR_BILLS_PREFIX$periodKey", 0) else 0,
            hasSnapshot = hasSnap
        )
    }

    fun getLastSavedAiAnalysis(context: Context): SavedAiAnalysis? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val text = prefs.getString(KEY_AI_ADVISOR_LAST_TEXT, null)
        val ts = prefs.getLong(KEY_AI_ADVISOR_LAST_TS, 0L)
        if (!text.isNullOrBlank()) {
            val hasSnap = prefs.contains(KEY_AI_ADVISOR_LAST_REV)
            return SavedAiAnalysis(
                adviceText = text,
                generatedAtMillis = ts,
                snapshotRevenue = if (hasSnap) prefs.getFloat(KEY_AI_ADVISOR_LAST_REV, 0f).toDouble() else 0.0,
                snapshotProfit = if (hasSnap) prefs.getFloat(KEY_AI_ADVISOR_LAST_PROFIT, 0f).toDouble() else 0.0,
                snapshotMargin = if (hasSnap) prefs.getFloat(KEY_AI_ADVISOR_LAST_MARGIN, 0f).toDouble() else 0.0,
                snapshotBillCount = if (hasSnap) prefs.getInt(KEY_AI_ADVISOR_LAST_BILLS, 0) else 0,
                hasSnapshot = hasSnap
            )
        }
        // Fallback: scan existing per-period keys for any previously saved advice
        val best = prefs.all.entries
            .filter { it.key.startsWith(KEY_AI_ADVISOR_TEXT_PREFIX) && it.value is String && (it.value as String).isNotBlank() }
            .map { entry ->
                val periodKey = entry.key.removePrefix(KEY_AI_ADVISOR_TEXT_PREFIX)
                val revKey = "$KEY_AI_ADVISOR_REV_PREFIX$periodKey"
                val hasSnap = prefs.contains(revKey)
                SavedAiAnalysis(
                    adviceText = entry.value as String,
                    generatedAtMillis = prefs.getLong("$KEY_AI_ADVISOR_TS_PREFIX$periodKey", 0L),
                    snapshotRevenue = if (hasSnap) prefs.getFloat(revKey, 0f).toDouble() else 0.0,
                    snapshotProfit = if (hasSnap) prefs.getFloat("$KEY_AI_ADVISOR_PROFIT_PREFIX$periodKey", 0f).toDouble() else 0.0,
                    snapshotMargin = if (hasSnap) prefs.getFloat("$KEY_AI_ADVISOR_MARGIN_PREFIX$periodKey", 0f).toDouble() else 0.0,
                    snapshotBillCount = if (hasSnap) prefs.getInt("$KEY_AI_ADVISOR_BILLS_PREFIX$periodKey", 0) else 0,
                    hasSnapshot = hasSnap
                )
            }
            .maxByOrNull { it.generatedAtMillis }
        return best
    }

    fun saveAiAnalysis(
        context: Context,
        periodKey: String,
        adviceText: String,
        generatedAtMillis: Long,
        snapshotRevenue: Double = 0.0,
        snapshotProfit: Double = 0.0,
        snapshotMargin: Double = 0.0,
        snapshotBillCount: Int = 0
    ) {
        if (adviceText.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("$KEY_AI_ADVISOR_TEXT_PREFIX$periodKey", adviceText)
            .putLong("$KEY_AI_ADVISOR_TS_PREFIX$periodKey", generatedAtMillis)
            .putFloat("$KEY_AI_ADVISOR_REV_PREFIX$periodKey", snapshotRevenue.toFloat())
            .putFloat("$KEY_AI_ADVISOR_PROFIT_PREFIX$periodKey", snapshotProfit.toFloat())
            .putFloat("$KEY_AI_ADVISOR_MARGIN_PREFIX$periodKey", snapshotMargin.toFloat())
            .putInt("$KEY_AI_ADVISOR_BILLS_PREFIX$periodKey", snapshotBillCount)
            .putString(KEY_AI_ADVISOR_LAST_TEXT, adviceText)
            .putLong(KEY_AI_ADVISOR_LAST_TS, generatedAtMillis)
            .putFloat(KEY_AI_ADVISOR_LAST_REV, snapshotRevenue.toFloat())
            .putFloat(KEY_AI_ADVISOR_LAST_PROFIT, snapshotProfit.toFloat())
            .putFloat(KEY_AI_ADVISOR_LAST_MARGIN, snapshotMargin.toFloat())
            .putInt(KEY_AI_ADVISOR_LAST_BILLS, snapshotBillCount)
            .apply()
    }

    fun getDeletedSaleIds(context: Context): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DELETED_SALE_IDS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "").trim()
                    if (id.isNotBlank()) add(id)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun addDeletedSaleId(context: Context, saleId: String) {
        val clean = saleId.trim()
        if (clean.isBlank()) return
        val existing = getDeletedSaleIds(context).toMutableList()
        existing.remove(clean)
        existing.add(0, clean)
        val trimmed = existing.take(250)
        val arr = JSONArray().apply {
            trimmed.forEach { put(it) }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DELETED_SALE_IDS, arr.toString())
            .apply()
    }

    fun getDeletedReturnIds(context: Context): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DELETED_RETURN_IDS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "").trim()
                    if (id.isNotBlank()) add(id)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun addDeletedReturnId(context: Context, returnId: String) {
        val clean = returnId.trim()
        if (clean.isBlank()) return
        val existing = getDeletedReturnIds(context).toMutableList()
        existing.remove(clean)
        existing.add(0, clean)
        val trimmed = existing.take(250)
        val arr = JSONArray().apply {
            trimmed.forEach { put(it) }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DELETED_RETURN_IDS, arr.toString())
            .apply()
    }

    fun getDeletedProductIds(context: Context): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DELETED_PRODUCT_IDS, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "").trim()
                    if (id.isNotBlank()) add(id)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun addDeletedProductId(context: Context, productId: String) {
        val clean = productId.trim()
        if (clean.isBlank()) return
        val existing = getDeletedProductIds(context).toMutableList()
        existing.remove(clean)
        existing.add(0, clean)
        val trimmed = existing.take(250)
        val arr = JSONArray().apply {
            trimmed.forEach { put(it) }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DELETED_PRODUCT_IDS, arr.toString())
            .apply()
    }

    fun removeDeletedProductId(context: Context, productId: String) {
        val clean = productId.trim()
        if (clean.isBlank()) return
        val existing = getDeletedProductIds(context).toMutableList()
        if (!existing.remove(clean)) return
        val arr = JSONArray().apply {
            existing.forEach { put(it) }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DELETED_PRODUCT_IDS, arr.toString())
            .apply()
    }

    fun getOrCreateDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrBlank()) return existing
        val generated = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun getDeviceDisplayName(): String {
        val manufacturer = android.os.Build.MANUFACTURER.orEmpty().trim()
        val model = android.os.Build.MODEL.orEmpty().trim()
        val raw = when {
            model.isBlank() && manufacturer.isBlank() -> "Android Device"
            model.startsWith(manufacturer, ignoreCase = true) -> model
            manufacturer.isBlank() -> model
            else -> "$manufacturer $model"
        }
        return raw.replace(Regex("\\s+"), " ")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            .take(80)
            .ifBlank { "Android Device" }
    }

    fun getDeletedHeldSaleIds(context: Context): Set<String> =
        readStringSetPref(context, KEY_DELETED_HELD_SALE_IDS)

    fun addDeletedHeldSaleId(context: Context, saleId: String) {
        addToStringSetPref(context, KEY_DELETED_HELD_SALE_IDS, saleId, maxEntries = 250)
    }

    fun removeDeletedHeldSaleId(context: Context, saleId: String) {
        removeFromStringSetPref(context, KEY_DELETED_HELD_SALE_IDS, saleId)
    }

    fun getPendingHeldDeleteIds(context: Context): Set<String> =
        readStringSetPref(context, KEY_PENDING_HELD_DELETE_IDS)

    fun addPendingHeldDeleteId(context: Context, saleId: String) {
        addToStringSetPref(context, KEY_PENDING_HELD_DELETE_IDS, saleId, maxEntries = 250)
    }

    fun removePendingHeldDeleteId(context: Context, saleId: String) {
        removeFromStringSetPref(context, KEY_PENDING_HELD_DELETE_IDS, saleId)
    }

    fun getPendingSaleDeleteIds(context: Context): Set<String> =
        readStringSetPref(context, KEY_PENDING_SALE_DELETE_IDS)

    fun addPendingSaleDeleteId(context: Context, saleId: String) {
        addToStringSetPref(context, KEY_PENDING_SALE_DELETE_IDS, saleId, maxEntries = 250)
    }

    fun removePendingSaleDeleteId(context: Context, saleId: String) {
        removeFromStringSetPref(context, KEY_PENDING_SALE_DELETE_IDS, saleId)
    }

    fun isHeldBillsMigrationDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HELD_BILLS_MIGRATED_V1, false)

    fun setHeldBillsMigrationDone(context: Context, done: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_HELD_BILLS_MIGRATED_V1, done)
            .apply()
    }

    fun isPurchaseItemsEmbedMigrationDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PURCHASE_ITEMS_EMBED_MIGRATED_V1, false)

    fun setPurchaseItemsEmbedMigrationDone(context: Context, done: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PURCHASE_ITEMS_EMBED_MIGRATED_V1, done)
            .apply()
    }

    private fun readStringSetPref(context: Context, key: String): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "").trim()
                    if (id.isNotBlank()) add(id)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun addToStringSetPref(context: Context, key: String, itemId: String, maxEntries: Int) {
        val clean = itemId.trim()
        if (clean.isBlank()) return
        val existing = readStringSetPref(context, key).toMutableList()
        existing.remove(clean)
        existing.add(0, clean)
        val trimmed = existing.take(maxEntries)
        val arr = JSONArray().apply { trimmed.forEach { put(it) } }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(key, arr.toString())
            .apply()
    }

    private fun removeFromStringSetPref(context: Context, key: String, itemId: String) {
        val clean = itemId.trim()
        if (clean.isBlank()) return
        val existing = readStringSetPref(context, key).toMutableList()
        if (!existing.remove(clean)) return
        val arr = JSONArray().apply { existing.forEach { put(it) } }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(key, arr.toString())
            .apply()
    }

    /**
     * Clears transient business/sync caches (tombstones, last publish/reconcile timestamps,
     * last scanned barcode, and cached AI advisor reports) during a full store data wipe,
     * while preserving store profile, Owner PIN, staff settings, hardware/printer setup,
     * theme/language, and backup destination preferences.
     */
    fun clearOperationalBusinessCaches(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        editor.remove(KEY_DELETED_SALE_IDS)
        editor.remove(KEY_PENDING_SALE_DELETE_IDS)
        editor.remove(KEY_DELETED_RETURN_IDS)
        editor.remove(KEY_DELETED_PRODUCT_IDS)
        editor.remove(KEY_DELETED_HELD_SALE_IDS)
        editor.remove(KEY_PENDING_HELD_DELETE_IDS)
        editor.remove(KEY_HELD_BILLS_MIGRATED_V1)
        editor.remove(KEY_LAST_CATALOG_PUBLISHED_TS)
        editor.remove(KEY_LAST_FULL_RECONCILIATION_TS)
        editor.remove(KEY_LAST_SCANNED_BARCODE)
        editor.remove(KEY_KHATA_ITEMS_BACKFILL_DONE_IDS)
        editor.remove(KEY_KHATA_ITEMS_BACKFILL_LAST_RUN_TS)
        editor.remove(KEY_KHATA_ITEMS_BACKFILL_LAST_WRITES)
        editor.remove(KEY_KHATA_ITEMS_BACKFILL_LAST_ENTRIES)
        editor.remove(KEY_LAST_GALLA_RETAINED_FLOAT)
        prefs.all.keys
            .filter {
                it.startsWith(KEY_AI_ADVISOR_TEXT_PREFIX) ||
                    it.startsWith(KEY_AI_ADVISOR_TS_PREFIX) ||
                    it.startsWith(KEY_AI_ADVISOR_REV_PREFIX) ||
                    it.startsWith(KEY_AI_ADVISOR_PROFIT_PREFIX) ||
                    it.startsWith(KEY_AI_ADVISOR_MARGIN_PREFIX) ||
                    it.startsWith(KEY_AI_ADVISOR_BILLS_PREFIX) ||
                    it == KEY_AI_ADVISOR_LAST_TEXT ||
                    it == KEY_AI_ADVISOR_LAST_TS ||
                    it == KEY_AI_ADVISOR_LAST_REV ||
                    it == KEY_AI_ADVISOR_LAST_PROFIT ||
                    it == KEY_AI_ADVISOR_LAST_MARGIN ||
                    it == KEY_AI_ADVISOR_LAST_BILLS
            }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    /**
     * Records the active Firestore database binding and triggers a zero-data-loss migration state
     * when switching to `(default)` from a named database without deleting any Room or business caches.
     */
    fun ensureActiveDatabaseBinding(context: Context, activeDatabaseId: String): Boolean {
        val normalized = com.example.data.firestore.FirestoreProvider.normalizeDatabaseId(activeDatabaseId)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = prefs.getString(KEY_ACTIVE_FIRESTORE_DATABASE_ID, null)
        if (previous == normalized) return false
        val editor = prefs.edit()
            .putString(KEY_ACTIVE_FIRESTORE_DATABASE_ID, normalized)
            .remove(KEY_LAST_FULL_RECONCILIATION_TS)
        if (normalized == com.example.data.firestore.FirestoreProvider.DEFAULT_DATABASE_ID &&
            previous != null &&
            previous != normalized &&
            !prefs.getBoolean(KEY_DEFAULT_DB_MIGRATION_COMPLETED, false)
        ) {
            editor.putBoolean(KEY_DEFAULT_DB_MIGRATION_PENDING, true)
            editor.putBoolean(KEY_DEFAULT_DB_MIGRATION_PREPARED, false)
            editor.putBoolean(KEY_DEFAULT_DB_MIGRATION_USER_STARTED, false)
            editor.putBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_TESTED, false)
            editor.putBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_PASSED, false)
            editor.putBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_BILLING, false)
            editor.remove(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_MESSAGE)
            editor.putLong(KEY_DEFAULT_DB_SWITCHED_AT_MS, System.currentTimeMillis())
            editor.putBoolean(KEY_DEFAULT_DB_MIGRATION_CASH_RECONCILED, false)
        }
        editor.commit()
        return true
    }

    fun getActiveFirestoreDatabaseId(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_FIRESTORE_DATABASE_ID, null)

    fun isDefaultDbMigrationPending(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_PENDING, false)

    fun setDefaultDbMigrationPending(context: Context, pending: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_PENDING, pending)
            .commit()
    }

    fun isDefaultDbMigrationPrepared(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_PREPARED, false)

    fun setDefaultDbMigrationPrepared(context: Context, prepared: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_PREPARED, prepared)
            .commit()
    }

    fun isDefaultDbMigrationCompleted(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_COMPLETED, false)

    fun setDefaultDbMigrationCompleted(context: Context, completed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_COMPLETED, completed)
            .commit()
    }

    fun isDefaultDbMigrationCompletionPublished(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_COMPLETED_PUBLISHED, false)

    fun setDefaultDbMigrationCompletionPublished(context: Context, published: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_COMPLETED_PUBLISHED, published)
            .commit()
    }

    fun isDefaultDbMigrationUserStarted(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_USER_STARTED, false)

    fun setDefaultDbMigrationUserStarted(context: Context, started: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_USER_STARTED, started)
            .commit()
    }

    fun getDefaultDbSwitchedAtMs(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_DEFAULT_DB_SWITCHED_AT_MS, 0L)

    fun setDefaultDbSwitchedAtMsIfAbsent(context: Context, timestampMs: Long = System.currentTimeMillis()) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_DEFAULT_DB_SWITCHED_AT_MS, 0L) <= 0L) {
            prefs.edit().putLong(KEY_DEFAULT_DB_SWITCHED_AT_MS, timestampMs).commit()
        }
    }

    fun isDefaultDbPreflightTested(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_TESTED, false)

    fun isDefaultDbPreflightPassed(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_PASSED, false)

    fun isDefaultDbPreflightBillingBlocked(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_BILLING, false)

    fun getDefaultDbPreflightMessage(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_MESSAGE, null)

    fun setDefaultDbPreflightOutcome(
        context: Context,
        tested: Boolean,
        passed: Boolean,
        billingBlocked: Boolean,
        message: String?
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_TESTED, tested)
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_PASSED, passed)
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_BILLING, billingBlocked)
            .apply {
                if (message.isNullOrBlank()) remove(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_MESSAGE)
                else putString(KEY_DEFAULT_DB_MIGRATION_PREFLIGHT_MESSAGE, message)
            }
            .commit()
    }

    fun getDefaultDbMigrationTotal(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_DEFAULT_DB_MIGRATION_TOTAL, 0)
            .coerceAtLeast(0)

    fun setDefaultDbMigrationTotal(context: Context, total: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_DEFAULT_DB_MIGRATION_TOTAL, total.coerceAtLeast(0))
            .commit()
    }

    fun isDefaultDbMigrationCashReconciled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_DB_MIGRATION_CASH_RECONCILED, false)

    fun setDefaultDbMigrationCashReconciled(context: Context, reconciled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DEFAULT_DB_MIGRATION_CASH_RECONCILED, reconciled)
            .commit()
    }

    fun isStoreSettingsPendingSync(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_STORE_SETTINGS_PENDING_SYNC, false)

    fun setStoreSettingsPendingSync(context: Context, pending: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_STORE_SETTINGS_PENDING_SYNC, pending)
            .commit()
    }

    fun isVoiceAliasesPendingSync(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_ALIASES_PENDING_SYNC, false)

    fun setVoiceAliasesPendingSync(context: Context, pending: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VOICE_ALIASES_PENDING_SYNC, pending)
            .commit()
    }

    fun getLastAppliedDataWipeEpoch(
        context: Context,
        databaseId: String = com.example.data.firestore.FirestoreProvider.resolveDatabaseId(context)
    ): Long {
        val key = com.example.data.firestore.FirestoreProvider.wipeEpochPrefsKey(databaseId)
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(key, 0L)
    }

    fun setLastAppliedDataWipeEpoch(
        context: Context,
        epoch: Long,
        databaseId: String = com.example.data.firestore.FirestoreProvider.resolveDatabaseId(context)
    ) {
        val key = com.example.data.firestore.FirestoreProvider.wipeEpochPrefsKey(databaseId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong(key, epoch.coerceAtLeast(0L))
            .commit()
    }

    fun getProductCategories(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PRODUCT_CATEGORIES_JSON, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val parsed = (0 until arr.length()).mapNotNull { i ->
                arr.optString(i, "").trim().takeIf { it.isNotEmpty() }
            }
            com.example.util.CategoryPolicy.deduplicateCaseInsensitive(parsed)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun isCategoriesCustomized(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_CATEGORIES_CUSTOMIZED, false)

    fun isCategoriesPendingSync(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_CATEGORIES_PENDING_SYNC, false)

    fun setCategoriesPendingSync(context: Context, pending: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_CATEGORIES_PENDING_SYNC, pending)
            .apply()
    }

    fun saveProductCategories(
        context: Context,
        categories: List<String>,
        customized: Boolean
    ) {
        val normalized = com.example.util.CategoryPolicy.deduplicateCaseInsensitive(categories)
        val arr = JSONArray().apply {
            normalized.forEach { put(it) }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRODUCT_CATEGORIES_JSON, arr.toString())
            .putBoolean(KEY_CATEGORIES_CUSTOMIZED, customized)
            .apply()
    }

    fun formatTimestamp(ts: Long): String {
        if (ts <= 0L) return "Never"
        return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH).format(Date(ts))
            .replace("AM", "am")
            .replace("PM", "pm")
    }

    fun formatShortTimestamp(ts: Long): String {
        if (ts <= 0L) return ""
        return SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(ts))
            .replace("AM", "am")
            .replace("PM", "pm")
    }

    fun formatTimeHHmm(ts: Long): String {
        if (ts <= 0L) return ""
        return SimpleDateFormat("HH:mm", Locale.ENGLISH).format(Date(ts))
    }

    fun getBackfilledKhataItemEntryIds(context: Context): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_KHATA_ITEMS_BACKFILL_DONE_IDS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val set = LinkedHashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "").trim()
                if (id.isNotEmpty()) set.add(id)
            }
            set
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun recordKhataItemsBackfillBatch(
        context: Context,
        newlyCompletedEntryIds: Collection<String>,
        writesInBatch: Int,
        entriesInBatch: Int,
        runAtMs: Long = System.currentTimeMillis()
    ): Set<String> {
        val merged = getBackfilledKhataItemEntryIds(context).toMutableSet()
        newlyCompletedEntryIds.forEach { id ->
            val clean = id.trim()
            if (clean.isNotEmpty()) merged.add(clean)
        }
        val arr = JSONArray().apply { merged.forEach { put(it) } }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_KHATA_ITEMS_BACKFILL_DONE_IDS, arr.toString())
            .putLong(KEY_KHATA_ITEMS_BACKFILL_LAST_RUN_TS, runAtMs)
            .putInt(KEY_KHATA_ITEMS_BACKFILL_LAST_WRITES, writesInBatch.coerceAtLeast(0))
            .putInt(KEY_KHATA_ITEMS_BACKFILL_LAST_ENTRIES, entriesInBatch.coerceAtLeast(0))
            .apply()
        return merged
    }

    fun getKhataItemsBackfillLastStats(context: Context): Triple<Long, Int, Int> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return Triple(
            prefs.getLong(KEY_KHATA_ITEMS_BACKFILL_LAST_RUN_TS, 0L),
            prefs.getInt(KEY_KHATA_ITEMS_BACKFILL_LAST_WRITES, 0),
            prefs.getInt(KEY_KHATA_ITEMS_BACKFILL_LAST_ENTRIES, 0)
        )
    }

    fun clearKhataItemsBackfillProgress(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_KHATA_ITEMS_BACKFILL_DONE_IDS)
            .remove(KEY_KHATA_ITEMS_BACKFILL_LAST_RUN_TS)
            .remove(KEY_KHATA_ITEMS_BACKFILL_LAST_WRITES)
            .remove(KEY_KHATA_ITEMS_BACKFILL_LAST_ENTRIES)
            .apply()
    }

    fun getDefaultPosRoundOffMode(context: Context): com.example.util.RoundOffMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("default_pos_round_off_mode", com.example.util.RoundOffMode.OFF.key)
        return com.example.util.RoundOffMode.fromKey(raw)
    }

    fun setDefaultPosRoundOffMode(context: Context, mode: com.example.util.RoundOffMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("default_pos_round_off_mode", mode.key)
            .apply()
    }

    fun formatReconciliationTimestamp(ts: Long): String {
        if (ts <= 0L) return "Not reconciled yet"
        return SimpleDateFormat("hh:mm:ss a, dd MMM yyyy", Locale.ENGLISH).format(Date(ts))
            .replace("AM", "am")
            .replace("PM", "pm")
    }

    fun getLastGallaRetainedFloat(context: Context): Double {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_LAST_GALLA_RETAINED_FLOAT, 0f)
        return raw.toDouble().coerceAtLeast(0.0)
    }

    fun setLastGallaRetainedFloat(context: Context, amount: Double) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_LAST_GALLA_RETAINED_FLOAT, amount.coerceAtLeast(0.0).toFloat())
            .apply()
    }

    fun getPinnedQuickProductIds(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PINNED_QUICK_PRODUCT_IDS_JSON, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "").trim()
                    if (id.isNotBlank() && !contains(id)) add(id)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setPinnedQuickProductIds(context: Context, ids: List<String>) {
        val clean = ids.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(24)
        val arr = JSONArray().apply { clean.forEach { put(it) } }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PINNED_QUICK_PRODUCT_IDS_JSON, arr.toString())
            .apply()
    }

    fun togglePinnedQuickProductId(context: Context, productId: String): List<String> {
        val clean = productId.trim()
        if (clean.isBlank()) return getPinnedQuickProductIds(context)
        val list = getPinnedQuickProductIds(context).toMutableList()
        if (list.contains(clean)) {
            list.remove(clean)
        } else {
            list.add(0, clean)
        }
        setPinnedQuickProductIds(context, list)
        return getPinnedQuickProductIds(context)
    }

    fun isVoiceAutoAddSingleMatch(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_AUTO_ADD_SINGLE_MATCH, false)

    fun setVoiceAutoAddSingleMatch(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VOICE_AUTO_ADD_SINGLE_MATCH, enabled)
            .apply()
    }

    fun getVoiceLocaleOption(context: Context): com.example.util.VoiceLocaleOption {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_VOICE_LOCALE_OPTION, com.example.util.VoiceLocaleOption.AUTO.key)
        return com.example.util.VoiceLocaleOption.fromKey(raw)
    }

    fun setVoiceLocaleOption(context: Context, option: com.example.util.VoiceLocaleOption) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_VOICE_LOCALE_OPTION, option.key)
            .apply()
    }

    fun isVoiceContinuousMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_CONTINUOUS_MODE, false)

    fun setVoiceContinuousMode(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VOICE_CONTINUOUS_MODE, enabled)
            .apply()
    }

    fun isVoiceSoundFeedbackEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_SOUND_FEEDBACK, true)

    fun setVoiceSoundFeedbackEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VOICE_SOUND_FEEDBACK, enabled)
            .apply()
    }

    fun isVoiceSpokenConfirmEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_SPOKEN_CONFIRM, true)

    fun setVoiceSpokenConfirmEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VOICE_SPOKEN_CONFIRM, enabled)
            .apply()
    }

    fun getReceiptTearOffCouponId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECEIPT_TEAR_OFF_COUPON_ID, "") ?: ""

    fun isReceiptTearOffEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_RECEIPT_TEAR_OFF_ENABLED, false)

    fun setReceiptTearOffCoupon(context: Context, couponId: String, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_RECEIPT_TEAR_OFF_COUPON_ID, couponId)
            .putBoolean(KEY_RECEIPT_TEAR_OFF_ENABLED, enabled)
            .apply()
    }

    fun isVoiceAiBoostEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_AI_BOOST_ENABLED, true)

    fun setVoiceAiBoostEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VOICE_AI_BOOST_ENABLED, enabled)
            .apply()
    }

    fun getLoyaltyConfig(context: Context): com.example.util.LoyaltyConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return com.example.util.LoyaltyConfig(
            enabled = prefs.getBoolean(KEY_LOYALTY_ENABLED, true),
            rupeesPerPoint = prefs.getFloat(KEY_LOYALTY_RUPEES_PER_POINT, 100f).toDouble().coerceAtLeast(1.0),
            rupeeValuePerPoint = prefs.getFloat(KEY_LOYALTY_RUPEE_VALUE_PER_POINT, 1f).toDouble().coerceAtLeast(0.1),
            maxRedeemPercentOfBill = prefs.getFloat(KEY_LOYALTY_MAX_REDEEM_PCT, 50f).toDouble().coerceIn(5.0, 100.0),
            minBillToEarn = prefs.getFloat(KEY_LOYALTY_MIN_BILL, 20f).toDouble().coerceAtLeast(0.0),
            allowEarnOnCredit = prefs.getBoolean(KEY_LOYALTY_EARN_ON_CREDIT, true)
        )
    }

    fun saveLoyaltyConfig(context: Context, config: com.example.util.LoyaltyConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_LOYALTY_ENABLED, config.enabled)
            .putFloat(KEY_LOYALTY_RUPEES_PER_POINT, config.rupeesPerPoint.coerceAtLeast(1.0).toFloat())
            .putFloat(KEY_LOYALTY_RUPEE_VALUE_PER_POINT, config.rupeeValuePerPoint.coerceAtLeast(0.1).toFloat())
            .putFloat(KEY_LOYALTY_MAX_REDEEM_PCT, config.maxRedeemPercentOfBill.coerceIn(5.0, 100.0).toFloat())
            .putFloat(KEY_LOYALTY_MIN_BILL, config.minBillToEarn.coerceAtLeast(0.0).toFloat())
            .putBoolean(KEY_LOYALTY_EARN_ON_CREDIT, config.allowEarnOnCredit)
            .apply()
    }

    fun isPosGridView(context: Context, isTablet: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return if (isTablet) {
            prefs.getBoolean(KEY_POS_IS_GRID_TABLET, true)
        } else {
            prefs.getBoolean(KEY_POS_IS_GRID_PHONE, false)
        }
    }

    fun setPosGridView(context: Context, isTablet: Boolean, isGrid: Boolean) {
        val key = if (isTablet) KEY_POS_IS_GRID_TABLET else KEY_POS_IS_GRID_PHONE
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(key, isGrid)
            .apply()
    }

    fun getDismissedProductRecoveryMap(context: Context): Map<String, String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_PRODUCT_RECOVERY_JSON, null)
            .orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next().trim()
                val v = obj.optString(k, "").trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    result[k] = v
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun saveDismissedProductRecoveryMap(context: Context, map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) ->
            val cleanKey = k.trim()
            val cleanVal = v.trim()
            if (cleanKey.isNotEmpty() && cleanVal.isNotEmpty()) {
                obj.put(cleanKey, cleanVal)
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DISMISSED_PRODUCT_RECOVERY_JSON, obj.toString())
            .apply()
    }

    fun dismissProductRecovery(context: Context, productId: String, signature: String): Map<String, String> {
        val cleanId = productId.trim()
        val cleanSig = signature.trim()
        if (cleanId.isEmpty() || cleanSig.isEmpty()) return getDismissedProductRecoveryMap(context)
        val updated = getDismissedProductRecoveryMap(context).toMutableMap()
        updated[cleanId] = cleanSig
        saveDismissedProductRecoveryMap(context, updated)
        return updated
    }

    fun dismissProductRecoveries(context: Context, entries: Map<String, String>): Map<String, String> {
        if (entries.isEmpty()) return getDismissedProductRecoveryMap(context)
        val updated = getDismissedProductRecoveryMap(context).toMutableMap()
        entries.forEach { (id, sig) ->
            val cleanId = id.trim()
            val cleanSig = sig.trim()
            if (cleanId.isNotEmpty() && cleanSig.isNotEmpty()) {
                updated[cleanId] = cleanSig
            }
        }
        saveDismissedProductRecoveryMap(context, updated)
        return updated
    }

    fun undismissProductRecovery(context: Context, productId: String): Map<String, String> {
        val cleanId = productId.trim()
        if (cleanId.isEmpty()) return getDismissedProductRecoveryMap(context)
        val updated = getDismissedProductRecoveryMap(context).toMutableMap()
        if (updated.remove(cleanId) != null) {
            saveDismissedProductRecoveryMap(context, updated)
        }
        return updated
    }

    fun clearDismissedProductRecoveries(context: Context): Map<String, String> {
        saveDismissedProductRecoveryMap(context, emptyMap())
        return emptyMap()
    }
}
