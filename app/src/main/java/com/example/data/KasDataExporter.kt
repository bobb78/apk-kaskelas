package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.reminder.CrossMonthAccountStatus
import com.example.reminder.CrossMonthDuesSummary
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportDataKind(val label: String, val slug: String) {
    TRANSACTIONS("Transaksi Kas", "Transaksi"),
    MEMBERS_DUES("Anggota & Status Iuran", "Anggota_Iuran"),
    DUES_MATRIX("Matriks Iuran Mingguan", "Matriks_Iuran")
}

enum class ExportFileFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    CSV("CSV (UTF-8 ;)", "csv", "text/csv"),
    XLSX("Excel (.xlsx)", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
}

/**
 * Exports Transaksi, Anggota & Status Iuran, and Matriks Iuran Mingguan into
 * UTF-8 BOM semicolon-delimited CSV and dependency-free pure-Kotlin OOXML XLSX.
 *
 * PRIVACY GUARANTEE: Guardian WhatsApp numbers are NEVER read or written into any export.
 */
object KasDataExporter {

    private val idLocale: Locale = Locale.forLanguageTag("id-ID")
    private val FORMULA_PREFIXES = setOf('=', '+', '-', '@', '\t', '\r')

    fun sanitizeCsvFormulaCell(raw: String): String {
        val normalized = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        return if (normalized.isNotEmpty() && normalized.first() in FORMULA_PREFIXES) {
            "'$normalized"
        } else {
            normalized
        }
    }

    fun formatCsvCell(raw: String): String {
        val safe = sanitizeCsvFormulaCell(raw)
        val escaped = safe.replace("\"", "\"\"")
        return if (escaped.contains(';') || escaped.contains('"') || escaped.contains(',') || escaped.contains('\n')) {
            "\"$escaped\""
        } else {
            escaped
        }
    }

    fun buildTransactionsRows(transactions: List<TransactionEntity>): List<List<String>> {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", idLocale)
        val header = listOf(
            "No",
            "No Kwitansi",
            "Tanggal",
            "Jenis",
            "Kategori",
            "Judul",
            "Pembayar / PJ",
            "Nominal (Rp)",
            "Catatan",
            "Ada Foto Nota"
        )
        val rows = mutableListOf(header)
        transactions.sortedByDescending { it.dateMillis }.forEachIndexed { idx, tx ->
            rows += listOf(
                (idx + 1).toString(),
                tx.receiptNumber.ifBlank { "-" },
                dateFmt.format(Date(tx.dateMillis)),
                if (tx.isIncome) "Pemasukan" else "Pengeluaran",
                KasCategory.fromString(tx.category).displayName,
                tx.title,
                tx.personName.ifBlank { "-" },
                tx.amount.toString(),
                tx.notes.ifBlank { "-" },
                if (tx.hasReceipt) "Ya" else "Tidak"
            )
        }
        return rows
    }

    fun buildMemberDuesRows(matrixSummary: CrossMonthDuesSummary): List<List<String>> {
        val header = listOf(
            "No",
            "Nama Anggota",
            "Periode Aktif",
            "Target Bulan (Rp)",
            "Terbayar Bulan Ini (Rp)",
            "Sisa Bulan Ini (Rp)",
            "Status Akun",
            "Total Tunggakan (Rp)",
            "Bayar di Muka (Rp)",
            "Total Bayar Sepanjang Waktu (Rp)",
            "Keterangan"
        )
        val rows = mutableListOf(header)
        matrixSummary.rows.forEachIndexed { idx, row ->
            val statusText = when {
                row.activeMonth.isExempted -> "Bebas Iuran"
                row.accountStatus == CrossMonthAccountStatus.SETTLED -> "Lunas"
                row.accountStatus == CrossMonthAccountStatus.ARREARS -> "Menunggak (${row.arrearsWeeks} mgg)"
                else -> "Bayar di Muka (+${row.advanceWeeks} mgg)"
            }
            val noteText = when {
                row.activeMonth.isExempted -> "Bebas: ${row.activeMonth.exemptionReason}"
                row.customMonthlyTarget != null -> "Nominal khusus Rp${row.customMonthlyTarget}/bln"
                else -> "-"
            }
            rows += listOf(
                (idx + 1).toString(),
                row.studentName,
                matrixSummary.activeMonth.formatLong(idLocale),
                row.activeMonth.targetAmount.toString(),
                row.activeMonth.paidInMonthDirectly.toString(),
                row.activeMonth.remainingAmount.toString(),
                statusText,
                row.arrearsAmount.toString(),
                row.advanceAmount.toString(),
                row.totalPaidAllTime.toString(),
                noteText
            )
        }
        return rows
    }

