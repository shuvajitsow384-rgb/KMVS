package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "products")
data class Product(
    @PrimaryKey val id: String = "",
    val nameEn: String = "",
    val nameBn: String = "",
    val category: String = "",
    val unitType: String = "piece",
    val costPrice: Double = 0.0,
    val sellingPrice: Double = 0.0,
    val currentStock: Double = 0.0,
    val lowStockThreshold: Double = 5.0,
    val barcode: String = "",
    val secondaryUnitType: String = "",
    val secondaryUnitRatio: Double = 0.0,
    val imageUri: String = "",
    val expiryDate: String = "",
    val wholesalePrice: Double = 0.0,
    val wholesaleMinQty: Double = 0.0,
    val piecesPerBox: Int = 0,
    val boxPrice: Double = 0.0,
    val boxMrp: Double = 0.0,
    val mrp: Double = 0.0,
    val barcodeVariantsJson: String = "[]",
    val isOnlineVisible: Boolean = true,
    val onlineMinOrderQty: Double = 1.0,
    val onlineMaxOrderQty: Double = 50.0,
    val bulkUnitType: String = "",
    val bulkQuantity: Double = 0.0,
    val bulkPrice: Double = 0.0,
    val lowStockDismissed: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "product_batches")
data class ProductBatch(
    @PrimaryKey val id: String = "",
    val productId: String = "",
    val batchNumber: String = "",
    val expiryDate: String = "",
    val costPrice: Double = 0.0,
    val sellingPrice: Double = 0.0,
    val quantity: Double = 0.0,
    val mfgDate: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey val id: String = "",
    val name: String = "",
    val phone: String = "",
    val balance: Double = 0.0,
    val photoUri: String = "",
    val creditLimit: Double = 5000.0,
    val shareToken: String = "",
    val interestExempt: Boolean = false,
    val customInterestRate: Double = 0.0,
    val customGracePeriodDays: Int = 0,
    val dontSendSms: Boolean = false,
    val loyaltyPoints: Double = 0.0,
    val lifetimeLoyaltyPoints: Double = 0.0,
    val lastPurchaseAt: Long = 0L,
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "suppliers")
data class Supplier(
    @PrimaryKey val id: String = "",
    val name: String = "",
    val phone: String = "",
    val balance: Double = 0.0,
    val address: String = "",
    val gstin: String = "",
    val notes: String = "",
    val photoUri: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "sales")
data class Sale(
    @PrimaryKey val id: String = "",
    val datetime: Long = System.currentTimeMillis(),
    val totalAmount: Double = 0.0,
    val discount: Double = 0.0,
    val discountType: String = "", // "AMOUNT", "PERCENT", or "" when none
    val discountValue: Double = 0.0,
    val finalAmount: Double = 0.0,
    val paymentMode: String = "CASH", // Exactly CASH, UPI, CREDIT, or HOLD (when isHeld = true)
    val customerId: String = "",
    val customerName: String = "",
    val isHeld: Boolean = false,
    val notes: String = "",
    val receivedAmount: Double = 0.0,
    val dueAmount: Double = 0.0,
    val previousBalance: Double = 0.0,
    val khataDeposit: Double = 0.0,
    val staffId: String = "",
    val staffName: String = "",
    val dueDate: String = "",
    val roundOffPaise: Long = 0L,
    val discountReason: String = "",
    val discountApprovedBy: String = "",
    val utrLast4: String = "",
    val deliveryChargePaise: Long = 0L,
    val deliveryChargeWaiveReason: String = "",
    val discountPaise: Long = 0L,
    val discountPercent: Double = 0.0,
    val approvedBy: String? = null,
    val publicBillToken: String = "",
    val billLinkSharedAtMs: Long = 0L,
    val heldByDeviceId: String = "",
    val heldByDeviceName: String = "",
    val createdByDeviceId: String = "",
    val createdByDeviceName: String = "",
    val duplicateDismissed: Boolean = false,
    val loyaltyPointsEarned: Double = 0.0,
    val loyaltyPointsRedeemed: Double = 0.0,
    val loyaltyDiscountAmount: Double = 0.0,
    val appliedCouponCode: String = "",
    val couponDiscountAmount: Double = 0.0,
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "sale_items")
data class SaleItem(
    @PrimaryKey val id: String = "",
    val saleId: String = "",
    val productId: String = "",
    val productNameEn: String = "",
    val productNameBn: String = "",
    val unitType: String = "piece",
    val quantity: Double = 1.0,
    val unitPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val subtotal: Double = 0.0,
    val totalCost: Double = 0.0,
    val mrp: Double = 0.0,
    val variantBarcode: String = "",
    val billDiscountShare: Double = 0.0
)

