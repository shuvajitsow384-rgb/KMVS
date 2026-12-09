package com.example.data.model

/**
 * Customer access request for Private Online Khata, stored at `khata_requests/{uid}`.
 * One request per Google-signed-in customer (`uid` is the document ID).
 */
data class KhataRequest(
    val uid: String = "",
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val status: String = STATUS_PENDING,
    val requestedAt: Long = 0L,
    val reviewedAt: Long = 0L,
    val reviewedBy: String = "",
    val linkedCustomerId: String = ""
) {
    val normalizedStatus: String
        get() = status.trim().uppercase()

    val isPending: Boolean
        get() = normalizedStatus == STATUS_PENDING

    val isRejected: Boolean
        get() = normalizedStatus == STATUS_REJECTED

    val isRevoked: Boolean
        get() = normalizedStatus == STATUS_REVOKED

    val isRejectedOrRevoked: Boolean
        get() = isRejected || isRevoked

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_APPROVED = "APPROVED"
        const val STATUS_REJECTED = "REJECTED"
        const val STATUS_REVOKED = "REVOKED"
    }
}

/**
 * Linked online store customer account from `customer_accounts/{uid}` where `khataStatus == "APPROVED"`.
 * Used to mirror private Khata updates ONLY for linked customers and auto-link online credit orders.
 */
data class CustomerAccountLink(
    val uid: String = "",
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val linkedCustomerId: String = "",
    val khataStatus: String = "",
    val updatedAt: Long = 0L
) {
    val isApproved: Boolean
        get() = khataStatus.trim().equals(KhataRequest.STATUS_APPROVED, ignoreCase = true) &&
            linkedCustomerId.isNotBlank()
}

/**
 * Pure Indian mobile number normalizer and last-10-digit customer matcher for Khata linking.
 */
object KhataPhoneMatcher {
    /**
     * Strips non-digits and returns the last 10 digits (for Indian numbers like +91 98765 43210, 09876543210).
     * Returns empty string if fewer than 10 digits exist.
     */
    fun normalizeLast10Digits(raw: String?): String {
        val digits = raw.orEmpty().filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else ""
    }

    /**
     * Returns all local Khata customers whose phone matches the last 10 digits of [rawPhone].
     */
    fun findCustomersByLast10Digits(
        rawPhone: String?,
        customers: List<Customer>
    ): List<Customer> {
        val target = normalizeLast10Digits(rawPhone)
        if (target.isBlank()) return emptyList()
        return customers.filter { customer ->
            normalizeLast10Digits(customer.phone) == target
        }
    }
}
