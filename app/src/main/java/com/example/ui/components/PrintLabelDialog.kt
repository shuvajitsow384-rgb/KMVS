package com.example.ui.components

import android.Manifest
import android.app.DatePickerDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.LabelPrinter
import com.example.util.ThermalPrintingService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

enum class BarcodeLabelSize(val title: String, val widthMm: Int, val heightMm: Int, val gapMm: Int) {
    SIZE_50_25("50 × 25 mm (Sticker)", 50, 25, 2),
    SIZE_50_30("50 × 30 mm", 50, 30, 2),
    SIZE_40_30("40 × 30 mm", 40, 30, 2),
    SIZE_38_25("38 × 25 mm", 38, 25, 2),
    SIZE_58_CONT("58 mm (Roll)", 48, 30, 0)
}

fun calculateExpiryPresetDate(monthsToAdd: Int): String {
    val cal = Calendar.getInstance()
    cal.add(Calendar.MONTH, monthsToAdd)
    val y = cal.get(Calendar.YEAR)
    val m = cal.get(Calendar.MONTH) + 1
    val d = cal.get(Calendar.DAY_OF_MONTH)
    return String.format(Locale.US, "%02d/%02d/%04d", d, m, y)
}

fun parseSafePriceInput(input: String, fallback: Double = 0.0): Double {
    return try {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed == ".") return 0.0

        val clean = if (trimmed.endsWith(".") && trimmed.count { it == '.' } == 1) {
            trimmed.dropLast(1)
        } else {
            trimmed
        }

        val parsed = clean.toDoubleOrNull() ?: return fallback
        when {
            parsed.isNaN() || parsed.isInfinite() -> fallback
            parsed < 0.0 -> 0.0
            parsed > 99_999_999.0 -> 99_999_999.0
            else -> parsed
        }
    } catch (_: Throwable) {
        fallback
    }
}

private fun parseProductBarcodeVariants(product: Product): List<BarcodeVariant> {
    val parsed = com.example.util.ProductVariantParser.parseRawJson(product.barcodeVariantsJson)
        .map { rec ->
            BarcodeVariant(
                barcode = rec.barcode,
                name = rec.name.ifBlank { rec.unitLabel },
                unitPrice = if (rec.unitPrice > 0.0) rec.unitPrice else product.sellingPrice,
                costPrice = if (rec.costPrice > 0.0) rec.costPrice else product.costPrice,
                mrp = if (rec.mrp > 0.0) rec.mrp else product.mrp,
                packQty = rec.effectivePackQty(),
                unitLabel = rec.unitLabel,
                tierType = rec.tierType,
                isPrimaryBulk = rec.isPrimaryBulk
            )
        }
    return com.example.util.BarcodeVariantPrintHelper.repairAndDeduplicateVariants(product, parsed)
}

private fun serializeProductBarcodeVariants(variants: List<BarcodeVariant>): String {
    val array = JSONArray()
    for (v in variants) {
        if (v.name.isBlank() && v.barcode.isBlank() && v.unitPrice <= 0.0 && v.unitLabel.isBlank()) continue
        val obj = JSONObject().apply {
            put("barcode", v.barcode.trim())
            put("name", v.name.trim())
            put("unitPrice", v.unitPrice)
            put("costPrice", v.costPrice)
            put("mrp", v.mrp)
            put("packQty", if (v.packQty.isFinite() && v.packQty > 0.0) v.packQty else 1.0)
            if (v.unitLabel.isNotBlank()) put("unitLabel", v.unitLabel.trim())
            put("tierType", v.tierType.ifBlank { com.example.util.ProductVariantParser.TIER_TYPE_VARIANT })
            if (v.isPrimaryBulk) put("isPrimaryBulk", true)
        }
        array.put(obj)
    }
    return array.toString()
}

private fun Product.hasBulkPricingConfig(): Boolean =
    com.example.util.BarcodeVariantPrintHelper.hasDistinctBulkConfig(this)

private fun Product.hasSecondaryPackagingConfig(): Boolean =
    secondaryUnitType.isNotBlank() ||
        secondaryUnitRatio > 1.0 ||
        com.example.util.ProductVariantParser.parseSecondaryBarcode(this).isNotBlank()

private fun Product.getEffectiveBulkPriceValue(): Double =
    com.example.util.BarcodeVariantPrintHelper.resolveEffectiveBulkPrice(this)

private fun Product.getEffectiveBulkQuantityValue(): Double =
    com.example.util.BarcodeVariantPrintHelper.resolveEffectiveBulkQuantity(this)

private fun Product.getEffectiveBulkUnitValue(): String =
    com.example.util.BarcodeVariantPrintHelper.resolveEffectiveBulkUnit(this)

private fun BarcodeVariant.getDisplayTitle(productName: String): String =
    if (name.isNotBlank()) "$productName (${name})" else productName

private fun BarcodeVariant.getShortLabel(): String =
    name.ifBlank { "Variant" }

private fun BarcodeVariant.getEffectiveMrp(fallbackMrp: Double): Double =
    when {
        mrp > 0.0 -> mrp
        unitPrice > 0.0 -> unitPrice
        else -> fallbackMrp
    }

private fun formatCleanNumberString(value: Double): String {
    if (value <= 0.0) return ""
    return if (value % 1.0 == 0.0) value.toLong().toString()
    else String.format(Locale.US, "%.2f", value)
}

private val EXPIRY_INPUT_PATTERNS = listOf(
    "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "yyyy/MM/dd",
    "dd/MM/yy", "dd-MM-yy", "d/M/yyyy", "d-M-yyyy", "dd MMM yyyy"
)

private fun parseExpiryCalendarLocal(raw: String?): Calendar? {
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

private fun formatExpiryDisplayLocal(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isBlank()) return ""
    val cal = parseExpiryCalendarLocal(trimmed) ?: return trimmed
    return String.format(
        Locale.US,
        "%02d/%02d/%04d",
        cal.get(Calendar.DAY_OF_MONTH),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.YEAR)
    )
}

private fun translateUnitLabel(unit: String, isBn: Boolean): String {
    if (!isBn) return unit
    return when (unit.lowercase(Locale.ROOT)) {
        "gram", "gm" -> "গ্রাম"
        "kg" -> "কেজি"
        "ml" -> "মিলি"
        "litre", "liter", "l" -> "লিটার"
        "piece", "pcs" -> "পিস"
        "packet", "pkt" -> "প্যাকেট"
        "box" -> "বক্স"
        "dozen" -> "ডজন"
        "strip" -> "পাতা"
        "bottle" -> "বোতল"
        else -> unit
    }
}

private const val PREF_LABEL_PRINTER_DENSITY = "label_printer_density"

private data class PdfStickerItem(
    val storeName: String,
    val productName: String,
    val barcodeStr: String,
    val price: Double,
    val mrp: Double,
    val widthMm: Int,
    val heightMm: Int,
    val quantityOrUnit: String,
    val subtitleOrTag: String,
    val discountPercentage: Int?,
    val expiryDate: String?,
    val copies: Int
)