@Entity(tableName = "sale_returns")
data class SaleReturn(
    @PrimaryKey val id: String = "",
    val saleId: String = "",
    val voucherNumber: String = "",
    val datetime: Long = System.currentTimeMillis(),
    val customerId: String = "",
    val customerName: String = "",
    val totalRefundAmount: Double = 0.0,
    val returnedAmount: Double = 0.0,
    val exchangeAmount: Double = 0.0,
    val paymentMode: String = "CASH",
    val type: String = "RETURN", // RETURN, REPLACE
    val note: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "return_items")
data class ReturnItem(
    @PrimaryKey val id: String = "",
    val returnId: String = "",
    val productId: String = "",
    val productNameEn: String = "",
    val productNameBn: String = "",
    val unitType: String = "piece",
    val quantity: Double = 1.0,
    val unitPrice: Double = 0.0,
    val subtotal: Double = 0.0,
    val action: String = "refund"
)

@Entity(tableName = "stock_out_entries")
data class StockOutEntry(
    @PrimaryKey val id: String = "",
    val productId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val unitType: String = "",
    val reason: String = "Damaged",
    val datetime: Long = System.currentTimeMillis(),
    val note: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val costPrice: Double = 0.0,
    val costValue: Double = 0.0,
    val countAsExpense: Boolean = true,
    val linkedExpenseId: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "purchases")
data class Purchase(
    @PrimaryKey val id: String = "",
    val datetime: Long = System.currentTimeMillis(),
    val supplierId: String = "",
    val supplierName: String = "",
    val totalAmount: Double = 0.0,
    val amountPaid: Double = 0.0,
    val paidVia: String = "CASH",
    val dueAmount: Double = 0.0,
    val previousBalance: Double = 0.0,
    val paymentMode: String = "CASH",
    val notes: String = "",
    val billPhotosJson: String = "",
    val cashPocket: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "purchase_items")
data class PurchaseItem(
    @PrimaryKey val id: String = "",
    val purchaseId: String = "",
    val productId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val unitCost: Double = 0.0,
    val subtotal: Double = 0.0,
    val batchNumber: String = "",
    val expiryDate: String = ""
)

@Entity(tableName = "ledger_entries")
data class LedgerEntry(
    @PrimaryKey val id: String = "",
    val partyType: String = "CUSTOMER", // CUSTOMER, SUPPLIER
    val partyId: String = "",
    val partyName: String = "",
    val type: String = "DEBIT", // DEBIT, CREDIT
    val amount: Double = 0.0,
    val datetime: Long = System.currentTimeMillis(),
    val note: String = "",
    val referenceId: String = "",
    val dueDate: String = "",
    val smsStatus: String = "", // "", "SENDING", "SENT", "FAILED", "SKIPPED"
    val smsSentAt: Long = 0L,
    val smsError: String = "",
    val smsRetryCount: Int = 0,
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false,
    val cashSource: String = "", // "", "DRAWER", "RESERVE", "NONE" (customer cash credit source)
    val proofPhotoUri: String = "" // Optional proof photo (base64/uri) e.g., previous deal proof on OPENING_BALANCE
)

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey val id: String = "",
    val date: String = "",
    val category: String = "",
    val amount: Double = 0.0,
    val note: String = "",
    val isRecurring: Boolean = false,
    val billPhotoUri: String = "",
    val stockMovementId: String = "",
    val subReason: String = "",
    val productId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val unitType: String = "",
    val stockOutNotes: String = "",
    val paymentMode: String = "CASH",
    val needsSync: Boolean = false
)

@Entity(tableName = "employees")
data class Employee(
    @PrimaryKey val id: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val pin: String = "",
    val role: String = "EMPLOYEE", // ADMIN, STORE_MANAGER, EMPLOYEE
    val designation: String = "",
    val salaryType: String = "MONTHLY",
    val baseSalary: Double = 0.0,
    val joiningDate: String = "",
    val address: String = "",
    val emergencyContact: String = "",
    val notes: String = "",
    val canMakeSales: Boolean = true,
    val canViewCostPrice: Boolean = false,
    val canManageInventory: Boolean = false,
    val canViewKhata: Boolean = false,
    val canManageExpenses: Boolean = false,
    val canViewReports: Boolean = false,
    val canAccessSettings: Boolean = false,
    val canGiveDiscount: Boolean = false,
    val canDeleteSales: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = false
)

@Entity(tableName = "employee_attendance")
data class EmployeeAttendance(
    @PrimaryKey val id: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val date: String = "",
    val status: String = "Present",
    val checkInTime: String = "",
    val checkOutTime: String = "",
    val note: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "employee_salary_dues")
data class EmployeeSalaryDue(
    @PrimaryKey val id: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val monthYear: String = "",
    val amount: Double = 0.0,
    val calculatedDate: Long = System.currentTimeMillis(),
    val status: String = "PENDING",
    val needsSync: Boolean = false
)

