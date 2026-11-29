package com.example.util

import java.util.Locale

/**
 * Offline English-to-Bengali product name suggester combining a retail/grocery
 * dictionary with a phonetic transliterator fallback.
 */
object BengaliTransliterator {

    private val WORD_DICTIONARY = mapOf(
        // Grocery staples & produce
        "rice" to "চাল",
        "basmati" to "বাসমতি",
        "sugar" to "চিনি",
        "salt" to "লবণ",
        "oil" to "তেল",
        "mustard" to "সরিষার",
        "refined" to "রিফাইন্ড",
        "soyabean" to "সয়াবিন",
        "soybean" to "সয়াবিন",
        "sunflower" to "সানফ্লাওয়ার",
        "coconut" to "নারকেল",
        "milk" to "দুধ",
        "tea" to "চা",
        "coffee" to "কফি",
        "flour" to "আটা",
        "atta" to "আটা",
        "maida" to "ময়দা",
        "suji" to "সুজি",
        "sooji" to "সুজি",
        "besan" to "বেসন",
        "dal" to "ডাল",
        "daal" to "ডাল",
        "lentil" to "ডাল",
        "masoor" to "মসুর",
        "moong" to "মুগ",
        "chana" to "ছোলা",
        "water" to "জল",
        "bread" to "পাউরুটি",
        "butter" to "মাখন",
        "ghee" to "ঘি",
        "curd" to "দই",
        "paneer" to "পনির",
        "cheese" to "চিজ",
        "egg" to "ডিম",
        "eggs" to "ডিম",
        "honey" to "মধু",
        "jam" to "জ্যাম",
        "sauce" to "সস",
        "ketchup" to "কেচাপ",
        "pickle" to "আচার",
        "onion" to "পেঁয়াজ",
        "potato" to "আলু",
        "garlic" to "রসুন",
        "ginger" to "আদা",
        "tomato" to "টমেটো",
        // Spices
        "masala" to "মশলা",
        "spice" to "মশলা",
        "turmeric" to "হলুদ",
        "haldi" to "হলুদ",
        "chilli" to "লঙ্কা",
        "chili" to "লঙ্কা",
        "mirch" to "লঙ্কা",
        "cumin" to "জিরা",
        "jeera" to "জিরা",
        "coriander" to "ধনে",
        "dhania" to "ধনে",
        "pepper" to "গোলমরিচ",
        "cardamom" to "এলাচ",
        "clove" to "লবঙ্গ",
        "cinnamon" to "দারুচিনি",
        "garam" to "গরম",
        "curry" to "কারি",
        // Snacks, beverages & bakery
        "biscuit" to "বিস্কুট",
        "biscuits" to "বিস্কুট",
        "cookie" to "কুকি",
        "cookies" to "কুকিজ",
        "noodles" to "নুডলস",
        "noodle" to "নুডল",
        "pasta" to "পাস্তা",
        "chips" to "চিপস",
        "namkeen" to "নমকিন",
        "bhujia" to "ভুজিয়া",
        "chanachur" to "চানাচুর",
        "chocolate" to "চকলেট",
        "candy" to "ক্যান্ডি",
        "toffee" to "টফি",
        "cake" to "কেক",
        "rusk" to "রাস্ক",
        "juice" to "জুস",
        "drink" to "ড্রিংক",
        "soda" to "সোডা",
        "cold" to "ঠান্ডা",
        "mango" to "আম",
        "orange" to "কমলা",
        "lemon" to "লেবু",
        "apple" to "আপেল",
        "classic" to "ক্লাসিক",
        "salted" to "নোনতা",
        "sweet" to "মিষ্টি",
        "spicy" to "ঝাল",
        "special" to "স্পেশাল",
        "premium" to "প্রিমিয়াম",
        "fresh" to "ফ্রেশ",
        "pure" to "খাঁটি",
        "natural" to "ন্যাচারাল",
        "gold" to "গোল্ড",
        "royal" to "রয়্যাল",
        "super" to "সুপার",
        "plus" to "প্লাস",
        "extra" to "এক্সট্রা",
        "mini" to "মিনি",
        "family" to "ফ্যামিলি",
        "jumbo" to "জাম্বো",
        "large" to "বড়",
        "small" to "ছোট",
        "medium" to "মাঝারি",
        "big" to "বড়",
        "beauty" to "বিউটি",
        "health" to "হেলথ",
        "care" to "কেয়ার",
        "active" to "অ্যাক্টিভ",
        "strong" to "স্ট্রং",
        "white" to "সাদা",
        "black" to "কালো",
        "green" to "সবুজ",
        "blue" to "নীল",
        "yellow" to "হলুদ",
        // Personal care & household
        "soap" to "সাবান",
        "shampoo" to "শ্যাম্পু",
        "conditioner" to "কন্ডিশনার",
        "toothpaste" to "টুথপেস্ট",
        "toothbrush" to "টুথব্রাশ",
        "brush" to "ব্রাশ",
        "paste" to "পেস্ট",
        "powder" to "পাউডার",
        "cream" to "ক্রিম",
        "lotion" to "লোশন",
        "gel" to "জেল",
        "facewash" to "ফেসওয়াশ",
        "wash" to "ওয়াশ",
        "handwash" to "হ্যান্ডওয়াশ",
        "hair" to "চুলের",
        "detergent" to "ডিটারজেন্ট",
        "liquid" to "লিকুইড",
        "cleaner" to "ক্লিনার",
        "phenyl" to "ফিনাইল",
        "bar" to "বার",
        "dishwash" to "ডিশওয়াশ",
        "tissue" to "টিস্যু",
        "diaper" to "ডায়াপার",
        "napkin" to "ন্যাপকিন",
        "mosquito" to "মশার",
        "coil" to "কয়েল",
        "agarbatti" to "ধূপকাঠি",
        "incense" to "ধূপকাঠি",
        "candle" to "মোমবাতি",
        "matchbox" to "দেশলাই",
        "matches" to "দেশলাই",
        "cigarette" to "সিগারেট",
        "bidi" to "বিড়ি",
        "tobacco" to "তামাক",
        "pen" to "কলম",
        "pencil" to "পেন্সিল",
        "notebook" to "খাতা",
        "battery" to "ব্যাটারি",
        // Popular Indian retail brands
        "parle" to "পার্লে",
        "maggi" to "ম্যাগি",
        "tata" to "টাটা",
        "amul" to "আমূল",
        "lux" to "লাক্স",
        "lifebuoy" to "লাইফবয়",
        "dove" to "ডাভ",
        "pears" to "পিয়ার্স",
        "dettol" to "ডেটল",
        "savlon" to "স্যাভলন",
        "santoor" to "সন্তুর",
        "cinthol" to "সিন্থল",
        "surf" to "সার্ফ",
        "excel" to "এক্সেল",
        "tide" to "টাইড",
        "ariel" to "এরিয়েল",
        "rin" to "রিন",
        "vim" to "ভিম",
        "wheel" to "হুইল",
        "harpic" to "হারপিক",
        "lizol" to "লাইজল",
        "colgate" to "কোলগেট",
        "pepsodent" to "পেপসোডেন্ট",
        "closeup" to "ক্লোজআপ",
        "sensodyne" to "সেন্সোডাইন",
        "horlicks" to "হর্লিক্স",
        "bournvita" to "বোর্নভিটা",
        "complan" to "কমপ্ল্যান",
        "boost" to "বুস্ট",
        "britannia" to "ব্রিটানিয়া",
        "sunfeast" to "সানফিস্ট",
        "marie" to "মেরি",
        "good" to "গুড",
        "day" to "ডে",
        "oreo" to "ওরিও",
        "bourbon" to "বোর্নবন",
        "hide" to "হাইড",
        "seek" to "সিক",
        "cadbury" to "ক্যাডবেরি",
        "dairy" to "ডেয়ারি",
        "kitkat" to "কিটক্যাট",
        "munch" to "মাঞ্চ",
        "perk" to "পার্ক",
        "nestle" to "নেসলে",
        "dabur" to "ডাবর",
        "patanjali" to "পতঞ্জলি",
        "himalaya" to "হিমালয়া",
        "nivea" to "নিভিয়া",
        "ponds" to "পন্ডস",
        "vaseline" to "ভ্যাসলিন",
        "parachute" to "প্যারাসুট",
        "clinic" to "ক্লিনিক",
        "sunsilk" to "সানসিল্ক",
        "pantene" to "প্যান্টিন",
        "head" to "হেড",
        "shoulders" to "শোল্ডার্স",
        "garnier" to "গার্নিয়ার",
        "fortune" to "ফরচুন",
        "aashirvaad" to "আশীর্বাদ",
        "saffola" to "স্যাফোলা",
        "dhara" to "ধারা",
        "emami" to "ইমামি",
        "sundrop" to "সানড্রপ",
        "kissan" to "কিসান",
        "haldiram" to "হলদিরাম",
        "haldirams" to "হলদিরামস",
        "kurkure" to "কুরকুরে",
        "lays" to "লেজ",
        "bingo" to "বিঙ্গো",
        "coca" to "কোকা",
        "cola" to "কোলা",
        "pepsi" to "পেপসি",
        "sprite" to "স্প্রাইট",
        "fanta" to "ফ্যান্টা",
        "thums" to "থামস",
        "thumbs" to "থামস",
        "up" to "আপ",
        "limca" to "লিমকা",
        "maaza" to "মাজা",
        "frooti" to "ফ্রুটি",
        "slice" to "স্লাইস",
        "sting" to "স্টিং",
        "bisleri" to "বিসলেরি",
        "kinley" to "কিনলে",
        "aquafina" to "অ্যাকোয়াফিনা",
        "red" to "রেড",
        "label" to "লেবেল",
        "brooke" to "ব্রুক",
        "bond" to "বন্ড",
        "taj" to "তাজ",
        "mahal" to "মহল",
        "wagh" to "বাঘ",
        "bakri" to "বকরি",
        "everest" to "এভারেস্ট",
        "mdh" to "এমডিএইচ",
        "sunrise" to "সানরাইজ",
        "cookme" to "কুকমি",
        "flake" to "ফ্লেক",
        "wills" to "উইলস",
        "navy" to "নেভি",
        "cut" to "কাট",
        "minute" to "মিনিট",
        // Units
        "kg" to "কেজি",
        "kilogram" to "কেজি",
        "gm" to "গ্রাম",
        "gms" to "গ্রাম",
        "gram" to "গ্রাম",
        "grams" to "গ্রাম",
        "g" to "গ্রাম",
        "ml" to "মিলি",
        "ltr" to "লিটার",
        "liter" to "লিটার",
        "litre" to "লিটার",
        "l" to "লিটার",
        "pc" to "পিস",
        "pcs" to "পিস",
        "piece" to "পিস",
        "pieces" to "পিস",
        "pack" to "প্যাক",
        "packet" to "প্যাকেট",
        "pkt" to "প্যাকেট",
        "bottle" to "বোতল",
        "box" to "বক্স",
        "pouch" to "পাউচ",
        "jar" to "জার",
        "tin" to "টিন",
        "can" to "ক্যান",
        "strip" to "স্ট্রিপ",
        "sachet" to "স্যাশে",
        "carton" to "কার্টন",
        "sack" to "বস্তা",
        "dozen" to "ডজন"
    )

