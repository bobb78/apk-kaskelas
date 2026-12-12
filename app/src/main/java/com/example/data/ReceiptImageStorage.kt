package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.diagnostics.LocalDiagnosticsLogger
import java.io.File
import java.io.FileOutputStream

object ReceiptImageStorage {

    private const val RECEIPTS_DIR = "receipts"
    private const val CAMERA_TEMP_DIR = "camera"
    private const val MAX_STORED_DIMENSION = 1280

    fun createCameraCaptureTempFile(context: Context): File {
        val dir = File(context.cacheDir, CAMERA_TEMP_DIR).apply {
            if (!exists()) mkdirs()
        }
        return File(dir, "capture_${System.currentTimeMillis()}.jpg")
    }

    fun getCameraCaptureUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    /**
     * Copies and compresses an image from a content Uri (Photo Picker / Camera) into internal
     * filesDir/receipts/ so it persists safely across app restarts without storage permissions.
     */
    fun saveReceiptFromUriResult(context: Context, sourceUri: Uri): Result<String> {
        return runCatching {
            val bitmap = decodeScaledBitmapFromUri(context, sourceUri, MAX_STORED_DIMENSION)
                ?: throw java.io.IOException("Foto nota rusak atau tidak dapat dibaca.")
            try {
                saveBitmapToReceiptsDir(context, bitmap)
            } finally {
                bitmap.recycle()
            }
        }.onFailure { err ->
            LocalDiagnosticsLogger.logError(context, "ReceiptStorage", "Gagal menyimpan foto dari galeri", err)
        }
    }

    fun saveReceiptFromUri(context: Context, sourceUri: Uri): String? {
        return saveReceiptFromUriResult(context, sourceUri).getOrNull()
    }

