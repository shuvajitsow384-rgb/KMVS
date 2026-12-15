package com.example.util

import com.example.data.ai.VoiceAliasEntry
import com.example.data.ai.VoiceAliasStore
import com.example.data.model.Product
import com.example.ui.model.CartItem
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min

enum class VoiceLocaleOption(
    val key: String,
    val androidLocaleTag: String,
    val labelEn: String,
    val labelBn: String
) {
    AUTO("AUTO", "bn-IN", "Auto (Bn/En)", "অটো (বাংলা/En)"),
    BENGALI("BN", "bn-IN", "বাংলা", "বাংলা"),
    ENGLISH("EN", "en-IN", "English", "ইংরেজি");

    companion object {
        fun fromKey(raw: String?): VoiceLocaleOption {
            return entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
        }
    }
}

enum class VoiceMatchConfidence {
    HIGH,
    MEDIUM,
    UNMATCHED
}

data class ParsedVoiceOrder(
    val rawText: String,
    val quantity: Double,
    val unitHint: String,
    val productQuery: String,
    val targetRupeeAmount: Double? = null
)

data class ParsedVoiceClause(
    val rawClause: String,
    val quantity: Double = 1.0,
    val unitHint: String = "",
    val targetRupeeAmount: Double? = null,
    val productQuery: String = ""
)

data class VoiceProductMatch(
    val product: Product,
    val score: Int,
    val suggestedQty: Double,
    val suggestedUnit: String,
    val matchedField: String,
    val targetRupeeAmount: Double? = null,
    val exactSubtotalOverride: Double? = null,
    val estimatedTotal: Double = 0.0
)

data class StagedVoiceLine(
    val clauseId: String = UUID.randomUUID().toString(),
    val rawClause: String,
    val parsedClause: ParsedVoiceClause,
    val selectedMatch: VoiceProductMatch?,
    val alternateMatches: List<VoiceProductMatch> = emptyList(),
    val quantity: Double = 1.0,
    val unitType: String = "piece",
    val targetRupeeAmount: Double? = null,
    val exactSubtotalOverride: Double? = null,
    val estimatedTotal: Double = 0.0,
    val confidence: VoiceMatchConfidence = VoiceMatchConfidence.UNMATCHED,
    val resolvedByAi: Boolean = false
)

data class VoiceUndoSnapshotEntry(
    val lineId: String,
    val previousItem: CartItem?
)

data class VoiceCartUndoBatch(
    val id: String = UUID.randomUUID().toString(),
    val entries: List<VoiceUndoSnapshotEntry>,
    val addedCount: Int,
    val summaryEn: String,
    val summaryBn: String
)

data class VoiceResolvedPricing(
    val quantity: Double,
    val unitType: String,
    val targetRupeeAmount: Double?,
    val exactSubtotalOverride: Double?,
    val estimatedTotal: Double
)

object VoiceQueryParser {

    private fun normalizeUnicode(input: String): String {
        return Normalizer.normalize(input, Normalizer.Form.NFC)
    }

    private fun cleanTokenForLookup(token: String): String {
        val norm = normalizeUnicode(token).lowercase(Locale.ROOT)
        if (norm == "rs." || norm == "tk." || norm == "/-" || norm == "₹") return norm
        return norm
            .trimStart('(', '[', '"', '\'')
            .trimEnd('?', '!', ':', ';', ',', '।', '.', ')', ']', '"', '\'')
    }

    private val BENGALI_TO_ASCII_DIGITS = mapOf(
        '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
        '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
    )

    private val NUMBER_WORDS: Map<String, Double> = mapOf(
        // Bengali number & fraction words
        "আধা" to 0.5, "অর্ধেক" to 0.5, "হাফ" to 0.5,
        "পোয়া" to 0.25, "পাওয়া" to 0.25, "সোয়া" to 1.25,
        "দেড়" to 1.5, "আড়াই" to 2.5,
        "এক" to 1.0, "একটা" to 1.0, "একটি" to 1.0, "একের" to 1.0,
        "দুই" to 2.0, "দু" to 2.0, "দুটো" to 2.0, "দুটি" to 2.0,
        "তিন" to 3.0, "তিনটে" to 3.0, "তিনটি" to 3.0,
        "চার" to 4.0, "চারটে" to 4.0, "চারটি" to 4.0,
        "পাঁচ" to 5.0, "পাঁচটা" to 5.0, "পাঁচটি" to 5.0,
        "ছয়" to 6.0, "ছয়টা" to 6.0, "ছটা" to 6.0,
        "সাত" to 7.0, "সাতটা" to 7.0,
        "আট" to 8.0, "আটটা" to 8.0,
        "নয়" to 9.0, "নয়টা" to 9.0, "নটা" to 9.0,
        "দশ" to 10.0, "দশটা" to 10.0,
        "এগারো" to 11.0, "এগার" to 11.0,
        "বারো" to 12.0, "বার" to 12.0,
        "তেরো" to 13.0, "তের" to 13.0,
        "চৌদ্দ" to 14.0, "চোদ্দ" to 14.0,
        "পনেরো" to 15.0, "পনের" to 15.0,
        "ষোলো" to 16.0, "ষোল" to 16.0,
        "সতেরো" to 17.0, "সতের" to 17.0,
        "আঠারো" to 18.0, "আঠার" to 18.0,
        "উনিশ" to 19.0, "উনিষ" to 19.0,
        "কুড়ি" to 20.0, "বিশ" to 20.0,
        "একুশ" to 21.0, "বাইশ" to 22.0, "তেইশ" to 23.0, "চব্বিশ" to 24.0,
        "পঁচিশ" to 25.0, "পচিশ" to 25.0,
        "ত্রিশ" to 30.0, "তিরিশ" to 30.0,
        "পঁয়ত্রিশ" to 35.0, "পয়ত্রিশ" to 35.0,
        "চল্লিশ" to 40.0,
        "পঁয়তাল্লিশ" to 45.0, "পয়তাল্লিশ" to 45.0,
        "পঞ্চাশ" to 50.0, "পন্চাশ" to 50.0,
        "পঞ্চান্ন" to 55.0,
        "ষাট" to 60.0,
        "পঁয়ষট্টি" to 65.0, "পয়ষট্টি" to 65.0,
        "সত্তর" to 70.0,
        "পঁচাত্তর" to 75.0, "পচাত্তর" to 75.0,
        "আশি" to 80.0,
        "পঁচাশি" to 85.0, "পচাশি" to 85.0,
        "নব্বই" to 90.0, "নব্বুই" to 90.0,
        "পঁচানব্বই" to 95.0, "পচানব্বই" to 95.0,
        "শো" to 100.0, "একশো" to 100.0, "একশ" to 100.0,
        "দেড়শো" to 150.0, "দেড়শ" to 150.0,
        "দুশো" to 200.0, "দুশ" to 200.0, "দুইশো" to 200.0, "দুইশ" to 200.0,
        "আড়াইশো" to 250.0, "আড়াইশ" to 250.0,
        "তিনশো" to 300.0, "তিনশ" to 300.0,
        "চারশো" to 400.0, "চারশ" to 400.0,
        "পাঁচশো" to 500.0, "পাঁচশ" to 500.0,
        "ছশো" to 600.0, "ছয়শো" to 600.0, "ছয়শ" to 600.0,
        "সাতশো" to 700.0, "সাতশ" to 700.0,
        "আটশো" to 800.0, "আটশ" to 800.0,
        "নশো" to 900.0, "নয়শো" to 900.0, "নয়শ" to 900.0,
        "হাজার" to 1000.0, "একহাজার" to 1000.0,
        // Romanized Bengali / Hindi / English words
        "half" to 0.5, "aadha" to 0.5, "adha" to 0.5, "quarter" to 0.25, "poya" to 0.25,
        "der" to 1.5, "arhai" to 2.5, "arai" to 2.5,
        "ek" to 1.0, "ekta" to 1.0, "dui" to 2.0, "du" to 2.0, "duto" to 2.0,
        "tin" to 3.0, "tinte" to 3.0, "teen" to 3.0,
        "char" to 4.0, "charte" to 4.0, "panch" to 5.0, "paanch" to 5.0,
        "choy" to 6.0, "chhoy" to 6.0, "sat" to 7.0, "saat" to 7.0,
        "aat" to 8.0, "ath" to 8.0, "noy" to 9.0, "dash" to 10.0, "dosh" to 10.0,
        "egaro" to 11.0, "baro" to 12.0, "tero" to 13.0, "chouddo" to 14.0, "ponero" to 15.0,
        "kuri" to 20.0, "kudi" to 20.0, "bish" to 20.0, "pochish" to 25.0, "trish" to 30.0,
        "chollish" to 40.0, "ponchash" to 50.0, "panchash" to 50.0,
        "shat" to 60.0, "sottor" to 70.0, "pochattor" to 75.0, "ashi" to 80.0, "nobboi" to 90.0,
        "eksho" to 100.0, "ekso" to 100.0, "dersho" to 150.0, "dusho" to 200.0,
        "araisho" to 250.0, "tinsho" to 300.0, "charsho" to 400.0, "panchsho" to 500.0,
        "hajar" to 1000.0, "hazar" to 1000.0,
        "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0,
        "eleven" to 11.0, "twelve" to 12.0, "thirteen" to 13.0, "fourteen" to 14.0,
        "fifteen" to 15.0, "sixteen" to 16.0, "seventeen" to 17.0, "eighteen" to 18.0, "nineteen" to 19.0,
        "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "fifty" to 50.0,
        "sixty" to 60.0, "seventy" to 70.0, "eighty" to 80.0, "ninety" to 90.0,
        "hundred" to 100.0, "thousand" to 1000.0
    ).mapKeys { normalizeUnicode(it.key) }

