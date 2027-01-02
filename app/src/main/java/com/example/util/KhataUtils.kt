package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object KhataUtils {

    const val PREFS_SETTINGS = "amar_dukan_settings"
    const val KEY_GLOBAL_INTEREST_RATE = "global_interest_rate"
    const val KEY_GLOBAL_GRACE_DAYS = "global_grace_days"

    const val DEFAULT_GLOBAL_INTEREST_RATE = 2.0 // 2% per month
    const val DEFAULT_GLOBAL_GRACE_DAYS = 45 // 45 days default credit period

    const val WEB_KHATA_BASE_URL = KhataLinkHelper.DEFAULT_KHATA_WEB_BASE_URL

    fun generateShareToken(): String = KhataLinkHelper.generateShareToken()

    fun getGlobalInterestRate(context: Context): Double {
        val prefs = context.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_GLOBAL_INTEREST_RATE, DEFAULT_GLOBAL_INTEREST_RATE.toFloat()).toDouble()
    }

    fun setGlobalInterestRate(context: Context, rate: Double) {
        val prefs = context.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
        prefs.edit().putFloat(KEY_GLOBAL_INTEREST_RATE, rate.toFloat()).apply()
    }

    fun getGlobalGraceDays(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_GLOBAL_GRACE_DAYS, DEFAULT_GLOBAL_GRACE_DAYS)
    }

    fun setGlobalGraceDays(context: Context, days: Int) {
        val prefs = context.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_GLOBAL_GRACE_DAYS, days).apply()
    }

    /**
     * Resolves the effective credit days (grace period) and monthly interest rate %
     * from the app's existing settings, respecting any per-customer custom overrides.
     */
    fun resolveEffectiveCreditTerms(
        context: Context,
        customer: Customer? = null
    ): Pair<Int, Double> {
        val globalDays = getGlobalGraceDays(context).coerceAtLeast(0)
        val globalRate = getGlobalInterestRate(context).coerceAtLeast(0.0)
        val effectiveDays = if (customer != null && customer.customGracePeriodDays > 0) {
            customer.customGracePeriodDays
        } else {
            globalDays
        }
        val effectiveRate = when {
            customer?.interestExempt == true -> 0.0
            customer != null && customer.customInterestRate > 0.0 -> customer.customInterestRate
            else -> globalRate
        }
        return effectiveDays to effectiveRate
    }

    fun getWebKhataUrl(shareToken: String, baseUrl: String = WEB_KHATA_BASE_URL): String {
        return KhataLinkHelper.buildWebKhataUrl(shareToken, baseUrl)
    }

    data class InterestCalculation(
        val isExempt: Boolean,
        val effectiveRatePercent: Double,
        val effectiveGraceDays: Int,
        val overdueDays: Long,
        val accruedInterest: Double,
        val oldestDebtDateMillis: Long?
    )

    /**
     * Calculates accrued simple interest for overdue customer balance.
     * Simple Interest = Principal * (Monthly Rate / 100) * (Overdue Days / 30.0)
     */
    fun calculateInterest(
        context: Context,
        customer: Customer,
        ledgerEntries: List<LedgerEntry>
    ): InterestCalculation {
        val globalRate = getGlobalInterestRate(context)
        val globalGrace = getGlobalGraceDays(context)
        val res = KhataInterestCalculator.calculateInterest(customer, ledgerEntries, globalRate, globalGrace)
        return InterestCalculation(
            isExempt = res.isExempt,
            effectiveRatePercent = res.effectiveRatePercent,
            effectiveGraceDays = res.effectiveGraceDays,
            overdueDays = res.overdueDays,
            accruedInterest = res.accruedInterest,
            oldestDebtDateMillis = res.oldestDebtDateMillis
        )
    }

    private fun resolveStoreNames(context: Context): Pair<String, String> {
        val profile = com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context)
        val en = profile.storeName.trim().ifBlank { "Kali Mata Variety Store" }
        val bn = profile.storeNameBn.trim().ifBlank { "কালীমাতা ভ্যারাইটি স্টোর" }
        return en to bn
    }

    fun normalizeCustomerPhone(rawPhone: String?): String? =
        CustomerNotificationService.normalizePhoneNumber(rawPhone)

    /**
     * Shares digital khata web link via system share sheet with a short Bengali + English message.
     */
    fun shareKhataLink(
        context: Context,
        customer: Customer,
        isBn: Boolean
    ): Result<Unit> {
        if (customer.shareToken.isBlank()) {
            val msg = if (isBn) "শেয়ার লিঙ্ক তৈরি করা যায়নি" else "Share token is missing"
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            return Result.failure(IllegalStateException(msg))
        }
        val (storeEn, storeBn) = resolveStoreNames(context)
        val shareLink = getWebKhataUrl(customer.shareToken)
        val title = if (isBn) "${customer.name}-এর ডিজিটাল খাতা লিঙ্ক" else "Digital Khata for ${customer.name}"
        val text = KhataLinkHelper.buildBilingualShareMessage(
            storeNameEn = storeEn,
            storeNameBn = storeBn,
            customerName = customer.name,
            balance = customer.balance,
            shareUrl = shareLink
        )

        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, title))
            Result.success(Unit)
        } catch (e: Exception) {
            Toast.makeText(
                context,
                if (isBn) "শেয়ার শিট খোলা যায়নি: ${e.message}" else "Could not open share sheet: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
            Result.failure(e)
        }
    }

    /**
     * Copies the customer's digital khata web URL to the system clipboard with toast feedback.
     */
    fun copyKhataLink(
        context: Context,
        customer: Customer,
        isBn: Boolean
    ): Boolean {
        if (customer.shareToken.isBlank()) {
            Toast.makeText(
                context,
                if (isBn) "লিঙ্ক তৈরি করা যায়নি" else "Khata link not ready yet",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }
        val url = getWebKhataUrl(customer.shareToken)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        if (clipboard == null) return false
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Khata Link", url))
        Toast.makeText(
            context,
            if (isBn) "${customer.name}-এর খাতা লিঙ্ক কপি হয়েছে" else "Khata link copied for ${customer.name}",
            Toast.LENGTH_SHORT
        ).show()
        return true
    }

    data class CustomerAgingInfo(
        val oldestUnpaidDays: Long,
        val lastPaidMillis: Long?
    )

    private val CUSTOMER_DEBIT_TYPES = setOf(
        "SALE_CREDIT", "CREDIT_GIVEN", "CREDIT", "REPLACEMENT_DUE",
        "DUE", "OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE",
        "OPENING_CREDIT", "INTEREST", "INTEREST_ACCRUED", "INTEREST_CHARGED", "DEBIT"
    )

    private val CUSTOMER_PAYMENT_TYPES = setOf(
        "PAYMENT_RECEIVED", "PAYMENT", "RETURN_REFUND", "CREDIT_REDUCED", "REFUND"
    )

    private val SUPPLIER_PAYMENT_TYPES = setOf(
        "PAYMENT_MADE", "PAYMENT", "PURCHASE_EXTRA_PAID"
    )

    fun isCustomerParty(entry: LedgerEntry): Boolean {
        return entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank()
    }

    fun isSupplierParty(entry: LedgerEntry): Boolean {
        return entry.partyType.equals("SUPPLIER", ignoreCase = true)
    }

    fun isPaymentEntry(entry: LedgerEntry): Boolean {
        val type = entry.type.uppercase(Locale.US)
        if (isSupplierParty(entry)) {
            return type in SUPPLIER_PAYMENT_TYPES
        }
        if (type in CUSTOMER_PAYMENT_TYPES) return true
        if (type == "CREDIT" && (entry.note.contains("return", ignoreCase = true) || entry.note.contains("refund", ignoreCase = true))) {
            return true
        }
        return false
    }

    fun isCreditOrInvoiceEntry(entry: LedgerEntry): Boolean {
        return !isPaymentEntry(entry) && !SupplierKhataHelper.isSupplierRefundEntry(entry)
    }

    private val AUTOMATED_CUSTOMER_LEDGER_TYPES = setOf(
        "SALE_CREDIT",
        "INVOICE",
        "REPLACEMENT_DUE",
        "RETURN_REFUND",
        "REFUND",
        "PAYMENT_RECEIVED",
        "INTEREST",
        "INTEREST_ACCRUED",
        "INTEREST_CHARGED"
    )

    private val OPENING_BALANCE_TYPES = setOf(
        "OPENING_BALANCE",
        "INITIAL_DUE",
        "OPENING_DUE",
        "OPENING_CREDIT"
    )

    private val MANUAL_CUSTOMER_DEBIT_TYPES = setOf(
        "CREDIT_GIVEN",
        "CREDIT",
        "DEBIT",
        "DUE"
    )

    /**
     * Returns true ONLY for manual customer Khata entries where the owner/staff may
     * attach or edit receipt/proof photos from Customer Ledger History:
     * - Manual payments (excluding approved online claims & POS/order excess deposits)
     * - Manual adjustments (CREDIT_REDUCED)
     * - Opening due balances
     * - Manual credits / debits
     *
     * Automatically generated entries (POS credit sales, excess deposits, online orders,
     * returns/exchanges, approved online payment claims, and interest) return false.
     */
    fun isManualCustomerLedgerPhotoEntry(
        entry: LedgerEntry,
        hasLinkedSale: Boolean = false
    ): Boolean {
        if (!isCustomerParty(entry)) return false
        if (hasLinkedSale) return false

        val type = entry.type.trim().uppercase(Locale.US)
        if (type in AUTOMATED_CUSTOMER_LEDGER_TYPES) return false

        val ref = entry.referenceId.trim()
        val noteLower = entry.note.trim().lowercase(Locale.US)

        val hasAutomatedNote =
            noteLower.startsWith("sale invoice #") ||
                noteLower.startsWith("deposit extra from sale") ||
                noteLower.startsWith("adjusted excess cash from") ||
                noteLower.startsWith("online order #") ||
                noteLower.startsWith("return refund") ||
                noteLower.startsWith("exchange difference") ||
                (noteLower.startsWith("claim #") && noteLower.contains("approved"))

        if (hasAutomatedNote) return false

        if (type in OPENING_BALANCE_TYPES || ref.equals("OPENING", ignoreCase = true)) {
            return true
        }

        if (type == "CREDIT_REDUCED") {
            return true
        }

        if (type == "PAYMENT") {
            val isManualRef = ref.isBlank() ||
                ref.startsWith("PAY_", ignoreCase = true) ||
                ref.startsWith("MANUAL_", ignoreCase = true) ||
                ref.equals(entry.id, ignoreCase = true)
            return isManualRef
        }

        if (type in MANUAL_CUSTOMER_DEBIT_TYPES) {
            if (type == "CREDIT" && (noteLower.contains("return") || noteLower.contains("refund"))) {
                return false
            }
            return true
        }

        return false
    }

    private fun isCustomerDebitEntry(entry: LedgerEntry): Boolean {
        if (!isCustomerParty(entry)) return false
        if (isPaymentEntry(entry)) return false
        val type = entry.type.uppercase(Locale.US)
        return type in CUSTOMER_DEBIT_TYPES ||
            entry.note.contains("credit", ignoreCase = true) ||
            entry.note.contains("due", ignoreCase = true) ||
            entry.note.contains("opening", ignoreCase = true)
    }

    fun parseDueDateMillis(dueDate: String): Long? {
        val raw = dueDate.trim()
        if (raw.isBlank()) return null
        val patterns = listOf("yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "dd MMM yyyy")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val parsed = sdf.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    /**
     * Computes customer aging from real customer balance and oldest unpaid debit/due date
     * using FIFO payment matching against chronological debit entries.
     */
    fun computeCustomerAging(
        customer: Customer,
        allLedgerEntries: List<LedgerEntry>,
        nowMillis: Long = System.currentTimeMillis()
    ): CustomerAgingInfo {
        val customerEntries = allLedgerEntries.filter {
            !it.isDeleted &&
                isCustomerParty(it) && (
                it.partyId == customer.id ||
                    (it.partyId.isBlank() && customer.name.isNotBlank() && it.partyName.equals(customer.name, ignoreCase = true))
                )
        }

        val lastPaidMillis = customerEntries
            .filter { isPaymentEntry(it) }
            .maxOfOrNull { it.datetime }

        if (customer.balance <= 0.01) {
            return CustomerAgingInfo(oldestUnpaidDays = 0L, lastPaidMillis = lastPaidMillis)
        }

        val debitEntries = customerEntries
            .filter { isCustomerDebitEntry(it) && it.amount > 0.0 }
            .sortedBy { it.datetime }

        if (debitEntries.isEmpty()) {
            return CustomerAgingInfo(oldestUnpaidDays = 0L, lastPaidMillis = lastPaidMillis)
        }

        var remainingPayments = customerEntries
            .filter { isPaymentEntry(it) && it.amount > 0.0 }
            .sumOf { it.amount }

        var oldestUnpaidEntry: LedgerEntry? = null
        for (debit in debitEntries) {
            if (remainingPayments >= debit.amount - 0.001) {
                remainingPayments = (remainingPayments - debit.amount).coerceAtLeast(0.0)
            } else {
                oldestUnpaidEntry = debit
                break
            }
        }

        val targetEntry = oldestUnpaidEntry ?: debitEntries.last()
        val referenceMillis = parseDueDateMillis(targetEntry.dueDate) ?: targetEntry.datetime
        val elapsedMillis = (nowMillis - referenceMillis).coerceAtLeast(0L)
        val oldestUnpaidDays = TimeUnit.MILLISECONDS.toDays(elapsedMillis)

        return CustomerAgingInfo(
            oldestUnpaidDays = oldestUnpaidDays,
            lastPaidMillis = lastPaidMillis
        )
    }
}
