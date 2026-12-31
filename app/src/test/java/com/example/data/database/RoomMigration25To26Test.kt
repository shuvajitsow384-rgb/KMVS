package com.example.data.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Product
import com.example.util.BackupExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigration25To26Test {

    @Test
    fun migration25To26_preservesExistingProductsAndDefaultsLowStockDismissedFalse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_25_26_test.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(25) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS products (
                        id TEXT NOT NULL PRIMARY KEY,
                        nameEn TEXT NOT NULL,
                        nameBn TEXT NOT NULL,
                        category TEXT NOT NULL,
                        unitType TEXT NOT NULL,
                        costPrice REAL NOT NULL,
                        sellingPrice REAL NOT NULL,
                        currentStock REAL NOT NULL,
                        lowStockThreshold REAL NOT NULL,
                        barcode TEXT NOT NULL,
                        secondaryUnitType TEXT NOT NULL,
                        secondaryUnitRatio REAL NOT NULL,
                        imageUri TEXT NOT NULL,
                        expiryDate TEXT NOT NULL,
                        wholesalePrice REAL NOT NULL,
                        wholesaleMinQty REAL NOT NULL,
                        piecesPerBox INTEGER NOT NULL,
                        boxPrice REAL NOT NULL,
                        boxMrp REAL NOT NULL,
                        mrp REAL NOT NULL,
                        barcodeVariantsJson TEXT NOT NULL,
                        isOnlineVisible INTEGER NOT NULL,
                        onlineMinOrderQty REAL NOT NULL,
                        onlineMaxOrderQty REAL NOT NULL,
                        bulkUnitType TEXT NOT NULL,
                        bulkQuantity REAL NOT NULL,
                        bulkPrice REAL NOT NULL,
                        isDeleted INTEGER NOT NULL,
                        deletedAt INTEGER NOT NULL,
                        needsSync INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        val db = helper.writableDatabase
        db.execSQL(
            """
            INSERT INTO products (
                id, nameEn, nameBn, category, unitType, costPrice, sellingPrice,
                currentStock, lowStockThreshold, barcode, secondaryUnitType, secondaryUnitRatio,
                imageUri, expiryDate, wholesalePrice, wholesaleMinQty, piecesPerBox, boxPrice,
                boxMrp, mrp, barcodeVariantsJson, isOnlineVisible, onlineMinOrderQty,
                onlineMaxOrderQty, bulkUnitType, bulkQuantity, bulkPrice, isDeleted,
                deletedAt, needsSync
            ) VALUES (
                'prod_1', 'Mustard Oil', 'সরিষার তেল', 'Grocery', 'litre', 120.0, 145.0,
                2.0, 5.0, '8901234', '', 0.0, '', '', 0.0, 0.0, 0, 0.0, 0.0, 150.0,
                '[]', 1, 1.0, 50.0, '', 0.0, 0.0, 0, 0, 0
            )
            """.trimIndent()
        )

        AppDatabase.MIGRATION_25_26.migrate(db)

        db.query("SELECT id, nameEn, currentStock, lowStockThreshold, lowStockDismissed FROM products WHERE id = 'prod_1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("prod_1", cursor.getString(0))
            assertEquals("Mustard Oil", cursor.getString(1))
            assertEquals(2.0, cursor.getDouble(2), 0.001)
            assertEquals(5.0, cursor.getDouble(3), 0.001)
            assertEquals(0, cursor.getInt(4))
        }

        db.close()
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun backupExporter_roundTripsLowStockDismissedFlag() {
        val products = listOf(
            Product(id = "p1", nameEn = "Item 1", currentStock = 1.0, lowStockThreshold = 5.0, lowStockDismissed = true),
            Product(id = "p2", nameEn = "Item 2", currentStock = 10.0, lowStockThreshold = 5.0, lowStockDismissed = false)
        )
        val json = BackupExporter.buildFullBackupJson(
            storeName = "Test Store",
            products = products,
            customers = emptyList(),
            suppliers = emptyList(),
            sales = emptyList(),
            expenses = emptyList(),
            employees = emptyList()
        )
        val parsed = BackupExporter.parseBackupJson(json).getOrThrow()
        val byId = parsed.products.associateBy { it.id }

        assertTrue(byId["p1"]!!.lowStockDismissed)
        assertFalse(byId["p2"]!!.lowStockDismissed)
    }
}
