package com.example.data.ai

import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.screens.pnl.AdvisorNode
import com.example.ui.screens.pnl.parseAdvisorMarkdown
import com.example.util.PnlCalculations
import com.example.util.PnlTimeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalBusinessAdvisorGeneratorTest {

    private val dayMs = 24L * 60L * 60L * 1000L

    @Test
    fun `puts Do this today first with exact formats, short units, OUT OF STOCK, +N more, bilingual names, and clean share text`() {
        val now = 1_765_600_000_000L
        val products = listOf(
            // Stock 0, sold 130 pieces in 7 days (top OOS reorder) - stored with Bengali name in nameEn
            Product(
                id = "p_shampoo",
                nameEn = "ক্লিনিক প্লাস শ্যাম্পু",
                category = "Personal",
                unitType = "piece",
                costPrice = 1.5,
                sellingPrice = 2.0,
                currentStock = 0.0,
                lowStockThreshold = 20.0
            ),
            // Low stock (>0), margin under 5% (2.2%)
            Product(
                id = "p_sugar",
                nameEn = "Sugar",
                category = "Staples",
                unitType = "kg",
                costPrice = 44.0,
                sellingPrice = 45.0,
                currentStock = 2.25,
                lowStockThreshold = 10.0
            ),
            // Low stock #3..#6 (packet -> pkt, piece -> pcs, kg -> 1 decimal)
            Product(id = "p_biscuit", nameEn = "Marie Biscuit", category = "Snacks", unitType = "packet", costPrice = 8.0, sellingPrice = 10.0, currentStock = 25.0, lowStockThreshold = 30.0),
            Product(id = "p_posto", nameEn = "Posto", category = "Spices", unitType = "kg", costPrice = 1200.0, sellingPrice = 1600.0, currentStock = 1.0, lowStockThreshold = 5.0),
            Product(id = "p_soap", nameEn = "Bath Soap", category = "Personal", unitType = "piece", costPrice = 28.0, sellingPrice = 32.0, currentStock = 4.0, lowStockThreshold = 5.0),
            Product(id = "p_salt", nameEn = "Iodized Salt", category = "Staples", unitType = "kg", costPrice = 18.0, sellingPrice = 20.0, currentStock = 4.0, lowStockThreshold = 5.0),
            // 6 slow movers (stock > 0, zero sales in 30d) to verify 5-item cap + "+1 more" (including p_salt = 7 total)
            Product(id = "p_pickle", nameEn = "Mango Pickle", category = "Condiments", unitType = "jar", costPrice = 120.0, sellingPrice = 160.0, currentStock = 15.0, lowStockThreshold = 3.0), // ₹1,800 tied up (biggest)
            Product(id = "p_jam", nameEn = "Mixed Jam", category = "Condiments", unitType = "jar", costPrice = 100.0, sellingPrice = 130.0, currentStock = 8.0, lowStockThreshold = 2.0),
            Product(id = "p_honey", nameEn = "Forest Honey", category = "Condiments", unitType = "bottle", costPrice = 150.0, sellingPrice = 190.0, currentStock = 5.0, lowStockThreshold = 1.0),
            Product(id = "p_sauce", nameEn = "Tomato Sauce", category = "Condiments", unitType = "bottle", costPrice = 80.0, sellingPrice = 100.0, currentStock = 6.0, lowStockThreshold = 1.0),
            Product(id = "p_noodles", nameEn = "Cup Noodles", category = "Snacks", unitType = "pack", costPrice = 35.0, sellingPrice = 45.0, currentStock = 10.0, lowStockThreshold = 2.0)
        )

        val sales = listOf(
            Sale(id = "s_today", datetime = now - 60_000L, totalAmount = 2570.0, finalAmount = 2570.0, paymentMode = "CASH"),
            Sale(id = "s_3d", datetime = now - (3L * dayMs), totalAmount = 1000.0, finalAmount = 1000.0, paymentMode = "UPI"),
            Sale(id = "s_45d", datetime = now - (45L * dayMs), totalAmount = 160.0, finalAmount = 160.0, paymentMode = "CASH")
        )

        val saleItems = listOf(
            // Today: Sugar 50kg (2.2% margin) + Posto 0.2kg (25% margin) -> blended margin < 8%
            SaleItem(id = "si1", saleId = "s_today", productId = "p_sugar", productNameEn = "Sugar", unitType = "kg", quantity = 50.0, unitPrice = 45.0, costPrice = 44.0, subtotal = 2250.0, totalCost = 2200.0),
            SaleItem(id = "si2", saleId = "s_today", productId = "p_posto", productNameEn = "Posto", unitType = "kg", quantity = 0.2, unitPrice = 1600.0, costPrice = 1200.0, subtotal = 320.0, totalCost = 240.0),
            // 3 days ago: Shampoo 130 pcs, Biscuit 58 pkt, Soap 6 pcs
            SaleItem(id = "si3", saleId = "s_3d", productId = "p_shampoo", productNameEn = "ক্লিনিক প্লাস শ্যাম্পু", unitType = "piece", quantity = 130.0, unitPrice = 2.0, costPrice = 1.5, subtotal = 260.0, totalCost = 195.0),
            SaleItem(id = "si4", saleId = "s_3d", productId = "p_biscuit", productNameEn = "Marie Biscuit", unitType = "packet", quantity = 58.0, unitPrice = 10.0, costPrice = 8.0, subtotal = 580.0, totalCost = 464.0),
            SaleItem(id = "si5", saleId = "s_3d", productId = "p_soap", productNameEn = "Bath Soap", unitType = "piece", quantity = 6.0, unitPrice = 32.0, costPrice = 28.0, subtotal = 192.0, totalCost = 168.0),
            // 45 days ago: Mango Pickle (still slow mover in 30d window)
            SaleItem(id = "si6", saleId = "s_45d", productId = "p_pickle", productNameEn = "Mango Pickle", unitType = "jar", quantity = 1.0, unitPrice = 160.0, costPrice = 120.0, subtotal = 160.0, totalCost = 120.0)
        )

        val snapshot = PnlCalculations.buildSnapshot(
            period = PnlTimeRange.TODAY,
            sales = sales,
            allSaleItems = saleItems,
            products = products,
            expenses = emptyList(),
            stockOutEntries = emptyList(),
            customers = emptyList(),
            suppliers = emptyList(),
            ledgerEntries = emptyList(),
            employees = emptyList(),
            salaryDues = emptyList(),
            salaryPayments = emptyList(),
            employeeAdvances = emptyList(),
            nowMillis = now
        )

        val advice = LocalBusinessAdvisorGenerator.generate(
            snapshot = snapshot,
            products = products,
            sales = sales,
            allSaleItems = saleItems,
            isBn = false,
            nowMillis = now
        )

        // Section ordering: (1) Do this today -> (2) Profit Health -> (3) Low Stock -> (4) Slow Movers
        val idxDo = advice.indexOf("### (1) Do this today")
        val idxProfit = advice.indexOf("### (2) Profit Health")
        val idxLow = advice.indexOf("### (3) Low Stock")
        val idxSlow = advice.indexOf("### (4) Slow Movers")
        assertTrue(idxDo == 0)
        assertTrue(idxDo < idxProfit && idxProfit < idxLow && idxLow < idxSlow)

        val doSection = advice.substring(idxDo, idxProfit)
        val profitSection = advice.substring(idxProfit, idxLow)
        val lowSection = advice.substring(idxLow, idxSlow)
        val slowSection = advice.substring(idxSlow)

        // (1) Do this today bullets (exact wording & bilingual name preserved)
        assertTrue("Expected OOS reorder bullet in:\n$doSection", doSection.contains("* Reorder ক্লিনিক প্লাস শ্যাম্পু - sold 130 pcs in 7 days, stock 0"))
        assertTrue("Expected price check bullet in:\n$doSection", doSection.contains("* Check price of Sugar - margin only 2.2%"))
        assertTrue("Expected stop buying bullet in:\n$doSection", doSection.contains("* Don't reorder Mango Pickle - ₹1,800 tied up, no sales in 30 days"))
        assertEquals(3, doSection.lines().count { it.trim().startsWith("*") })

        // (2) Profit Health
        assertTrue(profitSection.contains("Margin is low today"))
        assertTrue(profitSection.contains("Best is Spices"))
        assertTrue(profitSection.contains("worst is Staples"))

        // (3) Low Stock: OUT OF STOCK bolded, short plural-safe units, kg 1 decimal, pcs whole numbers, top 5 + "+1 more"
        assertTrue("Expected OUT OF STOCK format in:\n$lowSection", lowSection.contains("* ক্লিনিক প্লাস শ্যাম্পু: **OUT OF STOCK** (sold 130 pcs in 7 days)"))
        assertTrue("Expected pkt format in:\n$lowSection", lowSection.contains("* Marie Biscuit: 25 pkt left (sold 58 pkt in 7 days)"))
        assertTrue("Expected kg 1-decimal format in:\n$lowSection", lowSection.contains("* Sugar: 2.3 kg left (sold 50.0 kg in 7 days)"))
        assertTrue("Expected +1 more in:\n$lowSection", lowSection.contains("+1 more"))
        assertFalse("Should never write 'piece'", advice.contains("piece", ignoreCase = true))

        // (4) Slow Movers: top 5 + "+1 more" (6 slow movers total: pickle, jam, honey, sauce, noodles, salt)
        assertTrue(slowSection.contains("* Mango Pickle: 15 jar in stock (₹1,800 tied up)"))
        assertTrue("Expected +1 more in:\n$slowSection", slowSection.contains("+1 more"))

        // Share text via parseAdvisorMarkdown: zero markdown symbols, Do this today first
        val nodes = parseAdvisorMarkdown(advice)
        val shareText = nodes.joinToString("\n\n") { node ->
            when (node) {
                is AdvisorNode.Heading -> node.text
                is AdvisorNode.Bullet -> if (node.titlePart.isNotEmpty()) "${node.titlePart} ${node.bodyPart}" else node.bodyPart
                is AdvisorNode.Paragraph -> node.text
            }
        }
        assertTrue(shareText.startsWith("(1) Do this today"))
        assertFalse(shareText.contains("###"))
        assertFalse(shareText.contains("**"))
        assertTrue(shareText.contains("ক্লিনিক প্লাস শ্যাম্পু: OUT OF STOCK (sold 130 pcs in 7 days)"))
    }

    @Test
    fun `normalizeShortUnit and formatQtyForUnit handle pcs, kg, and pkt consistently`() {
        assertEquals("pcs", LocalBusinessAdvisorGenerator.normalizeShortUnit("piece"))
        assertEquals("pcs", LocalBusinessAdvisorGenerator.normalizeShortUnit("Pieces"))
        assertEquals("pkt", LocalBusinessAdvisorGenerator.normalizeShortUnit("packet"))
        assertEquals("pkt", LocalBusinessAdvisorGenerator.normalizeShortUnit("pack"))
        assertEquals("kg", LocalBusinessAdvisorGenerator.normalizeShortUnit("KG"))

        assertEquals("130", LocalBusinessAdvisorGenerator.formatQtyForUnit(130.0, "pcs"))
        assertEquals("25", LocalBusinessAdvisorGenerator.formatQtyForUnit(25.4, "pkt"))
        assertEquals("2.3", LocalBusinessAdvisorGenerator.formatQtyForUnit(2.26, "kg"))
        assertEquals("0.2", LocalBusinessAdvisorGenerator.formatQtyForUnit(0.2, "kg"))
    }

    @Test
    fun `shouldUseOfflineSmartSummary triggers on billing, quota, auth, and offline errors`() {
        assertTrue(
            LocalBusinessAdvisorGenerator.shouldUseOfflineSmartSummary(
                AiAdvisorUiState.Error(message = "Too many requests. Try again in 30s.", kind = AiAdvisorErrorKind.RATE_LIMIT)
            )
        )
        assertTrue(
            LocalBusinessAdvisorGenerator.shouldUseOfflineSmartSummary(
                AiAdvisorUiState.Error(message = "API key problem.", kind = AiAdvisorErrorKind.AUTH)
            )
        )
        assertTrue(
            LocalBusinessAdvisorGenerator.shouldUseOfflineSmartSummary(
                AiAdvisorUiState.Error(message = "No internet connection.", kind = AiAdvisorErrorKind.NETWORK)
            )
        )
        assertTrue(
            LocalBusinessAdvisorGenerator.shouldUseOfflineSmartSummary(
                AiAdvisorUiState.Error(message = "AI error: Billing account not enabled.", kind = AiAdvisorErrorKind.GENERAL)
            )
        )
        assertFalse(
            LocalBusinessAdvisorGenerator.shouldUseOfflineSmartSummary(
                AiAdvisorUiState.Error(message = "AI model not available. Check the model name in settings.", kind = AiAdvisorErrorKind.MODEL_NOT_FOUND)
            )
        )
    }
}
