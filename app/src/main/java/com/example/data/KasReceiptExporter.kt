package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates official Indonesian "Kwitansi" receipts in both PNG (1190x840) and PDF A5 (595x420 pt)
 * using an explicit light paper palette regardless of system dark mode.
 */
object KasReceiptExporter {

    const val A5_WIDTH_PT = 595
    const val A5_HEIGHT_PT = 420
    const val PNG_WIDTH_PX = 1190
    const val PNG_HEIGHT_PX = 840

    private val idLocale: Locale = Locale.forLanguageTag("id-ID")

    fun exportReceiptPngToCache(
        context: Context,
        transaction: TransactionEntity,
        classNameLabel: String,
        signatures: PdfSignatureData,
        schoolName: String = "",
        tahunAjaran: String = ""
    ): File {
        val dir = File(context.cacheDir, "exports/receipts").apply {
            if (!exists()) mkdirs()
        }
        cleanupOldReceipts(dir)
        val safeNo = transaction.receiptNumber.ifBlank { "KK_${transaction.id}" }
            .replace('/', '_')
            .replace(Regex("[^A-Za-z0-9_-]"), "")
        val outFile = File(dir, "Kwitansi_${safeNo}.png")
        val bmp = Bitmap.createBitmap(PNG_WIDTH_PX, PNG_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            canvas.save()
            canvas.scale(PNG_WIDTH_PX / A5_WIDTH_PT.toFloat(), PNG_HEIGHT_PX / A5_HEIGHT_PT.toFloat())
            drawReceiptScene(canvas, transaction, classNameLabel, signatures, schoolName, tahunAjaran)
            canvas.restore()

            FileSafetyUtils.writeAtomic(outFile) { fos ->
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                    throw java.io.IOException("Gagal menyimpan gambar kwitansi PNG")
                }
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
        return outFile
    }

    fun exportReceiptPdfToCache(
        context: Context,
        transaction: TransactionEntity,
        classNameLabel: String,
        signatures: PdfSignatureData,
        schoolName: String = "",
        tahunAjaran: String = ""
    ): File {
        val dir = File(context.cacheDir, "exports/receipts").apply {
            if (!exists()) mkdirs()
        }
        cleanupOldReceipts(dir)
        val safeNo = transaction.receiptNumber.ifBlank { "KK_${transaction.id}" }
            .replace('/', '_')
            .replace(Regex("[^A-Za-z0-9_-]"), "")
        val outFile = File(dir, "Kwitansi_${safeNo}_A5.pdf")
        FileSafetyUtils.writeAtomic(outFile) { fos ->
            writeReceiptPdfToStream(fos, transaction, classNameLabel, signatures, schoolName, tahunAjaran)
        }
        return outFile
    }

    fun writeReceiptPdfToStream(
        outputStream: OutputStream,
        transaction: TransactionEntity,
        classNameLabel: String,
        signatures: PdfSignatureData,
        schoolName: String = "",
        tahunAjaran: String = ""
    ) {
        val pdfDocument = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(A5_WIDTH_PT, A5_HEIGHT_PT, 1).create()
            val page = pdfDocument.startPage(pageInfo)
            drawReceiptScene(page.canvas, transaction, classNameLabel, signatures, schoolName, tahunAjaran)
            pdfDocument.finishPage(page)
            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
    }

    fun shareReceiptFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, chooserTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun drawReceiptScene(
        canvas: Canvas,
        transaction: TransactionEntity,
        classNameLabel: String,
        signatures: PdfSignatureData,
        schoolName: String = "",
        tahunAjaran: String = ""
    ) {
        val w = A5_WIDTH_PT.toFloat()
        val h = A5_HEIGHT_PT.toFloat()

        // Explicit light palette (never inherits dark theme)
        val paperBg = Color.WHITE
        val navyColor = Color.parseColor("#001D36")
        val brandBlue = Color.parseColor("#0061A4")
        val softBlue = Color.parseColor("#EDF4FC")
        val greenAccent = Color.parseColor("#15803D")
        val greenBg = Color.parseColor("#ECFDF5")
        val slateText = Color.parseColor("#475569")
        val darkText = Color.parseColor("#0F172A")
        val borderColor = Color.parseColor("#CBD5E1")
        val subtleBg = Color.parseColor("#F8FAFC")

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = paperBg
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Outer certificate frame
        val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = brandBlue
        }
        val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = borderColor
        }
        canvas.drawRoundRect(RectF(14f, 14f, w - 14f, h - 14f), 14f, 14f, outerBorderPaint)
        canvas.drawRoundRect(RectF(19f, 19f, w - 19f, h - 19f), 11f, 11f, innerBorderPaint)