private fun printStickerPdfSheet(
    context: Context,
    items: List<PdfStickerItem>,
    jobName: String
) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
    if (printManager == null) {
        Toast.makeText(context, "Print service unavailable", Toast.LENGTH_SHORT).show()
        return
    }

    val expandedLabels = buildList {
        for (item in items) {
            repeat(item.copies.coerceIn(1, 500)) {
                add(item)
            }
        }
    }
    if (expandedLabels.isEmpty()) return

    val cols = 3
    val rows = 8
    val perPage = cols * rows
    val totalPages = (expandedLabels.size + perPage - 1) / perPage

    val adapter = object : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder("$jobName.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(totalPages)
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?
        ) {
            val pdf = PdfDocument()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val borderPaint = Paint().apply {
                color = AndroidColor.LTGRAY
                style = Paint.Style.STROKE
                strokeWidth = 0.6f
            }

            val colWidth = 178
            val rowHeight = 95
            val startX = 28
            val startY = 36

            val bitmapCache = mutableMapOf<String, Bitmap?>()

            try {
                var drawn = 0
                for (p in 0 until totalPages) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback?.onWriteCancelled()
                        return
                    }
                    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, p + 1).create()
                    val page = pdf.startPage(pageInfo)
                    val canvas = page.canvas

                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            if (drawn >= expandedLabels.size) break
                            val entry = expandedLabels[drawn]
                            val cacheKey = "${entry.barcodeStr}_${entry.productName}_${entry.price}_${entry.mrp}_${entry.quantityOrUnit}_${entry.expiryDate}"
                            val bmp = bitmapCache.getOrPut(cacheKey) {
                                LabelPrinter.generateBarcodeLabelBitmap(
                                    storeName = entry.storeName,
                                    productName = entry.productName,
                                    barcodeStr = entry.barcodeStr,
                                    price = entry.price,
                                    mrp = entry.mrp,
                                    widthMm = entry.widthMm,
                                    heightMm = entry.heightMm,
                                    quantityOrUnit = entry.quantityOrUnit,
                                    subtitleOrTag = entry.subtitleOrTag,
                                    discountPercentage = entry.discountPercentage,
                                    expiryDate = entry.expiryDate
                                )
                            }

                            val x = startX + c * colWidth
                            val y = startY + r * rowHeight
                            val destRect = Rect(x + 4, y + 4, x + colWidth - 8, y + rowHeight - 8)
                            canvas.drawRect(destRect, borderPaint)
                            if (bmp != null) {
                                canvas.drawBitmap(bmp, null, destRect, paint)
                            }
                            drawn++
                        }
                    }
                    pdf.finishPage(page)
                }

                FileOutputStream(destination?.fileDescriptor).use { out ->
                    pdf.writeTo(out)
                }
                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback?.onWriteFailed(e.message)
            } finally {
                pdf.close()
            }
        }
    }

    printManager.print(jobName, adapter, PrintAttributes.Builder().build())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintLabelDialog(
    product: Product,
    viewModel: StoreViewModel? = null,
    onUpdateProduct: ((Product) -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val tabletWidth = isTabletWidth()

    val productName = product.nameEn.ifBlank { product.nameBn }
    val barcodeStr = product.barcode
    val sellingPrice = product.sellingPrice
    val mrpPrice = product.mrp
    val initialQuantity = "1 ${product.unitType.ifBlank { "piece" }}"
    val initialTag = ""
    val initialExpiryDate = product.expiryDate.ifBlank { null }

    val saveProductUpdate: (Product) -> Unit = { updated ->
        viewModel?.saveProduct(updated) { res ->
            if (res.isFailure) {
                Toast.makeText(
                    context,
                    res.exceptionOrNull()?.message ?: "Failed to sync product price update",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        onUpdateProduct?.invoke(updated)
    }

    val allExistingProducts = viewModel?.products?.value.orEmpty()
    val initialVariants = remember(product.id, product.barcodeVariantsJson) {
        parseProductBarcodeVariants(product)
    }

    var activeVariant by remember(product.id) { mutableStateOf<BarcodeVariant?>(null) }
    var selectedVariantIndex by remember(product.id) { mutableIntStateOf(-1) }
    var effectiveVariants by remember(product.id, product.barcodeVariantsJson) {
        mutableStateOf(initialVariants)
    }
    var activeBarcodeStr by remember(product.id, barcodeStr) {
        mutableStateOf(barcodeStr)
    }

    var showInlineAddVariant by remember { mutableStateOf(false) }
    var editingVariantIndex by remember { mutableStateOf<Int?>(null) }
    var variantPendingDeleteIndex by remember { mutableStateOf<Int?>(null) }
    var inlineBarcodeSaveError by remember { mutableStateOf<String?>(null) }

    var labelQtyText by remember { mutableStateOf("1") }
    val labelQty = remember(labelQtyText) {
        try {
            val trimmed = labelQtyText.trim()
            if (trimmed.isEmpty()) 1
            else {
                val parsedLong = trimmed.toLongOrNull()
                    ?: if (trimmed.all { it.isDigit() } && trimmed.isNotEmpty()) trimmed.take(6).toLongOrNull() else null
                (parsedLong ?: 1L).coerceIn(1L, 500L).toInt()
            }
        } catch (_: Throwable) {
            1
        }
    }

    var selectedSize by remember { mutableStateOf(BarcodeLabelSize.SIZE_50_25) }
    var selectedProtocol by remember { mutableStateOf("TSPL") }
    var invertOrientation by remember { mutableStateOf(false) }
    var selectedDensity by remember {
        mutableStateOf(
            context.getSharedPreferences("store_settings_prefs", Context.MODE_PRIVATE)
                .getString(PREF_LABEL_PRINTER_DENSITY, "150") ?: "150"
        )
    }
    val coroutineScope = rememberCoroutineScope()
    var isPrinting by remember { mutableStateOf(false) }
    var isCalibrating by remember { mutableStateOf(false) }
    var isBatchPrintingAll by remember { mutableStateOf(false) }
    var showPrinterGuide by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf("") }

    var hasBluetoothPermission by remember {
        mutableStateOf(ThermalPrintingService.hasBluetoothPermission(context))
    }
    var pairedPrinters by remember {
        mutableStateOf(ThermalPrintingService.getPairedPrinters(context))
    }
    var selectedPrinterAddress by remember {
        mutableStateOf(StorePreferences.getDefaultPrinterAddress(context).ifBlank { null })
    }

    val bluetoothPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN
            )
        }
    }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.all { it }
        hasBluetoothPermission = granted
        if (granted) {
            pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
            if (selectedPrinterAddress.isNullOrBlank() && pairedPrinters.isNotEmpty()) {
                selectedPrinterAddress = pairedPrinters.first().address
            }
            statusMsg = ""
        } else {
            val msg = if (isBn) "ব্লুটুথ প্রিন্টার ব্যবহারের অনুমতি প্রয়োজন" else "Bluetooth permission is required to print"
            statusMsg = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        hasBluetoothPermission = ThermalPrintingService.hasBluetoothPermission(context)
        pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
        if (selectedPrinterAddress.isNullOrBlank() && pairedPrinters.isNotEmpty()) {
            selectedPrinterAddress = pairedPrinters.first().address
        }
    }

    // Editable label content
    var editableStoreName by remember(product.id) {
        mutableStateOf(StorePreferences.getStoreName(context).ifBlank { "KALI MATA VARIETY STORE" })
    }
    var editableItemName by remember(product.id) {
        mutableStateOf(productName.ifBlank { "SLD" })
    }
    val effectiveInitialQty = initialQuantity.ifBlank { "1 Piece" }
    var editableQuantity by remember(product.id) {
        mutableStateOf(effectiveInitialQty)
    }
    var editableTag by remember(product.id) {
        mutableStateOf(initialTag)
    }
    var editableExpiryDate by remember(product.id) {
        mutableStateOf(formatExpiryDisplayLocal(initialExpiryDate))
    }
    val selectedLabelStyle = "MODERN"

    // MRP & Selling price with automatic discount percentage logic
    val initialEffectiveMrp = when {
        mrpPrice > 0.0 -> mrpPrice
        sellingPrice > 0.0 -> sellingPrice
        else -> 0.0
    }
    var editableMrpText by remember(product.id) {
        mutableStateOf(formatCleanNumberString(initialEffectiveMrp))
    }
    var editablePriceText by remember(product.id) {
        mutableStateOf(formatCleanNumberString(sellingPrice))
    }
    var shouldUpdateStorePrice by remember(product.id) { mutableStateOf(false) }

    val persistVariantsToInventory: (List<BarcodeVariant>) -> Unit = { updatedList ->
        val updatedProduct = product.copy(
            barcodeVariantsJson = serializeProductBarcodeVariants(updatedList),
            needsSync = true
        )
        saveProductUpdate(updatedProduct)
    }

    val persistPriceOrMrpToInventory: (Double, Double?) -> Unit = { newSelling, newMrp ->
        val updatedProduct = product.copy(
            sellingPrice = newSelling,
            mrp = newMrp ?: product.mrp,
            needsSync = true
        )
        saveProductUpdate(updatedProduct)
    }

    val resolveReadyPrinterAddress: () -> String? = {
        if (!ThermalPrintingService.hasBluetoothPermission(context)) {
            bluetoothPermissionLauncher.launch(bluetoothPermissions)
            null
        } else {
            val addr = selectedPrinterAddress?.takeIf { it.isNotBlank() }
                ?: pairedPrinters.firstOrNull()?.address
            if (addr.isNullOrBlank()) {
                val msg = if (isBn) "কোনো ব্লুটুথ প্রিন্টার নির্বাচিত নেই!" else "No Bluetooth printer selected!"
                statusMsg = msg
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                null
            } else {
                addr
            }
        }
    }

    // Selection helpers for Variants, Wholesale & Bulk Box
    val selectVariant: (BarcodeVariant?, Int) -> Unit = { variant, index ->
        inlineBarcodeSaveError = null
        activeVariant = variant
        selectedVariantIndex = if (variant != null) index else -1
        if (variant != null) {
            activeBarcodeStr = variant.barcode
            editableItemName = variant.getDisplayTitle(productName)
            editableQuantity = com.example.util.BarcodeVariantPrintHelper.formatStickerQuantity(variant, product.unitType)
            editablePriceText = formatCleanNumberString(variant.unitPrice)
            val effMrp = variant.getEffectiveMrp(initialEffectiveMrp)
            editableMrpText = formatCleanNumberString(effMrp)
            editableTag = com.example.util.BarcodeVariantPrintHelper.resolveStickerTag(variant, product)
        } else {
            activeBarcodeStr = barcodeStr
            editableItemName = productName
            editableQuantity = effectiveInitialQty
            editablePriceText = formatCleanNumberString(sellingPrice)
            editableMrpText = formatCleanNumberString(initialEffectiveMrp)
            editableTag = initialTag
        }
    }

    val selectWholesale: () -> Unit = {
        inlineBarcodeSaveError = null
        activeVariant = null
        selectedVariantIndex = -1
        activeBarcodeStr = barcodeStr
        editableItemName = productName
        editableQuantity = effectiveInitialQty
        val wsPrice = product.wholesalePrice
        editablePriceText = formatCleanNumberString(wsPrice)
        editableMrpText = formatCleanNumberString(initialEffectiveMrp)
        editableTag = "WHOLESALE"
    }

    val selectBulkBox: () -> Unit = {
        inlineBarcodeSaveError = null
        val (nextList, targetBoxVar) = com.example.util.BarcodeVariantPrintHelper.selectOrCreateBoxBulkVariant(
            product = product,
            currentVariants = effectiveVariants,
            existingProducts = allExistingProducts
        )
        if (nextList != effectiveVariants) {
            effectiveVariants = nextList
            persistVariantsToInventory(nextList)
        }
        val boxIdx = nextList.indexOf(targetBoxVar).let { idx ->
            if (idx >= 0) idx else nextList.indexOfFirst { it.barcode == targetBoxVar.barcode && com.example.util.BarcodeVariantPrintHelper.isBulkTier(it) }
        }
        activeVariant = targetBoxVar
        selectedVariantIndex = boxIdx
        activeBarcodeStr = targetBoxVar.barcode
        editableItemName = "${productName.take(18)} (Box)"
        editableQuantity = com.example.util.BarcodeVariantPrintHelper.formatStickerQuantity(targetBoxVar, product.unitType)
        editablePriceText = formatCleanNumberString(targetBoxVar.unitPrice)
        editableMrpText = formatCleanNumberString(targetBoxVar.getEffectiveMrp(targetBoxVar.unitPrice))
        editableTag = "BULK BOX"
    }

    val selectSecondaryPack: () -> Unit = {
        inlineBarcodeSaveError = null
        val secUnit = product.secondaryUnitType.trim().ifBlank { "packet" }
        val existingSecVar = effectiveVariants.find { v ->
            com.example.util.BarcodeVariantPrintHelper.isSecondaryTier(v)
        }
        val secRatio = if (product.secondaryUnitRatio > 0.0) {
            product.secondaryUnitRatio
        } else {
            existingSecVar?.packQty?.takeIf { it > 0.0 } ?: 1.0
        }
        val resolvedPackPrice = com.example.util.ProductVariantParser.resolveSecondaryPackPrice(
            product = product,
            fallbackRecordPrice = existingSecVar?.unitPrice ?: 0.0,
            ratioOverride = secRatio
        )
        val resolvedCost = if (product.costPrice > 0.0) {
            com.example.util.PosCartLogic.roundClean(product.costPrice * secRatio, 4)
        } else {
            existingSecVar?.costPrice ?: 0.0
        }
        val resolvedMrp = when {
            existingSecVar != null && existingSecVar.mrp > 0.0 -> existingSecVar.mrp
            product.mrp > 0.0 -> com.example.util.PosCartLogic.roundClean(product.mrp * secRatio, 2)
            else -> resolvedPackPrice
        }

        val secBarcode = existingSecVar?.barcode?.trim()?.takeIf { it.isNotBlank() }
            ?: com.example.util.BarcodeVariantPrintHelper.generateDistinctBarcode(
                product = product,
                currentVariants = effectiveVariants,
                existingProducts = allExistingProducts
            )

        val targetVar = BarcodeVariant(
            barcode = secBarcode,
            name = secUnit,
            unitPrice = resolvedPackPrice,
            costPrice = resolvedCost,
            mrp = resolvedMrp,
            packQty = secRatio,
            unitLabel = secUnit,
            tierType = com.example.util.ProductVariantParser.TIER_TYPE_SECONDARY,
            isPrimaryBulk = false
        )
        val withoutOldSec = effectiveVariants.filterNot {
            com.example.util.BarcodeVariantPrintHelper.isSecondaryTier(it)
        }
        val baseListWithSec = withoutOldSec + targetVar
        // Auto-create & sync linked Box/Bulk variant when tapping a packet barcode variant
        val (syncedList, _) = com.example.util.BarcodeVariantPrintHelper.ensureLinkedBoxBulkForPacket(
            product = product,
            currentVariants = baseListWithSec,
            packetVariant = targetVar,
            existingProducts = allExistingProducts
        )
        if (syncedList != effectiveVariants) {
            effectiveVariants = syncedList
            persistVariantsToInventory(syncedList)
        }
        val secIdx = syncedList.indexOfFirst {
            com.example.util.BarcodeVariantPrintHelper.isSecondaryTier(it)
        }
        val persistedSec = if (secIdx >= 0) syncedList[secIdx] else targetVar
        activeVariant = persistedSec
        selectedVariantIndex = secIdx
        activeBarcodeStr = persistedSec.barcode
        editableItemName = "${productName.take(18)} ($secUnit)"
        editableQuantity = com.example.util.BarcodeVariantPrintHelper.formatStickerQuantity(persistedSec, product.unitType)
        editablePriceText = formatCleanNumberString(persistedSec.unitPrice)
        editableMrpText = formatCleanNumberString(persistedSec.getEffectiveMrp(persistedSec.unitPrice))
        editableTag = com.example.util.BarcodeVariantPrintHelper.resolveStickerTag(persistedSec, product)
    }

    val currentPrice = remember(editablePriceText) {
        parseSafePriceInput(editablePriceText, fallback = 0.0)
    }
    val currentMrp = remember(editableMrpText, currentPrice) {
        val parsed = parseSafePriceInput(editableMrpText, fallback = 0.0)
        if (parsed > 0.0) parsed else currentPrice
    }

    val currentDiscPct = remember(currentMrp, currentPrice) {
        if (currentMrp > currentPrice && currentMrp > 0.0 && currentPrice > 0.0) {
            (((currentMrp - currentPrice) / currentMrp) * 100.0).roundToInt().coerceIn(1, 99)
        } else {
            0
        }
    }

    val previewBitmap = remember(
        editableStoreName,
        editableItemName,
        activeBarcodeStr,
        currentPrice,
        currentMrp,
        selectedSize,
        editableQuantity,
        editableTag,
        currentDiscPct,
        editableExpiryDate,
        selectedLabelStyle
    ) {
        LabelPrinter.generateBarcodeLabelBitmap(
            storeName = editableStoreName,
            productName = editableItemName,
            barcodeStr = activeBarcodeStr,
            price = currentPrice,
            mrp = currentMrp,
            widthMm = selectedSize.widthMm,
            heightMm = selectedSize.heightMm,
            quantityOrUnit = editableQuantity,
            subtitleOrTag = editableTag,
            discountPercentage = if (currentDiscPct > 0) currentDiscPct else null,
            expiryDate = editableExpiryDate.trim().ifBlank { null },
            labelStyle = selectedLabelStyle
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(
                        if (tabletWidth) Modifier.heightIn(max = 820.dp)
                        else Modifier.fillMaxHeight(0.94f)
                    )
                    .imePadding()
                    .clip(RoundedCornerShape(24.dp))
                    .testTag("print_label_dialog_surface"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Dialog Title Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Print,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = if (isBn) "বারকোড স্টিকার প্রিন্ট করুন" else "Print Barcode Stickers",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (isBn) "MRP ও অফার প্রাইস সহ থার্মাল লেবেল" else "Thermal Label with MRP & Offer Price",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = adaptiveBodySize(12.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                if (shouldUpdateStorePrice && activeVariant == null) {
                                    persistPriceOrMrpToInventory(currentPrice, if (currentMrp > 0.0) currentMrp else null)
                                }
                                onDismissRequest()
                            },
                            modifier = Modifier
                                .then(if (tabletWidth) Modifier.size(TABLET_MIN_TOUCH_TARGET) else Modifier)
                                .testTag("print_label_close_icon")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Scrollable Body matching PrintBarcodeModalDialog section order
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 0. Pack Size & Bulk Price Variant Selector Card
                        val showBoxBulkChip = com.example.util.BarcodeVariantPrintHelper.shouldShowBoxBulkChip(
                            product = product,
                            variants = effectiveVariants
                        )
                        val showSecondaryChip = product.hasSecondaryPackagingConfig()
                        val hasPackOptions = effectiveVariants.isNotEmpty() ||
                            product.wholesalePrice > 0 ||
                            showBoxBulkChip ||
                            showSecondaryChip

                        if (hasPackOptions) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Layers,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (isBn) "📦 ভ্যারিয়েন্টসমূহ:" else "📦 Variant Options:",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Surface(
                                        onClick = {
                                            editingVariantIndex = null
                                            showInlineAddVariant = true
                                        },
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .then(if (tabletWidth) Modifier.heightIn(min = 36.dp) else Modifier)
                                            .testTag("add_variant_inline_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = if (isBn) "যোগ করুন" else "Add",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val isRetailSelected =
                                        activeVariant == null && editableTag != "WHOLESALE" && editableTag != "BULK BOX"
                                    DialogPillSegmentButton(
                                        selected = isRetailSelected,
                                        label = if (isBn) "খুচরা (Retail)" else "Standard Retail",
                                        icon = Icons.Default.Sell,
                                        isTablet = tabletWidth,
                                        onClick = { selectVariant(null, -1) }
                                    )

                                    if (product.wholesalePrice > 0) {
                                        val isWholesaleSelected =
                                            activeVariant == null && editableTag == "WHOLESALE"
                                        DialogPillSegmentButton(
                                            selected = isWholesaleSelected,
                                            label = if (isBn) {
                                                "পাইকারি (₹${"%.0f".format(product.wholesalePrice)})"
                                            } else {
                                                "Wholesale (₹${"%.0f".format(product.wholesalePrice)})"
                                            },
                                            icon = Icons.Default.Storefront,
                                            isTablet = tabletWidth,
                                            onClick = selectWholesale
                                        )
                                    }

                                    if (showBoxBulkChip) {
                                        val primaryBulkRec = effectiveVariants.firstOrNull { v ->
                                            com.example.util.BarcodeVariantPrintHelper.isBulkTier(v) && v.isPrimaryBulk
                                        } ?: effectiveVariants.firstOrNull { v ->
                                            com.example.util.BarcodeVariantPrintHelper.isBulkTier(v)
                                        }
                                        val boxChipPrice = primaryBulkRec?.unitPrice?.takeIf { it > 0.0 }
                                            ?: product.getEffectiveBulkPriceValue()
                                        val isBoxSelected =
                                            (activeVariant != null && com.example.util.BarcodeVariantPrintHelper.isBulkTier(activeVariant!!) &&
                                                (activeVariant!!.isPrimaryBulk || editableTag == "BULK BOX")) ||
                                                (activeVariant == null && editableTag == "BULK BOX")
                                        DialogPillSegmentButton(
                                            selected = isBoxSelected,
                                            label = if (isBn) {
                                                "বক্স/বাল্ক (₹${"%.0f".format(boxChipPrice)})"
                                            } else {
                                                "Box/Bulk (₹${"%.0f".format(boxChipPrice)})"
                                            },
                                            icon = Icons.Default.Inventory2,
                                            isTablet = tabletWidth,
                                            onClick = selectBulkBox,
                                            modifier = Modifier.testTag("print_label_box_bulk_chip")
                                        )
                                    }

                                    if (showSecondaryChip) {
                                        val isSecSelected = activeVariant != null &&
                                            com.example.util.BarcodeVariantPrintHelper.isSecondaryTier(activeVariant!!)
                                        val secUnitLabel = product.secondaryUnitType.trim().ifBlank { "Pack" }
                                        val secRecord = effectiveVariants.find {
                                            com.example.util.BarcodeVariantPrintHelper.isSecondaryTier(it)
                                        }
                                        val secPrice = com.example.util.ProductVariantParser.resolveSecondaryPackPrice(
                                            product = product,
                                            fallbackRecordPrice = secRecord?.unitPrice ?: 0.0
                                        )
                                        DialogPillSegmentButton(
                                            selected = isSecSelected,
                                            label = if (isBn) {
                                                "প্যাক: $secUnitLabel (₹${"%.0f".format(secPrice)})"
                                            } else {
                                                "$secUnitLabel (₹${"%.0f".format(secPrice)})"
                                            },
                                            icon = Icons.Default.Inventory2,
                                            isTablet = tabletWidth,
                                            onClick = selectSecondaryPack,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("print_label_secondary_pack_chip")
                                        )
                                    }

                                    effectiveVariants.forEachIndexed { idx, v ->
                                        val hideInCustomStrip = com.example.util.BarcodeVariantPrintHelper.isDedicatedChipVariant(
                                            variant = v,
                                            hasBoxChip = showBoxBulkChip,
                                            hasSecondaryChip = showSecondaryChip
                                        )
                                        if (!hideInCustomStrip) {
                                            val isVarSelected = activeVariant != null && selectedVariantIndex == idx
                                            DialogPillSegmentButton(
                                                selected = isVarSelected,
                                                label = "${v.getShortLabel()} (₹${"%.0f".format(v.unitPrice)})",
                                                icon = Icons.Default.QrCode,
                                                isTablet = tabletWidth,
                                                onClick = {
                                                    selectVariant(v, idx)
                                                    if (com.example.util.BarcodeVariantPrintHelper.isPacketLikeVariant(v)) {
                                                        val (syncedList, _) = com.example.util.BarcodeVariantPrintHelper.ensureLinkedBoxBulkForPacket(
                                                            product = product,
                                                            currentVariants = effectiveVariants,
                                                            packetVariant = v,
                                                            existingProducts = allExistingProducts
                                                        )
                                                        if (syncedList != effectiveVariants) {
                                                            effectiveVariants = syncedList
                                                            persistVariantsToInventory(syncedList)
                                                            val nextIdx = syncedList.indexOfFirst {
                                                                it.barcode == v.barcode && it.name == v.name
                                                            }.takeIf { it >= 0 } ?: idx
                                                            selectedVariantIndex = nextIdx
                                                            activeVariant = syncedList.getOrNull(nextIdx) ?: v
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }

                                val currentActive = activeVariant
                                if (currentActive != null) {
                                    val isSecondaryActive = com.example.util.BarcodeVariantPrintHelper.isSecondaryTier(currentActive)
                                    val isBulkActive = com.example.util.BarcodeVariantPrintHelper.isBulkTier(currentActive)
                                    val resolvedActiveIdx = if (selectedVariantIndex in effectiveVariants.indices) {
                                        selectedVariantIndex
                                    } else {
                                        effectiveVariants.indexOfFirst {
                                            it.barcode == currentActive.barcode &&
                                                it.tierType.equals(currentActive.tierType, ignoreCase = true)
                                        }
                                    }
                                    val qtyDisplayStr = com.example.util.BarcodeVariantPrintHelper.formatStickerQuantity(
                                        variant = currentActive,
                                        baseUnit = product.unitType
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(
                                            0.5.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = when {
                                                        isSecondaryActive -> if (isBn) "প্যাক বারকোড: $activeBarcodeStr" else "Pack Barcode: $activeBarcodeStr"
                                                        isBulkActive -> if (isBn) "বক্স বারকোড: $activeBarcodeStr" else "Box Barcode: $activeBarcodeStr"
                                                        isBn -> "ভ্যারিয়েন্ট বারকোড: $activeBarcodeStr"
                                                        else -> "Variant Barcode: $activeBarcodeStr"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 10.5.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (isBn) {
                                                        "পরিমাণ: $qtyDisplayStr • মূল্য: ₹$editablePriceText"
                                                    } else {
                                                        "Qty: $qtyDisplayStr • Price: ₹$editablePriceText"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 10.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                if (resolvedActiveIdx >= 0) {
                                                    IconButton(
                                                        onClick = {
                                                            editingVariantIndex = resolvedActiveIdx
                                                            showInlineAddVariant = true
                                                        },
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("edit_active_variant_button")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Edit,
                                                            contentDescription = if (isBn) "ভ্যারিয়েন্ট সম্পাদনা" else "Edit variant",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            variantPendingDeleteIndex = resolvedActiveIdx
                                                        },
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("delete_active_variant_button")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Delete,
                                                            contentDescription = if (isBn) "ভ্যারিয়েন্ট মুছুন" else "Delete variant",
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                onClick = {
                                    editingVariantIndex = null
                                    showInlineAddVariant = true
                                },
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    0.5.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_pack_variant_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Layers,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "আলাদা মাপের প্যাকেটের বারকোড চান? (৫০০গ্রা, ১কেজি...)"
                                            } else {
                                                "Different pack size barcode? (500g, 1Kg...)"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontSize = adaptiveBodySize(11.5.sp),
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    Text(
                                        text = if (isBn) "+ ভ্যারিয়েন্ট" else "+ Add Pack",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        // 1. Barcode Label Visual Preview Box (Physical thermal sticker mockup)
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.5.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            ),
                            shadowElevation = 3.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sticker_preview_card")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp)
                            ) {
                                if (previewBitmap != null) {
                                    Image(
                                        bitmap = previewBitmap.asImageBitmap(),
                                        contentDescription = "Label Graphic Preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth(0.96f)
                                            .heightIn(min = 110.dp, max = 185.dp)
                                    )
                                } else {
                                    val formattedMrp = formatCleanNumberString(currentMrp).ifBlank { "0" }
                                    val formattedPrice = formatCleanNumberString(currentPrice).ifBlank { "0" }

                                    Text(
                                        text = editableStoreName.uppercase(Locale.US),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Black,
                                        color = Color.Black,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 2.dp, bottom = 4.dp)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 1.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Item : ${editableItemName.ifBlank { "ITEM" }.uppercase(Locale.US)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Black,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (editableTag.isNotBlank()) {
                                            Text(
                                                text = editableTag.uppercase(Locale.US),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.Black
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 1.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Qty : ${editableQuantity.trim()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Black
                                        )
                                        val cleanExp = formatExpiryDisplayLocal(editableExpiryDate)
                                        if (cleanExp.isNotBlank()) {
                                            Text(
                                                text = "Exp : $cleanExp",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.Black
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (currentDiscPct > 0 && currentMrp > currentPrice) {
                                            Text(
                                                text = "Offer : $formattedPrice/-",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.Black
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "MRP : $formattedMrp/-",
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        textDecoration = TextDecoration.LineThrough
                                                    ),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.Black
                                                )
                                                Text(
                                                    text = "$currentDiscPct% OFF",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.Black
                                                )
                                            }
                                        } else {
                                            val priceText = when {
                                                currentMrp > 0.0 -> "MRP : $formattedMrp/-"
                                                currentPrice > 0.0 -> "Price : $formattedPrice/-"
                                                else -> "MRP : --"
                                            }
                                            Text(
                                                text = priceText,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.Black
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. MRP, Discount & Price Configuration Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.04f),
                                    RoundedCornerShape(10.dp)
                                )
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isBn) {
                                    "💰 দাম ও ডিসকাউন্ট সেটিং (সঠিক MRP লজিক):"
                                } else {
                                    "💰 Price & MRP Configuration (Proper Logic):"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = editableMrpText,
                                    onValueChange = { input ->
                                        if (input.length <= 12) editableMrpText = input
                                    },
                                    label = { Text("MRP (₹)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    placeholder = { Text("e.g. 225") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("label_mrp_input")
                                )

                                OutlinedTextField(
                                    value = editablePriceText,
                                    onValueChange = { input ->
                                        if (input.length <= 12) editablePriceText = input
                                    },
                                    label = {
                                        Text(
                                            text = if (isBn) "অফার / বিক্রয় মূল্য (₹) *" else "Offer / Selling Price (₹) *",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    placeholder = { Text("Selling Price") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("label_selling_price_input")
                                )
                            }

                            // Warning if Offer Price exceeds MRP
                            if (currentPrice > currentMrp && currentMrp > 0.0) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isBn) "⚠️ অফার মূল্য MRP এর চেয়ে বেশি হতে পারে না।" else "⚠️ Offer price cannot exceed MRP.",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { editableMrpText = editablePriceText },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = if (isBn) "MRP ঠিক করুন" else "Fix MRP",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // Quick Discount % Selection Chips
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (isBn) "দ্রুত ডিসকাউন্ট (% OFF নির্বাচন করুন):" else "Quick Discount (% OFF):",
                                    fontSize = adaptiveBodySize(11.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                val discountOptions = listOf(0, 5, 10, 15, 20, 25, 50)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    discountOptions.forEach { pct ->
                                        val isSelected = currentDiscPct == pct
                                        DialogPillSegmentButton(
                                            selected = isSelected,
                                            label = if (pct == 0) (if (isBn) "০%" else "None") else "$pct%",
                                            isRecommended = pct == 10,
                                            isTablet = tabletWidth,
                                            onClick = {
                                                val effMrp = if (currentMrp > 0.0) currentMrp else currentPrice
                                                if (effMrp > 0.0) {
                                                    if (editableMrpText.isBlank() || currentMrp <= 0.0) {
                                                        editableMrpText = formatCleanNumberString(effMrp)
                                                    }
                                                    editablePriceText = if (pct == 0) {
                                                        editableMrpText
                                                    } else {
                                                        formatCleanNumberString(effMrp * (1.0 - (pct / 100.0)))
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            // Savings banner if discount is present
                            if (currentDiscPct > 0 && currentMrp > currentPrice) {
                                val savings = currentMrp - currentPrice
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.LocalOffer,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isBn) {
                                                "গ্রাহক ছাড়: ${currentDiscPct}% OFF (সাশ্রয় ₹" + "%.2f".format(savings) + ")"
                                            } else {
                                                "Customer Discount: ${currentDiscPct}% OFF (Save ₹" + "%.2f".format(savings) + ")"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            // Optional toggle to sync edited price to store inventory
                            if (activeVariant == null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                        .clickable {
                                            shouldUpdateStorePrice = !shouldUpdateStorePrice
                                            if (shouldUpdateStorePrice) {
                                                persistPriceOrMrpToInventory(
                                                    currentPrice,
                                                    if (currentMrp > 0.0) currentMrp else null
                                                )
                                            }
                                        }
                                        .padding(vertical = 2.dp)
                                ) {
                                    Checkbox(
                                        checked = shouldUpdateStorePrice,
                                        onCheckedChange = { checked ->
                                            shouldUpdateStorePrice = checked
                                            if (checked) {
                                                persistPriceOrMrpToInventory(
                                                    currentPrice,
                                                    if (currentMrp > 0.0) currentMrp else null
                                                )
                                            }
                                        }
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) {
                                            "দোকানের মূল পণ্যেও এই বিক্রয়মূল্য/MRP সংরক্ষণ করুন"
                                        } else {
                                            "Also save new Price/MRP to store inventory"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = adaptiveBodySize(12.sp),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // 3. Label Text, Quantity & Expiry Date
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isBn) "🏷️ লেবেল টেক্সট, পরিমাণ ও মেয়াদ:" else "🏷️ Label Text, Quantity & Expiry Date:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = editableStoreName,
                                    onValueChange = { editableStoreName = it },
                                    label = { Text(if (isBn) "দোকানের নাম" else "Store / Brand") },
                                    placeholder = { Text("e.g. KALI MATA VARIETY STORE") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )

                                OutlinedTextField(
                                    value = editableTag,
                                    onValueChange = { editableTag = it },
                                    label = { Text(if (isBn) "ট্যাগ / শাখা" else "Tag / Branch") },
                                    placeholder = { Text("e.g. RETAIL") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            OutlinedTextField(
                                value = editableItemName,
                                onValueChange = { editableItemName = it },
                                label = { Text(if (isBn) "পণ্যের নাম (Item : )" else "Product Name (Item : )") },
                                placeholder = { Text("e.g. SLD") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = editableQuantity,
                                onValueChange = { editableQuantity = it },
                                label = { Text(if (isBn) "পরিমাণ / ইউনিট (Qty : )" else "Quantity / Unit (Qty : )") },
                                placeholder = { Text("e.g. 1 Piece, 1 Pc, 500ml, 1 Kg") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            val qtyPresets = listOf(
                                "1 Piece", "1 Pc", "1 N", "1 Pkt", "1 Box",
                                "500ml", "1 L", "250ml", "200ml", "100ml",
                                "1 Kg", "500g", "250g", "100g", "2 Kg", "5 L"
                            )
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp)
                            ) {
                                itemsIndexed(
                                    qtyPresets.distinct(),
                                    key = { idx, preset -> "qty_preset_${idx}_$preset" }
                                ) { _, preset ->
                                    val isSelected = editableQuantity.trim().equals(preset, ignoreCase = true)
                                    Surface(
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        shape = RoundedCornerShape(20.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                            }
                                        ),
                                        shadowElevation = if (isSelected) 1.dp else 0.dp,
                                        modifier = Modifier
                                            .then(if (tabletWidth) Modifier.heightIn(min = 40.dp) else Modifier)
                                            .clickable { editableQuantity = preset }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = preset,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = editableExpiryDate,
                                onValueChange = {
                                    editableExpiryDate = it
                                        .replace(Regex("""/{2,}"""), "/")
                                        .replace(Regex("""-{2,}"""), "-")
                                },
                                label = { Text(if (isBn) "মেয়াদোত্তীর্ণের তারিখ (Exp Date)" else "Expiry Date (Exp Date)") },
                                placeholder = { Text("DD/MM/YYYY (e.g. 06/03/2027)") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Event,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (editableExpiryDate.isNotBlank()) {
                                            IconButton(
                                                onClick = { editableExpiryDate = "" },
                                                modifier = Modifier.size(if (tabletWidth) 40.dp else 28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Clear,
                                                    contentDescription = "Clear",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                val cal = parseExpiryCalendarLocal(editableExpiryDate) ?: Calendar.getInstance()
                                                DatePickerDialog(
                                                    context,
                                                    { _, selectedYear, selectedMonth, selectedDay ->
                                                        editableExpiryDate = String.format(
                                                            Locale.US,
                                                            "%02d/%02d/%04d",
                                                            selectedDay,
                                                            selectedMonth + 1,
                                                            selectedYear
                                                        )
                                                    },
                                                    cal.get(Calendar.YEAR),
                                                    cal.get(Calendar.MONTH),
                                                    cal.get(Calendar.DAY_OF_MONTH)
                                                ).show()
                                            },
                                            modifier = Modifier.size(if (tabletWidth) 44.dp else 36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CalendarMonth,
                                                contentDescription = "Pick Date",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    "+1M" to 1,
                                    "+3M" to 3,
                                    "+6M" to 6,
                                    "+1Y" to 12,
                                    "+2Y" to 24
                                ).forEach { (label, months) ->
                                    DialogPillSegmentButton(
                                        selected = false,
                                        label = label,
                                        isTablet = tabletWidth,
                                        onClick = { editableExpiryDate = calculateExpiryPresetDate(months) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (editableExpiryDate.isNotBlank()) {
                                    DialogPillSegmentButton(
                                        selected = false,
                                        label = if (isBn) "ক্লিয়ার" else "Clear",
                                        isTablet = tabletWidth,
                                        onClick = { editableExpiryDate = "" },
                                        modifier = Modifier.weight(1.1f)
                                    )
                                }
                            }

                            Text(
                                text = if (isBn) {
                                    "💡 স্টিকারে Qty-এর পাশে Exp ছাপা হবে (যেমন: Exp : 10/05/2028)"
                                } else {
                                    "💡 Prints on label next to Qty (e.g. Exp : 10/05/2028)"
                                },
                                fontSize = adaptiveBodySize(10.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 14.sp,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                        }

                        // 3B. Barcode Value, Generation & Conflict Management
                        val isConflictWithSinglePiece = (editableTag == "BULK BOX" || activeVariant != null) &&
                            activeBarcodeStr.trim().isNotBlank() &&
                            barcodeStr.isNotBlank() &&
                            activeBarcodeStr.trim() == barcodeStr.trim()

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isConflictWithSinglePiece) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    RoundedCornerShape(10.dp)
                                )
                                .border(
                                    1.dp,
                                    if (isConflictWithSinglePiece) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                                    },
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QrCode,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isBn) "বারকোড নম্বর ও ম্যাপিং:" else "Barcode Value & Mapping:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                val cleanCode = activeBarcodeStr.trim().replace(" ", "")
                                val isEan13 = LabelPrinter.isValidEan13(cleanCode)
                                val isUpcA = LabelPrinter.isValidUpcA(cleanCode)
                                val isEan8 = LabelPrinter.isValidEan8(cleanCode)
                                Surface(
                                    color = if (isEan13 || isUpcA || isEan8) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    },
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = when {
                                            isEan13 -> "✓ GS1 EAN-13"
                                            isUpcA -> "✓ UPC-A"
                                            isEan8 -> "✓ EAN-8"
                                            else -> "Code-128 (${cleanCode.length} chars)"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isEan13 || isUpcA || isEan8) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = activeBarcodeStr,
                                onValueChange = { newVal ->
                                    activeBarcodeStr = newVal.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                                    inlineBarcodeSaveError = null
                                },
                                label = {
                                    Text(
                                        text = when {
                                            activeVariant?.tierType?.equals(
                                                com.example.util.ProductVariantParser.TIER_TYPE_SECONDARY,
                                                ignoreCase = true
                                            ) == true -> if (isBn) "প্যাক বারকোড (Pack Barcode)" else "Pack Barcode"
                                            editableTag == "BULK BOX" -> if (isBn) "বক্স বারকোড (Box Barcode)" else "Box Barcode"
                                            activeVariant != null -> if (isBn) "ভ্যারিয়েন্ট বারকোড (Variant Barcode)" else "Variant Barcode"
                                            else -> if (isBn) "খুচরা বারকোড (Retail Barcode)" else "Retail Barcode"
                                        }
                                    )
                                },
                                placeholder = { Text("e.g. 8901234567890") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.QrCodeScanner,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (activeBarcodeStr.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    activeBarcodeStr = ""
                                                    inlineBarcodeSaveError = null
                                                },
                                                modifier = Modifier.size(if (tabletWidth) 40.dp else 28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Clear,
                                                    contentDescription = "Clear",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                inlineBarcodeSaveError = null
                                                val curVar = activeVariant
                                                if (curVar != null) {
                                                    val idx = if (selectedVariantIndex in effectiveVariants.indices) {
                                                        selectedVariantIndex
                                                    } else {
                                                        effectiveVariants.indexOfFirst {
                                                            it.barcode == curVar.barcode && it.name == curVar.name
                                                        }
                                                    }
                                                    val newGen = com.example.util.BarcodeVariantPrintHelper.generateDistinctBarcode(
                                                        product = product,
                                                        currentVariants = effectiveVariants,
                                                        existingProducts = allExistingProducts
                                                    )
                                                    activeBarcodeStr = newGen
                                                    val updated = curVar.copy(barcode = newGen)
                                                    val nextList = if (idx in effectiveVariants.indices) {
                                                        effectiveVariants.toMutableList().apply { this[idx] = updated }
                                                    } else {
                                                        effectiveVariants + updated
                                                    }
                                                    effectiveVariants = nextList
                                                    activeVariant = updated
                                                    selectedVariantIndex = nextList.indexOf(updated)
                                                    persistVariantsToInventory(nextList)
                                                } else if (editableTag == "BULK BOX") {
                                                    val (nextList, newBox) = com.example.util.BarcodeVariantPrintHelper.selectOrCreateBoxBulkVariant(
                                                        product = product,
                                                        currentVariants = effectiveVariants,
                                                        existingProducts = allExistingProducts,
                                                        barcodeGenerator = {
                                                            com.example.util.BarcodeVariantPrintHelper.generateDistinctBarcode(
                                                                product = product,
                                                                currentVariants = effectiveVariants,
                                                                existingProducts = allExistingProducts
                                                            )
                                                        }
                                                    )
                                                    activeBarcodeStr = newBox.barcode
                                                    effectiveVariants = nextList
                                                    activeVariant = newBox
                                                    selectedVariantIndex = nextList.indexOf(newBox)
                                                    persistVariantsToInventory(nextList)
                                                } else {
                                                    val newGen = com.example.util.BarcodeVariantPrintHelper.generateDistinctBarcode(
                                                        product = product,
                                                        currentVariants = effectiveVariants,
                                                        existingProducts = allExistingProducts
                                                    )
                                                    activeBarcodeStr = newGen
                                                }
                                            },
                                            modifier = Modifier
                                                .size(if (tabletWidth) 44.dp else 36.dp)
                                                .testTag("generate_ean13_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = "Generate EAN-13",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                },
                                isError = inlineBarcodeSaveError != null,
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("barcode_value_input")
                            )

                            val curActiveVarForBarcode = activeVariant
                            if (curActiveVarForBarcode != null && activeBarcodeStr.trim() != curActiveVarForBarcode.barcode.trim()) {
                                val resolvedIdx = if (selectedVariantIndex in effectiveVariants.indices) {
                                    selectedVariantIndex
                                } else {
                                    effectiveVariants.indexOfFirst {
                                        it.barcode == curActiveVarForBarcode.barcode &&
                                            it.tierType.equals(curActiveVarForBarcode.tierType, ignoreCase = true)
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = inlineBarcodeSaveError ?: if (isBn) {
                                            "নতুন বারকোড সেভ করতে 'Save Barcode' চাপুন"
                                        } else {
                                            "Tap 'Save Barcode' to apply change"
                                        },
                                        fontSize = 11.sp,
                                        color = if (inlineBarcodeSaveError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp)
                                    )
                                    Button(
                                        onClick = {
                                            val cleanInput = activeBarcodeStr.trim()
                                            val conflict = com.example.util.BarcodeVariantPrintHelper.findBarcodeConflict(
                                                candidateBarcode = cleanInput,
                                                product = product,
                                                currentVariants = effectiveVariants,
                                                existingProducts = allExistingProducts,
                                                excludeVariantIndex = resolvedIdx,
                                                isBn = isBn
                                            )
                                            if (conflict != null) {
                                                inlineBarcodeSaveError = conflict
                                                return@Button
                                            }
                                            inlineBarcodeSaveError = null
                                            val updated = curActiveVarForBarcode.copy(barcode = cleanInput)
                                            val nextList = if (resolvedIdx in effectiveVariants.indices) {
                                                effectiveVariants.toMutableList().apply { this[resolvedIdx] = updated }
                                            } else {
                                                effectiveVariants + updated
                                            }
                                            effectiveVariants = nextList
                                            activeVariant = updated
                                            selectedVariantIndex = nextList.indexOf(updated)
                                            persistVariantsToInventory(nextList)
                                            Toast.makeText(
                                                context,
                                                if (isBn) "বারকোড সংরক্ষিত হয়েছে" else "Variant barcode saved",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                            .testTag("save_variant_barcode_button")
                                    ) {
                                        Text(
                                            text = if (isBn) "Save Barcode" else "Save Barcode",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            } else if (inlineBarcodeSaveError != null) {
                                Text(
                                    text = inlineBarcodeSaveError.orEmpty(),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            if (isConflictWithSinglePiece) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Warning,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (isBn) "⚠️ বারকোড কনফ্লিক্ট!" else "⚠️ Barcode Collision Warning!",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Text(
                                            text = if (isBn) {
                                                "এই বারকোডটি খুচরা পণ্যের (১ পিস) বারকোডের সাথে হুবহু এক! বাল্ক বক্স বা ভ্যারিয়েন্টের জন্য আলাদা বারকোড থাকা বাধ্যতামূলক, নাহলে স্ক্যানার পুরো বক্সকে সিঙ্গেল প্যাকেট হিসেবে গণ্য করবে।"
                                            } else {
                                                "This barcode is identical to the Single Piece retail barcode ($barcodeStr). A Bulk Box or Pack variant must have its own distinct barcode so checkout scanners charge the Box price (₹$currentPrice) instead of single piece."
                                            },
                                            fontSize = adaptiveBodySize(11.sp),
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            lineHeight = 15.sp
                                        )

                                        Button(
                                            onClick = {
                                                inlineBarcodeSaveError = null
                                                val freshBarcode = com.example.util.BarcodeVariantPrintHelper.generateDistinctBarcode(
                                                    product = product,
                                                    currentVariants = effectiveVariants,
                                                    existingProducts = allExistingProducts
                                                )
                                                activeBarcodeStr = freshBarcode
                                                val curVar = activeVariant
                                                if (curVar != null) {
                                                    val idx = if (selectedVariantIndex in effectiveVariants.indices) {
                                                        selectedVariantIndex
                                                    } else {
                                                        effectiveVariants.indexOfFirst {
                                                            it.barcode == curVar.barcode && it.name == curVar.name
                                                        }
                                                    }
                                                    val updated = curVar.copy(barcode = freshBarcode)
                                                    val nextList = if (idx in effectiveVariants.indices) {
                                                        effectiveVariants.toMutableList().apply { this[idx] = updated }
                                                    } else {
                                                        effectiveVariants + updated
                                                    }
                                                    effectiveVariants = nextList
                                                    activeVariant = updated
                                                    selectedVariantIndex = nextList.indexOf(updated)
                                                    persistVariantsToInventory(nextList)
                                                } else if (editableTag == "BULK BOX") {
                                                    val (nextList, newBox) = com.example.util.BarcodeVariantPrintHelper.selectOrCreateBoxBulkVariant(
                                                        product = product,
                                                        currentVariants = effectiveVariants,
                                                        existingProducts = allExistingProducts,
                                                        barcodeGenerator = { freshBarcode }
                                                    )
                                                    effectiveVariants = nextList
                                                    activeVariant = newBox
                                                    selectedVariantIndex = nextList.indexOf(newBox)
                                                    persistVariantsToInventory(nextList)
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError
                                            ),
                                            shape = RoundedCornerShape(6.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.align(Alignment.End)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (isBn) "আলাদা বক্স বারকোড তৈরি করুন" else "Generate Distinct Box Barcode",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            } else if (editableTag == "BULK BOX" || activeVariant != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "✓ এই বারকোডটি স্ক্যান করলে সরাসরি $editableQuantity-এর মূল্য (₹$editablePriceText) যোগ হবে"
                                        } else {
                                            "✓ Scanning this barcode will ring up $editableQuantity at ₹$editablePriceText"
                                        },
                                        fontSize = adaptiveBodySize(10.5.sp),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // 4. Sticker Label Size Selector
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(9.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AspectRatio,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (isBn) "লেবেল স্টিকার সাইজ:" else "Sticker Label Size:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "${selectedSize.widthMm} × ${selectedSize.heightMm} mm" +
                                            if (selectedSize.gapMm > 0) " (Gap ${selectedSize.gapMm}mm)" else " (Roll)",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            // Row 1: 50x25, 50x30, 40x30
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                DialogPillSegmentButton(
                                    selected = selectedSize == BarcodeLabelSize.SIZE_50_25,
                                    label = "50 × 25 mm",
                                    isTablet = tabletWidth,
                                    onClick = { selectedSize = BarcodeLabelSize.SIZE_50_25 },
                                    modifier = Modifier.weight(1f)
                                )
                                DialogPillSegmentButton(
                                    selected = selectedSize == BarcodeLabelSize.SIZE_50_30,
                                    label = "50 × 30 mm",
                                    isTablet = tabletWidth,
                                    onClick = { selectedSize = BarcodeLabelSize.SIZE_50_30 },
                                    modifier = Modifier.weight(1f)
                                )
                                DialogPillSegmentButton(
                                    selected = selectedSize == BarcodeLabelSize.SIZE_40_30,
                                    label = "40 × 30 mm",
                                    isTablet = tabletWidth,
                                    onClick = { selectedSize = BarcodeLabelSize.SIZE_40_30 },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Row 2: 38x25, 58mm Roll
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                DialogPillSegmentButton(
                                    selected = selectedSize == BarcodeLabelSize.SIZE_38_25,
                                    label = "38 × 25 mm",
                                    isTablet = tabletWidth,
                                    onClick = { selectedSize = BarcodeLabelSize.SIZE_38_25 },
                                    modifier = Modifier.weight(1f)
                                )
                                DialogPillSegmentButton(
                                    selected = selectedSize == BarcodeLabelSize.SIZE_58_CONT,
                                    label = if (isBn) "৫৮ মিমি (রোল)" else "58 mm (Roll)",
                                    isTablet = tabletWidth,
                                    onClick = { selectedSize = BarcodeLabelSize.SIZE_58_CONT },
                                    modifier = Modifier.weight(1.25f)
                                )
                            }
                        }

                        // 5. Printer Protocol Mode (TSPL with Gap vs ESC/POS), Direction & Darkness Tuning
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Print,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (isBn) "প্রিন্টার মোড ও প্রোটোকল:" else "Printer Mode & Protocol:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    modifier = Modifier
                                        .then(if (tabletWidth) Modifier.heightIn(min = 36.dp) else Modifier)
                                        .clickable(enabled = !isCalibrating && !isPrinting && !isBatchPrintingAll) {
                                            val addr = resolveReadyPrinterAddress() ?: return@clickable
                                            coroutineScope.launch {
                                                isCalibrating = true
                                                statusMsg = if (isBn) {
                                                    "গ্যাপ অ্যালাইনমেন্ট চলছে..."
                                                } else {
                                                    "Calibrating label gap..."
                                                }
                                                val res = LabelPrinter.calibrateLabelPrinter(
                                                    context = context,
                                                    deviceAddress = addr,
                                                    protocol = selectedProtocol,
                                                    widthMm = selectedSize.widthMm,
                                                    heightMm = selectedSize.heightMm,
                                                    gapMm = selectedSize.gapMm
                                                )
                                                isCalibrating = false
                                                if (res.isSuccess) {
                                                    val okMsg = if (isBn) {
                                                        "গ্যাপ অ্যালাইনমেন্ট সম্পন্ন হয়েছে!"
                                                    } else {
                                                        "Gap calibration complete!"
                                                    }
                                                    statusMsg = okMsg
                                                    Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
                                                } else {
                                                    val err = res.exceptionOrNull()?.message ?: "Calibration failed"
                                                    statusMsg = "Error: $err"
                                                    Toast.makeText(context, "Error: $err", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                        .testTag("align_gap_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isCalibrating) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                strokeWidth = 1.5.dp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isCalibrating) {
                                                if (isBn) "অ্যালাইন হচ্ছে..." else "Aligning..."
                                            } else {
                                                if (isBn) "গ্যাপ ফিড করুন" else "Align Gap"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            // TSPL vs ESC/POS
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                DialogPillSegmentButton(
                                    selected = selectedProtocol == "TSPL",
                                    label = if (isBn) "TSPL (স্টিকার রোল)" else "TSPL (Stickers with Gap)",
                                    icon = Icons.Default.Label,
                                    isTablet = tabletWidth,
                                    onClick = { selectedProtocol = "TSPL" },
                                    modifier = Modifier.weight(1f)
                                )
                                DialogPillSegmentButton(
                                    selected = selectedProtocol == "ESCPOS",
                                    label = if (isBn) "ESC/POS (রিসিপ্ট রোল)" else "ESC/POS (Continuous)",
                                    icon = Icons.Default.ReceiptLong,
                                    isTablet = tabletWidth,
                                    onClick = { selectedProtocol = "ESCPOS" },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Orientation Selector (Normal 0° vs Inverted 180°)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.width(78.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SyncAlt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (isBn) "দিকমুখ:" else "Direction:",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    DialogPillSegmentButton(
                                        selected = !invertOrientation,
                                        label = if (isBn) "সোজা (0°)" else "Normal (0°)",
                                        icon = Icons.Default.ArrowUpward,
                                        isTablet = tabletWidth,
                                        onClick = { invertOrientation = false },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DialogPillSegmentButton(
                                        selected = invertOrientation,
                                        label = if (isBn) "উল্টো (180°)" else "Inverted (180°)",
                                        icon = Icons.Default.RotateRight,
                                        isTablet = tabletWidth,
                                        onClick = { invertOrientation = true },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // Print Darkness / Density Section
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Contrast,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (isBn) "প্রিন্ট ডার্কনেস (ঘনত্ব):" else "Print Darkness (Density):",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Surface(
                                        color = when (selectedDensity) {
                                            "DARK" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                            "EXTRA_DARK" -> MaterialTheme.colorScheme.secondaryContainer
                                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                        },
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = when (selectedDensity) {
                                                "LIGHT" -> if (isBn) "হালকা (-15%)" else "Light (-15%)"
                                                "NORMAL" -> if (isBn) "স্বাভাবিক (মানক)" else "Normal (Std)"
                                                "DARK" -> if (isBn) "গাঢ় ★ (প্রস্তাবিত)" else "Dark ★ (Recommended)"
                                                "EXTRA_DARK" -> if (isBn) "অতি গাঢ় (+30%)" else "Extra Dark (+30%)"
                                                else -> if (isBn) "গাঢ় ★" else "Dark ★"
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when (selectedDensity) {
                                                "DARK" -> MaterialTheme.colorScheme.primary
                                                "EXTRA_DARK" -> MaterialTheme.colorScheme.onSecondaryContainer
                                                else -> MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val densityOptions = listOf(
                                        "LIGHT" to (if (isBn) "হালকা" else "Light"),
                                        "NORMAL" to (if (isBn) "স্বাভাবিক" else "Normal"),
                                        "DARK" to (if (isBn) "গাঢ় ★" else "Dark ★"),
                                        "EXTRA_DARK" to (if (isBn) "অতি গাঢ়" else "Extra Dark")
                                    )

                                    densityOptions.forEach { (key, label) ->
                                        val isSelected = selectedDensity == key
                                        DialogPillSegmentButton(
                                            selected = isSelected,
                                            label = label,
                                            isRecommended = key == "DARK",
                                            isTablet = tabletWidth,
                                            onClick = {
                                                selectedDensity = key
                                                context.getSharedPreferences("store_settings_prefs", Context.MODE_PRIVATE)
                                                    .edit()
                                                    .putString(PREF_LABEL_PRINTER_DENSITY, key)
                                                    .apply()
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            // Seznik / 2-in-1 Hardware Tip Toggle
                            TextButton(
                                onClick = { showPrinterGuide = !showPrinterGuide },
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (showPrinterGuide) {
                                        if (isBn) "টিপস লুকান ▲" else "Hide Hardware Guide ▲"
                                    } else {
                                        if (isBn) "💡 2-in-1 / Seznik প্রিন্টার সেটিংস নির্দেশিকা ▼" else "💡 2-in-1 Printer (Seznik) Guide ▼"
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            if (showPrinterGuide) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) "📌 Seznik 2-in-1 প্রিন্টারের জন্য জরুরি:" else "📌 Important for Seznik 2-in-1 Printers:",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "১. স্টিকার প্রিন্ট করতে প্রিন্টার অফ করে 'MODE' বাটন চেপে ধরে 'POWER' অন করুন (বিপ শোনা পর্যন্ত)। এটি হার্ডওয়্যারকে 'Label Mode' এ নেবে।\n২. অ্যাপে মোড 'TSPL' রাখুন যাতে স্টিকারের গ্যাপ স্বয়ংক্রিয়ভাবে ডিটেক্ট হয়।"
                                            } else {
                                                "1. For stickers, turn printer OFF, then hold 'MODE' and press 'POWER' ON until it beeps (switches hardware to Label Mode).\n2. Keep app mode on 'TSPL' for automatic gap alignment."
                                            },
                                            fontSize = adaptiveBodySize(10.5.sp),
                                            lineHeight = 14.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        // 6. Custom Quantity Selector
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(8.dp)
                        ) {
                            Text(
                                text = if (isBn) "প্রিন্ট লেবেল সংখ্যা:" else "Print Label Quantity:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                IconButton(
                                    onClick = {
                                        val current = labelQty
                                        if (current > 1) labelQtyText = (current - 1).toString()
                                    },
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                                        .size(if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 36.dp)
                                        .testTag("label_qty_decrease_button")
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Decrease")
                                }

                                OutlinedTextField(
                                    value = labelQtyText,
                                    onValueChange = { input ->
                                        if (input.isEmpty() || (input.all { it.isDigit() } && input.length <= 4)) {
                                            labelQtyText = input
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    textStyle = LocalTextStyle.current.copy(
                                        textAlign = TextAlign.Center,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("label_qty_input")
                                )

                                IconButton(
                                    onClick = {
                                        labelQtyText = (labelQty + 1).toString()
                                    },
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                                        .size(if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 36.dp)
                                        .testTag("label_qty_increase_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Increase")
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(1, 2, 5, 10, 20).forEach { preset ->
                                    DialogPillSegmentButton(
                                        selected = labelQty == preset,
                                        label = "${preset}x",
                                        isTablet = tabletWidth,
                                        onClick = { labelQtyText = preset.toString() },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // 7. Bluetooth Thermal Printer Selection Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bluetooth,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isBn) "থার্মাল প্রিন্টার:" else "Thermal Printer:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (!ThermalPrintingService.hasBluetoothPermission(context)) {
                                            bluetoothPermissionLauncher.launch(bluetoothPermissions)
                                        } else {
                                            pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
                                            if (selectedPrinterAddress.isNullOrBlank() && pairedPrinters.isNotEmpty()) {
                                                selectedPrinterAddress = pairedPrinters.first().address
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(if (tabletWidth) 40.dp else 28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Refresh",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (pairedPrinters.isEmpty()) {
                                Text(
                                    text = if (isBn) {
                                        "কোনো পেয়ার করা প্রিন্টার পাওয়া যায়নি (ফোনের ব্লুটুথ সেটিংসে আগে পেয়ার করুন)"
                                    } else {
                                        "No paired Bluetooth printers found. Pair in Android Bluetooth Settings."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = adaptiveBodySize(12.sp),
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            } else {
                                var expanded by remember { mutableStateOf(false) }
                                val activeDevice = pairedPrinters.find { it.address == selectedPrinterAddress }

                                ExposedDropdownMenuBox(
                                    expanded = expanded,
                                    onExpandedChange = { expanded = !expanded },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                ) {
                                    @Suppress("MissingPermission")
                                    val activeName = try {
                                        activeDevice?.name?.takeIf { it.isNotBlank() } ?: activeDevice?.address
                                    } catch (_: SecurityException) {
                                        activeDevice?.address
                                    }
                                    OutlinedTextField(
                                        value = activeName ?: (if (isBn) "প্রিন্টার নির্বাচন করুন" else "Select Printer"),
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                        modifier = Modifier
                                            .menuAnchor()
                                            .fillMaxWidth(),
                                        textStyle = LocalTextStyle.current.copy(fontSize = adaptiveBodySize(12.sp))
                                    )
                                    ExposedDropdownMenu(
                                        expanded = expanded,
                                        onDismissRequest = { expanded = false }
                                    ) {
                                        pairedPrinters.forEach { device ->
                                            @Suppress("MissingPermission")
                                            val devLabel = try {
                                                "${device.name ?: "Printer"} (${device.address})"
                                            } catch (_: SecurityException) {
                                                device.address
                                            }
                                            DropdownMenuItem(
                                                text = { Text(devLabel) },
                                                onClick = {
                                                    selectedPrinterAddress = device.address
                                                    @Suppress("MissingPermission")
                                                    val safeName = try {
                                                        device.name ?: device.address
                                                    } catch (_: SecurityException) {
                                                        device.address
                                                    }
                                                    StorePreferences.setDefaultPrinter(context, safeName, device.address)
                                                    expanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (statusMsg.isNotBlank()) {
                            val isErr = statusMsg.contains("Error", ignoreCase = true) ||
                                statusMsg.contains("No ", ignoreCase = true) ||
                                statusMsg.contains("Failed", ignoreCase = true) ||
                                statusMsg.contains("required", ignoreCase = true) ||
                                statusMsg.contains("নির্বাচিত নেই", ignoreCase = true) ||
                                statusMsg.contains("অনুমতি প্রয়োজন", ignoreCase = true)
                            Text(
                                text = statusMsg,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = adaptiveBodySize(12.sp),
                                color = if (isErr) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("printer_status_message")
                            )
                        }
                    }

                    // Bottom Action Buttons matching PrintBarcodeModalDialog confirmButton
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Test (1x) + Print (Nx) Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val addr = resolveReadyPrinterAddress() ?: return@OutlinedButton
                                        coroutineScope.launch {
                                            isPrinting = true
                                            statusMsg = if (isBn) "টেস্ট লেবেল প্রিন্ট হচ্ছে..." else "Printing 1x test label..."
                                            val res = LabelPrinter.printBarcodeLabels(
                                                context = context,
                                                deviceAddress = addr,
                                                productName = editableItemName,
                                                barcodeStr = activeBarcodeStr,
                                                price = currentPrice,
                                                mrp = currentMrp,
                                                quantity = 1,
                                                protocol = selectedProtocol,
                                                widthMm = selectedSize.widthMm,
                                                heightMm = selectedSize.heightMm,
                                                gapMm = selectedSize.gapMm,
                                                invertOrientation = invertOrientation,
                                                density = selectedDensity,
                                                quantityOrUnit = editableQuantity,
                                                subtitleOrTag = editableTag,
                                                discountPercentage = if (currentDiscPct > 0) currentDiscPct else null,
                                                storeName = editableStoreName,
                                                expiryDate = editableExpiryDate.trim().ifBlank { null },
                                                labelStyle = selectedLabelStyle,
                                                autoCalibrate = false
                                            )
                                            isPrinting = false
                                            if (res.isSuccess) {
                                                val okMsg = if (isBn) "টেস্ট লেবেল প্রিন্ট হয়েছে!" else "Test label printed!"
                                                statusMsg = okMsg
                                                Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
                                            } else {
                                                val err = res.exceptionOrNull()?.message ?: "Print failed"
                                                statusMsg = "Error: $err"
                                                Toast.makeText(context, "Error: $err", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(0.42f)
                                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                        .testTag("test_print_label_button"),
                                    shape = RoundedCornerShape(8.dp),
                                    enabled = !isPrinting && !isCalibrating && !isBatchPrintingAll && activeBarcodeStr.isNotBlank()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Science,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "টেস্ট (১টি)" else "Test (1x)",
                                        fontSize = adaptiveBodySize(11.sp),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                Button(
                                    onClick = {
                                        if (shouldUpdateStorePrice && activeVariant == null) {
                                            persistPriceOrMrpToInventory(
                                                currentPrice,
                                                if (currentMrp > 0.0) currentMrp else null
                                            )
                                        }
                                        val addr = resolveReadyPrinterAddress() ?: return@Button
                                        coroutineScope.launch {
                                            isPrinting = true
                                            statusMsg = if (isBn) "প্রিন্ট হচ্ছে (${labelQty}টি)..." else "Printing ${labelQty}x labels..."
                                            val res = LabelPrinter.printBarcodeLabels(
                                                context = context,
                                                deviceAddress = addr,
                                                productName = editableItemName,
                                                barcodeStr = activeBarcodeStr,
                                                price = currentPrice,
                                                mrp = currentMrp,
                                                quantity = labelQty,
                                                protocol = selectedProtocol,
                                                widthMm = selectedSize.widthMm,
                                                heightMm = selectedSize.heightMm,
                                                gapMm = selectedSize.gapMm,
                                                invertOrientation = invertOrientation,
                                                density = selectedDensity,
                                                quantityOrUnit = editableQuantity,
                                                subtitleOrTag = editableTag,
                                                discountPercentage = if (currentDiscPct > 0) currentDiscPct else null,
                                                storeName = editableStoreName,
                                                expiryDate = editableExpiryDate.trim().ifBlank { null },
                                                labelStyle = selectedLabelStyle,
                                                autoCalibrate = false,
                                                onProgress = { cur, tot ->
                                                    statusMsg = if (isBn) {
                                                        "লেবেল প্রিন্ট হচ্ছে $cur / $tot..."
                                                    } else {
                                                        "Printing label $cur / $tot..."
                                                    }
                                                }
                                            )
                                            isPrinting = false
                                            if (res.isSuccess) {
                                                val okMsg = if (isBn) {
                                                    "${labelQty}টি লেবেল সফলভাবে প্রিন্ট হয়েছে!"
                                                } else {
                                                    "Printed ${labelQty}x labels successfully!"
                                                }
                                                statusMsg = okMsg
                                                Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
                                            } else {
                                                val err = res.exceptionOrNull()?.message ?: "Print failed"
                                                statusMsg = "Error: $err"
                                                Toast.makeText(context, "Error: $err", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(0.58f)
                                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                        .testTag("print_labels_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    enabled = !isPrinting && !isCalibrating && !isBatchPrintingAll && activeBarcodeStr.isNotBlank()
                                ) {
                                    if (isPrinting) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Print,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isPrinting) {
                                            if (isBn) "প্রিন্ট হচ্ছে..." else "Printing..."
                                        } else {
                                            if (isBn) "প্রিন্ট (${labelQty}টি)" else "Print (${labelQty}x)"
                                        },
                                        fontSize = adaptiveBodySize(13.sp),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // Print / Save PDF Label Sheet
                            OutlinedButton(
                                onClick = {
                                    if (shouldUpdateStorePrice && activeVariant == null) {
                                        persistPriceOrMrpToInventory(
                                            currentPrice,
                                            if (currentMrp > 0.0) currentMrp else null
                                        )
                                    }
                                    printStickerPdfSheet(
                                        context = context,
                                        items = listOf(
                                            PdfStickerItem(
                                                storeName = editableStoreName,
                                                productName = editableItemName,
                                                barcodeStr = activeBarcodeStr,
                                                price = currentPrice,
                                                mrp = currentMrp,
                                                widthMm = selectedSize.widthMm,
                                                heightMm = selectedSize.heightMm,
                                                quantityOrUnit = editableQuantity,
                                                subtitleOrTag = editableTag,
                                                discountPercentage = if (currentDiscPct > 0) currentDiscPct else null,
                                                expiryDate = editableExpiryDate.trim().ifBlank { null },
                                                copies = labelQty
                                            )
                                        ),
                                        jobName = "Barcode_Labels_$activeBarcodeStr"
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                    .testTag("print_pdf_sheet_button"),
                                shape = RoundedCornerShape(8.dp),
                                enabled = activeBarcodeStr.isNotBlank()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "লেবেল শিট PDF ডাউনলোড/প্রিন্ট" else "Print / Save PDF Label Sheet",
                                    fontSize = adaptiveBodySize(12.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            // Dedicated Batch Print All Variants Section (when 2+ unique variants exist)
                            val printableVariants = remember(effectiveVariants) {
                                com.example.util.BarcodeVariantPrintHelper.collectPrintableVariants(effectiveVariants)
                            }
                            if (printableVariants.size >= 2) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) {
                                                "⚡ সব বাল্ক ভ্যারিয়েন্ট একসাথে প্রিন্ট করুন (${printableVariants.size}টি ভ্যারিয়েন্ট):"
                                            } else {
                                                "⚡ Bulk Print All Variants (${printableVariants.size} variants):"
                                            },
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val addr = resolveReadyPrinterAddress() ?: return@OutlinedButton
                                                    coroutineScope.launch {
                                                        isBatchPrintingAll = true
                                                        var failedErr: String? = null
                                                        for ((idx, v) in printableVariants.withIndex()) {
                                                            statusMsg = if (isBn) {
                                                                "ভ্যারিয়েন্ট প্রিন্ট হচ্ছে ${idx + 1}/${printableVariants.size}: ${v.getShortLabel()}..."
                                                            } else {
                                                                "Printing variant ${idx + 1}/${printableVariants.size}: ${v.getShortLabel()}..."
                                                            }
                                                            val vMrp = v.getEffectiveMrp(v.unitPrice)
                                                            val vDiscPct = if (vMrp > v.unitPrice && vMrp > 0.0 && v.unitPrice > 0.0) {
                                                                (((vMrp - v.unitPrice) / vMrp) * 100.0).roundToInt().coerceIn(1, 99)
                                                            } else null
                                                            val vQtyLabel = com.example.util.BarcodeVariantPrintHelper.formatStickerQuantity(v, product.unitType)
                                                            val vTag = com.example.util.BarcodeVariantPrintHelper.resolveStickerTag(v, product)
                                                            val res = LabelPrinter.printBarcodeLabels(
                                                                context = context,
                                                                deviceAddress = addr,
                                                                productName = v.getDisplayTitle(productName),
                                                                barcodeStr = v.barcode,
                                                                price = v.unitPrice,
                                                                mrp = vMrp,
                                                                quantity = labelQty,
                                                                protocol = selectedProtocol,
                                                                widthMm = selectedSize.widthMm,
                                                                heightMm = selectedSize.heightMm,
                                                                gapMm = selectedSize.gapMm,
                                                                invertOrientation = invertOrientation,
                                                                density = selectedDensity,
                                                                quantityOrUnit = vQtyLabel,
                                                                subtitleOrTag = vTag,
                                                                discountPercentage = vDiscPct,
                                                                storeName = editableStoreName,
                                                                expiryDate = editableExpiryDate.trim().ifBlank { null },
                                                                labelStyle = selectedLabelStyle,
                                                                autoCalibrate = false
                                                            )
                                                            if (res.isFailure) {
                                                                failedErr = res.exceptionOrNull()?.message ?: "Batch print failed"
                                                                break
                                                            }
                                                            delay(400)
                                                        }
                                                        isBatchPrintingAll = false
                                                        if (failedErr == null) {
                                                            val okMsg = if (isBn) {
                                                                "সব ${printableVariants.size}টি ভ্যারিয়েন্ট প্রিন্ট সম্পন্ন!"
                                                            } else {
                                                                "Printed all ${printableVariants.size} variants (${labelQty}x each)!"
                                                            }
                                                            statusMsg = okMsg
                                                            Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            statusMsg = "Error: $failedErr"
                                                            Toast.makeText(context, "Error: $failedErr", Toast.LENGTH_LONG).show()
                                                        }
                                                    }
                                                },
                                                enabled = !isPrinting && !isCalibrating && !isBatchPrintingAll,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                if (isBatchPrintingAll) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(14.dp),
                                                        strokeWidth = 2.dp
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.Print,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBatchPrintingAll) {
                                                        if (isBn) "ব্যাচ প্রিন্ট..." else "Printing All..."
                                                    } else {
                                                        if (isBn) "সব থার্মাল (${labelQty}টি করে)" else "Print All (${labelQty}x each)"
                                                    },
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    val pdfItems = printableVariants.map { v ->
                                                        val vMrp = v.getEffectiveMrp(v.unitPrice)
                                                        val vDiscPct = if (vMrp > v.unitPrice && vMrp > 0.0 && v.unitPrice > 0.0) {
                                                            (((vMrp - v.unitPrice) / vMrp) * 100.0).roundToInt().coerceIn(1, 99)
                                                        } else null
                                                        PdfStickerItem(
                                                            storeName = editableStoreName,
                                                            productName = v.getDisplayTitle(productName),
                                                            barcodeStr = v.barcode,
                                                            price = v.unitPrice,
                                                            mrp = vMrp,
                                                            widthMm = selectedSize.widthMm,
                                                            heightMm = selectedSize.heightMm,
                                                            quantityOrUnit = com.example.util.BarcodeVariantPrintHelper.formatStickerQuantity(v, product.unitType),
                                                            subtitleOrTag = com.example.util.BarcodeVariantPrintHelper.resolveStickerTag(v, product),
                                                            discountPercentage = vDiscPct,
                                                            expiryDate = editableExpiryDate.trim().ifBlank { null },
                                                            copies = labelQty
                                                        )
                                                    }
                                                    printStickerPdfSheet(
                                                        context = context,
                                                        items = pdfItems,
                                                        jobName = "All_Variants_${System.currentTimeMillis()}"
                                                    )
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PictureAsPdf,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBn) "সব ভ্যারিয়েন্ট PDF" else "All Variants PDF",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Fixed Bottom Close Button Footer
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    if (shouldUpdateStorePrice && activeVariant == null) {
                                        persistPriceOrMrpToInventory(
                                            currentPrice,
                                            if (currentMrp > 0.0) currentMrp else null
                                        )
                                    }
                                    onDismissRequest()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                    .testTag("print_label_close_button")
                            ) {
                                Text(
                                    text = if (isBn) "বন্ধ করুন" else "Close",
                                    fontSize = adaptiveBodySize(13.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Inline Dialog for Adding or Editing Bulk Pack Barcode Variant
    if (showInlineAddVariant) {
        val editingIdx = editingVariantIndex?.takeIf { it in effectiveVariants.indices }
        val editingTarget = editingIdx?.let { effectiveVariants[it] }
        val baseUnit = product.unitType.trim().ifBlank { "piece" }

        var newVarBarcode by remember(editingIdx, editingTarget?.barcode) {
            mutableStateOf(
                editingTarget?.barcode?.takeIf { it.isNotBlank() }
                    ?: com.example.util.BarcodeVariantPrintHelper.generateDistinctBarcode(
                        product = product,
                        currentVariants = effectiveVariants,
                        existingProducts = allExistingProducts
                    )
            )
        }
        var newVarUnit by remember(editingIdx, editingTarget?.unitLabel) {
            mutableStateOf(
                editingTarget?.unitLabel?.takeIf { it.isNotBlank() }
                    ?: product.secondaryUnitType.ifBlank { baseUnit }
            )
        }
        val initialBaseQty = editingTarget?.packQty?.takeIf { it > 0.0 }
            ?: if (newVarUnit.equals(product.secondaryUnitType.trim(), ignoreCase = true) && product.secondaryUnitRatio > 0.0) {
                product.secondaryUnitRatio
            } else {
                1.0
            }
        val initialDisplayQty = if (editingTarget != null) {
            val converted = com.example.util.VariantPackSizeHelper.basePackQtyToDisplayQty(
                basePackQty = initialBaseQty,
                inputUnit = newVarUnit,
                baseUnit = baseUnit
            )
            if (com.example.util.VariantPackSizeHelper.isSubUnitConverted(newVarUnit, baseUnit)) {
                converted
            } else if (!newVarUnit.equals(baseUnit, ignoreCase = true) &&
                com.example.util.BarcodeVariantPrintHelper.computeBasePackQty(1.0, newVarUnit, product) > 1.0 + 1e-4
            ) {
                val factor = com.example.util.BarcodeVariantPrintHelper.computeBasePackQty(1.0, newVarUnit, product)
                com.example.util.PosCartLogic.roundClean(initialBaseQty / factor, 4)
            } else {
                initialBaseQty
            }
        } else {
            null
        }
        var newVarQty by remember(editingIdx) {
            mutableStateOf(
                if (initialDisplayQty != null && initialDisplayQty > 0.0) {
                    com.example.util.ProductFormValidator.formatCleanNumber(initialDisplayQty)
                } else {
                    ""
                }
            )
        }
        var newVarBaseQty by remember(editingIdx) {
            mutableStateOf(
                if (editingTarget != null && editingTarget.packQty > 0.0) {
                    com.example.util.ProductFormValidator.formatCleanNumber(editingTarget.packQty)
                } else {
                    ""
                }
            )
        }
        var isBaseQtyManualOverride by remember(editingIdx) { mutableStateOf(false) }
        var newVarPrice by remember(editingIdx, editingTarget?.unitPrice) {
            mutableStateOf(
                editingTarget?.unitPrice?.takeIf { it > 0.0 }?.let { formatCleanNumberString(it) }.orEmpty()
            )
        }
        var newVarMrp by remember(editingIdx, editingTarget?.mrp) {
            mutableStateOf(
                editingTarget?.mrp?.takeIf { it > 0.0 }?.let { formatCleanNumberString(it) }.orEmpty()
            )
        }
        var newVarLabel by remember(editingIdx, editingTarget?.name) {
            mutableStateOf(editingTarget?.name.orEmpty())
        }
        var autoLinkBoxBulk by remember(editingIdx, newVarUnit) {
            mutableStateOf(
                editingTarget == null ||
                    com.example.util.BarcodeVariantPrintHelper.isSecondaryTier(editingTarget) ||
                    com.example.util.BarcodeVariantPrintHelper.isPacketLikeVariant(
                        editingTarget.copy(unitLabel = newVarUnit, name = newVarLabel)
                    )
            )
        }
        var newVarError by remember { mutableStateOf<String?>(null) }

        val commonUnits = listOf("gram", "kg", "ml", "litre", "piece", "packet", "box", "dozen", "strip", "bottle")
        val syncBaseQtyFromInputs: (String, String) -> Unit = { qtyStr, unitStr ->
            if (!isBaseQtyManualOverride) {
                val parsedDisp = qtyStr.trim().toDoubleOrNull()
                if (parsedDisp != null && parsedDisp > 0.0) {
                    val computedBase = com.example.util.BarcodeVariantPrintHelper.computeBasePackQty(
                        displayQty = parsedDisp,
                        inputUnit = unitStr,
                        product = product
                    )
                    newVarBaseQty = com.example.util.ProductFormValidator.formatCleanNumber(computedBase)
                } else {
                    newVarBaseQty = ""
                }
            }
        }
        val showPacketAutoLinkToggle = editingTarget == null || (
            !com.example.util.BarcodeVariantPrintHelper.isBulkTier(editingTarget) &&
                com.example.util.BarcodeVariantPrintHelper.isPacketLikeVariant(
                    BarcodeVariant(
                        barcode = newVarBarcode,
                        name = newVarLabel,
                        unitPrice = 0.0,
                        unitLabel = newVarUnit,
                        tierType = editingTarget.tierType
                    )
                )
            )

        Dialog(
            onDismissRequest = {
                showInlineAddVariant = false
                editingVariantIndex = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AdaptiveDialogContainer {
                Surface(
                    modifier = Modifier
                        .adaptiveDialogSurface(compactFillFraction = 0.92f)
                        .imePadding()
                        .clip(RoundedCornerShape(20.dp)),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (editingTarget != null) {
                                if (isBn) "ভ্যারিয়েন্ট বারকোড সম্পাদনা" else "Edit Pack Variant Barcode"
                            } else {
                                if (isBn) "বাল্ক ভ্যারিয়েন্ট বারকোড যোগ করুন" else "Add Bulk Pack Variant Barcode"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 460.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isBn) {
                                    "যেমন ৫০০ গ্রাম প্যাকেট = ₹৪০ (০.৫ কেজি), ১ প্যাকেট = ৮ পিস।"
                                } else {
                                    "E.g. 500g pouch = ₹40 (deducts 0.5 kg), 1 packet = ₹38 (deducts 8 piece)."
                                },
                                fontSize = adaptiveBodySize(11.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedTextField(
                                value = newVarBarcode,
                                onValueChange = {
                                    newVarBarcode = it.filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' }
                                    newVarError = null
                                },
                                label = { Text("Variant Barcode *") },
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            newVarBarcode = com.example.util.BarcodeVariantPrintHelper.generateDistinctBarcode(
                                                product = product,
                                                currentVariants = effectiveVariants,
                                                existingProducts = allExistingProducts
                                            )
                                            newVarError = null
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = "Auto-generate",
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = newVarQty,
                                    onValueChange = {
                                        newVarQty = it
                                        newVarError = null
                                        syncBaseQtyFromInputs(it, newVarUnit)
                                    },
                                    label = { Text("Pack Size Qty *") },
                                    placeholder = { Text("e.g. 500 or 1") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )

                                OutlinedTextField(
                                    value = newVarPrice,
                                    onValueChange = { newVarPrice = it; newVarError = null },
                                    label = { Text("Selling Price (₹) *") },
                                    placeholder = { Text("e.g. 38") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                commonUnits.forEach { u ->
                                    val isSel = newVarUnit.equals(u, ignoreCase = true)
                                    FilterChip(
                                        selected = isSel,
                                        onClick = {
                                            newVarUnit = u
                                            syncBaseQtyFromInputs(newVarQty, u)
                                            if (editingTarget == null &&
                                                com.example.util.BarcodeVariantPrintHelper.isPacketLikeVariant(
                                                    BarcodeVariant(barcode = "", name = "", unitPrice = 0.0, unitLabel = u)
                                                )
                                            ) {
                                                autoLinkBoxBulk = true
                                            }
                                        },
                                        label = { Text(translateUnitLabel(u, isBn)) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = newVarBaseQty,
                                    onValueChange = {
                                        newVarBaseQty = it
                                        isBaseQtyManualOverride = true
                                        newVarError = null
                                    },
                                    label = {
                                        Text(
                                            if (isBn) "স্টক কমবে ($baseUnit) *" else "Stock Deduct ($baseUnit) *"
                                        )
                                    },
                                    placeholder = { Text("e.g. 8 or 0.5") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )

                                OutlinedTextField(
                                    value = newVarMrp,
                                    onValueChange = { newVarMrp = it; newVarError = null },
                                    label = { Text("MRP (₹)") },
                                    placeholder = { Text("Optional") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            val previewBaseDeduct = newVarBaseQty.trim().toDoubleOrNull()
                            if (previewBaseDeduct != null && previewBaseDeduct > 0.0) {
                                Text(
                                    text = com.example.util.ProductVariantParser.formatStockMultiplierLabel(
                                        packQty = previewBaseDeduct,
                                        baseUnit = baseUnit,
                                        isBn = isBn
                                    ),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            OutlinedTextField(
                                value = newVarLabel,
                                onValueChange = { newVarLabel = it },
                                label = { Text("Display Label (Optional)") },
                                placeholder = { Text("e.g. 500g Pouch, Cake Packet") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (showPacketAutoLinkToggle) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { autoLinkBoxBulk = !autoLinkBoxBulk }
                                ) {
                                    Checkbox(
                                        checked = autoLinkBoxBulk,
                                        onCheckedChange = { autoLinkBoxBulk = it }
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "প্যাকেটের সাথে বক্স/বাল্ক ভ্যারিয়েন্ট অটো তৈরি ও সিঙ্ক করুন"
                                        } else {
                                            "Auto-create / sync Box & Bulk variant for this packet"
                                        },
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            if (newVarError != null) {
                                Text(
                                    text = newVarError.orEmpty(),
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    showInlineAddVariant = false
                                    editingVariantIndex = null
                                },
                                modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                            ) {
                                Text(if (isBn) "বাতিল" else "Cancel")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val cleanCode = newVarBarcode.trim()
                                    val conflict = com.example.util.BarcodeVariantPrintHelper.findBarcodeConflict(
                                        candidateBarcode = cleanCode,
                                        product = product,
                                        currentVariants = effectiveVariants,
                                        existingProducts = allExistingProducts,
                                        excludeVariantIndex = editingIdx ?: -1,
                                        isBn = isBn
                                    )
                                    if (conflict != null) {
                                        newVarError = conflict
                                        return@Button
                                    }
                                    val displayQ = newVarQty.trim().toDoubleOrNull()
                                    val baseQ = newVarBaseQty.trim().toDoubleOrNull()
                                        ?: displayQ?.let {
                                            com.example.util.BarcodeVariantPrintHelper.computeBasePackQty(
                                                displayQty = it,
                                                inputUnit = newVarUnit,
                                                product = product
                                            )
                                        }
                                    if (displayQ == null || displayQ <= 0.0 || baseQ == null || baseQ <= 0.0) {
                                        newVarError = if (isBn) "সঠিক পরিমাণ (> 0) দিন" else "Enter valid quantity > 0"
                                        return@Button
                                    }
                                    val p = newVarPrice.trim().toDoubleOrNull()
                                    if (p == null || p < 0.0) {
                                        newVarError = if (isBn) "সঠিক বিক্রয়মূল্য (>= 0) দিন" else "Enter valid price >= 0"
                                        return@Button
                                    }
                                    val parsedMrp = newVarMrp.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: p
                                    val unitClean = newVarUnit.trim().ifBlank { baseUnit }
                                    val qtyDisplay = com.example.util.ProductFormValidator.formatCleanNumber(displayQ)
                                    val computedName = newVarLabel.trim().ifBlank { "$qtyDisplay $unitClean" }
                                    val scaledCost = if (product.costPrice > 0.0) {
                                        com.example.util.PosCartLogic.roundClean(product.costPrice * baseQ, 4)
                                    } else {
                                        editingTarget?.costPrice ?: 0.0
                                    }
                                    val savedVar = BarcodeVariant(
                                        barcode = cleanCode,
                                        name = computedName,
                                        unitPrice = p,
                                        costPrice = scaledCost,
                                        mrp = parsedMrp,
                                        packQty = baseQ,
                                        unitLabel = unitClean,
                                        tierType = editingTarget?.tierType ?: com.example.util.ProductVariantParser.TIER_TYPE_VARIANT,
                                        isPrimaryBulk = editingTarget?.isPrimaryBulk ?: false
                                    )
                                    var nextList = if (editingIdx != null && editingIdx in effectiveVariants.indices) {
                                        effectiveVariants.toMutableList().apply { this[editingIdx] = savedVar }
                                    } else {
                                        effectiveVariants + savedVar
                                    }
                                    if (autoLinkBoxBulk && com.example.util.BarcodeVariantPrintHelper.isPacketLikeVariant(savedVar)) {
                                        nextList = com.example.util.BarcodeVariantPrintHelper.ensureLinkedBoxBulkForPacket(
                                            product = product,
                                            currentVariants = nextList,
                                            packetVariant = savedVar,
                                            existingProducts = allExistingProducts
                                        ).first
                                    }
                                    effectiveVariants = nextList
                                    persistVariantsToInventory(nextList)
                                    val finalIdx = nextList.indexOfFirst {
                                        it.barcode.equals(savedVar.barcode, ignoreCase = true) &&
                                            it.tierType.equals(savedVar.tierType, ignoreCase = true)
                                    }.takeIf { it >= 0 } ?: nextList.indexOf(savedVar)
                                    selectVariant(nextList.getOrNull(finalIdx) ?: savedVar, finalIdx)
                                    showInlineAddVariant = false
                                    editingVariantIndex = null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                            ) {
                                Text(if (isBn) "সংরক্ষণ ও নির্বাচন" else "Save & Select")
                            }
                        }
                    }
                }
            }
        }
    }

    val deleteIdx = variantPendingDeleteIndex?.takeIf { it in effectiveVariants.indices }
    if (deleteIdx != null) {
        val targetToDelete = effectiveVariants[deleteIdx]
        AlertDialog(
            onDismissRequest = { variantPendingDeleteIndex = null },
            title = {
                Text(if (isBn) "ভ্যারিয়েন্ট মুছবেন?" else "Delete Barcode Variant?")
            },
            text = {
                Text(
                    if (isBn) {
                        "'${targetToDelete.getShortLabel()}' (${targetToDelete.barcode}) ভ্যারিয়েন্টটি মুছে ফেলা হবে।"
                    } else {
                        "Remove '${targetToDelete.getShortLabel()}' (${targetToDelete.barcode}) from this product's barcode variants?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nextList = effectiveVariants.toMutableList().apply { removeAt(deleteIdx) }
                        effectiveVariants = nextList
                        persistVariantsToInventory(nextList)
                        selectVariant(null, -1)
                        variantPendingDeleteIndex = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(if (isBn) "মুছুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { variantPendingDeleteIndex = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun DialogPillSegmentButton(
    selected: Boolean,
    label: String,
    isRecommended: Boolean = false,
    icon: ImageVector? = null,
    isTablet: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        isRecommended -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }

    Surface(
        modifier = modifier
            .heightIn(min = if (isTablet) TABLET_MIN_TOUCH_TARGET else 34.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (selected) 1.5.dp else 0.dp
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .defaultMinSize(minHeight = if (isTablet) TABLET_MIN_TOUCH_TARGET else 34.dp)
                .padding(horizontal = if (icon != null) 8.dp else 3.dp, vertical = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                    text = label,
                    fontSize = if (label.length > 9) 10.sp else 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
