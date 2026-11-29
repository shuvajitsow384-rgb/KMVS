package com.example.util

import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryPayment
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

data class AttendanceMonthSummary(
    val presentDays: Int,
    val halfDays: Int,
    val absentDays: Int,
    val totalMarkedDays: Int,
    val payableDays: Double,
    val daysInMonth: Int
)

data class EmployeeMonthlyPayroll(
    val employeeId: String,
    val employeeName: String,
    val monthYear: String,
    val baseSalary: Double,
    val attendanceSummary: AttendanceMonthSummary,
    val grossEarned: Double,
    val pendingAdvances: Double,
    val alreadyPaid: Double,
    val remainingOwedBeforeAdvances: Double,
    val netPayableAfterAdvances: Double,
    val isProratedFromAttendance: Boolean
)

object StaffPayrollCalculator {

    fun currentMonthYear(nowMs: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM", Locale.US).format(Date(nowMs))
    }

    fun formatDate(millis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))
    }

    fun shiftDate(dateStr: String, deltaDays: Int): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        val parsed = runCatching { sdf.parse(dateStr) }.getOrNull()
        if (parsed != null) {
            cal.time = parsed
        }
        cal.add(Calendar.DAY_OF_MONTH, deltaDays)
        return sdf.format(cal.time)
    }

    fun shiftMonthYear(monthYear: String, deltaMonths: Int): String {
        val parts = monthYear.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull()
        val month = parts.getOrNull(1)?.toIntOrNull()
        val cal = Calendar.getInstance()
        if (year != null && month != null && month in 1..12) {
            cal.set(Calendar.YEAR, year)
            cal.set(Calendar.MONTH, month - 1)
            cal.set(Calendar.DAY_OF_MONTH, 1)
        }
        cal.add(Calendar.MONTH, deltaMonths)
        return String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
    }

    fun formatMonthLabel(monthYear: String): String {
        val sdfIn = SimpleDateFormat("yyyy-MM", Locale.US)
        val sdfOut = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
        return runCatching {
            val d = sdfIn.parse(monthYear)
            if (d != null) sdfOut.format(d) else monthYear
        }.getOrDefault(monthYear)
    }

    fun daysInMonth(monthYear: String): Int {
        val parts = monthYear.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
        val month = parts.getOrNull(1)?.toIntOrNull() ?: (Calendar.getInstance().get(Calendar.MONTH) + 1)
        val cal = Calendar.getInstance()
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, (month - 1).coerceIn(0, 11))
        cal.set(Calendar.DAY_OF_MONTH, 1)
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH).coerceIn(28, 31)
    }

    fun summarizeAttendance(
        employeeId: String,
        monthYear: String,
        attendanceList: List<EmployeeAttendance>
    ): AttendanceMonthSummary {
        val prefix = "${monthYear.trim()}-"
        // Deduplicate by date (latest entry wins if duplicate IDs exist)
        val byDate = linkedMapOf<String, EmployeeAttendance>()
        attendanceList
            .filter { it.employeeId == employeeId && it.date.startsWith(prefix) }
            .forEach { byDate[it.date] = it }

        var present = 0
        var half = 0
        var absent = 0
        byDate.values.forEach { entry ->
            when (entry.status.trim().lowercase(Locale.US)) {
                "present" -> present++
                "half-day", "half day", "halfday" -> half++
                "absent" -> absent++
            }
        }
        val payableDays = present + (half * 0.5)
        return AttendanceMonthSummary(
            presentDays = present,
            halfDays = half,
            absentDays = absent,
            totalMarkedDays = byDate.size,
            payableDays = payableDays,
            daysInMonth = daysInMonth(monthYear)
        )
    }

    fun calculateMonthlyPayroll(
        employee: Employee,
        monthYear: String,
        attendanceList: List<EmployeeAttendance>,
        salaryPayments: List<EmployeeSalaryPayment>,
        advances: List<EmployeeAdvance>
    ): EmployeeMonthlyPayroll {
        val summary = summarizeAttendance(employee.id, monthYear, attendanceList)
        val base = employee.baseSalary.coerceAtLeast(0.0)
        val isProrated = summary.totalMarkedDays > 0 && base > 0.0
        val grossEarned = if (isProrated) {
            round2((base * summary.payableDays) / summary.daysInMonth.toDouble())
        } else {
            round2(base)
        }

        val monthFormatter = SimpleDateFormat("yyyy-MM", Locale.US)
        val alreadyPaid = round2(
            salaryPayments
                .filter {
                    it.employeeId == employee.id &&
                        monthFormatter.format(Date(it.paymentDate)) == monthYear
                }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )

        val pendingAdvances = round2(
            advances
                .filter {
                    it.employeeId == employee.id &&
                        it.status.equals("PENDING", ignoreCase = true)
                }
                .sumOf { it.amount.coerceAtLeast(0.0) }
        )

        val remainingBeforeAdv = round2((grossEarned - alreadyPaid).coerceAtLeast(0.0))
        val netAfterAdv = round2((remainingBeforeAdv - pendingAdvances).coerceAtLeast(0.0))

        return EmployeeMonthlyPayroll(
            employeeId = employee.id,
            employeeName = employee.name,
            monthYear = monthYear,
            baseSalary = round2(base),
            attendanceSummary = summary,
            grossEarned = grossEarned,
            pendingAdvances = pendingAdvances,
            alreadyPaid = alreadyPaid,
            remainingOwedBeforeAdvances = remainingBeforeAdv,
            netPayableAfterAdvances = netAfterAdv,
            isProratedFromAttendance = isProrated
        )
    }

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
}
