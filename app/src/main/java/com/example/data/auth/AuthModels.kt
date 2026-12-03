package com.example.data.auth

enum class UserRole {
    ADMIN,
    STORE_MANAGER,
    EMPLOYEE,
    UNASSIGNED,
    UNRECOGNIZED;

    companion object {
        fun fromString(value: String?): UserRole {
            return when (value?.trim()?.uppercase()) {
                "ADMIN", "OWNER" -> ADMIN
                "STORE_MANAGER", "MANAGER" -> STORE_MANAGER
                "EMPLOYEE", "CASHIER", "STAFF" -> EMPLOYEE
                "UNASSIGNED", "PENDING" -> UNASSIGNED
                "UNRECOGNIZED" -> UNRECOGNIZED
                else -> UNASSIGNED
            }
        }
    }
}

data class AuthUser(
    val uid: String,
    val email: String,
    val displayName: String = "",
    val photoUrl: String = "",
    val role: UserRole = UserRole.UNASSIGNED,
    val canMakeSales: Boolean = true,
    val canViewCostPrice: Boolean = false,
    val canManageInventory: Boolean = false,
    val canViewKhata: Boolean = false,
    val canManageExpenses: Boolean = false,
    val canViewReports: Boolean = false,
    val canAccessSettings: Boolean = false,
    val canGiveDiscount: Boolean = false,
    val canDeleteSales: Boolean = false
) {
    val isPermanentAdmin: Boolean
        get() = email.trim().lowercase() in PERMANENT_ADMIN_EMAILS

    companion object {
        val PERMANENT_ADMIN_EMAILS = listOf(
            "shuvajitsow384@gmail.com",
            "kalimthavaraitystores@gmail.com"
        )
    }
}

sealed class AuthUiState {
    object Idle : AuthUiState()
    object Loading : AuthUiState()
    data class Authenticated(val user: AuthUser) : AuthUiState()
    data class Unassigned(val user: AuthUser) : AuthUiState()
    data class Unrecognized(val user: AuthUser) : AuthUiState()
    data class Error(val message: String, val details: String = "", val rawException: Throwable? = null) : AuthUiState()
}

data class AppUserRecord(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: UserRole = UserRole.UNASSIGNED,
    val isPermanentAdmin: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val lastSignInAt: Long = 0L,
    val approvedBy: String = "",
    val isPreassignedOnly: Boolean = false
)

data class StaffAccessRequest(
    val email: String = "",
    val uid: String = "",
    val displayName: String = "",
    val requestedAt: Long = 0L,
    val status: String = "PENDING", // PENDING, APPROVED, REJECTED
    val note: String = ""
)

