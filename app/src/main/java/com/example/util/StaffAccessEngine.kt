package com.example.util

import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.model.Employee

enum class StaffPermission {
    POS_SALES,
    VIEW_COST_PRICE,
    MANAGE_INVENTORY,
    VIEW_KHATA,
    MANAGE_EXPENSES,
    VIEW_REPORTS,
    ACCESS_SETTINGS,
    GIVE_DISCOUNT,
    DELETE_SALES
}

sealed class PinVerificationResult {
    object Success : PinVerificationResult()
    data class InvalidPin(val attemptsUsed: Int, val attemptsRemaining: Int) : PinVerificationResult()
    data class LockedOut(val remainingSeconds: Long) : PinVerificationResult()
}

object PinLockoutPolicy {
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 60_000L

    fun remainingLockoutSeconds(lockoutUntilMs: Long, nowMs: Long = System.currentTimeMillis()): Long {
        if (lockoutUntilMs <= nowMs) return 0L
        return ((lockoutUntilMs - nowMs) + 999L) / 1000L
    }

    fun evaluateAttempt(
        enteredPin: String,
        expectedPin: String,
        currentFailedAttempts: Int,
        lockoutUntilMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<PinVerificationResult, Pair<Int, Long>> {
        val remainingLock = remainingLockoutSeconds(lockoutUntilMs, nowMs)
        if (remainingLock > 0L) {
            return PinVerificationResult.LockedOut(remainingLock) to (currentFailedAttempts to lockoutUntilMs)
        }

        val normalizedEntered = enteredPin.trim()
        val normalizedExpected = expectedPin.trim()
        if (normalizedEntered.isNotEmpty() && normalizedEntered == normalizedExpected) {
            return PinVerificationResult.Success to (0 to 0L)
        }

        val nextAttempts = currentFailedAttempts + 1
        return if (nextAttempts >= MAX_FAILED_ATTEMPTS) {
            val nextLockoutUntil = nowMs + LOCKOUT_DURATION_MS
            val secs = remainingLockoutSeconds(nextLockoutUntil, nowMs)
            PinVerificationResult.LockedOut(secs) to (0 to nextLockoutUntil)
        } else {
            val left = (MAX_FAILED_ATTEMPTS - nextAttempts).coerceAtLeast(1)
            PinVerificationResult.InvalidPin(nextAttempts, left) to (nextAttempts to 0L)
        }
    }
}

object StaffAccessEngine {
    const val OWNER_PROFILE_ID = "OWNER"

    fun resolveEffectiveUser(
        signedInUser: AuthUser?,
        activeStaffId: String,
        employees: List<Employee>,
        ownerTempUnlocked: Boolean
    ): AuthUser? {
        if (activeStaffId.isBlank() || activeStaffId == OWNER_PROFILE_ID) {
            return signedInUser
        }

        val emp = employees.firstOrNull { it.id == activeStaffId && it.isActive }
            ?: return signedInUser

        if (ownerTempUnlocked) {
            return AuthUser(
                uid = emp.id,
                email = emp.email.ifBlank { signedInUser?.email ?: "" },
                displayName = emp.name,
                photoUrl = signedInUser?.photoUrl ?: "",
                role = UserRole.ADMIN,
                canMakeSales = true,
                canViewCostPrice = true,
                canManageInventory = true,
                canViewKhata = true,
                canManageExpenses = true,
                canViewReports = true,
                canAccessSettings = true,
                canGiveDiscount = true,
                canDeleteSales = true
            )
        }

        val mappedRole = UserRole.fromString(emp.role).let {
            if (it == UserRole.UNASSIGNED || it == UserRole.UNRECOGNIZED) UserRole.EMPLOYEE else it
        }
        val isAdminRole = mappedRole == UserRole.ADMIN

        return AuthUser(
            uid = emp.id,
            email = emp.email.ifBlank { signedInUser?.email ?: "" },
            displayName = emp.name,
            photoUrl = signedInUser?.photoUrl ?: "",
            role = mappedRole,
            canMakeSales = isAdminRole || emp.canMakeSales,
            canViewCostPrice = isAdminRole || emp.canViewCostPrice,
            canManageInventory = isAdminRole || emp.canManageInventory,
            canViewKhata = isAdminRole || emp.canViewKhata,
            canManageExpenses = isAdminRole || emp.canManageExpenses,
            canViewReports = isAdminRole || emp.canViewReports,
            canAccessSettings = isAdminRole || emp.canAccessSettings,
            canGiveDiscount = isAdminRole || emp.canGiveDiscount,
            canDeleteSales = isAdminRole || emp.canDeleteSales
        )
    }

    fun hasPermission(
        effectiveUser: AuthUser?,
        permission: StaffPermission,
        isOwnerProfile: Boolean,
        ownerTempUnlocked: Boolean
    ): Boolean {
        if (isOwnerProfile || ownerTempUnlocked) return true
        val user = effectiveUser ?: return true
        if (user.role == UserRole.ADMIN) return true
        return when (permission) {
            StaffPermission.POS_SALES -> user.canMakeSales
            StaffPermission.VIEW_COST_PRICE -> user.canViewCostPrice
            StaffPermission.MANAGE_INVENTORY -> user.canManageInventory
            StaffPermission.VIEW_KHATA -> user.canViewKhata
            StaffPermission.MANAGE_EXPENSES -> user.canManageExpenses
            StaffPermission.VIEW_REPORTS -> user.canViewReports
            StaffPermission.ACCESS_SETTINGS -> user.canAccessSettings
            StaffPermission.GIVE_DISCOUNT -> user.canGiveDiscount
            StaffPermission.DELETE_SALES -> user.canDeleteSales
        }
    }

    fun isPinValidForStaff(
        pin: String,
        editingEmployeeId: String?,
        employees: List<Employee>
    ): String? {
        val trimmed = pin.trim()
        if (trimmed.length < 4 || trimmed.length > 6 || !trimmed.all(Char::isDigit)) {
            return "PIN must be 4 to 6 digits"
        }
        val duplicate = employees.firstOrNull {
            it.id != editingEmployeeId && it.isActive && it.pin.trim() == trimmed
        }
        if (duplicate != null) {
            return "PIN already assigned to ${duplicate.name}"
        }
        return null
    }

    fun summarizePermissions(emp: Employee): List<String> {
        if (UserRole.fromString(emp.role) == UserRole.ADMIN) {
            return listOf("Full Access")
        }
        val tags = mutableListOf<String>()
        if (emp.canMakeSales) tags += "POS"
        if (emp.canViewKhata) tags += "Khata"
        if (emp.canManageInventory) tags += "Stock"
        if (emp.canManageExpenses) tags += "Expense"
        if (emp.canGiveDiscount) tags += "Discounts"
        if (emp.canDeleteSales) tags += "Void/Delete"
        if (emp.canViewCostPrice) tags += "Cost Price"
        if (emp.canViewReports) tags += "P&L"
        if (emp.canAccessSettings) tags += "Settings"
        return if (tags.isEmpty()) listOf("Read Only") else tags
    }
}
