package com.example.util

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.util.Log
import com.example.ui.screens.StorePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*

enum class PrintSpeed(
    val id: String,
    val labelEn: String,
    val labelBn: String,
    val descriptionEn: String,
    val descriptionBn: String,
    val chunkSize: Int,
    val delayMs: Long,
    val heatingInterval: Byte
) {
    SLOW(
        id = "SLOW",
        labelEn = "Slow (Max Dwell Time / Dark)",
        labelBn = "ধীর (সর্বোচ্চ হিট ডুয়েলিং / ডার্ক)",
        descriptionEn = "128B chunks, 15ms delay — maximizes thermal head heating dwell time for faint/budget printers",
        descriptionBn = "১২৮-বাইট চাঙ্ক, ১৫মি.সে. বিরতি — প্রিন্টার হেডকে পর্যাপ্ত তাপ দিয়ে সর্বোচ্চ গাঢ় প্রিন্ট দেয়",
        chunkSize = 128,
        delayMs = 15L,
        heatingInterval = 4.toByte()
    ),
    NORMAL(
        id = "NORMAL",
        labelEn = "Normal",
        labelBn = "স্বাভাবিক",
        descriptionEn = "256B chunks, 5ms delay",
        descriptionBn = "২৫৬-বাইট চাঙ্ক, ৫মি.সে. বিরতি",
        chunkSize = 256,
        delayMs = 5L,
        heatingInterval = 2.toByte()
    ),
    FAST(
        id = "FAST",
        labelEn = "Fast",
        labelBn = "দ্রুত",
        descriptionEn = "512B chunks, 0ms delay",
        descriptionBn = "৫১২-বাইট চাঙ্ক, ০মি.সে. বিরতি",
        chunkSize = 512,
        delayMs = 0L,
        heatingInterval = 1.toByte()
    );

    companion object {
        fun fromId(id: String?): PrintSpeed = when (id?.uppercase()) {
            "SLOW" -> SLOW
            "FAST" -> FAST
            else -> NORMAL
        }
    }
}

object LabelPrinter {

    /**
     * Replacement adapter for the old app's StoreInfoManager defaults:
     * thermalPrinterDensity = "150", thermalThreshold = 150,
     * thermalPrintSpeed = PrintSpeed.NORMAL, labelStyle = "MODERN", TSPL, 50x25mm, gap 2mm.
     */
    private object StoreInfoManager {
        @Volatile var thermalPrinterDensity: String = "150"
        @Volatile var thermalThreshold: Int = 150
        @Volatile var thermalPrintSpeed: PrintSpeed = PrintSpeed.NORMAL
        @Volatile var thermalFeedLines: Int = 2
        @Volatile var thermalRasterDilation: Boolean = false
        @Volatile var thermalReceiptFontSize: String = "LARGE"
        @Volatile var storeName: String = "Kali Mata Variety Store"

        fun syncFromContext(context: Context) {
            storeName = StorePreferences.getStoreName(context).ifBlank { "Kali Mata Variety Store" }
            thermalFeedLines = StorePreferences.getPaperFeedLines(context)
        }
    }

    private object DateUtils {
        private val EXPIRY_INPUT_PATTERNS = listOf(
            "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "yyyy/MM/dd",
            "dd/MM/yy", "dd-MM-yy", "d/M/yyyy", "d-M-yyyy", "dd MMM yyyy"
        )

