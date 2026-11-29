package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code matrix generator (Byte mode, ECC Levels L & M, Versions 1..10).
 * Automatically selects Level M or Level L — whichever produces the smaller QR version
 * (preferring Level M on a tie for higher scan resilience at the same module count),
 * evaluates all 8 standard ISO/IEC 18004 mask patterns, and supports exact integer-dot
 * thermal printer bitmap rendering with zero resampling or smoothing.
 */
object QrCodeGenerator {

    enum class EccLevel(val formatBits: Int) {
        L(1), // 01 (~7% recovery)
        M(0)  // 00 (~15% recovery)
    }

    data class ThermalQrLayout(
        val qrSize: Int,
        val quietZone: Int,
        val totalModules: Int,
        val dotsPerModule: Int,
        val bitmapSizeDots: Int
    )

    internal data class SelectedQrConfig(
        val version: Int,
        val size: Int,
        val eccLevel: EccLevel
    )

    private val EXP = IntArray(512)
    private val LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            EXP[i] = x
            LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) {
                x = x xor 0x11D
            }
        }
        for (i in 255 until 512) {
            EXP[i] = EXP[i - 255]
        }
    }

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val eccLevel: EccLevel,
        val totalDataCodewords: Int,
        val eccPerBlock: Int,
        val group1Blocks: Int,
        val group1DataCodewords: Int,
        val group2Blocks: Int,
        val group2DataCodewords: Int,
        val alignCenters: IntArray
    ) {
        val charCountBits: Int get() = if (version >= 10) 16 else 8
        // Overhead = 4-bit mode + charCountBits -> ceil((4 + charCountBits) / 8) bytes
        val maxPayloadBytes: Int get() = (totalDataCodewords - ((4 + charCountBits + 7) / 8)).coerceAtLeast(0)
    }

    // ISO/IEC 18004 Table 9 — ECC Level L for Versions 1..10
    private val SPECS_L = listOf(
        VersionSpec(1, 21, EccLevel.L, 19, 7, 1, 19, 0, 0, intArrayOf()),
        VersionSpec(2, 25, EccLevel.L, 34, 10, 1, 34, 0, 0, intArrayOf(6, 18)),
        VersionSpec(3, 29, EccLevel.L, 55, 15, 1, 55, 0, 0, intArrayOf(6, 22)),
        VersionSpec(4, 33, EccLevel.L, 80, 20, 1, 80, 0, 0, intArrayOf(6, 26)),
        VersionSpec(5, 37, EccLevel.L, 108, 26, 1, 108, 0, 0, intArrayOf(6, 30)),
        VersionSpec(6, 41, EccLevel.L, 136, 18, 2, 68, 0, 0, intArrayOf(6, 34)),
        VersionSpec(7, 45, EccLevel.L, 156, 20, 2, 78, 0, 0, intArrayOf(6, 22, 38)),
        VersionSpec(8, 49, EccLevel.L, 194, 24, 2, 97, 0, 0, intArrayOf(6, 24, 42)),
        VersionSpec(9, 53, EccLevel.L, 232, 30, 2, 116, 0, 0, intArrayOf(6, 26, 46)),
        VersionSpec(10, 57, EccLevel.L, 274, 18, 2, 68, 2, 69, intArrayOf(6, 28, 50))
    )

    // ISO/IEC 18004 Table 9 — ECC Level M for Versions 1..10
    private val SPECS_M = listOf(
        VersionSpec(1, 21, EccLevel.M, 16, 10, 1, 16, 0, 0, intArrayOf()),
        VersionSpec(2, 25, EccLevel.M, 28, 16, 1, 28, 0, 0, intArrayOf(6, 18)),
        VersionSpec(3, 29, EccLevel.M, 44, 26, 1, 44, 0, 0, intArrayOf(6, 22)),
        VersionSpec(4, 33, EccLevel.M, 64, 18, 2, 32, 0, 0, intArrayOf(6, 26)),
        VersionSpec(5, 37, EccLevel.M, 86, 24, 2, 43, 0, 0, intArrayOf(6, 30)),
        VersionSpec(6, 41, EccLevel.M, 108, 16, 4, 27, 0, 0, intArrayOf(6, 34)),
        VersionSpec(7, 45, EccLevel.M, 124, 18, 4, 31, 0, 0, intArrayOf(6, 22, 38)),
        VersionSpec(8, 49, EccLevel.M, 154, 22, 2, 38, 2, 39, intArrayOf(6, 24, 42)),
        VersionSpec(9, 53, EccLevel.M, 182, 22, 3, 36, 2, 37, intArrayOf(6, 26, 46)),
        VersionSpec(10, 57, EccLevel.M, 216, 26, 4, 43, 1, 44, intArrayOf(6, 28, 50))
    )

    private fun selectOptimalSpec(payloadByteCount: Int): VersionSpec {
        val specL = SPECS_L.firstOrNull { payloadByteCount <= it.maxPayloadBytes } ?: SPECS_L.last()
        val specM = SPECS_M.firstOrNull { payloadByteCount <= it.maxPayloadBytes }
        // Choose L or M whichever gives the smaller QR version; on equal version prefer M for stronger ECC
        return if (specM != null && specM.version <= specL.version) specM else specL
    }

    internal fun selectOptimalConfig(text: String): SelectedQrConfig {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val spec = selectOptimalSpec(bytes.size)
        return SelectedQrConfig(version = spec.version, size = spec.size, eccLevel = spec.eccLevel)
    }

    /**
     * Computes exact integer-dot sizing for thermal printing:
     * `modules = qrSize + quietZone * 2` (default 4-module quiet zone each side -> `qrSize + 8`),
     * `dotsPerModule = floor(maxWidthDots / modules)`.
     */
    fun computeThermalQrLayout(
        qrSize: Int,
        maxWidthDots: Int,
        quietZone: Int = 4
    ): ThermalQrLayout {
        val quiet = quietZone.coerceAtLeast(4)
        val totalModules = qrSize + quiet * 2
        val dotsPerModule = (maxWidthDots / totalModules).coerceAtLeast(1)
        return ThermalQrLayout(
            qrSize = qrSize,
            quietZone = quiet,
            totalModules = totalModules,
            dotsPerModule = dotsPerModule,
            bitmapSizeDots = totalModules * dotsPerModule
        )
    }

    fun generateMatrix(text: String): Array<BooleanArray> {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val spec = selectOptimalSpec(bytes.size)
        val payload = if (bytes.size > spec.maxPayloadBytes) bytes.copyOf(spec.maxPayloadBytes) else bytes

        val bitStream = ArrayList<Int>(spec.totalDataCodewords * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bitStream.add((value ushr i) and 1)
            }
        }

        // Mode 0100 (Byte mode) + character count indicator (8 bits for V1..V9, 16 bits for V10)
        appendBits(0b0100, 4)
        appendBits(payload.size, spec.charCountBits)
        for (b in payload) {
            appendBits(b.toInt() and 0xFF, 8)
        }

        val totalDataBits = spec.totalDataCodewords * 8
        val terminatorBits = (totalDataBits - bitStream.size).coerceIn(0, 4)
        appendBits(0, terminatorBits)
        while (bitStream.size % 8 != 0) bitStream.add(0)

        var padToggle = true
        while (bitStream.size < totalDataBits) {
            appendBits(if (padToggle) 0xEC else 0x11, 8)
            padToggle = !padToggle
        }

        val dataBytes = IntArray(spec.totalDataCodewords) { idx ->
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bitStream[idx * 8 + b]
            }
            v
        }

        // Partition into Reed-Solomon blocks (Group 1 + Group 2) and interleave per ISO/IEC 18004
        val dataBlocks = ArrayList<IntArray>(spec.group1Blocks + spec.group2Blocks)
        val eccBlocks = ArrayList<IntArray>(spec.group1Blocks + spec.group2Blocks)
        var offset = 0
        repeat(spec.group1Blocks) {
            val block = dataBytes.copyOfRange(offset, offset + spec.group1DataCodewords)
            offset += spec.group1DataCodewords
            dataBlocks.add(block)
            eccBlocks.add(computeEcc(block, spec.eccPerBlock))
        }
        repeat(spec.group2Blocks) {
            val block = dataBytes.copyOfRange(offset, offset + spec.group2DataCodewords)
            offset += spec.group2DataCodewords
            dataBlocks.add(block)
            eccBlocks.add(computeEcc(block, spec.eccPerBlock))
        }

        val totalCodewords = spec.totalDataCodewords + (dataBlocks.size * spec.eccPerBlock)
        val finalBytes = IntArray(totalCodewords)
        var outPos = 0
        val maxDataBlockLen = dataBlocks.maxOf { it.size }
        for (i in 0 until maxDataBlockLen) {
            for (block in dataBlocks) {
                if (i < block.size) {
                    finalBytes[outPos++] = block[i]
                }
            }
        }
        for (i in 0 until spec.eccPerBlock) {
            for (ecc in eccBlocks) {
                finalBytes[outPos++] = ecc[i]
            }
        }

        val n = spec.size
        val baseModules = Array(n) { BooleanArray(n) }
        val isFunction = Array(n) { BooleanArray(n) }

        fun setFunction(grid: Array<BooleanArray>, r: Int, c: Int, dark: Boolean) {
            if (r in 0 until n && c in 0 until n) {
                grid[r][c] = dark
                isFunction[r][c] = true
            }
        }

        fun drawFinder(top: Int, left: Int) {
            for (r in -1..7) {
                for (c in -1..7) {
                    val rr = top + r
                    val cc = left + c
                    if (rr in 0 until n && cc in 0 until n) {
                        val dark = (r in 0..6 && (c == 0 || c == 6)) ||
                            (c in 0..6 && (r == 0 || r == 6)) ||
                            (r in 2..4 && c in 2..4)
                        setFunction(baseModules, rr, cc, dark)
                    }
                }
            }
        }

        fun drawAlignment(centerR: Int, centerC: Int) {
            for (r in -2..2) {
                for (c in -2..2) {
                    val dark = max(abs(r), abs(c)) != 1
                    setFunction(baseModules, centerR + r, centerC + c, dark)
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, n - 7)
        drawFinder(n - 7, 0)

        for (r in spec.alignCenters) {
            for (c in spec.alignCenters) {
                if (!isFunction[r][c]) {
                    drawAlignment(r, c)
                }
            }
        }

        // Timing patterns
        for (i in 8 until n - 8) {
            setFunction(baseModules, 6, i, i % 2 == 0)
            setFunction(baseModules, i, 6, i % 2 == 0)
        }

        // Dark module
        setFunction(baseModules, n - 8, 8, true)

        // Reserve format info modules
        for (i in 0..8) {
            if (i != 6) {
                setFunction(baseModules, 8, i, false)
                setFunction(baseModules, i, 8, false)
            }
        }
        for (i in n - 8 until n) {
            setFunction(baseModules, 8, i, false)
            setFunction(baseModules, i, 8, false)
        }

        // Version information (18-bit Golay BCH) for Version >= 7
        if (spec.version >= 7) {
            val versionBits = computeVersionBits(spec.version)
            for (i in 0 until 18) {
                val bit = ((versionBits ushr i) and 1) != 0
                val a = n - 11 + (i % 3)
                val b = i / 3
                setFunction(baseModules, a, b, bit) // Bottom-left 3x6
                setFunction(baseModules, b, a, bit) // Top-right 6x3
            }
        }

        // Place data bits (zigzag upward/downward)
        val totalCodewordBits = finalBytes.size * 8
        var bitIdx = 0
        var up = true
        var col = n - 1
        while (col >= 1) {
            if (col == 6) col--
            val rows = if (up) (n - 1 downTo 0) else (0 until n)
            for (row in rows) {
                for (dc in 0..1) {
                    val c = col - dc
                    if (!isFunction[row][c]) {
                        val bit = if (bitIdx < totalCodewordBits) {
                            ((finalBytes[bitIdx ushr 3] ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else {
                            false
                        }
                        baseModules[row][c] = bit
                        bitIdx++
                    }
                }
            }
            up = !up
            col -= 2
        }

        // Evaluate all 8 ISO/IEC 18004 mask patterns and pick the lowest penalty for crisp scanning
        var bestGrid: Array<BooleanArray>? = null
        var bestPenalty = Int.MAX_VALUE
        for (maskId in 0..7) {
            val candidate = Array(n) { r -> baseModules[r].copyOf() }
            for (r in 0 until n) {
                for (c in 0 until n) {
                    if (!isFunction[r][c] && shouldFlipMask(maskId, r, c)) {
                        candidate[r][c] = !candidate[r][c]
                    }
                }
            }
            writeFormatBits(candidate, n, computeFormatBits(spec.eccLevel.formatBits, maskId))
            val penalty = computeMaskPenalty(candidate, n)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestGrid = candidate
            }
        }

        return bestGrid!!
    }

    /**
     * Generates a crisp integer-dot pure black-on-white QR Bitmap for thermal printers:
     * `modules = qrSize + 8` (4-module quiet zone on each side),
     * `dotsPerModule = floor(maxWidthDots / modules)`, never smoothed or resampled.
     */
    fun generateBitmapForThermalWidth(
        text: String,
        maxWidthDots: Int,
        quietZone: Int = 4
    ): Bitmap {
        val matrix = generateMatrix(text)
        val layout = computeThermalQrLayout(
            qrSize = matrix.size,
            maxWidthDots = maxWidthDots,
            quietZone = quietZone
        )
        return renderMatrixToPureMonoBitmap(
            matrix = matrix,
            quietZone = layout.quietZone,
            dotsPerModule = layout.dotsPerModule
        )
    }

    /**
     * Generates a crisp integer-scaled monochrome QR Bitmap for on-screen display or printing.
     */
    fun generateBitmap(
        text: String,
        pixelSize: Int = 512,
        quietZone: Int = 4,
        minCellPx: Int = 3
    ): Bitmap {
        val matrix = generateMatrix(text)
        val n = matrix.size
        val quiet = quietZone.coerceAtLeast(2)
        val total = n + quiet * 2
        val cell = (pixelSize / total).coerceAtLeast(minCellPx)
        return renderMatrixToPureMonoBitmap(matrix = matrix, quietZone = quiet, dotsPerModule = cell)
    }

    private fun renderMatrixToPureMonoBitmap(
        matrix: Array<BooleanArray>,
        quietZone: Int,
        dotsPerModule: Int
    ): Bitmap {
        val n = matrix.size
        val total = n + quietZone * 2
        val bmpSize = total * dotsPerModule
        val bitmap = Bitmap.createBitmap(bmpSize, bmpSize, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(bmpSize * bmpSize) { Color.WHITE }
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (matrix[r][c]) {
                    val startX = (c + quietZone) * dotsPerModule
                    val startY = (r + quietZone) * dotsPerModule
                    for (py in startY until startY + dotsPerModule) {
                        val rowOff = py * bmpSize
                        for (px in startX until startX + dotsPerModule) {
                            pixels[rowOff + px] = Color.BLACK
                        }
                    }
                }
            }
        }
        bitmap.setPixels(pixels, 0, bmpSize, 0, 0, bmpSize, bmpSize)
        return bitmap
    }

    private fun shouldFlipMask(maskId: Int, r: Int, c: Int): Boolean = when (maskId) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
        7 -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
        else -> false
    }

    private fun writeFormatBits(modules: Array<BooleanArray>, n: Int, formatBits: Int) {
        for (i in 0..5) modules[8][i] = ((formatBits ushr (14 - i)) and 1) != 0
        modules[8][7] = ((formatBits ushr (14 - 6)) and 1) != 0
        modules[8][8] = ((formatBits ushr (14 - 7)) and 1) != 0
        modules[7][8] = ((formatBits ushr (14 - 8)) and 1) != 0
        for (i in 9..14) modules[14 - i][8] = ((formatBits ushr (14 - i)) and 1) != 0

        for (i in 0..7) modules[n - 1 - i][8] = ((formatBits ushr (14 - i)) and 1) != 0
        for (i in 8..14) modules[8][n - 15 + i] = ((formatBits ushr (14 - i)) and 1) != 0
    }

    private fun computeMaskPenalty(modules: Array<BooleanArray>, n: Int): Int {
        var penalty = 0

        // Rule 1: runs of >= 5 same-colored modules in rows and columns
        for (r in 0 until n) {
            var runColor = modules[r][0]
            var runLen = 1
            for (c in 1 until n) {
                if (modules[r][c] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = modules[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (c in 0 until n) {
            var runColor = modules[0][c]
            var runLen = 1
            for (r in 1 until n) {
                if (modules[r][c] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = modules[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }

        // Rule 2: 2x2 blocks of same color
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val color = modules[r][c]
                if (color == modules[r][c + 1] && color == modules[r + 1][c] && color == modules[r + 1][c + 1]) {
                    penalty += 3
                }
            }
        }

        // Rule 3: finder-like patterns (1:1:3:1:1 with 4 light modules on either side)
        for (r in 0 until n) {
            for (c in 0 until n - 10) {
                if (matchesFinderLikeRow(modules, r, c)) penalty += 40
            }
        }
        for (c in 0 until n) {
            for (r in 0 until n - 10) {
                if (matchesFinderLikeCol(modules, r, c)) penalty += 40
            }
        }

        // Rule 4: balance of dark vs light modules
        var darkCount = 0
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (modules[r][c]) darkCount++
            }
        }
        val total = n * n
        val k = (abs(darkCount * 20 - total * 10) + total - 1) / total - 1
        if (k > 0) penalty += k * 10

        return penalty
    }

    private fun matchesFinderLikeRow(m: Array<BooleanArray>, r: Int, c: Int): Boolean {
        val p1 = m[r][c] && !m[r][c + 1] && m[r][c + 2] && m[r][c + 3] && m[r][c + 4] && !m[r][c + 5] && m[r][c + 6] &&
            !m[r][c + 7] && !m[r][c + 8] && !m[r][c + 9] && !m[r][c + 10]
        val p2 = !m[r][c] && !m[r][c + 1] && !m[r][c + 2] && !m[r][c + 3] &&
            m[r][c + 4] && !m[r][c + 5] && m[r][c + 6] && m[r][c + 7] && m[r][c + 8] && !m[r][c + 9] && m[r][c + 10]
        return p1 || p2
    }

    private fun matchesFinderLikeCol(m: Array<BooleanArray>, r: Int, c: Int): Boolean {
        val p1 = m[r][c] && !m[r + 1][c] && m[r + 2][c] && m[r + 3][c] && m[r + 4][c] && !m[r + 5][c] && m[r + 6][c] &&
            !m[r + 7][c] && !m[r + 8][c] && !m[r + 9][c] && !m[r + 10][c]
        val p2 = !m[r][c] && !m[r + 1][c] && !m[r + 2][c] && !m[r + 3][c] &&
            m[r + 4][c] && !m[r + 5][c] && m[r + 6][c] && m[r + 7][c] && m[r + 8][c] && !m[r + 9][c] && m[r + 10][c]
        return p1 || p2
    }

    private fun computeEcc(data: IntArray, eccCount: Int): IntArray {
        val gen = generatorPoly(eccCount)
        val result = IntArray(eccCount)
        for (d in data) {
            val factor = d xor result[0]
            System.arraycopy(result, 1, result, 0, eccCount - 1)
            result[eccCount - 1] = 0
            if (factor != 0) {
                for (i in 0 until eccCount) {
                    result[i] = result[i] xor gfMul(gen[i], factor)
                }
            }
        }
        return result
    }

    private fun generatorPoly(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = gfMul(result[j], root)
                if (j + 1 < degree) {
                    result[j] = result[j] xor result[j + 1]
                }
            }
            root = gfMul(root, 2)
        }
        return result
    }

    private fun gfMul(x: Int, y: Int): Int {
        if (x == 0 || y == 0) return 0
        return EXP[LOG[x] + LOG[y]]
    }

    internal fun computeFormatBits(eccLevelBits: Int, maskPattern: Int): Int {
        val data = (eccLevelBits shl 3) or maskPattern
        var rem = data shl 10
        for (i in 4 downTo 0) {
            if (((rem ushr (i + 10)) and 1) != 0) {
                rem = rem xor (0x537 shl i)
            }
        }
        return ((data shl 10) or rem) xor 0x5412
    }

    internal fun computeVersionBits(version: Int): Int {
        var rem = version shl 12
        for (i in 5 downTo 0) {
            if (((rem ushr (i + 12)) and 1) != 0) {
                rem = rem xor (0x1F25 shl i)
            }
        }
        return (version shl 12) or rem
    }
}
