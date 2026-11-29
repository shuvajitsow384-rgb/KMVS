package com.example.util

import android.content.Context
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.screens.StorePreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class ReceiptStoreProfile(
    val storeName: String = "",
    val storeNameBn: String = "",
    val address: String = "",
    val phone: String = "",
    val upiVpa: String = ""
)

data class ReceiptTotals(
    val subtotal: Double,
    val discount: Double,
    val roundOff: Double,
    val netTotal: Double,
    val received: Double,
    val change: Double,
    val due: Double,
    val isCreditOrDue: Boolean,
    val previousDue: Double = 0.0,
    val totalDue: Double = 0.0
)

object BengaliReceiptTranslator {

    const val STORE_NAME_BN = "কালী মাতা ভ্যারাইটি স্টোর"
    const val STORE_NAME_EN = "Kali Mata Variety Store"

    private val BENGALI_DIGITS = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

    /**
     * Canonical bill number format: '#' plus the last 6 characters of the sale id in upper case.
     * Used uniformly on screen, thermal printout, PDF, WhatsApp, SMS, and ledger notes.
     */
    fun formatBillNumber(saleId: String): String {
        val clean = saleId.trim()
        return "#${clean.takeLast(6).uppercase(Locale.ROOT)}"
    }

    /**
     * Resolves the display store name for a receipt:
     * - Bengali mode: Bengali store name from `store_settings/main_store_profile`, falling back
     *   to the English store name if empty.
     * - English mode: English store name.
     */
    fun resolveStoreName(profile: ReceiptStoreProfile, isBengali: Boolean): String {
        val en = profile.storeName.trim()
        val bn = profile.storeNameBn.trim()
        return if (isBengali) {
            bn.ifBlank { en.ifBlank { STORE_NAME_BN } }
        } else {
            en.ifBlank { STORE_NAME_EN }
        }
    }

    /**
     * Resolves header lines from the saved Firestore store_settings profile only.
     * Skips empty address/phone lines. If the store profile is empty, returns only the store name.
     */
    fun resolveHeaderLines(profile: ReceiptStoreProfile, isBengali: Boolean): List<String> {
        val lines = mutableListOf<String>()
        lines.add(resolveStoreName(profile, isBengali))

        val address = profile.address.trim()
        if (address.isNotBlank()) {
            lines.add(address)
        }

        val phone = profile.phone.trim()
        if (phone.isNotBlank()) {
            lines.add("${phoneLabel(isBengali)} $phone")
        }
        return lines
    }

    /**
     * Translates common product units into Bengali when [isBengali] is true.
     */
    fun translateUnit(unitType: String, isBengali: Boolean): String {
        val clean = unitType.trim()
        if (!isBengali || clean.isBlank()) return clean
        return when (clean.lowercase(Locale.ROOT).trimEnd('.')) {
            "piece", "pieces", "pc", "pcs" -> "পিস"
            "packet", "packets", "pkt", "pkts" -> "প্যাকেট"
            "bottle", "bottles", "btl", "btls" -> "বোতল"
            "kg", "kgs", "kilogram", "kilograms" -> "কেজি"
            "gm", "gms", "g", "gram", "grams" -> "গ্রাম"
            "liter", "liters", "litre", "litres", "l", "ltr", "ltrs" -> "লিটার"
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "মিলি"
            "box", "boxes" -> "বাক্স"
            "pack", "packs" -> "প্যাক"
            "dozen", "dz", "doz" -> "ডজন"
            "bag", "bags" -> "ব্যাগ"
            "jar", "jars" -> "জার"
            "can", "cans" -> "ক্যান"
            "pouch", "pouches" -> "পাউচ"
            "tin", "tins" -> "টিন"
            "bar", "bars" -> "বার"
            "strip", "strips" -> "স্ট্রিপ"
            else -> clean
        }
    }

    /**
     * Formats quantity with its unit (e.g., "2 piece" / "২ পিস", "500 gm" / "৫০০ গ্রাম", "1.5 kg" / "১.৫ কেজি").
     */
    fun formatQuantityWithUnit(quantity: Double, unitType: String, isBengali: Boolean = false): String {
        val rawNum = if (abs(quantity - quantity.toLong()) < 1e-6) {
            quantity.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", quantity).trimEnd('0').trimEnd('.')
        }
        val numStr = if (isBengali) toBengaliDigits(rawNum) else rawNum
        val unit = translateUnit(unitType, isBengali)
        return if (unit.isNotBlank()) "$numStr $unit" else numStr
    }