    private val HUNDRED_MULTIPLIERS: Set<String> = setOf(
        "শো", "শ", "sho", "so", "hundred"
    ).map { normalizeUnicode(it) }.toSet()

    private val THOUSAND_MULTIPLIERS: Set<String> = setOf(
        "হাজার", "hajar", "hazar", "thousand"
    ).map { normalizeUnicode(it) }.toSet()

    private val UNIT_SYNONYMS: Map<String, String> = mapOf(
        "kg" to "kg", "kgs" to "kg", "kilo" to "kg", "kilogram" to "kg", "kilograms" to "kg",
        "কেজি" to "kg", "কিলো" to "kg", "কিলোগ্রাম" to "kg",
        "g" to "gm", "gm" to "gm", "gms" to "gm", "gram" to "gm", "grams" to "gm",
        "গ্রাম" to "gm",
        "l" to "l", "ltr" to "l", "ltrs" to "l", "liter" to "l", "liters" to "l", "litre" to "l", "litres" to "l",
        "লিটার" to "l",
        "ml" to "ml", "milliliter" to "ml", "millilitre" to "ml",
        "মিলি" to "ml", "মিলিলিটার" to "ml",
        "pc" to "piece", "pcs" to "piece", "piece" to "piece", "pieces" to "piece", "pis" to "piece",
        "পিস" to "piece", "টা" to "piece", "টি" to "piece",
        "pkt" to "packet", "pkts" to "packet", "pack" to "packet", "packs" to "packet", "packet" to "packet", "packets" to "packet",
        "প্যাকেট" to "packet", "প্যাক" to "packet",
        "box" to "box", "boxes" to "box", "বক্স" to "box", "বাক্স" to "box",
        "bottle" to "bottle", "bottles" to "bottle", "btl" to "bottle", "বোতল" to "bottle",
        "dozen" to "dozen", "doz" to "dozen", "dz" to "dozen", "ডজন" to "dozen",
        "bag" to "bag", "ব্যাগ" to "bag", "বস্তা" to "bag",
        "pata" to "strip", "strip" to "strip", "পাতা" to "strip"
    ).mapKeys { normalizeUnicode(it.key) }

    private val CURRENCY_TOKENS: Set<String> = setOf(
        "₹", "rs", "rs.", "inr", "rupee", "rupees", "rupay", "rupaye", "rupaiya",
        "taka", "takar", "taka'r", "tk", "tk.", "টাকা", "টাকার", "টাকায়", "টাকায়", "টাকাতে", "টাকা-র", "টাকাই", "/-"
    ).map { normalizeUnicode(it) }.toSet()

    private val ATTACHED_WORD_CURRENCY_SUFFIXES: List<String> = listOf(
        "টাকার", "টাকায়", "টাকাতে", "টাকা-র", "টাকাই", "টাকা",
        "rupees", "rupee", "takar", "taka", "rs", "/-"
    ).map { normalizeUnicode(it) }

    private val CLAUSE_CONJUNCTIONS: Set<String> = setOf(
        "and", "plus", "with", "then", "also", "&", "+",
        "আর", "এবং", "ও", "সাথে", "তাছাড়া", "ar", "aar", "ebong", "evong", "aur"
    ).map { normalizeUnicode(it) }.toSet()

    private val FILLER_TOKENS: Set<String> = setOf(
        "দিন", "দাও", "দে", "দেবেন", "নিন", "চাই", "লাগবে", "দরকার", "আড", "যোগ", "করুন", "করে",
        "এর", "র", "টা", "দাম", "দামের", "মতো", "মতন",
        "give", "me", "please", "pls", "add", "want", "need", "of", "the", "a", "an", "for", "bill",
        "worth", "ka", "ke", "ki", "er", "diner", "dao", "din"
    ).map { normalizeUnicode(it) }.toSet()