@Entity(tableName = "employee_salary_payments")
data class EmployeeSalaryPayment(
    @PrimaryKey val id: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val amount: Double = 0.0,
    val paymentDate: Long = System.currentTimeMillis(),
    val paymentMode: String = "CASH",
    val note: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "employee_advances")
data class EmployeeAdvance(
    @PrimaryKey val id: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val amount: Double = 0.0,
    val date: Long = System.currentTimeMillis(),
    val note: String = "",
    val status: String = "PENDING",
    val needsSync: Boolean = false
)

@Entity(tableName = "offers")
data class Offer(
    @PrimaryKey val id: String = "",
    val name: String = "",
    val type: String = "DISCOUNT",
    val applicableProductIds: String = "",
    val discountValue: Double = 0.0,
    val buyQty: Double = 0.0,
    val getQty: Double = 0.0,
    val getDiscountPercent: Double = 0.0,
    val comboPrice: Double = 0.0,
    val comboProductsJson: String = "[]",
    val startDate: String = "",
    val endDate: String = "",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val minSpendAmount: Double = 0.0,
    val freeProductId: String = "",
    val freeProductQty: Double = 0.0,
    val freeProductUnit: String = "piece"
)

@Entity(tableName = "payment_claims")
data class PaymentClaim(
    @PrimaryKey val id: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val shareToken: String = "",
    val claimedAmount: Double = 0.0,
    val dueBalanceAtClaim: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = "PENDING", // PENDING, CONFIRMED, REJECTED
    val note: String = "",
    val rejectionReason: String = "",
    val confirmedAt: Long = 0L,
    val confirmedBy: String = "",
    val rejectedAt: Long = 0L,
    val rejectedBy: String = "",
    val screenshotData: String = "",
    val screenshotUrl: String = ""
)

@Entity(tableName = "cash_register_closings")
data class CashRegisterClosing(
    @PrimaryKey val id: String = "",
    val shiftDate: String = "", // yyyy-MM-dd
    val openedAt: Long = 0L,
    val closedAt: Long = System.currentTimeMillis(),
    val openingFloat: Double = 0.0,
    val expectedCash: Double = 0.0,
    val countedCash: Double = 0.0,
    val variance: Double = 0.0,
    val cashSalesTotal: Double = 0.0,
    val upiSalesTotal: Double = 0.0,
    val creditSalesTotal: Double = 0.0,
    val khataCashCollected: Double = 0.0,
    val cashRefundsTotal: Double = 0.0,
    val cashExpensesTotal: Double = 0.0,
    val cashPurchasesTotal: Double = 0.0,
    val cashPayrollTotal: Double = 0.0,
    val cashAddedTotal: Double = 0.0,
    val cashDroppedTotal: Double = 0.0,
    val retainedFloatForNextDay: Double = 0.0,
    val handedOverAmount: Double = 0.0,
    val customerAdvanceCashTotal: Double = 0.0,
    val supplierRefundCashTotal: Double = 0.0,
    val udharGivenTotal: Double = 0.0,
    val advanceReturnedTotal: Double = 0.0,
    val personalWithdrawalTotal: Double = 0.0,
    val bankDepositTotal: Double = 0.0,
    val upiExpensesTotal: Double = 0.0,
    val upiPurchasesTotal: Double = 0.0,
    val denominationsJson: String = "{}",
    val closedByStaffId: String = "",
    val closedByStaffName: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false,
    val shiftId: String = "",
    val movedToReserveAmount: Double = 0.0,
    val varianceReason: String = "",
    val explainedDifferenceAmount: Double = 0.0,
    val manualCreditGoodsTotal: Double = 0.0,
    val shop2CashOutTotal: Double = 0.0
)

@Entity(tableName = "cash_drawer_movements")
data class CashDrawerMovement(
    @PrimaryKey val id: String = "",
    val datetime: Long = System.currentTimeMillis(),
    val type: String = "BANK_DEPOSIT", // CREDIT_GIVEN (goods credit, non-cash), UDHAR_GIVEN (cash out), CASH_ADDED, BANK_WITHDRAWAL, CUSTOMER_ADVANCE, SUPPLIER_REFUND, PERSONAL_WITHDRAWAL, BANK_DEPOSIT, CUSTOMER_REFUND, ADVANCE_RETURNED (+ legacy FLOAT_IN, CASH_DROP, OWNER_DRAWING)
    val amount: Double = 0.0,
    val note: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val linkedLedgerId: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false,
    val pocket: String = "DRAWER", // DRAWER or RESERVE
    val targetPocket: String = "", // DRAWER, RESERVE, or BANK
    val shiftId: String = "",
    val sourceRef: String = ""
)

