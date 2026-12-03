package com.example.util

data class CloudServerDiagnostics(
    val projectId: String,
    val databaseId: String = "(default)",
    val cloudProducts: Int = 0,
    val cloudBatches: Int = 0,
    val cloudCustomers: Int = 0,
    val cloudSales: Int = 0,
    val localProducts: Int = 0,
    val localBatches: Int = 0,
    val localCustomers: Int = 0,
    val localSales: Int = 0,
    val checkedAtMs: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
    val rawServerError: String? = null,
    val failingOperation: String? = null,
    val authEmail: String = "",
    val authUid: String = "",
    val emailVerified: Boolean? = null,
    val signInProvider: String = "",
    val buildVariant: String = "",
    val appCheckProvider: String = "",
    val appCheckStatus: String = "",
    val appCheckDebugToken: String? = null,
    val appCheckFailed: Boolean = false,
    val isQuotaPaused: Boolean = false,
    val quotaPausedUntilMs: Long = 0L
) {
    val isCloudReachable: Boolean
        get() = !isQuotaPaused && errorMessage.isNullOrBlank()

    val hasAnyCloudData: Boolean
        get() = cloudProducts > 0 || cloudBatches > 0 || cloudCustomers > 0 || cloudSales > 0

    val hasAnyLocalData: Boolean
        get() = localProducts > 0 || localBatches > 0 || localCustomers > 0 || localSales > 0

    fun databaseDisplayLabel(isBn: Boolean = false): String =
        com.example.data.firestore.FirestoreProvider.formatDatabaseBadgeLabel(databaseId, isBn)

    fun databaseConsoleNote(isBn: Boolean = false): String {
        val cleanDb = databaseId.trim().ifBlank { "(default)" }
        return if (cleanDb == "(default)") {
            if (isBn) {
                "ফায়ারবেস প্রজেক্ট '$projectId'-এর (default) ডাটাবেজে ডেটা সংরক্ষিত আছে।"
            } else {
                "Data is stored in the (default) Firestore database of project '$projectId'."
            }
        } else {
            if (isBn) {
                "দ্রষ্টব্য: আপনার ডেটা Firebase Console-এর '(default)' নয়, বরং নামযুক্ত ডাটাবেজ '$cleanDb'-এ আছে। ফ্রি Spark দৈনিক কোটা প্রজেক্ট '$projectId'-এর সব ডাটাবেজের মধ্যে ভাগ করা থাকে।"
            } else {
                "Note: Live data is stored in named database '$cleanDb', not '(default)' in Firebase Console. Free Spark daily limits are shared across all databases in '$projectId'."
            }
        }
    }

    fun toClipboardReport(): String = buildString {
        appendLine("=== KMVS CLOUD SYNC DIAGNOSTICS ===")
        appendLine("Firebase Project: $projectId")
        appendLine("Firestore Database ID: $databaseId")
        appendLine("Quota Circuit Paused: $isQuotaPaused")
        appendLine("Build Variant: ${buildVariant.ifBlank { "Unknown" }}")
        appendLine("Auth Email: ${authEmail.ifBlank { "Not signed in" }}")
        appendLine("Auth UID: ${authUid.ifBlank { "N/A" }}")
        appendLine("Email Verified Claim: ${emailVerified?.toString() ?: "Unknown"}")
        appendLine("Sign-In Provider: ${signInProvider.ifBlank { "Unknown" }}")
        appendLine("App Check Provider: ${appCheckProvider.ifBlank { "Unknown" }}")
        appendLine("App Check Status: ${appCheckStatus.ifBlank { "Not probed" }}")
        if (!appCheckDebugToken.isNullOrBlank()) {
            appendLine("Local App Check Debug Token: $appCheckDebugToken")
        }
        if (!failingOperation.isNullOrBlank()) {
            appendLine("Failing Operation: $failingOperation")
        }
        if (!rawServerError.isNullOrBlank()) {
            appendLine("Raw Server Error: $rawServerError")
        } else if (!errorMessage.isNullOrBlank()) {
            appendLine("Error: $errorMessage")
        }
        appendLine("Counts (Cloud / Phone): Products=$cloudProducts/$localProducts, Batches=$cloudBatches/$localBatches, Customers=$cloudCustomers/$localCustomers, Sales=$cloudSales/$localSales")
    }
}

sealed class CloudDiagnosticsUiState {
    data object Idle : CloudDiagnosticsUiState()
    data object Checking : CloudDiagnosticsUiState()
    data class Loaded(val diagnostics: CloudServerDiagnostics) : CloudDiagnosticsUiState()
    data class Error(val message: String, val projectId: String = "kmvs-49221") : CloudDiagnosticsUiState()
}

enum class CloudDiagnosticGuidanceKind {
    CLOUD_HAS_ITEMS_READY_TO_PULL,
    CLOUD_AND_LOCAL_IN_SYNC,
    CLOUD_EMPTY_NEEDS_RESTORE,
    LOCAL_AWAITING_UPLOAD,
    BOTH_SIDES_DIFFER,
    CLOUD_QUOTA_PAUSED,
    CLOUD_UNREACHABLE
}

