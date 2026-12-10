package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.reminder.CrossMonthAccountStatus
import com.example.reminder.CrossMonthDuesSummary
import com.example.reminder.WeekCellStatus
import com.example.ui.KasSummary
import com.example.ui.KasViewModel.PaidPayerSummary
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates a self-contained, offline, read-only HTML report intended for homeroom teachers ("Wali Kelas").
 *
 * Security & Privacy guarantees:
 * - Zero external network dependencies (no CDN CSS/JS/fonts).
 * - Zero executable <script> tags.
 * - Zero guardian WhatsApp numbers or phone fields.
 * - All user strings are strictly HTML-escaped.
 */
object KasReadOnlyHtmlReportExporter {

    private val idLocale: Locale = Locale.forLanguageTag("id-ID")

    fun defaultHtmlFileName(classTitle: String = "Kas_Kelas"): String {
        val safeClass = classTitle.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "Kas_Kelas" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "Laporan_WaliKelas_${safeClass}_$stamp.html"
    }

    fun exportToCacheFile(
        context: Context,
        classTitle: String,
        tahunAjaran: String,
        schoolName: String,
        openingSaldo: Long,
        isArchived: Boolean,
        summary: KasSummary,
        transactions: List<TransactionEntity>,
        paidPayers: List<PaidPayerSummary>,
        unpaidMembers: List<String>,
        goals: List<GoalEntity>,
        matrixSummary: CrossMonthDuesSummary,
        periodLabel: String,
        treasurerName: String,
        presidentName: String
    ): File {
        val exportDir = File(context.cacheDir, "exports").apply {
            if (!exists()) mkdirs()
        }
        exportDir.listFiles()?.forEach { old ->
            if (old.isFile && !old.name.startsWith(".") && !old.name.endsWith(".tmp") &&
                old.name.startsWith("Laporan_WaliKelas_") && old.name.endsWith(".html")
            ) {
                old.delete()
            }
        }
        val outFile = File(exportDir, defaultHtmlFileName("$classTitle $tahunAjaran"))
        val html = buildHtmlString(
            classTitle = classTitle,
            tahunAjaran = tahunAjaran,
            schoolName = schoolName,
            openingSaldo = openingSaldo,
            isArchived = isArchived,
            summary = summary,
            transactions = transactions,
            paidPayers = paidPayers,
            unpaidMembers = unpaidMembers,
            goals = goals,
            matrixSummary = matrixSummary,
            periodLabel = periodLabel,
            treasurerName = treasurerName,
            presidentName = presidentName
        )
        FileSafetyUtils.writeAtomic(outFile) { fos ->
            writeHtmlToStream(fos, html)
        }
        return outFile
    }

    fun writeHtmlToStream(outputStream: OutputStream, html: String) {
        outputStream.write(html.toByteArray(StandardCharsets.UTF_8))
        outputStream.flush()
    }

