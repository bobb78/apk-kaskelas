package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Persists per-class digital signature PNG bitmaps cleanly in app-internal storage
 * and exports/restores them for multi-class .zip backups.
 */
object SignatureStorage {

    private const val DIR_NAME = "signatures"
    const val ROLE_TREASURER = "treasurer"
    const val ROLE_PRESIDENT = "president"

    private fun signaturesDir(context: Context): File {
        return File(context.applicationContext.filesDir, DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun signatureFilePath(context: Context, kelasUuid: String, roleKey: String): String {
        val safeUuid = kelasUuid.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }
        return File(signaturesDir(context), "sig_${safeUuid}_$roleKey.png").absolutePath
    }

    fun saveSignatureBitmap(
        context: Context,
        kelasUuid: String,
        roleKey: String,
        bitmap: Bitmap?
    ): String {
        val file = File(signatureFilePath(context, kelasUuid, roleKey))
        if (bitmap == null) {
            runCatching { if (file.exists()) file.delete() }
            return ""
        }
        return runCatching {
            FileSafetyUtils.writeAtomic(file) { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw java.io.IOException("Gagal menulis tanda tangan digital")
                }
            }
            file.absolutePath
        }.getOrDefault("")
    }

    fun loadSignatureBitmap(path: String): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile || !file.canRead() || file.length() <= 0L) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)
                ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        } catch (_: Throwable) {
            null
        }
    }

    fun copySignatureForNewClass(
        context: Context,
        sourcePath: String,
        targetKelasUuid: String,
        roleKey: String
    ): String {
        if (sourcePath.isBlank()) return ""
        val src = File(sourcePath)
        if (!src.exists() || !src.isFile || src.length() <= 0L) return ""
        val bytes = runCatching { src.readBytes() }.getOrNull() ?: return ""
        return importPngBytes(context, targetKelasUuid, roleKey, bytes)
    }

    fun exportPngBytes(path: String): ByteArray? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun bitmapToPngBytes(bitmap: Bitmap?): ByteArray? {
        if (bitmap == null) return null
        return runCatching {
            ByteArrayOutputStream().use { bos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
                bos.toByteArray()
            }
        }.getOrNull()
    }

    fun importPngBytes(
        context: Context,
        kelasUuid: String,
        roleKey: String,
        bytes: ByteArray
    ): String {
        if (bytes.isEmpty()) return ""
        val safeUuid = kelasUuid.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }
        val file = File(signaturesDir(context), "sig_${safeUuid}_$roleKey.png")
        return runCatching {
            FileSafetyUtils.writeBytesAtomic(file, bytes)
            file.absolutePath
        }.getOrDefault("")
    }
}