        fun parseExpiryCalendar(raw: String?): Calendar? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank()) return null
            for (pattern in EXPIRY_INPUT_PATTERNS) {
                try {
                    val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                    val date = sdf.parse(trimmed) ?: continue
                    return Calendar.getInstance().apply {
                        time = date
                        if (get(Calendar.YEAR) in 0..99) {
                            set(Calendar.YEAR, get(Calendar.YEAR) + 2000)
                        }
                    }
                } catch (_: Exception) {
                }
            }
            return null
        }

        fun formatExpiryDisplay(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank()) return ""
            val cal = parseExpiryCalendar(trimmed) ?: return trimmed
            return "%02d/%02d/%04d".format(
                cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.YEAR)
            )
        }
    }

    private object PdfReceiptHelper {
        private val EAN_L_CODES = arrayOf(
            "0001101", "0011001", "0010011", "0111101", "0100011",
            "0110001", "0101111", "0111011", "0110111", "0001011"
        )

        private val EAN_FIRST_PARITY = arrayOf(
            "LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG",
            "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"
        )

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

        private fun eanRCode(digit: Int): String =
            EAN_L_CODES[digit].map { if (it == '1') '0' else '1' }.joinToString("")

        private fun eanGCode(digit: Int): String = eanRCode(digit).reversed()

        private fun encodeEan13Modules(code: String): List<Boolean> {
            val bits = StringBuilder(95)
            bits.append("101")
            val parity = EAN_FIRST_PARITY[code[0] - '0']
            for (i in 1..6) {
                val d = code[i] - '0'
                bits.append(if (parity[i - 1] == 'L') EAN_L_CODES[d] else eanGCode(d))
            }
            bits.append("01010")
            for (i in 7..12) {
                bits.append(eanRCode(code[i] - '0'))
            }
            bits.append("101")
            return bits.map { it == '1' }
        }

        private fun encodeEan8Modules(code: String): List<Boolean> {
            val bits = StringBuilder(67)
            bits.append("101")
            for (i in 0..3) {
                bits.append(EAN_L_CODES[code[i] - '0'])
            }
            bits.append("01010")
            for (i in 4..7) {
                bits.append(eanRCode(code[i] - '0'))
            }
            bits.append("101")
            return bits.map { it == '1' }
        }

        private fun findConsecutiveDigits(value: String, start: Int): Int {
            var count = 0
            var idx = start
            while (idx < value.length && value[idx] in '0'..'9') {
                count++
                idx++
            }
            return count
        }

        private fun encodeCode128Modules(contents: String): List<Boolean> {
            val patterns = mutableListOf<Int>()
            var checkSum = 0
            var checkWeight = 1
            var codeSet = 0
            var position = 0

            while (position < contents.length) {
                val requiredDigits = if (codeSet == 99) 2 else 4
                val digitCount = findConsecutiveDigits(contents, position)
                val newCodeSet = if (digitCount >= requiredDigits) 99 else 100

                val patternIndex = if (newCodeSet == codeSet) {
                    if (codeSet == 100) {
                        val c = contents[position].code - ' '.code
                        position++
                        c.coerceIn(0, 95)
                    } else {
                        val twoDigits = contents.substring(position, position + 2).toInt()
                        position += 2
                        twoDigits
                    }
                } else {
                    if (codeSet == 0) {
                        if (newCodeSet == 100) 104 else 105
                    } else {
                        newCodeSet
                    }.also {
                        codeSet = newCodeSet
                    }
                }

                patterns.add(patternIndex)
                checkSum += patternIndex * checkWeight
                if (position != 0) {
                    checkWeight++
                }
            }

            checkSum %= 103
            patterns.add(checkSum)
            patterns.add(106)

            val modules = ArrayList<Boolean>(patterns.size * 11 + 2)
            for (sym in patterns) {
                val widths = CODE128_PATTERNS[sym]
                var isBar = true
                for (ch in widths) {
                    val w = ch - '0'
                    repeat(w) { modules.add(isBar) }
                    isBar = !isBar
                }
            }
            return modules
        }

        fun generate1DBarcodeBitmap(text: String, width: Int, height: Int): Bitmap? {
            return try {
                val clean = text.trim()
                if (clean.isEmpty() || width <= 0 || height <= 0) return null

                val compact = clean.replace(" ", "")
                val (modules, defaultMargin) = when {
                    isValidEan13(compact) -> encodeEan13Modules(compact) to 9
                    isValidUpcA(compact) -> encodeEan13Modules("0$compact") to 9
                    isValidEan8(compact) -> encodeEan8Modules(compact) to 9
                    else -> encodeCode128Modules(clean) to 10
                }
                if (modules.isEmpty()) return null

                val inputWidth = modules.size
                val fullWidth = inputWidth + defaultMargin
                val outputWidth = maxOf(width, fullWidth)
                val multiple = (outputWidth / fullWidth).coerceAtLeast(1)
                val leftPadding = (outputWidth - (inputWidth * multiple)) / 2

                val bitmap = Bitmap.createBitmap(outputWidth, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)

                val barPaint = Paint().apply {
                    color = Color.BLACK
                    isAntiAlias = false
                    style = Paint.Style.FILL
                }

                var outputX = leftPadding
                for (isBar in modules) {
                    if (isBar) {
                        canvas.drawRect(
                            outputX.toFloat(),
                            0f,
                            (outputX + multiple).toFloat(),
                            height.toFloat(),
                            barPaint
                        )
                    }
                    outputX += multiple
                }
                bitmap
            } catch (_: Throwable) {
                null
            }
        }
    }

    data class BluetoothPrinterDevice(
        val name: String,
        val address: String
    )

    // --- Hardware Mode Command Byte Sequences (Dual-Mode / 2-in-1 Printers) ---

    /**
     * Explicit Receipt Mode command sequence:
     * 1. 1F 1B 1F 80 04 05 05: Vendor hardware switch to Continuous Receipt Mode (Xprinter / POS / Seznik clones)
     * 2. 1B 53: ESC S (Select Standard Continuous Receipt Mode)
     * 3. 1B 40: ESC @ (Initialize printer to standard receipt defaults)
     * 4. 1B 63 30 00: ESC c 0 0 (Disable paper label gap sensor)
     * 5. 1B 32: ESC 2 (Reset default 1/6-inch line spacing)
     */
    val ESC_RECEIPT_MODE_PREFIX = byteArrayOf(
        0x1F, 0x1B, 0x1F, 0x80.toByte(), 0x04, 0x05, 0x05,
        0x1B, 0x53,
        0x1B, 0x40,
        0x1B, 0x63, 0x30, 0x00,
        0x1B, 0x32
    )

    /**
     * Clean ESC/POS label initialization:
     * 1B 40 : ESC @ (Reset printer state to standard mode)
     * 1B 33 00 : ESC 3 0 (Set line spacing to 0 dots for seamless raster graphics)
     * Never sends test print / hex-dump commands (like 1D 28 41) or non-standard vendor bytes.
     */
    val ESC_LABEL_INIT = byteArrayOf(
        0x1B, 0x40,
        0x1B, 0x33, 0x00
    )

    @Deprecated("Use ESC_LABEL_INIT for clean label printing without hex-dump corruptions")
    val ESC_LABEL_MODE_PREFIX = ESC_LABEL_INIT

    /**
     * Discrete Label Gap Feed command:
     * 1D 0C: GS FF (Print buffered data and feed marked paper to the start of the next label)
     * Tells the printer's optical sensor to advance until the die-cut gap boundary is sensed.
     */
    val ESC_FEED_TO_GAP = byteArrayOf(0x1D, 0x0C)

    /**
     * Tracked hardware printer operating mode.
     * Starts as RECEIPT by default.
     * Only transitions to LABEL when a label print or label calibration command is actually dispatched.
     */
    enum class PrinterMode {
        RECEIPT,
        LABEL
    }

    @Volatile
    var currentPrinterMode: PrinterMode = PrinterMode.RECEIPT

    // --- Hybrid Native-Text + Bitmap Printing Data Structures & Classifiers ---

    sealed class HybridReceiptLine {
        data class TextLine(
            val text: String,
            val alignment: Int = 0, // 0=Left, 1=Center, 2=Right
            val isBold: Boolean = false,
            val isTitle: Boolean = false,
            val isSubtitle: Boolean = false
        ) : HybridReceiptLine()

        data class TwoColumnLine(
            val left: String,
            val right: String,
            val isBold: Boolean = false
        ) : HybridReceiptLine()

        data class ThreeColumnLine(
            val col1: String,
            val col2: String,
            val col3: String,
            val isBold: Boolean = false
        ) : HybridReceiptLine()

        data class Divider(
            val isDashed: Boolean = false,
            val isDouble: Boolean = false
        ) : HybridReceiptLine()

        data class ImageBlock(
            val bitmap: Bitmap,
            val isBarcode: Boolean = false,
            val isQrCode: Boolean = false
        ) : HybridReceiptLine()
    }

    enum class DarknessPreset {
        LIGHT, NORMAL, DARK, EXTRA_DARK
    }

    fun resolveDarknessPreset(density: String): DarknessPreset {
        val upper = density.trim().uppercase()
        val num = density.toIntOrNull()
        return when {
            upper == "LIGHT" -> DarknessPreset.LIGHT
            upper == "NORMAL" -> DarknessPreset.NORMAL
            upper == "DARK" -> DarknessPreset.DARK
            upper == "EXTRA_DARK" -> DarknessPreset.EXTRA_DARK
            num != null -> when {
                num < 140 -> DarknessPreset.LIGHT
                num < 160 -> DarknessPreset.NORMAL
                num < 175 -> DarknessPreset.DARK
                else -> DarknessPreset.EXTRA_DARK
            }
            else -> DarknessPreset.NORMAL
        }
    }

    /**
     * Line classifier for hybrid printing:
     * Returns true if the string consists solely of ASCII/Latin characters, digits,
     * punctuation, and common currency symbols (like ₹, €, $).
     * Returns false if the string contains Bengali or any other non-Latin Unicode characters.
     */
    fun isNativeTextLine(text: String): Boolean {
        if (text.isEmpty()) return true
        var i = 0
        while (i < text.length) {
            val codePoint = text.codePointAt(i)
            // Check for Bengali Unicode block (0x0980 - 0x09FF)
            if (codePoint in 0x0980..0x09FF) {
                return false
            }
            // Check for other complex non-Latin scripts (Devanagari, Arabic, CJK, etc.)
            if (codePoint in 0x0900..0x0D7F || // Indic blocks
                codePoint in 0x0600..0x06FF || // Arabic
                codePoint in 0x4E00..0x9FFF || // CJK Ideographs
                codePoint in 0x1F300..0x1F9FF // Emoji
            ) {
                return false
            }
            // Common ASCII & Latin-1 & Currency & Punctuation allowed
            val isAllowed = (codePoint in 0x20..0x7E) ||
                    codePoint == 0x0A || codePoint == 0x0D || codePoint == 0x09 ||
                    codePoint == 0x20B9 || // ₹ Indian Rupee
                    codePoint == 0x20AC || // € Euro
                    codePoint in 0x00A0..0x00FF || // Latin-1
                    codePoint in 0x2010..0x2027 // Hyphens, quotes, bullets
            if (!isAllowed) {
                return false
            }
            i += Character.charCount(codePoint)
        }
        return true
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothPrinterDevice> {
        return try {
            val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
            val paired = bluetoothAdapter?.bondedDevices ?: emptySet()
            paired.mapNotNull { device ->
                try {
                    BluetoothPrinterDevice(
                        name = device.name ?: "Unknown Device",
                        address = device.address
                    )
                } catch (e: SecurityException) {
                    null
                } catch (e: Throwable) {
                    null
                }
            }
        } catch (e: SecurityException) {
            emptyList()
        } catch (e: Throwable) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendBytesToPrinter(
        deviceAddress: String,
        data: ByteArray,
        onStatusChange: ((String) -> Unit)? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val bluetoothAdapter: BluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
            ?: return@withContext Result.failure(Exception("Bluetooth is not supported on this device"))

        if (!bluetoothAdapter.isEnabled) {
            return@withContext Result.failure(Exception("Bluetooth is turned off. Please enable Bluetooth in your device settings."))
        }

        val device: BluetoothDevice = try {
            bluetoothAdapter.getRemoteDevice(deviceAddress)
        } catch (e: Exception) {
            return@withContext Result.failure(Exception("Invalid printer Bluetooth address: $deviceAddress"))
        }

        val uuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB") // Standard SerialPortServiceClass_UUID

        // Adaptive draining delay based on raster payload size to ensure the printer platen motor
        // finishes printing and clearing the tear bar before closing the Bluetooth RFCOMM socket.
        val waitDelayMs = ((data.size / 10).coerceIn(2000, 4500)).toLong()

        val speed = StoreInfoManager.thermalPrintSpeed
        // ESC 7 n1 n2 n3 = 0x1B 0x37
        // n1 = max heating dots (7)
        // n2 = heating time (default ~100, higher = darker but slower)
        // n3 = heating interval (Slow=4, Normal=2, Fast=1)
        val heatingCommand = byteArrayOf(0x1B, 0x37, 0x07, 100.toByte(), speed.heatingInterval)

        fun writePayloadSafely(stream: OutputStream, payload: ByteArray) {
            val chunkSize = speed.chunkSize
            var offset = 0
            while (offset < payload.size) {
                val len = Math.min(chunkSize, payload.size - offset)
                stream.write(payload, offset, len)
                stream.flush()
                offset += len
                if (speed.delayMs > 0 && offset < payload.size) {
                    try { Thread.sleep(speed.delayMs) } catch (_: Exception) {}
                }
            }
        }

        suspend fun attemptSocketConnection(): Result<Boolean> {
            var socket: BluetoothSocket? = null
            var outputStream: OutputStream? = null
            return try {
                socket = device.createRfcommSocketToServiceRecord(uuid)
                socket.connect()
                outputStream = socket.outputStream

                // Only reset to RECEIPT mode if the printer was actually switched to Label mode earlier in the session
                if (currentPrinterMode == PrinterMode.LABEL) {
                    Log.i("LabelPrinter", "Printer state is LABEL. Restoring to RECEIPT mode...")
                    outputStream.write(byteArrayOf(0x1B, 0x40)) // ESC @ (Reset to defaults)
                    outputStream.write(byteArrayOf(0x1B, 0x32)) // ESC 2 (Default line spacing)
                    outputStream.flush()
                    kotlinx.coroutines.delay(100)
                    currentPrinterMode = PrinterMode.RECEIPT
                }
                // Send the ESC/POS heating command once at connection time
                outputStream.write(heatingCommand)
                outputStream.flush()

                writePayloadSafely(outputStream, data)
                kotlinx.coroutines.delay(waitDelayMs)
                try { socket.close() } catch (_: Exception) {}
                Result.success(true)
            } catch (e: Exception) {
                try { outputStream?.close() } catch (_: Exception) {}
                try { socket?.close() } catch (_: Exception) {}

                // Fallback attempt with reflection for non-standard ESC/POS chips
                try {
                    val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    socket = m.invoke(device, 1) as? BluetoothSocket
                    socket?.connect()
                    outputStream = socket?.outputStream
                    if (outputStream != null) {
                        // Only reset to RECEIPT mode if the printer was actually switched to Label mode earlier in the session
                        if (currentPrinterMode == PrinterMode.LABEL) {
                            Log.i("LabelPrinter", "Printer state is LABEL. Restoring to RECEIPT mode (fallback socket)...")
                            outputStream.write(byteArrayOf(0x1B, 0x40)) // ESC @ (Reset to defaults)
                            outputStream.write(byteArrayOf(0x1B, 0x32)) // ESC 2 (Default line spacing)
                            outputStream.flush()
                            kotlinx.coroutines.delay(100)
                            currentPrinterMode = PrinterMode.RECEIPT
                        }
                        // Send the ESC/POS heating command once at connection time
                        outputStream.write(heatingCommand)
                        outputStream.flush()

                        writePayloadSafely(outputStream, data)
                        kotlinx.coroutines.delay(waitDelayMs)
                        try { socket?.close() } catch (_: Exception) {}
                        Result.success(true)
                    } else {
                        Result.failure(e)
                    }
                } catch (fallbackEx: Exception) {
                    try { outputStream?.close() } catch (_: Exception) {}
                    try { socket?.close() } catch (_: Exception) {}
                    Result.failure(e)
                }
            }
        }

        // Attempt 1
        val firstResult = attemptSocketConnection()
        if (firstResult.isSuccess) {
            return@withContext firstResult
        }

        // Auto-reconnect retry: If connection failed or dropped mid-print, wait and retry once automatically
        onStatusChange?.invoke("Reconnecting to printer...")
        kotlinx.coroutines.delay(800)

        val retryResult = attemptSocketConnection()
        if (retryResult.isSuccess) {
            return@withContext retryResult
        }

        val deviceName = try { device.name ?: deviceAddress } catch (_: Exception) { deviceAddress }
        Result.failure(
            Exception("Could not connect to printer \"$deviceName\" ($deviceAddress). Please make sure the printer is turned on, sufficiently charged, and within Bluetooth range.")
        )
    }

    suspend fun testConnection(deviceAddress: String): Result<Boolean> = withContext(Dispatchers.IO) {
        // Send ESC @ (Printer Init Command - 2 bytes)
        val pingData = byteArrayOf(0x1B, 0x40)
        sendBytesToPrinter(deviceAddress, pingData)
    }

    // ===== PART 2: dilateBitmap =====
    fun dilateBitmap(source: Bitmap, thresholdVal: Int = 180): Bitmap {
        return try {
            val width = source.width
            val height = source.height
            if (width <= 0 || height <= 0) return source

            val srcPixels = IntArray(width * height)
            source.getPixels(srcPixels, 0, width, 0, 0, width, height)

            // 1. Identify all black pixels based on luminance and alpha
            val isBlack = BooleanArray(width * height)
            var hasAnyBlack = false
            for (i in 0 until width * height) {
                val color = srcPixels[i]
                val alpha = (color ushr 24) and 0xFF
                if (alpha > 30) {
                    val r = (color shr 16) and 0xFF
                    val g = (color shr 8) and 0xFF
                    val b = color and 0xFF
                    val effR = (r * alpha + 255 * (255 - alpha)) / 255
                    val effG = (g * alpha + 255 * (255 - alpha)) / 255
                    val effB = (b * alpha + 255 * (255 - alpha)) / 255
                    val lum = (effR * 299 + effG * 587 + effB * 114) / 1000
                    if (lum < thresholdVal) {
                        isBlack[i] = true
                        hasAnyBlack = true
                    }
                }
            }

            if (!hasAnyBlack) {
                return source
            }

            // 2. Horizontal 1-dot dilation (1 dot rightward): thickens vertical strokes like ESC G / double-strike
            // without closing vertical loops/counters in glyphs (prevents 'e', 'a', 'o', '0' from becoming solid black blobs).
            val outBlack = isBlack.clone()
            for (y in 0 until height) {
                val yOffset = y * width
                for (x in 0 until width - 1) {
                    if (isBlack[yOffset + x]) {
                        outBlack[yOffset + x + 1] = true
                    }
                }
            }

            // 3. Construct 1-bit high-contrast output bitmap (0xFF000000 for black, 0xFFFFFFFF for white)
            val outPixels = IntArray(width * height)
            for (i in 0 until width * height) {
                outPixels[i] = if (outBlack[i]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
            Bitmap.createBitmap(outPixels, width, height, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            source
        }
    }

    // ===== PART 3: raster, EAN-13, ellipsizeText, formatExpiryDate, printBarcodeLabels, generateBarcodeLabelBitmap, raw raster =====
    fun evaluateThermalDensityStatus(
        percentage: Double,
        expectedMin: Double = 5.0,
        expectedMax: Double = 22.0
    ): String {
        return when {
            percentage in expectedMin..expectedMax -> "PASS"
            percentage < (expectedMin - 2.5) || percentage > (expectedMax + 6.0) -> "FAIL"
            else -> "WARN"
        }
    }

    private fun generateQrBitmap(text: String, size: Int): Bitmap? {
        return QrCodeGenerator.generateBitmap(text, pixelSize = size)
    }

    private fun drawDashedLine(canvas: Canvas, startX: Float, y: Float, endX: Float, paint: Paint) {
        val dashWidth = 8f
        val gapWidth = 4f
        var currentX = startX
        while (currentX < endX) {
            val nextX = Math.min(currentX + dashWidth, endX)
            canvas.drawLine(currentX, y, nextX, y, paint)
            currentX += dashWidth + gapWidth
        }
    }

    // --- ESC/POS Raster Conversion (`GS v 0`) with High-Density Thermal Heating ---

    fun bitmapToEscPosRaster(
        sourceBitmap: Bitmap,
        widthDots: Int,
        feedLines: Int = StoreInfoManager.thermalFeedLines,
        threshold: Int = StoreInfoManager.thermalThreshold,
        isBengali: Boolean = false
    ): ByteArray {
        // Ensure source bitmap perfectly matches widthDots to avoid distortion (nearest-neighbor to avoid interpolation blur)
        val scaled = if (sourceBitmap.width != widthDots) {
            val scaledHeight = ((sourceBitmap.height.toFloat() / sourceBitmap.width.toFloat()) * widthDots).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(sourceBitmap, widthDots, scaledHeight, false)
        } else {
            sourceBitmap
        }

        val bitmap = if (StoreInfoManager.thermalRasterDilation && !isBengali) {
            dilateBitmap(scaled, threshold.coerceIn(0, 255))
        } else {
            scaled
        }

        val height = bitmap.height
        val totalHeight = height
        val bytesPerLine = widthDots / 8
        val baos = ByteArrayOutputStream()

        // 1. Initialize printer to standard defaults (ESC @) - no vendor mode switch prefix
        baos.write(byteArrayOf(0x1B, 0x40))

        // 2. ESC 7 - Set optimal heating parameters: n1=7, n2=100, n3=heating interval from speed preset
        val speed = StoreInfoManager.thermalPrintSpeed
        baos.write(byteArrayOf(0x1B, 0x37, 0x07, 100.toByte(), speed.heatingInterval))

        // 3. DC2 # - Set thermal print density (0x14 = standard)
        baos.write(byteArrayOf(0x12, 0x23, 0x14.toByte()))

        // 4. Set line spacing to 0 for continuous raster
        baos.write(byteArrayOf(0x1B, 0x33, 0x00))

        val chunkHeight = if (widthDots == 384) 64 else 128
        var y = 0
        val thresholdVal = threshold.coerceIn(0, 255)
        while (y < totalHeight) {
            val currentChunkHeight = Math.min(chunkHeight, totalHeight - y)

            val xL = (bytesPerLine and 0xFF).toByte()
            val xH = ((bytesPerLine shr 8) and 0xFF).toByte()
            val yL = (currentChunkHeight and 0xFF).toByte()
            val yH = ((currentChunkHeight shr 8) and 0xFF).toByte()

            baos.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00, xL, xH, yL, yH))

            val pixels = IntArray(widthDots * currentChunkHeight)
            if (y < height) {
                val availableRows = Math.min(currentChunkHeight, height - y)
                bitmap.getPixels(pixels, 0, widthDots, 0, y, widthDots, availableRows)
            }

            for (row in 0 until currentChunkHeight) {
                for (colByte in 0 until bytesPerLine) {
                    var byteVal = 0
                    for (bit in 0..7) {
                        val x = colByte * 8 + bit
                        if (x < widthDots) {
                            val pixel = pixels[row * widthDots + x]
                            val alpha = (pixel ushr 24) and 0xFF
                            val r = (pixel shr 16) and 0xFF
                            val g = (pixel shr 8) and 0xFF
                            val b = pixel and 0xFF
                            // Accurate alpha compositing onto white background
                            val effR = (r * alpha + 255 * (255 - alpha)) / 255
                            val effG = (g * alpha + 255 * (255 - alpha)) / 255
                            val effB = (b * alpha + 255 * (255 - alpha)) / 255
                            val luminance = (effR * 299 + effG * 587 + effB * 114) / 1000

                            // Hard threshold: if luminance < threshold → black, else → white. No error diffusion.
                            if (luminance < thresholdVal) {
                                byteVal = byteVal or (1 shl (7 - bit))
                            }
                        }
                    }
                    baos.write(byteVal)
                }
            }
            y += currentChunkHeight
        }

        // Reset line spacing (ESC 2)
        baos.write(byteArrayOf(0x1B, 0x32))

        // Paper feed: Reset line spacing (ESC 2) and feed linesToFeed lines using LF (0x0A) and ESC d n
        if (feedLines > 0) {
            val linesToFeed = feedLines.coerceIn(1, 8)
            repeat(linesToFeed) {
                baos.write(0x0A)
            }
            baos.write(byteArrayOf(0x1B, 0x64, linesToFeed.toByte()))
        }

        return baos.toByteArray()
    }

    fun bitmapToEscPosRaster(
        sourceBitmap: Bitmap,
        widthDots: Int,
        feedLines: Int = StoreInfoManager.thermalFeedLines,
        density: String
    ): ByteArray {
        val parsedThreshold = density.toIntOrNull() ?: when (density.uppercase()) {
            "LIGHT" -> 130
            "NORMAL" -> 150
            "DARK" -> 165
            "EXTRA_DARK" -> 180
            else -> StoreInfoManager.thermalThreshold
        }
        return bitmapToEscPosRaster(sourceBitmap, widthDots, feedLines, parsedThreshold)
    }

    suspend fun calibrateLabelPrinter(
        context: Context,
        deviceAddress: String,
        protocol: String = "TSPL",
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2
    ): Result<Boolean> {
        if (!ThermalPrintingService.hasBluetoothPermission(context)) {
            return Result.failure(SecurityException("Bluetooth permission not granted"))
        }
        StoreInfoManager.syncFromContext(context)
        return calibrateLabelPrinter(
            deviceAddress = deviceAddress,
            protocol = protocol,
            widthMm = widthMm,
            heightMm = heightMm,
            gapMm = gapMm
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun calibrateLabelPrinter(
        deviceAddress: String,
        protocol: String = "TSPL",
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        var socket: BluetoothSocket? = null
        var outputStream: OutputStream? = null
        try {
            val bluetoothAdapter: BluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
                ?: return@withContext Result.failure(Exception("Bluetooth not supported"))

            val device: BluetoothDevice = bluetoothAdapter.getRemoteDevice(deviceAddress)
            socket = ThermalPrintingService.connectBluetoothSocket(device)
            outputStream = socket.outputStream
            currentPrinterMode = PrinterMode.LABEL

            if (protocol.equals("TSPL", ignoreCase = true)) {
                // TSPL Gap detect & Form feed calibration sequence
                val cmd = "SIZE $widthMm mm, $heightMm mm\r\n" +
                        "GAP $gapMm mm, 0 mm\r\n" +
                        "AUTODETECT\r\n" +
                        "GAPDETECT\r\n" +
                        "FORMFEED\r\n"
                outputStream.write(cmd.toByteArray(Charsets.US_ASCII))
            } else {
                // ESC/POS Label Mode: Send clean label init, re-init gap sensor, and feed to gap
                outputStream.write(ESC_LABEL_INIT)
                outputStream.write(byteArrayOf(0x1D, 0x3C)) // GS <: Initialize/calibrate mark & gap sensor
                outputStream.write(ESC_FEED_TO_GAP)        // GS FF: Feed to die-cut gap
            }
            outputStream.flush()

            kotlinx.coroutines.delay(800)
            socket.close()

            Result.success(true)
        } catch (e: Exception) {
            try {
                outputStream?.close()
                socket?.close()
            } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    suspend fun calibrateTsplPrinter(deviceAddress: String): Result<Boolean> =
        calibrateLabelPrinter(deviceAddress, "TSPL")

    suspend fun printBarcodeLabels(
        context: Context,
        deviceAddress: String,
        productName: String,
        barcodeStr: String,
        price: Double,
        mrp: Double,
        quantity: Int,
        protocol: String = "TSPL",
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2,
        invertOrientation: Boolean = false,
        density: String = StoreInfoManager.thermalPrinterDensity,
        quantityOrUnit: String = "1 N",
        sizeOrVariant: String? = null,
        subtitleOrTag: String = "",
        discountPercentage: Int? = null,
        storeName: String = StoreInfoManager.storeName,
        expiryDate: String? = null,
        labelStyle: String = "MODERN",
        autoCalibrate: Boolean = false,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): Result<Boolean> {
        if (!ThermalPrintingService.hasBluetoothPermission(context)) {
            return Result.failure(SecurityException("Bluetooth permission not granted"))
        }
        StoreInfoManager.syncFromContext(context)
        return printBarcodeLabels(
            deviceAddress = deviceAddress,
            productName = productName,
            barcodeStr = barcodeStr,
            price = price,
            mrp = mrp,
            quantity = quantity,
            protocol = protocol,
            widthMm = widthMm,
            heightMm = heightMm,
            gapMm = gapMm,
            invertOrientation = invertOrientation,
            density = density,
            quantityOrUnit = quantityOrUnit,
            sizeOrVariant = sizeOrVariant,
            subtitleOrTag = subtitleOrTag,
            discountPercentage = discountPercentage,
            storeName = storeName,
            expiryDate = expiryDate,
            labelStyle = labelStyle,
            autoCalibrate = autoCalibrate,
            onProgress = onProgress
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun printBarcodeLabels(
        deviceAddress: String,
        productName: String,
        barcodeStr: String,
        price: Double,
        mrp: Double,
        quantity: Int,
        protocol: String = "TSPL",
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2,
        invertOrientation: Boolean = false,
        density: String = StoreInfoManager.thermalPrinterDensity,
        quantityOrUnit: String = "1 N",
        sizeOrVariant: String? = null,
        subtitleOrTag: String = "",
        discountPercentage: Int? = null,
        storeName: String = StoreInfoManager.storeName,
        expiryDate: String? = null,
        labelStyle: String = "MODERN",
        autoCalibrate: Boolean = false,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        var socket: BluetoothSocket? = null
        var outputStream: OutputStream? = null
        var inputStream: InputStream? = null
        try {
            val bluetoothAdapter: BluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
                ?: return@withContext Result.failure(Exception("Bluetooth not supported"))

            if (!bluetoothAdapter.isEnabled) {
                return@withContext Result.failure(Exception("Bluetooth is turned off. Please enable Bluetooth."))
            }

            val device: BluetoothDevice = bluetoothAdapter.getRemoteDevice(deviceAddress)
            socket = ThermalPrintingService.connectBluetoothSocket(device)
            outputStream = socket.outputStream
            inputStream = socket.inputStream

            val effectiveQuantityOrUnit = (sizeOrVariant?.takeIf { it.isNotBlank() } ?: quantityOrUnit).trim().ifBlank { "1 N" }
            val isTspl = protocol.equals("TSPL", ignoreCase = true)
            val speed = StoreInfoManager.thermalPrintSpeed

            // -----------------------------------------------------------------
            // STEP 1: Send explicit GAP / Label-Mode command (Requirement 1)
            // Activates the printer's physical gap sensor and anchors print boundaries
            // -----------------------------------------------------------------
            currentPrinterMode = PrinterMode.LABEL
            if (isTspl) {
                val tsplInit = "SIZE $widthMm mm, $heightMm mm\r\n" +
                        "GAP $gapMm mm, 0 mm\r\n" +
                        "OFFSET 0 mm\r\n" +
                        "SET PEEL OFF\r\n" +
                        "SET CUTTER OFF\r\n" +
                        "SET TEAR ON\r\n" +
                        "CLS\r\n"
                outputStream.write(tsplInit.toByteArray(Charsets.US_ASCII))
            } else {
                // ESC/POS label mode: clean hardware reset and zero line spacing
                outputStream.write(ESC_LABEL_INIT)
                outputStream.write(byteArrayOf(0x1B, 0x37, 0x07, 100.toByte(), speed.heatingInterval))
                outputStream.write(byteArrayOf(0x1B, 0x33, 0x00)) // Zero line spacing
            }
            outputStream.flush()
            kotlinx.coroutines.delay(100)

            // -----------------------------------------------------------------
            // STEP 2: Calibration / auto-detect command (Requirement 2)
            // Sensor learns actual label length and gap size when requested or before first label
            // -----------------------------------------------------------------
            if (autoCalibrate) {
                if (isTspl) {
                    val calibCmd = "GAPDETECT\r\nAUTODETECT\r\nFORMFEED\r\n"
                    outputStream.write(calibCmd.toByteArray(Charsets.US_ASCII))
                } else {
                    outputStream.write(byteArrayOf(0x1D, 0x3C)) // GS <: Initialize mark & gap sensor
                    outputStream.write(ESC_FEED_TO_GAP)        // GS FF: Feed to die-cut gap
                }
                outputStream.flush()
                kotlinx.coroutines.delay(800)
            }

            // Drain any pending bytes in input stream
            try {
                while (inputStream != null && inputStream.available() > 0) {
                    inputStream.read()
                }
            } catch (_: Exception) {}

            // -----------------------------------------------------------------
            // STEP 3 & 4: Discrete per-label print jobs with gap-feed confirmation (Requirement 4)
            // Each label is sent as an independent print job, waiting for gap alignment
            // to eliminate any drift accumulation across the batch
            // -----------------------------------------------------------------
            val actualQty = quantity.coerceAtLeast(1)
            val chunkSize = speed.chunkSize

            for (labelIndex in 1..actualQty) {
                onProgress?.invoke(labelIndex, actualQty)

                val singleLabelBytes = if (isTspl) {
                    buildSingleBarcodeTsplBytes(
                        productName = productName,
                        barcodeStr = barcodeStr,
                        price = price,
                        mrp = mrp,
                        widthMm = widthMm,
                        heightMm = heightMm,
                        gapMm = gapMm,
                        invertOrientation = invertOrientation,
                        density = density,
                        quantityOrUnit = effectiveQuantityOrUnit,
                        subtitleOrTag = subtitleOrTag,
                        discountPercentage = discountPercentage,
                        storeName = storeName,
                        expiryDate = expiryDate,
                        labelStyle = labelStyle
                    )
                } else {
                    buildSingleBarcodeEscPosBytes(
                        productName = productName,
                        barcodeStr = barcodeStr,
                        price = price,
                        mrp = mrp,
                        widthMm = widthMm,
                        heightMm = heightMm,
                        gapMm = gapMm,
                        invertOrientation = invertOrientation,
                        density = density,
                        quantityOrUnit = effectiveQuantityOrUnit,
                        subtitleOrTag = subtitleOrTag,
                        discountPercentage = discountPercentage,
                        storeName = storeName,
                        expiryDate = expiryDate,
                        labelStyle = labelStyle
                    )
                }

                // Transmit single label bytes
                var offset = 0
                while (offset < singleLabelBytes.size) {
                    val len = Math.min(chunkSize, singleLabelBytes.size - offset)
                    outputStream.write(singleLabelBytes, offset, len)
                    outputStream.flush()
                    offset += len
                    if (speed.delayMs > 0 && offset < singleLabelBytes.size) {
                        try { Thread.sleep(speed.delayMs) } catch (_: Exception) {}
                    }
                }
                outputStream.flush()

                // Wait for gap-feed confirmation:
                // 1. Calculate physical mechanical feed duration (speed ~55-70 mm/sec)
                val mechanicalDelayMs = (((heightMm + gapMm) * 1000L) / 55L).coerceIn(450L, 1200L)
                kotlinx.coroutines.delay(mechanicalDelayMs)

                // 2. Poll/drain real-time status if supported by printer hardware
                try {
                    if (!isTspl) {
                        outputStream.write(byteArrayOf(0x10, 0x04, 0x04)) // DLE EOT 4: paper status
                        outputStream.flush()
                    } else {
                        outputStream.write("\u001B!?".toByteArray(Charsets.US_ASCII))
                        outputStream.flush()
                    }
                    val waitStart = System.currentTimeMillis()
                    while (System.currentTimeMillis() - waitStart < 250) {
                        if (inputStream != null && inputStream.available() > 0) {
                            inputStream.read()
                            break
                        }
                        kotlinx.coroutines.delay(25)
                    }
                } catch (_: Exception) {}
            }

            // -----------------------------------------------------------------
            // STEP 5: Clean finish without wasting labels or paper
            // TSPL PRINT 1,1 already advanced to the exact label gap. No extra FORMFEED!
            // ESC/POS GS FF already advanced to the gap. No extra ESC_FEED_TO_GAP!
            // -----------------------------------------------------------------
            try {
                if (!isTspl) {
                    outputStream.write(byteArrayOf(0x1B, 0x40)) // ESC @ (Reset to defaults)
                    outputStream.write(byteArrayOf(0x1B, 0x32)) // ESC 2 (Default line spacing)
                    if (gapMm == 0) {
                        // Continuous rolls only: small 2-line clearance to allow tearing without gap runaways
                        outputStream.write(0x0A)
                        outputStream.write(0x0A)
                    }
                    outputStream.flush()
                }
                currentPrinterMode = PrinterMode.RECEIPT
            } catch (_: Exception) {}

            try { socket.close() } catch (_: Exception) {}
            Result.success(true)
        } catch (e: Exception) {
            try {
                val isTsplProtocol = protocol.equals("TSPL", ignoreCase = true)
                if (!isTsplProtocol && currentPrinterMode == PrinterMode.LABEL) {
                    outputStream?.write(byteArrayOf(0x1B, 0x40))
                    outputStream?.write(byteArrayOf(0x1B, 0x32))
                    outputStream?.flush()
                    currentPrinterMode = PrinterMode.RECEIPT
                }
            } catch (_: Exception) {}
            try { outputStream?.close() } catch (_: Exception) {}
            try { inputStream?.close() } catch (_: Exception) {}
            try { socket?.close() } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    /**
     * Helper to safely ellipsize text so it never overflows label boundaries.
     */
    private fun ellipsizeText(text: String, maxWidth: Float, paint: Paint): String {
        if (maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        var low = 0
        var high = text.length
        var best = ""
        while (low <= high) {
            val mid = (low + high) / 2
            val candidate = text.take(mid) + ".."
            if (paint.measureText(candidate) <= maxWidth) {
                best = candidate
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }

    /**
     * Generates a high-contrast bitmap calibrated precisely for thermal printers (50x25mm, 50x30mm, 38x25mm, 58mm).
     * Layout strictly matches professional retail thermal stickers:
     * - Line 1: Centered Store / Brand Name (e.g. "KALI MATA VARIETY STORE")
     * - Line 2: "Item : <PRODUCT NAME>" with optional location/subtext tag on right (e.g. "LLAM BAZAR")
     * - Line 3: "Qty : <QUANTITY>" (e.g. "Qty : 1 N", "Qty : 1 Pc", "Qty : 1 Kg")
     * - Line 4: "MRP :<PRICE>/-"
     * - Line 5: "Offer Price :<OFFER_PRICE>/- [DISCOUNT]% OFF" (when discount > 0)
     * - Line 6: 1D High-contrast Barcode
     * - Line 7: Barcode Digits (e.g. "8909091082059")
     */
    fun formatExpiryDate(rawDate: String?): String? {
        if (rawDate.isNullOrBlank()) return null
        // 1. Sanitize any consecutive slashes, dashes, dots or whitespace (e.g. "2//03/27" -> "2/03/27")
        val sanitized = rawDate.trim()
            .replace(Regex("""[/\\.\s-]+"""), "/")
            .trim('/')
        if (sanitized.isBlank()) return null

        val parts = sanitized.split('/')
        if (parts.size == 3) {
            val cal = DateUtils.parseExpiryCalendar(sanitized)
            if (cal != null) {
                val d = cal.get(Calendar.DAY_OF_MONTH)
                val m = cal.get(Calendar.MONTH) + 1
                val y = cal.get(Calendar.YEAR) % 100
                return "%02d/%02d/%02d".format(d, m, y)
            }
            val formatted = DateUtils.formatExpiryDisplay(sanitized)
            if (formatted.isNotBlank()) return formatted
        } else if (parts.size == 2) {
            // Check MM/YY or YYYY/MM
            if (parts[0].all { it.isDigit() } && parts[1].all { it.isDigit() }) {
                if (parts[0].length == 4) {
                    val y = parts[0].toIntOrNull() ?: 0
                    val m = parts[1].toIntOrNull() ?: 0
                    if (m in 1..12) return "%02d/%02d".format(m, y % 100)
                } else {
                    val m = parts[0].toIntOrNull() ?: 0
                    val y = parts[1].toIntOrNull() ?: 0
                    if (m in 1..12) return "%02d/%02d".format(m, y % 100)
                }
            }
        }
        return sanitized
    }

    /**
     * Calculates the standard Modulo-10 checksum digit for a 12-digit EAN-13 code.
     */
    fun calculateEan13Checksum(first12: String): Int {
        if (first12.length < 12) return 0
        var sum = 0
        for (i in 0 until 12) {
            val d = first12[i] - '0'
            sum += if (i % 2 == 0) d else d * 3
        }
        val rem = sum % 10
        return if (rem == 0) 0 else 10 - rem
    }

    /**
     * Checks if a 13-digit string has a mathematically valid EAN-13 checksum.
     */
    fun isValidEan13(code: String): Boolean {
        val clean = code.trim().replace(" ", "")
        if (clean.length != 13 || !clean.all { it.isDigit() }) return false
        val expected = calculateEan13Checksum(clean.substring(0, 12))
        return (clean[12] - '0') == expected
    }

    /**
     * Calculates the standard Modulo-10 checksum digit for an 11-digit UPC-A code.
     */
    fun calculateUpcAChecksum(first11: String): Int {
        if (first11.length < 11) return 0
        var sum = 0
        for (i in 0 until 11) {
            val d = first11[i] - '0'
            sum += if (i % 2 == 0) d * 3 else d
        }
        val rem = sum % 10
        return if (rem == 0) 0 else 10 - rem
    }

    /**
     * Checks if a 12-digit string has a valid UPC-A checksum.
     */
    fun isValidUpcA(code: String): Boolean {
        val clean = code.trim().replace(" ", "")
        if (clean.length != 12 || !clean.all { it.isDigit() }) return false
        val expected = calculateUpcAChecksum(clean.substring(0, 11))
        return (clean[11] - '0') == expected
    }

    /**
     * Calculates the standard Modulo-10 checksum digit for a 7-digit EAN-8 code.
     */
    fun calculateEan8Checksum(first7: String): Int {
        if (first7.length < 7) return 0
        var sum = 0
        for (i in 0 until 7) {
            val d = first7[i] - '0'
            sum += if (i % 2 == 0) d * 3 else d
        }
        val rem = sum % 10
        return if (rem == 0) 0 else 10 - rem
    }

    /**
     * Checks if an 8-digit string has a valid EAN-8 checksum.
     */
    fun isValidEan8(code: String): Boolean {
        val clean = code.trim().replace(" ", "")
        if (clean.length != 8 || !clean.all { it.isDigit() }) return false
        val expected = calculateEan8Checksum(clean.substring(0, 7))
        return (clean[7] - '0') == expected
    }

    /**
     * Generates a guaranteed valid GS1 EAN-13 barcode with country prefix and correct checksum.
     */
    fun generateValidEan13Barcode(prefix: String = "890"): String {
        val random9 = (100000000L..999999999L).random().toString()
        val first12 = prefix + random9
        val checksum = calculateEan13Checksum(first12)
        return first12 + checksum
    }

    /**
     * Formats raw barcode digits into standard international human-readable space-separated groups
     * (e.g. "8 901234 567890" for EAN-13, "0 12345 67890 5" for UPC-A, "1234 5678" for EAN-8).
     */
    fun formatBarcodeDisplayDigits(rawBarcode: String): String {
        val clean = rawBarcode.trim()
        if (clean.contains(" ")) return clean
        val digitsOnly = clean.filter { it.isDigit() }
        return if (digitsOnly.length == clean.length && clean.isNotEmpty()) {
            when (clean.length) {
                13 -> "${clean.substring(0, 1)} ${clean.substring(1, 7)} ${clean.substring(7, 13)}"
                12 -> "${clean.substring(0, 1)} ${clean.substring(1, 6)} ${clean.substring(6, 11)} ${clean.substring(11, 12)}"
                10 -> "${clean.substring(0, 3)} ${clean.substring(3, 6)} ${clean.substring(6, 10)}"
                8 -> "${clean.substring(0, 4)} ${clean.substring(4, 8)}"
                else -> clean.chunked(4).joinToString(" ")
            }
        } else {
            clean
        }
    }

    /**
     * Generates a high-contrast bitmap calibrated precisely for thermal printers (50x25mm, 50x30mm, 38x25mm, 58mm).
     * Layout strictly matches professional retail thermal stickers:
     * - Top: Centered Store / Brand Name (e.g. "KALI MATA VARIETY STORE") in bold sans-serif
     * - Line 1: "Item : <PRODUCT NAME>" (e.g. "Item : SLD") with optional location/subtext tag on right
     * - Line 2: "Qty : <QUANTITY>" (e.g. "Qty : 1 Piece") & "Exp : <DATE>" (e.g. "Exp : 06/03/27")
     * - Line 3: "Offer : <PRICE>/-" & "~~MRP : <MRP>/-~~ <DISCOUNT>% OFF"
     * - Line 4: 1D High-contrast Barcode
     * - Line 5: Formatted Barcode Digits (e.g. "8509 106 09 0450")
     */
    fun generateBarcodeLabelBitmap(
        storeName: String,
        productName: String,
        barcodeStr: String,
        price: Double,
        mrp: Double,
        widthMm: Int = 50,
        heightMm: Int = 25,
        quantityOrUnit: String = "1 Piece",
        sizeOrVariant: String? = null,
        subtitleOrTag: String = "",
        discountPercentage: Int? = null,
        expiryDate: String? = null,
        labelStyle: String = "MODERN"
    ): Bitmap? {
        return try {
            val cleanStoreName = storeName.ifBlank { StoreInfoManager.storeName }.trim()
            val cleanBarcode = barcodeStr.trim()
            val cleanProdName = productName.trim().ifBlank { "ITEM" }
            val cleanQty = (sizeOrVariant?.takeIf { it.isNotBlank() } ?: quantityOrUnit).trim().ifBlank { "1 Piece" }
            val cleanTag = subtitleOrTag.trim()

            // Safe prices
            val safePrice = if (price.isNaN() || price.isInfinite() || price < 0.0) 0.0 else price.coerceAtMost(99_999_999.0)
            val safeMrp = if (mrp.isNaN() || mrp.isInfinite() || mrp < 0.0) 0.0 else mrp.coerceAtMost(99_999_999.0)

            // Proper MRP & Offer Price logic:
            val effectiveMrp = if (safeMrp > 0.0) safeMrp else if (safePrice > 0.0) safePrice else 0.0
            val effectivePrice = if (safePrice > 0.0) safePrice else effectiveMrp

            // Discount percentage calculation:
            val effectiveDiscPct = if (discountPercentage != null && discountPercentage > 0) {
                discountPercentage.coerceIn(1, 99)
            } else if (effectiveMrp > effectivePrice && effectiveMrp > 0.0) {
                Math.round(((effectiveMrp - effectivePrice) / effectiveMrp) * 100.0).toInt().coerceIn(1, 99)
            } else {
                0
            }

            // Calculate exact dot dimensions for 203 DPI (8 dots/mm), max 384 dots width for 58mm head
            val rawWidthDots = (widthMm * 8).coerceIn(240, 384)
            val widthDots = (rawWidthDots / 8) * 8 // Multiple of 8 for byte-aligned raw raster
            val heightDots = (heightMm * 8).coerceIn(120, 600)

            val bitmap = Bitmap.createBitmap(widthDots, heightDots, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val textPaint = TextPaint().apply {
                color = Color.BLACK
                isAntiAlias = true
            }

            val leftMargin = (widthDots * 0.045f).coerceIn(12f, 18f)
            val rightMargin = (widthDots * 0.045f).coerceIn(12f, 18f)
            val contentWidth = widthDots - leftMargin - rightMargin

            // 1. Store Name Header (Centered, bold sans-serif, deep navy/black color, no background box)
            val displayStore = cleanStoreName.uppercase()
            val storeSize = (heightDots * 0.088f).coerceIn(14f, 20f)
            var currentY = (heightDots * 0.055f).coerceIn(9f, 15f) + storeSize
            textPaint.color = Color.rgb(30, 58, 110) // Deep navy blue (converts to solid black on thermal)
            textPaint.textSize = storeSize
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textAlign = Paint.Align.CENTER
            val storeEllipsized = ellipsizeText(displayStore, contentWidth - 4f, textPaint)
            canvas.drawText(storeEllipsized, widthDots / 2f, currentY, textPaint)
            textPaint.color = Color.BLACK

            // 2. Row 1: Item Name (Left) & Tag / Branch (Right)
            val row1FontSize = (heightDots * 0.076f).coerceIn(12f, 16.5f)
            currentY += (heightDots * 0.042f).coerceIn(7f, 13f) + row1FontSize
            textPaint.textSize = row1FontSize
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textAlign = Paint.Align.LEFT

            val itemPrefix = "Item : "
            val itemPrefixW = textPaint.measureText(itemPrefix)

            // Draw Tag / Branch on the far right if present (e.g. "LLAM BAZAR")
            val displayTag = cleanTag.uppercase()
            val tagW = if (displayTag.isNotBlank()) textPaint.measureText(displayTag) else 0f
            if (displayTag.isNotBlank()) {
                canvas.drawText(displayTag, widthDots - rightMargin - tagW, currentY, textPaint)
            }

            // Draw Item prefix and product name on left
            canvas.drawText(itemPrefix, leftMargin, currentY, textPaint)
            val spaceForProd = if (displayTag.isNotBlank()) {
                contentWidth - itemPrefixW - tagW - 8f
            } else {
                contentWidth - itemPrefixW
            }
            val displayProd = ellipsizeText(cleanProdName.uppercase(), spaceForProd.coerceAtLeast(50f), textPaint)
            canvas.drawText(displayProd, leftMargin + itemPrefixW, currentY, textPaint)

            // 3. Row 2: Quantity (Left) & Expiry Date (Right)
            val cleanExp = formatExpiryDate(expiryDate)
            val formattedMrp = if (effectiveMrp % 1.0 == 0.0) effectiveMrp.toLong().toString() else "%.2f".format(effectiveMrp)
            val formattedPrice = if (effectivePrice % 1.0 == 0.0) effectivePrice.toLong().toString() else "%.2f".format(effectivePrice)
            val hasDiscount = effectiveDiscPct > 0 && effectiveMrp > effectivePrice

            val row2FontSize = (heightDots * 0.074f).coerceIn(11.5f, 15.5f)
            currentY += (heightDots * 0.038f).coerceIn(6f, 11f) + row2FontSize
            textPaint.textSize = row2FontSize
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textAlign = Paint.Align.LEFT

            val qtyText = "Qty : ${cleanQty.trim()}"
            canvas.drawText(qtyText, leftMargin, currentY, textPaint)

            if (!cleanExp.isNullOrBlank()) {
                val expText = "Exp : $cleanExp"
                val expW = textPaint.measureText(expText)
                val expStartX = widthDots - rightMargin - expW
                canvas.drawText(expText, expStartX, currentY, textPaint)
            }

            // 4. Row 3: Offer Price (Left fixed anchor) & MRP (Right-aligned to constant label edge)
            val offerFontSize = (heightDots * 0.082f).coerceIn(13f, 18f)
            currentY += (heightDots * 0.040f).coerceIn(6f, 12f) + offerFontSize

            val fixedLeftEdge = leftMargin
            val fixedRightEdge = widthDots - rightMargin

            textPaint.textSize = offerFontSize
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = Color.BLACK

            val mrpPaint = TextPaint(textPaint).apply {
                textAlign = Paint.Align.RIGHT
                textSize = offerFontSize
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                color = Color.BLACK
            }

            val mrpText = "MRP : $formattedMrp/-"
            val mrpW = mrpPaint.measureText(mrpText)

            // Requirement 3: Always right-align MRP to a constant offset from label edge regardless of digit count
            canvas.drawText(mrpText, fixedRightEdge, currentY, mrpPaint)

            if (hasDiscount) {
                // Left side: Offer : <Price>/- (Bold) anchored at exact fixed left margin
                val offerText = "Offer : $formattedPrice/-"
                canvas.drawText(offerText, fixedLeftEdge, currentY, textPaint)

                // Strikethrough line horizontally centered through MRP text (from fixedRightEdge - mrpW to fixedRightEdge)
                val strikeY = currentY - (offerFontSize * 0.33f)
                val strikePaint = Paint().apply {
                    color = Color.BLACK
                    strokeWidth = (heightDots * 0.009f).coerceIn(1.6f, 2.4f)
                    style = Paint.Style.STROKE
                    isAntiAlias = true
                }
                canvas.drawLine(fixedRightEdge - mrpW - 1f, strikeY, fixedRightEdge + 1f, strikeY, strikePaint)

                // Draw discount percentage cleanly before MRP without moving MRP
                val discText = "$effectiveDiscPct% OFF"
                val discPaint = TextPaint(textPaint).apply {
                    textSize = (offerFontSize * 0.82f).coerceIn(10.5f, 14f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    color = Color.BLACK
                    textAlign = Paint.Align.RIGHT
                }
                val discW = discPaint.measureText(discText)
                val offerW = textPaint.measureText(offerText)
                val mrpLeft = fixedRightEdge - mrpW
                val availableSpace = mrpLeft - (fixedLeftEdge + offerW)
                if (availableSpace >= discW + 8f) {
                    canvas.drawText(discText, mrpLeft - 6f, currentY, discPaint)
                }
            } else {
                // Non-discounted: Left side shows "Price : <Price>/-" anchored at fixed left margin
                val priceText = if (effectivePrice > 0.0) "Price : $formattedPrice/-" else "Price : --"
                canvas.drawText(priceText, fixedLeftEdge, currentY, textPaint)

                val offerW = textPaint.measureText(priceText)
                val mrpLeft = fixedRightEdge - mrpW
                val availableSpace = mrpLeft - (fixedLeftEdge + offerW)
                if (availableSpace >= 40f) {
                    val taxText = "(Incl. of taxes)"
                    val taxPaint = TextPaint().apply {
                        textSize = (offerFontSize * 0.70f).coerceIn(8.5f, 11f)
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                        isAntiAlias = true
                        color = Color.BLACK
                        textAlign = Paint.Align.RIGHT
                    }
                    val taxW = taxPaint.measureText(taxText)
                    if (availableSpace >= taxW + 10f) {
                        canvas.drawText(taxText, mrpLeft - 6f, currentY, taxPaint)
                    }
                }
            }

            // 5. 1D Barcode Image & Centered Formatted Digits (No divider line above barcode)
            if (cleanBarcode.isNotBlank()) {
                val cleanBarcodeForEncoding = cleanBarcode.replace(" ", "")
                val digitTextSize = (heightDots * 0.065f).coerceIn(10f, 13.5f)
                val bottomPad = (heightDots * 0.032f).coerceIn(4f, 8f)
                val digitBaselineY = Math.round(heightDots - bottomPad).toFloat()

                // Allow barcode to utilize maximum safe printable width between margins
                val maxBarcodeWidth = (widthDots - (leftMargin + rightMargin).toInt() - 4).coerceAtLeast(160)
                val barcodeTop = Math.round(currentY + (heightDots * 0.022f).coerceIn(4f, 8f)).toFloat()
                val barcodeBottom = digitBaselineY - digitTextSize - 3f
                val barcodeAvailableHeight = (barcodeBottom - barcodeTop).toInt().coerceIn(24, 90)

                val barcodeBmp = PdfReceiptHelper.generate1DBarcodeBitmap(
                    text = cleanBarcodeForEncoding,
                    width = maxBarcodeWidth,
                    height = barcodeAvailableHeight
                )
                if (barcodeBmp != null) {
                    val barcodeLeft = Math.round((widthDots - barcodeBmp.width) / 2f).toFloat().coerceAtLeast(0f)
                    val drawTop = Math.round(barcodeTop).toFloat()
                    val noFilterPaint = Paint().apply {
                        isAntiAlias = false
                        isFilterBitmap = false
                        isDither = false
                    }
                    canvas.drawBitmap(barcodeBmp, barcodeLeft, drawTop, noFilterPaint)
                }

                // 6. Barcode Human-Readable Digits (Centered, Formatted with Spaces, e.g. "8 901234 567890")
                textPaint.textAlign = Paint.Align.CENTER
                textPaint.textSize = digitTextSize
                textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textPaint.letterSpacing = 0.04f
                val displayDigits = formatBarcodeDisplayDigits(cleanBarcode)
                canvas.drawText(displayDigits, widthDots / 2f, digitBaselineY, textPaint)
                textPaint.letterSpacing = 0f
            }

            // 7. Clean outer sticker border with rounded corners (matches sticker peel cutout)
            val cornerRadius = (heightDots * 0.055f).coerceIn(8f, 18f)
            val outerBorderPaint = Paint().apply {
                color = Color.rgb(200, 205, 215)
                strokeWidth = 1.2f
                style = Paint.Style.STROKE
                isAntiAlias = true
            }
            canvas.drawRoundRect(RectF(1.5f, 1.5f, widthDots - 1.5f, heightDots - 1.5f), cornerRadius, cornerRadius, outerBorderPaint)

            bitmap
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Converts Bitmap directly into raw ESC/POS GS v 0 raster chunks without sending printer resets (ESC @)
     * or line-space resets (ESC 2) which cause cumulative feeding errors and gap drift on label rolls.
     */
    fun bitmapToRawEscPosRaster(
        sourceBitmap: Bitmap,
        widthDots: Int,
        threshold: Int = StoreInfoManager.thermalThreshold
    ): ByteArray {
        val bitmap = if (sourceBitmap.width != widthDots) {
            val scaledHeight = ((sourceBitmap.height.toFloat() / sourceBitmap.width.toFloat()) * widthDots).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(sourceBitmap, widthDots, scaledHeight, false)
        } else {
            sourceBitmap
        }

        val height = bitmap.height
        val totalHeight = height
        val bytesPerLine = widthDots / 8
        val baos = ByteArrayOutputStream()
        val thresholdVal = threshold.coerceIn(0, 255)

        val chunkHeight = 128
        var y = 0
        while (y < totalHeight) {
            val currentChunkHeight = Math.min(chunkHeight, totalHeight - y)

            val xL = (bytesPerLine and 0xFF).toByte()
            val xH = ((bytesPerLine shr 8) and 0xFF).toByte()
            val yL = (currentChunkHeight and 0xFF).toByte()
            val yH = ((currentChunkHeight shr 8) and 0xFF).toByte()

            baos.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00, xL, xH, yL, yH))

            val pixels = IntArray(widthDots * currentChunkHeight)
            if (y < height) {
                val availableRows = Math.min(currentChunkHeight, height - y)
                bitmap.getPixels(pixels, 0, widthDots, 0, y, widthDots, availableRows)
            }

            for (row in 0 until currentChunkHeight) {
                for (colByte in 0 until bytesPerLine) {
                    var byteVal = 0
                    for (bit in 0..7) {
                        val x = colByte * 8 + bit
                        if (x < widthDots) {
                            val pixel = pixels[row * widthDots + x]
                            val alpha = (pixel ushr 24) and 0xFF
                            val r = (pixel shr 16) and 0xFF
                            val g = (pixel shr 8) and 0xFF
                            val b = pixel and 0xFF
                            val effR = (r * alpha + 255 * (255 - alpha)) / 255
                            val effG = (g * alpha + 255 * (255 - alpha)) / 255
                            val effB = (b * alpha + 255 * (255 - alpha)) / 255
                            val luminance = (effR * 299 + effG * 587 + effB * 114) / 1000
                            // Hard threshold
                            if (luminance < thresholdVal) {
                                byteVal = byteVal or (1 shl (7 - bit))
                            }
                        }
                    }
                    baos.write(byteVal)
                }
            }
            y += currentChunkHeight
        }

        return baos.toByteArray()
    }

    fun bitmapToRawEscPosRaster(
        sourceBitmap: Bitmap,
        widthDots: Int,
        density: String
    ): ByteArray {
        val parsedThreshold = density.toIntOrNull() ?: when (density.uppercase()) {
            "LIGHT" -> 130
            "NORMAL" -> 150
            "DARK" -> 165
            "EXTRA_DARK" -> 180
            else -> StoreInfoManager.thermalThreshold
        }
        return bitmapToRawEscPosRaster(sourceBitmap, widthDots, parsedThreshold)
    }

    /**
     * Converts an RGB/ARGB Bitmap to a 1-bit monochrome Bitmap using a hard luminance threshold.
     * For each pixel: if luminance < threshold -> Black (0xFF000000), else -> White (0xFFFFFFFF).
     * No error diffusion or dithering.
     */
    fun convertToMonochromePreview(sourceBitmap: Bitmap, threshold: Int): Bitmap {
        val width = sourceBitmap.width
        val height = sourceBitmap.height
        val outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        sourceBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val thresholdVal = threshold.coerceIn(0, 255)

        for (i in pixels.indices) {
            val color = pixels[i]
            val alpha = (color ushr 24) and 0xFF
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF
            val effR = (r * alpha + 255 * (255 - alpha)) / 255
            val effG = (g * alpha + 255 * (255 - alpha)) / 255
            val effB = (b * alpha + 255 * (255 - alpha)) / 255
            val luminance = (effR * 299 + effG * 587 + effB * 114) / 1000
            pixels[i] = if (luminance < thresholdVal) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        outBitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return outBitmap
    }

    // ===== PART 4: bitmapToTsplBitmapBytes, buildSingleBarcodeTsplBytes, buildBarcodeTsplBytes, buildSingleBarcodeEscPosBytes, buildBarcodeEscPosBytes =====
    private fun bitmapToTsplBitmapBytes(
        bitmap: Bitmap,
        widthDots: Int,
        heightDots: Int,
        threshold: Int = 135
    ): ByteArray {
        val bytesPerLine = widthDots / 8
        val totalBytes = bytesPerLine * heightDots
        val result = ByteArray(totalBytes)
        val pixels = IntArray(widthDots * heightDots)
        bitmap.getPixels(pixels, 0, widthDots, 0, 0, widthDots, heightDots)

        var byteIndex = 0
        for (y in 0 until heightDots) {
            for (colByte in 0 until bytesPerLine) {
                var byteVal = 0xFF // Default white in TSPL mode 0
                for (bit in 0..7) {
                    val x = colByte * 8 + bit
                    if (x < widthDots) {
                        val pixel = pixels[y * widthDots + x]
                        val alpha = (pixel ushr 24) and 0xFF
                        if (alpha > 30) {
                            val r = (pixel shr 16) and 0xFF
                            val g = (pixel shr 8) and 0xFF
                            val b = pixel and 0xFF
                            val effR = (r * alpha + 255 * (255 - alpha)) / 255
                            val effG = (g * alpha + 255 * (255 - alpha)) / 255
                            val effB = (b * alpha + 255 * (255 - alpha)) / 255
                            val luminance = (effR * 299 + effG * 587 + effB * 114) / 1000
                            if (luminance < threshold) {
                                // Black dot: clear bit in TSPL (0 = black)
                                byteVal = byteVal and (1 shl (7 - bit)).inv()
                            }
                        }
                    }
                }
                result[byteIndex++] = byteVal.toByte()
            }
        }
        return result
    }

    /**
     * Builds TSPL protocol commands for a single discrete label.
     * Ends with PRINT 1,1\r\n to ensure the printer stops at the gap boundary.
     */
    fun buildSingleBarcodeTsplBytes(
        productName: String,
        barcodeStr: String,
        price: Double,
        mrp: Double,
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2,
        invertOrientation: Boolean = false,
        density: String = StoreInfoManager.thermalPrinterDensity,
        quantityOrUnit: String = "1 N",
        sizeOrVariant: String? = null,
        subtitleOrTag: String = "",
        discountPercentage: Int? = null,
        storeName: String = StoreInfoManager.storeName,
        expiryDate: String? = null,
        labelStyle: String = "MODERN"
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        val cleanStore = storeName.ifBlank { StoreInfoManager.storeName }
        val cleanCode = barcodeStr.trim()
        val effectiveQuantityOrUnit = (sizeOrVariant?.takeIf { it.isNotBlank() } ?: quantityOrUnit).trim().ifBlank { "1 N" }

        val bitmap = generateBarcodeLabelBitmap(
            storeName = cleanStore,
            productName = productName,
            barcodeStr = cleanCode,
            price = price,
            mrp = mrp,
            widthMm = widthMm,
            heightMm = heightMm,
            quantityOrUnit = effectiveQuantityOrUnit,
            subtitleOrTag = subtitleOrTag,
            discountPercentage = discountPercentage,
            expiryDate = expiryDate,
            labelStyle = labelStyle
        )

        val (tsplDensity, tsplSpeed, thresholdVal) = when (density) {
            "LIGHT" -> Triple(5, 4, 120)
            "NORMAL" -> Triple(6, 3, 128)
            "EXTRA_DARK" -> Triple(9, 3, 146)
            else -> Triple(7, 3, 135) // DARK
        }

        val dirCmd = if (invertOrientation) "DIRECTION 1,0\r\n" else "DIRECTION 0,0\r\n"

        if (bitmap != null) {
            val widthDots = bitmap.width
            val widthBytes = widthDots / 8
            val heightDots = bitmap.height

            val header = "SIZE $widthMm mm, $heightMm mm\r\n" +
                    "GAP $gapMm mm, 0 mm\r\n" +
                    "OFFSET 0 mm\r\n" +
                    "SPEED $tsplSpeed\r\n" +
                    "DENSITY $tsplDensity\r\n" +
                    dirCmd +
                    "REFERENCE 0,0\r\n" +
                    "SET PEEL OFF\r\n" +
                    "SET CUTTER OFF\r\n" +
                    "SET TEAR ON\r\n" +
                    "CLS\r\n"
            baos.write(header.toByteArray(Charsets.US_ASCII))

            val bmpCmd = "BITMAP 0,0,$widthBytes,$heightDots,0,"
            baos.write(bmpCmd.toByteArray(Charsets.US_ASCII))
            val bmpBytes = bitmapToTsplBitmapBytes(bitmap, widthDots, heightDots, thresholdVal)
            baos.write(bmpBytes)
            baos.write("\r\n".toByteArray(Charsets.US_ASCII))
            baos.write("PRINT 1,1\r\n".toByteArray(Charsets.US_ASCII))
        } else {
            val header = "SIZE $widthMm mm, $heightMm mm\r\nGAP $gapMm mm, 0 mm\r\nOFFSET 0 mm\r\nDENSITY $tsplDensity\r\nSPEED $tsplSpeed\r\n$dirCmd REFERENCE 0,0\r\nSET PEEL OFF\r\nSET CUTTER OFF\r\nSET TEAR ON\r\nCLS\r\n"
            baos.write(header.toByteArray(Charsets.US_ASCII))

            val cleanStoreEsc = cleanStore.take(20).replace("\"", "")
            val cleanProdEsc = productName.take(18).replace("\"", "")
            val cleanTagEsc = subtitleOrTag.take(10).replace("\"", "").trim()
            val cleanQtyEsc = effectiveQuantityOrUnit.take(14).replace("\"", "")
            val effMrp = if (mrp > 0.0) mrp else if (price > 0.0) price else 0.0
            val effPrice = if (price > 0.0) price else effMrp
            val discPct = if (discountPercentage != null && discountPercentage > 0) discountPercentage else if (effMrp > effPrice && effMrp > 0.0) (((effMrp - effPrice) / effMrp) * 100.0).toInt() else 0
            val formattedMrp = if (effMrp % 1.0 == 0.0) effMrp.toLong().toString() else "%.2f".format(effMrp)
            val formattedPrice = if (effPrice % 1.0 == 0.0) effPrice.toLong().toString() else "%.2f".format(effPrice)

            val cleanExp = formatExpiryDate(expiryDate)
            baos.write("TEXT 20,12,\"3\",0,1,1,\"$cleanStoreEsc\"\r\n".toByteArray(Charsets.US_ASCII))
            baos.write("TEXT 20,38,\"2\",0,1,1,\"Item : $cleanProdEsc\"\r\n".toByteArray(Charsets.US_ASCII))
            if (cleanTagEsc.isNotBlank()) {
                baos.write("TEXT 260,38,\"2\",0,1,1,\"$cleanTagEsc\"\r\n".toByteArray(Charsets.US_ASCII))
            }
            val qtyLine = "Qty : $cleanQtyEsc"
            baos.write("TEXT 20,62,\"2\",0,1,1,\"$qtyLine\"\r\n".toByteArray(Charsets.US_ASCII))
            if (!cleanExp.isNullOrBlank()) {
                baos.write("TEXT 240,62,\"2\",0,1,1,\"Exp : $cleanExp\"\r\n".toByteArray(Charsets.US_ASCII))
            }
            if (discPct > 0 && effMrp > effPrice) {
                baos.write("TEXT 20,86,\"2\",0,1,1,\"Offer : $formattedPrice/-\"\r\n".toByteArray(Charsets.US_ASCII))
                baos.write("TEXT 200,86,\"2\",0,1,1,\"MRP : $formattedMrp/- $discPct% OFF\"\r\n".toByteArray(Charsets.US_ASCII))
                if (cleanCode.isNotBlank()) {
                    baos.write("BARCODE 20,110,\"128\",48,1,0,2,2,\"${cleanCode.replace(" ", "")}\"\r\n".toByteArray(Charsets.US_ASCII))
                }
            } else {
                val mrpStr = if (effMrp > 0.0) "MRP : $formattedMrp/-" else if (effPrice > 0.0) "Price : $formattedPrice/-" else "MRP : --"
                baos.write("TEXT 20,86,\"2\",0,1,1,\"$mrpStr\"\r\n".toByteArray(Charsets.US_ASCII))
                if (cleanCode.isNotBlank()) {
                    baos.write("BARCODE 20,110,\"128\",48,1,0,2,2,\"${cleanCode.replace(" ", "")}\"\r\n".toByteArray(Charsets.US_ASCII))
                }
            }
            baos.write("PRINT 1,1\r\n".toByteArray(Charsets.US_ASCII))
        }

        return baos.toByteArray()
    }

    /**
     * Builds TSPL protocol commands for label stickers with gap.
     * DIRECTION 0,0: Standard top-first printing (Right-side up).
     * DIRECTION 1,0: Inverted 180° printing (if user's printer feeds from opposite direction).
     */
    fun buildBarcodeTsplBytes(
        productName: String,
        barcodeStr: String,
        price: Double,
        mrp: Double,
        quantity: Int,
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2,
        invertOrientation: Boolean = false,
        density: String = StoreInfoManager.thermalPrinterDensity,
        quantityOrUnit: String = "1 N",
        sizeOrVariant: String? = null,
        subtitleOrTag: String = "",
        discountPercentage: Int? = null,
        storeName: String = StoreInfoManager.storeName,
        expiryDate: String? = null,
        labelStyle: String = "MODERN"
    ): ByteArray {
        val actualQty = quantity.coerceAtLeast(1)
        val single = buildSingleBarcodeTsplBytes(
            productName = productName,
            barcodeStr = barcodeStr,
            price = price,
            mrp = mrp,
            widthMm = widthMm,
            heightMm = heightMm,
            gapMm = gapMm,
            invertOrientation = invertOrientation,
            density = density,
            quantityOrUnit = quantityOrUnit,
            sizeOrVariant = sizeOrVariant,
            subtitleOrTag = subtitleOrTag,
            discountPercentage = discountPercentage,
            storeName = storeName,
            expiryDate = expiryDate,
            labelStyle = labelStyle
        )
        if (actualQty == 1) return single

        val baos = ByteArrayOutputStream()
        repeat(actualQty) {
            baos.write(single)
        }
        return baos.toByteArray()
    }

    /**
     * Builds ESC/POS protocol commands for a single discrete label.
     * Feeds directly to the physical optical gap sensor (GS FF) to anchor each print.
     */
    fun buildSingleBarcodeEscPosBytes(
        productName: String,
        barcodeStr: String,
        price: Double,
        mrp: Double,
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2,
        invertOrientation: Boolean = false,
        density: String = StoreInfoManager.thermalPrinterDensity,
        quantityOrUnit: String = "1 N",
        sizeOrVariant: String? = null,
        subtitleOrTag: String = "",
        discountPercentage: Int? = null,
        storeName: String = StoreInfoManager.storeName,
        expiryDate: String? = null,
        labelStyle: String = "MODERN"
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        val cleanStore = storeName.ifBlank { StoreInfoManager.storeName }
        val cleanCode = barcodeStr.trim()
        val effectiveQuantityOrUnit = (sizeOrVariant?.takeIf { it.isNotBlank() } ?: quantityOrUnit).trim().ifBlank { "1 N" }

        val rawBitmap = generateBarcodeLabelBitmap(
            storeName = cleanStore,
            productName = productName,
            barcodeStr = cleanCode,
            price = price,
            mrp = mrp,
            widthMm = widthMm,
            heightMm = heightMm,
            quantityOrUnit = effectiveQuantityOrUnit,
            subtitleOrTag = subtitleOrTag,
            discountPercentage = discountPercentage,
            expiryDate = expiryDate,
            labelStyle = labelStyle
        )
        val bitmap = if (rawBitmap != null && invertOrientation) {
            val matrix = Matrix().apply { postRotate(180f) }
            Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
        } else {
            rawBitmap
        }

        val widthDots = bitmap?.width ?: 384

        // 1. GAP / Label Mode prefix & heat setup
        if (gapMm > 0) {
            baos.write(ESC_LABEL_INIT)
        } else {
            baos.write(byteArrayOf(0x1B, 0x40)) // ESC @ (Reset to defaults)
        }
        baos.write(byteArrayOf(0x1B, 0x37, 0x07, 0xBE.toByte(), 0x02)) // Heat parameters
        baos.write(byteArrayOf(0x12, 0x23, 0x20)) // Thermal density
        baos.write(byteArrayOf(0x1B, 0x33, 0x00)) // Zero line spacing for seamless raster

        if (bitmap != null) {
            val rawRasterBytes = bitmapToRawEscPosRaster(bitmap, widthDots, density)
            baos.write(rawRasterBytes)
        } else {
            val ESC_ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
            val ESC_ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
            val ESC_BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
            val ESC_BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)

            val effMrp = if (mrp > 0.0) mrp else if (price > 0.0) price else 0.0
            val effPrice = if (price > 0.0) price else effMrp
            val discPct = if (discountPercentage != null && discountPercentage > 0) discountPercentage else if (effMrp > effPrice && effMrp > 0.0) (((effMrp - effPrice) / effMrp) * 100.0).toInt() else 0
            val formattedMrp = if (effMrp % 1.0 == 0.0) effMrp.toLong().toString() else "%.2f".format(effMrp)
            val formattedPrice = if (effPrice % 1.0 == 0.0) effPrice.toLong().toString() else "%.2f".format(effPrice)

            baos.write(ESC_ALIGN_CENTER)
            baos.write(ESC_BOLD_ON)
            baos.write("${cleanStore.take(24)}\n".toByteArray(Charsets.US_ASCII))
            baos.write(ESC_BOLD_OFF)

            baos.write(ESC_ALIGN_LEFT)
            baos.write(ESC_BOLD_ON)
            baos.write("Item : ${productName.take(22)}\n".toByteArray(Charsets.US_ASCII))
            baos.write("Qty : ${effectiveQuantityOrUnit.take(16)}\n".toByteArray(Charsets.US_ASCII))
            if (discPct > 0 && effMrp > effPrice) {
                baos.write("MRP :$formattedMrp/-\n".toByteArray(Charsets.US_ASCII))
                baos.write("Offer Price :$formattedPrice/- ($discPct% OFF)\n".toByteArray(Charsets.US_ASCII))
            } else {
                val mrpLine = if (effMrp > 0.0) "MRP :$formattedMrp/-\n" else if (effPrice > 0.0) "Price :$formattedPrice/-\n" else "MRP :--\n"
                baos.write(mrpLine.toByteArray(Charsets.US_ASCII))
            }
            baos.write(ESC_BOLD_OFF)

            baos.write(ESC_ALIGN_CENTER)
            baos.write(byteArrayOf(0x1D, 0x68, 55))
            baos.write(byteArrayOf(0x1D, 0x77, 2))
            baos.write(byteArrayOf(0x1D, 0x48, 2))

            if (cleanCode.isNotBlank()) {
                val codeBytes = cleanCode.toByteArray(Charsets.US_ASCII)
                val len = codeBytes.size + 2
                val cmd = byteArrayOf(0x1D, 0x6B, 0x49, len.toByte(), 0x7B, 0x42)
                baos.write(cmd)
                baos.write(codeBytes)
                baos.write("\n".toByteArray(Charsets.US_ASCII))
            }
        }

        // 2. Feed paper
        if (gapMm > 0) {
            // Die-cut label paper: Feed paper until physical optical gap sensor is triggered (GS FF)
            baos.write(ESC_FEED_TO_GAP)
        } else {
            // Continuous roll paper: 2 lines gap feed without runaway gap sensing
            baos.write(byteArrayOf(0x1B, 0x32))
            baos.write(0x0A)
            baos.write(0x0A)
        }
        return baos.toByteArray()
    }

    /**
     * Builds ESC/POS protocol commands for 58mm thermal printers (continuous rolls or portable POS).
     */
    fun buildBarcodeEscPosBytes(
        productName: String,
        barcodeStr: String,
        price: Double,
        mrp: Double,
        quantity: Int,
        widthMm: Int = 50,
        heightMm: Int = 25,
        gapMm: Int = 2,
        invertOrientation: Boolean = false,
        density: String = StoreInfoManager.thermalPrinterDensity,
        quantityOrUnit: String = "1 N",
        sizeOrVariant: String? = null,
        subtitleOrTag: String = "",
        discountPercentage: Int? = null,
        storeName: String = StoreInfoManager.storeName,
        expiryDate: String? = null,
        labelStyle: String = "MODERN"
    ): ByteArray {
        val actualQty = quantity.coerceAtLeast(1)
        val single = buildSingleBarcodeEscPosBytes(
            productName = productName,
            barcodeStr = barcodeStr,
            price = price,
            mrp = mrp,
            widthMm = widthMm,
            heightMm = heightMm,
            gapMm = gapMm,
            invertOrientation = invertOrientation,
            density = density,
            quantityOrUnit = quantityOrUnit,
            sizeOrVariant = sizeOrVariant,
            subtitleOrTag = subtitleOrTag,
            discountPercentage = discountPercentage,
            storeName = storeName,
            expiryDate = expiryDate,
            labelStyle = labelStyle
        )
        if (actualQty == 1) return single

        val baos = ByteArrayOutputStream()
        repeat(actualQty) {
            baos.write(single)
        }
        return baos.toByteArray()
    }
}
