package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.isTabletWidth
import com.example.util.StaffPayrollCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StaffAttendanceDialog(
    isBn: Boolean,
    employees: List<Employee>,
    attendanceList: List<EmployeeAttendance>,
    onMarkAttendance: (EmployeeAttendance) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val todayStr = remember { StaffPayrollCalculator.formatDate(System.currentTimeMillis()) }
    var selectedDate by remember { mutableStateOf(todayStr) }
    val selectedMonth = remember(selectedDate) { selectedDate.take(7) }
    val activeEmployees = remember(employees) { employees.filter { it.isActive } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .padding(vertical = 20.dp),
                shape = RoundedCornerShape(22.dp),
                color = SettingsPalette.CardSurface
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.EventAvailable, contentDescription = null, tint = SettingsPalette.Green)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isBn) "কর্মচারী হাজিরা" else "Staff Attendance",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = StaffPayrollCalculator.formatMonthLabel(selectedMonth),
                                    fontSize = 11.5.sp,
                                    color = SettingsPalette.TextSecondary
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Date Selector Strip (< Date > + Today pill)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SettingsPalette.SubtleSurface,
                        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(onClick = { selectedDate = StaffPayrollCalculator.shiftDate(selectedDate, -1) }) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (selectedDate == todayStr) {
                                        if (isBn) "আজ ($selectedDate)" else "Today ($selectedDate)"
                                    } else {
                                        selectedDate
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SettingsPalette.TextPrimary
                                )
                                if (selectedDate != todayStr) {
                                    Text(
                                        text = if (isBn) "আজকে ফিরে যান" else "Jump to Today",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.Blue,
                                        modifier = Modifier.clickable { selectedDate = todayStr }
                                    )
                                }
                            }
                            IconButton(
                                enabled = selectedDate < todayStr,
                                onClick = { selectedDate = StaffPayrollCalculator.shiftDate(selectedDate, 1) }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (activeEmployees.isEmpty()) {
                        Text(
                            text = if (isBn) "হাজিরা দিতে আগে 'কর্মী তালিকা' থেকে কর্মী যোগ করুন।" else "Add active staff in 'Staff List' first to mark daily attendance.",
                            fontSize = 13.sp,
                            color = SettingsPalette.TextSecondary,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(activeEmployees, key = { it.id }) { emp ->
                                val dayEntry = attendanceList.firstOrNull {
                                    it.employeeId == emp.id && it.date == selectedDate
                                }
                                val monthSummary = remember(attendanceList, emp.id, selectedMonth) {
                                    StaffPayrollCalculator.summarizeAttendance(emp.id, selectedMonth, attendanceList)
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SettingsPalette.SubtleSurface,
                                    border = BorderStroke(1.dp, SettingsPalette.CardBorder)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(emp.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                Text(
                                                    text = if (isBn) {
                                                        "মাসিক: উপস্থিত ${monthSummary.presentDays} • হাফ ${monthSummary.halfDays} • অনুপস্থিত ${monthSummary.absentDays}"
                                                    } else {
                                                        "Month: ${monthSummary.presentDays}P • ${monthSummary.halfDays}HD • ${monthSummary.absentDays}A (${monthSummary.payableDays}d)"
                                                    },
                                                    fontSize = 10.5.sp,
                                                    color = SettingsPalette.TextSecondary
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = dayEntry?.status ?: (if (isBn) "চিহ্নিত নয়" else "Unmarked"),
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = when (dayEntry?.status) {
                                                        "Present" -> SettingsPalette.Green
                                                        "Absent" -> SettingsPalette.RedText
                                                        "Half-Day" -> SettingsPalette.AmberText
                                                        else -> SettingsPalette.TextSecondary
                                                    }
                                                )
                                                if (!dayEntry?.checkInTime.isNullOrBlank()) {
                                                    val outTxt = if (dayEntry!!.checkOutTime.isNotBlank()) " - ${dayEntry.checkOutTime}" else ""
                                                    Text(
                                                        text = "${dayEntry.checkInTime}$outTxt",
                                                        fontSize = 10.sp,
                                                        color = SettingsPalette.TextSecondary
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(8.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf("Present", "Half-Day", "Absent").forEach { status ->
                                                FilterChip(
                                                    selected = dayEntry?.status == status,
                                                    onClick = {
                                                        val liveTime = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
                                                        onMarkAttendance(
                                                            EmployeeAttendance(
                                                                id = dayEntry?.id ?: "${emp.id}_$selectedDate",
                                                                employeeId = emp.id,
                                                                employeeName = emp.name,
                                                                date = selectedDate,
                                                                status = status,
                                                                checkInTime = if (status != "Absent") {
                                                                    dayEntry?.checkInTime?.takeIf { it.isNotBlank() } ?: liveTime
                                                                } else "",
                                                                checkOutTime = if (status == "Absent") "" else (dayEntry?.checkOutTime ?: ""),
                                                                needsSync = true
                                                            )
                                                        )
                                                        Toast.makeText(
                                                            context,
                                                            "${emp.name} ($selectedDate): $status",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    },
                                                    label = { Text(status, fontSize = adaptiveBodySize(11.sp)) },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                                )
                                            }
                                        }

                                        if (dayEntry != null && dayEntry.status != "Absent" && dayEntry.checkOutTime.isBlank()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        val outNow = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
                                                        onMarkAttendance(dayEntry.copy(checkOutTime = outNow, needsSync = true))
                                                        Toast.makeText(context, "${emp.name} checked out at $outNow", Toast.LENGTH_SHORT).show()
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                                ) {
                                                    Text(
                                                        text = if (isBn) "চেক-আউট চিহ্নিত করুন" else "Mark Check-Out",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = SettingsPalette.Blue
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StaffPayrollDialog(
    isBn: Boolean,
    employees: List<Employee>,
    attendanceList: List<EmployeeAttendance>,
    salaryDues: List<EmployeeSalaryDue>,
    salaryPayments: List<EmployeeSalaryPayment>,
    advances: List<EmployeeAdvance>,
    onDisburseSalary: (
        employee: Employee,
        monthYear: String,
        grossEarned: Double,
        alreadyPaid: Double,
        payoutAmount: Double,
        deductAdvances: Boolean,
        pendingAdvances: Double,
        paymentMode: String,
        note: String
    ) -> Unit,
    onIssueAdvance: (employee: Employee, amount: Double, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeEmployees = remember(employees) { employees.filter { it.isActive } }
    var selectedMonth by remember { mutableStateOf(StaffPayrollCalculator.currentMonthYear()) }
    var selectedEmployeeId by remember { mutableStateOf(activeEmployees.firstOrNull()?.id ?: "") }
    val selectedEmployee = remember(activeEmployees, selectedEmployeeId) {
        activeEmployees.firstOrNull { it.id == selectedEmployeeId } ?: activeEmployees.firstOrNull()
    }

    val payroll = remember(selectedEmployee, selectedMonth, attendanceList, salaryPayments, advances) {
        selectedEmployee?.let { emp ->
            StaffPayrollCalculator.calculateMonthlyPayroll(
                employee = emp,
                monthYear = selectedMonth,
                attendanceList = attendanceList,
                salaryPayments = salaryPayments,
                advances = advances
            )
        }
    }

    var deductAdvances by remember(selectedEmployee?.id, selectedMonth) { mutableStateOf(true) }
    var paymentMode by remember { mutableStateOf("CASH") }
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }

    LaunchedEffect(payroll?.employeeId, payroll?.monthYear, payroll?.netPayableAfterAdvances, payroll?.remainingOwedBeforeAdvances, deductAdvances) {
        if (payroll != null) {
            val suggested = if (deductAdvances) payroll.netPayableAfterAdvances else payroll.remainingOwedBeforeAdvances
            amountText = if (suggested > 0.0) suggested.toInt().toString() else ""
        }
    }

    val employeeHistoryPayments = remember(salaryPayments, selectedEmployee?.id) {
        salaryPayments.filter { it.employeeId == selectedEmployee?.id }.take(5)
    }
    val employeeHistoryAdvances = remember(advances, selectedEmployee?.id) {
        advances.filter { it.employeeId == selectedEmployee?.id }.take(5)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .padding(vertical = 18.dp),
                shape = RoundedCornerShape(22.dp),
                color = SettingsPalette.CardSurface
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Payments, contentDescription = null, tint = Color(0xFFCA8A04))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "কর্মচারী বেতন ও অগ্রিম" else "Staff Payroll & Advances",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    // Month Selector
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SettingsPalette.SubtleSurface,
                        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { selectedMonth = StaffPayrollCalculator.shiftMonthYear(selectedMonth, -1) }) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                            }
                            Text(
                                text = StaffPayrollCalculator.formatMonthLabel(selectedMonth),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            IconButton(onClick = { selectedMonth = StaffPayrollCalculator.shiftMonthYear(selectedMonth, 1) }) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                            }
                        }
                    }

                    if (activeEmployees.isEmpty() || selectedEmployee == null || payroll == null) {
                        Text(
                            text = if (isBn) "বেতন রেকর্ড করতে আগে কর্মী যোগ করুন।" else "Add active staff members in 'Staff List' first to calculate and pay salary.",
                            fontSize = 12.5.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    } else {
                        // Scrollable ALL-staff selector
                        Text(
                            text = if (isBn) "কর্মী নির্বাচন করুন (${activeEmployees.size} জন):" else "Select Staff (${activeEmployees.size}):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(activeEmployees, key = { it.id }) { emp ->
                                FilterChip(
                                    selected = selectedEmployee.id == emp.id,
                                    onClick = { selectedEmployeeId = emp.id },
                                    label = { Text(emp.name, fontSize = 12.sp) }
                                )
                            }
                        }

                        // Attendance-linked Calculation Breakdown Card
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SettingsPalette.SubtleSurface,
                            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isBn) "মূল মাসিক বেতন" else "Base Monthly Salary",
                                        fontSize = 11.5.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                    Text(
                                        text = "₹${"%.0f".format(payroll.baseSalary)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val attLabel = if (payroll.isProratedFromAttendance) {
                                        "${payroll.attendanceSummary.payableDays}/${payroll.attendanceSummary.daysInMonth} days (${payroll.attendanceSummary.presentDays}P, ${payroll.attendanceSummary.halfDays}HD, ${payroll.attendanceSummary.absentDays}A)"
                                    } else {
                                        if (isBn) "কোনো হাজিরা নেই (সম্পূর্ণ বেতন)" else "No attendance logged (full base)"
                                    }
                                    Text(
                                        text = if (isBn) "অর্জিত বেতন" else "Earned ($attLabel)",
                                        fontSize = 11.sp,
                                        color = SettingsPalette.TextSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "₹${"%.0f".format(payroll.grossEarned)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.Navy
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(if (isBn) "ইতিমধ্যে প্রদত্ত" else "Already Paid This Month", fontSize = 11.5.sp, color = SettingsPalette.TextSecondary)
                                    Text("₹${"%.0f".format(payroll.alreadyPaid)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SettingsPalette.Green)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(if (isBn) "বকেয়া অগ্রিম" else "Pending Advances", fontSize = 11.5.sp, color = SettingsPalette.TextSecondary)
                                    Text("₹${"%.0f".format(payroll.pendingAdvances)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SettingsPalette.AmberText)
                                }
                                HorizontalDivider()
                                val finalNet = if (deductAdvances) payroll.netPayableAfterAdvances else payroll.remainingOwedBeforeAdvances
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isBn) "নিট প্রদেয় বেতন" else "Net Payable",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                    Text(
                                        text = "₹${"%.0f".format(finalNet)}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = SettingsPalette.Maroon
                                    )
                                }
                            }
                        }

                        if (payroll.pendingAdvances > 0.0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { deductAdvances = !deductAdvances },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = deductAdvances, onCheckedChange = { deductAdvances = it })
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) {
                                        "বকেয়া অগ্রিম (₹${payroll.pendingAdvances.toInt()}) বেতন থেকে কেটে সমন্বয় করুন"
                                    } else {
                                        "Deduct pending advances (₹${payroll.pendingAdvances.toInt()}) & mark settled"
                                    },
                                    fontSize = 12.sp,
                                    color = SettingsPalette.TextPrimary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("CASH", "UPI").forEach { mode ->
                                FilterChip(
                                    selected = paymentMode == mode,
                                    onClick = { paymentMode = mode },
                                    label = { Text(mode, fontSize = 11.5.sp) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { if (it.all { c -> c.isDigit() || c == '.' }) amountText = it },
                            label = { Text(if (isBn) "টাকার পরিমাণ (₹)" else "Payout / Advance Amount (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text(if (isBn) "নোট (ঐচ্ছিক)" else "Note (Optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Auto-expense integration badge
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SettingsPalette.GreenSoftBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ReceiptLong,
                                    contentDescription = null,
                                    tint = SettingsPalette.Green,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) {
                                        "প্রতিটি বেতন বা অগ্রিম স্বয়ংক্রিয়ভাবে দোকানের খরচে (Expense) যুক্ত হবে।"
                                    } else {
                                        "Every salary & advance payout is automatically logged in Store Expenses & P&L."
                                    },
                                    fontSize = 11.sp,
                                    color = SettingsPalette.Green,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val amt = amountText.toDoubleOrNull() ?: 0.0
                                    if (amt <= 0.0) {
                                        Toast.makeText(context, if (isBn) "সঠিক পরিমাণ দিন" else "Enter an amount above ₹0", Toast.LENGTH_SHORT).show()
                                        return@OutlinedButton
                                    }
                                    onIssueAdvance(selectedEmployee, amt, noteText.trim())
                                    Toast.makeText(context, "Advance ₹${amt.toInt()} issued & logged in Expenses", Toast.LENGTH_SHORT).show()
                                    amountText = ""
                                    noteText = ""
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(if (isBn) "অগ্রিম দিন" else "Give Advance", fontSize = adaptiveBodySize(12.sp))
                            }

                            Button(
                                onClick = {
                                    val amt = amountText.toDoubleOrNull() ?: 0.0
                                    val willSettleAdvances = deductAdvances && payroll.pendingAdvances > 0.0
                                    if (amt <= 0.0 && !willSettleAdvances) {
                                        Toast.makeText(context, if (isBn) "সঠিক পরিমাণ দিন" else "Enter a salary amount above ₹0", Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    onDisburseSalary(
                                        selectedEmployee,
                                        selectedMonth,
                                        payroll.grossEarned,
                                        payroll.alreadyPaid,
                                        amt,
                                        willSettleAdvances,
                                        payroll.pendingAdvances,
                                        paymentMode,
                                        noteText.trim()
                                    )
                                    Toast.makeText(
                                        context,
                                        "Salary ₹${amt.toInt()} paid to ${selectedEmployee.name} & logged in Expenses",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    noteText = ""
                                },
                                modifier = Modifier
                                    .weight(1.25f)
                                    .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Green)
                            ) {
                                Text(if (isBn) "বেতন পরিশোধ" else "Pay Salary", fontSize = adaptiveBodySize(12.sp), fontWeight = FontWeight.Bold)
                            }
                        }

                        // Recent History for Selected Employee
                        if (employeeHistoryPayments.isNotEmpty() || employeeHistoryAdvances.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                text = if (isBn) "${selectedEmployee.name}-এর সাম্প্রতিক লেনদেন" else "Recent Payouts for ${selectedEmployee.name}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            employeeHistoryPayments.forEach { p ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Salary (${p.paymentMode}) • ${p.note}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = StorePreferences.formatTimestamp(p.paymentDate),
                                            fontSize = 10.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                    }
                                    Text(
                                        text = "₹${"%.0f".format(p.amount)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.Green
                                    )
                                }
                            }
                            employeeHistoryAdvances.forEach { adv ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Advance [${adv.status}] • ${adv.note.ifBlank { "Advance" }}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = StorePreferences.formatTimestamp(adv.date),
                                            fontSize = 10.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                    }
                                    Text(
                                        text = "₹${"%.0f".format(adv.amount)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (adv.status == "PENDING") SettingsPalette.AmberText else SettingsPalette.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