    private val LETTER_NAME_MAP = mapOf(
        "a" to "এ",
        "b" to "বি",
        "c" to "সি",
        "d" to "ডি",
        "e" to "ই",
        "f" to "এফ",
        "g" to "জি",
        "h" to "এইচ",
        "i" to "আই",
        "j" to "জে",
        "k" to "কে",
        "l" to "এল",
        "m" to "এম",
        "n" to "এন",
        "o" to "ও",
        "p" to "পি",
        "q" to "কিউ",
        "r" to "আর",
        "s" to "এস",
        "t" to "টি",
        "u" to "ইউ",
        "v" to "ভি",
        "w" to "ডব্লিউ",
        "x" to "এক্স",
        "y" to "ওয়াই",
        "z" to "জেড"
    )

    private val NUMBER_UNIT_REGEX = Regex("^(\\d+(?:\\.\\d+)?)([A-Za-z]+)$")
    private val TOKEN_REGEX = Regex("[A-Za-z0-9]+|[^A-Za-z0-9]+")

    /**
     * Suggests a Bengali name for the given English product name.
     * Returns empty string if [englishName] is blank.
     */
    fun suggestBengaliName(englishName: String): String {
        val trimmed = englishName.trim()
        if (trimmed.isEmpty()) return ""

        val matches = TOKEN_REGEX.findAll(trimmed).toList()
        val result = StringBuilder()

        for (i in matches.indices) {
            val token = matches[i].value
            if (!token.first().isLetterOrDigit()) {
                result.append(token)
                continue
            }

            // Pure numeric token (e.g. "500" or "2")
            if (token.all { it.isDigit() }) {
                result.append(token)
                continue
            }

            // Combined number + unit token (e.g. "100g", "500ml", "1kg", "1L")
            val numUnit = NUMBER_UNIT_REGEX.matchEntire(token)
            if (numUnit != null) {
                val digits = numUnit.groupValues[1]
                val suffix = numUnit.groupValues[2].lowercase(Locale.ROOT)
                val mappedUnit = WORD_DICTIONARY[suffix]
                if (mappedUnit != null) {
                    result.append(digits).append(' ').append(mappedUnit)
                } else {
                    result.append(digits).append(transliterateWord(suffix))
                }
                continue
            }

            val lower = token.lowercase(Locale.ROOT)
            val prevSeparator = if (i > 0) matches[i - 1].value else ""

            // Single letter after hyphen like "Parle-G" -> "জি"
            if (lower.length == 1 && prevSeparator == "-") {
                result.append(LETTER_NAME_MAP[lower] ?: token)
                continue
            }

            val dictMatch = WORD_DICTIONARY[lower]
            if (dictMatch != null) {
                result.append(dictMatch)
            } else {
                result.append(transliterateWord(lower))
            }
        }

        return result.toString().replace(Regex("\\s{2,}"), " ").trim()
    }

