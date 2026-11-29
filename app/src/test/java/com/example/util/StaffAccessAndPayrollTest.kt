package com.example.util

import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryPayment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class StaffAccessAndPayrollTest {

    private val ownerUser = AuthUser(
        uid = "owner_1",
        email = "owner@kmvs.store",
        displayName = "Store Owner",
        role = UserRole.ADMIN,
        canMakeSales = true,
        canViewCostPrice = true,
        canManageInventory = true,
        canViewKhata = true,
        canManageExpenses = true,
        canViewReports = true,
        canAccessSettings = true,
        canGiveDiscount = true,
        canDeleteSales = true
    )

    private val cashierEmployee = Employee(
        id = "emp_cashier_1",
        name = "Raju Das",
        phone = "9876543210",
        email = "raju@kmvs.store",
        role = "EMPLOYEE",
        pin = "4321",
        baseSalary = 15000.0,
        isActive = true,
        canMakeSales = true,
        canViewCostPrice = false,
        canManageInventory = false,
        canViewKhata = true,
        canManageExpenses = false,
        canViewReports = false,
        canAccessSettings = false,
        canGiveDiscount = false,
        canDeleteSales = false
    )

    private val managerEmployee = Employee(
        id = "emp_manager_1",
        name = "Ananya Sen",
        phone = "9876543211",
        email = "ananya@kmvs.store",
        role = "STORE_MANAGER",
        pin = "8899",
        baseSalary = 22000.0,
        isActive = true,
        canMakeSales = true,
        canViewCostPrice = true,
        canManageInventory = true,
        canViewKhata = true,
        canManageExpenses = true,
        canViewReports = true,
        canAccessSettings = false,
        canGiveDiscount = true,
        canDeleteSales = false
    )

    @Test
    fun daysInMonthHandlesLeapAndStandardMonths() {
        assertEquals(29, StaffPayrollCalculator.daysInMonth("2024-02"))
        assertEquals(28, StaffPayrollCalculator.daysInMonth("2025-02"))
        assertEquals(30, StaffPayrollCalculator.daysInMonth("2025-04"))
        assertEquals(31, StaffPayrollCalculator.daysInMonth("2025-01"))
    }

    @Test
    fun payrollProratesAttendanceDeductsPendingAdvancesAndPriorPayments() {
        val month = "2025-04" // 30 days
        val attendance = mutableListOf<EmployeeAttendance>()
        // 15 Present + 2 Half-Day + 3 Absent => 16.0 payable days out of 30 => 15000 * 16 / 30 = 8000.0
        for (day in 1..15) {
            attendance += EmployeeAttendance(
                id = "a_$day",
                employeeId = cashierEmployee.id,
                employeeName = cashierEmployee.name,
                date = "2025-04-%02d".format(day),
                status = "Present"
            )
        }
        attendance += EmployeeAttendance(
            id = "a_16",
            employeeId = cashierEmployee.id,
            employeeName = cashierEmployee.name,
            date = "2025-04-16",
            status = "Half-Day"
        )
        attendance += EmployeeAttendance(
            id = "a_17",
            employeeId = cashierEmployee.id,
            employeeName = cashierEmployee.name,
            date = "2025-04-17",
            status = "Half-Day"
        )
        for (day in 18..20) {
            attendance += EmployeeAttendance(
                id = "a_$day",
                employeeId = cashierEmployee.id,
                employeeName = cashierEmployee.name,
                date = "2025-04-%02d".format(day),
                status = "Absent"
            )
        }
        // Unrelated month and employee should be ignored
        attendance += EmployeeAttendance(
            id = "other_month",
            employeeId = cashierEmployee.id,
            employeeName = cashierEmployee.name,
            date = "2025-03-10",
            status = "Present"
        )
        attendance += EmployeeAttendance(
            id = "other_emp",
            employeeId = managerEmployee.id,
            employeeName = managerEmployee.name,
            date = "2025-04-01",
            status = "Present"
        )

        val aprilPaymentDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2025-04-20")!!.time
        val payments = listOf(
            EmployeeSalaryPayment(
                id = "pay_1",
                employeeId = cashierEmployee.id,
                employeeName = cashierEmployee.name,
                amount = 2000.0,
                paymentDate = aprilPaymentDate,
                paymentMode = "CASH"
            )
        )
        val advances = listOf(
            EmployeeAdvance(
                id = "adv_1",
                employeeId = cashierEmployee.id,
                employeeName = cashierEmployee.name,
                amount = 1500.0,
                status = "PENDING"
            ),
            EmployeeAdvance(
                id = "adv_2",
                employeeId = cashierEmployee.id,
                employeeName = cashierEmployee.name,
                amount = 500.0,
                status = "DEDUCTED"
            )
        )

        val result = StaffPayrollCalculator.calculateMonthlyPayroll(
            employee = cashierEmployee,
            monthYear = month,
            attendanceList = attendance,
            salaryPayments = payments,
            advances = advances
        )

        assertTrue(result.isProratedFromAttendance)
        assertEquals(15, result.attendanceSummary.presentDays)
        assertEquals(2, result.attendanceSummary.halfDays)
        assertEquals(3, result.attendanceSummary.absentDays)
        assertEquals(16.0, result.attendanceSummary.payableDays, 0.001)
        assertEquals(8000.0, result.grossEarned, 0.01)
        assertEquals(2000.0, result.alreadyPaid, 0.01)
        assertEquals(1500.0, result.pendingAdvances, 0.01)
        assertEquals(6000.0, result.remainingOwedBeforeAdvances, 0.01)
        assertEquals(4500.0, result.netPayableAfterAdvances, 0.01)
    }

    @Test
    fun payrollFallsBackToFullBaseSalaryWhenNoAttendanceMarked() {
        val result = StaffPayrollCalculator.calculateMonthlyPayroll(
            employee = cashierEmployee,
            monthYear = "2025-05",
            attendanceList = emptyList(),
            salaryPayments = emptyList(),
            advances = emptyList()
        )
        assertFalse(result.isProratedFromAttendance)
        assertEquals(15000.0, result.grossEarned, 0.01)
        assertEquals(15000.0, result.netPayableAfterAdvances, 0.01)
    }

    @Test
    fun pinLockoutPolicyLocksAfterFiveFailuresAndUnlocksAfterCooldown() {
        val t0 = 1_000_000L
        var attempts = 0
        var lockoutUntil = 0L

        for (i in 1..4) {
            val (res, next) = PinLockoutPolicy.evaluateAttempt("9999", "1234", attempts, lockoutUntil, t0)
            assertTrue(res is PinVerificationResult.InvalidPin)
            val invalid = res as PinVerificationResult.InvalidPin
            assertEquals(i, invalid.attemptsUsed)
            assertEquals(5 - i, invalid.attemptsRemaining)
            attempts = next.first
            lockoutUntil = next.second
        }

        // 5th failure triggers 60-second lockout
        val (lockRes, lockedState) = PinLockoutPolicy.evaluateAttempt("9999", "1234", attempts, lockoutUntil, t0)
        assertTrue(lockRes is PinVerificationResult.LockedOut)
        assertEquals(60L, (lockRes as PinVerificationResult.LockedOut).remainingSeconds)
        attempts = lockedState.first
        lockoutUntil = lockedState.second

        // Even the right PIN is blocked during cooldown
        val (stillLocked, _) = PinLockoutPolicy.evaluateAttempt("1234", "1234", attempts, lockoutUntil, t0 + 15_000L)
        assertTrue(stillLocked is PinVerificationResult.LockedOut)
        assertEquals(45L, (stillLocked as PinVerificationResult.LockedOut).remainingSeconds)

        // After 60 seconds, correct PIN succeeds and resets lockout
        val (unlocked, resetState) = PinLockoutPolicy.evaluateAttempt("1234", "1234", attempts, lockoutUntil, t0 + 61_000L)
        assertTrue(unlocked is PinVerificationResult.Success)
        assertEquals(0, resetState.first)
        assertEquals(0L, resetState.second)
    }

    @Test
    fun staffAccessEngineEnforcesRolePermissionsAndTempOwnerUnlock() {
        val employees = listOf(cashierEmployee, managerEmployee)

        // Owner profile keeps full permissions
        val ownerEff = StaffAccessEngine.resolveEffectiveUser(ownerUser, StaffAccessEngine.OWNER_PROFILE_ID, employees, false)
        assertTrue(StaffAccessEngine.hasPermission(ownerEff, StaffPermission.VIEW_REPORTS, true, false))
        assertTrue(StaffAccessEngine.hasPermission(ownerEff, StaffPermission.ACCESS_SETTINGS, true, false))

        // Active cashier profile restricts P&L, Settings, Cost Price, Discounts, Delete Sales
        val cashierEff = StaffAccessEngine.resolveEffectiveUser(ownerUser, cashierEmployee.id, employees, false)
        assertTrue(StaffAccessEngine.hasPermission(cashierEff, StaffPermission.POS_SALES, false, false))
        assertTrue(StaffAccessEngine.hasPermission(cashierEff, StaffPermission.VIEW_KHATA, false, false))
        assertFalse(StaffAccessEngine.hasPermission(cashierEff, StaffPermission.VIEW_REPORTS, false, false))
        assertFalse(StaffAccessEngine.hasPermission(cashierEff, StaffPermission.ACCESS_SETTINGS, false, false))
        assertFalse(StaffAccessEngine.hasPermission(cashierEff, StaffPermission.GIVE_DISCOUNT, false, false))
        assertFalse(StaffAccessEngine.hasPermission(cashierEff, StaffPermission.DELETE_SALES, false, false))
        assertFalse(StaffAccessEngine.hasPermission(cashierEff, StaffPermission.VIEW_COST_PRICE, false, false))

        // Temporary Owner PIN unlock overrides restrictions
        val unlockedEff = StaffAccessEngine.resolveEffectiveUser(ownerUser, cashierEmployee.id, employees, true)
        assertTrue(StaffAccessEngine.hasPermission(unlockedEff, StaffPermission.VIEW_REPORTS, false, true))
        assertTrue(StaffAccessEngine.hasPermission(unlockedEff, StaffPermission.GIVE_DISCOUNT, false, true))
        assertTrue(StaffAccessEngine.hasPermission(unlockedEff, StaffPermission.DELETE_SALES, false, true))
    }

    @Test
    fun staffPinValidationRejectsDuplicatesAndInvalidLengths() {
        val employees = listOf(cashierEmployee, managerEmployee)
        assertNotNull(StaffAccessEngine.isPinValidForStaff("12", null, employees))
        assertNotNull(StaffAccessEngine.isPinValidForStaff("4321", null, employees))
        assertNull(StaffAccessEngine.isPinValidForStaff("4321", cashierEmployee.id, employees))
        assertNull(StaffAccessEngine.isPinValidForStaff("5566", null, employees))
    }
}
