package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.reminder.UnpaidSummary
import com.example.ui.KasSummary
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object VisualRecapPosterGenerator {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private val idLocale: Locale = Locale.forLanguageTag("id-ID")

    fun defaultPosterFileName(): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "Rekap_Kas_Kelas_${sdf.format(Date())}.png"
    }

    fun generatePosterBitmap(
        summary: KasSummary,
        unpaidSummary: UnpaidSummary,
        classNameLabel: String = "Kas Kelas",
        periodLabel: String = unpaidSummary.monthLabel.ifBlank {
            SimpleDateFormat("MMMM yyyy", idLocale).format(Date())
        },
        tahunAjaran: String = "",
        schoolName: String = "",
        openingSaldo: Long = 0L
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                Color.parseColor("#001D36"),
                Color.parseColor("#0B3C74"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        // Subtle geometric decorative circles in background
        val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(18, 255, 255, 255)
        }
        canvas.drawCircle(WIDTH - 90f, 120f, 210f, decoPaint)
        canvas.drawCircle(110f, HEIGHT - 120f, 240f, decoPaint)

        val margin = 64f
        val contentW = WIDTH - margin * 2
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#CBD5E1")
        }

        // Top Badge & Title
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(42, 255, 255, 255)
        }
        val badgeRect = RectF(margin, 56f, margin + 330f, 108f)
        canvas.drawRoundRect(badgeRect, 26f, 26f, badgePaint)
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BAE6FD")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("LAPORAN RESMI BENDAHARA", margin + 20f, 90f, badgeTextPaint)

        val headerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val displayHeader = if (tahunAjaran.isNotBlank()) {
            "$classNameLabel ($tahunAjaran)"
        } else {
            classNameLabel
        }
        canvas.drawText(truncate(displayHeader.uppercase(idLocale), headerTitlePaint, contentW), margin, 178f, headerTitlePaint)

        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DBEAFE")
            textSize = 26f
        }
        val timestamp = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale).format(Date())
        val schoolPrefix = if (schoolName.isNotBlank()) "${schoolName.trim()}  •  " else ""
        canvas.drawText(
            truncate("${schoolPrefix}Periode $periodLabel  •  Update $timestamp", subtitlePaint, contentW),
            margin,
            222f,
            subtitlePaint
        )

        // Main White Sheet Card
        val sheetRect = RectF(margin, 264f, WIDTH - margin, HEIGHT - 110f)
        cardFill.color = Color.parseColor("#F8FAFC")
        canvas.drawRoundRect(sheetRect, 40f, 40f, cardFill)

        var y = 320f
        val innerMargin = margin + 48f
        val innerW = contentW - 96f

        // Hero Saldo Card inside Sheet
        val saldoRect = RectF(innerMargin, y, innerMargin + innerW, y + 210f)
        val saldoBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                saldoRect.left, saldoRect.top, saldoRect.right, saldoRect.bottom,
                Color.parseColor("#004C8C"),
                Color.parseColor("#0072CE"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(saldoRect, 28f, 28f, saldoBg)

        val lblLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DBEAFE")
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("SALDO KAS BERSIH SAAT INI", innerMargin + 36f, y + 58f, lblLightPaint)

        val bigSaldoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 64f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(formatRupiah(summary.balance), innerMargin + 36f, y + 140f, bigSaldoPaint)

        val countMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0F2FE")
            textSize = 24f
        }
        val metaLine = if (openingSaldo != 0L) {
            "Saldo Awal: ${formatRupiah(openingSaldo)}  •  ${summary.totalCount} transaksi"
        } else {
            "Berdasarkan ${summary.totalCount} transaksi tercatat"
        }
        canvas.drawText(metaLine, innerMargin + 36f, y + 184f, countMetaPaint)

        y += 242f

        // Two Stat Boxes: Pemasukan & Pengeluaran
        val gap = 24f
        val statW = (innerW - gap) / 2f
        val statH = 152f

        fun drawStatCard(x: Float, label: String, amountStr: String, accentColor: Int, bgHex: String) {
            val rect = RectF(x, y, x + statW, y + statH)
            cardFill.color = Color.parseColor(bgHex)
            canvas.drawRoundRect(rect, 24f, 24f, cardFill)
            cardStroke.color = accentColor
            cardStroke.alpha = 70
            canvas.drawRoundRect(rect, 24f, 24f, cardStroke)
            cardStroke.alpha = 255
            cardStroke.color = Color.parseColor("#CBD5E1")

            val lPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#475569")
                textSize = 24f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val vPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                textSize = 36f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(label, x + 28f, y + 52f, lPaint)
            canvas.drawText(amountStr, x + 28f, y + 108f, vPaint)
        }

        drawStatCard(
            x = innerMargin,
            label = "TOTAL PEMASUKAN",
            amountStr = "+${formatRupiah(summary.totalIncome)}",
            accentColor = Color.parseColor("#15803D"),
            bgHex = "#F0FDF4"
        )
        drawStatCard(
            x = innerMargin + statW + gap,
            label = "TOTAL PENGELUARAN",
            amountStr = "-${formatRupiah(summary.totalExpense)}",
            accentColor = Color.parseColor("#B91C1C"),
            bgHex = "#FEF2F2"
        )

        y += statH + 34f

        // Student Dues Completion Card
        val totalMembers = unpaidSummary.totalRosterCount
        val paidMembers = unpaidSummary.paidMembers.size
        val unpaidMembers = unpaidSummary.unpaidMembers.size
        val progress = if (totalMembers > 0) paidMembers.toFloat() / totalMembers.toFloat() else 0f
        val pctInt = (progress * 100f).toInt().coerceIn(0, 100)

        val progressCardRect = RectF(innerMargin, y, innerMargin + innerW, y + 365f)
        cardFill.color = Color.WHITE
        canvas.drawRoundRect(progressCardRect, 26f, 26f, cardFill)
        canvas.drawRoundRect(progressCardRect, 26f, 26f, cardStroke)

        val sectionHdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("PROGRES IURAN ANGGOTA ($periodLabel)", innerMargin + 32f, y + 54f, sectionHdrPaint)

        val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (pctInt >= 100) Color.parseColor("#15803D") else Color.parseColor("#0061A4")
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val statusHeadline = if (totalMembers > 0) {
            "$paidMembers dari $totalMembers Siswa Lunas ($pctInt%)"
        } else {
            "Daftar anggota kelas belum diatur"
        }
        canvas.drawText(statusHeadline, innerMargin + 32f, y + 116f, pctPaint.apply { textSize = 34f })

        // Progress Bar Track & Fill
        val barTop = y + 148f
        val barH = 30f
        val trackRect = RectF(innerMargin + 32f, barTop, innerMargin + innerW - 32f, barTop + barH)
        cardFill.color = Color.parseColor("#E2E8F0")
        canvas.drawRoundRect(trackRect, 15f, 15f, cardFill)

        if (progress > 0f) {
            val fillRight = (trackRect.left + (trackRect.width() * progress)).coerceAtLeast(trackRect.left + 30f)
            val barFillRect = RectF(trackRect.left, barTop, fillRight, barTop + barH)
            cardFill.color = if (pctInt >= 100) Color.parseColor("#16A34A") else Color.parseColor("#0284C7")
            canvas.drawRoundRect(barFillRect, 15f, 15f, cardFill)
        }

        // Paid / Unpaid Pills Summary inside card
        val subNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 25f
        }
        if (totalMembers > 0) {
            canvas.drawText("Sudah Lunas: $paidMembers siswa   •   Belum Lunas: $unpaidMembers siswa", innerMargin + 32f, y + 225f, subNotePaint)
            val unpaidPreview = if (unpaidSummary.unpaidMembers.isEmpty()) {
                "Alhamdulillah seluruh anggota sudah melunasi iuran!"
            } else {
                val sample = unpaidSummary.unpaidMembers.take(5).joinToString(", ")
                val extra = if (unpaidMembers > 5) " (+${unpaidMembers - 5} lainnya)" else ""
                "Menunggu: $sample$extra"
            }
            val previewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (unpaidSummary.unpaidMembers.isEmpty()) Color.parseColor("#15803D") else Color.parseColor("#B45309")
                textSize = 23f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(truncate(unpaidPreview, previewPaint, innerW - 64f), innerMargin + 32f, y + 276f, previewPaint)
        } else {
            canvas.drawText("Tambahkan anggota di tab Anggota untuk memantau progres lunas.", innerMargin + 32f, y + 225f, subNotePaint)
        }

        // Bottom Transparansi badge inside progress card
        val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 21f
        }
        canvas.drawText("Laporan dibuat otomatis secara transparan & real-time.", innerMargin + 32f, y + 332f, tipPaint)

        // Poster Footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BAE6FD")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("Buku Kas Kelas  •  Siap Bagikan ke Grup Kelas", margin, HEIGHT - 52f, footerPaint)

        return bitmap
    }

    fun writePosterPng(bitmap: Bitmap, outputStream: OutputStream) {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
    }

    fun exportToCacheFile(
        context: Context,
        summary: KasSummary,
        unpaidSummary: UnpaidSummary,
        classNameLabel: String = "Kas Kelas",
        tahunAjaran: String = "",
        schoolName: String = "",
        openingSaldo: Long = 0L
    ): File {
        val exportDir = File(context.cacheDir, "exports").apply {
            if (!exists()) mkdirs()
        }
        exportDir.listFiles()?.forEach { old ->
            if (old.isFile && !old.name.startsWith(".") && !old.name.endsWith(".tmp") &&
                old.name.startsWith("Rekap_Kas_Kelas_") && old.name.endsWith(".png")
            ) {
                old.delete()
            }
        }
        val outFile = File(exportDir, defaultPosterFileName())
        val bitmap = generatePosterBitmap(
            summary = summary,
            unpaidSummary = unpaidSummary,
            classNameLabel = classNameLabel,
            tahunAjaran = tahunAjaran,
            schoolName = schoolName,
            openingSaldo = openingSaldo
        )
        try {
            FileSafetyUtils.writeAtomic(outFile) { fos ->
                writePosterPng(bitmap, fos)
            }
        } finally {
            bitmap.recycle()
        }
        return outFile
    }

    private fun truncate(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "..."
        val ew = paint.measureText(ellipsis)
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) + ew > maxWidth) {
            end--
        }
        return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
    }
}
