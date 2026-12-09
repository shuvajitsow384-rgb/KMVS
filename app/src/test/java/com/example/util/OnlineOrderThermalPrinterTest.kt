package com.example.util

import com.example.data.model.OnlineOrder
import com.example.data.model.OnlineOrderItem
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineOrderThermalPrinterTest {

    @Test
    fun formatBilingualItemName_combinesDistinctEnglishAndBengaliWithoutDuplicates() {
        assertEquals(
            "Potato (আলু)",
            OnlineOrderThermalPrinter.formatBilingualItemName("Potato", "আলু")
        )
        assertEquals(
            "Cycle Rhythm",
            OnlineOrderThermalPrinter.formatBilingualItemName("Cycle Rhythm", "cycle rhythm")
        )
        assertEquals(
            "Mustard Oil",
            OnlineOrderThermalPrinter.formatBilingualItemName("Mustard Oil", "")
        )
        assertEquals(
            "সর্ষের তেল",
            OnlineOrderThermalPrinter.formatBilingualItemName("", "সর্ষের তেল")
        )
        assertEquals(
            "Item",
            OnlineOrderThermalPrinter.formatBilingualItemName("   ", "")
        )
    }

    @Test
    fun buildOrderTrackingUrl_usesCleanOrderNumberAndFallsBackToId() {
        val withOrderNum = OnlineOrder(id = "doc_123", orderNumber = "#KM-261207-8O3MB")
        assertEquals(
            "${OnlineOrderThermalPrinter.ONLINE_ORDER_TRACK_BASE_URL}?order=KM-261207-8O3MB",
            OnlineOrderThermalPrinter.buildOrderTrackingUrl(withOrderNum)
        )

        val withoutOrderNum = OnlineOrder(id = "doc_999", orderNumber = "  ")
        assertEquals(
            "${OnlineOrderThermalPrinter.ONLINE_ORDER_TRACK_BASE_URL}?order=doc_999",
            OnlineOrderThermalPrinter.buildOrderTrackingUrl(withoutOrderNum)
        )
    }

    @Test
    fun paiseRoundingAndUpiQrAmount_roundHalfUpWithoutDoubleDrift() {
        // Pure integer paise rounding (HALF_UP: < 50p down, >= 50p up)
        assertEquals(0L, OnlineOrderThermalPrinter.roundPaiseToNearestRupee(0L))
        assertEquals(0L, OnlineOrderThermalPrinter.roundPaiseToNearestRupee(49L))
        assertEquals(1L, OnlineOrderThermalPrinter.roundPaiseToNearestRupee(50L))
        assertEquals(18L, OnlineOrderThermalPrinter.roundPaiseToNearestRupee(1849L))
        assertEquals(19L, OnlineOrderThermalPrinter.roundPaiseToNearestRupee(1850L))
        assertEquals(100L, OnlineOrderThermalPrinter.roundPaiseToNearestRupee(9950L))
        assertEquals(250L, OnlineOrderThermalPrinter.roundPaiseToNearestRupee(24950L))

        val storeProfile = ReceiptStoreProfile(
            storeName = "Kali Mata Variety Store",
            upiVpa = "shopowner@okhdfcbank"
        )
        val baseItem = OnlineOrderItem(
            productId = "p1",
            nameEn = "Atta",
            nameBn = "আটা",
            quantity = 1.0,
            unitType = "kg",
            unitPrice = 249.50,
            subtotal = 249.50
        )

        // 249.50 -> rounds up to Rs 250 -> am=250.00, tn=Order%20KM-261208-EPBP2
        val roundUpOrder = OnlineOrder(
            id = "ord_ru",
            orderNumber = "KM-261208-EPBP2",
            customerName = "Arup",
            orderType = "DELIVERY",
            status = "ACCEPTED",
            paymentStatus = "PENDING",
            items = listOf(baseItem),
            totalAmount = 249.50,
            finalTotal = 249.50
        )
        val docEn = OnlineOrderThermalPrinter.buildOnlineOrderSlipDocument(
            order = roundUpOrder,
            storeProfile = storeProfile,
            isBengali = false,
            configuredModes = PaymentModeRegistry.BUILT_IN_MODES
        )
        assertFalse(docEn.isSettled)
        assertNull(docEn.settledStampText)
        assertEquals(250L, docEn.upiQrAmountRupees)
        assertEquals("Scan to pay Rs 250", docEn.upiQrCaption)
        assertEquals("Final amount may change at delivery", docEn.upiQrNote)
        val upiUrlEn = docEn.upiQrUrl
        assertNotNull(upiUrlEn)
        assertTrue(upiUrlEn!!.startsWith("upi://pay?"))
        assertTrue(upiUrlEn.contains("pa=shopowner@okhdfcbank"))
        assertTrue(upiUrlEn.contains("pn=Kali%20Mata%20Variety%20Store"))
        assertTrue(upiUrlEn.contains("am=250.00"))
        assertTrue(upiUrlEn.contains("cu=INR"))
        assertTrue(upiUrlEn.contains("tn=Order%20KM-261208-EPBP2"))

        // 249.49 -> rounds down to Rs 249, Bengali caption
        val roundDownOrder = roundUpOrder.copy(totalAmount = 249.49, finalTotal = 249.49)
        val docBn = OnlineOrderThermalPrinter.buildOnlineOrderSlipDocument(
            order = roundDownOrder,
            storeProfile = storeProfile,
            isBengali = true,
            configuredModes = PaymentModeRegistry.BUILT_IN_MODES
        )
        assertEquals(249L, docBn.upiQrAmountRupees)
        assertEquals("পে করতে স্ক্যান করুন ₹249", docBn.upiQrCaption)
        assertEquals("Final amount may change at delivery", docBn.upiQrNote)
        assertTrue(docBn.upiQrUrl!!.contains("am=249.00"))
        assertTrue(docBn.upiQrUrl!!.contains("tn=Order%20KM-261208-EPBP2"))
    }

    @Test
    fun buildOnlineOrderSlipDocument_pickupPendingOrderIncludesBannerSlotPhoneBilingualItemsUpiQrAndBarcode() {
        val order = OnlineOrder(
            id = "ord_1",
            orderNumber = "KM-261207-8O3MB",
            customerName = "Shuvajit show",
            customerPhone = "9609319228",
            orderType = "PICKUP",
            deliveryTimeSlot = "Today 10:00 AM - 11:00 AM",
            status = "PENDING",
            paymentStatus = "PENDING",
            paymentMode = "COD",
            items = listOf(
                OnlineOrderItem(
                    productId = "p1",
                    nameEn = "Cycle Rhythm",
                    nameBn = "সয়কল আমবের",
                    quantity = 1.0,
                    unitType = "piece",
                    unitPrice = 10.0,
                    subtotal = 10.0
                ),
                OnlineOrderItem(
                    productId = "p2",
                    nameEn = "Potato",
                    nameBn = "আলু",
                    quantity = 0.5,
                    unitType = "kg",
                    unitPrice = 16.0,
                    subtotal = 8.0
                )
            ),
            totalAmount = 18.0,
            finalTotal = 18.0,
            createdAt = 1733541960000L
        )

        val doc = OnlineOrderThermalPrinter.buildOnlineOrderSlipDocument(
            order = order,
            storeProfile = ReceiptStoreProfile(
                storeName = "Kali Mata Variety Store",
                address = "Main Road, Kolkata",
                phone = "9876543210",
                upiVpa = "merchant@okaxis"
            ),
            isBengali = false,
            configuredModes = PaymentModeRegistry.BUILT_IN_MODES
        )

        assertFalse(doc.isDelivery)
        assertEquals("PICKUP ORDER", doc.fulfillmentBanner)
        assertEquals("#KM-261207-8O3MB", doc.orderNumberDisplay)
        assertEquals("Pending", doc.statusLabel)
        assertEquals("Slot: Today 10:00 AM - 11:00 AM", doc.timeSlotLine)
        assertEquals("Customer: Shuvajit show", doc.customerNameLine)
        assertEquals("Phone: 9609319228", doc.customerPhoneLine)
        assertNull(doc.deliveryAddressLine)
        assertNull(doc.customerNoteLine)

        assertEquals(2, doc.items.size)
        assertEquals("Cycle Rhythm (সয়কল আমবের)", doc.items[0].bilingualName)
        assertEquals("1 piece × ₹10.00", doc.items[0].qtyAndRateLeft)
        assertEquals("₹10.00", doc.items[0].lineTotalRight)

        assertEquals("Potato (আলু)", doc.items[1].bilingualName)
        assertEquals("0.5 kg × ₹16.00", doc.items[1].qtyAndRateLeft)
        assertEquals("₹8.00", doc.items[1].lineTotalRight)

        assertEquals(1, doc.preNetTotals.size)
        assertEquals("Subtotal", doc.preNetTotals[0].label)
        assertEquals("₹18.00", doc.preNetTotals[0].value)
        assertEquals("NET TOTAL", doc.netTotalRow.label)
        assertEquals("₹18.00", doc.netTotalRow.value)
        assertEquals("Payment: Payment Pending", doc.paymentStatusLine)
        assertEquals("Total Items: 2", doc.itemsCountLine)

        // UPI payment QR replaces old order-scan QR
        assertEquals("Scan to pay Rs 18", doc.upiQrCaption)
        assertEquals("Final amount may change at delivery", doc.upiQrNote)
        assertTrue(doc.upiQrUrl!!.contains("am=18.00"))
        assertTrue(doc.upiQrUrl!!.contains("tn=Order%20KM-261207-8O3MB"))

        // Short suffix Code 128 barcode payload & human-readable text
        assertEquals("8O3MB", doc.barcodePayload)
        assertEquals("8O3MB", doc.barcodeHumanReadableText)
    }

    @Test
    fun buildOnlineOrderSlipDocument_settledOrderPrintsPaidStampAndNoQrWithBarcode() {
        val customModes = PaymentModeRegistry.BUILT_IN_MODES + PaymentModeOption(
            id = "custom_phonepe",
            nameEn = "PhonePe",
            nameBn = "ফোনপে",
            behavior = PaymentModeBehavior.UPI_LIKE,
            isBuiltIn = false,
            sortOrder = 3
        )
        val order = OnlineOrder(
            id = "ord_2",
            orderNumber = "KM-261207-DEL01",
            customerName = "Riya Sen",
            customerPhone = "9830011223",
            orderType = "DELIVERY",
            deliveryAddress = "42 Lake Road, Near Metro Gate 2",
            deliveryTimeSlot = "Today 4:00 PM - 6:00 PM",
            status = "COMPLETED",
            paymentStatus = "PAID",
            paymentMode = "PhonePe",
            items = listOf(
                OnlineOrderItem(
                    productId = "p3",
                    nameEn = "Mustard Oil",
                    nameBn = "সর্ষের তেল",
                    quantity = 1.0,
                    unitType = "litre",
                    unitPrice = 200.0,
                    subtotal = 200.0
                )
            ),
            totalAmount = 200.0,
            discountType = "PERCENT",
            discountValue = 10.0,
            discountAmount = 20.0,
            finalTotal = 180.0,
            note = "Call at gate before arrival",
            createdAt = 1733545560000L
        )

        val doc = OnlineOrderThermalPrinter.buildOnlineOrderSlipDocument(
            order = order,
            storeProfile = ReceiptStoreProfile(
                storeName = "Kali Mata Store",
                upiVpa = "merchant@okaxis"
            ),
            isBengali = false,
            configuredModes = customModes
        )

        assertTrue(doc.isDelivery)
        assertEquals("DELIVERY ORDER", doc.fulfillmentBanner)
        assertEquals("Completed", doc.statusLabel)
        assertEquals("Address: 42 Lake Road, Near Metro Gate 2", doc.deliveryAddressLine)
        assertEquals("Note: Call at gate before arrival", doc.customerNoteLine)

        assertEquals(2, doc.preNetTotals.size)
        assertEquals("Subtotal", doc.preNetTotals[0].label)
        assertEquals("₹200.00", doc.preNetTotals[0].value)
        assertEquals("Discount (10%)", doc.preNetTotals[1].label)
        assertEquals("-₹20.00", doc.preNetTotals[1].value)

        assertEquals("₹180.00", doc.netTotalRow.value)
        assertEquals("Payment: Paid (PhonePe)", doc.paymentStatusLine)

        // Settled order: prints "PAID" and NO QR, still prints short suffix barcode
        assertTrue(doc.isSettled)
        assertEquals("PAID", doc.settledStampText)
        assertNull(doc.upiQrUrl)
        assertNull(doc.upiQrCaption)
        assertNull(doc.upiQrNote)
        assertEquals("DEL01", doc.barcodePayload)
    }

    @Test
    fun buildOnlineOrderSlipDocument_bengaliKhataPreferenceUsesBengaliLabels() {
        val order = OnlineOrder(
            id = "ord_3",
            orderNumber = "KM-261207-KH01",
            customerName = "Subhash Das",
            customerPhone = "9123456789",
            orderType = "PICKUP",
            deliveryTimeSlot = "Evening",
            status = "ACCEPTED",
            paymentStatus = "PENDING",
            paymentPreference = "KHATA",
            items = listOf(
                OnlineOrderItem(
                    productId = "p4",
                    nameEn = "Rice",
                    nameBn = "চাল",
                    quantity = 2.0,
                    unitType = "kg",
                    unitPrice = 60.0,
                    subtotal = 120.0
                )
            ),
            totalAmount = 120.0,
            discountType = "FLAT",
            discountValue = 5.0,
            discountAmount = 5.0,
            finalTotal = 115.0,
            createdAt = 1733545560000L
        )

        val doc = OnlineOrderThermalPrinter.buildOnlineOrderSlipDocument(
            order = order,
            storeProfile = ReceiptStoreProfile(storeName = "কালী মাতা স্টোর"),
            isBengali = true,
            configuredModes = PaymentModeRegistry.BUILT_IN_MODES
        )

        assertEquals("PICKUP  •  পিকআপ", doc.fulfillmentBanner)
        assertEquals("গৃহীত", doc.statusLabel)
        assertEquals("স্লট: Evening", doc.timeSlotLine)
        assertEquals("ফোন: 9123456789", doc.customerPhoneLine)
        assertEquals("ছাড়", doc.preNetTotals[1].label)
        assertEquals("-₹5.00", doc.preNetTotals[1].value)
        assertEquals("মোট মূল্য", doc.netTotalRow.label)
        assertEquals("₹115.00", doc.netTotalRow.value)
        assertTrue(doc.paymentStatusLine.contains("খাতা অনুরোধ"))
        assertEquals("মোট পণ্য: 1 টি", doc.itemsCountLine)
        assertEquals("KH01", doc.barcodePayload)
    }

    @Test
    fun code128BarcodeGeneratorProducesExact3DotModules10ModuleQuietZoneAnd70DotHeight() {
        val suffix = OnlineOrderThermalPrinter.extractOrderShortSuffix("#KM-261208-EPBP2")
        assertEquals("EPBP2", suffix)

        val modules = Code128BarcodeGenerator.encodeModules(suffix)
        // Start B (11) + 5 data chars (55) + Checksum (11) + Stop (13) = 90 modules
        assertEquals(90, modules.size)
        // Start B pattern "211214": starts with 2 bars, 1 space, 1 bar, 2 spaces, 1 bar, 4 spaces
        assertTrue(modules[0] && modules[1] && !modules[2] && modules[3] && !modules[4] && !modules[5])
        // Stop pattern "2331112": ends with 2 bars
        assertTrue(modules[modules.lastIndex] && modules[modules.lastIndex - 1])

        // Thermal layout on 58 mm paper (384 dots): (90 + 20) * 3 = 330 <= 384
        val (layout, pixels) = Code128BarcodeGenerator.renderMonoPixels(
            payload = suffix,
            maxWidthDots = ThermalPrintingService.PaperWidth.WIDTH_58MM.dotsWidth
        )
        assertEquals("EPBP2", layout.payload)
        assertEquals(3, layout.moduleWidthDots)
        assertEquals(10, layout.quietZoneModules)
        assertEquals(70, layout.barHeightDots)
        assertEquals(330, layout.bitmapWidthDots)
        assertEquals(330 * 70, pixels.size)

        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        // Left 10-module quiet zone (30 dots) is pure white
        for (x in 0 until 30) {
            assertEquals("Left quiet zone dot $x must be white", white, pixels[x])
        }
        // First bar of Start B (2 modules = 6 dots) is pure black
        for (x in 30 until 36) {
            assertEquals("Start bar dot $x must be black", black, pixels[x])
        }
        // Right 10-module quiet zone (last 30 dots) is pure white
        for (x in 300 until 330) {
            assertEquals("Right quiet zone dot $x must be white", white, pixels[x])
        }
        // Zero grey pixels anywhere in the rendered barcode
        assertTrue(pixels.all { it == white || it == black })
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildOnlineOrderSlipDocument_throwsWhenOrderHasNoItems() {
        OnlineOrderThermalPrinter.buildOnlineOrderSlipDocument(
            order = OnlineOrder(id = "empty_1", orderNumber = "KM-EMPTY", items = emptyList()),
            configuredModes = PaymentModeRegistry.BUILT_IN_MODES
        )
    }
}
