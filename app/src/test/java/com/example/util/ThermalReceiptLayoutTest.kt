package com.example.util

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalReceiptLayoutTest {

    private fun sampleCashSale(): Pair<Sale, List<SaleItem>> {
        val saleId = "sale-uuid-181789"
        val items = listOf(
            SaleItem(
                id = "i1",
                saleId = saleId,
                productId = "p1",
                productNameEn = "Miniket Rice",
                productNameBn = "মিনিকেট চাল",
                unitType = "kg",
                quantity = 2.0,
                unitPrice = 28.0,
                subtotal = 56.0,
                mrp = 32.0
            ),
            SaleItem(
                id = "i2",
                saleId = saleId,
                productId = "p2",
                productNameEn = "Mustard Oil 1L",
                productNameBn = "সরিষার তেল ১ লিটার",
                unitType = "bottle",
                quantity = 1.0,
                unitPrice = 145.0,
                subtotal = 145.0,
                mrp = 145.0
            ),
            SaleItem(
                id = "i3",
                saleId = saleId,
                productId = "p3",
                productNameEn = "Red Label Tea",
                productNameBn = "রেড লেবেল চা",
                unitType = "pack",
                quantity = 1.0,
                unitPrice = 130.0,
                subtotal = 130.0,
                mrp = 130.0
            )
        )
        val sale = Sale(
            id = saleId,
            datetime = 1763856000000L,
            totalAmount = 331.0,
            discount = 11.40,
            finalAmount = 320.0,
            paymentMode = "CASH",
            customerName = "",
            receivedAmount = 350.0,
            dueAmount = 0.0
        )
        return sale to items
    }

    @Test
    fun paperWidthsAndMinimumTypographyMeetSpec() {
        assertEquals(384, ThermalPrintingService.PaperWidth.WIDTH_58MM.dotsWidth)
        assertEquals(576, ThermalPrintingService.PaperWidth.WIDTH_80MM.dotsWidth)

        for (width in ThermalPrintingService.PaperWidth.entries) {
            val spec = ThermalPrintingService.typographyFor(width)
            assertEquals(width.dotsWidth, spec.pageWidth)
            assertTrue("Body font >= 24px", spec.bodyPx >= 24f)
            assertTrue("Item name font >= 26px", spec.itemNamePx >= 26f)
            assertTrue("Shop name font >= 36px", spec.shopNamePx >= 36f)
            assertTrue("Net total font >= 40px", spec.netTotalPx >= 40f)
        }
    }

    @Test
    fun binarizeProducesPureBlackAndWhiteWithZeroGreyAndRespectsDarkness() {
        // 4 pixels: pure white, light grey (190), mid grey (140), pure black
        val pixels = intArrayOf(
            0xFFFFFFFF.toInt(),
            0xFFBEBEBE.toInt(),
            0xFF8C8C8C.toInt(),
            0xFF000000.toInt()
        )
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()

        val light = ThermalPrintingService.binarizeArgbPixels(
            pixels, 4, 1,
            ThermalPrintingService.PrintDarkness.LIGHT.threshold,
            ThermalPrintingService.PrintDarkness.LIGHT.thickenHorizontal
        )
        val medium = ThermalPrintingService.binarizeArgbPixels(
            pixels, 4, 1,
            ThermalPrintingService.PrintDarkness.MEDIUM.threshold,
            ThermalPrintingService.PrintDarkness.MEDIUM.thickenHorizontal
        )
        val dark = ThermalPrintingService.binarizeArgbPixels(
            pixels, 4, 1,
            ThermalPrintingService.PrintDarkness.DARK.threshold,
            ThermalPrintingService.PrintDarkness.DARK.thickenHorizontal
        )

        // Zero grey pixels anywhere
        (light.toList() + medium.toList() + dark.toList()).forEach { p ->
            assertTrue("Pixel must be strictly pure black or pure white", p == black || p == white)
        }

        val lightBlackCount = light.count { it == black }
        val mediumBlackCount = medium.count { it == black }
        val darkBlackCount = dark.count { it == black }
        assertTrue("LIGHT ($lightBlackCount) < MEDIUM ($mediumBlackCount)", lightBlackCount < mediumBlackCount)
        assertTrue("MEDIUM ($mediumBlackCount) < DARK ($darkBlackCount)", mediumBlackCount < darkBlackCount)
    }

    @Test
    fun englishReceiptLayoutMatchesExactItemAndTotalsOrderAndSavings() {
        val (sale, items) = sampleCashSale()
        val profile = ReceiptStoreProfile(
            storeName = "Kali Mata Store",
            address = "Station Road, Kolkata",
            phone = "9876543210"
        )
        val doc = ThermalPrintingService.buildReceiptDocument(sale, items, isBengali = false, storeProfile = profile)

        // Header
        assertEquals("Kali Mata Store", doc.shopName)
        assertEquals("Station Road, Kolkata", doc.addressLine)
        assertEquals("Ph: 9876543210", doc.phoneLine)
        assertEquals("Bill No: #181789", doc.billNoLine)
        assertFalse(doc.isCreditSale)

        // Item 1: 2-line format without Qty column
        assertEquals("Miniket Rice", doc.items[0].name)
        assertEquals("2 kg x ₹28.00", doc.items[0].qtyAndRateLeft)
        assertEquals("₹56.00", doc.items[0].lineTotalRight)

        // Totals order: Subtotal, Discount, Round off -> NET TOTAL -> Received, Change, Payment Mode
        assertEquals(listOf("Subtotal", "Discount", "Round off"), doc.preNetTotals.map { it.label })
        assertEquals("NET TOTAL", doc.netTotalRow.label)
        assertEquals("₹320.00", doc.netTotalRow.value)
        assertEquals(listOf("Received", "Change", "Payment Mode"), doc.postNetTotals.map { it.label })
        assertEquals("CASH", doc.postNetTotals[2].value)

        // Items count + You saved ₹X (MRP savings 2*(32-28)=8 + bill discount 11.40 = 19.40)
        assertEquals("Items: 3", doc.itemsCountLine)
        assertEquals("You saved ₹19.40", doc.youSavedLine)
        assertEquals("Thank you! Visit again.", doc.footerLine)
        assertNull(doc.creditCustomerBoldLine)
    }

    @Test
    fun bengaliReceiptPrintsSingleLanguageOnlyAndConsistentDigits() {
        val (sale, items) = sampleCashSale()
        val profile = ReceiptStoreProfile(storeName = "কালী মাতা স্টোর", address = "", phone = "9876543210")
        val doc = ThermalPrintingService.buildReceiptDocument(sale, items, isBengali = true, storeProfile = profile)

        assertEquals("কালী মাতা স্টোর", doc.shopName)
        assertNull(doc.addressLine)
        assertEquals("ফোন: ৯৮৭৬৫৪৩২১০", doc.phoneLine)
        assertEquals("মিনিকেট চাল", doc.items[0].name)
        assertEquals("২ কেজি x ₹২৮.০০", doc.items[0].qtyAndRateLeft)
        assertEquals("₹৫৬.০০", doc.items[0].lineTotalRight)
        // Payment mode is strictly single language (no English "(CASH)")
        assertEquals("নগদ", doc.postNetTotals.last().value)
        assertEquals("আইটেম: ৩", doc.itemsCountLine)
        assertNotNull(doc.youSavedLine)
        assertTrue(doc.youSavedLine!!.startsWith("আপনার সাশ্রয়:"))
        assertEquals("ধন্যবাদ! আবার আসবেন।", doc.footerLine)
    }

    @Test
    fun creditSalePrintsCustomerOnceAndIncludesPreviousAndBoldTotalDue() {
        val saleId = "credit-bill-ABCDEF"
        val items = listOf(
            SaleItem(
                id = "c1",
                saleId = saleId,
                productId = "p1",
                productNameEn = "Atta 5kg",
                productNameBn = "আটা ৫ কেজি",
                unitType = "pack",
                quantity = 1.0,
                unitPrice = 220.0,
                subtotal = 220.0,
                mrp = 220.0
            )
        )
        val creditSale = Sale(
            id = saleId,
            datetime = 1763856000000L,
            totalAmount = 220.0,
            discount = 0.0,
            finalAmount = 220.0,
            paymentMode = "CREDIT",
            customerId = "cust-1",
            customerName = "Ramesh Das",
            receivedAmount = 50.0,
            dueAmount = 170.0,
            previousBalance = 330.0
        )

        val doc = ThermalPrintingService.buildReceiptDocument(creditSale, items, isBengali = false)
        assertTrue(doc.isCreditSale)
        // Customer prints ONLY ONCE in the header (no duplicate below totals)
        assertEquals("Customer: Ramesh Das", doc.customerLine)
        assertNull("Customer must not be duplicated below totals", doc.creditCustomerBoldLine)

        assertEquals(
            listOf("Payment Mode", "Received", "Due", "Previous Due", "Current Due"),
            doc.postNetTotals.map { it.label }
        )

        assertEquals("CREDIT", doc.postNetTotals[0].value)

        val dueRow = doc.postNetTotals[2]
        assertEquals("₹170.00", dueRow.value)
        assertTrue("Due row must be bold", dueRow.isBold)

        val prevDueRow = doc.postNetTotals[3]
        assertEquals("₹330.00", prevDueRow.value)
        assertFalse("Previous due row is regular weight", prevDueRow.isBold)

        val totalDueRow = doc.postNetTotals[4]
        assertEquals("₹500.00", totalDueRow.value)
        assertTrue("Total due row must be bold", totalDueRow.isBold)

        assertEquals("Items: 1", doc.itemsCountLine)
        assertNull("No savings line when discount & MRP savings are 0", doc.youSavedLine)

        // Legacy credit sale without previousBalance falls back cleanly to customerRunningBalance
        val legacySale = creditSale.copy(previousBalance = 0.0)
        val legacyDoc = ThermalPrintingService.buildReceiptDocument(
            sale = legacySale,
            items = items,
            isBengali = true,
            customerRunningBalance = 420.0
        )
        assertEquals(
            listOf("পেমেন্ট মাধ্যম", "প্রাপ্ত টাকা", "বকেয়া", "আগের বকেয়া", "বর্তমান বকেয়া"),
            legacyDoc.postNetTotals.map { it.label }
        )
        assertEquals("₹২৫০.০০", legacyDoc.postNetTotals[3].value)
        assertEquals("₹৪২০.০০", legacyDoc.postNetTotals[4].value)
        assertTrue(legacyDoc.postNetTotals[4].isBold)
    }

    @Test
    fun escPosBytesEmitExactWidthRasterAndEscJFeedMmBeforeCutWithNoTrailingGap() {
        val width = 384
        val height = 2
        val pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        pixels[0] = 0xFF000000.toInt() // Top-left black dot

        // Default 20 mm = 160 dots (0xA0) -> ESC J 160 (0x1B 0x4A 0xA0) followed by GS V 1
        val bytes = ThermalPrintingService.encodeMonoPixelsToEscPos(
            pixels = pixels,
            width = width,
            height = height,
            feedMm = 20,
            feedCommandMode = ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS
        )

        // Starts with ESC @ (0x1B 0x40), ESC a 1 (0x1B 0x61 0x01), 3 mm top margin ESC J 24 (0x1B 0x4A 0x18), GS v 0 0 xL xH yL yH
        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals(0x40.toByte(), bytes[1])
        assertEquals(0x1B.toByte(), bytes[2])
        assertEquals(0x61.toByte(), bytes[3])
        assertEquals(0x01.toByte(), bytes[4])
        assertEquals(0x1B.toByte(), bytes[5])
        assertEquals(0x4A.toByte(), bytes[6])
        assertEquals(24.toByte(), bytes[7])
        assertEquals(0x1D.toByte(), bytes[8])
        assertEquals(0x76.toByte(), bytes[9])
        assertEquals(0x30.toByte(), bytes[10])
        assertEquals(0x00.toByte(), bytes[11])
        // 384 dots / 8 = 48 bytes wide -> xL = 48, xH = 0
        assertEquals(48.toByte(), bytes[12])
        assertEquals(0.toByte(), bytes[13])
        // height = 2 -> yL = 2, yH = 0
        assertEquals(2.toByte(), bytes[14])
        assertEquals(0.toByte(), bytes[15])
        // First pixel byte has MSB set (0x80)
        assertEquals(0x80.toByte(), bytes[16])

        // Ends with ESC J 160 (0x1B 0x4A 0xA0) immediately followed by GS V 1 (0x1D 0x56 0x01) — nothing after cut!
        val n = bytes.size
        assertEquals(0x1B.toByte(), bytes[n - 6])
        assertEquals(0x4A.toByte(), bytes[n - 5])
        assertEquals(160.toByte(), bytes[n - 4])
        assertEquals(0x1D.toByte(), bytes[n - 3])
        assertEquals(0x56.toByte(), bytes[n - 2])
        assertEquals(0x01.toByte(), bytes[n - 1])
    }

    @Test
    fun escJRepeatsMax255DotsPerCommandAndEscDFallbackWorks() {
        // 10 / 15 / 20 / 25 / 30 mm options -> 80 / 120 / 160 / 200 / 240 dots, default 20 mm
        assertEquals(listOf(10, 15, 20, 25, 30), ThermalPrintingService.FOOTER_FEED_MM_OPTIONS)
        assertEquals(20, ThermalPrintingService.DEFAULT_FOOTER_FEED_MM)
        assertEquals(3, ThermalPrintingService.TOP_MARGIN_MM)
        assertEquals(80, ThermalPrintingService.mmToDots(10))
        assertEquals(120, ThermalPrintingService.mmToDots(15))
        assertEquals(160, ThermalPrintingService.mmToDots(20))
        assertEquals(200, ThermalPrintingService.mmToDots(25))
        assertEquals(240, ThermalPrintingService.mmToDots(30))

        // 3 mm top margin -> ESC J 24 (0x1B 0x4A 0x18)
        val topMargin = ThermalPrintingService.buildTopMarginEscPosBytes()
        assertEquals(3, topMargin.size)
        assertEquals(0x1B.toByte(), topMargin[0])
        assertEquals(0x4A.toByte(), topMargin[1])
        assertEquals(24.toByte(), topMargin[2])

        // 40 mm = 320 dots -> repeats ESC J 255 + ESC J 65
        val multiFeed = ThermalPrintingService.buildFooterFeedEscPosBytes(
            feedMm = 40,
            commandMode = ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS
        )
        assertEquals(6, multiFeed.size)
        assertEquals(0x1B.toByte(), multiFeed[0])
        assertEquals(0x4A.toByte(), multiFeed[1])
        assertEquals(255.toByte(), multiFeed[2])
        assertEquals(0x1B.toByte(), multiFeed[3])
        assertEquals(0x4A.toByte(), multiFeed[4])
        assertEquals(65.toByte(), multiFeed[5])

        // Fallback mode uses ESC d n (0x1B 0x64 n)
        val fallbackFeed = ThermalPrintingService.buildFooterFeedEscPosBytes(
            feedMm = 15,
            commandMode = ThermalPrintingService.PaperFeedCommandMode.ESC_D_LINES_FALLBACK
        )
        assertEquals(3, fallbackFeed.size)
        assertEquals(0x1B.toByte(), fallbackFeed[0])
        assertEquals(0x64.toByte(), fallbackFeed[1])
        assertEquals(4.toByte(), fallbackFeed[2])
    }

    @Test
    fun rasterEncoderEmits3MmTopMarginAndPostFeedDelayScalesWithReceiptLength() {
        val pixels = IntArray(384 * 2) { 0xFFFFFFFF.toInt() }
        val rasterOnly = ThermalPrintingService.encodeMonoPixelsToRasterEscPos(pixels, 384, 2)
        // Expected length: 2 (ESC @) + 3 (ESC a 1) + 3 (ESC J 24 top margin) + 8 (GS v 0 header) + 48*2 (pixels) = 112 bytes
        assertEquals(16 + 48 * 2, rasterOnly.size)

        val shortDelay = ThermalPrintingService.computePostFeedDelayMs(1024)
        val mediumDelay = ThermalPrintingService.computePostFeedDelayMs(25 * 1024)
        val longDelay = ThermalPrintingService.computePostFeedDelayMs(90 * 1024)
        assertTrue("Short receipt delay must be >= 500ms", shortDelay >= 500L)
        assertTrue("Longer receipt must wait longer ($mediumDelay > $shortDelay)", mediumDelay > shortDelay)
        assertTrue("Very long receipt must wait longer ($longDelay > $mediumDelay)", longDelay > mediumDelay)
        assertTrue("Delay is safely capped <= 3000ms", longDelay <= 3000L)
    }

    @Test
    fun buildBillCheckoutUpiPayUrlFormatsOnlyFiveRequiredParamsAndRejectsBlankVpa() {
        // Blank or invalid VPA -> returns null (never hardcoded fallback!)
        assertNull(UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl("", "My Shop", 100.0, "#181789"))
        assertNull(UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl("not-a-vpa", "My Shop", 100.0, "#181789"))
        assertNull(UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl("shop@okaxis", "My Shop", 0.0, "#181789"))

        val url = UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl(
            upiVpa = "shopowner@okhdfcbank",
            storeName = "Kali Mata Variety Store",
            amount = 320.5,
            billNo = "#254E57",
            isDuePayment = false
        )
        assertNotNull(url)
        val u = url!!
        assertTrue(u.startsWith("upi://pay?"))
        val params = u.removePrefix("upi://pay?").split("&").associate {
            val idx = it.indexOf('=')
            it.substring(0, idx) to it.substring(idx + 1)
        }
        assertEquals(setOf("pa", "pn", "am", "cu", "tn"), params.keys)
        assertEquals("shopowner@okhdfcbank", params["pa"])
        assertEquals("Kali%20Mata%20Variety%20Store", params["pn"])
        assertEquals("320.50", params["am"])
        assertEquals("INR", params["cu"])
        assertEquals("Bill%20254E57", params["tn"])
        assertFalse("Must NOT contain tr", params.containsKey("tr"))
        assertFalse("Must NOT contain mc", params.containsKey("mc"))
        assertFalse("Must NOT contain mode", params.containsKey("mode"))
        assertFalse("Must NOT contain purpose", params.containsKey("purpose"))
        assertFalse("Must use %20 instead of + in query values", u.contains("+"))
    }

    @Test
    fun receiptDocumentIncludesDynamicUpiQrForUpiAndCreditOnlyAndSkipsCashOrEmptyVpa() {
        val (cashSale, cashItems) = sampleCashSale()
        val profileWithVpa = ReceiptStoreProfile(
            storeName = "Kali Mata Variety Store",
            address = "Station Road",
            phone = "9876543210",
            upiVpa = "shopowner@okhdfcbank"
        )

        // 1. Fully paid CASH sale -> QR MUST be skipped even with valid VPA and setting enabled
        val cashDocEn = ThermalPrintingService.buildReceiptDocument(cashSale, cashItems, isBengali = false, storeProfile = profileWithVpa)
        assertNull("Cash sale must not generate a UPI QR block", cashDocEn.upiQrBlock)

        // 2. UPI sale (EN & BN): QR uses net bill total (320.00), Pay ₹320.00 under QR
        val upiSale = cashSale.copy(
            id = "upi-bill-181789",
            paymentMode = "UPI",
            receivedAmount = 320.0,
            dueAmount = 0.0
        )
        val upiDocEn = ThermalPrintingService.buildReceiptDocument(upiSale, cashItems, isBengali = false, storeProfile = profileWithVpa)
        assertNotNull(upiDocEn.upiQrBlock)
        assertFalse(upiDocEn.upiQrBlock!!.isDuePayment)
        assertEquals(320.0, upiDocEn.upiQrBlock!!.amount, 0.001)
        assertEquals("Scan to pay", upiDocEn.upiQrBlock!!.caption)
        assertEquals("Pay ₹320.00", upiDocEn.upiQrBlock!!.payAmountLine)
        assertEquals("UPI ID: shopowner@okhdfcbank", upiDocEn.upiQrBlock!!.upiIdLine)
        assertTrue(upiDocEn.upiQrBlock!!.upiUrl.contains("am=320.00"))

        val upiDocBn = ThermalPrintingService.buildReceiptDocument(upiSale, cashItems, isBengali = true, storeProfile = profileWithVpa)
        assertNotNull(upiDocBn.upiQrBlock)
        assertEquals("পেমেন্ট করতে স্ক্যান করুন", upiDocBn.upiQrBlock!!.caption)
        assertEquals("পরিশোধ করুন ₹৩২০.০০", upiDocBn.upiQrBlock!!.payAmountLine)

        // 3. Credit sale (previousBalance 71 + due 170 = Total due 241.00) in English & Bengali:
        //    QR amount MUST equal customer's Total due after this bill (241.00) and print "Pay ₹241.00"
        val creditSale = cashSale.copy(
            id = "credit-bill-ABCDEF",
            totalAmount = 220.0,
            discount = 0.0,
            finalAmount = 220.0,
            paymentMode = "CREDIT",
            customerId = "c1",
            customerName = "Ramesh Das",
            receivedAmount = 50.0,
            dueAmount = 170.0,
            previousBalance = 71.0
        )
        val creditItems = listOf(cashItems.first().copy(quantity = 1.0, unitPrice = 220.0, subtotal = 220.0, mrp = 220.0))

        val creditDocEn = ThermalPrintingService.buildReceiptDocument(creditSale, creditItems, isBengali = false, storeProfile = profileWithVpa)
        assertNotNull(creditDocEn.upiQrBlock)
        assertTrue(creditDocEn.upiQrBlock!!.isDuePayment)
        assertEquals(241.0, creditDocEn.upiQrBlock!!.amount, 0.001)
        assertEquals("Scan to pay due", creditDocEn.upiQrBlock!!.caption)
        assertEquals("Pay ₹241.00", creditDocEn.upiQrBlock!!.payAmountLine)
        assertEquals("UPI ID: shopowner@okhdfcbank", creditDocEn.upiQrBlock!!.upiIdLine)
        assertTrue(creditDocEn.upiQrBlock!!.upiUrl.contains("am=241.00"))

        val creditDocBn = ThermalPrintingService.buildReceiptDocument(creditSale, creditItems, isBengali = true, storeProfile = profileWithVpa)
        assertNotNull(creditDocBn.upiQrBlock)
        assertEquals("বকেয়া পরিশোধ করতে স্ক্যান করুন", creditDocBn.upiQrBlock!!.caption)
        assertEquals("পরিশোধ করুন ₹২৪১.০০", creditDocBn.upiQrBlock!!.payAmountLine)
        assertEquals("UPI ID: shopowner@okhdfcbank", creditDocBn.upiQrBlock!!.upiIdLine)
        assertTrue(creditDocBn.upiQrBlock!!.upiUrl.contains("am=241.00"))

        // 4. Empty VPA -> QR is skipped completely
        val emptyVpaDoc = ThermalPrintingService.buildReceiptDocument(
            creditSale, creditItems, isBengali = false, storeProfile = profileWithVpa.copy(upiVpa = "")
        )
        assertNull(emptyVpaDoc.upiQrBlock)

        // 5. Setting disabled -> QR is skipped completely
        val disabledQrDoc = ThermalPrintingService.buildReceiptDocument(
            creditSale, creditItems, isBengali = false, storeProfile = profileWithVpa, includeUpiQr = false
        )
        assertNull(disabledQrDoc.upiQrBlock)
    }

    @Test
    fun qrCodeGeneratorMinimizesVersionAcrossEccLAndMAndComputesExactIntegerDots() {
        assertEquals(0x07C94, QrCodeGenerator.computeVersionBits(7))
        assertEquals(0x085BC, QrCodeGenerator.computeVersionBits(8))
        assertEquals(0x09A99, QrCodeGenerator.computeVersionBits(9))
        assertEquals(0x0A4D3, QrCodeGenerator.computeVersionBits(10))

        // Compact 5-param UPI URL (~98 bytes) fits in Version 5 (37x37) with Level L instead of jumping to Version 6 with Level M
        val compactUpiUrl = UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl(
            upiVpa = "merchant@okhdfcbank",
            storeName = "Kali Mata Variety Store",
            amount = 241.0,
            billNo = "#254E57"
        )!!
        val compactCfg = QrCodeGenerator.selectOptimalConfig(compactUpiUrl)
        assertTrue("Compact UPI URL should stay <= Version 5 (got V${compactCfg.version})", compactCfg.version <= 5)

        // When payload fits in the SAME version under both L and M (e.g. 60 bytes -> V4 L=78, V4 M=62), M is chosen
        val mediumText = "upi://pay?pa=ab@okaxis&pn=Shop&am=10.00&cu=INR&tn=Bill%2012"
        val mediumCfg = QrCodeGenerator.selectOptimalConfig(mediumText)
        assertEquals(4, mediumCfg.version)
        assertEquals(QrCodeGenerator.EccLevel.M, mediumCfg.eccLevel)

        // Integer-dot sizing: modules = qrSize + 8, dotsPerModule = floor(maxWidthDots / modules)
        val layout58 = QrCodeGenerator.computeThermalQrLayout(qrSize = 37, maxWidthDots = 300)
        assertEquals(45, layout58.totalModules)
        assertEquals(6, layout58.dotsPerModule) // floor(300 / 45) = 6
        assertEquals(270, layout58.bitmapSizeDots)
        assertTrue(layout58.bitmapSizeDots <= 300)

        val layout80 = QrCodeGenerator.computeThermalQrLayout(qrSize = 37, maxWidthDots = 450)
        assertEquals(45, layout80.totalModules)
        assertEquals(10, layout80.dotsPerModule) // floor(450 / 45) = 10
        assertEquals(450, layout80.bitmapSizeDots)

        // Very long text still supports Versions 7..10
        val veryLongText = "upi://pay?pa=verylongmerchantname@okhdfcbank&pn=Kali%20Mata%20Variety%20Store%20Branch&am=1485.75&cu=INR&tn=Bill%20181789012345678901234567890"
        val matrix = QrCodeGenerator.generateMatrix(veryLongText)
        assertTrue("Very long URL must select Version >= 7 (size >= 45), got ${matrix.size}", matrix.size >= 45)
        assertEquals(matrix.size, matrix[0].size)
        assertTrue(matrix[0][0])
        assertTrue(matrix[0][matrix.size - 1])
        assertTrue(matrix[matrix.size - 1][0])
    }

    @Test
    fun storeInfoManagerSanitizesLegacyHardcodedVpaAndNormalizesFeedSettings() {
        assertEquals("", com.example.data.store.StoreInfoManager.sanitizeVpa(null))
        assertEquals("", com.example.data.store.StoreInfoManager.sanitizeVpa("   "))
        assertEquals("", com.example.data.store.StoreInfoManager.sanitizeVpa("kalimata@upi"))
        assertEquals("", com.example.data.store.StoreInfoManager.sanitizeVpa("KALIMATA.STORE@UPI"))
        assertEquals("owner@okhdfcbank", com.example.data.store.StoreInfoManager.sanitizeVpa("  owner@okhdfcbank  "))

        assertEquals(20, ThermalPrintingService.normalizeFeedMm(0))
        assertEquals(20, ThermalPrintingService.normalizeFeedMm(12))
        assertEquals(10, ThermalPrintingService.normalizeFeedMm(10))
        assertEquals(15, ThermalPrintingService.normalizeFeedMm(15))
        assertEquals(20, ThermalPrintingService.normalizeFeedMm(20))
        assertEquals(25, ThermalPrintingService.normalizeFeedMm(25))
        assertEquals(30, ThermalPrintingService.normalizeFeedMm(30))

        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
            ThermalPrintingService.PaperFeedCommandMode.fromKey(null)
        )
        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
            ThermalPrintingService.PaperFeedCommandMode.fromKey("UNIVERSAL")
        )
        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.ESC_J_DOTS,
            ThermalPrintingService.PaperFeedCommandMode.fromKey("ESC_J")
        )
        assertEquals(
            ThermalPrintingService.PaperFeedCommandMode.ESC_D_LINES_FALLBACK,
            ThermalPrintingService.PaperFeedCommandMode.fromKey("ESC_D")
        )
    }

    @Test
    fun upiVpaValidationRejectsPlaceholdersAndInvalidFormatsAndQrMatchesUpiLine() {
        val invalidVpas = listOf(
            "",
            "   ",
            "kalimata.store@upi",
            "KALIMATA.STORE@UPI",
            "kalimata@upi",
            "example@upi",
            "test@upi",
            "name@handle",
            "noatsign",
            "a@b",
            "bad vpa@okaxis",
            "@okaxis",
            "shop@"
        )
        val (sale, items) = sampleCashSale()
        val upiSale = sale.copy(paymentMode = "UPI", receivedAmount = 320.0)
        for (bad in invalidVpas) {
            assertFalse("Expected invalid VPA: '$bad'", UpiQrUrlBuilder.isValidUpiVpa(bad))
            assertEquals("", UpiQrUrlBuilder.sanitizeValidUpiVpa(bad))
            assertNull(UpiQrUrlBuilder.buildBillCheckoutUpiPayUrl(bad, "Kali Mata Variety Store", 120.0, "#181789"))

            val doc = ThermalPrintingService.buildReceiptDocument(
                sale = upiSale,
                items = items,
                isBengali = false,
                storeProfile = ReceiptStoreProfile(
                    storeName = "Kali Mata Variety Store",
                    upiVpa = bad
                )
            )
            assertNull("Receipt must omit QR and UPI ID line for invalid/placeholder VPA '$bad'", doc.upiQrBlock)
        }

        // Credit sale QR URL must carry exact pa, pn, am (= due amount), cu=INR and match upiIdLine
        val creditSale = sale.copy(
            id = "sale-credit-991122",
            totalAmount = 450.0,
            discount = 0.0,
            finalAmount = 450.0,
            paymentMode = "CREDIT",
            customerId = "cust-1",
            customerName = "Anil Roy",
            receivedAmount = 150.0,
            dueAmount = 300.0,
            previousBalance = 100.0
        )
        val creditItems = listOf(items.first().copy(quantity = 1.0, unitPrice = 450.0, subtotal = 450.0))
        val validVpa = "real.merchant@okicici"
        val creditDoc = ThermalPrintingService.buildReceiptDocument(
            sale = creditSale,
            items = creditItems,
            isBengali = false,
            storeProfile = ReceiptStoreProfile(
                storeName = "Kali Mata Variety Store",
                address = "Station Road",
                phone = "9876543210",
                upiVpa = validVpa
            )
        )
        val qrBlock = creditDoc.upiQrBlock
        assertNotNull(qrBlock)
        assertEquals("UPI ID: $validVpa", qrBlock!!.upiIdLine)
        assertTrue(qrBlock.upiUrl.contains("pa=$validVpa"))
        assertTrue(qrBlock.upiUrl.contains("pn=Kali%20Mata%20Variety%20Store"))
        // Credit sale QR uses customer's total due after this bill (previous 100 + due 300 = 400.00)
        assertTrue(qrBlock.upiUrl.contains("am=400.00"))
        assertEquals("Pay ₹400.00", qrBlock.payAmountLine)
        assertTrue(qrBlock.upiUrl.contains("cu=INR"))
    }

    @Test
    fun bengaliUnitTranslationsMapAllRequiredItemUnits() {
        val expected = mapOf(
            "piece" to "পিস",
            "packet" to "প্যাকেট",
            "bottle" to "বোতল",
            "kg" to "কেজি",
            "gm" to "গ্রাম",
            "liter" to "লিটার",
            "box" to "বাক্স",
            "pack" to "প্যাক"
        )
        for ((enUnit, bnUnit) in expected) {
            assertEquals("Bengali translation for $enUnit", bnUnit, BengaliReceiptTranslator.translateUnit(enUnit, isBengali = true))
            assertEquals("English unit preserved for $enUnit", enUnit, BengaliReceiptTranslator.translateUnit(enUnit, isBengali = false))
            assertEquals("২ $bnUnit", BengaliReceiptTranslator.formatQuantityWithUnit(2.0, enUnit, isBengali = true))
        }
    }

    @Test
    fun bluetoothPrinterDeviceFilterMatchesPrintersAndExcludesAudioOrPhones() {
        val imagingMajorClass = 0x0600 // BluetoothClass.Device.Major.IMAGING
        val audioMajorClass = 0x0400   // BluetoothClass.Device.Major.AUDIO_VIDEO
        val phoneMajorClass = 0x0200   // BluetoothClass.Device.Major.PHONE

        // Matches by Bluetooth imaging major class
        assertTrue(ThermalPrintingService.isLikelyPrinterDevice("Unknown Device", imagingMajorClass, 0x0680))
        // Matches by name keywords (printer / POS / BT / Seznik)
        assertTrue(ThermalPrintingService.isLikelyPrinterDevice("Seznik Mini 58", 0x1F00, 0x1F00))
        assertTrue(ThermalPrintingService.isLikelyPrinterDevice("Thermal Printer 58mm", 0x1F00, 0x1F00))
        assertTrue(ThermalPrintingService.isLikelyPrinterDevice("RPP02N POS-58", 0x1F00, 0x1F00))
        assertTrue(ThermalPrintingService.isLikelyPrinterDevice("BT-58D", 0x1F00, 0x1F00))

        // Excludes non-printer Bluetooth peripherals
        assertFalse(ThermalPrintingService.isLikelyPrinterDevice("AirPods Pro", audioMajorClass, 0x0418))
        assertFalse(ThermalPrintingService.isLikelyPrinterDevice("JBL Flip 6", audioMajorClass, 0x0414))
        assertFalse(ThermalPrintingService.isLikelyPrinterDevice("Pixel 9 Pro", phoneMajorClass, 0x020C))
        assertFalse(ThermalPrintingService.isLikelyPrinterDevice("Car Multimedia", audioMajorClass, 0x0420))
    }

    @Test
    fun storeNameUsesBengaliProfileInBengaliModeWithEnglishFallback() {
        val (sale, items) = sampleCashSale()
        val bilingualProfile = ReceiptStoreProfile(
            storeName = "Kali Mata Variety Store",
            storeNameBn = "কালী মাতা ভ্যারাইটি স্টোর"
        )
        val bnDoc = ThermalPrintingService.buildReceiptDocument(sale, items, isBengali = true, storeProfile = bilingualProfile)
        assertEquals("কালী মাতা ভ্যারাইটি স্টোর", bnDoc.shopName)

        val enDoc = ThermalPrintingService.buildReceiptDocument(sale, items, isBengali = false, storeProfile = bilingualProfile)
        assertEquals("Kali Mata Variety Store", enDoc.shopName)

        // When Bengali store name is empty, Bengali mode falls back to English store name
        val englishOnlyProfile = ReceiptStoreProfile(
            storeName = "Kali Mata Variety Store",
            storeNameBn = ""
        )
        val bnFallbackDoc = ThermalPrintingService.buildReceiptDocument(sale, items, isBengali = true, storeProfile = englishOnlyProfile)
        assertEquals("Kali Mata Variety Store", bnFallbackDoc.shopName)
    }

    @Test
    fun buyByAmountPreservesExactRupeeSubtotalWithZeroRoundOff() {
        val salt = com.example.data.model.Product(
            id = "prod-salt",
            nameEn = "Salt",
            nameBn = "লবণ",
            unitType = "kg",
            sellingPrice = 28.0,
            costPrice = 20.0
        )
        val cart = mutableListOf<com.example.ui.model.CartItem>()
        val added = PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = salt,
            unitType = "kg",
            quantity = PosCartLogic.computeQuantityForExactAmount(100.0, 28.0),
            exactSubtotal = 100.0
        )

        assertEquals(100.0, added.exactSubtotal!!, 0.0001)
        assertEquals(100.0, added.subtotal, 0.0001)
        assertEquals(100.0 / 28.0, added.quantity, 1e-6)

        val saleItem = SaleCostCalculator.normalizeSaleItem(
            SaleItem(
                id = "si-1",
                saleId = "sale-salt-01",
                productId = salt.id,
                productNameEn = salt.nameEn,
                productNameBn = salt.nameBn,
                unitType = added.unitType,
                quantity = added.quantity,
                unitPrice = added.unitPrice,
                costPrice = added.costPrice,
                subtotal = BillDiscountCalculator.round2(added.subtotal),
                totalCost = added.totalCost
            ),
            salt
        )
        assertEquals(100.0, saleItem.subtotal, 0.0001)

        val sale = Sale(
            id = "sale-salt-01",
            datetime = 1763856000000L,
            totalAmount = 100.0,
            discount = 0.0,
            finalAmount = 100.0,
            paymentMode = "CASH",
            receivedAmount = 100.0,
            dueAmount = 0.0
        )
        val totals = BengaliReceiptTranslator.calculateTotals(sale, listOf(saleItem))
        assertEquals(100.0, totals.subtotal, 0.0001)
        assertEquals(0.0, totals.roundOff, 0.0001)
        assertEquals(100.0, totals.netTotal, 0.0001)

        val doc = ThermalPrintingService.buildReceiptDocument(sale, listOf(saleItem), isBengali = false)
        assertEquals("₹100.00", doc.items.first().lineTotalRight)
        assertEquals("₹0.00", doc.preNetTotals[2].value) // Round off = ₹0.00
        assertEquals("₹100.00", doc.netTotalRow.value)
    }

    @Test
    fun universalRasterLfFeedAppendsBlankRowsWithAnchorAndOmitsCut() {
        val width = 16 // 2 bytes per row
        val height = 2
        val pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        pixels[0] = 0xFF000000.toInt()

        val feedMm = 20 // 20 * 8 = 160 blank rows -> total height = 162
        val bytes = ThermalPrintingService.encodeMonoPixelsToEscPos(
            pixels = pixels,
            width = width,
            height = height,
            feedMm = feedMm,
            feedCommandMode = ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF
        )

        // Header: ESC @ (2) + ESC a 1 (3) + ESC J topMargin (3) + GS v 0 0 (4) + xL xH yL yH (4)
        val gsIndex = (0 until bytes.size - 7).first { i ->
            bytes[i] == 0x1D.toByte() &&
                bytes[i + 1] == 0x76.toByte() &&
                bytes[i + 2] == 0x30.toByte() &&
                bytes[i + 3] == 0x00.toByte()
        }
        val xL = bytes[gsIndex + 4].toInt() and 0xFF
        val xH = bytes[gsIndex + 5].toInt() and 0xFF
        val yL = bytes[gsIndex + 6].toInt() and 0xFF
        val yH = bytes[gsIndex + 7].toInt() and 0xFF
        val encodedWidthBytes = xL + (xH shl 8)
        val encodedHeight = yL + (yH shl 8)
        assertEquals(2, encodedWidthBytes)
        assertEquals(height + (feedMm * 8), encodedHeight)

        // Trailing bytes after raster must be exactly [0x0A, 0x0A] (no GS V 1 auto-cutter bytes)
        val rasterEnd = gsIndex + 8 + (encodedWidthBytes * encodedHeight)
        assertEquals(rasterEnd + 2, bytes.size)
        assertEquals(0x0A.toByte(), bytes[rasterEnd])
        assertEquals(0x0A.toByte(), bytes[rasterEnd + 1])

        // Bottom-left anchor dot (bit 7 = 0x80) must be set on the very last raster row
        val lastRowStart = rasterEnd - encodedWidthBytes
        assertEquals(0x80.toByte(), bytes[lastRowStart])
        assertEquals(0x00.toByte(), bytes[lastRowStart + 1])

        // Standalone manual Feed Paper in UNIVERSAL_RASTER_LF builds a raster strip of height = mmToDots(feedMm) + LF, LF
        val standalone = ThermalPrintingService.buildStandalonePaperFeedPayload(
            feedMm = 20,
            commandMode = ThermalPrintingService.PaperFeedCommandMode.UNIVERSAL_RASTER_LF,
            paperWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM
        )
        val standaloneGs = (0 until standalone.size - 7).first { i ->
            standalone[i] == 0x1D.toByte() &&
                standalone[i + 1] == 0x76.toByte() &&
                standalone[i + 2] == 0x30.toByte() &&
                standalone[i + 3] == 0x00.toByte()
        }
        val swBytes = (standalone[standaloneGs + 4].toInt() and 0xFF) +
            ((standalone[standaloneGs + 5].toInt() and 0xFF) shl 8)
        val shRows = (standalone[standaloneGs + 6].toInt() and 0xFF) +
            ((standalone[standaloneGs + 7].toInt() and 0xFF) shl 8)
        assertEquals(ThermalPrintingService.PaperWidth.WIDTH_58MM.dotsWidth / 8, swBytes)
        assertEquals(160, shRows)
        val standaloneRasterEnd = standaloneGs + 8 + (swBytes * shRows)
        assertEquals(0x80.toByte(), standalone[standaloneRasterEnd - swBytes])
        assertEquals(0x0A.toByte(), standalone[standaloneRasterEnd])
        assertEquals(0x0A.toByte(), standalone[standaloneRasterEnd + 1])
    }
}
