package com.example.util

import com.example.data.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryPolicyTest {

    private fun testProduct(id: String, name: String, category: String) = Product(
        id = id,
        nameEn = name,
        category = category,
        sellingPrice = 20.0
    )

    @Test
    fun `resolveAvailableCategories uses defaults plus product categories when not customized`() {
        val products = listOf(
            testProduct("1", "Tea", "Beverages"),
            testProduct("2", "Cake", "Bakery")
        )
        val resolved = CategoryPolicy.resolveAvailableCategories(
            configuredCategories = emptyList(),
            categoriesCustomized = false,
            products = products
        )
        assertTrue(resolved.containsAll(CategoryPolicy.DEFAULT_CATEGORIES))
        assertTrue(resolved.contains("Bakery"))
        assertEquals(1, resolved.count { it.equals("Beverages", ignoreCase = true) })
    }

    @Test
    fun `resolveAvailableCategories omits deleted defaults when customized is true`() {
        val products = listOf(testProduct("1", "Rice", "Staples"))
        val resolved = CategoryPolicy.resolveAvailableCategories(
            configuredCategories = listOf("Staples", "Dairy", "Fresh Produce"),
            categoriesCustomized = true,
            products = products
        )
        assertEquals(listOf("Staples", "Dairy", "Fresh Produce"), resolved)
        assertFalse(resolved.contains("Tobacco"))
        assertFalse(resolved.contains("Stationery"))
    }

    @Test
    fun `validateNewCategory blocks empty, too long, reserved, and case-insensitive duplicates`() {
        val existing = listOf("Staples", "Dairy")

        assertTrue(CategoryPolicy.validateNewCategory("   ", existing) is CategoryValidationResult.Empty)
        assertTrue(
            CategoryPolicy.validateNewCategory("A".repeat(CategoryPolicy.MAX_CATEGORY_NAME_LENGTH + 1), existing)
                is CategoryValidationResult.TooLong
        )
        assertTrue(CategoryPolicy.validateNewCategory("all items", existing) is CategoryValidationResult.Reserved)

        val dup = CategoryPolicy.validateNewCategory("  dairy ", existing)
        assertTrue(dup is CategoryValidationResult.Duplicate)
        assertEquals("Dairy", (dup as CategoryValidationResult.Duplicate).existingName)

        val valid = CategoryPolicy.validateNewCategory("  Frozen   Foods ", existing)
        assertEquals(CategoryValidationResult.Valid("Frozen Foods"), valid)
    }

    @Test
    fun `validateRenameCategory allows casing change of same category and blocks collisions`() {
        val existing = listOf("beverage", "Snacks", "Dairy")

        val casingChange = CategoryPolicy.validateRenameCategory("beverage", "Beverage", existing)
        assertEquals(CategoryValidationResult.Valid("Beverage"), casingChange)

        val collision = CategoryPolicy.validateRenameCategory("beverage", "snacks", existing)
        assertTrue(collision is CategoryValidationResult.Duplicate)
        assertEquals("Snacks", (collision as CategoryValidationResult.Duplicate).existingName)

        val unchanged = CategoryPolicy.validateRenameCategory("Snacks", "Snacks", existing)
        assertTrue(unchanged is CategoryValidationResult.Duplicate)
    }

    @Test
    fun `applyRenameCategory preserves order and replaces case-insensitively`() {
        val updated = CategoryPolicy.applyRenameCategory(
            current = listOf("Staples", "Beverages", "Dairy"),
            oldName = "beverages",
            newName = "Drinks & Tea"
        )
        assertEquals(listOf("Staples", "Drinks & Tea", "Dairy"), updated)
    }

    @Test
    fun `applyDeleteCategory removes target and ensures replacement exists when provided`() {
        val afterEmptyDelete = CategoryPolicy.applyDeleteCategory(
            current = listOf("Staples", "Tobacco", "Dairy"),
            targetName = "Tobacco",
            replacementName = null
        )
        assertEquals(listOf("Staples", "Dairy"), afterEmptyDelete)

        val afterReassignDelete = CategoryPolicy.applyDeleteCategory(
            current = listOf("Staples", "Tobacco"),
            targetName = "Tobacco",
            replacementName = "Other"
        )
        assertEquals(listOf("Staples", "Other"), afterReassignDelete)
    }

    @Test
    fun `applyRestoreDefaults brings back missing standard categories without removing custom ones`() {
        val restored = CategoryPolicy.applyRestoreDefaults(listOf("Fresh Produce", "Dairy"))
        assertTrue(restored.containsAll(CategoryPolicy.DEFAULT_CATEGORIES))
        assertTrue(restored.contains("Fresh Produce"))
        assertEquals(1, restored.count { it.equals("Dairy", ignoreCase = true) })
    }

    @Test
    fun `findAffectedProductsForCategory matches normalized case-insensitive categories`() {
        val products = listOf(
            testProduct("1", "Cigarette", "  tobacco "),
            testProduct("2", "Matchbox", "Tobacco"),
            testProduct("3", "Milk", "Dairy")
        )
        val affected = CategoryPolicy.findAffectedProductsForCategory(products, "Tobacco")
        assertEquals(listOf("1", "2"), affected.map { it.id })
    }

    @Test
    fun `buildReplacementOptions excludes target and appends Other fallback when missing`() {
        val options = CategoryPolicy.buildReplacementOptions(
            categories = listOf("Staples", "Tobacco"),
            excludingCategory = "Tobacco"
        )
        assertEquals(listOf("Staples", "Other"), options)
    }
}
