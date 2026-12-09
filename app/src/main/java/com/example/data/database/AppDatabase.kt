package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.dao.CustomerDao
import com.example.data.dao.EmployeeAttendanceDao
import com.example.data.dao.EmployeeDao
import com.example.data.dao.EmployeeSalaryDao
import com.example.data.dao.ExpenseDao
import com.example.data.dao.LedgerDao
import com.example.data.dao.OfferDao
import com.example.data.dao.PaymentClaimDao
import com.example.data.dao.ProductBatchDao
import com.example.data.dao.ProductDao
import com.example.data.dao.PurchaseDao
import com.example.data.dao.PurchaseItemDao
import com.example.data.dao.ReturnItemDao
import com.example.data.dao.SaleDao
import com.example.data.dao.SaleItemDao
import com.example.data.dao.SaleReturnDao
import com.example.data.dao.StockOutDao
import com.example.data.dao.SupplierDao
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Offer
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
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
        PaymentClaim::class
    ],
    version = 10,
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
                        MIGRATION_9_10
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
