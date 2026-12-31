package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.dao.CashBalancesDao
import com.example.data.dao.CashDrawerMovementDao
import com.example.data.dao.CashLedgerDao
import com.example.data.dao.CashRegisterClosingDao
import com.example.data.dao.CustomerDao
import com.example.data.dao.EmployeeAttendanceDao
import com.example.data.dao.EmployeeDao
import com.example.data.dao.EmployeeSalaryDao
import com.example.data.dao.ExpenseDao
import com.example.data.dao.LedgerDao
import com.example.data.dao.LoyaltyTransactionDao
import com.example.data.dao.OfferDao
import com.example.data.dao.PaymentClaimDao
import com.example.data.dao.ProductBatchDao
import com.example.data.dao.ProductDao
import com.example.data.dao.PurchaseDao
import com.example.data.dao.PurchaseItemDao
import com.example.data.dao.ReturnItemDao
import com.example.data.dao.RewardCouponDao
import com.example.data.dao.SaleDao
import com.example.data.dao.SaleItemDao
import com.example.data.dao.SaleReturnDao
import com.example.data.dao.Shop2ChargeDao
import com.example.data.dao.Shop2PaymentDao
import com.example.data.dao.Shop2ShortageDao
import com.example.data.dao.StockOutDao
import com.example.data.dao.StockTransferDao
import com.example.data.dao.SupplierDao
import com.example.data.model.CashBalancesEntity
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.Offer
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.RewardCoupon
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockOutEntry
import com.example.data.model.StockTransfer
import com.example.data.model.Supplier

