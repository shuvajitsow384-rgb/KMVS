package com.example.util

import com.example.data.ai.VoiceAliasEntry
import com.example.data.ai.VoiceAliasStore
import com.example.data.model.Customer
import com.example.data.model.Product
import com.example.ui.model.CartItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceBillCommandParserTest {

    private val sampleProducts = listOf(
        Product(id = "p-alu", nameEn = "Potato", nameBn = "আলু", unitType = "kg", sellingPrice = 24.0, currentStock = 50.0),
        Product(id = "p-rice", nameEn = "Miniket Rice", nameBn = "মিনিকেট চাল", unitType = "kg", sellingPrice = 58.0, currentStock = 100.0),
        Product(id = "p-oil", nameEn = "Fortune Mustard Oil", nameBn = "সরিষার তেল", unitType = "l", sellingPrice = 165.0, currentStock = 20.0)
    )

    @Test
    fun `parses english bengali and banglish bill commands accurately`() {
        assertEquals(
            VoiceBillCommand.ApplyDiscount(10.0, true),
            VoiceBillCommandParser.parseSingleCommand("10% discount")
        )
        assertEquals(
            VoiceBillCommand.ApplyDiscount(20.0, false),
            VoiceBillCommandParser.parseSingleCommand("২০ টাকা ছাড়")
        )
        assertEquals(
            VoiceBillCommand.ApplyDiscount(0.0, false),
            VoiceBillCommandParser.parseSingleCommand("remove discount")
        )
        assertEquals(
            VoiceBillCommand.SetPaymentMode("UPI"),
            VoiceBillCommandParser.parseSingleCommand("payment UPI")
        )
        assertEquals(
            VoiceBillCommand.SetPaymentMode("CREDIT"),
            VoiceBillCommandParser.parseSingleCommand("খাতা করো")
        )
        assertEquals(
            VoiceBillCommand.SetPaymentMode("CASH"),
            VoiceBillCommandParser.parseSingleCommand("নগদ করো")
        )
        assertEquals(
            VoiceBillCommand.HoldBill,
            VoiceBillCommandParser.parseSingleCommand("বিল হোল্ড করো")
        )
        assertEquals(
            VoiceBillCommand.RequestClearBill,
            VoiceBillCommandParser.parseSingleCommand("clear bill")
        )
        assertEquals(
            VoiceBillCommand.OpenCheckout,
            VoiceBillCommandParser.parseSingleCommand("বিল দেখাও")
        )
        assertEquals(
            VoiceBillCommand.RemoveCartItem(itemQuery = "", removeLast = true),
            VoiceBillCommandParser.parseSingleCommand("remove last item")
        )
        assertEquals(
            VoiceBillCommand.RemoveCartItem(itemQuery = "আলু", removeLast = false),
            VoiceBillCommandParser.parseSingleCommand("আলু বাদ দাও")
        )
        assertEquals(
            VoiceBillCommand.UpdateCartItemQty(itemQuery = "rice", quantity = 3.0, unitHint = "kg"),
            VoiceBillCommandParser.parseSingleCommand("make rice 3 kg")
        )
        assertEquals(
            VoiceBillCommand.UpdateCartItemQty(itemQuery = "চাল", quantity = 3.0, unitHint = "কেজি"),
            VoiceBillCommandParser.parseSingleCommand("চাল ৩ কেজি করো")
        )
        assertEquals(
            VoiceBillCommand.SelectCustomer("Ramesh"),
            VoiceBillCommandParser.parseSingleCommand("customer Ramesh")
        )
    }

    @Test
    fun `splits mixed item and command utterance cleanly`() {
        val split = VoiceBillCommandParser.extractCommandsAndItems("2 kg potato and 10% discount and payment UPI")
        assertEquals(listOf("2 kg potato"), split.itemClauses)
        assertEquals(2, split.commands.size)
        assertEquals(VoiceBillCommand.ApplyDiscount(10.0, true), split.commands[0])
        assertEquals(VoiceBillCommand.SetPaymentMode("UPI"), split.commands[1])
    }

    @Test
    fun `learned alias ranks at top of voice matches with HIGH confidence`() {
        val aliasId = VoiceAliasStore.buildDeterministicAliasId("lal alu")!!
        val aliasMap = mapOf(
            aliasId to VoiceAliasEntry(
                id = aliasId,
                phraseNormalized = "lal alu",
                displayPhrase = "Lal Alu",
                productId = "p-alu",
                productName = "Potato",
                useCount = 3
            )
        )
        val lines = VoiceQueryParser.buildStagedLines(
            rawSpeech = "2 kg lal alu",
            products = sampleProducts,
            learnedAliases = aliasMap
        )
        assertEquals(1, lines.size)
        val top = lines.first().selectedMatch
        assertNotNull(top)
        assertEquals("p-alu", top?.product?.id)
        assertEquals("learned_alias", top?.matchedField)
        assertEquals(VoiceMatchConfidence.HIGH, lines.first().confidence)
    }

    @Test
    fun `voice alias deterministic id and payload match firestore rules schema`() {
        val idRegex = Regex("^[a-zA-Z0-9_-]{1,96}$")
        val enBuilt = VoiceAliasStore.buildCloudPayload(
            rawPhrase = "  Deshi Alu! ",
            productId = "p-alu",
            productName = "Potato",
            useCount = 2,
            updatedAtValue = "SERVER_TS"
        )
        assertNotNull(enBuilt)
        assertTrue(idRegex.matches(enBuilt!!.first))
        assertEquals("deshi alu", enBuilt.second[VoiceAliasStore.FIELD_PHRASE_NORMALIZED])
        assertEquals("Deshi Alu!", enBuilt.second[VoiceAliasStore.FIELD_DISPLAY_PHRASE])
        assertEquals("p-alu", enBuilt.second[VoiceAliasStore.FIELD_PRODUCT_ID])
        assertEquals(2, enBuilt.second[VoiceAliasStore.FIELD_USE_COUNT])
        assertEquals(
            setOf("phraseNormalized", "displayPhrase", "productId", "productName", "useCount", "updatedAt"),
            enBuilt.second.keys
        )

        val bnId = VoiceAliasStore.buildDeterministicAliasId("দেশি আলু")
        assertNotNull(bnId)
        assertTrue(idRegex.matches(bnId!!))
        assertNull(VoiceAliasStore.buildDeterministicAliasId("a"))
    }

    @Test
    fun `matches cart item and customer fuzzy queries`() {
        val cart = listOf(
            CartItem(id = "ci-1", product = sampleProducts[0], quantity = 2.0, unitType = "kg", unitPrice = 24.0, costPrice = 18.0),
            CartItem(id = "ci-2", product = sampleProducts[1], quantity = 1.0, unitType = "kg", unitPrice = 58.0, costPrice = 48.0)
        )
        val matchedCart = VoiceBillCommandParser.matchCartItem("আলু", cart)
        assertEquals("p-alu", matchedCart?.product?.id)

        val customers = listOf(
            Customer(id = "c1", name = "Ramesh Pal", phone = "9876543210"),
            Customer(id = "c2", name = "Suman Das", phone = "9123456789")
        )
        assertEquals("c1", VoiceBillCommandParser.matchCustomer("ramesh", customers)?.id)
        assertEquals("c2", VoiceBillCommandParser.matchCustomer("6789", customers)?.id)
    }
}