    /**
     * Computes Subtotal, Discount, Round off, Net Total, Received, Change/Due,
     * and (for Credit sales) Previous due & Total due (customer's running Khata balance).
     */
    fun calculateTotals(
        sale: Sale,
        items: List<SaleItem>,
        customerRunningBalance: Double? = null
    ): ReceiptTotals {
        val subtotal = if (sale.totalAmount > 0.0) {
            sale.totalAmount
        } else {
            items.sumOf { if (it.subtotal > 0.0) it.subtotal else it.unitPrice * it.quantity }
        }
        val discount = sale.discount.coerceAtLeast(0.0)
        val afterDiscount = (subtotal - discount).coerceAtLeast(0.0)
        val netTotal = sale.finalAmount
        val rawRoundOff = netTotal - afterDiscount
        val roundOff = if (abs(rawRoundOff) < 0.005) 0.0 else rawRoundOff

        val isCreditOrDue = sale.paymentMode.equals("CREDIT", ignoreCase = true) || sale.dueAmount > 0.005
        val received = if (isCreditOrDue) {
            sale.receivedAmount.coerceAtLeast(0.0)
        } else {
            if (sale.receivedAmount > 0.0) sale.receivedAmount else netTotal
        }
        val due = if (isCreditOrDue) {
            if (sale.dueAmount > 0.0) sale.dueAmount else (netTotal - received).coerceAtLeast(0.0)
        } else {
            0.0
        }
        val change = if (isCreditOrDue) {
            0.0
        } else {
            (received - netTotal).coerceAtLeast(0.0)
        }
        val previousDue = if (isCreditOrDue) {
            when {
                sale.previousBalance > 0.005 -> sale.previousBalance
                customerRunningBalance != null && customerRunningBalance > due + 0.005 ->
                    (customerRunningBalance - due).coerceAtLeast(0.0)
                else -> 0.0
            }
        } else {
            0.0
        }
        val totalDue = if (isCreditOrDue) {
            (previousDue + due).coerceAtLeast(due)
        } else {
            0.0
        }

        return ReceiptTotals(
            subtotal = subtotal,
            discount = discount,
            roundOff = roundOff,
            netTotal = netTotal,
            received = received,
            change = change,
            due = due,
            isCreditOrDue = isCreditOrDue,
            previousDue = previousDue,
            totalDue = totalDue
        )
    }

