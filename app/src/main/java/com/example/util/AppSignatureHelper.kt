package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.widget.Toast
import java.security.MessageDigest

data class AppSigningInfo(
    val packageName: String,
    val sha1: String,
    val sha256: String
)

object AppSignatureHelper {

    fun getAppSigningInfo(context: Context): AppSigningInfo {
        val (sha1, sha256) = getAppSignatures(context)
        return AppSigningInfo(
            packageName = context.packageName,
            sha1 = sha1,
            sha256 = sha256
        )
    }

    fun getAppSignatures(context: Context): Pair<String, String> {
        return try {
            val pm = context.packageManager
            val packageName = context.packageName
            val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = packageInfo.signingInfo
                if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) {
                        signingInfo.apkContentsSigners
                    } else {
                        signingInfo.signingCertificateHistory
                    }
                } else null
            } else {
                @Suppress("DEPRECATION")
                val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                packageInfo.signatures
            }

            val sig = signatures?.firstOrNull()
            if (sig != null) {
                val bytes = sig.toByteArray()
                val sha1 = MessageDigest.getInstance("SHA-1")
                    .digest(bytes)
                    .joinToString(":") { "%02X".format(it) }
                val sha256 = MessageDigest.getInstance("SHA-256")
                    .digest(bytes)
                    .joinToString(":") { "%02X".format(it) }
                Pair(sha1, sha256)
            } else {
                Pair("Not Available", "Not Available")
            }
        } catch (e: Exception) {
            val err = e.localizedMessage ?: "error"
            Pair("Unavailable ($err)", "Unavailable ($err)")
        }
    }

    fun copyToClipboard(
        context: Context,
        label: String,
        value: String,
        toastMessage: String
    ) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }
}
