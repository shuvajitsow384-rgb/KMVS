package com.example.util

import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.Supplier
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RestoredBackupData(
    val products: List<Product>,
    val customers: List<Customer>,
    val suppliers: List<Supplier>,
    val expenses: List<Expense>,
    val employees: List<Employee>
)

object BackupExporter {

    fun buildFullBackupJson(
        storeName: String,
        products: List<Product>,
        customers: List<Customer>,
        suppliers: List<Supplier>,
        sales: List<Sale>,
        expenses: List<Expense>,
        employees: List<Employee>
    ): String {
        val root = JSONObject()
        root.put("formatVersion", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put(
            "exportedDate",
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        )
        root.put("storeName", storeName)

        root.put("products", JSONArray().apply {
            products.forEach { p ->
                put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("nameEn", p.nameEn)
                        put("nameBn", p.nameBn)
                        put("category", p.category)
                        put("unitType", p.unitType)
                        put("costPrice", p.costPrice)
                        put("sellingPrice", p.sellingPrice)
                        put("mrp", p.mrp)
                        put("currentStock", p.currentStock)
                        put("lowStockThreshold", p.lowStockThreshold)
                        put("barcode", p.barcode)
                        put("expiryDate", p.expiryDate)
                        put("isOnlineVisible", p.isOnlineVisible)
                    }
                )
            }
        })

        root.put("customers", JSONArray().apply {
            customers.forEach { c ->
                put(
                    JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("phone", c.phone)
                        put("balance", c.balance)
                        put("creditLimit", c.creditLimit)
                        put("shareToken", c.shareToken)
                    }
                )
            }
        })

        root.put("suppliers", JSONArray().apply {
            suppliers.forEach { s ->
                put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("phone", s.phone)
                        put("balance", s.balance)
                        put("address", s.address)
                        put("gstin", s.gstin)
                    }
                )
            }
        })

        root.put("salesCount", sales.size)
        root.put("expenses", JSONArray().apply {
            expenses.forEach { e ->
                put(
                    JSONObject().apply {
                        put("id", e.id)
                        put("date", e.date)
                        put("category", e.category)
                        put("amount", e.amount)
                        put("note", e.note)
                        put("isRecurring", e.isRecurring)
                    }
                )
            }
        })

        root.put("employees", JSONArray().apply {
            employees.forEach { emp ->
                put(
                    JSONObject().apply {
                        put("id", emp.id)
                        put("name", emp.name)
                        put("phone", emp.phone)
                        put("pin", emp.pin)
                        put("role", emp.role)
                        put("baseSalary", emp.baseSalary)
                        put("canMakeSales", emp.canMakeSales)
                        put("canViewKhata", emp.canViewKhata)
                        put("canManageInventory", emp.canManageInventory)
                        put("canManageExpenses", emp.canManageExpenses)
                    }
                )
            }
        })

        return root.toString(2)
    }

    fun parseBackupJson(jsonText: String): Result<RestoredBackupData> {
        return try {
            val root = JSONObject(jsonText)
            val products = mutableListOf<Product>()
            root.optJSONArray("products")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    products.add(
                        Product(
                            id = id,
                            nameEn = o.optString("nameEn"),
                            nameBn = o.optString("nameBn"),
                            category = o.optString("category"),
                            unitType = o.optString("unitType", "piece"),
                            costPrice = o.optDouble("costPrice", 0.0),
                            sellingPrice = o.optDouble("sellingPrice", 0.0),
                            mrp = o.optDouble("mrp", 0.0),
                            currentStock = o.optDouble("currentStock", 0.0),
                            lowStockThreshold = o.optDouble("lowStockThreshold", 5.0),
                            barcode = o.optString("barcode"),
                            expiryDate = o.optString("expiryDate"),
                            isOnlineVisible = o.optBoolean("isOnlineVisible", true),
                            needsSync = true
                        )
                    )
                }
            }

            val customers = mutableListOf<Customer>()
            root.optJSONArray("customers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    customers.add(
                        Customer(
                            id = id,
                            name = o.optString("name"),
                            phone = o.optString("phone"),
                            balance = o.optDouble("balance", 0.0),
                            creditLimit = o.optDouble("creditLimit", 5000.0),
                            shareToken = o.optString("shareToken"),
                            needsSync = true
                        )
                    )
                }
            }

            val suppliers = mutableListOf<Supplier>()
            root.optJSONArray("suppliers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    suppliers.add(
                        Supplier(
                            id = id,
                            name = o.optString("name"),
                            phone = o.optString("phone"),
                            balance = o.optDouble("balance", 0.0),
                            address = o.optString("address"),
                            gstin = o.optString("gstin"),
                            needsSync = true
                        )
                    )
                }
            }

            val expenses = mutableListOf<Expense>()
            root.optJSONArray("expenses")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    expenses.add(
                        Expense(
                            id = id,
                            date = o.optString("date"),
                            category = o.optString("category"),
                            amount = o.optDouble("amount", 0.0),
                            note = o.optString("note"),
                            isRecurring = o.optBoolean("isRecurring", false),
                            needsSync = true
                        )
                    )
                }
            }

            val employees = mutableListOf<Employee>()
            root.optJSONArray("employees")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    employees.add(
                        Employee(
                            id = id,
                            name = o.optString("name"),
                            phone = o.optString("phone"),
                            pin = o.optString("pin"),
                            role = o.optString("role", "EMPLOYEE"),
                            baseSalary = o.optDouble("baseSalary", 0.0),
                            canMakeSales = o.optBoolean("canMakeSales", true),
                            canViewKhata = o.optBoolean("canViewKhata", false),
                            canManageInventory = o.optBoolean("canManageInventory", false),
                            canManageExpenses = o.optBoolean("canManageExpenses", false),
                            isActive = true,
                            needsSync = true
                        )
                    )
                }
            }

            Result.success(
                RestoredBackupData(
                    products = products,
                    customers = customers,
                    suppliers = suppliers,
                    expenses = expenses,
                    employees = employees
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildInventoryCsv(products: List<Product>): String {
        val sb = StringBuilder()
        sb.appendLine("ID,Name (EN),Name (BN),Category,Unit,Cost Price,Selling Price,MRP,Current Stock,Low Stock Threshold,Barcode")
        products.forEach { p ->
            fun esc(s: String) = "\"${s.replace("\"", "\"\"")}\""
            sb.appendLine(
                "${esc(p.id)},${esc(p.nameEn)},${esc(p.nameBn)},${esc(p.category)},${esc(p.unitType)}," +
                    "${p.costPrice},${p.sellingPrice},${p.mrp},${p.currentStock},${p.lowStockThreshold},${esc(p.barcode)}"
            )
        }
        return sb.toString()
    }

    fun buildKhataCsv(customers: List<Customer>): String {
        val sb = StringBuilder()
        sb.appendLine("ID,Customer Name,Phone,Outstanding Balance,Credit Limit")
        customers.forEach { c ->
            fun esc(s: String) = "\"${s.replace("\"", "\"\"")}\""
            sb.appendLine("${esc(c.id)},${esc(c.name)},${esc(c.phone)},${c.balance},${c.creditLimit}")
        }
        return sb.toString()
    }
}