    // Curated grocery synonym groups spanning Bengali, English, and Banglish counter terms
    private val GROCERY_SYNONYM_GROUPS: List<Set<String>> = listOf(
        setOf("sugar", "chini", "cheeni", "চিনি"),
        setOf("potato", "alu", "aloo", "আলু"),
        setOf("onion", "peyaj", "piyaj", "pyaj", "piaj", "পেঁয়াজ", "পেয়াজ"),
        setOf("rice", "chal", "chaal", "chawal", "চাল"),
        setOf("oil", "tel", "tail", "তেল"),
        setOf("mustard", "sorishe", "sorshe", "shorshe", "sarso", "সরিষার", "সরিষা", "সরষে"),
        setOf("salt", "lobon", "laban", "nun", "noon", "namak", "লবণ", "নুন"),
        setOf("lentil", "dal", "daal", "ডাল"),
        setOf("masoor", "mosur", "musur", "মসুর"),
        setOf("moong", "mug", "moog", "মুগ"),
        setOf("egg", "eggs", "dim", "deem", "anda", "ডিম"),
        setOf("milk", "dudh", "doodh", "দুধ"),
        setOf("tea", "cha", "chaa", "chai", "চা"),
        setOf("soap", "saban", "shaban", "sabun", "সাবান"),
        setOf("flour", "ata", "atta", "আটা"),
        setOf("maida", "moyda", "ময়দা"),
        setOf("suji", "sooji", "semolina", "সুজি"),
        setOf("besan", "beshon", "বেসন"),
        setOf("turmeric", "holud", "halud", "haldi", "হলুদ"),
        setOf("chilli", "chili", "lonka", "lanka", "mirch", "লঙ্কা", "মরিচ"),
        setOf("cumin", "jira", "jeera", "জিরা", "জিরে"),
        setOf("coriander", "dhone", "dhania", "ধনে"),
        setOf("poppy", "posto", "postodana", "khuskhus", "পোস্ত", "পোস্তদানা"),
        setOf("garlic", "roshun", "rosun", "rashun", "lehsun", "রসুন"),
        setOf("ginger", "ada", "aada", "adrak", "আদা"),
        setOf("masala", "moshla", "mosla", "spice", "মশলা", "মসলা"),
        setOf("biscuit", "biscuits", "biskut", "biskoot", "বিস্কুট"),
        setOf("noodles", "noodle", "maggi", "maggie", "নুডলস", "ম্যাগি"),
        setOf("bread", "pauruti", "paoruti", "ruti", "পাউরুটি"),
        setOf("butter", "makhon", "makhan", "মাখন"),
        setOf("ghee", "ghi", "ঘি"),
        setOf("curd", "doi", "dahi", "দই"),
        setOf("water", "jol", "jal", "pani", "জল"),
        setOf("coconut", "narkel", "narikel", "নারকেল"),
        setOf("soybean", "soyabean", "soyabin", "সয়াবিন"),
        setOf("chana", "chola", "chhola", "ছোলা"),
        setOf("puffed", "muri", "murmura", "মুড়ি"),
        setOf("chira", "chire", "poha", "চিঁড়ে", "চিড়ে"),
        setOf("bidi", "biri", "beedi", "বিড়ি"),
        setOf("matchbox", "match", "deshlai", "deslai", "দেশলাই"),
        setOf("incense", "dhup", "dhoop", "agarbatti", "ধূপ", "ধূপকাঠি"),
        setOf("shampoo", "shampu", "শ্যাম্পু", "clinic", "sunsilk", "head"),
        setOf("detergent", "surf", "powder", "সার্ফ", "wheel", "rin", "tide", "হুইল", "রিন"),
        setOf("toothpaste", "paste", "পেস্ট", "colgate", "pepsodent", "কোলগেট"),
        setOf("chocolate", "choklet", "চকলেট", "cadbury", "dairy"),
        setOf("chips", "chhips", "চিপস", "lays", "kurkure"),
        setOf("chanachur", "bhujia", "namkeen", "চানাচুর", "ভুজিয়া"),
        setOf("jaggery", "gur", "goor", "গুড়", "গুড়", "patali", "পাটালি"),
        setOf("dates", "khejur", "খাজুর", "খেজুর"),
        setOf("cashew", "kaju", "কাজু"),
        setOf("raisin", "kismis", "kishmish", "কিশমিশ", "কিসমিস"),
        setOf("peanut", "badam", "almond", "বাদাম"),
        setOf("paneer", "ponir", "পনির"),
        setOf("honey", "modhu", "madhu", "মধু"),
        setOf("coffee", "kofi", "কফি", "nescafe"),
        setOf("horlicks", "horliks", "হর্লিক্স", "bournvita", "complan"),
        setOf("sauce", "ketchup", "সস", "কেচাপ"),
        setOf("papad", "papor", "পাঁপড়", "পাপড়"),
        setOf("vermicelli", "semai", "shemai", "সেমাই"),
        setOf("sago", "sabu", "sabudana", "সাবু", "সাবুদানা"),
        setOf("candle", "mombati", "মোমবাতি"),
        setOf("coil", "mosquito", "মশার", "কয়েল", "goodknight", "allout"),
        setOf("dishwash", "vim", "ভিম", "pril"),
        setOf("cleaner", "harpic", "lizol", "হারপিক", "লাইজল"),
        setOf("pen", "kolom", "কলম"),
        setOf("notebook", "khata", "খাতা"),
        setOf("refined", "sada", "সাদা", "fortune", "sunflower")
    ).map { group -> group.map { normalizeUnicode(it) }.toSet() }

    private val SYNONYM_LOOKUP: Map<String, Set<String>> by lazy {
        val map = hashMapOf<String, MutableSet<String>>()
        for (group in GROCERY_SYNONYM_GROUPS) {
            for (term in group) {
                val lower = term.lowercase(Locale.ROOT)
                map.getOrPut(lower) { linkedSetOf() }.addAll(group)
                val phon = phoneticNormalizeLatin(lower)
                if (phon.length >= 2) {
                    map.getOrPut(phon) { linkedSetOf() }.addAll(group)
                }
            }
        }
        map
    }