    fun saveReceiptFromFileResult(context: Context, sourceFile: File): Result<String> {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            val err = java.io.IOException("File foto kamera kosong atau tidak ditemukan.")
            LocalDiagnosticsLogger.logError(context, "ReceiptStorage", "File kamera kosong", err)
            return Result.failure(err)
        }
        return runCatching {
            val bitmap = decodeScaledBitmapFromFile(sourceFile.absolutePath, MAX_STORED_DIMENSION)
                ?: throw java.io.IOException("Foto kamera rusak atau tidak dapat didekode.")
            try {
                saveBitmapToReceiptsDir(context, bitmap)
            } finally {
                bitmap.recycle()
            }
        }.onFailure { err ->
            LocalDiagnosticsLogger.logError(context, "ReceiptStorage", "Gagal menyimpan foto kamera", err)
        }
    }

    fun saveReceiptFromFile(context: Context, sourceFile: File): String? {
        return saveReceiptFromFileResult(context, sourceFile).getOrNull()
    }

    private fun saveBitmapToReceiptsDir(context: Context, bitmap: Bitmap): String {
        val receiptsDir = File(context.filesDir, RECEIPTS_DIR).apply {
            if (!exists()) mkdirs()
        }
        val targetFile = File(receiptsDir, "receipt_${System.currentTimeMillis()}_${System.nanoTime() % 10000}.jpg")
        FileSafetyUtils.writeAtomic(targetFile) { fos ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)) {
                throw java.io.IOException("Gagal mengompresi foto nota")
            }
        }
        return targetFile.absolutePath
    }

    fun isReceiptAvailableLocally(context: Context?, pathOrUri: String): Boolean {
        if (pathOrUri.isBlank()) return false
        return try {
            if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
                if (context == null) return false
                context.contentResolver.openAssetFileDescriptor(Uri.parse(pathOrUri), "r")?.use { afd ->
                    afd.createInputStream().use { it.read() >= 0 }
                } ?: context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use { stream ->
                    stream.read() >= 0
                } ?: false
            } else {
                val file = File(pathOrUri)
                file.exists() && file.isFile && file.canRead() && file.length() > 0L
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun loadBitmap(context: Context?, pathOrUri: String, maxDimension: Int = 1024): Bitmap? {
        if (pathOrUri.isBlank()) return null
        return try {
            if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
                if (context == null) return null
                decodeScaledBitmapFromUri(context, Uri.parse(pathOrUri), maxDimension)
            } else {
                val file = File(pathOrUri)
                if (!file.exists() || !file.isFile || !file.canRead() || file.length() <= 0L) {
                    return null
                }
                decodeScaledBitmapFromFile(file.absolutePath, maxDimension)
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun deleteReceiptIfUnused(pathOrUri: String) {
        if (pathOrUri.isBlank() || pathOrUri.startsWith("content://")) return
        runCatching {
            val file = File(pathOrUri)
            if (file.exists() && file.parentFile?.name == RECEIPTS_DIR) {
                file.delete()
            }
        }
    }

    /**
     * Encodes an existing receipt photo as JPEG (quality 80), downscaling proportionally
     * only when either dimension exceeds 1600px. Returns null if source is missing/unreadable/corrupt.
     */
    fun exportReceiptJpegForBackup(context: Context, pathOrUri: String): ByteArray? {
        if (pathOrUri.isBlank()) return null
        return try {
            val bitmap = loadExactBoundedBitmap(context, pathOrUri, 1600) ?: return null
            try {
                val out = java.io.ByteArrayOutputStream()
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                if (!ok) return null
                val bytes = out.toByteArray()
                bytes.takeIf { it.isNotEmpty() }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun getReceiptsDirectory(context: Context): File {
        return File(context.filesDir, RECEIPTS_DIR).apply {
            if (!exists()) mkdirs()
        }
    }

    fun createPhotoStagingDirectory(context: Context): File {
        val dir = File(context.filesDir, "receipts_staging_${System.currentTimeMillis()}")
        if (dir.exists()) dir.deleteRecursively()
        dir.mkdirs()
        return dir
    }

    fun loadExactBoundedBitmap(context: Context?, pathOrUri: String, maxDim: Int): Bitmap? {
        return try {
            val decoded = loadBitmap(context, pathOrUri, maxDim) ?: return null
            val w = decoded.width
            val h = decoded.height
            val maxSide = maxOf(w, h)
            if (maxSide <= maxDim) return decoded
            val scale = maxDim.toFloat() / maxSide.toFloat()
            val targetW = (w * scale).toInt().coerceAtLeast(1)
            val targetH = (h * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
            if (scaled !== decoded) {
                decoded.recycle()
            }
            scaled
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeScaledBitmapFromUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val openedBounds = context.contentResolver.openInputStream(uri)?.use { rawStream ->
                val bis = java.io.BufferedInputStream(rawStream, 8192)
                bis.mark(64)
                val firstByte = bis.read()
                if (firstByte < 0) {
                    false
                } else {
                    bis.reset()
                    BitmapFactory.decodeStream(bis, null, boundsOpts)
                    true
                }
            } ?: false
            if (!openedBounds || boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return null
            }
            val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            context.contentResolver.openInputStream(uri)?.use { rawStream ->
                val bis = java.io.BufferedInputStream(rawStream, 8192)
                bis.mark(64)
                val firstByte = bis.read()
                if (firstByte < 0) {
                    null
                } else {
                    bis.reset()
                    BitmapFactory.decodeStream(bis, null, decodeOpts)
                }
            }?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeScaledBitmapFromFile(filePath: String, maxDim: Int): Bitmap? {
        return try {
            val f = File(filePath)
            if (!f.exists() || !f.isFile || f.length() <= 0L) return null
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return null
            }
            val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(filePath, decodeOpts)
                ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        } catch (_: Throwable) {
            null
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        if (width > maxDim || height > maxDim) {
            val halfW = width / 2
            val halfH = height / 2
            while ((halfW / inSampleSize) >= maxDim || (halfH / inSampleSize) >= maxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
