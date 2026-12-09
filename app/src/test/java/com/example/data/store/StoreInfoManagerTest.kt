package com.example.data.store

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.StoreSettingsProfile
import com.example.ui.screens.StorePreferences
import com.example.util.ThermalPrintingService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreInfoManagerTest {

    @Test
    fun `store preferences never hardcode upi vpa and default footer feed to 20mm universal`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Default UPI VPA must be blank, never hardcoded
        assertEquals("", StorePreferences.getUpiId(context))
        assertEquals("", StorePreferences.getReceiptStoreProfile(context).upiVpa)

        // Legacy hardcoded placeholders must be sanitized away
        StorePreferences.setUpiId(context, "kalimata.store@upi")
        assertEquals("", StorePreferences.getUpiId(context))
        StorePreferences.setUpiId(context, "kalimata@upi")
        assertEquals("", StorePreferences.getUpiId(context))

        // Valid merchant VPA is preserved
        StorePreferences.setUpiId(context, "realmerchant@okaxis")
        assertEquals("realmerchant@okaxis", StorePreferences.getUpiId(context))

        // Default paper feed is 20 mm with Universal raster+LF mode
        assertEquals(20, StorePreferences.getPaperFeedMm(context))
        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
            StorePreferences.getPaperFeedCommandMode(context)
        )

        // Legacy non-explicit "ESC_J" stored from older installs auto-upgrades to UNIVERSAL_RASTER_LF
        context.getSharedPreferences("store_prefs", Context.MODE_PRIVATE).edit()
            .putString("paper_feed_command_mode", "ESC_J")
            .remove("paper_feed_mode_v2_explicit")
            .commit()
        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
            StorePreferences.getPaperFeedCommandMode(context)
        )

        // Explicit user selection of ESC_J or ESC_D is preserved
        StorePreferences.setPaperFeedCommandMode(
            context,
            ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS,
            explicit = true
        )
        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS,
            StorePreferences.getPaperFeedCommandMode(context)
        )

        StorePreferences.setPaperFeedMm(context, 25)
        StorePreferences.setPaperFeedCommandMode(
            context,
            ThermalPrintingService.PaperFeedCommandMode.ESC_D_LINES_FALLBACK
        )
        assertEquals(25, StorePreferences.getPaperFeedMm(context))
        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.ESC_D_LINES_FALLBACK,
            StorePreferences.getPaperFeedCommandMode(context)
        )
    }

    @Test
    fun `store info manager persists firestore upi vpa and footer feed mm in datastore`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val cloudProfile = StoreSettingsProfile(
            storeName = "Kali Mata Variety Store",
            address = "Station Road",
            phone = "9876543210",
            upiVpa = "shopowner@okhdfcbank"
        )
        val updated = StoreInfoManager.updateFromFirestoreProfile(context, cloudProfile)
        assertEquals("shopowner@okhdfcbank", updated.upiVpa)
        assertEquals("shopowner@okhdfcbank", StoreInfoManager.getReceiptStoreProfile(context).upiVpa)

        StoreInfoManager.saveFooterFeedMm(context, 20)
        StoreInfoManager.saveFeedCommandMode(
            context,
            ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS
        )

        val reloaded = StoreInfoManager.loadFromDataStore(context)
        assertEquals("Kali Mata Variety Store", reloaded.storeName)
        assertEquals("shopowner@okhdfcbank", reloaded.upiVpa)
        assertEquals(20, reloaded.footerFeedMm)
        assertEquals(ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS, reloaded.feedCommandMode)

        // Clearing upiVpa in Firestore clears local VPA so QR is skipped cleanly
        val cleared = StoreInfoManager.updateFromFirestoreProfile(
            context,
            cloudProfile.copy(upiVpa = "")
        )
        assertEquals("", cleared.upiVpa)
        assertEquals("", StoreInfoManager.getReceiptStoreProfile(context).upiVpa)
    }
}
