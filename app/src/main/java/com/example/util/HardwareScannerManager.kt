package com.example.util

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.EditText
import com.example.data.model.Product
import com.example.ui.screens.StorePreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScannedProductMatch(
    val product: Product,
    val unitPrice: Double,
    val unitType: String,
    val variantBarcode: String = "",
    val costPrice: Double = product.costPrice,
    val mrp: Double = product.mrp
)

sealed class KeyBurstResult {
    data object Ignored : KeyBurstResult()
    data object BufferedConsumed : KeyBurstResult()
    data class Completed(val barcode: String) : KeyBurstResult()
    data object DuplicateSuppressed : KeyBurstResult()
}

/**
 * Pure JVM-testable state machine for Bluetooth/USB HID keyboard-type barcode scanners.
 * Captures bursts of printable characters arriving within [maxInterCharMs] (~50 ms) of each other
 * and ending with Enter/Tab, while ignoring normal human typing (> 50 ms per key).
 */
class HardwareKeyBurstParser(
    private val maxInterCharMs: Long = 50L,
    private val minBarcodeLength: Int = 3,
    private val duplicateWindowMs: Long = 350L
) {
    private val buffer = StringBuilder()
    private var lastKeyTimeMs: Long = 0L
    private var lastEmittedCode: String = ""
    private var lastEmittedAtMs: Long = 0L

    fun onChar(ch: Char, nowMs: Long): KeyBurstResult {
        val delta = if (lastKeyTimeMs == 0L) Long.MAX_VALUE else (nowMs - lastKeyTimeMs)
        lastKeyTimeMs = nowMs

        if (delta > maxInterCharMs) {
            buffer.clear()
            buffer.append(ch)
            return KeyBurstResult.Ignored
        }

        buffer.append(ch)
        return if (buffer.length > 1) {
            KeyBurstResult.BufferedConsumed
        } else {
            KeyBurstResult.Ignored
        }
    }

    fun onTerminator(nowMs: Long): KeyBurstResult {
        val delta = if (lastKeyTimeMs == 0L) Long.MAX_VALUE else (nowMs - lastKeyTimeMs)
        lastKeyTimeMs = nowMs

        if (delta <= maxInterCharMs && buffer.length >= minBarcodeLength) {
            val barcode = buffer.toString().trim()
            buffer.clear()
            if (barcode.length >= minBarcodeLength) {
                if (barcode == lastEmittedCode && (nowMs - lastEmittedAtMs) < duplicateWindowMs) {
                    return KeyBurstResult.DuplicateSuppressed
                }
                lastEmittedCode = barcode
                lastEmittedAtMs = nowMs
                return KeyBurstResult.Completed(barcode)
            }
        }
        buffer.clear()
        return KeyBurstResult.Ignored
    }

    fun reset() {
        buffer.clear()
        lastKeyTimeMs = 0L
    }
}

/**
 * Manager for external Bluetooth / USB barcode scanners operating in Keyboard (HID) mode.
 *
 * Rules implemented:
 * 1) Capture hardware key events at Activity level (dispatchKeyEvent).
 *    Scan is a burst of characters arriving <= 50 ms apart and ending with Enter or Tab.
 *    Ignore normal typing (slower than 50 ms per key).
 * 2) Active anywhere on the POS screen (or Stock / Test Scan) even without the search box focused,
 *    and strictly ignored while the user is typing in another text field or input dialog.
 * 3) Look up product by barcode, including every barcode in barcodeVariantsJson.
 * 4) Respects beep and vibrate preferences from Scanner Settings.
 */
object HardwareScannerManager {

    private val _lastScannedBarcode = MutableStateFlow("")
    val lastScannedBarcode: StateFlow<String> = _lastScannedBarcode.asStateFlow()

    private val _scanEvents = MutableSharedFlow<String>(extraBufferCapacity = 10)
    val scanEvents: SharedFlow<String> = _scanEvents.asSharedFlow()

    @Volatile
    var isEnabled: Boolean = true

    private val parser = HardwareKeyBurstParser()
    private var lastConsumedKeyCode = -1

    private val activeCaptureScreens = mutableSetOf<String>()
    private val focusedOtherTextFields = mutableSetOf<String>()

