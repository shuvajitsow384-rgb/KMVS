package com.example

import com.example.util.BengaliTransliterator
import com.example.util.ProductFormValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BengaliTransliteratorTest {

    @Test
    fun `suggestBengaliName translates common grocery items and brand plus size combos`() {
        assertEquals("টাটা লবণ (1 কেজি)", BengaliTransliterator.suggestBengaliName("Tata Salt (1kg)"))
        assertEquals("সরিষার তেল 1 লিটার", BengaliTransliterator.suggestBengaliName("Mustard Oil 1L"))
        assertEquals("পার্লে-জি 100 গ্রাম", BengaliTransliterator.suggestBengaliName("Parle-G 100g"))
        assertEquals("লাক্স বিউটি সাবান 100 গ্রাম", BengaliTransliterator.suggestBengaliName("Lux Beauty Soap 100g"))
    }

    @Test
    fun `suggestBengaliName handles blank input and phonetic fallback for unknown words`() {
        assertEquals("", BengaliTransliterator.suggestBengaliName("   "))
        val unknown = BengaliTransliterator.suggestBengaliName("Kiran Shakti")
        assertTrue("Expected Bengali script output, got '$unknown'", unknown.any { it in '\u0980'..'\u09FF' })
        assertTrue(unknown.contains(" "))
    }

    @Test
    fun `resolveAutoBengaliName never overwrites a user-typed Bengali name`() {
        val preserved = ProductFormValidator.resolveAutoBengaliName(
            englishName = "Tata Salt",
            currentBengaliName = "কাস্টম নুন",
            userEditedBengali = true
        )
        assertEquals("কাস্টম নুন", preserved)

        // When user has not manually edited, Auto suggests freely
        val suggested = ProductFormValidator.resolveAutoBengaliName(
            englishName = "Tata Salt",
            currentBengaliName = "",
            userEditedBengali = false
        )
        assertEquals("টাটা লবণ", suggested)

        // If user previously typed and then cleared the field, Auto works again
        val resuggested = ProductFormValidator.resolveAutoBengaliName(
            englishName = "Mustard Oil",
            currentBengaliName = "",
            userEditedBengali = true
        )
        assertEquals("সরিষার তেল", resuggested)
    }
}
