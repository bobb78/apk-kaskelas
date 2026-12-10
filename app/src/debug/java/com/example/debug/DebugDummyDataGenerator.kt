package com.example.debug

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.room.withTransaction
import com.example.backup.BackupInspectOutcome
import com.example.backup.DriveBackupManager
import com.example.backup.KasZipBackupEngine
import com.example.data.ClassSettingsEntity
import com.example.data.KasCategory
import com.example.data.KasDatabase
import com.example.data.KasDomainCalculator
import com.example.data.KasPdfExporter
import com.example.data.KelasEntity
import com.example.data.MemberEntity
import com.example.data.ReceiptImageStorage
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Random
import java.util.UUID

data class LoadBenchmarkReport(
    val transactionCount: Int,
    val memberCount: Int,
    val photoCount: Int,
    val dbOpenAndQueryMs: Long,
    val historyGroupMs: Long,
    val pdfExportMs: Long,
    val pdfSizeBytes: Long,
    val zipBackupMs: Long,
    val zipSizeBytes: Long,
    val zipRestoreInspectMs: Long,
    val peakUsedHeapMb: Long,
    val afterUsedHeapMb: Long
)

/**
 * Generator dataset beban tinggi KHUSUS BUILD DEBUG (tidak pernah ikut ke APK release).
 * Digunakan untuk benchmark: 5.000 transaksi, 60 anggota, 500 foto nota JPEG.
 */
object DebugDummyDataGenerator {

