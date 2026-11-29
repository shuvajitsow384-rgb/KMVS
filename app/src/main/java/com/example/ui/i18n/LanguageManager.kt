package com.example.ui.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class AppLanguage {
    EN, BN
}

object LanguageState {
    var currentLanguage by mutableStateOf(AppLanguage.EN)
        private set

    fun toggleLanguage() {
        currentLanguage = if (currentLanguage == AppLanguage.EN) AppLanguage.BN else AppLanguage.EN
    }

    fun setLanguage(lang: AppLanguage) {
        currentLanguage = lang
    }
}

object LanguageManager {
    val isBengali: Boolean
        get() = LanguageState.currentLanguage == AppLanguage.BN

    fun toggle() = LanguageState.toggleLanguage()
}

object AppStrings {
    fun appName(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "KMVS"
        AppLanguage.BN -> "KMVS"
    }

    fun storeSubtitle(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "Kali Mata Variety Store"
        AppLanguage.BN -> "কালী মাতা ভ্যারাইটি স্টোর"
    }

    fun posBill(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "POS Bill"
        AppLanguage.BN -> "পিওএস বিল"
    }

    fun stock(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "Stock"
        AppLanguage.BN -> "স্টক"
    }

    fun khata(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "Khata"
        AppLanguage.BN -> "খাতা"
    }

    fun expense(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "Expense"
        AppLanguage.BN -> "খরচ"
    }

    fun pnl(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "P&L"
        AppLanguage.BN -> "লাভ-ক্ষতি"
    }

    fun settings(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "Settings"
        AppLanguage.BN -> "সেটিংস"
    }

    fun phase0Badge(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "Phase 0 • Foundation Ready"
        AppLanguage.BN -> "ফেজ ০ • ভিত্তি প্রস্তুত"
    }

    fun phase2Badge(lang: AppLanguage = LanguageState.currentLanguage): String = when (lang) {
        AppLanguage.EN -> "Phase 2 • Live Sync Active"
        AppLanguage.BN -> "ফেজ ২ • লাইভ সিঙ্ক সক্রিয়"
    }
}