        // Header banner
        val headerRect = RectF(26f, 26f, w - 26f, 88f)
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                headerRect.left,
                headerRect.top,
                headerRect.right,
                headerRect.bottom,
                navyColor,
                brandBlue,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(headerRect, 10f, 10f, headerPaint)

        val schoolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DBEAFE")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 19f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cleanClass = classNameLabel.trim().ifBlank { "Kas Kelas" }
        val cleanSchool = schoolName.trim()
        val cleanTa = tahunAjaran.trim()
        val headerMeta = buildString {
            if (cleanSchool.isNotBlank()) append("$cleanSchool • ")
            append(cleanClass)
            if (cleanTa.isNotBlank()) append(" ($cleanTa)")
        }
        canvas.drawText(truncateText(headerMeta.uppercase(idLocale), schoolPaint, w - 250f), 40f, 46f, schoolPaint)
        canvas.drawText("KWITANSI PEMBAYARAN", 40f, 70f, titlePaint)

        // Receipt Number pill on top-right
        val receiptNo = transaction.receiptNumber.ifBlank { "KK/DRAFT/${transaction.id}" }
        val pillW = maxOf(148f, badgeTextPaint.measureText("No. $receiptNo") + 24f)
        val pillRect = RectF(w - 40f - pillW, 38f, w - 40f, 64f)
        val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E3A8A")
        }
        canvas.drawRoundRect(pillRect, 13f, 13f, pillBgPaint)
        val pillTxt = "No. $receiptNo"
        val pillTxtW = badgeTextPaint.measureText(pillTxt)
        canvas.drawText(pillTxt, pillRect.centerX() - pillTxtW / 2f, 54.5f, badgeTextPaint)

        // Subtle "LUNAS" stamp pill
        val lunasPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BBF7D0")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dateFormatted = SimpleDateFormat("dd MMMM yyyy", idLocale).format(Date(transaction.dateMillis))
        val dateText = "Tanggal: $dateFormatted"
        val dateTextW = lunasPaint.measureText(dateText)
        canvas.drawText(dateText, w - 40f - dateTextW, 80f, lunasPaint)

        // Body fields
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = slateText
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valueBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkText
            textSize = 11f
        }
        val terbilangPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = navyColor
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        val nominalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = greenAccent
            textSize = 17.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val smallMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = slateText
            textSize = 8.5f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        var y = 118f
        val colLabelX = 36f
        val colValueX = 166f
        val maxValWidth = w - colValueX - 36f

        // 1. Telah terima dari
        canvas.drawText("Telah terima dari", colLabelX, y, labelPaint)
        canvas.drawText(":", colValueX - 12f, y, labelPaint)
        val payer = transaction.personName.trim().ifBlank { "Siswa / Anggota Kelas" }
        canvas.drawText(truncateText(payer, valueBoldPaint, maxValWidth), colValueX, y, valueBoldPaint)
        canvas.drawLine(colValueX, y + 6f, w - 36f, y + 6f, innerBorderPaint)
        y += 28f

        // 2. Untuk pembayaran / keperluan
        canvas.drawText("Untuk keperluan", colLabelX, y, labelPaint)
        canvas.drawText(":", colValueX - 12f, y, labelPaint)
        val categoryLabel = KasCategory.fromString(transaction.category).displayName
        val purposeFull = buildString {
            append(transaction.title.trim())
            append(" ($categoryLabel)")
            if (transaction.notes.isNotBlank()) {
                append(" — ${transaction.notes.trim()}")
            }
        }
        val purposeLines = wrapText(purposeFull, valuePaint, maxValWidth, maxLines = 2)
        purposeLines.forEachIndexed { idx, line ->
            canvas.drawText(line, colValueX, y + idx * 15f, valuePaint)
        }
        val lineUnderPurpose = y + ((purposeLines.size - 1).coerceAtLeast(0) * 15f) + 6f
        canvas.drawLine(colValueX, lineUnderPurpose, w - 36f, lineUnderPurpose, innerBorderPaint)
        y = lineUnderPurpose + 20f

        // 3. Terbilang highlight box
        val terbilangRect = RectF(34f, y, w - 34f, y + 48f)
        fillPaint.color = softBlue
        canvas.drawRoundRect(terbilangRect, 8f, 8f, fillPaint)
        canvas.drawRoundRect(terbilangRect, 8f, 8f, innerBorderPaint)
        canvas.drawText("Uang sejumlah :", 46f, y + 17f, labelPaint)
        val terbilangText = "# ${IndonesianTerbilang.toRupiahTerbilang(transaction.amount)} #"
        val terbilangLines = wrapText(terbilangText, terbilangPaint, w - 180f, maxLines = 2)
        terbilangLines.forEachIndexed { idx, line ->
            canvas.drawText(line, 144f, y + 17f + idx * 15f, terbilangPaint)
        }
        y += 62f

        // Bottom row: Left = Nominal box + verification; Right = Date & Bendahara signature
        val amountBox = RectF(34f, y + 4f, 275f, y + 54f)
        fillPaint.color = greenBg
        canvas.drawRoundRect(amountBox, 10f, 10f, fillPaint)
        val greenBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = greenAccent
        }
        canvas.drawRoundRect(amountBox, 10f, 10f, greenBorder)
        canvas.drawText("NOMINAL DITERIMA", amountBox.left + 12f, amountBox.top + 17f, labelPaint)
        canvas.drawText(
            truncateText(formatRupiah(transaction.amount), nominalPaint, amountBox.width() - 24f),
            amountBox.left + 12f,
            amountBox.top + 41f,
            nominalPaint
        )

        // Verification footnote below nominal box
        val metaFooterY = h - 32f
        val timeFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", idLocale)
        canvas.drawText(
            "Diterbitkan: ${timeFmt.format(Date())} • ID ${transaction.uuid.take(8).ifBlank { transaction.id.toString() }}",
            34f,
            metaFooterY,
            smallMutedPaint
        )

        // Signature block on bottom right
        val sigBoxLeft = 340f
        val sigBoxRight = w - 36f
        val sigCenterX = (sigBoxLeft + sigBoxRight) / 2f

        val sigRole = "Bendahara $cleanClass"
        canvas.drawText(
            truncateText(sigRole, smallMutedPaint, sigBoxRight - sigBoxLeft),
            sigCenterX - minOf(sigBoxRight - sigBoxLeft, smallMutedPaint.measureText(sigRole)) / 2f,
            y + 8f,
            smallMutedPaint
        )

        val sigBitmap = signatures.treasurerSignature
        val sigRect = RectF(sigBoxLeft + 24f, y + 14f, sigBoxRight - 24f, y + 66f)
        if (sigBitmap != null && !sigBitmap.isRecycled && sigBitmap.width > 0 && sigBitmap.height > 0) {
            val dest = fitRectKeepingAspect(sigBitmap.width, sigBitmap.height, sigRect)
            canvas.drawBitmap(sigBitmap, null, dest, null)
        } else {
            val stampBox = RectF(sigCenterX - 58f, y + 24f, sigCenterX + 58f, y + 54f)
            fillPaint.color = subtleBg
            canvas.drawRoundRect(stampBox, 6f, 6f, fillPaint)
            canvas.drawRoundRect(stampBox, 6f, 6f, innerBorderPaint)
            val lunasStamp = "TERVERIFIKASI"
            val lW = smallMutedPaint.measureText(lunasStamp)
            canvas.drawText(lunasStamp, stampBox.centerX() - lW / 2f, stampBox.centerY() + 3f, smallMutedPaint)
        }

        canvas.drawLine(sigBoxLeft + 18f, y + 70f, sigBoxRight - 18f, y + 70f, innerBorderPaint)
        val signerName = signatures.treasurerName.trim().ifBlank { "Bendahara Kelas" }
        val nameFit = truncateText(signerName, valueBoldPaint, sigBoxRight - sigBoxLeft - 12f)
        canvas.drawText(nameFit, sigCenterX - valueBoldPaint.measureText(nameFit) / 2f, y + 84f, valueBoldPaint)
    }

    private fun cleanupOldReceipts(dir: File) {
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            if (file.isFile && now - file.lastModified() > 24 * 60 * 60 * 1000L) {
                file.delete()
            }
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("-")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    if (lines.size >= maxLines) {
                        lines[maxLines - 1] = truncateText("${lines[maxLines - 1]} $word", paint, maxWidth)
                        return lines
                    }
                }
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) {
            if (lines.size < maxLines) {
                lines.add(truncateText(current.toString(), paint, maxWidth))
            }
        }
        return lines.ifEmpty { listOf("-") }
    }

    private fun fitRectKeepingAspect(srcW: Int, srcH: Int, bounds: RectF): RectF {
        if (srcW <= 0 || srcH <= 0) return bounds
        val scale = minOf(bounds.width() / srcW.toFloat(), bounds.height() / srcH.toFloat())
        val drawW = srcW * scale
        val drawH = srcH * scale
        return RectF(
            bounds.centerX() - drawW / 2f,
            bounds.centerY() - drawH / 2f,
            bounds.centerX() + drawW / 2f,
            bounds.centerY() + drawH / 2f
        )
    }

    private fun truncateText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "..."
        val ellipsisW = paint.measureText(ellipsis)
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) + ellipsisW > maxWidth) {
            end--
        }
        return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
    }
}
