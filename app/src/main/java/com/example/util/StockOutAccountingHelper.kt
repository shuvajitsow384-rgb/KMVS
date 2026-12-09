package com.example.util

import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.data.model.StockOutEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.round

enum class StockOutReasonType(
    val id: String,
    val enLabel: String,
    val bnLabel: String
) {
    DAMAGED("DAMAGED", "Damaged", "ক্ষতিগ্রস্ত"),
    EXPIRED("EXPIRED", "Expired", "মেয়াদ উত্তীর্ণ"),
    WASTAGE("WASTAGE", "Wastage", "অপচয় / নষ্ট"),
    PERSONAL("PERSONAL", "Personal Use", "ব্যক্তিগত ব্যবহার"),
    SHOP_EXPENSE("SHOP_EXPENSE", "Shop Expense Use", "দোকান খরচ"),
    OTHER("OTHER", "Other", "অন্যান্য");

    companion object {
        fun fromIdOrLabel(raw: String?): StockOutReasonType? {
            if (raw.isNullOrBlank()) return null
            val norm = raw.trim().uppercase(Locale.ROOT)
            return entries.firstOrNull {
                it.id == norm ||
                    it.enLabel.uppercase(Locale.ROOT) == norm ||
                    it.bnLabel == raw.trim() ||
                    (norm.contains("DAMAG") && it == DAMAGED) ||
                    (norm.contains("EXPIR") && it == EXPIRED) ||
                    ((norm.contains("WAST") || norm.contains("SPOIL")) && it == WASTAGE) ||
                    ((norm.contains("PERSONAL") || norm.contains("OWNER")) && it == PERSONAL) ||
                    ((norm == "SHOP_EXPENSE" || norm == "SHOP EXPENSE" || norm == "SHOP EXPENSE USE" || norm == "SHOP_USE" || norm == "SHOP USE" || norm.contains("SHOP_EXPENSE") || norm.contains("SHOP EXPENSE")) && it == SHOP_EXPENSE) ||
                    (norm == "OTHER" && it == OTHER)
            }
        }
    }
}

data class StockOutQtyValidation(
    val isValid: Boolean,
    val quantity: Double?,
    val errorMessage: String? = null
)

data class StockOutPlan(
    val updatedProduct: Product,
    val stockOutEntry: StockOutEntry,
    val linkedExpense: Expense?
)

object StockOutAccountingHelper {
    const val CATEGORY_STOCK_LOSS = "Stock Loss"
    const val CATEGORY_OWNERS_DRAWING = "Owner's Drawing"
    const val CATEGORY_SHOP_USE = "Shop Use"

    private val DECIMAL_UNITS = setOf(
        "kg", "g", "gm", "gram", "grams",
        "l", "ltr", "liter", "litre", "ml"
    )

    fun allowsDecimalQuantity(unitType: String): Boolean {
        val norm = unitType.trim().lowercase(Locale.ROOT)
        return norm in DECIMAL_UNITS
    }