@Entity(tableName = "cash_ledger")
data class CashLedgerEntry(
    @PrimaryKey val id: String = "",
    val pocket: String = "DRAWER", // DRAWER, RESERVE, BANK
    val direction: String = "IN", // IN, OUT
    val amount: Double = 0.0,
    val type: String = "",
    val note: String = "",
    val shiftId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val createdByName: String = "",
    val sourceRef: String = "",
    val pendingBalanceDelta: Double = 0.0,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "cash_balances")
data class CashBalancesEntity(
    @PrimaryKey val id: String = "main",
    val reserveBalance: Double = 0.0,
    val bankBalance: Double = 0.0,
    val reserveOpeningSet: Boolean = false,
    val bankOpeningSet: Boolean = false,
    val updatedAt: Long = 0L,
    val updatedByName: String = "",
    val needsSync: Boolean = false
)

@Entity(tableName = "reward_coupons")
data class RewardCoupon(
    @PrimaryKey val id: String = "",
    val code: String = "",
    val titleEn: String = "",
    val titleBn: String = "",
    val discountType: String = "FLAT", // PERCENT, FLAT
    val discountValue: Double = 0.0,
    val minBillAmount: Double = 0.0,
    val maxDiscountAmount: Double = 0.0,
    val maxTotalUses: Int = 0, // 0 = unlimited
    val usedCount: Int = 0,
    val expiryTimestamp: Long = 0L, // 0L = no expiry
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "loyalty_transactions")
data class LoyaltyTransaction(
    @PrimaryKey val id: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val saleId: String = "",
    val type: String = "EARN", // EARN, REDEEM, REVERSE, BONUS
    val pointsDelta: Double = 0.0,
    val rupeeValue: Double = 0.0,
    val datetime: Long = System.currentTimeMillis(),
    val note: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "stock_transfers")
data class StockTransfer(
    @PrimaryKey val id: String = "",
    val transferNumber: String = "",
    val status: String = "IN_TRANSIT", // IN_TRANSIT, RECEIVED, CANCELLED
    val itemsJson: String = "[]",
    val sentTotalAmount: Double = 0.0,
    val receivedTotalAmount: Double = 0.0,
    val shortTotalAmount: Double = 0.0,
    val advanceAppliedAmount: Double = 0.0,
    val paidCashAmount: Double = 0.0,
    val paidUpiAmount: Double = 0.0,
    val creditDueAmount: Double = 0.0,
    val paymentChoice: String = "",
    val note: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val receivedAt: Long = 0L,
    val cancelledAt: Long = 0L,
    val cancelReason: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "shop2_payments")
data class Shop2Payment(
    @PrimaryKey val id: String = "",
    val amount: Double = 0.0,
    val paymentMode: String = "CASH", // CASH or UPI
    val paymentKind: String = "ADVANCE", // AT_RECEIVE, ADVANCE, DUE_SETTLEMENT
    val transferId: String = "",
    val transferNumber: String = "",
    val gallaMovementId: String = "",
    val cashLedgerId: String = "",
    val shiftId: String = "",
    val note: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val datetime: Long = System.currentTimeMillis(),
    val isReversed: Boolean = false,
    val reversedAt: Long = 0L,
    val reverseReason: String = "",
    val reversedByName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "shop2_shortage_items")
data class Shop2ShortageItem(
    @PrimaryKey val id: String = "",
    val transferId: String = "",
    val transferNumber: String = "",
    val productId: String = "",
    val productName: String = "",
    val unitType: String = "",
    val sentQty: Double = 0.0,
    val receivedQty: Double = 0.0,
    val shortQty: Double = 0.0,
    val unitPrice: Double = 0.0,
    val lossAmount: Double = 0.0,
    val resolutionStatus: String = "PENDING", // PENDING, WRITTEN_OFF, RETURNED_TO_STOCK
    val resolutionNote: String = "",
    val linkedStockOutId: String = "",
    val resolvedAt: Long = 0L,
    val resolvedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

@Entity(tableName = "shop2_charges")
data class Shop2Charge(
    @PrimaryKey val id: String = "",
    val entryKind: String = "OPENING_DUE", // OPENING_DUE or CASH_GIVEN
    val sourcePocket: String = "NONE", // NONE (Opening Due), DRAWER, BANK, RESERVE, OUTSIDE
    val amount: Double = 0.0,
    val datetime: Long = System.currentTimeMillis(),
    val note: String = "",
    val gallaMovementId: String = "",
    val cashLedgerId: String = "",
    val shiftId: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val isReversed: Boolean = false,
    val reversedAt: Long = 0L,
    val reverseReason: String = "",
    val reversedByName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0L,
    val needsSync: Boolean = false
)

