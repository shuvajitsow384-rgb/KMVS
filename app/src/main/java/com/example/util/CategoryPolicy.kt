package com.example.util

import com.example.data.model.Product
import java.util.Locale

data class CategoryRenameResult(
    val oldName: String,
    val newName: String,
    val updatedProductsCount: Int,
    val cloudSynced: Boolean
)

data class CategoryDeleteResult(
    val deletedName: String,
    val replacementName: String?,
    val reassignedProductsCount: Int,
    val cloudSynced: Boolean
)

sealed class CategoryValidationResult {
    data class Valid(val normalizedName: String) : CategoryValidationResult()
    object Empty : CategoryValidationResult()
    object TooLong : CategoryValidationResult()
    object Reserved : CategoryValidationResult()
    data class Duplicate(val existingName: String) : CategoryValidationResult()
}

/**
 * Pure Kotlin policy & validation rules for store-wide product category management.
 */
object CategoryPolicy {

    val DEFAULT_CATEGORIES: List<String> = ProductFormValidator.PREDEFINED_CATEGORIES
    const val MAX_CATEGORY_NAME_LENGTH = 40
    const val RESERVED_ALL_ITEMS = "All Items"

    fun normalizeCategoryName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ")

    fun deduplicateCaseInsensitive(categories: Iterable<String>): List<String> {
        val seen = HashSet<String>()
        val result = ArrayList<String>()
        for (raw in categories) {
            val clean = normalizeCategoryName(raw)
            if (clean.isEmpty() || clean.equals(RESERVED_ALL_ITEMS, ignoreCase = true)) continue
            val key = clean.lowercase(Locale.ROOT)
            if (seen.add(key)) {
                result.add(clean)
            }
        }
        return result
    }

    /**
     * Resolves the effective category list for dropdowns and filters:
     * - When [categoriesCustomized] is false, starts from [DEFAULT_CATEGORIES].
     * - When [categoriesCustomized] is true, starts strictly from [configuredCategories] so
     *   deleted default categories never silently reappear.
     * - Any non-blank category still assigned to an existing product is appended if absent.
     */
    fun resolveAvailableCategories(
        configuredCategories: List<String>,
        categoriesCustomized: Boolean,
        products: List<Product>
    ): List<String> {
        val base = if (categoriesCustomized) {
            deduplicateCaseInsensitive(configuredCategories)
        } else {
            deduplicateCaseInsensitive(DEFAULT_CATEGORIES + configuredCategories)
        }
        val productCategories = products.mapNotNull { product ->
            normalizeCategoryName(product.category).takeIf { it.isNotEmpty() }
        }
        val merged = deduplicateCaseInsensitive(base + productCategories)
        return if (merged.isEmpty()) {
            if (categoriesCustomized) listOf("Other") else DEFAULT_CATEGORIES
        } else {
            merged
        }
    }

    fun validateNewCategory(
        rawName: String,
        existingCategories: List<String>
    ): CategoryValidationResult {
        val clean = normalizeCategoryName(rawName)
        if (clean.isEmpty()) return CategoryValidationResult.Empty
        if (clean.length > MAX_CATEGORY_NAME_LENGTH) return CategoryValidationResult.TooLong
        if (clean.equals(RESERVED_ALL_ITEMS, ignoreCase = true)) return CategoryValidationResult.Reserved
        val existingMatch = existingCategories.firstOrNull {
            normalizeCategoryName(it).equals(clean, ignoreCase = true)
        }
        if (existingMatch != null) return CategoryValidationResult.Duplicate(existingMatch)
        return CategoryValidationResult.Valid(clean)
    }

    fun validateRenameCategory(
        oldName: String,
        rawNewName: String,
        existingCategories: List<String>
    ): CategoryValidationResult {
        val cleanOld = normalizeCategoryName(oldName)
        val cleanNew = normalizeCategoryName(rawNewName)
        if (cleanNew.isEmpty()) return CategoryValidationResult.Empty
        if (cleanNew.length > MAX_CATEGORY_NAME_LENGTH) return CategoryValidationResult.TooLong
        if (cleanNew.equals(RESERVED_ALL_ITEMS, ignoreCase = true)) return CategoryValidationResult.Reserved
        if (cleanNew == cleanOld) return CategoryValidationResult.Duplicate(cleanOld)

        val duplicateOther = existingCategories.firstOrNull { candidate ->
            val cleanCandidate = normalizeCategoryName(candidate)
            !cleanCandidate.equals(cleanOld, ignoreCase = true) &&
                cleanCandidate.equals(cleanNew, ignoreCase = true)
        }
        if (duplicateOther != null) return CategoryValidationResult.Duplicate(duplicateOther)
        return CategoryValidationResult.Valid(cleanNew)
    }

    fun applyAddCategory(
        current: List<String>,
        rawNewName: String
    ): List<String> {
        val clean = normalizeCategoryName(rawNewName)
        if (clean.isEmpty() || clean.equals(RESERVED_ALL_ITEMS, ignoreCase = true)) {
            return deduplicateCaseInsensitive(current)
        }
        return deduplicateCaseInsensitive(current + clean)
    }

    fun applyRenameCategory(
        current: List<String>,
        oldName: String,
        newName: String
    ): List<String> {
        val cleanOld = normalizeCategoryName(oldName)
        val cleanNew = normalizeCategoryName(newName)
        if (cleanNew.isEmpty()) return deduplicateCaseInsensitive(current)

        var replaced = false
        val mapped = current.map { entry ->
            val cleanEntry = normalizeCategoryName(entry)
            if (cleanEntry.equals(cleanOld, ignoreCase = true)) {
                replaced = true
                cleanNew
            } else {
                cleanEntry
            }
        }
        return deduplicateCaseInsensitive(if (replaced) mapped else mapped + cleanNew)
    }

    fun applyDeleteCategory(
        current: List<String>,
        targetName: String,
        replacementName: String?
    ): List<String> {
        val cleanTarget = normalizeCategoryName(targetName)
        val remaining = deduplicateCaseInsensitive(
            current.filterNot { normalizeCategoryName(it).equals(cleanTarget, ignoreCase = true) }
        )
        val cleanReplacement = replacementName?.let { normalizeCategoryName(it) }
            ?.takeIf { it.isNotEmpty() && !it.equals(cleanTarget, ignoreCase = true) }
        return if (cleanReplacement != null) {
            deduplicateCaseInsensitive(remaining + cleanReplacement)
        } else {
            remaining
        }
    }

    fun applyRestoreDefaults(current: List<String>): List<String> =
        deduplicateCaseInsensitive(DEFAULT_CATEGORIES + current)

    fun findAffectedProductsForCategory(
        products: List<Product>,
        targetCategory: String
    ): List<Product> {
        val cleanTarget = normalizeCategoryName(targetCategory)
        if (cleanTarget.isEmpty()) return emptyList()
        return products.filter {
            normalizeCategoryName(it.category).equals(cleanTarget, ignoreCase = true)
        }
    }

    fun buildReplacementOptions(
        categories: List<String>,
        excludingCategory: String
    ): List<String> {
        val cleanExcluded = normalizeCategoryName(excludingCategory)
        val remaining = deduplicateCaseInsensitive(
            categories.filterNot { normalizeCategoryName(it).equals(cleanExcluded, ignoreCase = true) }
        )
        val hasOther = remaining.any { it.equals("Other", ignoreCase = true) }
        return if (!hasOther && !cleanExcluded.equals("Other", ignoreCase = true)) {
            remaining + "Other"
        } else {
            remaining
        }
    }
}