    /**
     * Converts western digits in a string to Bengali digits if enabled.
     */
    fun toBengaliDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(BENGALI_DIGITS[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Formats currency with ₹ symbol and optional Bengali digits.
     */
    fun formatCurrency(amount: Double, isBengali: Boolean): String {
        val str = String.format(Locale.US, "₹%.2f", amount)
        return if (isBengali) toBengaliDigits(str) else str
    }

    /**
     * Formats signed currency for Round off (+₹0.40, -₹0.25, ₹0.00).
     */
    fun formatSignedCurrency(amount: Double, isBengali: Boolean): String {
        val formattedAbs = formatCurrency(abs(amount), isBengali)
        return when {
            amount > 0.005 -> "+$formattedAbs"
            amount < -0.005 -> "-$formattedAbs"
            else -> formatCurrency(0.0, isBengali)
        }
    }

    /**
     * Formats discount amount (-₹10.00 when positive, ₹0.00 when zero).
     */
    fun formatDiscount(discount: Double, isBengali: Boolean): String {
        return if (discount > 0.005) {
            "-${formatCurrency(discount, isBengali)}"
        } else {
            formatCurrency(0.0, isBengali)
        }
    }

    /**
     * Translates payment mode strictly from CASH, UPI, CREDIT, HOLD.
     */
    fun translatePaymentMode(mode: String, isBengali: Boolean): String {
        return when (mode.uppercase(Locale.ROOT)) {
            "CASH" -> if (isBengali) "নগদ (CASH)" else "CASH"
            "UPI" -> if (isBengali) "ইউপিআই (UPI)" else "UPI"
            "CREDIT" -> if (isBengali) "বাকি খাতা (CREDIT)" else "CREDIT (KHATA)"
            "HOLD" -> if (isBengali) "হোল্ড (HOLD)" else "HOLD"
            else -> mode
        }
    }

    fun phoneLabel(isBengali: Boolean): String =
        if (isBengali) "ফোন:" else "Ph:"

    fun billNoLabel(isBengali: Boolean): String =
        if (isBengali) "বিল নং:" else "Bill No:"

    fun dateLabel(isBengali: Boolean): String =
        if (isBengali) "তারিখ ও সময়:" else "Date & Time:"

    fun customerLabel(isBengali: Boolean): String =
        if (isBengali) "ক্রেতা:" else "Customer:"

    fun walkInCustomer(isBengali: Boolean): String =
        if (isBengali) "খুচরা ক্রেতা" else "Walk-in Customer"

    fun staffLabel(isBengali: Boolean): String =
        if (isBengali) "কর্মী:" else "Staff:"

    fun itemCol(isBengali: Boolean): String =
        if (isBengali) "পণ্য" else "Item"

    fun qtyCol(isBengali: Boolean): String =
        if (isBengali) "পরিমাণ" else "Qty"

    fun rateCol(isBengali: Boolean): String =
        if (isBengali) "দর" else "Rate"

    fun totalCol(isBengali: Boolean): String =
        if (isBengali) "মোট" else "Total"

    fun subtotalLabel(isBengali: Boolean): String =
        if (isBengali) "উপ-মোট:" else "Subtotal:"

    fun discountLabel(isBengali: Boolean): String =
        if (isBengali) "ছাড়:" else "Discount:"

    fun discountLabel(sale: Sale, isBengali: Boolean): String {
        if (sale.discount > 0.005 &&
            sale.discountType.equals(BillDiscountType.PERCENT.name, ignoreCase = true) &&
            sale.discountValue > 0.0
        ) {
            val pctRaw = BillDiscountCalculator.formatInputNumber(sale.discountValue)
            val pctDisplay = if (isBengali) toBengaliDigits(pctRaw) else pctRaw
            return if (isBengali) "ছাড় ($pctDisplay%):" else "Discount ($pctDisplay%):"
        }
        return discountLabel(isBengali)
    }

    fun roundOffLabel(isBengali: Boolean): String =
        if (isBengali) "রাউন্ড অফ:" else "Round off:"

    fun netTotalLabel(isBengali: Boolean): String =
        if (isBengali) "নিট মোট:" else "Net Total:"

    fun netPayableLabel(isBengali: Boolean): String = netTotalLabel(isBengali)

    fun paymentModeLabel(isBengali: Boolean): String =
        if (isBengali) "পেমেন্ট মাধ্যম:" else "Payment Mode:"

    fun cashReceivedLabel(isBengali: Boolean): String =
        if (isBengali) "প্রাপ্ত টাকা:" else "Received:"

    fun changeLabel(isBengali: Boolean): String =
        if (isBengali) "ফেরত টাকা:" else "Change:"

    fun dueAmountLabel(isBengali: Boolean): String =
        if (isBengali) "বকেয়া:" else "Due:"

    fun previousDueLabel(isBengali: Boolean): String =
        if (isBengali) "পূর্বের বকেয়া:" else "Previous due:"

    fun totalDueLabel(isBengali: Boolean): String =
        if (isBengali) "মোট বকেয়া:" else "Total due:"

    fun footerMessage(isBengali: Boolean): String =
        if (isBengali) "ধন্যবাদ! আবার আসবেন।" else "Thank you for shopping with us!"

    /**
     * Computes total customer savings from item MRP markdowns plus bill-level/offer discount.
     */
    fun calculateOfferSavings(sale: Sale, items: List<SaleItem>): Double {
        val mrpSavings = items.sumOf { item ->
            if (item.mrp > item.unitPrice && item.mrp > 0.0) {
                (item.mrp - item.unitPrice) * item.quantity
            } else {
                0.0
            }
        }
        return (mrpSavings + sale.discount.coerceAtLeast(0.0)).coerceAtLeast(0.0)
    }

    /**
     * Formats date/time matching the chosen language's digit style.
     */
    fun formatDateTime(epochMillis: Long, isBengali: Boolean): String {
        val raw = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US).format(Date(epochMillis))
        return if (isBengali) toBengaliDigits(raw) else raw
    }

    /**
     * Formats optional phone header line in the chosen language's digit style.
     */
    fun formatPhoneLine(phone: String, isBengali: Boolean): String {
        val clean = phone.trim()
        if (clean.isBlank()) return ""
        val digits = if (isBengali) toBengaliDigits(clean) else clean
        return "${phoneLabel(isBengali)} $digits"
    }

    /**
     * Formats line 2 left text of a thermal receipt item row: e.g. "2 kg x ₹28.00".
     */
    fun formatThermalQtyTimesRate(
        quantity: Double,
        unitType: String,
        unitPrice: Double,
        isBengali: Boolean
    ): String {
        val qtyWithUnit = formatQuantityWithUnit(quantity, unitType, isBengali)
        val rate = formatCurrency(unitPrice, isBengali)
        return "$qtyWithUnit x $rate"
    }

    fun thermalDateLabel(isBengali: Boolean): String =
        if (isBengali) "তারিখ:" else "Date:"

    fun thermalSubtotalLabel(isBengali: Boolean): String =
        if (isBengali) "উপ-মোট" else "Subtotal"

    fun thermalDiscountLabel(isBengali: Boolean): String =
        if (isBengali) "ছাড়" else "Discount"

    fun thermalDiscountLabel(sale: Sale, isBengali: Boolean): String {
        if (sale.discount > 0.005 &&
            sale.discountType.equals(BillDiscountType.PERCENT.name, ignoreCase = true) &&
            sale.discountValue > 0.0
        ) {
            val pctRaw = BillDiscountCalculator.formatInputNumber(sale.discountValue)
            val pctDisplay = if (isBengali) toBengaliDigits(pctRaw) else pctRaw
            return if (isBengali) "ছাড় ($pctDisplay%)" else "Discount ($pctDisplay%)"
        }
        return thermalDiscountLabel(isBengali)
    }

    fun thermalRoundOffLabel(isBengali: Boolean): String =
        if (isBengali) "রাউন্ড অফ" else "Round off"

    fun thermalNetTotalLabel(isBengali: Boolean): String =
        if (isBengali) "নিট মোট" else "NET TOTAL"

    fun thermalReceivedLabel(isBengali: Boolean): String =
        if (isBengali) "প্রাপ্ত টাকা" else "Received"

    fun thermalChangeLabel(isBengali: Boolean): String =
        if (isBengali) "ফেরত টাকা" else "Change"

    fun thermalDueLabel(isBengali: Boolean): String =
        if (isBengali) "বকেয়া" else "Due"

    fun thermalPreviousDueLabel(isBengali: Boolean): String =
        if (isBengali) "পূর্বের বকেয়া" else "Previous due"

    fun thermalTotalDueLabel(isBengali: Boolean): String =
        if (isBengali) "মোট বকেয়া" else "Total due"

    fun thermalPaymentModeLabel(isBengali: Boolean): String =
        if (isBengali) "পেমেন্ট মাধ্যম" else "Payment Mode"

    /**
     * Strictly single-language payment mode label for thermal receipts (no dual-language parentheses).
     */
    fun thermalPaymentModeValue(mode: String, isBengali: Boolean): String {
        return when (mode.uppercase(Locale.ROOT)) {
            "CASH" -> if (isBengali) "নগদ" else "CASH"
            "UPI" -> if (isBengali) "ইউপিআই" else "UPI"
            "CREDIT" -> if (isBengali) "বাকি (খাতা)" else "CREDIT"
            "HOLD" -> if (isBengali) "হোল্ড" else "HOLD"
            else -> mode
        }
    }

    fun thermalItemsCountLine(itemCount: Int, isBengali: Boolean): String {
        val countStr = if (isBengali) toBengaliDigits(itemCount.toString()) else itemCount.toString()
        return if (isBengali) "আইটেম: $countStr" else "Items: $countStr"
    }

    fun thermalYouSavedLine(savings: Double, isBengali: Boolean): String {
        val amountStr = formatCurrency(savings, isBengali)
        return if (isBengali) "আপনার সাশ্রয়: $amountStr" else "You saved $amountStr"
    }

    fun thermalFooterMessage(isBengali: Boolean): String =
        if (isBengali) "ধন্যবাদ! আবার আসবেন।" else "Thank you! Visit again."

    /**
     * Resolves the best product name given language preference.
     */
    fun getItemName(item: SaleItem, isBengali: Boolean): String {
        return if (isBengali && item.productNameBn.isNotBlank()) {
            item.productNameBn
        } else {
            item.productNameEn.ifBlank { item.productNameBn }
        }
    }

    /**
     * Formats plain text receipt for WhatsApp, SMS, and system share using the saved store profile.
     * Returns empty string for an empty bill.
     */
    fun buildFormattedReceiptText(
        context: Context,
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean
    ): String {
        val profile = StorePreferences.getReceiptStoreProfile(context)
        return buildFormattedReceiptText(sale, items, isBengali, profile)
    }

    /**
     * Formats plain text receipt with exact required layout and zero GST/tax lines:
     * header (saved store profile), bill number and date & time, customer name,
     * items table (name, quantity with unit, rate, total), Subtotal, Discount, Round off,
     * Net Total, Received, Change or Due, payment mode, and thank-you line.
     */
    fun buildFormattedReceiptText(
        sale: Sale,
        items: List<SaleItem>,
        isBengali: Boolean,
        storeProfile: ReceiptStoreProfile = ReceiptStoreProfile(),
        customerRunningBalance: Double? = null
    ): String {
        if (items.isEmpty()) return ""

        val dateFormat = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US)
        val dateStr = dateFormat.format(Date(sale.datetime))
        val billNo = formatBillNumber(sale.id)
        val totals = calculateTotals(sale, items, customerRunningBalance)
        val headerLines = resolveHeaderLines(storeProfile, isBengali)

        val sb = StringBuilder()

        // 1. Header (store name, optional address, optional phone)
        headerLines.forEachIndexed { idx, line ->
            if (idx == 0) {
                sb.appendLine("*$line*")
            } else {
                sb.appendLine(line)
            }
        }
        sb.appendLine("--------------------------------")

        // 2. Bill number and date & time
        sb.appendLine("${billNoLabel(isBengali)} $billNo")
        sb.appendLine("${dateLabel(isBengali)} $dateStr")

        // 3. Customer name
        val custName = if (sale.customerName.isNotBlank()) sale.customerName else walkInCustomer(isBengali)
        sb.appendLine("${customerLabel(isBengali)} $custName")
        val onlineOrderLabel = OnlineOrderSaleHelper.extractOnlineOrderLabel(sale)
        if (onlineOrderLabel != null) {
            sb.appendLine(onlineOrderLabel)
        }
        sb.appendLine("--------------------------------")

        // 4. Items table: name, quantity with unit, rate, total
        sb.appendLine("${itemCol(isBengali)} | ${qtyCol(isBengali)} | ${rateCol(isBengali)} | ${totalCol(isBengali)}")
        sb.appendLine("--------------------------------")
        for (item in items) {
            val name = getItemName(item, isBengali)
            val qtyWithUnit = formatQuantityWithUnit(item.quantity, item.unitType, isBengali)
            val rateStr = formatCurrency(item.unitPrice, isBengali)
            val totalStr = formatCurrency(item.subtotal, isBengali)
            sb.appendLine(name)
            sb.appendLine("  $qtyWithUnit  x  $rateStr  =  $totalStr")
        }

        // 5. Totals: Subtotal, Discount, Round off, Net Total, Received, Change or Due, Payment Mode, Thank-you line
        sb.appendLine("--------------------------------")
        sb.appendLine("${subtotalLabel(isBengali)} ${formatCurrency(totals.subtotal, isBengali)}")
        sb.appendLine("${discountLabel(sale, isBengali)} ${formatDiscount(totals.discount, isBengali)}")
        sb.appendLine("${roundOffLabel(isBengali)} ${formatSignedCurrency(totals.roundOff, isBengali)}")
        sb.appendLine("*${netTotalLabel(isBengali)} ${formatCurrency(totals.netTotal, isBengali)}*")
        sb.appendLine("${cashReceivedLabel(isBengali)} ${formatCurrency(totals.received, isBengali)}")
        if (totals.isCreditOrDue) {
            sb.appendLine("*${dueAmountLabel(isBengali)} ${formatCurrency(totals.due, isBengali)}*")
            sb.appendLine("${previousDueLabel(isBengali)} ${formatCurrency(totals.previousDue, isBengali)}")
            sb.appendLine("*${totalDueLabel(isBengali)} ${formatCurrency(totals.totalDue, isBengali)}*")
        } else {
            sb.appendLine("${changeLabel(isBengali)} ${formatCurrency(totals.change, isBengali)}")
        }
        sb.appendLine("${paymentModeLabel(isBengali)} ${translatePaymentMode(sale.paymentMode, isBengali)}")
        sb.appendLine("--------------------------------")
        sb.appendLine(footerMessage(isBengali))

        return sb.toString().trimEnd()
    }

    fun thermalUpiQrCaption(isDuePayment: Boolean, isBengali: Boolean): String = when {
        isDuePayment && isBengali -> "বকেয়া পরিশোধ করতে স্ক্যান করুন"
        isDuePayment -> "Scan to pay due"
        isBengali -> "পেমেন্ট করতে স্ক্যান করুন"
        else -> "Scan to pay"
    }

    fun thermalUpiPayAmountLine(amount: Double, isBengali: Boolean): String {
        val amountStr = formatCurrency(amount, isBengali)
        return if (isBengali) "পরিশোধ করুন $amountStr" else "Pay $amountStr"
    }

    fun thermalUpiIdLine(upiVpa: String): String = "UPI ID: ${upiVpa.trim()}"
}
