package com.example.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Pure serialization + Android camera/compression helper for Supplier Purchase Bill photo snapshots.
 * Keeps up to [MAX_BILL_PHOTOS] invoice photos crisp and legible while staying safely within
 * Firestore's 1MB document limit.
 */
object BillPhotoHelper {

    const val MAX_BILL_PHOTOS = 4
    const val BILL_PHOTO_MAX_DIMENSION = 960
    const val BILL_PHOTO_QUALITY = 70
    private const val FALLBACK_MAX_DIMENSION = 720
    private const val FALLBACK_QUALITY = 56
    private const val MAX_SINGLE_PHOTO_CHARS = 210_000

    /**
     * Serializes a list of non-blank photo strings (Base64 data URIs or remote URLs)
     * into a compact JSON array string. Returns `""` when empty.
     */
    fun encodePhotosToJson(photos: List<String>, maxCount: Int = MAX_BILL_PHOTOS): String {
        val cleaned = photos
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(maxCount.coerceAtLeast(0))
        if (cleaned.isEmpty()) return ""

        return buildString {
            append('[')
            cleaned.forEachIndexed { index, item ->
                if (index > 0) append(',')
                append('"')
                append(escapeJsonString(item))
                append('"')
            }
            append(']')
        }
    }

    /**
     * Parses a JSON array string of photos back into a list capped at [maxCount].
     * Also gracefully handles a legacy single data-URI or http(s) URL string.
     */
    fun decodePhotosFromJson(raw: String?, maxCount: Int = MAX_BILL_PHOTOS): List<String> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()

        if (!trimmed.startsWith("[")) {
            return listOf(trimmed).take(maxCount.coerceAtLeast(0))
        }

        val result = mutableListOf<String>()
        var i = 1
        val len = trimmed.length
        while (i < len && result.size < maxCount) {
            while (i < len && (trimmed[i].isWhitespace() || trimmed[i] == ',')) i++
            if (i >= len || trimmed[i] == ']') break
            if (trimmed[i] != '"') {
                // Skip unexpected token until next comma or closing bracket
                while (i < len && trimmed[i] != ',' && trimmed[i] != ']') i++
                continue
            }
            i++ // skip opening quote
            val sb = StringBuilder()
            while (i < len) {
                val ch = trimmed[i]
                if (ch == '\\' && i + 1 < len) {
                    val next = trimmed[i + 1]
                    when (next) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        else -> sb.append(next)
                    }
                    i += 2
                } else if (ch == '"') {
                    i++ // consume closing quote
                    break
                } else {
                    sb.append(ch)
                    i++
                }
            }
            val decoded = sb.toString().trim()
            if (decoded.isNotEmpty()) {
                result.add(decoded)
            }
        }
        return result
    }

    /**
     * Appends [incoming] photo strings onto [existing], skipping blanks/duplicates and capping at [maxCount].
     */
    fun mergePhotos(
        existing: List<String>,
        incoming: List<String>,
        maxCount: Int = MAX_BILL_PHOTOS
    ): List<String> {
        val merged = existing.map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        for (photo in incoming) {
            if (merged.size >= maxCount) break
            val clean = photo.trim()
            if (clean.isNotEmpty() && clean !in merged) {
                merged.add(clean)
            }
        }
        return merged.take(maxCount)
    }

    /**
     * Creates a temporary JPEG file inside `cacheDir/bill_photos/` and returns both the [File]
     * and its `FileProvider` content [Uri] for full-resolution `TakePicture` capture.
     */
    fun createTempBillPhotoTarget(context: Context): Pair<File, Uri> {
        val dir = File(context.cacheDir, "bill_photos").apply {
            if (!exists()) mkdirs()
        }
        val photoFile = File(dir, "bill_${System.currentTimeMillis()}_${(1000..9999).random()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
        return photoFile to uri
    }

    /**
     * Compresses an invoice image URI to a crisp Base64 JPEG data URL suitable for up to 4 photos
     * per Firestore Purchase document. Falls back to tighter compression if the first pass is large.
     */
    fun compressBillPhotoUri(context: Context, uri: Uri): String? {
        val primary = PhotoCompressor.compressUriToBase64(
            context = context,
            uri = uri,
            maxDimension = BILL_PHOTO_MAX_DIMENSION,
            quality = BILL_PHOTO_QUALITY
        ) ?: return null

        if (primary.length <= MAX_SINGLE_PHOTO_CHARS) {
            return primary
        }
        return PhotoCompressor.compressUriToBase64(
            context = context,
            uri = uri,
            maxDimension = FALLBACK_MAX_DIMENSION,
            quality = FALLBACK_QUALITY
        ) ?: primary
    }

    private fun escapeJsonString(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
