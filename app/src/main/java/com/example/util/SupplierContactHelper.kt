package com.example.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Shared supplier phone formatting, dialer (`ACTION_DIAL`), and WhatsApp (`wa.me`) helper.
 * Uses zero-permission [Intent.ACTION_DIAL] so dual-SIM users can choose their SIM safely
 * without requesting `CALL_PHONE`.
 */
object SupplierContactHelper {

    /**
     * Formats a supplier phone number consistently with the customer ledger (`+91XXXXXXXXXX`
     * when valid 10-digit Indian number, falling back to trimmed raw text or empty string).
     */
    fun formatDisplayPhone(rawPhone: String?): String {
        return CustomerNotificationService.formatDisplayPhone(rawPhone)
    }

    /**
     * Builds a `tel:` URI string suitable for [Intent.ACTION_DIAL].
     * Prefers unified Indian E.164 normalization (`+91XXXXXXXXXX`) and falls back to cleaned
     * digits (preserving an optional leading `+`) for landlines or short numbers with >= 3 digits.
     */
    fun buildDialUriString(rawPhone: String?): String? {
        val raw = rawPhone?.trim().orEmpty()
        if (raw.isEmpty()) return null

        val normalized = CustomerNotificationService.normalizePhoneNumber(raw)
        if (normalized != null) {
            return "tel:$normalized"
        }

        val hasLeadingPlus = raw.startsWith("+")
        val digitsOnly = raw.replace(Regex("[^0-9]"), "")
        if (digitsOnly.length < 3 || digitsOnly.all { it == '0' }) return null
        return if (hasLeadingPlus) "tel:+$digitsOnly" else "tel:$digitsOnly"
    }

    /**
     * Builds a `https://wa.me/91XXXXXXXXXX` URL when [rawPhone] normalizes to a valid 10-digit
     * Indian phone number, or returns `null` otherwise.
     */
    fun buildWhatsAppUriString(rawPhone: String?): String? {
        val normalized = CustomerNotificationService.normalizePhoneNumber(rawPhone) ?: return null
        val waDigits = normalized.removePrefix("+")
        if (waDigits.isBlank()) return null
        return "https://wa.me/$waDigits"
    }

    /**
     * Opens the system phone dialer pre-filled with the supplier's number using [Intent.ACTION_DIAL].
     * Shows a graceful bilingual toast if the phone number is invalid or no dialer app is installed.
     */
    fun dialSupplier(
        context: Context,
        rawPhone: String?,
        isBn: Boolean = false
    ): Boolean {
        val dialUri = buildDialUriString(rawPhone)
        if (dialUri == null) {
            Toast.makeText(
                context,
                if (isBn) "কোনো বৈধ ফোন নম্বর নেই" else "No valid phone number available",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }

        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse(dialUri)).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                if (isBn) "কোনো ফোন ডায়ালার অ্যাপ পাওয়া যায়নি" else "No phone dialer app found on this device",
                Toast.LENGTH_SHORT
            ).show()
            false
        } catch (_: Exception) {
            Toast.makeText(
                context,
                if (isBn) "ডায়ালার খোলা যায়নি" else "Unable to open phone dialer",
                Toast.LENGTH_SHORT
            ).show()
            false
        }
    }

    /**
     * Opens a WhatsApp chat with the supplier via `https://wa.me/91XXXXXXXXXX`.
     * Shows a graceful bilingual toast if the number is not a valid 10-digit mobile or WhatsApp cannot open.
     */
    fun openSupplierWhatsApp(
        context: Context,
        rawPhone: String?,
        isBn: Boolean = false
    ): Boolean {
        val waUrl = buildWhatsAppUriString(rawPhone)
        if (waUrl == null) {
            Toast.makeText(
                context,
                if (isBn) "হোয়াটসঅ্যাপের জন্য বৈধ ১০ সংখ্যার নম্বর প্রয়োজন" else "Valid 10-digit phone number required for WhatsApp",
                Toast.LENGTH_SHORT
            ).show()
            return false
        }

        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                if (isBn) "হোয়াটসঅ্যাপ বা ব্রাউজার পাওয়া যায়নি" else "No app found to open WhatsApp",
                Toast.LENGTH_SHORT
            ).show()
            false
        } catch (_: Exception) {
            Toast.makeText(
                context,
                if (isBn) "হোয়াটসঅ্যাপ খোলা যায়নি" else "Unable to open WhatsApp",
                Toast.LENGTH_SHORT
            ).show()
            false
        }
    }
}