    suspend fun populateDataset(
        context: Context,
        db: KasDatabase,
        seed: Long = 20260301L,
        memberCount: Int = 60,
        transactionCount: Int = 5_000,
        photoCount: Int = 500,
        clearExisting: Boolean = true
    ): Long {
        val random = Random(seed)
        val receiptsDir = ReceiptImageStorage.getReceiptsDirectory(context)
        if (clearExisting) {
            receiptsDir.listFiles()?.forEach { it.delete() }
        }

        // Buat template bitmap 96x96 RGB_565 agar pembuatan 500 JPEG cepat & deterministik
        val sampleBmp = Bitmap.createBitmap(96, 96, Bitmap.Config.RGB_565)
        val bmpCanvas = Canvas(sampleBmp)
        val paint = Paint().apply {
            color = Color.rgb(30, 64, 175)
            textSize = 14f
            isAntiAlias = true
        }
        bmpCanvas.drawColor(Color.rgb(245, 248, 255))
        bmpCanvas.drawText("NOTA UJI", 12f, 48f, paint)

        val generatedReceiptPaths = ArrayList<String>(photoCount)
        try {
            for (i in 0 until photoCount) {
                val outFile = File(receiptsDir, "bench_receipt_${seed}_$i.jpg")
                FileOutputStream(outFile).use { fos ->
                    sampleBmp.compress(Bitmap.CompressFormat.JPEG, 70, fos)
                }
                generatedReceiptPaths.add(outFile.absolutePath)
            }
        } finally {
            if (!sampleBmp.isRecycled) sampleBmp.recycle()
        }

        val now = 1_772_323_200_000L // Base stabil 2026-03-01 UTC
        val spanMillis = 300L * 24L * 60L * 60L * 1000L

        val classId = db.withTransaction {
            if (clearExisting) {
                db.clearAllTables()
            }
            val existingClasses = db.kelasDao().getAllClassesSync()
            val targetClassId = if (existingClasses.isNotEmpty()) {
                existingClasses.first().id
            } else {
                db.kelasDao().insertClass(
                    KelasEntity(
                        id = 1L,
                        uuid = UUID(seed, 1L).toString(),
                        nama = "XII IPA Uji Beban",
                        tahunAjaran = "2025/2026",
                        saldoAwal = 250_000L
                    )
                )
            }
            db.classSettingsDao().upsertSettings(
                ClassSettingsEntity(
                    uuid = UUID(seed, 2L).toString(),
                    kelasId = targetClassId,
                    namaSekolah = "SMA Uji Performa",
                    monthlyTargetAmount = 20_000L
                )
            )

            val memberList = ArrayList<MemberEntity>(memberCount)
            for (m in 1..memberCount) {
                val name = "Siswa Uji %02d".format(m)
                memberList.add(
                    MemberEntity(
                        uuid = UUID(seed, 1000L + m).toString(),
                        kelasId = targetClassId,
                        studentKey = name.lowercase(),
                        studentName = name,
                        isActive = true,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
            }
            db.memberDao().upsertMembers(memberList)

            val incomeCats = KasCategory.entriesFor(TransactionType.PEMASUKAN)
            val expenseCats = KasCategory.entriesFor(TransactionType.PENGELUARAN)
            val txBatch = ArrayList<TransactionEntity>(500)

            for (i in 0 until transactionCount) {
                val isIncome = random.nextInt(10) < 7 // ~70% pemasukan
                val type = if (isIncome) TransactionType.PEMASUKAN else TransactionType.PENGELUARAN
                val cats = if (isIncome) incomeCats else expenseCats
                val cat = cats[random.nextInt(cats.size)]
                val amount = ((random.nextInt(40) + 1) * 5_000L)
                val studentIdx = random.nextInt(memberCount) + 1
                val person = if (isIncome) "Siswa Uji %02d".format(studentIdx) else "Bendahara"
                val dateOffset = (random.nextDouble() * spanMillis.toDouble()).toLong()
                val receiptPath = if (i < photoCount) generatedReceiptPaths[i] else ""

                txBatch.add(
                    TransactionEntity(
                        type = type.name,
                        title = "${cat.displayName} #${i + 1}",
                        amount = amount,
                        category = cat.name,
                        dateMillis = now - dateOffset,
                        personName = person,
                        notes = "Catatan beban #${i + 1}",
                        receiptUri = receiptPath,
                        uuid = UUID(seed, 100_000L + i).toString(),
                        deletedAt = null,
                        receiptNumber = "",
                        kelasId = targetClassId
                    )
                )
                if (txBatch.size >= 500) {
                    db.transactionDao().insertTransactions(txBatch)
                    txBatch.clear()
                }
            }
            if (txBatch.isNotEmpty()) {
                db.transactionDao().insertTransactions(txBatch)
            }
            targetClassId
        }
        return classId
    }

    suspend fun runBenchmarks(
        context: Context,
        db: KasDatabase,
        seed: Long = 20260301L
    ): LoadBenchmarkReport {
        val targetClassId = populateDataset(
            context = context,
            db = db,
            seed = seed,
            memberCount = 60,
            transactionCount = 5_000,
            photoCount = 500,
            clearExisting = true
        )

        val runtime = Runtime.getRuntime()
        fun usedHeapBytes(): Long = runtime.totalMemory() - runtime.freeMemory()
        var peakHeap = usedHeapBytes()
        fun sampleHeap() {
            val u = usedHeapBytes()
            if (u > peakHeap) peakHeap = u
        }

        // 1. Buka & query 5.000 transaksi + summary domain
        val t0 = System.nanoTime()
        val activeClass = db.kelasDao().getClassById(targetClassId) ?: KelasEntity(id = targetClassId)
        val txs = db.transactionDao().getAllTransactionsForClassSync(targetClassId)
        val members = db.memberDao().getActiveMembersForClassSync(targetClassId).map { it.studentName }
        val summary = KasDomainCalculator.computeSummary(
            transactions = txs,
            openingSaldo = activeClass.saldoAwal,
            kelasIdFilter = targetClassId
        )
        val dbOpenAndQueryMs = (System.nanoTime() - t0) / 1_000_000L
        sampleHeap()

        // 2. Pengelompokan Riwayat + statistik
        val t1 = System.nanoTime()
        val cal = Calendar.getInstance()
        val groupedByDay = LinkedHashMap<Int, MutableList<TransactionEntity>>(366)
        for (tx in txs) {
            cal.timeInMillis = tx.dateMillis
            val key = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
            groupedByDay.getOrPut(key) { mutableListOf() }.add(tx)
        }
        val paidPayers = KasDomainCalculator.computePaidPayers(txs, kelasIdFilter = targetClassId)
        val historyGroupMs = (System.nanoTime() - t1) / 1_000_000L
        sampleHeap()

        // 3. Ekspor PDF 5.000 transaksi + 500 foto nota
        val t2 = System.nanoTime()
        val pdfFile = KasPdfExporter.exportToCacheFile(
            context = context,
            summary = summary,
            transactions = txs,
            paidPayers = paidPayers,
            unpaidMembers = members.filter { m -> paidPayers.none { it.name == m } },
            periodLabel = "Benchmark Beban 5.000 Transaksi",
            classTitle = activeClass.displayTitle,
            schoolName = "SMA Uji Performa",
            openingSaldo = activeClass.saldoAwal
        )
        val pdfExportMs = (System.nanoTime() - t2) / 1_000_000L
        val pdfSize = pdfFile.length()
        pdfFile.delete()
        sampleHeap()

        // 4. Backup .zip streaming (5.000 tx + 500 foto)
        val t3 = System.nanoTime()
        val backupPair = DriveBackupManager.createLocalZipBackupFile(
            context = context,
            password = null,
            saveToArchive = false,
            dao = db.transactionDao(),
            goalDao = db.goalDao(),
            database = db
        ).getOrThrow()
        val zipBackupMs = (System.nanoTime() - t3) / 1_000_000L
        val zipFile = backupPair.first
        val zipSize = zipFile.length()
        sampleHeap()

        // 5. Inspect & verifikasi checksum .zip untuk restore
        val t4 = System.nanoTime()
        val outcome = KasZipBackupEngine.inspectBackupFile(
            context = context,
            backupFile = zipFile,
            sourceLabel = "Benchmark ZIP",
            dao = db.transactionDao(),
            goalDao = db.goalDao(),
            database = db
        )
        val zipRestoreInspectMs = (System.nanoTime() - t4) / 1_000_000L
        if (outcome is BackupInspectOutcome.Ready) {
            outcome.data.cleanupStaging()
        }
        zipFile.delete()
        sampleHeap()

        val afterHeap = usedHeapBytes()
        return LoadBenchmarkReport(
            transactionCount = txs.size,
            memberCount = members.size,
            photoCount = txs.count { it.hasReceipt },
            dbOpenAndQueryMs = dbOpenAndQueryMs,
            historyGroupMs = historyGroupMs,
            pdfExportMs = pdfExportMs,
            pdfSizeBytes = pdfSize,
            zipBackupMs = zipBackupMs,
            zipSizeBytes = zipSize,
            zipRestoreInspectMs = zipRestoreInspectMs,
            peakUsedHeapMb = peakHeap / (1024L * 1024L),
            afterUsedHeapMb = afterHeap / (1024L * 1024L)
        )
    }
}