    fun init(context: Context) {
        isEnabled = StorePreferences.isExternalScannerEnabled(context)
        val savedLastCode = StorePreferences.getLastScannedBarcode(context)
        if (savedLastCode.isNotBlank()) {
            _lastScannedBarcode.value = savedLastCode
        }
    }

    fun setLastScanned(code: String) {
        _lastScannedBarcode.value = code
    }

    /**
     * Marks a screen (e.g. "POS", "STOCK", "TEST_SCAN") as active for global external scanner capture.
     */
    @Synchronized
    fun setCaptureScreenActive(screenKey: String, active: Boolean) {
        if (active) {
            activeCaptureScreens.add(screenKey)
        } else {
            activeCaptureScreens.remove(screenKey)
            if (activeCaptureScreens.isEmpty()) {
                parser.reset()
            }
        }
    }

    /**
     * Marks whether a non-search text field or input dialog is currently focused/open.
     * While any other text field is focused, fast key capture is ignored completely.
     */
    @Synchronized
    fun setOtherTextFieldFocused(fieldKey: String, focused: Boolean) {
        if (focused) {
            focusedOtherTextFields.add(fieldKey)
            parser.reset()
        } else {
            focusedOtherTextFields.remove(fieldKey)
        }
    }

    @Synchronized
    fun isCaptureAllowed(hasNativeEditTextFocus: Boolean = false): Boolean {
        if (!isEnabled) return false
        if (hasNativeEditTextFocus) return false
        if (focusedOtherTextFields.isNotEmpty()) return false
        return activeCaptureScreens.isNotEmpty()
    }

    /**
     * Intercepts key events from Activity.dispatchKeyEvent.
     */
    fun onDispatchKeyEvent(event: KeyEvent, context: Context): Boolean {
        val hasNativeEditFocus = (context as? Activity)?.currentFocus is EditText
        if (!isCaptureAllowed(hasNativeEditTextFocus = hasNativeEditFocus)) {
            parser.reset()
            return false
        }

        val keyCode = event.keyCode

        // Consume matching ACTION_UP if we consumed ACTION_DOWN of the terminator
        if (event.action == KeyEvent.ACTION_UP) {
            if (keyCode == lastConsumedKeyCode) {
                lastConsumedKeyCode = -1
                return true
            }
            return false
        }

        if (event.action != KeyEvent.ACTION_DOWN) {
            return false
        }

        // Ignore pure modifier keys so Shift/Alt inside a barcode burst don't break timing
        if (KeyEvent.isModifierKey(keyCode)) {
            return false
        }

        val now = SystemClock.uptimeMillis()
        val isTerminator = keyCode == KeyEvent.KEYCODE_ENTER ||
            keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER ||
            keyCode == KeyEvent.KEYCODE_TAB

        if (isTerminator) {
            return when (val result = parser.onTerminator(now)) {
                is KeyBurstResult.Completed -> {
                    lastConsumedKeyCode = keyCode
                    _lastScannedBarcode.value = result.barcode
                    StorePreferences.setLastScannedBarcode(context, result.barcode)
                    _scanEvents.tryEmit(result.barcode)
                    true
                }
                is KeyBurstResult.DuplicateSuppressed -> {
                    lastConsumedKeyCode = keyCode
                    true
                }
                else -> false
            }
        }

        val c = getPrintableChar(event) ?: return false
        return when (parser.onChar(c, now)) {
            is KeyBurstResult.BufferedConsumed -> true
            else -> false
        }
    }

    private fun getPrintableChar(event: KeyEvent): Char? {
        val unicodeChar = event.keyCharacterMap.get(event.keyCode, event.metaState)
        if (unicodeChar != 0 && !Character.isISOControl(unicodeChar)) {
            return unicodeChar.toChar()
        }
        return when (event.keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> ('0' + (event.keyCode - KeyEvent.KEYCODE_0))
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> ('0' + (event.keyCode - KeyEvent.KEYCODE_NUMPAD_0))
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('a' + (event.keyCode - KeyEvent.KEYCODE_A))
            KeyEvent.KEYCODE_MINUS -> '-'
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> '+'
            KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_NUMPAD_DIVIDE -> '/'
            KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> '*'
            KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_NUMPAD_DOT -> '.'
            else -> null
        }
    }

