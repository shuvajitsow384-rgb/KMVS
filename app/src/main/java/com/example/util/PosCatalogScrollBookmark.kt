package com.example.util

/**
 * Session-scoped bookmark for the POS product catalog scroll position and
 * collapsible tools header offset. Stored outside the screen composable so
 * cart mutations, recompositions, and bottom-tab switches preserve the user's
 * exact place in the catalog.
 */
data class PosCatalogScrollBookmark(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
    val headerOffsetPx: Float = 0f,
    val lastAppliedCategory: String = DEFAULT_CATEGORY,
    val lastAppliedSearchQuery: String = ""
) {
    companion object {
        const val DEFAULT_CATEGORY = "All Items"
    }
}

data class PosCatalogScrollTransition(
    val shouldScrollToTop: Boolean,
    val shouldResetHeader: Boolean,
    val updatedBookmark: PosCatalogScrollBookmark
)

object PosCatalogScrollPolicy {
    const val SHORT_RESULTS_HEADER_EXPAND_THRESHOLD = 5

    /**
     * Evaluates whether the POS catalog should reset its scroll position or expand
     * its collapsible header. Resets happen ONLY when the user genuinely changes
     * the category or search query (never on recomposition, cart edits, or tab
     * switch return), or expands a collapsed header if filtered results are short.
     */
    fun evaluateTransition(
        bookmark: PosCatalogScrollBookmark,
        selectedCategory: String,
        searchQuery: String,
        filteredCount: Int
    ): PosCatalogScrollTransition {
        val categoryChanged = selectedCategory != bookmark.lastAppliedCategory
        val searchChanged = searchQuery != bookmark.lastAppliedSearchQuery
        val shouldScrollToTop = categoryChanged || searchChanged
        val shouldResetHeader = categoryChanged ||
            (searchChanged && (searchQuery.isBlank() || filteredCount <= SHORT_RESULTS_HEADER_EXPAND_THRESHOLD)) ||
            (filteredCount in 1..SHORT_RESULTS_HEADER_EXPAND_THRESHOLD && bookmark.headerOffsetPx < 0f)

        val updatedBookmark = bookmark.copy(
            firstVisibleItemIndex = if (shouldScrollToTop) 0 else bookmark.firstVisibleItemIndex,
            firstVisibleItemScrollOffset = if (shouldScrollToTop) 0 else bookmark.firstVisibleItemScrollOffset,
            headerOffsetPx = if (shouldResetHeader) 0f else bookmark.headerOffsetPx,
            lastAppliedCategory = selectedCategory,
            lastAppliedSearchQuery = searchQuery
        )

        return PosCatalogScrollTransition(
            shouldScrollToTop = shouldScrollToTop,
            shouldResetHeader = shouldResetHeader,
            updatedBookmark = updatedBookmark
        )
    }

    fun clampFirstVisibleIndex(savedIndex: Int, itemCount: Int): Int {
        if (itemCount <= 0 || savedIndex <= 0) return 0
        return savedIndex.coerceAtMost(itemCount - 1)
    }

    fun clampScrollOffset(savedOffset: Int, clampedIndex: Int, savedIndex: Int): Int {
        if (clampedIndex != savedIndex || savedOffset <= 0) return 0
        return savedOffset
    }

    /**
     * Clamps the collapsible header offset without erasing a saved negative offset
     * before the header's first measurement pass (`maxHeightPx <= 0f`).
     */
    fun clampHeaderOffset(offsetPx: Float, maxHeightPx: Float): Float {
        return if (maxHeightPx > 0f) {
            offsetPx.coerceIn(-maxHeightPx, 0f)
        } else {
            offsetPx.coerceAtMost(0f)
        }
    }
}
