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
    const val DEFAULT_GLOBAL_GRACE_DAYS = 30 // 30 days grace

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

    /**
     * Prepares and opens SMS reminder via standard Android SMS Intent
     */
    fun sendSmsReminder(
        context: Context,
        customer: Customer,
        isBn: Boolean
    ) {
        if (customer.phone.isBlank()) {
            Toast.makeText(context, if (isBn) "গ্রাহকের কোনো ফোন নম্বর নেই" else "Customer has no phone number", Toast.LENGTH_SHORT).show()
            return
        }

        val (storeEn, storeBn) = resolveStoreNames(context)
        val storeName = if (isBn) storeBn else storeEn
        val shareLink = getWebKhataUrl(customer.shareToken)

        val message = if (isBn) {
            "নমস্কার ${customer.name},\n$storeName-এ আপনার বকেয়া বাকি টাকার পরিমাণ ₹${String.format(Locale.US, "%.2f", customer.balance)}। অনুগ্রহ করে দ্রুত পরিশোধ করুন।\nআপনার খাতার ডিজিটাল বিবরণ দেখুন: $shareLink"
        } else {
            "Dear ${customer.name},\nYour outstanding Khata balance at $storeName is Rs. ${String.format(Locale.US, "%.2f", customer.balance)}. Kindly clear the due amount soon.\nView your digital Khata bill: $shareLink"
        }

        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("smsto:${customer.phone}")
                putExtra("sms_body", message)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Could not open SMS: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Prepares and opens WhatsApp message
     */
    fun sendWhatsAppReminder(
        context: Context,
        customer: Customer,
        isBn: Boolean
    ) {
        if (customer.phone.isBlank()) {
            Toast.makeText(context, if (isBn) "গ্রাহকের কোনো ফোন নম্বর নেই" else "Customer has no phone number", Toast.LENGTH_SHORT).show()
            return
        }

        val (storeEn, storeBn) = resolveStoreNames(context)
        val storeName = if (isBn) storeBn else storeEn
        val shareLink = getWebKhataUrl(customer.shareToken)

        val message = if (isBn) {
            "নমস্কার *${customer.name}*,\n*$storeName*-এ আপনার মোট বাকি টাকার পরিমাণ *₹${String.format(Locale.US, "%.2f", customer.balance)}*।\nঅনুগ্রহ করে বকেয়া পরিশোধ করুন।\n\nডিজিটাল খাতা ও ইউপিআই পেমেন্ট লিঙ্ক:\n$shareLink"
        } else {
            "Dear *${customer.name}*,\nYour total outstanding Khata balance at *$storeName* is *Rs. ${String.format(Locale.US, "%.2f", customer.balance)}*.\nKindly clear your dues at the earliest.\n\nView Digital Khata & Pay via UPI:\n$shareLink"
        }

        val formattedPhone = customer.phone.replace("+", "").replace(" ", "").replace("-", "")
        val targetPhone = if (formattedPhone.length == 10) "91$formattedPhone" else formattedPhone

        try {
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$targetPhone&text=${Uri.encode(message)}")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "WhatsApp not available, switching to SMS", Toast.LENGTH_SHORT).show()
            sendSmsReminder(context, customer, isBn)
        }
    }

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
        return !isPaymentEntry(entry)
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