data class CloudDiagnosticGuidance(
    val kind: CloudDiagnosticGuidanceKind,
    val messageEn: String,
    val messageBn: String
) {
    fun message(isBn: Boolean): String = if (isBn) messageBn else messageEn
}

object CloudDiagnosticsEvaluator {

    private data class CollectionDiff(
        val labelEn: String,
        val labelBn: String,
        val cloud: Int,
        val local: Int
    )

    fun evaluate(
        d: CloudServerDiagnostics,
        nowMillis: Long = System.currentTimeMillis()
    ): CloudDiagnosticGuidance {
        val rawText = d.rawServerError ?: d.errorMessage
        val isHardQuota = d.isQuotaPaused || QuotaResetCalculator.isHardQuotaExhaustedError(rawText)

        if (isHardQuota) {
            val countdown = QuotaResetCalculator.computeNextReset(nowMillis)
            return CloudDiagnosticGuidance(
                kind = CloudDiagnosticGuidanceKind.CLOUD_QUOTA_PAUSED,
                messageEn = "Cloud sync is paused because Firebase free Spark daily quota was reached (resets in ${countdown.formattedHms} at ${countdown.localResetTimeFormatted}). Billing continues offline on this device. To move all old bills between devices right now with 0 quota, use Settings → Cloud & Backup → Backup JSON (.json) transfer.",
                messageBn = "ফায়ারবেস ফ্রি Spark দৈনিক কোটা পূর্ণ হওয়ায় ক্লাউড সিঙ্ক বিরতিতে আছে (${countdown.formattedHms} পর ${countdown.localResetTimeFormatted}-এ রিসেট হবে)। এই ডিভাইসে বিলিং অফলাইনে চালু থাকবে। ০ কোটায় পুরনো সব বিল এখনই অন্য ডিভাইসে নিতে Settings → Cloud & Backup → Backup JSON (.json) ব্যবহার করুন।"
            )
        }

        if (!d.isCloudReachable) {
            val rawLower = rawText.orEmpty().lowercase()
            val isPermissionError = rawLower.contains("permission_denied") ||
                rawLower.contains("missing or insufficient permissions") ||
                rawLower.contains("permission denied")
            if (isPermissionError && d.appCheckFailed) {
                return CloudDiagnosticGuidance(
                    kind = CloudDiagnosticGuidanceKind.CLOUD_UNREACHABLE,
                    messageEn = "App Check attestation failed on this ${d.buildVariant.ifBlank { "local" }} build (${d.appCheckStatus}). Register the Debug Token shown below in Firebase Console → App Check → Manage debug tokens, or disable App Check enforcement for Cloud Firestore.",
                    messageBn = "এই ${d.buildVariant.ifBlank { "লোকাল" }} বিল্ডে App Check যাচাই ব্যর্থ হয়েছে (${d.appCheckStatus})। নিচের Debug Token-টি Firebase Console → App Check → Manage debug tokens-এ যোগ করুন অথবা Cloud Firestore-এর App Check enforcement বন্ধ করুন।"
                )
            }
            if (isPermissionError && d.emailVerified == false && !d.signInProvider.equals("google.com", ignoreCase = true)) {
                return CloudDiagnosticGuidance(
                    kind = CloudDiagnosticGuidanceKind.CLOUD_UNREACHABLE,
                    messageEn = "Firebase Auth token reports email_verified = false for ${d.authEmail}. Sign out and sign back in using the Google Sign-In button so Firestore receives a verified Google token.",
                    messageBn = "${d.authEmail}-এর টোকেনে email_verified = false দেখাচ্ছে। সাইন আউট করে Google Sign-In বাটন দিয়ে আবার লগইন করুন।"
                )
            }
            val friendly = FirestoreSyncErrorHelper.classifyMessage(rawText, nowMillis)
            return CloudDiagnosticGuidance(
                kind = CloudDiagnosticGuidanceKind.CLOUD_UNREACHABLE,
                messageEn = friendly.messageEn,
                messageBn = friendly.messageBn
            )
        }

        val targetEn = "${d.projectId} (${d.databaseDisplayLabel(false)})"
        val targetBn = "${d.projectId} (${d.databaseDisplayLabel(true)})"

        val diffs = listOf(
            CollectionDiff("Products", "পণ্য", d.cloudProducts, d.localProducts),
            CollectionDiff("Batches", "ব্যাচ", d.cloudBatches, d.localBatches),
            CollectionDiff("Customers", "গ্রাহক", d.cloudCustomers, d.localCustomers),
            CollectionDiff("POS Bills", "POS বিল", d.cloudSales, d.localSales)
        )

        val localAhead = diffs.filter { it.local > it.cloud }
        val cloudAhead = diffs.filter { it.cloud > it.local }

        return when {
            !d.hasAnyCloudData && !d.hasAnyLocalData -> CloudDiagnosticGuidance(
                kind = CloudDiagnosticGuidanceKind.CLOUD_EMPTY_NEEDS_RESTORE,
                messageEn = "Firebase '$targetEn' currently has 0 records (fresh database or cleared). Go to Settings → Cloud & Backup → Restore Backup or Transfer Previous App Data.",
                messageBn = "ফায়ারবেস '$targetBn'-এ বর্তমানে ০টি রেকর্ড আছে (নতুন ডাটাবেজ বা মুছে ফেলা হয়েছে)। Settings → Cloud & Backup → Restore Backup বা Transfer Previous App Data ব্যবহার করুন।"
            )

            localAhead.isNotEmpty() && cloudAhead.isNotEmpty() -> {
                val localSummaryEn = localAhead.joinToString(", ") { "${it.labelEn} (${it.local} vs ${it.cloud})" }
                val cloudSummaryEn = cloudAhead.joinToString(", ") { "${it.labelEn} (${it.cloud} vs ${it.local})" }
                val localSummaryBn = localAhead.joinToString(", ") { "${it.labelBn} (${it.local} বনাম ${it.cloud})" }
                val cloudSummaryBn = cloudAhead.joinToString(", ") { "${it.labelBn} (${it.cloud} বনাম ${it.local})" }
                CloudDiagnosticGuidance(
                    kind = CloudDiagnosticGuidanceKind.BOTH_SIDES_DIFFER,
                    messageEn = "Device and Cloud have different counts — Device has more $localSummaryEn; Cloud has more $cloudSummaryEn. Use 'Force Upload to Cloud' or 'Pull from Cloud' below to align them.",
                    messageBn = "ডিভাইস ও ক্লাউডের সংখ্যা ভিন্ন — ডিভাইসে বেশি আছে: $localSummaryBn; ক্লাউডে বেশি আছে: $cloudSummaryBn। নিচের 'ক্লাউডে আপলোড' বা 'ক্লাউড থেকে আনুন' বাটন ব্যবহার করুন।"
                )
            }

            localAhead.isNotEmpty() -> {
                val localSummaryEn = localAhead.joinToString(", ") { "${it.labelEn} (${it.local} local vs ${it.cloud} cloud)" }
                val localSummaryBn = localAhead.joinToString(", ") { "${it.labelBn} (ডিভাইস ${it.local} বনাম ক্লাউড ${it.cloud})" }
                val totalPendingApprox = localAhead.sumOf { (it.local - it.cloud).coerceAtLeast(0) }
                CloudDiagnosticGuidance(
                    kind = CloudDiagnosticGuidanceKind.LOCAL_AWAITING_UPLOAD,
                    messageEn = "Local device has ~$totalPendingApprox records waiting to upload to '$targetEn': $localSummaryEn. Tap 'Force Upload to Cloud' to upload in daily quota-safe batches (or transfer instantly via Backup JSON).",
                    messageBn = "এই ডিভাইসে ~$totalPendingApprox টি রেকর্ড '$targetBn'-এ আপলোডের অপেক্ষায় আছে: $localSummaryBn। দৈনিক কোটা-সুরক্ষিত ব্যাচে আপলোড করতে 'ক্লাউডে আপলোড' ট্যাপ করুন (অথবা Backup JSON ব্যবহার করুন)।"
                )
            }

            cloudAhead.isNotEmpty() -> {
                val cloudSummaryEn = cloudAhead.joinToString(", ") { "${it.labelEn} (${it.cloud} cloud vs ${it.local} local)" }
                val cloudSummaryBn = cloudAhead.joinToString(", ") { "${it.labelBn} (ক্লাউড ${it.cloud} বনাম ডিভাইস ${it.local})" }
                CloudDiagnosticGuidance(
                    kind = CloudDiagnosticGuidanceKind.CLOUD_HAS_ITEMS_READY_TO_PULL,
                    messageEn = "Firebase ($targetEn) has newer records ready to pull: $cloudSummaryEn. Tap 'Pull from Cloud' to download them onto this device.",
                    messageBn = "ফায়ারবেসে ($targetBn) আরও রেকর্ড পাওয়া গেছে: $cloudSummaryBn। এই ডিভাইসে আনতে 'ক্লাউড থেকে আনুন' ট্যাপ করুন।"
                )
            }

            else -> CloudDiagnosticGuidance(
                kind = CloudDiagnosticGuidanceKind.CLOUD_AND_LOCAL_IN_SYNC,
                messageEn = "Connected to '$targetEn' — All counts are aligned (${d.cloudProducts} products, ${d.cloudBatches} batches, ${d.cloudCustomers} customers, ${d.cloudSales} POS bills).",
                messageBn = "'$targetBn'-এর সাথে যুক্ত — ক্লাউড এবং ডিভাইসের সব ডেটা সমান আছে (${d.cloudProducts}টি পণ্য, ${d.cloudBatches}টি ব্যাচ, ${d.cloudCustomers}জন গ্রাহক, ${d.cloudSales}টি POS বিল)।"
            )
        }
    }
}
