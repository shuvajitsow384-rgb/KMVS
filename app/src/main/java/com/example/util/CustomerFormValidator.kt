package com.example.util

import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole

/**
 * Outcome for the phone-or-photo identification rule when adding a new customer:
 * - [OK]: Mobile number is provided, customer photo is provided, or both are provided.
 * - [ADMIN_WARNING_MISSING_BOTH]: Both phone and photo are blank, and the active user is an Admin.
 *   Save is allowed, but a non-blocking warning should be shown.
 * - [STAFF_BLOCKED_MISSING_BOTH]: Both phone and photo are blank, and the active user is Staff.
 *   Save is blocked until either a mobile number or a customer photo is provided.
 */
enum class CustomerPhonePhotoStatus {
    OK,
    ADMIN_WARNING_MISSING_BOTH,
    STAFF_BLOCKED_MISSING_BOTH
}

data class CustomerFormValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val warningMessage: String? = null,
    val phonePhotoStatus: CustomerPhonePhotoStatus = CustomerPhonePhotoStatus.OK,
    val parsedPreviousDue: Double = 0.0,
    val normalizedDueNote: String = ""
)

object CustomerFormValidator {

    /**
     * Resolves whether the current session holds Admin privileges for add-customer validation.
     * Owner profile, temporary owner PIN unlock, permanent admin, or ADMIN role qualify as Admin.
     */
    fun isAdminSession(
        effectiveUser: AuthUser?,
        activeStaffId: String,
        ownerTempUnlocked: Boolean
    ): Boolean {
        if (ownerTempUnlocked) return true
        if (activeStaffId == StaffAccessEngine.OWNER_PROFILE_ID) return true
        if (effectiveUser == null) return false
        return effectiveUser.isPermanentAdmin || effectiveUser.role == UserRole.ADMIN
    }

    /**
     * Evaluates phone-or-photo identification status for a new customer.
     */
    fun evaluatePhonePhotoStatus(
        phone: String,
        photoUri: String,
        isAdmin: Boolean
    ): CustomerPhonePhotoStatus {
        val hasPhone = phone.trim().isNotEmpty()
        val hasPhoto = photoUri.trim().isNotEmpty()
        if (hasPhone || hasPhoto) return CustomerPhonePhotoStatus.OK
        return if (isAdmin) {
            CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH
        } else {
            CustomerPhonePhotoStatus.STAFF_BLOCKED_MISSING_BOTH
        }
    }

    /**
     * Parses the optional Previous Due amount input.
     * Returns 0.0 for blank input, null for invalid or negative input.
     */
    fun parsePreviousDue(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0.0
        val parsed = trimmed.toDoubleOrNull() ?: return null
        if (parsed.isNaN() || parsed.isInfinite() || parsed < 0.0) return null
        return parsed
    }

    /**
     * Resolves the opening due ledger note, falling back cleanly when left blank.
     */
    fun resolveOpeningDueNote(rawNote: String, isBn: Boolean): String {
        val trimmed = rawNote.trim()
        return if (trimmed.isNotEmpty()) trimmed else if (isBn) "প্রারম্ভিক বকেয়া" else "Opening Due"
    }

    /**
     * Validates all inputs for creating a new customer (used by both Khata and POS dialogs).
     */
    fun validateNewCustomer(
        name: String,
        phone: String,
        photoUri: String,
        previousDueText: String,
        previousDueNote: String,
        isAdmin: Boolean,
        isBn: Boolean
    ): CustomerFormValidationResult {
        val phonePhotoStatus = evaluatePhonePhotoStatus(phone, photoUri, isAdmin)
        val parsedDue = parsePreviousDue(previousDueText)
        val warning = if (phonePhotoStatus == CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH) {
            if (isBn) {
                "সতর্কতা: মোবাইল নম্বর বা ছবি দেওয়া হয়নি। শনাক্তকরণের জন্য ছবি যোগ করা ভালো।"
            } else {
                "Warning: No mobile number or photo added. Adding a photo is recommended for identification."
            }
        } else {
            null
        }

        if (name.isBlank()) {
            return CustomerFormValidationResult(
                isValid = false,
                errorMessage = if (isBn) "গ্রাহকের নাম আবশ্যক" else "Customer name is required",
                warningMessage = warning,
                phonePhotoStatus = phonePhotoStatus,
                parsedPreviousDue = parsedDue ?: 0.0,
                normalizedDueNote = resolveOpeningDueNote(previousDueNote, isBn)
            )
        }

        if (phonePhotoStatus == CustomerPhonePhotoStatus.STAFF_BLOCKED_MISSING_BOTH) {
            return CustomerFormValidationResult(
                isValid = false,
                errorMessage = if (isBn) {
                    "মোবাইল নম্বর লিখুন অথবা গ্রাহকের ছবি যোগ করুন"
                } else {
                    "Enter a mobile number or add a customer photo"
                },
                warningMessage = null,
                phonePhotoStatus = phonePhotoStatus,
                parsedPreviousDue = parsedDue ?: 0.0,
                normalizedDueNote = resolveOpeningDueNote(previousDueNote, isBn)
            )
        }

        if (parsedDue == null) {
            return CustomerFormValidationResult(
                isValid = false,
                errorMessage = if (isBn) {
                    "সঠিক পূর্বের বাকি পরিমাণ লিখুন"
                } else {
                    "Enter a valid previous due amount"
                },
                warningMessage = warning,
                phonePhotoStatus = phonePhotoStatus,
                parsedPreviousDue = 0.0,
                normalizedDueNote = resolveOpeningDueNote(previousDueNote, isBn)
            )
        }

        return CustomerFormValidationResult(
            isValid = true,
            errorMessage = null,
            warningMessage = warning,
            phonePhotoStatus = phonePhotoStatus,
            parsedPreviousDue = parsedDue,
            normalizedDueNote = resolveOpeningDueNote(previousDueNote, isBn)
        )
    }
}