@Database(
    entities = [
        Product::class,
        ProductBatch::class,
        Customer::class,
        Supplier::class,
        Sale::class,
        SaleItem::class,
        SaleReturn::class,
        ReturnItem::class,
        StockOutEntry::class,
        Purchase::class,
        PurchaseItem::class,
        LedgerEntry::class,
        Expense::class,
        Employee::class,
        EmployeeAttendance::class,
        EmployeeSalaryDue::class,
        EmployeeSalaryPayment::class,
        EmployeeAdvance::class,
        Offer::class,
        PaymentClaim::class,
        CashRegisterClosing::class,
        CashDrawerMovement::class,
        CashLedgerEntry::class,
        CashBalancesEntity::class,
        RewardCoupon::class,
        LoyaltyTransaction::class,
        StockTransfer::class,
        Shop2Payment::class,
        Shop2ShortageItem::class,
        Shop2Charge::class
    ],
    version = 26,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun productBatchDao(): ProductBatchDao
    abstract fun customerDao(): CustomerDao
    abstract fun supplierDao(): SupplierDao
    abstract fun saleDao(): SaleDao
    abstract fun saleItemDao(): SaleItemDao
    abstract fun saleReturnDao(): SaleReturnDao
    abstract fun returnItemDao(): ReturnItemDao
    abstract fun stockOutDao(): StockOutDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun purchaseItemDao(): PurchaseItemDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun employeeDao(): EmployeeDao
    abstract fun employeeAttendanceDao(): EmployeeAttendanceDao
    abstract fun employeeSalaryDao(): EmployeeSalaryDao
    abstract fun offerDao(): OfferDao
    abstract fun paymentClaimDao(): PaymentClaimDao
    abstract fun cashRegisterClosingDao(): CashRegisterClosingDao
    abstract fun cashDrawerMovementDao(): CashDrawerMovementDao
    abstract fun cashLedgerDao(): CashLedgerDao
    abstract fun cashBalancesDao(): CashBalancesDao
    abstract fun rewardCouponDao(): RewardCouponDao
    abstract fun loyaltyTransactionDao(): LoyaltyTransactionDao
    abstract fun stockTransferDao(): StockTransferDao
    abstract fun shop2PaymentDao(): Shop2PaymentDao
    abstract fun shop2ShortageDao(): Shop2ShortageDao
    abstract fun shop2ChargeDao(): Shop2ChargeDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN billPhotoUri TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE stock_out_entries ADD COLUMN unitType TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE stock_out_entries ADD COLUMN costValue REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE stock_out_entries ADD COLUMN countAsExpense INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE stock_out_entries ADD COLUMN linkedExpenseId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE expenses ADD COLUMN stockMovementId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE expenses ADD COLUMN subReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE expenses ADD COLUMN productId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE expenses ADD COLUMN productName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE expenses ADD COLUMN quantity REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE expenses ADD COLUMN unitType TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE expenses ADD COLUMN stockOutNotes TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN discountType TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN discountValue REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sale_items ADD COLUMN billDiscountShare REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE purchases ADD COLUMN billPhotosJson TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN khataDeposit REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN dontSendSms INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN smsStatus TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN smsSentAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN smsError TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN smsRetryCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN roundOffPaise INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sales ADD COLUMN discountReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN discountApprovedBy TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN utrLast4 TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN deliveryChargePaise INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sales ADD COLUMN deliveryChargeWaiveReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN discountPaise INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sales ADD COLUMN discountPercent REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sales ADD COLUMN approvedBy TEXT")
                db.execSQL("ALTER TABLE sales ADD COLUMN publicBillToken TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN billLinkSharedAtMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sale_returns ADD COLUMN returnedAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sale_returns ADD COLUMN exchangeAmount REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN heldByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN heldByDeviceName TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN createdByDeviceId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN createdByDeviceName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN duplicateDismissed INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sales ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE products ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE customers ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE customers ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN loyaltyPoints REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE customers ADD COLUMN lifetimeLoyaltyPoints REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE customers ADD COLUMN lastPurchaseAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sales ADD COLUMN loyaltyPointsEarned REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sales ADD COLUMN loyaltyPointsRedeemed REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sales ADD COLUMN loyaltyDiscountAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sales ADD COLUMN appliedCouponCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sales ADD COLUMN couponDiscountAmount REAL NOT NULL DEFAULT 0.0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cash_register_closings` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `shiftDate` TEXT NOT NULL,
                        `openedAt` INTEGER NOT NULL,
                        `closedAt` INTEGER NOT NULL,
                        `openingFloat` REAL NOT NULL,
                        `expectedCash` REAL NOT NULL,
                        `countedCash` REAL NOT NULL,
                        `variance` REAL NOT NULL,
                        `cashSalesTotal` REAL NOT NULL,
                        `upiSalesTotal` REAL NOT NULL,
                        `creditSalesTotal` REAL NOT NULL,
                        `khataCashCollected` REAL NOT NULL,
                        `cashRefundsTotal` REAL NOT NULL,
                        `cashExpensesTotal` REAL NOT NULL,
                        `cashPurchasesTotal` REAL NOT NULL,
                        `cashPayrollTotal` REAL NOT NULL,
                        `cashAddedTotal` REAL NOT NULL,
                        `cashDroppedTotal` REAL NOT NULL,
                        `retainedFloatForNextDay` REAL NOT NULL,
                        `handedOverAmount` REAL NOT NULL,
                        `denominationsJson` TEXT NOT NULL,
                        `closedByStaffId` TEXT NOT NULL,
                        `closedByStaffName` TEXT NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `deviceName` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cash_drawer_movements` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `datetime` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `note` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `deviceName` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reward_coupons` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `code` TEXT NOT NULL,
                        `titleEn` TEXT NOT NULL,
                        `titleBn` TEXT NOT NULL,
                        `discountType` TEXT NOT NULL,
                        `discountValue` REAL NOT NULL,
                        `minBillAmount` REAL NOT NULL,
                        `maxDiscountAmount` REAL NOT NULL,
                        `maxTotalUses` INTEGER NOT NULL,
                        `usedCount` INTEGER NOT NULL,
                        `expiryTimestamp` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loyalty_transactions` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `customerId` TEXT NOT NULL,
                        `customerName` TEXT NOT NULL,
                        `saleId` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `pointsDelta` REAL NOT NULL,
                        `rupeeValue` REAL NOT NULL,
                        `datetime` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN paymentMode TEXT NOT NULL DEFAULT 'CASH'")
                db.execSQL("ALTER TABLE cash_drawer_movements ADD COLUMN customerId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cash_drawer_movements ADD COLUMN customerName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cash_drawer_movements ADD COLUMN linkedLedgerId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN customerAdvanceCashTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN supplierRefundCashTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN udharGivenTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN advanceReturnedTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN personalWithdrawalTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN bankDepositTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN upiExpensesTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN upiPurchasesTotal REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN shiftId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN movedToReserveAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN varianceReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cash_drawer_movements ADD COLUMN pocket TEXT NOT NULL DEFAULT 'DRAWER'")
                db.execSQL("ALTER TABLE cash_drawer_movements ADD COLUMN targetPocket TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cash_drawer_movements ADD COLUMN shiftId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cash_drawer_movements ADD COLUMN sourceRef TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cash_ledger` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `pocket` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `type` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `shiftId` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `createdByName` TEXT NOT NULL,
                        `sourceRef` TEXT NOT NULL,
                        `pendingBalanceDelta` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cash_balances` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `reserveBalance` REAL NOT NULL,
                        `bankBalance` REAL NOT NULL,
                        `reserveOpeningSet` INTEGER NOT NULL,
                        `bankOpeningSet` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `updatedByName` TEXT NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN explainedDifferenceAmount REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN manualCreditGoodsTotal REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stock_transfers` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `transferNumber` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `itemsJson` TEXT NOT NULL,
                        `sentTotalAmount` REAL NOT NULL,
                        `receivedTotalAmount` REAL NOT NULL,
                        `shortTotalAmount` REAL NOT NULL,
                        `advanceAppliedAmount` REAL NOT NULL,
                        `paidCashAmount` REAL NOT NULL,
                        `paidUpiAmount` REAL NOT NULL,
                        `creditDueAmount` REAL NOT NULL,
                        `paymentChoice` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `receivedAt` INTEGER NOT NULL,
                        `cancelledAt` INTEGER NOT NULL,
                        `cancelReason` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shop2_payments` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `amount` REAL NOT NULL,
                        `paymentMode` TEXT NOT NULL,
                        `paymentKind` TEXT NOT NULL,
                        `transferId` TEXT NOT NULL,
                        `transferNumber` TEXT NOT NULL,
                        `gallaMovementId` TEXT NOT NULL,
                        `cashLedgerId` TEXT NOT NULL,
                        `shiftId` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `datetime` INTEGER NOT NULL,
                        `isReversed` INTEGER NOT NULL,
                        `reversedAt` INTEGER NOT NULL,
                        `reverseReason` TEXT NOT NULL,
                        `reversedByName` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shop2_shortage_items` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `transferId` TEXT NOT NULL,
                        `transferNumber` TEXT NOT NULL,
                        `productId` TEXT NOT NULL,
                        `productName` TEXT NOT NULL,
                        `unitType` TEXT NOT NULL,
                        `sentQty` REAL NOT NULL,
                        `receivedQty` REAL NOT NULL,
                        `shortQty` REAL NOT NULL,
                        `unitPrice` REAL NOT NULL,
                        `lossAmount` REAL NOT NULL,
                        `resolutionStatus` TEXT NOT NULL,
                        `resolutionNote` TEXT NOT NULL,
                        `linkedStockOutId` TEXT NOT NULL,
                        `resolvedAt` INTEGER NOT NULL,
                        `resolvedByName` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cash_register_closings ADD COLUMN shop2CashOutTotal REAL NOT NULL DEFAULT 0.0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shop2_charges` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `entryKind` TEXT NOT NULL,
                        `sourcePocket` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `datetime` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `gallaMovementId` TEXT NOT NULL,
                        `cashLedgerId` TEXT NOT NULL,
                        `shiftId` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `isReversed` INTEGER NOT NULL,
                        `reversedAt` INTEGER NOT NULL,
                        `reverseReason` TEXT NOT NULL,
                        `reversedByName` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `needsSync` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE purchases ADD COLUMN cashPocket TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN cashSource TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ledger_entries ADD COLUMN proofPhotoUri TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN lowStockDismissed INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "amar_dukan_database"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17,
                        MIGRATION_17_18,
                        MIGRATION_18_19,
                        MIGRATION_19_20,
                        MIGRATION_20_21,
                        MIGRATION_21_22,
                        MIGRATION_22_23,
                        MIGRATION_23_24,
                        MIGRATION_24_25,
                        MIGRATION_25_26
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