    /**
     * Play short beep and/or vibration respecting Scanner Settings.
     */
    fun soundFeedback(context: Context, isSuccess: Boolean = true) {
        val beepOn = StorePreferences.isScannerBeepEnabled(context)
        val vibrateOn = StorePreferences.isScannerVibrateEnabled(context)

        if (vibrateOn) {
            BarcodeScannerEngine.vibrateShort(context, durationMs = if (isSuccess) 75L else 160L)
        }
        if (beepOn) {
            try {
                val toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
                toneGen.startTone(
                    if (isSuccess) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_NACK,
                    if (isSuccess) 130 else 200
                )
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    /**
     * Look up product by barcode, checking primary barcode and every barcode in barcodeVariantsJson.
     */
    fun findProductByBarcode(products: List<Product>, scannedBarcode: String): ScannedProductMatch? {
        val cleanCode = scannedBarcode.trim()
        if (cleanCode.isEmpty()) return null

        // 1. Check primary product barcode
        val primaryMatch = products.find { it.barcode.trim().equals(cleanCode, ignoreCase = true) }
        if (primaryMatch != null) {
            return ScannedProductMatch(
                product = primaryMatch,
                unitPrice = primaryMatch.sellingPrice,
                unitType = primaryMatch.unitType,
                variantBarcode = "",
                costPrice = primaryMatch.costPrice,
                mrp = primaryMatch.mrp
            )
        }

        // 2. Check barcodeVariantsJson across all products (covers variants, bulk tiers, AND secondary packaging)
        for (product in products) {
            val matched = ProductVariantParser.findMatchingRecord(product, variantBarcode = cleanCode)
            if (matched != null) {
                if (matched.isSecondaryTier) {
                    val ratio = when {
                        product.secondaryUnitRatio > 0.0 -> product.secondaryUnitRatio
                        matched.packQty > 0.0 -> matched.packQty
                        else -> 1.0
                    }
                    val secUnit = product.secondaryUnitType.trim()
                        .ifBlank { matched.unitLabel.trim() }
                        .ifBlank { matched.name.trim() }
                        .ifBlank { product.unitType.ifBlank { "pack" } }
                    val resolvedPrice = ProductVariantParser.resolveSecondaryPackPrice(
                        product = product,
                        fallbackRecordPrice = matched.unitPrice,
                        ratioOverride = ratio
                    )
                    val resolvedCost = when {
                        product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * ratio, 4)
                        matched.costPrice > 0.0 -> matched.costPrice
                        else -> 0.0
                    }
                    val resolvedMrp = when {
                        matched.mrp > 0.0 -> matched.mrp
                        product.mrp > 0.0 -> PosCartLogic.roundClean(product.mrp * ratio, 2)
                        else -> resolvedPrice
                    }
                    return ScannedProductMatch(
                        product = product,
                        unitPrice = resolvedPrice,
                        unitType = secUnit,
                        variantBarcode = matched.barcode,
                        costPrice = resolvedCost,
                        mrp = resolvedMrp
                    )
                }
                val unit = if (matched.isBulkTier) {
                    PosCartLogic.resolveSelectableUnitForBulkTier(product, matched)
                } else {
                    matched.name.trim().ifBlank { matched.effectiveUnitType(product.unitType) }
                }
                val resolvedPrice = when {
                    matched.unitPrice > 0.0 -> matched.unitPrice
                    matched.isBulkTier && matched.isPrimaryBulk && product.bulkPrice > 0.0 -> product.bulkPrice
                    else -> product.sellingPrice
                }
                val resolvedCost = when {
                    matched.costPrice > 0.0 -> matched.costPrice
                    product.costPrice > 0.0 -> PosCartLogic.roundClean(product.costPrice * matched.effectivePackQty(), 4)
                    else -> SaleCostCalculator.resolveUnitCost(product, unit, matched.barcode)
                }
                val resolvedMrp = if (matched.mrp > 0.0) matched.mrp else product.mrp
                return ScannedProductMatch(
                    product = product,
                    unitPrice = resolvedPrice,
                    unitType = unit,
                    variantBarcode = matched.barcode,
                    costPrice = resolvedCost,
                    mrp = resolvedMrp
                )
            }
        }

        return null
    }
}