    private val NUMERIC_WITH_UNIT_REGEX = Regex("""^(\d+(?:\.\d+)?)\s*([^\d\s]+)$""")
    private val PREFIX_CURRENCY_NUMBER_REGEX = Regex("""^(?:₹|rs\.?|inr|tk\.?|taka)(\d+(?:\.\d+)?)$""")
    private val SUFFIX_CURRENCY_NUMBER_REGEX = Regex(
        normalizeUnicode("""^(\d+(?:\.\d+)?)(?:₹|/-|rs\.?|rupees?|taka|takar|tk\.?|টাকার|টাকায়|টাকাতে|টাকা-র|টাকাই|টাকা)$""")
    )
    private val PURE_NUMBER_REGEX = Regex("""^\d+(?:\.\d+)?$""")

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(BENGALI_TO_ASCII_DIGITS[ch] ?: ch)
        }
        return sb.toString()
    }

    /**
     * Folds common Bengali/Indian-English phonetic spelling variants (e.g. "shorshe" -> "sorse",
     * "cheeni" -> "chini", "biskoot" -> "biskut", "phul" -> "ful") for resilient offline matching.
     */
    fun phoneticNormalizeLatin(input: String): String {
        val lower = input.trim().lowercase(Locale.ROOT)
        if (lower.isBlank() || lower.none { it in 'a'..'z' }) return lower
        val s = lower
            .replace("chh", "ch")
            .replace("sh", "s")
            .replace("ph", "f")
            .replace("bh", "v")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("th", "t")
            .replace("dh", "d")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("aa", "a")
            .replace("z", "j")
            .replace("w", "v")
            .replace("q", "k")
        val dedup = StringBuilder(s.length)
        var prev = '\u0000'
        for (ch in s) {
            if (ch in 'a'..'z' || ch in '0'..'9' || ch == ' ') {
                if (ch != prev || ch == ' ') {
                    dedup.append(ch)
                    prev = ch
                }
            }
        }
        return dedup.toString().trim()
    }

    private fun parseSingleNumber(lowerToken: String): Double? {
        if (lowerToken.isBlank()) return null
        if (PURE_NUMBER_REGEX.matches(lowerToken)) {
            return lowerToken.toDoubleOrNull()?.takeIf { it > 0.0 }
        }
        return NUMBER_WORDS[lowerToken]?.takeIf { it > 0.0 }
    }

    /**
     * Matches single-word or multi-word numeric expressions such as:
     * "কুড়ি" (20), "পঞ্চাশ" (50), "একশো" (100), "এক শো" (100), "দুই শ" (200),
     * "একশো পঞ্চাশ" (150), "one hundred" (100), "twenty five" (25).
     * Returns `(value, tokenCount)` or null.
     */
    private fun matchNumberPhrase(lowerTokens: List<String>, startIdx: Int): Pair<Double, Int>? {
        val first = lowerTokens.getOrNull(startIdx) ?: return null
        val firstVal = parseSingleNumber(first) ?: return null
        val second = lowerTokens.getOrNull(startIdx + 1)
        val third = lowerTokens.getOrNull(startIdx + 2)

        // e.g. "এক শো" / "দুই শ" / "one hundred" / "five hundred" (+ optional tens/ones)
        if (firstVal in 1.0..99.0 && second != null && second in HUNDRED_MULTIPLIERS) {
            val base = firstVal * 100.0
            val thirdVal = third?.let { parseSingleNumber(it) }
            val fourth = lowerTokens.getOrNull(startIdx + 3)
            if (thirdVal != null && thirdVal > 0.0 && thirdVal < 100.0 && fourth !in UNIT_SYNONYMS) {
                return (base + thirdVal) to 3
            }
            return base to 2
        }

        // e.g. "এক হাজার" / "two thousand" (+ optional hundreds/tens)
        if (firstVal in 1.0..99.0 && second != null && second in THOUSAND_MULTIPLIERS) {
            val base = firstVal * 1000.0
            val thirdVal = third?.let { parseSingleNumber(it) }
            val fourth = lowerTokens.getOrNull(startIdx + 3)
            if (thirdVal != null && thirdVal > 0.0 && thirdVal < 1000.0 && fourth !in UNIT_SYNONYMS) {
                return (base + thirdVal) to 3
            }
            return base to 2
        }

        // e.g. "একশো পঞ্চাশ" (150), "একশো কুড়ি" (120), "hundred fifty" (150)
        if (firstVal >= 100.0 && firstVal % 100.0 == 0.0 && second != null) {
            val secondVal = parseSingleNumber(second)
            if (secondVal != null && secondVal > 0.0 && secondVal < 100.0 && third !in UNIT_SYNONYMS) {
                return (firstVal + secondVal) to 2
            }
        }

        // e.g. "twenty five" (25), "seventy five" (75)
        if (!PURE_NUMBER_REGEX.matches(first) &&
            firstVal in setOf(20.0, 30.0, 40.0, 50.0, 60.0, 70.0, 80.0, 90.0) &&
            second != null &&
            !PURE_NUMBER_REGEX.matches(second)
        ) {
            val secondVal = parseSingleNumber(second)
            if (secondVal != null && secondVal in 1.0..9.0 && third !in UNIT_SYNONYMS) {
                return (firstVal + secondVal) to 2
            }
        }

        return firstVal to 1
    }

    private fun matchAttachedCurrencyAmount(lowerToken: String): Double? {
        if (lowerToken.isBlank()) return null
        PREFIX_CURRENCY_NUMBER_REGEX.matchEntire(lowerToken)?.let { match ->
            return match.groupValues[1].toDoubleOrNull()?.takeIf { it > 0.0 }
        }
        SUFFIX_CURRENCY_NUMBER_REGEX.matchEntire(lowerToken)?.let { match ->
            return match.groupValues[1].toDoubleOrNull()?.takeIf { it > 0.0 }
        }
        if (lowerToken.startsWith("₹") && lowerToken.length > 1) {
            val rest = lowerToken.removePrefix("₹")
            NUMBER_WORDS[rest]?.takeIf { it > 0.0 }?.let { return it }
        }
        for (suffix in ATTACHED_WORD_CURRENCY_SUFFIXES) {
            if (lowerToken.endsWith(suffix) && lowerToken.length > suffix.length) {
                val prefix = lowerToken.removeSuffix(suffix)
                NUMBER_WORDS[prefix]?.takeIf { it > 0.0 }?.let { return it }
            }
        }
        return null
    }

    private fun matchCurrencyAmountAt(lowerTokens: List<String>, idx: Int): Pair<Double, Int>? {
        val raw = lowerTokens.getOrNull(idx) ?: return null
        matchAttachedCurrencyAmount(raw)?.let { amt ->
            return amt to 1
        }
        // Prefix currency token followed by number phrase ("₹ 20", "rs 50", "টাকা কুড়ি", "টাকা এক শো")
        if (raw in CURRENCY_TOKENS) {
            matchNumberPhrase(lowerTokens, idx + 1)?.let { (amt, numSpan) ->
                return amt to (1 + numSpan)
            }
        }
        // Number phrase followed by currency token ("কুড়ি টাকার", "পঞ্চাশ টাকার", "একশো টাকার", "50 takar", "20 rupees")
        matchNumberPhrase(lowerTokens, idx)?.let { (amt, numSpan) ->
            val after = lowerTokens.getOrNull(idx + numSpan)
            if (after != null && after in CURRENCY_TOKENS) {
                return amt to (numSpan + 1)
            }
        }
        return null
    }

    private fun quantityOrCurrencySpanLength(lowerTokens: List<String>, idx: Int): Int {
        val raw = lowerTokens.getOrNull(idx) ?: return 0
        matchCurrencyAmountAt(lowerTokens, idx)?.let { return it.second }
        val numUnit = NUMERIC_WITH_UNIT_REGEX.matchEntire(raw)
        if (numUnit != null && UNIT_SYNONYMS.containsKey(numUnit.groupValues[2])) return 1
        matchNumberPhrase(lowerTokens, idx)?.let { (_, numSpan) ->
            val next = lowerTokens.getOrNull(idx + numSpan)
            if (next != null && UNIT_SYNONYMS.containsKey(next)) {
                return numSpan + 1
            }
            // Standalone number before a product word ("2 maggi 1 soap")
            if (next != null &&
                !PURE_NUMBER_REGEX.matches(next) &&
                !NUMBER_WORDS.containsKey(next) &&
                next !in FILLER_TOKENS &&
                next !in CURRENCY_TOKENS &&
                next !in CLAUSE_CONJUNCTIONS &&
                next !in HUNDRED_MULTIPLIERS &&
                next !in THOUSAND_MULTIPLIERS
            ) {
                return numSpan
            }
        }
        return 0
    }

    private fun isProductToken(lowerTokens: List<String>, idx: Int): Boolean {
        val lower = lowerTokens.getOrNull(idx) ?: return false
        if (lower.isBlank()) return false
        if (PURE_NUMBER_REGEX.matches(lower) ||
            NUMBER_WORDS.containsKey(lower) ||
            lower in HUNDRED_MULTIPLIERS ||
            lower in THOUSAND_MULTIPLIERS ||
            UNIT_SYNONYMS.containsKey(lower) ||
            lower in CURRENCY_TOKENS ||
            lower in CLAUSE_CONJUNCTIONS ||
            lower in FILLER_TOKENS ||
            matchAttachedCurrencyAmount(lower) != null ||
            (NUMERIC_WITH_UNIT_REGEX.matchEntire(lower)?.let { UNIT_SYNONYMS.containsKey(it.groupValues[2]) } == true)
        ) {
            return false
        }
        return true
    }

    private fun hasProductWordAheadBeforeConjunction(lowerTokens: List<String>, fromIdx: Int): Boolean {
        var j = fromIdx
        while (j < lowerTokens.size) {
            if (lowerTokens[j] in CLAUSE_CONJUNCTIONS) return false
            if (isProductToken(lowerTokens, j)) return true
            j++
        }
        return false
    }

    private fun firstProductBlockAheadHasTrailingQty(lowerTokens: List<String>, fromIdx: Int): Boolean {
        var j = fromIdx
        var sawProduct = false
        while (j < lowerTokens.size) {
            if (lowerTokens[j] in CLAUSE_CONJUNCTIONS) return false
            val span = quantityOrCurrencySpanLength(lowerTokens, j)
            if (span > 0) {
                return sawProduct
            }
            if (isProductToken(lowerTokens, j)) {
                sawProduct = true
            }
            j++
        }
        return false
    }

    private fun clauseHasProductWord(clause: String): Boolean {
        val lowerTokens = clause.split(" ").map { cleanTokenForLookup(it) }.filter { it.isNotBlank() }
        return lowerTokens.indices.any { isProductToken(lowerTokens, it) }
    }

    private fun clauseHasQtyOrCurrency(clause: String): Boolean {
        val lowerTokens = clause.split(" ").map { cleanTokenForLookup(it) }.filter { it.isNotBlank() }
        return lowerTokens.indices.any { quantityOrCurrencySpanLength(lowerTokens, it) > 0 }
    }

    /**
     * Splits a multi-item spoken order into individual item clauses.
     * Supports punctuation, Bengali/English conjunctions ("আর", "এবং", "and", "+"),
     * both `<amount/qty> <item>` ("৫০ টাকার চিনি") and `<item> <amount/qty>` ("পোস্ত কুড়ি টাকার"),
     * and unpunctuated spoken sequences like "2 kg potato 50 takar chini 1 piece soap".
     */
    fun splitClauses(rawSpeech: String): List<String> {
        val normalized = normalizeDigits(normalizeUnicode(rawSpeech))
            .replace("।", ",")
            .replace(";", ",")
            .replace("\n", ",")
            .replace("|", ",")
            .replace("+", " , ")
            .replace("&", " , ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (normalized.isBlank()) return emptyList()

        // First split on explicit commas
        val commaSegments = normalized.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val result = mutableListOf<String>()

        for (segment in commaSegments) {
            val tokens = segment.split(" ").filter { it.isNotBlank() }
            if (tokens.isEmpty()) continue
            val lowerTokens = tokens.map { cleanTokenForLookup(it) }
            val current = mutableListOf<String>()
            var hasProductWordInCurrent = false
            var hasQtyOrCurrencyInCurrent = false
            var productBeforeQtyInCurrent = false

            var i = 0
            while (i < tokens.size) {
                val tok = tokens[i]
                val lower = lowerTokens[i]

                // Conjunction boundary ("and", "আর", "এবং", "ar")
                if (lower in CLAUSE_CONJUNCTIONS) {
                    if (current.isNotEmpty() && hasProductWordInCurrent && i + 1 < tokens.size) {
                        result.add(current.joinToString(" ").trim())
                        current.clear()
                        hasProductWordInCurrent = false
                        hasQtyOrCurrencyInCurrent = false
                        productBeforeQtyInCurrent = false
                        i++
                        continue
                    } else if (current.isEmpty()) {
                        i++
                        continue
                    }
                }

                // Quantity or rupee-amount phrase starting at index i
                val qcSpan = quantityOrCurrencySpanLength(lowerTokens, i)
                if (qcSpan > 0) {
                    if (hasProductWordInCurrent) {
                        val hasProductAhead = hasProductWordAheadBeforeConjunction(lowerTokens, i + qcSpan)
                        val shouldSplitBefore = hasProductAhead && (
                            hasQtyOrCurrencyInCurrent ||
                                !firstProductBlockAheadHasTrailingQty(lowerTokens, i + qcSpan)
                            )
                        if (shouldSplitBefore) {
                            result.add(current.joinToString(" ").trim())
                            current.clear()
                            hasProductWordInCurrent = false
                            hasQtyOrCurrencyInCurrent = false
                            productBeforeQtyInCurrent = false
                        }
                    }

                    if (hasProductWordInCurrent && !hasQtyOrCurrencyInCurrent) {
                        productBeforeQtyInCurrent = true
                    }
                    for (k in i until (i + qcSpan).coerceAtMost(tokens.size)) {
                        current.add(tokens[k])
                    }
                    hasQtyOrCurrencyInCurrent = true
                    i += qcSpan
                    continue
                }

                val isProd = isProductToken(lowerTokens, i)
                // If current already completed `<product> <qty/amount>` and a new product word begins
                if (isProd && hasProductWordInCurrent && hasQtyOrCurrencyInCurrent && productBeforeQtyInCurrent) {
                    result.add(current.joinToString(" ").trim())
                    current.clear()
                    hasProductWordInCurrent = false
                    hasQtyOrCurrencyInCurrent = false
                    productBeforeQtyInCurrent = false
                }

                current.add(tok)
                if (isProd) {
                    hasProductWordInCurrent = true
                }
                i++
            }
            if (current.isNotEmpty()) {
                result.add(current.joinToString(" ").trim())
            }
        }

        // Merge a trailing comma-separated amount/qty-only fragment (e.g., "পোস্ত, কুড়ি টাকার")
        // into the immediately preceding product-only clause.
        val merged = mutableListOf<String>()
        for (clause in result.filter { it.isNotBlank() }) {
            if (merged.isNotEmpty() &&
                !clauseHasProductWord(clause) &&
                clauseHasQtyOrCurrency(clause) &&
                clauseHasProductWord(merged.last()) &&
                !clauseHasQtyOrCurrency(merged.last())
            ) {
                merged[merged.lastIndex] = "${merged.last()} $clause"
            } else {
                merged.add(clause)
            }
        }

        return merged
    }

    fun parseClause(rawClause: String): ParsedVoiceClause {
        val cleaned = normalizeDigits(normalizeUnicode(rawClause))
            .replace(",", " ")
            .replace("।", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isBlank()) {
            return ParsedVoiceClause(rawClause = rawClause)
        }

        val rawTokens = cleaned.split(" ").filter { it.isNotBlank() }
        val lowerTokens = rawTokens.map { cleanTokenForLookup(it) }
        var detectedQty: Double? = null
        var detectedUnit = ""
        var detectedRupeeAmount: Double? = null
        val remainingTokens = mutableListOf<String>()

        var idx = 0
        while (idx < rawTokens.size) {
            val token = rawTokens[idx]
            val lower = lowerTokens[idx]
            val nextLower = lowerTokens.getOrNull(idx + 1)

            // Patterns A–D: Rupee-amount expressions ("₹20", "20/-", "50takar", "টাকা কুড়ি",
            // "কুড়ি টাকার", "পঞ্চাশ টাকার", "একশো টাকার", "এক শো টাকার", "50 takar", "20 rupees")
            if (detectedRupeeAmount == null) {
                matchCurrencyAmountAt(lowerTokens, idx)?.let { (amt, span) ->
                    detectedRupeeAmount = BillDiscountCalculator.round2(amt)
                    idx += span
                    continue
                }
            }

            // Pattern 1: attached number + unit (e.g. "500gm", "2kg", "2কেজি")
            val numUnitMatch = NUMERIC_WITH_UNIT_REGEX.matchEntire(lower)
            if (numUnitMatch != null && detectedQty == null) {
                val qtyVal = numUnitMatch.groupValues[1].toDoubleOrNull()
                val rawUnit = numUnitMatch.groupValues[2]
                val mappedUnit = UNIT_SYNONYMS[rawUnit]
                if (qtyVal != null && qtyVal > 0.0 && mappedUnit != null) {
                    detectedQty = qtyVal
                    detectedUnit = mappedUnit
                    idx++
                    continue
                }
            }

            // Pattern 2 & 3: numeric value or number phrase ("2", "1.5", "দুই", "two", "হাফ", "দেড়", "একটা")
            if (detectedQty == null && detectedRupeeAmount == null) {
                val numPhrase = matchNumberPhrase(lowerTokens, idx)
                if (numPhrase != null) {
                    val (qtyVal, numSpan) = numPhrase
                    detectedQty = qtyVal
                    val afterNum = lowerTokens.getOrNull(idx + numSpan)
                    val nextUnit = afterNum?.let { UNIT_SYNONYMS[it] }
                    if (nextUnit != null) {
                        detectedUnit = nextUnit
                        idx += numSpan + 1
                        continue
                    }
                    idx += numSpan
                    continue
                }
            }

            // Standalone unit word
            val standaloneUnit = UNIT_SYNONYMS[lower]
            if (standaloneUnit != null && detectedUnit.isBlank() && detectedRupeeAmount == null) {
                if (standaloneUnit == "dozen" && detectedQty == null) {
                    detectedQty = 12.0
                    detectedUnit = "piece"
                    idx++
                    continue
                }
                if (detectedQty != null) {
                    detectedUnit = standaloneUnit
                    idx++
                    continue
                }
            }

            if (lower.isNotBlank() &&
                lower !in FILLER_TOKENS &&
                lower !in CURRENCY_TOKENS &&
                lower !in CLAUSE_CONJUNCTIONS
            ) {
                remainingTokens.add(token)
            }
            idx++
        }

        var finalQty = detectedQty ?: 1.0
        var finalUnit = detectedUnit
        if (finalUnit == "dozen") {
            finalQty *= 12.0
            finalUnit = "piece"
        }

        val queryText = remainingTokens.joinToString(" ").trim()
        return ParsedVoiceClause(
            rawClause = rawClause,
            quantity = finalQty,
            unitHint = finalUnit,
            targetRupeeAmount = detectedRupeeAmount,
            productQuery = queryText.ifBlank { cleaned }
        )
    }

    fun parse(rawSpeech: String): ParsedVoiceOrder {
        val clause = parseClause(rawSpeech)
        return ParsedVoiceOrder(
            rawText = rawSpeech,
            quantity = clause.quantity,
            unitHint = clause.unitHint,
            productQuery = clause.productQuery,
            targetRupeeAmount = clause.targetRupeeAmount
        )
    }

    fun parseMulti(rawSpeech: String): List<ParsedVoiceClause> {
        val clauses = splitClauses(rawSpeech)
        return clauses.map { parseClause(it) }.filter { it.productQuery.isNotBlank() }
    }

    fun resolveSuggestedQtyAndUnit(
        parsedQty: Double,
        parsedUnit: String,
        product: Product
    ): Pair<Double, String> {
        val baseUnit = product.unitType.trim().ifBlank { "piece" }
        val baseNorm = UNIT_SYNONYMS[normalizeUnicode(baseUnit).lowercase(Locale.ROOT)] ?: baseUnit.lowercase(Locale.ROOT)
        val hintNorm = UNIT_SYNONYMS[normalizeUnicode(parsedUnit).lowercase(Locale.ROOT)] ?: parsedUnit.lowercase(Locale.ROOT)

        if (hintNorm.isBlank() || hintNorm == baseNorm) {
            return parsedQty.coerceAtLeast(0.05) to baseUnit
        }

        val convertedQty = when {
            baseNorm == "kg" && hintNorm == "gm" -> (parsedQty / 1000.0).coerceAtLeast(0.05)
            baseNorm == "gm" && hintNorm == "kg" -> (parsedQty * 1000.0).coerceAtLeast(1.0)
            baseNorm == "l" && hintNorm == "ml" -> (parsedQty / 1000.0).coerceAtLeast(0.05)
            baseNorm == "ml" && hintNorm == "l" -> (parsedQty * 1000.0).coerceAtLeast(1.0)
            product.secondaryUnitType.isNotBlank() &&
                (UNIT_SYNONYMS[normalizeUnicode(product.secondaryUnitType).lowercase(Locale.ROOT)] == hintNorm ||
                    product.secondaryUnitType.equals(parsedUnit, ignoreCase = true)) -> {
                return parsedQty.coerceAtLeast(1.0) to product.secondaryUnitType
            }
            else -> parsedQty.coerceAtLeast(0.05)
        }
        return convertedQty to baseUnit
    }

    fun resolvePricingForProduct(
        clause: ParsedVoiceClause,
        product: Product,
        isGlobalWholesaleMode: Boolean = false
    ): VoiceResolvedPricing {
        val baseUnit = product.unitType.trim().ifBlank { "piece" }
        val normalizedCalcUnit = UNIT_SYNONYMS[normalizeUnicode(baseUnit).lowercase(Locale.ROOT)] ?: baseUnit
        val targetRs = clause.targetRupeeAmount?.takeIf { it > 0.0 }
        if (targetRs != null) {
            val wholesaleApplied = isGlobalWholesaleMode && product.wholesalePrice > 0.0
            val effectiveUnitPrice = PosCartLogic.resolveEffectiveUnitPrice(product, baseUnit, wholesaleApplied)
            val buyByAmt = PosCartLogic.computeBuyByAmount(
                targetAmount = targetRs,
                unitPrice = effectiveUnitPrice,
                unitType = normalizedCalcUnit
            )
            if (buyByAmt != null) {
                return VoiceResolvedPricing(
                    quantity = buyByAmt.quantity,
                    unitType = baseUnit,
                    targetRupeeAmount = targetRs,
                    exactSubtotalOverride = buyByAmt.exactSubtotalToStore,
                    estimatedTotal = buyByAmt.actualPrice
                )
            }
        }

        val (qty, unit) = resolveSuggestedQtyAndUnit(clause.quantity, clause.unitHint, product)
        val wholesaleApplied = isGlobalWholesaleMode && product.wholesalePrice > 0.0
        val effectiveUnitPrice = PosCartLogic.resolveEffectiveUnitPrice(product, unit, wholesaleApplied)
        val estTotal = BillDiscountCalculator.round2((qty * effectiveUnitPrice).coerceAtLeast(0.0))
        return VoiceResolvedPricing(
            quantity = qty,
            unitType = unit,
            targetRupeeAmount = null,
            exactSubtotalOverride = null,
            estimatedTotal = estTotal
        )
    }

    fun rankMatches(
        rawSpeech: String,
        products: List<Product>,
        limit: Int = 8,
        isGlobalWholesaleMode: Boolean = false
    ): List<VoiceProductMatch> {
        val parsed = parse(rawSpeech)
        return rankMatches(parsed, products, limit, isGlobalWholesaleMode)
    }

    fun rankMatches(
        parsed: ParsedVoiceOrder,
        products: List<Product>,
        limit: Int = 8,
        isGlobalWholesaleMode: Boolean = false
    ): List<VoiceProductMatch> {
        val clause = ParsedVoiceClause(
            rawClause = parsed.rawText,
            quantity = parsed.quantity,
            unitHint = parsed.unitHint,
            targetRupeeAmount = parsed.targetRupeeAmount,
            productQuery = parsed.productQuery
        )
        return rankMatchesForClause(clause, products, limit, isGlobalWholesaleMode)
    }

    fun rankMatchesForClause(
        clause: ParsedVoiceClause,
        products: List<Product>,
        limit: Int = 8,
        isGlobalWholesaleMode: Boolean = false,
        learnedAliases: Map<String, VoiceAliasEntry> = emptyMap()
    ): List<VoiceProductMatch> {
        val query = normalizeUnicode(clause.productQuery.trim())
        if (query.isBlank()) return emptyList()

        val matchedAlias = VoiceAliasStore.findMatchingAlias(query, learnedAliases)
            ?: VoiceAliasStore.findMatchingAlias(clause.rawClause, learnedAliases)

        val queryLower = query.lowercase(Locale.ROOT)
        val queryPhonetic = phoneticNormalizeLatin(queryLower)
        val transliteratedQuery = normalizeUnicode(BengaliTransliterator.suggestBengaliName(queryLower)).lowercase(Locale.ROOT)
        val queryTokens = queryLower.split(Regex("""\s+""")).filter { it.length >= 2 }
        val transliteratedTokens = transliteratedQuery.split(Regex("""\s+""")).filter { it.isNotBlank() }

        // Expand query tokens using grocery synonyms (Banglish <-> English <-> Bengali)
        val expandedSynonyms = linkedSetOf<String>()
        SYNONYM_LOOKUP[queryLower]?.let { expandedSynonyms.addAll(it) }
        if (queryPhonetic.length >= 2) {
            SYNONYM_LOOKUP[queryPhonetic]?.let { expandedSynonyms.addAll(it) }
        }
        for (tok in queryTokens) {
            SYNONYM_LOOKUP[tok]?.let { expandedSynonyms.addAll(it) }
            val tokPhon = phoneticNormalizeLatin(tok)
            if (tokPhon.length >= 2) {
                SYNONYM_LOOKUP[tokPhon]?.let { expandedSynonyms.addAll(it) }
            }
        }
        val expandedSynonymsLower = expandedSynonyms.map { it.lowercase(Locale.ROOT) }.toSet()

        val matches = mutableListOf<VoiceProductMatch>()
        for (product in products) {
            if (product.isDeleted) continue
            val nameEn = normalizeUnicode(product.nameEn.trim())
            val nameBn = normalizeUnicode(product.nameBn.trim())
            val nameEnLower = nameEn.lowercase(Locale.ROOT)
            val nameBnLower = nameBn.lowercase(Locale.ROOT)
            val nameEnPhonetic = phoneticNormalizeLatin(nameEnLower)
            val suggestedBnFromEn = if (nameEn.isNotBlank()) {
                normalizeUnicode(BengaliTransliterator.suggestBengaliName(nameEn)).lowercase(Locale.ROOT)
            } else ""
            val categoryLower = product.category.trim().lowercase(Locale.ROOT)
            val barcodeLower = product.barcode.trim().lowercase(Locale.ROOT)
            val productWords = buildSet {
                addAll(nameEnLower.split(Regex("""\s+""")).filter { it.isNotBlank() })
                addAll(nameBnLower.split(Regex("""\s+""")).filter { it.isNotBlank() })
                addAll(nameEnPhonetic.split(Regex("""\s+""")).filter { it.isNotBlank() })
            }

            var bestScore = 0
            var matchedField = ""

            when {
                barcodeLower.isNotBlank() && barcodeLower == queryLower -> {
                    bestScore = 1000
                    matchedField = "barcode"
                }
                matchedAlias != null && product.id == matchedAlias.productId -> {
                    bestScore = 980
                    matchedField = "learned_alias"
                }
                nameEnLower == queryLower || (nameBnLower.isNotBlank() && nameBnLower == queryLower) -> {
                    bestScore = 960
                    matchedField = "exact"
                }
                (nameBnLower.isNotBlank() && nameBnLower == transliteratedQuery) -> {
                    bestScore = 920
                    matchedField = "transliteration_exact"
                }
                (queryPhonetic.length >= 3 && nameEnPhonetic.isNotBlank() && nameEnPhonetic == queryPhonetic) -> {
                    bestScore = 910
                    matchedField = "phonetic_exact"
                }
                expandedSynonymsLower.isNotEmpty() && (nameEnLower in expandedSynonymsLower || nameBnLower in expandedSynonymsLower) -> {
                    bestScore = 905
                    matchedField = "synonym_exact"
                }
                nameEnLower.startsWith(queryLower) ||
                    (nameBnLower.isNotBlank() && nameBnLower.startsWith(queryLower)) ||
                    (nameBnLower.isNotBlank() && transliteratedQuery.isNotBlank() && nameBnLower.startsWith(transliteratedQuery)) ||
                    (queryPhonetic.length >= 3 && nameEnPhonetic.startsWith(queryPhonetic)) -> {
                    bestScore = 830
                    matchedField = "prefix"
                }
                expandedSynonymsLower.isNotEmpty() && productWords.any { it in expandedSynonymsLower } -> {
                    val synHits = productWords.count { it in expandedSynonymsLower }
                    bestScore = 780 + min(synHits * 35, 90)
                    matchedField = "synonym"
                }
                nameEnLower.contains(queryLower) ||
                    (nameBnLower.isNotBlank() && nameBnLower.contains(queryLower)) ||
                    (nameBnLower.isNotBlank() && transliteratedQuery.isNotBlank() && nameBnLower.contains(transliteratedQuery)) ||
                    (suggestedBnFromEn.isNotBlank() && suggestedBnFromEn.contains(queryLower)) ||
                    (queryPhonetic.length >= 3 && nameEnPhonetic.contains(queryPhonetic)) -> {
                    bestScore = 730
                    matchedField = "contains"
                }
                else -> {
                    val searchable = listOf(nameEnLower, nameBnLower, nameEnPhonetic, suggestedBnFromEn, categoryLower)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    val phoneticTokens = queryTokens.map { phoneticNormalizeLatin(it) }.filter { it.length >= 2 }
                    val tokenHits = (queryTokens + phoneticTokens + transliteratedTokens + expandedSynonymsLower)
                        .distinct()
                        .count { tok -> tok.length >= 2 && searchable.contains(tok) }
                    if (tokenHits > 0) {
                        bestScore = 480 + min(tokenHits * 95, 240)
                        matchedField = "tokens"
                    } else if (queryLower.length >= 3) {
                        val candidateTerms = buildList {
                            addAll(nameEnLower.split(Regex("""\s+""")).filter { it.length >= 3 })
                            addAll(nameEnPhonetic.split(Regex("""\s+""")).filter { it.length >= 3 })
                            if (nameBnLower.isNotBlank()) addAll(nameBnLower.split(Regex("""\s+""")).filter { it.length >= 2 })
                        }
                        var minDist = Int.MAX_VALUE
                        for (term in candidateTerms) {
                            val dist1 = boundedLevenshtein(queryLower, term, maxAllowed = 2)
                            if (dist1 < minDist) minDist = dist1
                            if (queryPhonetic.length >= 3) {
                                val dist2 = boundedLevenshtein(queryPhonetic, term, maxAllowed = 2)
                                if (dist2 < minDist) minDist = dist2
                            }
                        }
                        if (minDist <= 2) {
                            bestScore = 380 - (minDist * 70)
                            matchedField = "fuzzy"
                        }
                    }
                }
            }

            if (bestScore > 0) {
                val pricing = resolvePricingForProduct(clause, product, isGlobalWholesaleMode)
                matches.add(
                    VoiceProductMatch(
                        product = product,
                        score = bestScore,
                        suggestedQty = pricing.quantity,
                        suggestedUnit = pricing.unitType,
                        matchedField = matchedField,
                        targetRupeeAmount = pricing.targetRupeeAmount,
                        exactSubtotalOverride = pricing.exactSubtotalOverride,
                        estimatedTotal = pricing.estimatedTotal
                    )
                )
            }
        }

        return matches
            .sortedWith(
                compareByDescending<VoiceProductMatch> { it.score }
                    .thenByDescending { it.product.currentStock > 0.0 }
                    .thenBy { it.product.nameEn.lowercase(Locale.ROOT) }
            )
            .take(limit.coerceAtLeast(1))
    }

    fun classifyConfidence(score: Int): VoiceMatchConfidence = when {
        score >= 820 -> VoiceMatchConfidence.HIGH
        score >= 340 -> VoiceMatchConfidence.MEDIUM
        else -> VoiceMatchConfidence.UNMATCHED
    }

    fun buildStagedLines(
        rawSpeech: String,
        products: List<Product>,
        isGlobalWholesaleMode: Boolean = false,
        learnedAliases: Map<String, VoiceAliasEntry> = emptyMap()
    ): List<StagedVoiceLine> {
        val clauses = parseMulti(rawSpeech)
        return clauses.map { clause ->
            val ranked = rankMatchesForClause(
                clause = clause,
                products = products,
                limit = 5,
                isGlobalWholesaleMode = isGlobalWholesaleMode,
                learnedAliases = learnedAliases
            )
            val top = ranked.firstOrNull()
            StagedVoiceLine(
                rawClause = clause.rawClause,
                parsedClause = clause,
                selectedMatch = top,
                alternateMatches = ranked.drop(1).take(3),
                quantity = top?.suggestedQty ?: clause.quantity,
                unitType = top?.suggestedUnit ?: clause.unitHint.ifBlank { "piece" },
                targetRupeeAmount = top?.targetRupeeAmount ?: clause.targetRupeeAmount,
                exactSubtotalOverride = top?.exactSubtotalOverride,
                estimatedTotal = top?.estimatedTotal ?: 0.0,
                confidence = if (top != null) classifyConfidence(top.score) else VoiceMatchConfidence.UNMATCHED,
                resolvedByAi = false
            )
        }
    }

    /**
     * Evaluates all alternate recognition hypotheses returned by Android's SpeechRecognizer
     * and selects the hypothesis that achieves the strongest catalog match score and coverage.
     */
    fun resolveBestHypotheses(
        candidates: List<String>,
        products: List<Product>,
        isGlobalWholesaleMode: Boolean = false,
        learnedAliases: Map<String, VoiceAliasEntry> = emptyMap()
    ): Pair<String, List<StagedVoiceLine>> {
        val cleanCandidates = candidates.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleanCandidates.isEmpty()) return "" to emptyList()

        var bestText = cleanCandidates.first()
        var bestLines = buildStagedLines(bestText, products, isGlobalWholesaleMode, learnedAliases)
        var bestTotalScore = scoreStagedLines(bestLines, candidateIndex = 0)

        for (idx in 1 until cleanCandidates.size) {
            val candidate = cleanCandidates[idx]
            val lines = buildStagedLines(candidate, products, isGlobalWholesaleMode, learnedAliases)
            val totalScore = scoreStagedLines(lines, candidateIndex = idx)
            if (totalScore > bestTotalScore) {
                bestText = candidate
                bestLines = lines
                bestTotalScore = totalScore
            }
        }
        return bestText to bestLines
    }

    private fun scoreStagedLines(lines: List<StagedVoiceLine>, candidateIndex: Int): Int {
        if (lines.isEmpty()) return -1000
        val matchedCount = lines.count { it.selectedMatch != null }
        val unmatchedCount = lines.size - matchedCount
        val sumScores = lines.sumOf { it.selectedMatch?.score ?: 0 }
        // Slight preference for earlier SpeechRecognizer hypotheses on tie
        val positionBonus = (5 - candidateIndex).coerceAtLeast(0) * 15
        return sumScores + (matchedCount * 120) - (unmatchedCount * 220) + positionBonus
    }

    /**
     * Commits staged voice lines to [cartItems] and captures an exact reversible [VoiceCartUndoBatch]
     * so 1-tap Undo restores any merged lines or removes newly created lines cleanly.
     */
    fun commitStagedLinesToCart(
        cartItems: MutableList<CartItem>,
        lines: List<StagedVoiceLine>,
        isGlobalWholesaleMode: Boolean,
        isBn: Boolean
    ): VoiceCartUndoBatch? {
        val validLines = lines.filter { it.selectedMatch != null && it.quantity > 0.0 }
        if (validLines.isEmpty()) return null

        val undoEntries = mutableListOf<VoiceUndoSnapshotEntry>()
        val labelPartsEn = mutableListOf<String>()
        val labelPartsBn = mutableListOf<String>()

        for (line in validLines) {
            val product = line.selectedMatch!!.product
            val existingBefore = cartItems.firstOrNull {
                it.product.id == product.id &&
                    it.variantBarcode.isBlank() &&
                    !PosCartLogic.isFreeGiftLine(it)
            }?.copy()

            val resultItem = PosCartLogic.addOrMergeItem(
                cartItems = cartItems,
                product = product,
                unitType = line.unitType,
                quantity = line.quantity,
                isGlobalWholesaleMode = isGlobalWholesaleMode,
                exactSubtotal = line.exactSubtotalOverride
            )
            undoEntries.add(
                VoiceUndoSnapshotEntry(
                    lineId = resultItem.id,
                    previousItem = existingBefore
                )
            )

            val nameEn = product.nameEn.ifBlank { product.nameBn }
            val nameBn = product.nameBn.ifBlank { product.nameEn }
            val qtyStr = if (line.targetRupeeAmount != null) {
                "₹${PosCartLogic.formatCleanNumber(line.targetRupeeAmount)}"
            } else {
                "${PosCartLogic.formatCleanNumber(line.quantity)} ${line.unitType}"
            }
            labelPartsEn.add("$qtyStr $nameEn")
            labelPartsBn.add("$qtyStr $nameBn")
        }

        val summaryEn = if (validLines.size == 1) {
            "Added ${labelPartsEn.first()}"
        } else {
            "Added ${validLines.size} items (${labelPartsEn.take(2).joinToString(", ")}${if (validLines.size > 2) "..." else ""})"
        }
        val summaryBn = if (validLines.size == 1) {
            "যোগ হয়েছে: ${labelPartsBn.first()}"
        } else {
            "${BengaliReceiptTranslator.toBengaliDigits(validLines.size.toString())}টি পণ্য যোগ হয়েছে (${labelPartsBn.take(2).joinToString(", ")}${if (validLines.size > 2) "..." else ""})"
        }

        return VoiceCartUndoBatch(
            entries = undoEntries,
            addedCount = validLines.size,
            summaryEn = summaryEn,
            summaryBn = summaryBn
        )
    }

    /**
     * Reverts the exact mutations performed by [commitStagedLinesToCart].
     */
    fun undoVoiceCartBatch(
        cartItems: MutableList<CartItem>,
        batch: VoiceCartUndoBatch
    ): Int {
        var reverted = 0
        for (entry in batch.entries.asReversed()) {
            val idx = cartItems.indexOfFirst { it.id == entry.lineId }
            if (entry.previousItem == null) {
                if (idx >= 0) {
                    cartItems.removeAt(idx)
                    reverted++
                }
            } else {
                if (idx >= 0) {
                    cartItems[idx] = entry.previousItem
                } else {
                    cartItems.add(entry.previousItem)
                }
                reverted++
            }
        }
        return reverted
    }

    private fun boundedLevenshtein(a: String, b: String, maxAllowed: Int): Int {
        if (abs(a.length - b.length) > maxAllowed) return maxAllowed + 1
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(prev[j] + 1, curr[j - 1] + 1),
                    prev[j - 1] + cost
                )
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > maxAllowed) return maxAllowed + 1
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
