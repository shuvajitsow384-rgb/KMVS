package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PosCatalogScrollPolicyTest {

    @Test
    fun unchangedCategoryAndSearch_preservesScrollAndCollapsedHeader() {
        val bookmark = PosCatalogScrollBookmark(
            firstVisibleItemIndex = 18,
            firstVisibleItemScrollOffset = 142,
            headerOffsetPx = -196f,
            lastAppliedCategory = "All Items",
            lastAppliedSearchQuery = ""
        )

        val transition = PosCatalogScrollPolicy.evaluateTransition(
            bookmark = bookmark,
            selectedCategory = "All Items",
            searchQuery = "",
            filteredCount = 120
        )

        assertFalse(transition.shouldScrollToTop)
        assertFalse(transition.shouldResetHeader)
        assertEquals(bookmark, transition.updatedBookmark)
    }

    @Test
    fun categoryChange_scrollsToTopAndExpandsHeader() {
        val bookmark = PosCatalogScrollBookmark(
            firstVisibleItemIndex = 24,
            firstVisibleItemScrollOffset = 80,
            headerOffsetPx = -210f,
            lastAppliedCategory = "All Items",
            lastAppliedSearchQuery = ""
        )

        val transition = PosCatalogScrollPolicy.evaluateTransition(
            bookmark = bookmark,
            selectedCategory = "Personal Care",
            searchQuery = "",
            filteredCount = 30
        )

        assertTrue(transition.shouldScrollToTop)
        assertTrue(transition.shouldResetHeader)
        assertEquals(0, transition.updatedBookmark.firstVisibleItemIndex)
        assertEquals(0, transition.updatedBookmark.firstVisibleItemScrollOffset)
        assertEquals(0f, transition.updatedBookmark.headerOffsetPx, 0.001f)
        assertEquals("Personal Care", transition.updatedBookmark.lastAppliedCategory)
    }

    @Test
    fun searchChangeWithManyResults_scrollsToTopButKeepsCollapsedHeader() {
        val bookmark = PosCatalogScrollBookmark(
            firstVisibleItemIndex = 12,
            firstVisibleItemScrollOffset = 50,
            headerOffsetPx = -180f,
            lastAppliedCategory = "All Items",
            lastAppliedSearchQuery = ""
        )

        val transition = PosCatalogScrollPolicy.evaluateTransition(
            bookmark = bookmark,
            selectedCategory = "All Items",
            searchQuery = "oil",
            filteredCount = 14
        )

        assertTrue(transition.shouldScrollToTop)
        assertFalse(transition.shouldResetHeader)
        assertEquals(0, transition.updatedBookmark.firstVisibleItemIndex)
        assertEquals(0, transition.updatedBookmark.firstVisibleItemScrollOffset)
        assertEquals(-180f, transition.updatedBookmark.headerOffsetPx, 0.001f)
        assertEquals("oil", transition.updatedBookmark.lastAppliedSearchQuery)
    }

    @Test
    fun searchClearedOrShortResults_expandsCollapsedHeader() {
        val collapsedSearching = PosCatalogScrollBookmark(
            firstVisibleItemIndex = 5,
            firstVisibleItemScrollOffset = 20,
            headerOffsetPx = -160f,
            lastAppliedCategory = "All Items",
            lastAppliedSearchQuery = "oil"
        )

        val cleared = PosCatalogScrollPolicy.evaluateTransition(
            bookmark = collapsedSearching,
            selectedCategory = "All Items",
            searchQuery = "",
            filteredCount = 80
        )
        assertTrue(cleared.shouldScrollToTop)
        assertTrue(cleared.shouldResetHeader)
        assertEquals(0f, cleared.updatedBookmark.headerOffsetPx, 0.001f)

        val shortUnchanged = PosCatalogScrollPolicy.evaluateTransition(
            bookmark = collapsedSearching,
            selectedCategory = "All Items",
            searchQuery = "oil",
            filteredCount = 3
        )
        assertFalse(shortUnchanged.shouldScrollToTop)
        assertTrue(shortUnchanged.shouldResetHeader)
        assertEquals(0f, shortUnchanged.updatedBookmark.headerOffsetPx, 0.001f)
    }

    @Test
    fun transientEmptyCatalog_doesNotExpandCollapsedHeader() {
        val bookmark = PosCatalogScrollBookmark(
            firstVisibleItemIndex = 15,
            firstVisibleItemScrollOffset = 90,
            headerOffsetPx = -180f,
            lastAppliedCategory = "All Items",
            lastAppliedSearchQuery = ""
        )

        val transition = PosCatalogScrollPolicy.evaluateTransition(
            bookmark = bookmark,
            selectedCategory = "All Items",
            searchQuery = "",
            filteredCount = 0
        )

        assertFalse(transition.shouldScrollToTop)
        assertFalse(transition.shouldResetHeader)
        assertEquals(-180f, transition.updatedBookmark.headerOffsetPx, 0.001f)
    }

    @Test
    fun clampHelpers_handleShrinkingListAndUnmeasuredHeader() {
        assertEquals(0, PosCatalogScrollPolicy.clampFirstVisibleIndex(10, 0))
        assertEquals(4, PosCatalogScrollPolicy.clampFirstVisibleIndex(10, 5))
        assertEquals(0, PosCatalogScrollPolicy.clampScrollOffset(120, clampedIndex = 4, savedIndex = 10))
        assertEquals(120, PosCatalogScrollPolicy.clampScrollOffset(120, clampedIndex = 4, savedIndex = 4))
        assertEquals(-175f, PosCatalogScrollPolicy.clampHeaderOffset(-175f, maxHeightPx = 0f), 0.001f)
        assertEquals(-120f, PosCatalogScrollPolicy.clampHeaderOffset(-175f, maxHeightPx = 120f), 0.001f)
        assertEquals(0f, PosCatalogScrollPolicy.clampHeaderOffset(25f, maxHeightPx = 120f), 0.001f)
    }
}
