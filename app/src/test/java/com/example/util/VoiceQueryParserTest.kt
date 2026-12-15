package com.example.util

import com.example.data.model.Product
import com.example.ui.components.formatVoiceLineQuantity
import com.example.ui.model.CartItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceQueryParserTest {

    private val sugar = Product(
        id = "p-sugar",
        nameEn = "Sugar",
        nameBn = "চিনি",
        category = "Grocery",
        unitType = "kg",
        sellingPrice = 48.0,
        currentStock = 25.0
    )

    private val potato = Product(
        id = "p-potato",
        nameEn = "Potato",
        nameBn = "আলু",
        category = "Vegetables",
        unitType = "kg",
        sellingPrice = 30.0,
        currentStock = 40.0
    )

    private val milk = Product(
        id = "p-milk",
        nameEn = "Fresh Milk",
        nameBn = "দুধ",
        category = "Dairy",
        unitType = "L",
        sellingPrice = 60.0,
        currentStock = 12.0
    )

    private val eggs = Product(
        id = "p-eggs",
        nameEn = "Eggs",
        nameBn = "ডিম",
        category = "Dairy",
        unitType = "piece",
        sellingPrice = 7.0,
        currentStock = 120.0
    )

    private val soap = Product(
        id = "p-soap",
        nameEn = "Bath Soap",
        nameBn = "সাবান",
        category = "Personal Care",
        unitType = "piece",
        sellingPrice = 15.0,
        currentStock = 30.0
    )

    private val mustardOil = Product(
        id = "p-mustard-oil",
        nameEn = "Mustard Oil",
        nameBn = "সরিষার তেল",
        category = "Grocery",
        unitType = "L",
        sellingPrice = 160.0,
        currentStock = 18.0
    )

    private val biscuit = Product(
        id = "p-biscuit",
        nameEn = "Marie Biscuit",
        nameBn = "বিস্কুট",
        category = "Snacks",
        unitType = "packet",
        sellingPrice = 10.0,
        currentStock = 50.0
    )

    private val deletedTea = Product(
        id = "p-tea-del",
        nameEn = "Sugar Free Tea",
        nameBn = "চা",
        unitType = "packet",
        sellingPrice = 90.0,
        currentStock = 10.0,
        isDeleted = true
    )

    private val posto = Product(
        id = "p-posto",
        nameEn = "Posto",
        nameBn = "পোস্ত",
        category = "Spices",
        unitType = "kg",
        sellingPrice = 1600.0,
        currentStock = 5.0
    )

    private val fullCatalog = listOf(sugar, potato, milk, eggs, soap, mustardOil, biscuit, posto, deletedTea)

    @Test
    fun normalizeDigits_convertsBengaliNumeralsToAscii() {
        assertEquals("2 কেজি চিনি 500 গ্রাম", VoiceQueryParser.normalizeDigits("২ কেজি চিনি ৫০০ গ্রাম"))
    }

    @Test
    fun parse_extractsQuantityUnitsAndProductAcrossBengaliAndEnglish() {
        val bnOrder = VoiceQueryParser.parse("২ কেজি চিনি দিন")
        assertEquals(2.0, bnOrder.quantity, 0.001)
        assertEquals("kg", bnOrder.unitHint)
        assertEquals("চিনি", bnOrder.productQuery)

        val halfKgOrder = VoiceQueryParser.parse("হাফ কেজি আলু দাও")
        assertEquals(0.5, halfKgOrder.quantity, 0.001)
        assertEquals("kg", halfKgOrder.unitHint)
        assertEquals("আলু", halfKgOrder.productQuery)

        val oneAndHalfLitre = VoiceQueryParser.parse("দেড় লিটার দুধ")
        assertEquals(1.5, oneAndHalfLitre.quantity, 0.001)
        assertEquals("l", oneAndHalfLitre.unitHint)
        assertEquals("দুধ", oneAndHalfLitre.productQuery)

        val attachedGrams = VoiceQueryParser.parse("500gm sugar please")
        assertEquals(500.0, attachedGrams.quantity, 0.001)
        assertEquals("gm", attachedGrams.unitHint)
        assertEquals("sugar", attachedGrams.productQuery)

        val dozenOrder = VoiceQueryParser.parse("১ ডজন ডিম")
        assertEquals(12.0, dozenOrder.quantity, 0.001)
        assertEquals("piece", dozenOrder.unitHint)
        assertEquals("ডিম", dozenOrder.productQuery)
    }

    @Test
    fun resolveSuggestedQtyAndUnit_convertsGramsAndMlToPrimaryUnit() {
        val (kgQty, kgUnit) = VoiceQueryParser.resolveSuggestedQtyAndUnit(500.0, "gm", sugar)
        assertEquals(0.5, kgQty, 0.001)
        assertEquals("kg", kgUnit)

        val (lQty, lUnit) = VoiceQueryParser.resolveSuggestedQtyAndUnit(500.0, "ml", milk)
        assertEquals(0.5, lQty, 0.001)
        assertEquals("L", lUnit)
    }

    @Test
    fun rankMatches_resolvesExactTransliteratedFuzzyAndExcludesDeleted() {
        val bnMatches = VoiceQueryParser.rankMatches("২ কেজি চিনি দিন", fullCatalog)
        assertTrue(bnMatches.isNotEmpty())
        assertEquals("p-sugar", bnMatches.first().product.id)
        assertEquals(2.0, bnMatches.first().suggestedQty, 0.001)
        assertEquals("kg", bnMatches.first().suggestedUnit)

        val enGramMatches = VoiceQueryParser.rankMatches("500gm sugar", fullCatalog)
        assertEquals("p-sugar", enGramMatches.first().product.id)
        assertEquals(0.5, enGramMatches.first().suggestedQty, 0.001)
        assertEquals("kg", enGramMatches.first().suggestedUnit)
        assertTrue(enGramMatches.none { it.product.id == "p-tea-del" })

        val fuzzyMatches = VoiceQueryParser.rankMatches("1 kg poteto", fullCatalog)
        assertTrue(fuzzyMatches.isNotEmpty())
        assertEquals("p-potato", fuzzyMatches.first().product.id)
    }

    @Test
    fun buildStagedLines_splitsMultiItemBengaliAndEnglishSentences() {
        val bnLines = VoiceQueryParser.buildStagedLines(
            "২ কেজি আলু, ৫০ টাকার চিনি আর ১ পিস সাবান",
            fullCatalog
        )
        assertEquals(3, bnLines.size)
        assertEquals("p-potato", bnLines[0].selectedMatch?.product?.id)
        assertEquals(2.0, bnLines[0].quantity, 0.001)

        assertEquals("p-sugar", bnLines[1].selectedMatch?.product?.id)
        assertEquals(50.0, bnLines[1].targetRupeeAmount ?: 0.0, 0.001)
        assertEquals(50.0, bnLines[1].exactSubtotalOverride ?: 0.0, 0.001)
        assertEquals(50.0 / 48.0, bnLines[1].quantity, 0.001)

        assertEquals("p-soap", bnLines[2].selectedMatch?.product?.id)
        assertEquals(1.0, bnLines[2].quantity, 0.001)

        val unpunctuatedEn = VoiceQueryParser.buildStagedLines(
            "2 kg potato 50 takar sugar 1 piece soap",
            fullCatalog
        )
        assertEquals(3, unpunctuatedEn.size)
        assertEquals("p-potato", unpunctuatedEn[0].selectedMatch?.product?.id)
        assertEquals("p-sugar", unpunctuatedEn[1].selectedMatch?.product?.id)
        assertEquals("p-soap", unpunctuatedEn[2].selectedMatch?.product?.id)
    }

    @Test
    fun rupeeAmountOrders_handleLooseAndDiscreteUnitsAccurately() {
        val looseLines = VoiceQueryParser.buildStagedLines("৫০ টাকার চিনি", fullCatalog)
        assertEquals(1, looseLines.size)
        val sugarLine = looseLines.first()
        assertEquals("p-sugar", sugarLine.selectedMatch?.product?.id)
        assertEquals(50.0, sugarLine.targetRupeeAmount ?: 0.0, 0.001)
        assertEquals(50.0, sugarLine.exactSubtotalOverride ?: 0.0, 0.001)
        assertEquals(50.0, sugarLine.estimatedTotal, 0.001)
        assertEquals(50.0 / 48.0, sugarLine.quantity, 0.0005)

        val discreteLines = VoiceQueryParser.buildStagedLines("20 rupees soap", fullCatalog)
        assertEquals(1, discreteLines.size)
        val soapLine = discreteLines.first()
        assertEquals("p-soap", soapLine.selectedMatch?.product?.id)
        assertEquals(1.0, soapLine.quantity, 0.001)
        assertNull(soapLine.exactSubtotalOverride)
        assertEquals(15.0, soapLine.estimatedTotal, 0.001)
    }

    @Test
    fun banglishAndPhoneticSynonyms_matchGroceryCatalogCleanly() {
        val oilLines = VoiceQueryParser.buildStagedLines("500ml shorshe tel", fullCatalog)
        assertEquals("p-mustard-oil", oilLines.firstOrNull()?.selectedMatch?.product?.id)
        assertEquals(0.5, oilLines.first().quantity, 0.001)

        val sugarLines = VoiceQueryParser.buildStagedLines("1 kg cheeni", fullCatalog)
        assertEquals("p-sugar", sugarLines.firstOrNull()?.selectedMatch?.product?.id)

        val biscuitLines = VoiceQueryParser.buildStagedLines("2 packet biskut", fullCatalog)
        assertEquals("p-biscuit", biscuitLines.firstOrNull()?.selectedMatch?.product?.id)
        assertEquals(2.0, biscuitLines.first().quantity, 0.001)
    }

    @Test
    fun resolveBestHypotheses_prefersCatalogMatchingAlternateCandidate() {
        val (chosenText, lines) = VoiceQueryParser.resolveBestHypotheses(
            candidates = listOf("2 kg xqzz", "2 kg chini"),
            products = fullCatalog
        )
        assertEquals("2 kg chini", chosenText)
        assertEquals(1, lines.size)
        assertEquals("p-sugar", lines.first().selectedMatch?.product?.id)
        assertEquals(VoiceMatchConfidence.HIGH, lines.first().confidence)
    }

    @Test
    fun commitAndUndoVoiceCartBatch_restoresMergedAndRemovesNewLines() {
        val cart = mutableListOf<CartItem>()
        PosCartLogic.addOrMergeItem(
            cartItems = cart,
            product = potato,
            unitType = "kg",
            quantity = 1.0,
            isGlobalWholesaleMode = false
        )
        assertEquals(1, cart.size)
        assertEquals(1.0, cart.first().quantity, 0.001)

        val staged = VoiceQueryParser.buildStagedLines("2 kg potato and 50 takar sugar", fullCatalog)
        val batch = VoiceQueryParser.commitStagedLinesToCart(
            cartItems = cart,
            lines = staged,
            isGlobalWholesaleMode = false,
            isBn = false
        )
        assertNotNull(batch)
        assertEquals(2, batch!!.addedCount)
        assertEquals(2, cart.size)

        val mergedPotato = cart.first { it.product.id == "p-potato" }
        assertEquals(3.0, mergedPotato.quantity, 0.001)

        val addedSugar = cart.first { it.product.id == "p-sugar" }
        assertEquals(50.0, addedSugar.subtotal, 0.001)
        assertEquals(50.0, addedSugar.exactSubtotal ?: 0.0, 0.001)

        val reverted = VoiceQueryParser.undoVoiceCartBatch(cart, batch)
        assertEquals(2, reverted)
        assertEquals(1, cart.size)
        assertEquals("p-potato", cart.first().product.id)
        assertEquals(1.0, cart.first().quantity, 0.001)
    }

    @Test
    fun rupeeAmountOrders_productBeforeAmountAndBengaliNumberWords_computeExactQuantityAndEstimate() {
        // Exact user example: "পোস্ত কুড়ি টাকার" at ₹1600/kg -> 0.0125 kg, Est ₹20
        val postoDecomposed = VoiceQueryParser.buildStagedLines("পোস্ত কু\u09A1\u09BCি টাকার", fullCatalog)
        assertEquals(1, postoDecomposed.size)
        val line1 = postoDecomposed.first()
        assertEquals("p-posto", line1.selectedMatch?.product?.id)
        assertEquals(20.0, line1.targetRupeeAmount ?: 0.0, 0.001)
        assertEquals(0.0125, line1.quantity, 0.00001)
        assertEquals("kg", line1.unitType)
        assertEquals(20.0, line1.estimatedTotal, 0.001)
        assertEquals(20.0, line1.exactSubtotalOverride ?: 0.0, 0.001)
        assertEquals("0.0125 kg", formatVoiceLineQuantity(line1))

        // Precomposed Bengali ড় (U+09DC) from Android SpeechRecognizer
        val postoPrecomposed = VoiceQueryParser.buildStagedLines("পোস্ত কু\u09DCি টাকার দিন", fullCatalog)
        assertEquals(1, postoPrecomposed.size)
        assertEquals("p-posto", postoPrecomposed.first().selectedMatch?.product?.id)
        assertEquals(0.0125, postoPrecomposed.first().quantity, 0.00001)
        assertEquals(20.0, postoPrecomposed.first().estimatedTotal, 0.001)

        // পঞ্চাশ = 50 -> 50 / 1600 = 0.03125 kg, Est ₹50
        val postoFifty = VoiceQueryParser.buildStagedLines("পোস্ত পঞ্চাশ টাকার", fullCatalog)
        assertEquals(1, postoFifty.size)
        assertEquals("p-posto", postoFifty.first().selectedMatch?.product?.id)
        assertEquals(50.0 / 1600.0, postoFifty.first().quantity, 0.00001)
        assertEquals(50.0, postoFifty.first().estimatedTotal, 0.001)

        // একশো = 100 and multi-word এক শো = 100 -> 100 / 1600 = 0.0625 kg, Est ₹100
        val postoHundred = VoiceQueryParser.buildStagedLines("পোস্ত একশো টাকার", fullCatalog)
        assertEquals(1, postoHundred.size)
        assertEquals("p-posto", postoHundred.first().selectedMatch?.product?.id)
        assertEquals(0.0625, postoHundred.first().quantity, 0.00001)
        assertEquals(100.0, postoHundred.first().estimatedTotal, 0.001)

        val postoTwoWordHundred = VoiceQueryParser.buildStagedLines("পোস্ত এক শো টাকার", fullCatalog)
        assertEquals(1, postoTwoWordHundred.size)
        assertEquals("p-posto", postoTwoWordHundred.first().selectedMatch?.product?.id)
        assertEquals(0.0625, postoTwoWordHundred.first().quantity, 0.00001)
        assertEquals(100.0, postoTwoWordHundred.first().estimatedTotal, 0.001)

        // Banglish & English currency variants: takar / taka / rupees
        for (phrase in listOf("posto 20 takar", "posto 20 taka", "posto 20 rupees", "posto kuri takar", "পোস্ত, কুড়ি টাকার")) {
            val lines = VoiceQueryParser.buildStagedLines(phrase, fullCatalog)
            assertEquals("Expected 1 line for '$phrase'", 1, lines.size)
            assertEquals("Expected posto for '$phrase'", "p-posto", lines.first().selectedMatch?.product?.id)
            assertEquals("Expected 0.0125 kg for '$phrase'", 0.0125, lines.first().quantity, 0.00001)
            assertEquals("Expected ₹20 estimate for '$phrase'", 20.0, lines.first().estimatedTotal, 0.001)
        }

        // Multi-item unpunctuated product-before-amount order
        val multi = VoiceQueryParser.buildStagedLines("পোস্ত কুড়ি টাকার চিনি পঞ্চাশ টাকার", fullCatalog)
        assertEquals(2, multi.size)
        assertEquals("p-posto", multi[0].selectedMatch?.product?.id)
        assertEquals(0.0125, multi[0].quantity, 0.00001)
        assertEquals(20.0, multi[0].estimatedTotal, 0.001)
        assertEquals("p-sugar", multi[1].selectedMatch?.product?.id)
        assertEquals(50.0 / 48.0, multi[1].quantity, 0.0005)
        assertEquals(50.0, multi[1].estimatedTotal, 0.001)
    }
}
