package com.example

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.backup.BackupInspectOutcome
import com.example.backup.BackupJsonCodec
import com.example.backup.DriveBackupManager
import com.example.backup.RestoreMode
import com.example.data.ExportDataKind
import com.example.data.IndonesianTerbilang
import com.example.data.KasCategory
import com.example.data.KasDataExporter
import com.example.data.KasDatabase
import com.example.data.KasPdfExporter
import com.example.data.KasReceiptExporter
import com.example.data.KasRepository
import com.example.data.PdfSignatureData
import com.example.data.RepoActionResult
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.data.VisualRecapPosterGenerator
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.GuardianPhoneHelper
import com.example.reminder.KasReminderManager
import com.example.reminder.KasReminderScheduler
import com.example.reminder.UnpaidSummary
import com.example.reminder.YearMonthKey
import com.example.ui.KasSummary
import com.example.ui.KasViewModel
import com.example.update.ReleaseUpdateChecker
import com.example.update.UpdateCheckOutcome
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    qualifiers = RobolectricDeviceQualifiers.Pixel8,
    sdk = [36],
    shadows = [ShadowPdfDocument::class, ShadowPdfDocumentPage::class]
)
class V240FeaturesTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        KasDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    private lateinit var context: Context

    @Before
    fun setup() {
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(DriveBackupManager.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "pre_migration").deleteRecursively()
        File(context.filesDir, "pre_restore").deleteRecursively()
        File(context.filesDir, "backups").deleteRecursively()
        File(context.filesDir, "receipts").deleteRecursively()
        File(context.cacheDir, "receipts_export").deleteRecursively()
        File(context.cacheDir, "exports").deleteRecursively()
        KasDatabase.resetInstance()
    }

    @After
    fun tearDown() {
        TestLifecycleHelper.drainAndResetAll()
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
    }

    private fun buildInMemoryDb(): KasDatabase {
        return Room.inMemoryDatabaseBuilder(context, KasDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    private fun ymMillis(year: Int, month0: Int, day: Int, hour: Int = 12): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month0, day, hour, 0, 0)
        }.timeInMillis
    }

    @Test
    fun terbilang_handlesAllRequiredIndonesianEdgeCasesUpToBillions() {
        assertEquals("nol", IndonesianTerbilang.toWords(0L))
        assertEquals("seratus", IndonesianTerbilang.toWords(100L))
        assertEquals("seribu", IndonesianTerbilang.toWords(1_000L))

        val teens = mapOf(
            11L to "sebelas",
            12L to "dua belas",
            13L to "tiga belas",
            14L to "empat belas",
            15L to "lima belas",
            16L to "enam belas",
            17L to "tujuh belas",
            18L to "delapan belas",
            19L to "sembilan belas"
        )
        teens.forEach { (num, expected) ->
            assertEquals("Nominal $num", expected, IndonesianTerbilang.toWords(num))
        }

        assertEquals("seratus satu ribu", IndonesianTerbilang.toWords(101_000L))
        assertEquals("satu juta seratus ribu", IndonesianTerbilang.toWords(1_100_000L))
        assertEquals("dua juta lima ratus ribu", IndonesianTerbilang.toWords(2_500_000L))
        assertEquals("satu miliar dua ratus lima puluh juta", IndonesianTerbilang.toWords(1_250_000_000L))
        assertEquals(
            "dua belas miliar tiga ratus empat puluh lima juta enam ratus tujuh puluh delapan ribu sembilan ratus",
            IndonesianTerbilang.toWords(12_345_678_900L)
        )
        assertEquals("Seribu rupiah", IndonesianTerbilang.toRupiahTerbilang(1_000L))
        assertEquals("Dua juta lima ratus ribu rupiah", IndonesianTerbilang.toRupiahTerbilang(2_500_000L))
    }

    @Test
    fun receiptNumberingAndExport_sequentialUniqueImmutableOnEditAndGeneratesPngPdfA5() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            val date2026A = ymMillis(2026, Calendar.MARCH, 5)
            val date2026B = ymMillis(2026, Calendar.APRIL, 12)
            val date2025 = ymMillis(2025, Calendar.DECEMBER, 20)

            val tx1Id = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Kas M1",
                    amount = 20_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = date2026A,
                    personName = "Andi"
                )
            ) as RepoActionResult.Success).data

            val tx2Id = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Kas M2",
                    amount = 25_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = date2026B,
                    personName = "Budi"
                )
            ) as RepoActionResult.Success).data

            val tx2025Id = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Akhir Tahun",
                    amount = 15_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = date2025,
                    personName = "Citra"
                )
            ) as RepoActionResult.Success).data

            val expId = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PENGELUARAN.name,
                    title = "Beli Spidol",
                    amount = 12_000L,
                    category = KasCategory.ATK_KELAS.name,
                    dateMillis = date2026A
                )
            ) as RepoActionResult.Success).data

            val issued1 = (repo.issueReceiptNumberSafely(tx1Id) as RepoActionResult.Success).data
            val issued2 = (repo.issueReceiptNumberSafely(tx2Id) as RepoActionResult.Success).data
            val issued2025 = (repo.issueReceiptNumberSafely(tx2025Id) as RepoActionResult.Success).data

            assertEquals("KK/2026/0001", issued1.receiptNumber)
            assertEquals("KK/2026/0002", issued2.receiptNumber)
            assertEquals("KK/2025/0001", issued2025.receiptNumber)

            // Expense cannot be issued a receipt
            val expAttempt = repo.issueReceiptNumberSafely(expId)
            assertTrue(expAttempt is RepoActionResult.Error)

            // Re-issuing returns the exact same receipt number
            val reissued1 = (repo.issueReceiptNumberSafely(tx1Id) as RepoActionResult.Success).data
            assertEquals("KK/2026/0001", reissued1.receiptNumber)

            // Editing the transaction keeps the issued receiptNumber intact (even if caller passes blank)
            val editRes = repo.updateTransactionSafely(
                issued1.copy(amount = 30_000L, notes = "Koreksi nominal", receiptNumber = "")
            )
            assertTrue(editRes is RepoActionResult.Success)
            val afterEdit = db.transactionDao().getTransactionById(tx1Id)!!
            assertEquals(30_000L, afterEdit.amount)
            assertEquals("KK/2026/0001", afterEdit.receiptNumber)

            // Export PNG and A5 PDF without errors
            val pngFile = KasReceiptExporter.exportReceiptPngToCache(
                context = context,
                transaction = afterEdit,
                classNameLabel = "XI IPA 2",
                signatures = PdfSignatureData(treasurerName = "Sari")
            )
            assertTrue(pngFile.exists() && pngFile.length() > 500L)

            val pdfFile = KasReceiptExporter.exportReceiptPdfToCache(
                context = context,
                transaction = afterEdit,
                classNameLabel = "XI IPA 2",
                signatures = PdfSignatureData(treasurerName = "Sari")
            )
            assertTrue(pdfFile.exists() && pdfFile.length() > 20L)
            assertTrue(pdfFile.readText(StandardCharsets.US_ASCII).startsWith("%PDF-1.4"))
        } finally {
            db.close()
        }
    }

    @Test
    fun guardianWaNumber_normalizesValidatesAndIsStrictlyExcludedFromAllExportsAndReports() = runBlocking {
        // Normalization & validation unit checks
        assertEquals("6281234567890", GuardianPhoneHelper.normalizeWaNumber("0812-3456 7890"))
        assertEquals("6281234567890", GuardianPhoneHelper.normalizeWaNumber("+62 (812) 3456-7890"))
        assertEquals("6281234567890", GuardianPhoneHelper.normalizeWaNumber("0062 812 3456 7890"))
        assertEquals("6281234567890", GuardianPhoneHelper.normalizeWaNumber("81234567890"))
        assertNull(GuardianPhoneHelper.normalizeWaNumber("0812")) // too short
        assertNull(GuardianPhoneHelper.normalizeWaNumber("abc1234567"))
        assertNotNull(GuardianPhoneHelper.validateWaInput("0812"))
        assertNull(GuardianPhoneHelper.validateWaInput("081234567890"))

        val waMsg = GuardianPhoneHelper.formatPersonalBillMessage(
            template = "Wali {nama} mgg {minggu} tagihan {nominal} total {total_tunggakan}",
            studentName = "Andi",
            weekLabel = "M2",
            weekNominalFormatted = "Rp 5.000",
            totalArrearsFormatted = "Rp 15.000"
        )
        assertEquals("Wali Andi mgg M2 tagihan Rp 5.000 total Rp 15.000", waMsg)
        val waUrl = GuardianPhoneHelper.buildWaUrl("6281234567890", waMsg)
        assertTrue(waUrl.startsWith("https://wa.me/6281234567890?text="))
        assertTrue(waUrl.contains("Wali%20Andi"))

        // Privacy test: store a distinct secret guardian WA number and assert it NEVER leaks into any export/report
        val secretRaw = "081299887766"
        val secret62 = "6281299887766"
        val secretTail = "81299887766"

        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            val saveContact = repo.upsertMemberContactSafely("Andi", secretRaw)
            assertTrue(saveContact is RepoActionResult.Success)
            assertEquals(secret62, db.memberContactDao().getContactByKey("andi")?.guardianWaNumber)

            val month = YearMonthKey(2026, Calendar.MARCH)
            val txDate = month.timestampForWeek(1)
            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Mingguan M1 - Andi",
                    amount = 5_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = txDate,
                    personName = "Andi"
                )
            )
            val allTx = db.transactionDao().getAllTransactionsSync()
            val matrixSummary = DuesMatrixCalculator.calculate(
                roster = listOf("Andi", "Budi"),
                transactions = allTx,
                monthlyTargetAmount = 20_000L,
                activeMonth = month,
                referenceCurrentMonth = month
            )

            // 1. Check CSV exports for all 3 ExportDataKind values
            val allRowsList = listOf(
                ExportDataKind.TRANSACTIONS to KasDataExporter.buildTransactionsRows(allTx),
                ExportDataKind.MEMBERS_DUES to KasDataExporter.buildMemberDuesRows(matrixSummary),
                ExportDataKind.DUES_MATRIX to KasDataExporter.buildDuesMatrixRows(matrixSummary)
            )
            allRowsList.forEach { (kind, rows) ->
                val csvStr = String(KasDataExporter.encodeCsvBytes(rows), StandardCharsets.UTF_8)
                assertFalse("$kind CSV leaked raw WA", csvStr.contains(secretRaw))
                assertFalse("$kind CSV leaked normalized WA", csvStr.contains(secret62))
                assertFalse("$kind CSV leaked WA tail", csvStr.contains(secretTail))

                val xlsxBytes = KasDataExporter.encodeXlsxBytes(kind.label, rows)
                val xmlTexts = readAllZipEntriesAsUtf8(xlsxBytes).values.joinToString("\n")
                assertFalse("$kind XLSX leaked raw WA", xmlTexts.contains(secretRaw))
                assertFalse("$kind XLSX leaked normalized WA", xmlTexts.contains(secret62))
                assertFalse("$kind XLSX leaked WA tail", xmlTexts.contains(secretTail))
            }

            // 2. Check PDF report bytes
            val pdfOut = ByteArrayOutputStream()
            KasPdfExporter.writePdfToOutputStream(
                outputStream = pdfOut,
                summary = KasSummary(totalIncome = 5_000L, totalExpense = 0L, balance = 5_000L, totalCount = 1),
                transactions = allTx,
                paidPayers = listOf(KasViewModel.PaidPayerSummary("Andi", 5_000L, 1)),
                unpaidMembers = listOf("Budi"),
                periodLabel = "Maret 2026"
            )
            val pdfStr = pdfOut.toString(StandardCharsets.UTF_8.name())
            assertFalse(pdfStr.contains(secretRaw))
            assertFalse(pdfStr.contains(secret62))
            assertFalse(pdfStr.contains(secretTail))

            // 3. Check Visual Recap PNG poster output
            val posterBitmap = VisualRecapPosterGenerator.generatePosterBitmap(
                summary = KasSummary(totalIncome = 5_000L, totalExpense = 0L, balance = 5_000L, totalCount = 1),
                unpaidSummary = UnpaidSummary(
                    monthLabel = "Maret 2026",
                    totalRosterCount = 2,
                    paidMembers = listOf("Andi"),
                    unpaidMembers = listOf("Budi")
                )
            )
            assertEquals(1080, posterBitmap.width)
            assertEquals(1350, posterBitmap.height)
            posterBitmap.recycle()

            // 4. Check shareable text report (uses ViewModel formatter logic without any MemberContactDao access)
            val vm = TestLifecycleHelper.track(KasViewModel(ApplicationProvider.getApplicationContext<android.app.Application>()))
            val reportText = vm.generateReportText()
            assertFalse(reportText.contains(secretRaw))
            assertFalse(reportText.contains(secret62))
            assertFalse(reportText.contains(secretTail))
        } finally {
            db.close()
        }
    }

    @Test
    fun dataExporter_csvHasUtf8BomSemicolonAndFormulaSanitization_andXlsxZipIsValid() {
        val rows = listOf(
            listOf("No", "Judul", "Nominal"),
            listOf("1", "=HYPERLINK(\"http://evil\")", "50000"),
            listOf("2", "+CMD|' /C calc'!A0", "25000"),
            listOf("3", "-SUM(A1:A2)", "10000"),
            listOf("4", "@IMPORTXML", "5000")
        )
        val csvBytes = KasDataExporter.encodeCsvBytes(rows)
        // UTF-8 BOM check: EF BB BF
        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), csvBytes.copyOfRange(0, 3))
        val csvText = String(csvBytes.copyOfRange(3, csvBytes.size), StandardCharsets.UTF_8)
        assertTrue(csvText.contains("No;Judul;Nominal"))
        assertTrue(csvText.contains("'=HYPERLINK"))
        assertTrue(csvText.contains("'+CMD"))
        assertTrue(csvText.contains("'-SUM"))
        assertTrue(csvText.contains("'@IMPORTXML"))

        val xlsxBytes = KasDataExporter.encodeXlsxBytes("Transaksi/2026", rows)
        val entries = readAllZipEntriesAsUtf8(xlsxBytes)
        val expectedEntries = setOf(
            "[Content_Types].xml",
            "_rels/.rels",
            "xl/_rels/workbook.xml.rels",
            "xl/workbook.xml",
            "xl/styles.xml",
            "xl/worksheets/sheet1.xml"
        )
        assertEquals(expectedEntries, entries.keys)
        val sheetXml = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheetXml.contains("<v>50000</v>"))
        assertTrue(sheetXml.contains("&apos;=HYPERLINK") || sheetXml.contains("'=HYPERLINK"))
    }

    @Test
    fun migrationV4ToV5_preservesExistingDataAndBackupRestoreIsBackwardCompatible() = runBlocking {
        val dbName = "migration_v4_to_v5_${System.currentTimeMillis()}.db"
        val dbV4: SupportSQLiteDatabase = migrationHelper.createDatabase(dbName, 4)
        dbV4.execSQL(
            "INSERT INTO transactions (id, uuid, type, title, amount, category, dateMillis, personName, notes, receiptUri, deletedAt) " +
                "VALUES (1, 'tx-v4-uuid-1', 'PEMASUKAN', 'Iuran v4', 20000, 'IURAN_MINGGUAN', 1760000000000, 'Andi', 'Catatan v4', '', NULL)"
        )
        dbV4.execSQL(
            "INSERT INTO goals (id, uuid, title, targetAmount, currentAmount, iconKey, categoryLabel, targetDateMillis, createdAtMillis, notes, isCompleted) " +
                "VALUES (1, 'goal-v4-uuid-1', 'Lomba', 500000, 100000, 'star', 'Kegiatan', NULL, 1760000000000, '', 0)"
        )
        dbV4.execSQL(
            "INSERT INTO audit_log (id, uuid, timestampMillis, entityType, entityUuid, action, summary, beforeJson, afterJson, reason) " +
                "VALUES (1, 'audit-v4-uuid-1', 1760000000000, 'TRANSAKSI', 'tx-v4-uuid-1', 'BUAT', 'Catat v4', '', '{}', '')"
        )
        dbV4.close()

        val migratedDb = migrationHelper.runMigrationsAndValidate(
            dbName,
            5,
            true,
            KasDatabase.MIGRATION_4_5
        )
        migratedDb.query("SELECT title, receiptNumber FROM transactions WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Iuran v4", c.getString(0))
            assertEquals("", c.getString(1))
        }
        migratedDb.execSQL("INSERT INTO receipt_sequences (year, lastNumber) VALUES (2026, 3)")
        migratedDb.execSQL(
            "INSERT INTO member_contacts (studentKey, studentName, guardianWaNumber, lastBilledDayKey, updatedAtMillis, uuid) " +
                "VALUES ('andi', 'Andi', '6281234567890', '2026-03-01', 1760000000000, 'contact-uuid-1')"
        )
        migratedDb.close()

        // Test v2.4.0 ZIP backup round-trip and backward compatibility with v2.3.0 JSON backup
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            KasReminderManager.saveStudentRoster(context, listOf("Andi"))
            val txId = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Maret v24",
                    amount = 20_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 5),
                    personName = "Andi"
                )
            ) as RepoActionResult.Success).data
            repo.issueReceiptNumberSafely(txId)
            repo.upsertMemberContactSafely("Andi", "081234567890")

            val (zipBytes, _) = DriveBackupManager.createLocalZipBackup(
                context = context,
                password = null,
                saveToArchive = false,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            ).getOrThrow()

            db.clearAllTables()
            val inspected = DriveBackupManager.inspectBackupBytes(
                context = context,
                rawBytes = zipBytes,
                sourceLabel = "v24.zip",
                password = null,
                dao = db.transactionDao(),
                goalDao = db.goalDao()
            ) as BackupInspectOutcome.Ready

            assertEquals(1, inspected.data.payload.receiptSequences.size)
            assertEquals(1, inspected.data.payload.memberContacts.size)
            assertEquals("KK/2026/0001", inspected.data.payload.transactions.first().receiptNumber)

            DriveBackupManager.executeInspectedRestore(
                context = context,
                inspected = inspected.data,
                mode = RestoreMode.REPLACE_ALL,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            )
            assertEquals("KK/2026/0001", db.transactionDao().getAllTransactionsSync().first().receiptNumber)
            assertEquals(1, db.receiptSequenceDao().getSequenceForYear(2026)?.lastNumber)
            assertEquals("6281234567890", db.memberContactDao().getContactByKey("andi")?.guardianWaNumber)

            // Backward compatibility: import v2.3.0 JSON (schemaVersion = 3, no receiptSequences/memberContacts)
            val v23Json = """
                {
                  "schemaVersion": 3,
                  "dbSchemaVersion": 4,
                  "exportedAtMillis": ${ymMillis(2026, Calendar.MARCH, 20)},
                  "transactions": [
                    {
                      "uuid": "legacy-230-uuid-1",
                      "type": "PEMASUKAN",
                      "title": "Iuran Legacy v2.3",
                      "amount": 10000,
                      "category": "IURAN_BULANAN",
                      "dateMillis": ${ymMillis(2026, Calendar.MARCH, 20)},
                      "personName": "Budi",
                      "notes": "Dari v2.3.0"
                    }
                  ],
                  "studentRoster": ["Andi", "Budi"]
                }
            """.trimIndent()
            val mergeRes = DriveBackupManager.restoreFromLocalJson(
                context = context,
                rawJson = v23Json,
                mode = RestoreMode.MERGE_MISSING,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            )
            assertTrue(mergeRes.isSuccess)
            assertEquals(2, db.transactionDao().getAllTransactionsSync().size)
            assertTrue(BackupJsonCodec.decodePayload(v23Json).receiptSequences.isEmpty())
            assertTrue(BackupJsonCodec.decodePayload(v23Json).memberContacts.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun schedulerAndOemCheck_calculatesNextDelayAccuratelyAndDetectsBatteryAggressiveOems() {
        // Friday 2026-03-06 10:00 -> target Friday 14:00 (same day, +4 hours)
        val fridayMorning = ymMillis(2026, Calendar.MARCH, 6, hour = 10)
        val delaySameDay = KasReminderScheduler.computeNextDelayMillis(
            nowMillis = fridayMorning,
            daysOfWeek = listOf(Calendar.FRIDAY),
            hour = 14,
            minute = 0
        )
        assertEquals(4 * 3_600_000L, delaySameDay)

        // Friday 2026-03-06 15:00 -> past 14:00 cutoff -> rolls over 7 days - 1 hour = 167 hours
        val fridayAfternoon = ymMillis(2026, Calendar.MARCH, 6, hour = 15)
        val delayNextWeek = KasReminderScheduler.computeNextDelayMillis(
            nowMillis = fridayAfternoon,
            daysOfWeek = listOf(Calendar.FRIDAY),
            hour = 14,
            minute = 0
        )
        assertEquals(167 * 3_600_000L, delayNextWeek)

        // Multi-day [Monday, Friday] from Friday 15:00 -> hits Monday (3 days - 1 hour = 71 hours)
        val delayMultiDay = KasReminderScheduler.computeNextDelayMillis(
            nowMillis = fridayAfternoon,
            daysOfWeek = listOf(Calendar.MONDAY, Calendar.FRIDAY),
            hour = 14,
            minute = 0
        )
        assertEquals(71 * 3_600_000L, delayMultiDay)

        assertTrue(KasReminderScheduler.isBatteryAggressiveOem("vivo", "vivo"))
        assertTrue(KasReminderScheduler.isBatteryAggressiveOem("OPPO", "OPPO"))
        assertTrue(KasReminderScheduler.isBatteryAggressiveOem("Xiaomi", "Redmi"))
        assertTrue(KasReminderScheduler.isBatteryAggressiveOem("POCO", "POCO"))
        assertTrue(KasReminderScheduler.isBatteryAggressiveOem("realme", "realme"))
        assertFalse(KasReminderScheduler.isBatteryAggressiveOem("Google", "Pixel"))
    }

    @Test
    fun releaseUpdateChecker_parsesVersionsAndHandlesEmptyRepoSafely() = runBlocking {
        assertTrue(ReleaseUpdateChecker.isNewerVersion("v2.4.1", "2.4.0"))
        assertTrue(ReleaseUpdateChecker.isNewerVersion("2.5.0", "2.4.0"))
        assertFalse(ReleaseUpdateChecker.isNewerVersion("v2.4.0", "2.4.0"))
        assertFalse(ReleaseUpdateChecker.isNewerVersion("v2.3.9", "2.4.0"))

        val parsed = ReleaseUpdateChecker.parseGitHubReleaseJson(
            """
            {
              "tag_name": "v2.5.0",
              "name": "Kas Kelas v2.5.0",
              "body": "Perbaikan performa dan ekspor.",
              "html_url": "https://github.com/contoh/kas-kelas/releases/tag/v2.5.0"
            }
            """.trimIndent()
        )
        assertNotNull(parsed)
        assertEquals("2.5.0", parsed?.versionName)
        assertEquals("Kas Kelas v2.5.0", parsed?.releaseName)

        val unconfiguredOutcome = ReleaseUpdateChecker.checkForUpdates(
            currentVersionName = "2.4.0",
            repoSlug = ""
        )
        assertTrue(unconfiguredOutcome is UpdateCheckOutcome.RepoNotConfigured)
    }

    private fun readAllZipEntriesAsUtf8(zipBytes: ByteArray): Map<String, String> {
        val result = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                result[entry.name] = zis.readBytes().toString(StandardCharsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return result
    }
}