    fun sanitizeQuantityInput(raw: String, unitType: String): String {
        val allowDecimal = allowsDecimalQuantity(unitType)
        val sb = StringBuilder()
        var dotSeen = false
        for (ch in raw) {
            when {
                ch.isDigit() -> sb.append(ch)
                ch == '.' && allowDecimal && !dotSeen -> {
                    dotSeen = true
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    fun formatCleanQty(value: Double): String {
        val rounded = round(value * 1000.0) / 1000.0
        return if (abs(rounded - rounded.toLong()) < 1e-6) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.3f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    fun validateStockOutQuantity(
        rawInput: String,
        currentStock: Double,
        unitType: String
    ): StockOutQtyValidation {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return StockOutQtyValidation(isValid = false, quantity = null, errorMessage = null)
        }
        val allowDecimal = allowsDecimalQuantity(unitType)
        if (!allowDecimal && trimmed.contains('.')) {
            val unitLabel = unitType.trim().ifBlank { "this unit" }
            return StockOutQtyValidation(
                isValid = false,
                quantity = null,
                errorMessage = "Whole numbers only for $unitLabel"
            )
        }
        val parsed = trimmed.toDoubleOrNull()
            ?: return StockOutQtyValidation(
                isValid = false,
                quantity = null,
                errorMessage = "Enter a valid quantity"
            )
        if (!allowDecimal && abs(parsed - parsed.toLong()) > 1e-6) {
            val unitLabel = unitType.trim().ifBlank { "this unit" }
            return StockOutQtyValidation(
                isValid = false,
                quantity = null,
                errorMessage = "Whole numbers only for $unitLabel"
            )
        }
        if (parsed <= 0.0) {
            return StockOutQtyValidation(
                isValid = false,
                quantity = null,
                errorMessage = "Quantity must be greater than 0"
            )
        }
        val safeStock = currentStock.coerceAtLeast(0.0)
        if (parsed > safeStock + 1e-6) {
            return StockOutQtyValidation(
                isValid = false,
                quantity = parsed,
                errorMessage = "Only ${formatCleanQty(safeStock)} in stock"
            )
        }
        return StockOutQtyValidation(isValid = true, quantity = parsed, errorMessage = null)
    }

    /**
     * Always calculates stock loss / shop use / owner's drawing using cost price, never selling price.
     */
    fun calculateLossValue(quantity: Double, costPrice: Double): Double {
        val safeQty = quantity.coerceAtLeast(0.0)
        val safeCost = costPrice.coerceAtLeast(0.0)
        return round(safeQty * safeCost * 100.0) / 100.0
    }

    fun isAutoGeneratedStockOutExpense(expense: Expense): Boolean {
        return expense.stockMovementId.isNotBlank() || expense.id.startsWith("stockout_")
    }

    fun buildExpenseNote(
        userNotes: String,
        productName: String,
        quantity: Double,
        unitType: String
    ): String {
        val qtyPart = "${formatCleanQty(quantity)} ${unitType.ifBlank { "piece" }}"
        val trimmedNotes = userNotes.trim()
        return if (trimmedNotes.isNotBlank()) {
            "$trimmedNotes • $productName ($qtyPart)"
        } else {
            "$productName ($qtyPart)"
        }
    }

    fun buildShopUseExpenseNote(
        userNotes: String,
        productName: String,
        quantity: Double
    ): String {
        val base = "Stock-OUT: $productName × ${formatCleanQty(quantity)}"
        val trimmedNotes = userNotes.trim()
        return if (trimmedNotes.isNotBlank()) {
            "$base • $trimmedNotes"
        } else {
            base
        }
    }

    fun buildStockOutPlan(
        product: Product,
        quantity: Double,
        reasonType: StockOutReasonType,
        countAsShopExpenseForOther: Boolean = true,
        notes: String = "",
        staffId: String = "",
        staffName: String = "",
        nowMillis: Long = System.currentTimeMillis(),
        stockMovementId: String = UUID.randomUUID().toString()
    ): StockOutPlan {
        val prodName = product.nameEn.ifBlank { product.nameBn }.ifBlank { "Product" }
        val unit = product.unitType.ifBlank { "piece" }
        val lossValue = calculateLossValue(quantity, product.costPrice)
        val trimmedNotes = notes.trim()
        val newStock = round((product.currentStock - quantity).coerceAtLeast(0.0) * 1000.0) / 1000.0

        val shouldCreateExpense = when (reasonType) {
            StockOutReasonType.DAMAGED,
            StockOutReasonType.EXPIRED,
            StockOutReasonType.WASTAGE,
            StockOutReasonType.PERSONAL,
            StockOutReasonType.SHOP_EXPENSE -> true
            StockOutReasonType.OTHER -> countAsShopExpenseForOther
        }

        val countsAsBusinessExpense = when (reasonType) {
            StockOutReasonType.DAMAGED,
            StockOutReasonType.EXPIRED,
            StockOutReasonType.WASTAGE,
            StockOutReasonType.SHOP_EXPENSE -> true
            StockOutReasonType.OTHER -> countAsShopExpenseForOther
            StockOutReasonType.PERSONAL -> false
        }

        val expenseId = if (shouldCreateExpense) "stockout_$stockMovementId" else ""
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(nowMillis))
        val storedReason = if (reasonType == StockOutReasonType.SHOP_EXPENSE) {
            reasonType.id
        } else {
            reasonType.enLabel
        }

        val entry = StockOutEntry(
            id = stockMovementId,
            productId = product.id,
            productName = prodName,
            quantity = quantity,
            unitType = unit,
            reason = storedReason,
            datetime = nowMillis,
            note = trimmedNotes,
            staffId = staffId,
            staffName = staffName,
            costPrice = product.costPrice,
            costValue = lossValue,
            countAsExpense = countsAsBusinessExpense,
            linkedExpenseId = expenseId,
            needsSync = false
        )

        val linkedExpense = if (shouldCreateExpense) {
            val category = when (reasonType) {
                StockOutReasonType.PERSONAL -> CATEGORY_OWNERS_DRAWING
                StockOutReasonType.SHOP_EXPENSE -> CATEGORY_SHOP_USE
                else -> CATEGORY_STOCK_LOSS
            }
            val expenseNote = if (reasonType == StockOutReasonType.SHOP_EXPENSE) {
                buildShopUseExpenseNote(trimmedNotes, prodName, quantity)
            } else {
                buildExpenseNote(trimmedNotes, prodName, quantity, unit)
            }
            Expense(
                id = expenseId,
                date = dateStr,
                category = category,
                amount = lossValue,
                note = expenseNote,
                isRecurring = false,
                billPhotoUri = "",
                stockMovementId = stockMovementId,
                subReason = reasonType.enLabel,
                productId = product.id,
                productName = prodName,
                quantity = quantity,
                unitType = unit,
                stockOutNotes = trimmedNotes,
                needsSync = false
            )
        } else {
            null
        }

        val updatedProduct = product.copy(
            currentStock = newStock,
            needsSync = false
        )

        return StockOutPlan(
            updatedProduct = updatedProduct,
            stockOutEntry = entry,
            linkedExpense = linkedExpense
        )
    }
}