    /**
     * Rule-based phonetic transliteration from lowercase ASCII letters to Bengali script.
     */
    fun transliterateWord(word: String): String {
        val clean = word.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return ""
        if (clean.length == 1 && clean[0] in 'a'..'z') {
            return LETTER_NAME_MAP[clean] ?: clean
        }

        val out = StringBuilder()
        var i = 0
        var lastWasConsonant = false

        while (i < clean.length) {
            val remaining = clean.length - i

            // Check 2-char vowel combinations first
            val pair = if (remaining >= 2) clean.substring(i, i + 2) else ""
            val vowelMatch = when (pair) {
                "ee", "ea" -> Pair("ঈ", "ী")
                "oo" -> Pair("উ", "ু")
                "ai", "ay" -> Pair("ঐ", "ৈ")
                "au", "ou", "ow" -> Pair("ঔ", "ৌ")
                "aa" -> Pair("আ", "া")
                else -> null
            }
            if (vowelMatch != null) {
                out.append(if (lastWasConsonant) vowelMatch.second else vowelMatch.first)
                lastWasConsonant = false
                i += 2
                continue
            }

            // Check 2-char consonant digraphs
            val digraphConsonant = when (pair) {
                "kh" -> "খ"
                "gh" -> "ঘ"
                "ch" -> "চ"
                "jh" -> "ঝ"
                "th" -> "থ"
                "dh" -> "ধ"
                "ph" -> "ফ"
                "bh" -> "ভ"
                "sh" -> "শ"
                "ng" -> "ং"
                "ck" -> "ক"
                "qu" -> "কো"
                else -> null
            }
            if (digraphConsonant != null) {
                out.append(digraphConsonant)
                lastWasConsonant = digraphConsonant != "ং" && digraphConsonant != "কো"
                i += 2
                continue
            }

            val ch = clean[i]
            when (ch) {
                'a' -> {
                    if (lastWasConsonant) {
                        out.append("া")
                    } else {
                        out.append("আ")
                    }
                    lastWasConsonant = false
                }
                'e' -> {
                    // Skip silent trailing 'e' on longer words (e.g. "cake", "pure")
                    if (i == clean.length - 1 && clean.length > 2 && lastWasConsonant) {
                        // no-op
                    } else if (lastWasConsonant) {
                        out.append("ে")
                    } else {
                        out.append("এ")
                    }
                    lastWasConsonant = false
                }
                'i' -> {
                    out.append(if (lastWasConsonant) "ি" else "ই")
                    lastWasConsonant = false
                }
                'o' -> {
                    out.append(if (lastWasConsonant) "ো" else "ও")
                    lastWasConsonant = false
                }
                'u' -> {
                    out.append(if (lastWasConsonant) "ু" else "উ")
                    lastWasConsonant = false
                }
                'y' -> {
                    if (i == clean.length - 1 && lastWasConsonant) {
                        out.append("ি")
                        lastWasConsonant = false
                    } else {
                        out.append("য়")
                        lastWasConsonant = true
                    }
                }
                else -> {
                    val consonant = when (ch) {
                        'b' -> "ব"
                        'c' -> if (i + 1 < clean.length && clean[i + 1] in setOf('e', 'i', 'y')) "স" else "ক"
                        'd' -> "ড"
                        'f' -> "ফ"
                        'g' -> "গ"
                        'h' -> "হ"
                        'j' -> "জ"
                        'k' -> "ক"
                        'l' -> "ল"
                        'm' -> "ম"
                        'n' -> "ন"
                        'p' -> "প"
                        'q' -> "ক"
                        'r' -> "র"
                        's' -> "স"
                        't' -> "ট"
                        'v' -> "ভ"
                        'w' -> "ও"
                        'x' -> "ক্স"
                        'z' -> "জ"
                        else -> ch.toString()
                    }
                    out.append(consonant)
                    lastWasConsonant = ch in 'a'..'z' && ch != 'w'
                }
            }
            i += 1
        }

        return out.toString()
    }
}
