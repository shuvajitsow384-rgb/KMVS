package com.example.util

import android.content.Context
import androidx.annotation.VisibleForTesting

/**
 * Identifies whether the current device is the store tablet (`smallestScreenWidthDp >= 600`)
 * or a companion phone so (default) database migration uploads run strictly from the tablet
 * after explicit user confirmation.
 */
object DeviceRoleHelper {
    const val TABLET_MIN_SMALLEST_WIDTH_DP = 600

    @Volatile
    private var testOverrideIsTablet: Boolean? = null

    fun isTabletDevice(context: Context): Boolean {
        testOverrideIsTablet?.let { return it }
        val swDp = runCatching { context.resources.configuration.smallestScreenWidthDp }.getOrDefault(0)
        return swDp >= TABLET_MIN_SMALLEST_WIDTH_DP
    }

    fun deviceRoleLabel(context: Context, isBn: Boolean = false): String {
        val tablet = isTabletDevice(context)
        return if (isBn) {
            if (tablet) "ট্যাবলেট" else "ফোন"
        } else {
            if (tablet) "Tablet" else "Phone"
        }
    }

    @VisibleForTesting
    fun setIsTabletOverrideForTest(isTablet: Boolean?) {
        testOverrideIsTablet = isTablet
    }
}
