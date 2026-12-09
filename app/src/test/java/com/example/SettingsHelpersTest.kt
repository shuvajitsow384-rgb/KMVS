package com.example

import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.Supplier
import com.example.util.BackupExporter
import com.example.util.QrCodeGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsHelpersTest {

    @Test
    fun qrCodeGenerator_rendersFinderPatternsAndValidDimensions() {
        val url = com.example.util.KhataLinkHelper.WEB_BASE_URL + "/shop/"
        val matrix = QrCodeGenerator.generateMatrix(url)
        val n = matrix.size

        // Valid QR size (21 + 4*(v-1), v <= 6)
        assertTrue(n in 21..41)
        assertEquals(n, matrix[0].size)

        // Top-left 7x7 finder outer border & 3x3 inner square must be dark
        assertTrue(matrix[0][0])
        assertTrue(matrix[0][6])
        assertTrue(matrix[6][0])
        assertTrue(matrix[3][3])
        // Top-right & bottom-left finder corners
        assertTrue(matrix[0][n - 1])
        assertTrue(matrix[n - 1][0])
    }

    @Test
    fun backupExporter_roundTripsJsonAndFormatsCsv() {
        val products = listOf(
            Product(
                id = "p1",
                nameEn = "Mustard Oil 1L",
                nameBn = "সরিষার তেল",
                category = "Oil",
                unitType = "bottle",
                costPrice = 130.0,
                sellingPrice = 155.0,
                mrp = 170.0,
                currentStock = 24.0,
                lowStockThreshold = 5.0,
                barcode = "8901234567890"
            )
        )
        val customers = listOf(
            Customer(id = "c1", name = "Ramesh Das", phone = "9876543210", balance = 420.0, creditLimit = 3000.0)
        )
        val suppliers = listOf(
            Supplier(id = "s1", name = "Maa Enterprise", phone = "9000011111", balance = 1500.0)
        )
        val expenses = listOf(
            Expense(id = "e1", date = "2026-11-14", category = "ELECTRICITY", amount = 650.0, note = "Shop meter")
        )
        val employees = listOf(
            Employee(id = "emp1", name = "Bikash", phone = "9123456789", pin = "2244", role = "EMPLOYEE", baseSalary = 7500.0)
        )
        val sales = listOf(
            Sale(id = "sale1", datetime = 1000L, totalAmount = 155.0, finalAmount = 155.0)
        )

        val json = BackupExporter.buildFullBackupJson(
            storeName = "Kali Mata Variety Store",
            products = products,
            customers = customers,
            suppliers = suppliers,
            sales = sales,
            expenses = expenses,
            employees = employees
        )

        val parsed = BackupExporter.parseBackupJson(json).getOrThrow()
        assertEquals(1, parsed.products.size)
        assertEquals("Mustard Oil 1L", parsed.products.first().nameEn)
        assertEquals(155.0, parsed.products.first().sellingPrice, 0.01)
        assertEquals(1, parsed.customers.size)
        assertEquals(420.0, parsed.customers.first().balance, 0.01)
        assertEquals(1, parsed.suppliers.size)
        assertEquals(1, parsed.expenses.size)
        assertEquals(1, parsed.employees.size)
        assertEquals("2244", parsed.employees.first().pin)

        val invCsv = BackupExporter.buildInventoryCsv(products)
        assertTrue(invCsv.contains("Mustard Oil 1L"))
        assertTrue(invCsv.contains("8901234567890"))

        val khataCsv = BackupExporter.buildKhataCsv(customers)
        assertTrue(khataCsv.contains("Ramesh Das"))
        assertTrue(khataCsv.contains("420.0"))
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun thermalPrintingService_generatesExact1BitMonoPreviewBitmap() {
        val profile = com.example.util.ReceiptStoreProfile(
            storeName = "Kali Mata Variety Store",
            address = "Station Road, Kolkata",
            phone = "9876543210",
            upiVpa = "shopowner@okhdfcbank"
        )
        val tuning58 = com.example.util.ThermalPrintingService.PrintTuningConfig(
            paperWidth = com.example.util.ThermalPrintingService.PaperWidth.WIDTH_58MM,
            darkness = com.example.util.ThermalPrintingService.PrintDarkness.MEDIUM,
            isBengali = true,
            feedMm = 15,
            speedMode = "SLOW",
            includeDynamicUpiQr = true
        )
        val bmp58 = com.example.util.ThermalPrintingService.createTestReceiptBitmap(
            storeProfile = profile,
            tuning = tuning58,
            includeTearBarPreview = true
        )
        assertEquals(384, bmp58.width)
        assertTrue(bmp58.height > 450)

        // Verify pure 1-bit monochrome (every pixel is strictly BLACK or WHITE, zero anti-aliasing grey)
        var blackCount = 0
        var whiteCount = 0
        val row = IntArray(bmp58.width)
        for (y in 0 until bmp58.height step 2) {
            bmp58.getPixels(row, 0, bmp58.width, 0, y, bmp58.width, 1)
            for (px in row) {
                assertTrue(px == android.graphics.Color.BLACK || px == android.graphics.Color.WHITE)
                if (px == android.graphics.Color.BLACK) blackCount++
                if (px == android.graphics.Color.WHITE) whiteCount++
            }
        }
        assertTrue("Expected both black and white pixels (black=$blackCount, white=$whiteCount, h=${bmp58.height})", blackCount > 0 && whiteCount > 0)

        // Verify bitmap without UPI VPA skips QR cleanly and is shorter
        val bmpNoUpi = com.example.util.ThermalPrintingService.createTestReceiptBitmap(
            storeProfile = profile.copy(upiVpa = ""),
            tuning = tuning58,
            includeTearBarPreview = true
        )
        assertEquals(384, bmpNoUpi.width)
        assertTrue("Receipt with UPI QR (${bmp58.height}) must be taller than receipt without UPI QR (${bmpNoUpi.height})", bmp58.height > bmpNoUpi.height + 150)

        val tuning80 = tuning58.copy(
            paperWidth = com.example.util.ThermalPrintingService.PaperWidth.WIDTH_80MM,
            isBengali = false,
            darkness = com.example.util.ThermalPrintingService.PrintDarkness.DARK
        )
        val bmp80 = com.example.util.ThermalPrintingService.createTestReceiptBitmap(
            storeProfile = profile,
            tuning = tuning80,
            includeTearBarPreview = false
        )
        assertEquals(576, bmp80.width)
        assertTrue(bmp80.height > 450)
    }

    @Test
    fun cloudBackupPreferences_formatTimestampsAndPersistDriveTarget() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        com.example.ui.screens.StorePreferences.setBackupAccountEmail(context, "owner@example.com")
        com.example.ui.screens.StorePreferences.setDriveFolderName(context, "Amar Dukan Backups")
        assertEquals("owner@example.com", com.example.ui.screens.StorePreferences.getBackupAccountEmail(context))
        assertEquals("Amar Dukan Backups", com.example.ui.screens.StorePreferences.getDriveFolderName(context))

        val sampleTs = 1794646790000L
        val formattedBackup = com.example.ui.screens.StorePreferences.formatTimestamp(sampleTs)
        val formattedRecon = com.example.ui.screens.StorePreferences.formatReconciliationTimestamp(sampleTs)
        assertTrue(formattedBackup.contains(","))
        assertTrue(formattedRecon.contains(","))
        assertEquals("Never", com.example.ui.screens.StorePreferences.formatTimestamp(0L))
        assertEquals("Not reconciled yet", com.example.ui.screens.StorePreferences.formatReconciliationTimestamp(0L))
    }

    @Test
    fun themeState_and_widgetPreferences_persistAcrossRestarts() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        com.example.ui.theme.ThemeState.setThemeMode(context, com.example.ui.theme.AppThemeMode.DARK)
        com.example.ui.theme.ThemeState.setBrandTheme(context, com.example.ui.theme.BrandColorTheme.ROYAL_MAROON_GOLD)

        com.example.ui.screens.StorePreferences.setWidgetThemeId(context, "SAPPHIRE_BLUE")
        com.example.ui.screens.StorePreferences.setWidgetDailyGoal(context, 10000)
        com.example.ui.screens.StorePreferences.setWidgetShowProfitEnabled(context, false)
        com.example.ui.screens.StorePreferences.setWidgetShowLowStockEnabled(context, true)
        com.example.ui.screens.StorePreferences.setWidgetShowGoalBarEnabled(context, false)
        com.example.ui.screens.StorePreferences.setWidgetPrivacyHidden(context, true)

        com.example.ui.theme.ThemeState.init(context)
        assertEquals(com.example.ui.theme.AppThemeMode.DARK, com.example.ui.theme.ThemeState.themeMode)
        assertEquals(com.example.ui.theme.BrandColorTheme.ROYAL_MAROON_GOLD, com.example.ui.theme.ThemeState.brandTheme)
        assertEquals("SAPPHIRE_BLUE", com.example.ui.screens.StorePreferences.getWidgetThemeId(context))
        assertEquals(10000, com.example.ui.screens.StorePreferences.getWidgetDailyGoal(context))
        assertEquals(false, com.example.ui.screens.StorePreferences.isWidgetShowProfitEnabled(context))
        assertEquals(true, com.example.ui.screens.StorePreferences.isWidgetShowLowStockEnabled(context))
        assertEquals(false, com.example.ui.screens.StorePreferences.isWidgetShowGoalBarEnabled(context))
        assertEquals(true, com.example.ui.screens.StorePreferences.isWidgetPrivacyHidden(context))
    }

    @Test
    fun widgetSnapshot_computesTodaySalesDeltaSplitProfitAndGoalCorrectly() {
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.NOVEMBER, 14, 14, 30, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val yesterday = now - 24L * 60L * 60L * 1000L

        val sales = listOf(
            Sale(id = "s_today_1", datetime = now - 3600_000L, totalAmount = 493.0, finalAmount = 493.0, paymentMode = "CASH"),
            Sale(id = "s_today_2", datetime = now - 1800_000L, totalAmount = 136.0, finalAmount = 136.0, paymentMode = "UPI"),
            Sale(id = "s_held", datetime = now - 900_000L, totalAmount = 999.0, finalAmount = 999.0, paymentMode = "CASH", isHeld = true),
            Sale(id = "s_yest", datetime = yesterday, totalAmount = 355.0, finalAmount = 355.0, paymentMode = "CASH")
        )
        val saleItems = listOf(
            com.example.data.model.SaleItem(id = "i1", saleId = "s_today_1", productId = "p1", subtotal = 493.0, totalCost = 430.0),
            com.example.data.model.SaleItem(id = "i2", saleId = "s_today_2", productId = "p2", subtotal = 136.0, totalCost = 120.0)
        )
        val products = listOf(
            Product(id = "p1", nameEn = "Item 1", currentStock = 2.0, lowStockThreshold = 5.0),
            Product(id = "p2", nameEn = "Item 2", currentStock = 15.0, lowStockThreshold = 5.0)
        )

        val snap = com.example.ui.screens.settings.computeTodayWidgetSnapshot(
            sales = sales,
            saleItems = saleItems,
            products = products,
            lowStockProducts = emptyList(),
            dailyGoal = 5000,
            nowMillis = now
        )

        assertEquals(629.0, snap.todaySalesTotal, 0.01)
        assertEquals(355.0, snap.yesterdaySalesTotal, 0.01)
        assertEquals(274.0, snap.deltaAmount, 0.01)
        assertEquals(77, snap.deltaPct)
        assertEquals(2, snap.billCount)
        assertEquals(493.0, snap.cashTotal, 0.01)
        assertEquals(136.0, snap.upiTotal, 0.01)
        assertEquals(0.0, snap.creditTotal, 0.01)
        assertEquals(79.0, snap.profitAmount, 0.01)
        assertEquals(13, snap.profitMarginPct)
        assertEquals(1, snap.lowStockCount)
        assertEquals(13, snap.goalPct)
    }

    @Test
    fun widgetSnapshot_includesCreditSalesInRemainderAndResolvesSizeTiers() {
        val now = System.currentTimeMillis()
        val sales = listOf(
            Sale(id = "s1", datetime = now, totalAmount = 706.0, finalAmount = 706.0, paymentMode = "CASH"),
            Sale(id = "s2", datetime = now, totalAmount = 10.0, finalAmount = 10.0, paymentMode = "UPI"),
            Sale(id = "s3", datetime = now, totalAmount = 289.50, finalAmount = 289.50, paymentMode = "CREDIT", receivedAmount = 0.0, dueAmount = 289.50)
        )
        val snap = com.example.ui.screens.settings.computeTodayWidgetSnapshot(
            sales = sales,
            saleItems = emptyList(),
            products = emptyList(),
            lowStockProducts = emptyList(),
            dailyGoal = 5000,
            nowMillis = now
        )
        assertEquals(1005.50, snap.todaySalesTotal, 0.01)
        assertEquals(706.0, snap.cashTotal, 0.01)
        assertEquals(10.0, snap.upiTotal, 0.01)
        assertEquals(289.50, snap.creditTotal, 0.01)
        assertEquals(snap.todaySalesTotal, snap.cashTotal + snap.upiTotal + snap.creditTotal, 0.01)

        // Responsive size tiers (phone & large font scale)
        assertEquals(
            com.example.widget.WidgetSizeTier.SMALL,
            com.example.widget.AmarDukanWidgetProvider.resolveWidgetSizeTier(heightDp = 120f, fontScale = 1.0f)
        )
        assertEquals(
            com.example.widget.WidgetSizeTier.MEDIUM,
            com.example.widget.AmarDukanWidgetProvider.resolveWidgetSizeTier(heightDp = 185f, fontScale = 1.0f)
        )
        assertEquals(
            com.example.widget.WidgetSizeTier.MEDIUM,
            com.example.widget.AmarDukanWidgetProvider.resolveWidgetSizeTier(heightDp = 215f, fontScale = 1.3f)
        )
        assertEquals(
            com.example.widget.WidgetSizeTier.LARGE,
            com.example.widget.AmarDukanWidgetProvider.resolveWidgetSizeTier(heightDp = 270f, fontScale = 1.3f)
        )
    }
}
