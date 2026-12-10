package com.example.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Utilitas I/O aman untuk mencegah file terpotong (write via .tmp + fsync + rename atomik),
 * mendeteksi kondisi penyimpanan penuh (ENOSPC), dan mendekode foto nota secara tahan error.
 */
object FileSafetyUtils {

    fun isDiskFullError(throwable: Throwable?): Boolean {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 10) {
            val msg = (cur.message ?: "").lowercase()
            if (
                msg.contains("enospc") ||
                msg.contains("no space left") ||
                msg.contains("space left on device") ||
                msg.contains("disk full") ||
                msg.contains("sqlite_full")
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    fun toFriendlyStorageMessage(throwable: Throwable?, defaultMessage: String): String {
        if (isDiskFullError(throwable)) {
            return "Penyimpanan perangkat penuh (tidak ada ruang tersisa). Kosongkan ruang lalu coba lagi."
        }
        val raw = throwable?.message?.takeIf { it.isNotBlank() }
        return if (raw != null && throwable is SecurityException) {
            "Izin akses file ditolak oleh sistem."
        } else {
            defaultMessage
        }
    }

    /**
     * Menulis file secara atomik melalui `<target>.tmp`, melakukan `flush` + `fd.sync()`,
     * lalu me-rename ke file tujuan. File `.tmp` selalu dibersihkan bila gagal.
     */
    @Throws(IOException::class)
    fun writeAtomic(targetFile: File, writer: (OutputStream) -> Unit) {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent, ".${targetFile.name}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                writer(fos)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (targetFile.exists() && !targetFile.delete()) {
                // Tetap coba renameTo yang kadang bisa menimpa di filesystem tertentu
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.inputStream().use { input ->
                    FileOutputStream(targetFile).use { out ->
                        input.copyTo(out)
                        out.flush()
                        runCatching { out.fd.sync() }
                    }
                }
                tmpFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            if (t is IOException) throw t
            throw IOException(t.message ?: "Gagal menulis file secara atomik", t)
        }
    }

    @Throws(IOException::class)
    fun writeBytesAtomic(targetFile: File, bytes: ByteArray) {
        writeAtomic(targetFile) { out ->
            out.write(bytes)
        }
    }

    /**
     * Menyalin stream ke [targetFile] secara atomik melalui file `.tmp`.
     */
    @Throws(IOException::class)
    fun copyStreamAtomic(input: InputStream, targetFile: File): Long {
        var total = 0L
        writeAtomic(targetFile) { out ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
            }
        }
        return total
    }

    /**
     * Mendekode foto nota secara aman: mengabaikan file 0-byte, hilang, rusak/korup,
     * serta menurunkan sampel bila terlalu besar agar tidak memicu OOM.
     */
    fun decodeReceiptBitmapSafely(pathOrUri: String, maxDimensionPx: Int = 960): Bitmap? {
        if (pathOrUri.isBlank()) return null
        val file = File(pathOrUri)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            while (
                (bounds.outWidth / sampleSize) > maxDimensionPx ||
                (bounds.outHeight / sampleSize) > maxDimensionPx
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (bmp == null || bmp.width <= 0 || bmp.height <= 0) {
                bmp?.recycle()
                null
            } else {
                bmp
            }
        }.getOrNull()
    }
}
