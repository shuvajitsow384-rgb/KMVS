package com.example

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.util.SalesHistoryHelper
import com.example.util.SalesHistoryPaymentFilter
import com.example.util.SalesHistoryPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SalesHistoryHelperTest {

    @Test
    fun `detects suspected duplicate bills only when all fields match within 5 seconds`() {
        val baseTime = 1_763_442_360_000L // 10:26:00 am
        val sale1 = Sale(
            id = "sale_1",
            datetime = baseTime,
            totalAmount = 359.0,
            finalAmount = 359.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer",
            staffId = "staff_1",
            staffName = "Raju",
            createdByDeviceId = "dev_phone_a",
            createdByDeviceName = "Phone A"
        )
        val sale2 = Sale(
            id = "sale_2",
            datetime = baseTime + 4_500L, // within 5s, all fields identical
            totalAmount = 359.0,
            finalAmount = 359.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer",
            staffId = "staff_1",
            staffName = "Raju",
            createdByDeviceId = "dev_phone_a",
            createdByDeviceName = "Phone A"
        )
        val saleTooLate = Sale(
            id = "sale_late",
            datetime = baseTime + 12_000L, // > 5s apart -> never flagged
            totalAmount = 359.0,
            finalAmount = 359.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer",
            staffId = "staff_1",
            staffName = "Raju",
            createdByDeviceId = "dev_phone_a",
            createdByDeviceName = "Phone A"
        )
        val saleOtherDevice = Sale(
            id = "sale_other_device",
            datetime = baseTime + 1_000L,
            totalAmount = 359.0,
            finalAmount = 359.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer",
            staffId = "staff_1",
            staffName = "Raju",
            createdByDeviceId = "dev_tablet_b",
            createdByDeviceName = "Tablet B"
        )
        val saleOtherStaff = Sale(
            id = "sale_other_staff",
            datetime = baseTime + 1_000L,
            totalAmount = 359.0,
            finalAmount = 359.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer",
            staffId = "staff_2",
            staffName = "Amit",
            createdByDeviceId = "dev_phone_a",
            createdByDeviceName = "Phone A"
        )

        val sharedItems = listOf(
            SaleItem(id = "i", saleId = "x", productId = "p1", unitType = "piece", quantity = 9.0, unitPrice = 39.89)
        )
        val itemsMap = mapOf(
            "sale_1" to sharedItems.map { it.copy(id = "i1", saleId = "sale_1") },
            "sale_2" to sharedItems.map { it.copy(id = "i2", saleId = "sale_2") },
            "sale_late" to sharedItems.map { it.copy(id = "i3", saleId = "sale_late") },
            "sale_other_device" to sharedItems.map { it.copy(id = "i4", saleId = "sale_other_device") },
            "sale_other_staff" to sharedItems.map { it.copy(id = "i5", saleId = "sale_other_staff") }
        )

        val dupes = SalesHistoryHelper.findSuspectedDuplicateSaleIds(
            listOf(sale1, sale2, saleTooLate, saleOtherDevice, saleOtherStaff),
            itemsMap
        )
        assertEquals(setOf("sale_1", "sale_2"), dupes)

        val counterpart = SalesHistoryHelper.findCounterpartDuplicateSale(
            targetSale = sale1,
            sales = listOf(sale1, sale2, saleTooLate, saleOtherDevice, saleOtherStaff),
            itemsBySaleId = itemsMap
        )
        assertEquals("sale_2", counterpart?.id)
    }

    @Test
    fun `excludes dismissed bills from suspected duplicates and count`() {
        val baseTime = 1_763_442_360_000L
        val sale1 = Sale(
            id = "s1",
            datetime = baseTime,
            finalAmount = 10.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer",
            staffId = "st1",
            createdByDeviceId = "dev1",
            duplicateDismissed = true
        )
        val sale2 = Sale(
            id = "s2",
            datetime = baseTime + 2_000L,
            finalAmount = 10.0,
            paymentMode = "CASH",
            customerName = "Walk-in Customer",
            staffId = "st1",
            createdByDeviceId = "dev1",
            duplicateDismissed = false
        )
        val itemsMap = mapOf(
            "s1" to listOf(SaleItem(id = "a", saleId = "s1", productId = "bidi", unitType = "piece", quantity = 1.0, unitPrice = 10.0)),
            "s2" to listOf(SaleItem(id = "b", saleId = "s2", productId = "bidi", unitType = "piece", quantity = 1.0, unitPrice = 10.0))
        )

        val dupes = SalesHistoryHelper.findSuspectedDuplicateSaleIds(listOf(sale1, sale2), itemsMap)
        assertTrue(dupes.isEmpty())
        assertEquals(null, SalesHistoryHelper.findCounterpartDuplicateSale(sale2, listOf(sale1, sale2), itemsMap))
    }

    @Test
    fun `filters sales by week, payment mode, and product name search`() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.NOVEMBER)
            set(Calendar.DAY_OF_MONTH, 18) // Wednesday
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val twoDaysAgo = now - 2L * 86_400_000L // Monday (same week)
        val tenDaysAgo = now - 10L * 86_400_000L // Last week

        val thisWeekCash = Sale(id = "w1", datetime = twoDaysAgo, finalAmount = 120.0, paymentMode = "CASH", customerName = "Ramesh")
        val thisWeekUpi = Sale(id = "w2", datetime = twoDaysAgo, finalAmount = 80.0, paymentMode = "UPI", customerName = "Sita")
        val oldCash = Sale(id = "old1", datetime = tenDaysAgo, finalAmount = 200.0, paymentMode = "CASH", customerName = "Ramesh")

        val itemsMap = mapOf(
            "w1" to listOf(SaleItem(id = "1", saleId = "w1", productId = "p1", productNameEn = "Amul Milk", unitType = "packet", quantity = 2.0, unitPrice = 60.0)),
            "w2" to listOf(SaleItem(id = "2", saleId = "w2", productId = "p2", productNameEn = "Biscuit", unitType = "pack", quantity = 4.0, unitPrice = 20.0)),
            "old1" to listOf(SaleItem(id = "3", saleId = "old1", productId = "p1", productNameEn = "Amul Milk", unitType = "packet", quantity = 4.0, unitPrice = 50.0))
        )

        val weekMilk = SalesHistoryHelper.filterSales(
            sales = listOf(thisWeekCash, thisWeekUpi, oldCash),
            itemsBySaleId = itemsMap,
            period = SalesHistoryPeriod.THIS_WEEK,
            paymentFilter = SalesHistoryPaymentFilter.ALL,
            searchQuery = "milk",
            nowMillis = now
        )
        assertEquals(listOf("w1"), weekMilk.map { it.id })

        val allTimeUpi = SalesHistoryHelper.filterSales(
            sales = listOf(thisWeekCash, thisWeekUpi, oldCash),
            itemsBySaleId = itemsMap,
            period = SalesHistoryPeriod.ALL_TIME,
            paymentFilter = SalesHistoryPaymentFilter.UPI,
            searchQuery = "",
            nowMillis = now
        )
        assertEquals(listOf("w2"), allTimeUpi.map { it.id })
    }
}