    fun buildDuesMatrixRows(matrixSummary: CrossMonthDuesSummary): List<List<String>> {
        val maxWeeks = if (matrixSummary.showWeek5) 5 else 4
        val header = buildList {
            add("No")
            add("Nama Anggota")
            add("Periode")
            for (w in 1..maxWeeks) add("M$w")
            add("Minggu Terbayar")
            add("Target (Rp)")
            add("Terbayar Efektif (Rp)")
            add("Sisa (Rp)")
            add("Akumulasi Tunggakan (Rp)")
            add("Bayar di Muka (Rp)")
        }
        val rows = mutableListOf(header)
        matrixSummary.rows.forEachIndexed { idx, row ->
            val weekCells = (0 until maxWeeks).map { wIdx ->
                val detail = row.activeMonth.weekDetails.getOrNull(wIdx)
                if (detail == null) {
                    "-"
                } else {
                    when (detail.status) {
                        com.example.reminder.WeekCellStatus.PAID -> "Lunas (${detail.paidAmount})"
                        com.example.reminder.WeekCellStatus.COVERED_BY_ADVANCE -> "Muka"
                        com.example.reminder.WeekCellStatus.PARTIAL -> "Sebagian (${detail.paidAmount}/${detail.targetAmount})"
                        com.example.reminder.WeekCellStatus.UNPAID -> "Belum"
                        com.example.reminder.WeekCellStatus.HOLIDAY -> "Libur"
                        com.example.reminder.WeekCellStatus.EXEMPTED -> "Bebas"
                    }
                }
            }
            rows.add(
                buildList {
                    add((idx + 1).toString())
                    add(row.studentName)
                    add(matrixSummary.activeMonth.formatLong(idLocale))
                    addAll(weekCells)
                    add("${row.activeMonth.paidWeeksCount}/${row.activeMonth.activeWeeksCount}")
                    add(row.activeMonth.targetAmount.toString())
                    add(row.activeMonth.effectiveAppliedAmount.toString())
                    add(row.activeMonth.remainingAmount.toString())
                    add(row.arrearsAmount.toString())
                    add(row.advanceAmount.toString())
                }
            )
        }
        return rows
    }

    fun encodeCsvBytes(rows: List<List<String>>): ByteArray {
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for clean Excel Indonesia opening
        rows.forEachIndexed { rIdx, row ->
            sb.append(row.joinToString(";") { formatCsvCell(it) })
            if (rIdx < rows.lastIndex) {
                sb.append("\r\n")
            }
        }
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    /**
     * Zero-dependency pure-Kotlin OOXML (.xlsx) writer using standard ZipOutputStream.
     */
    fun encodeXlsxBytes(sheetName: String, rows: List<List<String>>): ByteArray {
        val safeSheetName = sanitizeExcelSheetName(sheetName)
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeZipText(
                zos,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""
            )

            writeZipText(
                zos,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )

            writeZipText(
                zos,
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )

            writeZipText(
                zos,
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="${escapeXml(safeSheetName)}" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""
            )

            writeZipText(
                zos,
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF001D36"/></patternFill></fill>
  </fills>
  <borders count="1">
    <border><left/><right/><top/><bottom/><diagonal/></border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
            )

            writeZipText(
                zos,
                "xl/worksheets/sheet1.xml",
                buildWorksheetXml(rows)
            )
        }
        return baos.toByteArray()
    }

    private fun buildWorksheetXml(rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("\n")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { rowIndex, row ->
            val excelRow = rowIndex + 1
            sb.append("""<row r="$excelRow">""")
            row.forEachIndexed { colIndex, rawCell ->
                val ref = "${columnLetters(colIndex)}$excelRow"
                val styleAttr = if (rowIndex == 0) """ s="1"""" else ""
                val asNumber = if (rowIndex > 0) rawCell.toLongOrNull() else null
                if (asNumber != null && (!rawCell.startsWith("0") || rawCell == "0")) {
                    sb.append("""<c r="$ref"$styleAttr><v>$asNumber</v></c>""")
                } else {
                    val safe = escapeXml(sanitizeCsvFormulaCell(rawCell))
                    sb.append("""<c r="$ref" t="inlineStr"$styleAttr><is><t>$safe</t></is></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun columnLetters(zeroBasedCol: Int): String {
        var idx = zeroBasedCol
        val sb = StringBuilder()
        while (idx >= 0) {
            val rem = idx % 26
            sb.append(('A'.code + rem).toChar())
            idx = (idx / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun sanitizeExcelSheetName(name: String): String {
        val cleaned = name.replace(Regex("""[\\/*?:\[\]]"""), " ").trim()
        return cleaned.take(31).ifBlank { "KasKelas" }
    }

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t', '\n', '\r' -> sb.append(' ')
                else -> if (ch.code >= 0x20) sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun writeZipText(zos: ZipOutputStream, entryName: String, content: String) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(content.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }

    fun defaultFileName(
        kind: ExportDataKind,
        format: ExportFileFormat,
        classTitle: String = ""
    ): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeClass = classTitle.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(20)
        val prefix = if (safeClass.isNotBlank()) "Kas_${safeClass}" else "KasKelas"
        return "${prefix}_${kind.slug}_$stamp.${format.extension}"
    }

    fun writeExportBytes(outputStream: OutputStream, bytes: ByteArray) {
        outputStream.write(bytes)
        outputStream.flush()
    }

    fun exportToCacheAndShare(
        context: Context,
        kind: ExportDataKind,
        format: ExportFileFormat,
        bytes: ByteArray,
        classTitle: String = ""
    ) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, defaultFileName(kind, format, classTitle))
        FileSafetyUtils.writeBytesAtomic(file, bytes)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val classLabel = classTitle.trim().ifBlank { "Kas Kelas" }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Ekspor ${kind.label} - $classLabel")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Bagikan ${kind.label} (${format.label})"))
    }
}