    fun shareHtmlFile(context: Context, file: File, classTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/html"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Laporan Baca-Saja Kas $classTitle (Untuk Wali Kelas)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "Bagikan Laporan Wali Kelas (.html)")
        )
    }

    fun buildHtmlString(
        classTitle: String,
        tahunAjaran: String,
        schoolName: String,
        openingSaldo: Long,
        isArchived: Boolean,
        summary: KasSummary,
        transactions: List<TransactionEntity>,
        paidPayers: List<PaidPayerSummary>,
        unpaidMembers: List<String>,
        goals: List<GoalEntity>,
        matrixSummary: CrossMonthDuesSummary,
        periodLabel: String,
        treasurerName: String,
        presidentName: String,
        generatedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val printedAt = SimpleDateFormat("dd MMMM yyyy, HH:mm", idLocale).format(Date(generatedAtMillis))
        val txDateFmt = SimpleDateFormat("dd/MM/yy HH:mm", idLocale)
        val safeClass = escapeHtml(classTitle.ifBlank { "Kas Kelas" })
        val safeTa = escapeHtml(tahunAjaran.ifBlank { defaultAcademicYear(generatedAtMillis) })
        val safeSchool = escapeHtml(schoolName.trim())
        val safePeriod = escapeHtml(periodLabel.ifBlank { "Semua Periode" })
        val safeTreasurer = escapeHtml(treasurerName.ifBlank { "Bendahara Kelas" })
        val safePresident = escapeHtml(presidentName.ifBlank { "Ketua Kelas" })
        val statusBadge = if (isArchived) "ARSIP • BACA-SAJA" else "KELAS AKTIF • BACA-SAJA"
        val maxWeeks = if (matrixSummary.showWeek5) 5 else 4
        val activeMonthLabel = escapeHtml(matrixSummary.activeMonth.formatLong(idLocale))

        val sb = StringBuilder(8192)
        sb.append(
            """<!DOCTYPE html>
<html lang="id">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Laporan Wali Kelas - $safeClass ($safeTa)</title>
<style>
  :root { color-scheme: light; }
  * { box-sizing: border-box; }
  body {
    margin: 0; padding: 20px;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    background: #F1F5F9; color: #0F172A; line-height: 1.5;
  }
  .container { max-width: 980px; margin: 0 auto; }
  .banner-readonly {
    background: #FEF3C7; color: #92400E; border: 1px solid #FCD34D;
    border-radius: 10px; padding: 10px 14px; font-weight: 700; font-size: 13px;
    margin-bottom: 14px; display: flex; justify-content: space-between; flex-wrap: wrap; gap: 8px;
  }
  .hero {
    background: linear-gradient(135deg, #001D36, #0061A4);
    color: #FFFFFF; border-radius: 16px; padding: 22px 24px; margin-bottom: 16px;
    box-shadow: 0 6px 18px rgba(0, 29, 54, 0.14);
  }
  .hero-top { font-size: 12px; opacity: 0.9; font-weight: 600; letter-spacing: 0.4px; text-transform: uppercase; }
  .hero h1 { margin: 6px 0 4px; font-size: 24px; line-height: 1.25; }
  .hero-meta { font-size: 13px; opacity: 0.9; }
  .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); gap: 12px; margin-bottom: 16px; }
  .stat {
    background: #FFFFFF; border-radius: 14px; padding: 14px 16px;
    border: 1px solid #E2E8F0;
  }
  .stat-label { font-size: 11px; font-weight: 700; color: #475569; text-transform: uppercase; }
  .stat-val { font-size: 20px; font-weight: 800; margin-top: 6px; }
  .c-blue { color: #0061A4; }
  .c-green { color: #15803D; }
  .c-red { color: #B91C1C; }
  .c-slate { color: #334155; }
  .card {
    background: #FFFFFF; border-radius: 14px; padding: 18px;
    border: 1px solid #E2E8F0; margin-bottom: 16px;
  }
  .card h2 { margin: 0 0 12px; font-size: 16px; color: #001D36; border-bottom: 1px solid #E2E8F0; padding-bottom: 8px; }
  .muted { color: #64748B; font-size: 13px; }
  table { width: 100%; border-collapse: collapse; font-size: 13px; }
  th, td { text-align: left; padding: 8px 10px; border-bottom: 1px solid #E2E8F0; vertical-align: top; }
  th { background: #F8FAFC; color: #334155; font-weight: 700; font-size: 12px; }
  .num { text-align: right; white-space: nowrap; font-variant-numeric: tabular-nums; }
  .table-wrap { overflow-x: auto; }
  .badge {
    display: inline-block; padding: 2px 8px; border-radius: 999px;
    font-size: 11px; font-weight: 700; white-space: nowrap;
  }
  .b-ok { background: #DCFCE7; color: #166534; }
  .b-warn { background: #FEF3C7; color: #92400E; }
  .b-bad { background: #FEE2E2; color: #991B1B; }
  .b-info { background: #DBEAFE; color: #1E40AF; }
  .b-gray { background: #E2E8F0; color: #334155; }
  .goal-item { margin-bottom: 12px; }
  .goal-head { display: flex; justify-content: space-between; font-size: 13px; font-weight: 600; margin-bottom: 4px; }
  .bar-bg { height: 10px; background: #E2E8F0; border-radius: 999px; overflow: hidden; }
  .bar-fill { height: 100%; background: #0284C7; border-radius: 999px; }
  .pill-list { display: flex; flex-wrap: wrap; gap: 6px; }
  .pill { background: #F8FAFC; border: 1px solid #CBD5E1; border-radius: 8px; padding: 4px 10px; font-size: 12px; }
  .footer { text-align: center; font-size: 12px; color: #64748B; margin-top: 18px; padding-top: 12px; border-top: 1px solid #CBD5E1; }
</style>
</head>
<body>
<div class="container">
  <div class="banner-readonly">
    <span>LAPORAN BACA-SAJA • UNTUK WALI KELAS</span>
    <span>$statusBadge • Tanpa Data Kontak Pribadi Wali</span>
  </div>

  <div class="hero">
    <div class="hero-top">${if (safeSchool.isNotBlank()) "$safeSchool • " else ""}Tahun Ajaran $safeTa</div>
    <h1>Laporan Kas $safeClass</h1>
    <div class="hero-meta">Cakupan: $safePeriod • Dicetak: $printedAt • ${summary.totalCount} transaksi</div>
  </div>

  <div class="grid">
    <div class="stat">
      <div class="stat-label">Saldo Kas Sekarang</div>
      <div class="stat-val c-blue">${escapeHtml(formatRupiah(summary.balance))}</div>
    </div>
    <div class="stat">
      <div class="stat-label">Saldo Awal Kelas</div>
      <div class="stat-val c-slate">${escapeHtml(formatRupiah(openingSaldo))}</div>
    </div>
    <div class="stat">
      <div class="stat-label">Total Pemasukan</div>
      <div class="stat-val c-green">+${escapeHtml(formatRupiah(summary.totalIncome))}</div>
    </div>
    <div class="stat">
      <div class="stat-label">Total Pengeluaran</div>
      <div class="stat-val c-red">-${escapeHtml(formatRupiah(summary.totalExpense))}</div>
    </div>
  </div>
"""
        )

        // Section: Target Dana
        sb.append("""  <div class="card"><h2>Target Dana / Kantong Tabungan (${goals.size})</h2>""")
        if (goals.isEmpty()) {
            sb.append("""<p class="muted">Belum ada kantong Target Dana pada kelas ini.</p>""")
        } else {
            for (g in goals) {
                val pct = if (g.targetAmount > 0L) ((g.currentAmount * 100L) / g.targetAmount).toInt().coerceIn(0, 100) else 0
                sb.append(
                    """<div class="goal-item">
  <div class="goal-head"><span>${escapeHtml(g.title)} (${escapeHtml(g.categoryLabel)})</span><span>${escapeHtml(formatRupiah(g.currentAmount))} / ${escapeHtml(formatRupiah(g.targetAmount))} ($pct%)</span></div>
  <div class="bar-bg"><div class="bar-fill" style="width:${pct}%"></div></div>
</div>"""
                )
            }
        }
        sb.append("</div>\n")

        // Section: Matriks Iuran Mingguan (Read-only, zero inputs)
        sb.append("""  <div class="card"><h2>Matriks Iuran Mingguan — $activeMonthLabel (${matrixSummary.rows.size} Anggota Aktif)</h2>""")
        if (matrixSummary.rows.isEmpty()) {
            sb.append("""<p class="muted">Belum ada anggota aktif pada kelas ini.</p>""")
        } else {
            sb.append("""<div class="table-wrap"><table><thead><tr><th>No</th><th>Nama Anggota</th>""")
            for (w in 1..maxWeeks) sb.append("<th>M$w</th>")
            sb.append("<th>Status</th><th class=\"num\">Tunggakan</th></tr></thead><tbody>")
            matrixSummary.rows.forEachIndexed { idx, row ->
                sb.append("<tr><td>${idx + 1}</td><td>${escapeHtml(row.studentName)}</td>")
                for (wIdx in 0 until maxWeeks) {
                    val cell = row.activeMonth.weekDetails.getOrNull(wIdx)
                    val (cls, txt) = when (cell?.status) {
                        WeekCellStatus.PAID -> "b-ok" to "Lunas"
                        WeekCellStatus.COVERED_BY_ADVANCE -> "b-info" to "Muka"
                        WeekCellStatus.PARTIAL -> "b-warn" to "Sebagian"
                        WeekCellStatus.HOLIDAY -> "b-gray" to "Libur"
                        WeekCellStatus.EXEMPTED -> "b-gray" to "Bebas"
                        WeekCellStatus.UNPAID, null -> "b-bad" to "Belum"
                    }
                    sb.append("""<td><span class="badge $cls">$txt</span></td>""")
                }
                val (acctCls, acctTxt) = when {
                    row.activeMonth.isExempted -> "b-gray" to "Bebas"
                    row.accountStatus == CrossMonthAccountStatus.SETTLED -> "b-ok" to "Lunas"
                    row.accountStatus == CrossMonthAccountStatus.ADVANCE -> "b-info" to "Lebih +${row.advanceWeeks} mgg"
                    else -> "b-bad" to "Tunggak ${row.arrearsWeeks} mgg"
                }
                sb.append("""<td><span class="badge $acctCls">$acctTxt</span></td>""")
                sb.append("""<td class="num">${escapeHtml(formatRupiah(row.arrearsAmount))}</td></tr>""")
            }
            sb.append("</tbody></table></div>")
        }
        sb.append("</div>\n")

        // Section: Paid & Unpaid lists
        sb.append("""  <div class="card"><h2>Rekap Pembayar & Tunggakan Bulan Ini</h2>""")
        sb.append("""<p><strong>Sudah Membayar (${paidPayers.size} Orang):</strong></p>""")
        if (paidPayers.isEmpty()) {
            sb.append("""<p class="muted">Belum ada pembayar tercatat.</p>""")
        } else {
            sb.append("""<div class="pill-list">""")
            paidPayers.forEach { p ->
                sb.append("""<span class="pill">${escapeHtml(p.name)} — ${escapeHtml(formatRupiah(p.totalPaid))}</span>""")
            }
            sb.append("</div>")
        }
        sb.append("""<p style="margin-top:14px;"><strong>Belum Lunas Bulan Ini (${unpaidMembers.size} Anggota):</strong></p>""")
        if (unpaidMembers.isEmpty()) {
            sb.append("""<p class="muted">Seluruh anggota aktif sudah melunasi iuran bulan ini.</p>""")
        } else {
            sb.append("""<div class="pill-list">""")
            unpaidMembers.forEach { name ->
                sb.append("""<span class="pill">${escapeHtml(name)}</span>""")
            }
            sb.append("</div>")
        }
        sb.append("</div>\n")

        // Section: Ledger Transaksi
        sb.append("""  <div class="card"><h2>Buku Kas / Riwayat Transaksi (${transactions.size})</h2>""")
        if (transactions.isEmpty()) {
            sb.append("""<p class="muted">Belum ada transaksi tercatat pada cakupan ini.</p>""")
        } else {
            sb.append(
                """<div class="table-wrap"><table><thead><tr><th>No</th><th>Tanggal</th><th>Keterangan & Pembayar</th><th>Kategori</th><th>Kwitansi</th><th class="num">Nominal</th></tr></thead><tbody>"""
            )
            transactions.sortedByDescending { it.dateMillis }.forEachIndexed { idx, tx ->
                val cat = escapeHtml(KasCategory.fromString(tx.category).displayName)
                val title = escapeHtml(tx.title)
                val person = if (tx.personName.isNotBlank()) " <span class=\"muted\">(${escapeHtml(tx.personName)})</span>" else ""
                val receipt = escapeHtml(tx.receiptNumber.ifBlank { "-" })
                val amtCls = if (tx.isIncome) "c-green" else "c-red"
                val sign = if (tx.isIncome) "+" else "-"
                sb.append(
                    "<tr><td>${idx + 1}</td><td>${escapeHtml(txDateFmt.format(Date(tx.dateMillis)))}</td>" +
                        "<td>$title$person</td><td>$cat</td><td>$receipt</td>" +
                        "<td class=\"num $amtCls\"><strong>$sign${escapeHtml(formatRupiah(tx.amount))}</strong></td></tr>"
                )
            }
            sb.append("</tbody></table></div>")
        }
        sb.append("</div>\n")

        sb.append(
            """  <div class="footer">
    Disusun oleh <strong>$safeTreasurer</strong> (Bendahara) • Diketahui <strong>$safePresident</strong> (Ketua Kelas)<br>
    Dokumen HTML Baca-Saja (Offline) • Dihasilkan oleh Buku Kas Kelas v${com.example.BuildConfig.VERSION_NAME}
  </div>
</div>
</body>
</html>"""
        )
        return sb.toString()
    }

    internal fun escapeHtml(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
