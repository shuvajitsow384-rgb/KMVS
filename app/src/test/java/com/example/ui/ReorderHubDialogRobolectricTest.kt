package com.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.data.model.Product
import com.example.data.sync.SyncStatus
import com.example.ui.components.ReorderHubDialog
import com.example.ui.theme.AmarDukanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class ReorderHubDialogRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testProducts() = listOf(
        Product(
            id = "p1",
            nameEn = "Tea Pack",
            category = "Beverages",
            unitType = "piece",
            costPrice = 40.0,
            sellingPrice = 50.0,
            currentStock = 0.0,
            lowStockThreshold = 5.0
        ),
        Product(
            id = "p2",
            nameEn = "Sugar Bag",
            category = "Grocery",
            unitType = "kg",
            costPrice = 30.0,
            sellingPrice = 45.0,
            currentStock = 2.0,
            lowStockThreshold = 5.0
        ),
        Product(
            id = "p3",
            nameEn = "Biscuit Box",
            category = "Snacks",
            unitType = "piece",
            costPrice = 10.0,
            sellingPrice = 15.0,
            currentStock = 1.0,
            lowStockThreshold = 5.0
        )
    )

    @Test
    fun singleDismiss_requiresConfirmation_updatesLists_andUndoRestores() {
        var latestProducts: List<Product> = emptyList()

        composeRule.setContent {
            var products by remember { mutableStateOf(testProducts()) }
            latestProducts = products
            AmarDukanTheme {
                ReorderHubDialog(
                    products = products,
                    onRestockProduct = { _, _ -> },
                    onCustomRestock = { _, _ -> },
                    onDismissAlerts = { ids ->
                        products = products.map { if (it.id in ids) it.copy(lowStockDismissed = true) else it }
                    },
                    onRestoreAlerts = { ids ->
                        products = products.map { if (it.id in ids) it.copy(lowStockDismissed = false) else it }
                    },
                    onDismissRequest = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_chip_dismissed"))
        composeRule.waitForIdle()

        composeRule.onNodeWithText("All (3)").assertIsDisplayed()
        composeRule.onNodeWithText("Out of Stock (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Low Stock (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Dismissed (0)").assertIsDisplayed()

        // Scroll to p1 dismiss button and tap -> confirm popup must show before dismissing
        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_dismiss_p1"))
        composeRule.onNodeWithTag("reorder_dismiss_p1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Dismiss Low Stock Alert?").assertIsDisplayed()
        assertFalse(latestProducts.first { it.id == "p1" }.lowStockDismissed)

        // Confirm single dismiss
        composeRule.onNodeWithTag("reorder_confirm_dismiss_button").performClick()
        composeRule.waitForIdle()

        assertTrue(latestProducts.first { it.id == "p1" }.lowStockDismissed)
        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_chip_dismissed"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("All (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Out of Stock (0)").assertIsDisplayed()
        composeRule.onNodeWithText("Dismissed (1)").assertIsDisplayed()

        // Snackbar Undo restores item back to active lists
        composeRule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertFalse(latestProducts.first { it.id == "p1" }.lowStockDismissed)
        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_chip_dismissed"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("All (3)").assertIsDisplayed()
        composeRule.onNodeWithText("Dismissed (0)").assertIsDisplayed()
    }

    @Test
    fun bulkDismissSelected_showsCountConfirmation_andRestoreChipReEnables() {
        var latestProducts: List<Product> = emptyList()

        composeRule.setContent {
            var products by remember { mutableStateOf(testProducts()) }
            latestProducts = products
            AmarDukanTheme {
                ReorderHubDialog(
                    products = products,
                    onRestockProduct = { _, _ -> },
                    onCustomRestock = { _, _ -> },
                    onDismissAlerts = { ids ->
                        products = products.map { if (it.id in ids) it.copy(lowStockDismissed = true) else it }
                    },
                    onRestoreAlerts = { ids ->
                        products = products.map { if (it.id in ids) it.copy(lowStockDismissed = false) else it }
                    },
                    onDismissRequest = {}
                )
            }
        }

        composeRule.waitForIdle()

        // Scroll to p3 and uncheck it so 2 items (p1, p2) remain ticked
        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_checkbox_p3"))
        composeRule.onNodeWithTag("reorder_checkbox_p3").performClick()
        composeRule.waitForIdle()

        // Scroll back to Dismiss Selected (2) and tap
        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_dismiss_selected_button"))
        composeRule.onNodeWithTag("reorder_dismiss_selected_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Confirmation dialog shows how many selected
        composeRule.onNodeWithText("Dismiss 2 Low Stock Alerts?").assertIsDisplayed()
        composeRule.onNodeWithTag("reorder_confirm_dismiss_button").performClick()
        composeRule.waitForIdle()

        assertTrue(latestProducts.first { it.id == "p1" }.lowStockDismissed)
        assertTrue(latestProducts.first { it.id == "p2" }.lowStockDismissed)
        assertFalse(latestProducts.first { it.id == "p3" }.lowStockDismissed)

        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_chip_dismissed"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("All (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Dismissed (2)").assertIsDisplayed()

        // Switch to Dismissed chip and tap Restore on p1
        composeRule.onNodeWithTag("reorder_chip_dismissed").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_restore_p1"))
        composeRule.onNodeWithTag("reorder_restore_p1").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertFalse(latestProducts.first { it.id == "p1" }.lowStockDismissed)
        assertEquals(1, latestProducts.count { it.lowStockDismissed })
        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_chip_dismissed"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("All (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Dismissed (1)").assertIsDisplayed()
    }

    @Test
    fun syncStatusBar_showsStatusStates_andTriggersManualSync() {
        var syncTapCount = 0

        composeRule.setContent {
            var status by remember { mutableStateOf(SyncStatus.LIVE_ACTIVE) }
            var pending by remember { mutableStateOf(2) }
            AmarDukanTheme {
                ReorderHubDialog(
                    products = testProducts(),
                    onRestockProduct = { _, _ -> },
                    onCustomRestock = { _, _ -> },
                    syncStatus = status,
                    pendingSyncCount = pending,
                    onSyncNow = {
                        syncTapCount++
                        pending = 0
                        status = SyncStatus.LIVE_ACTIVE
                    },
                    onDismissRequest = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reorder_sync_status_bar").assertIsDisplayed()
        composeRule.onNodeWithText("2 Pending Upload").assertIsDisplayed()

        composeRule.onNodeWithTag("reorder_sync_now_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, syncTapCount)
        composeRule.onNodeWithText("Live Synced").assertIsDisplayed()
    }

    @Test
    fun offlineDismissFeedback_showsSavedLocallyNotice_andUndoStillWorks() {
        var latestProducts: List<Product> = emptyList()

        composeRule.setContent {
            var products by remember { mutableStateOf(testProducts()) }
            latestProducts = products
            AmarDukanTheme {
                ReorderHubDialog(
                    products = products,
                    onRestockProduct = { _, _ -> },
                    onCustomRestock = { _, _ -> },
                    onDismissAlertsWithFeedback = { ids, onOutcome ->
                        products = products.map { if (it.id in ids) it.copy(lowStockDismissed = true) else it }
                        onOutcome(false, "Device is offline")
                    },
                    onRestoreAlertsWithFeedback = { ids, onOutcome ->
                        products = products.map { if (it.id in ids) it.copy(lowStockDismissed = false) else it }
                        onOutcome(true, null)
                    },
                    syncStatus = SyncStatus.OFFLINE,
                    pendingSyncCount = 1,
                    onSyncNow = {},
                    onDismissRequest = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Offline • 1 pending").assertIsDisplayed()

        composeRule.onNodeWithTag("reorder_hub_list").performScrollToNode(hasTestTag("reorder_dismiss_p1"))
        composeRule.onNodeWithTag("reorder_dismiss_p1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reorder_confirm_dismiss_button").performClick()
        composeRule.waitForIdle()

        assertTrue(latestProducts.first { it.id == "p1" }.lowStockDismissed)
        composeRule.onNodeWithText("Dismissed alert for \"Tea Pack\" • saved locally (Device is offline)")
            .assertIsDisplayed()

        composeRule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertFalse(latestProducts.first { it.id == "p1" }.lowStockDismissed)
    }
}
