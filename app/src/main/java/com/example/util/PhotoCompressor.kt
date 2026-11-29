package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.media.ExifInterface
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.max

object PhotoCompressor {

    /**
     * Compresses image from Uri into an efficient Base64 data URL:
     * "data:image/jpeg;base64,..."
     * Scales max dimension to 480px and applies 75% JPEG compression (~30-60KB).
     */
    fun compressUriToBase64(context: Context, uri: Uri, maxDimension: Int = 480, quality: Int = 75): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            // Correct orientation from EXIF if needed
            val orientedBitmap = fixOrientation(context, uri, originalBitmap)
            compressBitmapToBase64(orientedBitmap, maxDimension, quality)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Compresses an in-memory Bitmap (e.g. from camera capture) into an efficient Base64 data URL:
     * "data:image/jpeg;base64,..."
     */
    fun compressBitmapToBase64(bitmap: Bitmap, maxDimension: Int = 480, quality: Int = 75): String? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null

            val scale = maxDimension.toFloat() / max(width, height)
            val scaledBitmap = if (scale < 1.0f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    max(1, (width * scale).toInt()),
                    max(1, (height * scale).toInt()),
                    true
                )
            } else {
                bitmap
            }

            val outputStream = ByteArrayOutputStream()
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
            val byteArray = outputStream.toByteArray()
            val base64String = Base64.encodeToString(byteArray, Base64.NO_WRAP)

            "data:image/jpeg;base64,$base64String"
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Converts raw Base64 or Data URI string to Bitmap
     */
    fun base64ToBitmap(dataString: String): Bitmap? {
        return try {
            val cleanBase64 = if (dataString.contains(",")) {
                dataString.substringAfter(",")
            } else {
                dataString
            }
            val decodedBytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
        } catch (e: Exception) {
            null
        }
    }

    private fun fixOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return bitmap
            val exif = ExifInterface(inputStream)
            inputStream.close()

            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                else -> return bitmap
            }

            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: Exception) {
            bitmap
        }
    }
}
