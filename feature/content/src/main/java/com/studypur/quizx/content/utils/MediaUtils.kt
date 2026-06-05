package com.studypur.quizx.content.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

object MediaUtils {

    /**
     * Compresses an image from the provided Uri. If successful, returns the
     * temporary File containing the compressed JPEG.
     */
    fun compressImage(context: Context, uri: Uri): File? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri)
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            // Example generic compression logic: limit max dimension to ~1024px while preserving aspect ratio.
            val maxDimension = 1024
            val ratio = kotlin.math.min(
                maxDimension.toFloat() / originalBitmap.width,
                maxDimension.toFloat() / originalBitmap.height
            )

            val compressedBitmap = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    originalBitmap,
                    (originalBitmap.width * ratio).toInt(),
                    (originalBitmap.height * ratio).toInt(),
                    true
                )
            } else {
                originalBitmap
            }

            val tempFile = File.createTempFile("compressed_upload_", ".jpg", context.cacheDir)
            val outputStream = FileOutputStream(tempFile)

            // Compress format JPEG, quality 80
            compressedBitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
            outputStream.flush()
            outputStream.close()

            tempFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Helper to generate a structured, per-room upload directory path.
     */
    fun getUploadPath(contentId: String, userId: String, fileName: String): String {
        return "chatrooms/$contentId/$userId/$fileName"
    }
}
