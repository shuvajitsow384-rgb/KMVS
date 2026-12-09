package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import java.util.Locale

/**
 * Pure-Kotlin ISO/IEC 15417 Code 128 barcode encoder and exact integer-dot thermal bitmap renderer.
 * Designed for crisp 1-bit monochrome thermal printing with zero anti-aliasing, zero smoothing,
 * and configurable module width, bar height, and quiet zone.
 */
object Code128BarcodeGenerator {

    const val DEFAULT_MODULE_WIDTH_DOTS = 3
    const val DEFAULT_BAR_HEIGHT_DOTS = 70
    const val DEFAULT_QUIET_ZONE_MODULES = 10

    private const val CODE_START_B = 104
    private const val CODE_START_C = 105
    private const val CODE_SWITCH_C = 99
    private const val CODE_SWITCH_B = 100
    private const val CODE_STOP = 106

    // ISO/IEC 15417 Code 128 symbol bar/space width patterns (symbols 0..106)
    private val CODE128_PATTERNS = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312",
        "132212", "221213", "221312", "231212", "112232", "122132", "122231", "113222",
        "123122", "123221", "223211", "221132", "221231", "213212", "223112", "312131",
        "311222", "321122", "321221", "312212", "322112", "322211", "212123", "212321",
        "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121",
        "313121", "211331", "231131", "213113", "213311", "213131", "311123", "311321",
        "331121", "312113", "312311", "332111", "314111", "221411", "431111", "111224",
        "111422", "121124", "121421", "141122", "141221", "112214", "112412", "122114",
        "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112",
        "421211", "212141", "214121", "412121", "111143", "111341", "131141", "114113",
        "114311", "411113", "411311", "113141", "114131", "311141", "411131", "211412",
        "211214", "211232", "2331112"
    )

    data class ThermalBarcodeLayout(
        val payload: String,
        val barModulesCount: Int,
        val quietZoneModules: Int,
        val moduleWidthDots: Int,
        val barHeightDots: Int,
        val bitmapWidthDots: Int
    )

    private fun countConsecutiveDigits(value: String, start: Int): Int {
        var count = 0
        var idx = start
        while (idx < value.length && value[idx] in '0'..'9') {
            count++
            idx++
        }
        return count
    }

    /**
     * Encodes printable ASCII [contents] into ISO/IEC 15417 Code 128 module bits (`true` = black bar,
     * `false` = white space), including Start (B/C), data symbols, mod-103 checksum, and 13-module Stop.
     */
    fun encodeModules(contents: String): BooleanArray {
        val clean = contents.trim()
        require(clean.isNotEmpty()) { "Code 128 payload must not be blank" }

        val patterns = ArrayList<Int>(clean.length + 4)
        var checkSum = 0
        var checkWeight = 1
        var codeSet = 0
        var position = 0

        while (position < clean.length) {
            val requiredDigits = if (codeSet == CODE_SWITCH_C) 2 else 4
            val digitCount = countConsecutiveDigits(clean, position)
            val newCodeSet = if (digitCount >= requiredDigits) CODE_SWITCH_C else CODE_SWITCH_B

            val patternIndex = if (newCodeSet == codeSet) {
                if (codeSet == CODE_SWITCH_B) {
                    val code = clean[position].code - 32
                    position++
                    code.coerceIn(0, 94)
                } else {
                    val pairVal = clean.substring(position, position + 2).toInt()
                    position += 2
                    pairVal
                }
            } else {
                val sym = if (codeSet == 0) {
                    if (newCodeSet == CODE_SWITCH_B) CODE_START_B else CODE_START_C
                } else {
                    newCodeSet
                }
                codeSet = newCodeSet
                sym
            }

            patterns.add(patternIndex)
            checkSum += patternIndex * checkWeight
            if (position != 0) {
                checkWeight++
            }
        }

        patterns.add(checkSum % 103)
        patterns.add(CODE_STOP)

        val totalModules = (patterns.size - 1) * 11 + 13
        val modules = BooleanArray(totalModules)
        var cursor = 0
        for (sym in patterns) {
            val widths = CODE128_PATTERNS[sym]
            var isBar = true
            for (ch in widths) {
                val run = ch - '0'
                for (r in 0 until run) {
                    modules[cursor++] = isBar
                }
                isBar = !isBar
            }
        }
        return modules
    }

    /**
     * Computes exact integer-dot layout for a thermal Code 128 barcode.
     * Uses [preferredModuleWidthDots] (default 3 dots) when it fits within [maxWidthDots]
     * including [quietZoneModules] (default 10 modules) on both left and right sides;
     * otherwise scales down to the largest integer dot width that fits cleanly without clipping.
     */
    fun computeThermalLayout(
        payload: String,
        maxWidthDots: Int,
        preferredModuleWidthDots: Int = DEFAULT_MODULE_WIDTH_DOTS,
        barHeightDots: Int = DEFAULT_BAR_HEIGHT_DOTS,
        quietZoneModules: Int = DEFAULT_QUIET_ZONE_MODULES
    ): ThermalBarcodeLayout {
        val clean = payload.trim()
        val modules = encodeModules(clean)
        val quiet = quietZoneModules.coerceAtLeast(10)
        val totalModules = modules.size + quiet * 2
        val maxFitModuleWidth = if (maxWidthDots > 0) {
            (maxWidthDots / totalModules).coerceAtLeast(1)
        } else {
            preferredModuleWidthDots.coerceAtLeast(1)
        }
        val effectiveModuleWidth = minOf(preferredModuleWidthDots.coerceAtLeast(1), maxFitModuleWidth)
        return ThermalBarcodeLayout(
            payload = clean,
            barModulesCount = modules.size,
            quietZoneModules = quiet,
            moduleWidthDots = effectiveModuleWidth,
            barHeightDots = barHeightDots.coerceAtLeast(24),
            bitmapWidthDots = totalModules * effectiveModuleWidth
        )
    }

    /**
     * Renders pure 1-bit ARGB pixels (strictly `0xFF000000` black bars on `0xFFFFFFFF` white)
     * with exact integer module width and left/right quiet zones. Pure JVM-testable.
     */
    fun renderMonoPixels(
        payload: String,
        maxWidthDots: Int,
        preferredModuleWidthDots: Int = DEFAULT_MODULE_WIDTH_DOTS,
        barHeightDots: Int = DEFAULT_BAR_HEIGHT_DOTS,
        quietZoneModules: Int = DEFAULT_QUIET_ZONE_MODULES
    ): Pair<ThermalBarcodeLayout, IntArray> {
        val clean = payload.trim()
        val modules = encodeModules(clean)
        val layout = computeThermalLayout(
            payload = clean,
            maxWidthDots = maxWidthDots,
            preferredModuleWidthDots = preferredModuleWidthDots,
            barHeightDots = barHeightDots,
            quietZoneModules = quietZoneModules
        )

        val width = layout.bitmapWidthDots
        val height = layout.barHeightDots
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val row = IntArray(width) { white }

        val startX = layout.quietZoneModules * layout.moduleWidthDots
        for (mIdx in modules.indices) {
            if (modules[mIdx]) {
                val x0 = startX + mIdx * layout.moduleWidthDots
                for (dx in 0 until layout.moduleWidthDots) {
                    row[x0 + dx] = black
                }
            }
        }

        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            System.arraycopy(row, 0, pixels, y * width, width)
        }
        return layout to pixels
    }

    /**
     * Renders a crisp, 1-bit black-on-white Code 128 [Bitmap] sized for thermal printing
     * (default module width = 3 dots, height = 70 dots, 10-module quiet zone on both sides).
     */
    fun generateThermalBitmap(
        payload: String,
        maxWidthDots: Int,
        preferredModuleWidthDots: Int = DEFAULT_MODULE_WIDTH_DOTS,
        barHeightDots: Int = DEFAULT_BAR_HEIGHT_DOTS,
        quietZoneModules: Int = DEFAULT_QUIET_ZONE_MODULES
    ): Bitmap {
        val (layout, pixels) = renderMonoPixels(
            payload = payload,
            maxWidthDots = maxWidthDots,
            preferredModuleWidthDots = preferredModuleWidthDots,
            barHeightDots = barHeightDots,
            quietZoneModules = quietZoneModules
        )
        val bitmap = Bitmap.createBitmap(layout.bitmapWidthDots, layout.barHeightDots, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, layout.bitmapWidthDots, 0, 0, layout.bitmapWidthDots, layout.barHeightDots)
        return bitmap
    }

    /**
     * Normalizes an arbitrary string to uppercase Code 128-safe alphanumeric suffix payload.
     */
    fun sanitizePayload(raw: String): String {
        return raw.trim()
            .replace(Regex("[^\\x20-\\x7E]"), "")
            .uppercase(Locale.US)
    }
}
