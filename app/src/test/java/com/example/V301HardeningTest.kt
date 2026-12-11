package com.example

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.backup.BackupInspectOutcome
import com.example.backup.BackupUiState
import com.example.backup.DriveBackupManager
import com.example.backup.DriveBackupSettings
import com.example.backup.KasZipBackupEngine
import com.example.data.FileSafetyUtils
import com.example.data.GoalEntity
import com.example.data.KasCategory
import com.example.data.KasDataExporter
import com.example.data.KasDatabase
import com.example.data.KasDomainCalculator
import com.example.data.KasPdfExporter
import com.example.data.KasReadOnlyHtmlReportExporter
import com.example.data.KasReceiptExporter
import com.example.data.KelasEntity
import com.example.data.PdfSignatureData
import com.example.data.ReceiptImageStorage
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.data.VisualRecapPosterGenerator
import com.example.data.formatRupiah
import com.example.data.formatRupiahCompact
import com.example.debug.DebugDummyDataGenerator
import com.example.diagnostics.LocalDiagnosticsLogger
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.UnpaidSummary
import com.example.reminder.YearMonthKey
import com.example.ui.FilterType
import com.example.ui.KasBackupContent
import com.example.ui.KasViewModel
import com.example.ui.components.AddTransactionScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.widget.KasWidgetDataLoader
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Calendar
import java.util.Locale
import java.util.Random
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    qualifiers = RobolectricDeviceQualifiers.Pixel8,
    sdk = [36],
    shadows = [ShadowPdfDocument::class, ShadowPdfDocumentPage::class]
)
class V301HardeningTest {

    @get:Rule
    val composeTestRule = createComposeRule()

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
        LocalDiagnosticsLogger.clear(context)
        context.getSharedPreferences(DriveBackupManager.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "pre_migration").deleteRecursively()
        File(context.filesDir, "pre_restore").deleteRecursively()
        File(context.filesDir, "backups").deleteRecursively()
        File(context.filesDir, "receipts").deleteRecursively()
        File(context.cacheDir, "exports").deleteRecursively()
        KasDatabase.resetInstance()
    }

    @After
    fun tearDown() {
        TestLifecycleHelper.drainAndResetAll()
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
    }

    private fun readXmlResourceEntries(resId: Int): List<Pair<String, Map<String, String>>> {
        val parser: XmlResourceParser = context.resources.getXml(resId)
        val entries = mutableListOf<Pair<String, Map<String, String>>>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val attrs = linkedMapOf<String, String>()
                for (i in 0 until parser.attributeCount) {
                    attrs[parser.getAttributeName(i)] = parser.getAttributeValue(i)
                }
                entries.add(parser.name to attrs)
            }
            event = parser.next()
        }
        return entries
    }

    @Test
    fun securityConfig_manifestFlagsExportedPathsAndAutoBackupExclusion_areHardened() {
        val appInfo = context.applicationInfo
        assertEquals(
            "allowBackup harus false agar tidak terjadi crash loop lintas versi skema Room",
            0,
            appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )
        assertEquals(
            "usesCleartextTraffic harus false",
            0,
            appInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC
        )

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_ACTIVITIES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_SERVICES or
                PackageManager.GET_PROVIDERS
        )
        val exportedAppActivities = pkgInfo.activities.orEmpty()
            .filter {
                it.packageName == context.packageName &&
                    it.exported &&
                    it.name.startsWith("com.example.")
            }
            .map { it.name }
        assertEquals(listOf("com.example.MainActivity"), exportedAppActivities)

        val bootReceiver = pkgInfo.receivers.orEmpty().firstOrNull { it.name.endsWith("BootRescheduleReceiver") }
        assertTrue(bootReceiver != null && !bootReceiver.exported)

        val fileProvider = pkgInfo.providers.orEmpty().firstOrNull { it.authority?.endsWith(".fileprovider") == true }
        assertTrue(fileProvider != null && !fileProvider.exported)

        // file_paths.xml minimal: hanya exports/ & camera/ di cache-path, tanpa files-path/receipt_images
        val filePathsXml = readXmlResourceEntries(R.xml.file_paths)
        val cachePaths = filePathsXml.filter { it.first == "cache-path" }.mapNotNull { it.second["path"] }
        assertEquals(setOf("exports/", "camera/"), cachePaths.toSet())
        assertTrue(filePathsXml.none { it.first == "files-path" || it.second["path"]?.contains("receipt") == true })

        // backup_rules & data_extraction_rules mengecualikan database, file, dan sharedpref
        val backupXml = readXmlResourceEntries(R.xml.backup_rules)
        val backupExcludedDomains = backupXml.filter { it.first == "exclude" }.mapNotNull { it.second["domain"] }.toSet()
        assertTrue(backupExcludedDomains.containsAll(setOf("database", "file", "sharedpref")))

        val extractionXml = readXmlResourceEntries(R.xml.data_extraction_rules)
        val extractionExcluded = extractionXml.filter { it.first == "exclude" }.mapNotNull { it.second["domain"] }.toSet()
        assertTrue(extractionExcluded.containsAll(setOf("database", "file", "sharedpref")))
    }

    @Test
    fun roomMigration_v6ToV7_addsCompositeIndicesAndPreservesAllData() {
        val dbName = "migration_v6_to_v7_${System.currentTimeMillis()}.db"
        val dbV6: SupportSQLiteDatabase = migrationHelper.createDatabase(dbName, 6)

        dbV6.execSQL(
            """
            INSERT INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis)
            VALUES (1, 'kelas-v6-uuid-1', 'X IPA 1', '2025/2026', 150000, NULL, 1760000000000, 1760000000000)
            """.trimIndent()
        )
        dbV6.execSQL(
            """
            INSERT INTO transactions (id, type, title, amount, category, dateMillis, personName, notes, receiptUri, uuid, deletedAt, receiptNumber, kelasId)
            VALUES (100, 'PEMASUKAN', 'Iuran Uji v6', 50000, 'IURAN_MINGGUAN', 1765000000000, 'Siti', '', '', 'tx-v6-uuid-100', NULL, 'KK/2026/0001', 1)
            """.trimIndent()
        )
        dbV6.execSQL(
            """
            INSERT INTO audit_log (id, uuid, timestampMillis, entityType, entityUuid, action, summary, beforeJson, afterJson, reason, kelasId)
            VALUES (50, 'audit-v6-uuid-50', 1765000000000, 'TRANSAKSI', 'tx-v6-uuid-100', 'BUAT', 'Catat v6', '', '{}', '', 1)
            """.trimIndent()
        )
        dbV6.close()

        val dbV7 = migrationHelper.runMigrationsAndValidate(
            dbName,
            7,
            true,
            KasDatabase.MIGRATION_6_7
        )

        dbV7.query("SELECT title, amount, kelasId FROM transactions WHERE id = 100").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Iuran Uji v6", c.getString(0))
            assertEquals(50_000L, c.getLong(1))
            assertEquals(1L, c.getLong(2))
        }

        val idxNames = mutableSetOf<String>()
        dbV7.query("SELECT name FROM sqlite_master WHERE type = 'index'").use { c ->
            while (c.moveToNext()) {
                idxNames.add(c.getString(0))
            }
        }
        assertTrue(idxNames.contains("index_transactions_kelasId_deletedAt_dateMillis"))
        assertTrue(idxNames.contains("index_audit_log_kelasId_timestampMillis"))
        dbV7.close()
    }

    @Test
    fun domainCalculatorConsistency_fixedSeedRandomDataset_matchesAcrossAllOutputsAndUsesLongMath() {
        val random = Random(20260301L)
        val baseMillis = 1_769_904_000_000L // Feb 2026
        val students = listOf("Andi", "Budi", "Citra", "Dewi", "Eko")
        val classes = listOf(
            KelasEntity(id = 1L, uuid = "cls-1", nama = "X-A", tahunAjaran = "2025/2026", saldoAwal = 125_000L),
            KelasEntity(id = 2L, uuid = "cls-2", nama = "X-B", tahunAjaran = "2025/2026", saldoAwal = 75_000L)
        )

        val allTxs = (1..240).map { i ->
            val clsId = if (random.nextInt(4) == 0) 2L else 1L
            val isIncome = random.nextBoolean()
            val cat = if (isIncome) {
                KasCategory.entriesFor(TransactionType.PEMASUKAN).random(kotlin.random.Random(random.nextLong()))
            } else {
                KasCategory.entriesFor(TransactionType.PENGELUARAN).random(kotlin.random.Random(random.nextLong()))
            }
            val deleted = if (random.nextInt(12) == 0) baseMillis + 10_000L else null
            val dayShift = random.nextInt(45) * 24L * 60L * 60L * 1000L
            TransactionEntity(
                id = i.toLong(),
                type = if (isIncome) TransactionType.PEMASUKAN.name else TransactionType.PENGELUARAN.name,
                title = "Tx #$i",
                amount = (random.nextInt(30) + 1) * 2_500L,
                category = cat.name,
                dateMillis = baseMillis - dayShift,
                personName = if (isIncome) students[random.nextInt(students.size)] else "Bendahara",
                uuid = UUID(20260301L, i.toLong()).toString(),
                deletedAt = deleted,
                kelasId = clsId
            )
        }

        val openingCls1 = classes[0].saldoAwal
        val expectedCls1 = KasDomainCalculator.computeSummary(
            transactions = allTxs,
            openingSaldo = openingCls1,
            kelasIdFilter = 1L
        )
        val activeScopedCls1 = KasDomainCalculator.filterTransactions(allTxs, kelasIdFilter = 1L)
        val vm = TestLifecycleHelper.track(KasViewModel(ApplicationProvider.getApplicationContext()))
        val analytics = vm.computeAnalytics(activeScopedCls1, sum = expectedCls1, openingSaldo = openingCls1)
        val monthly = vm.computeMonthlyTrends(activeScopedCls1, openingSaldo = openingCls1)

        // Saldo akhir tren bulanan == saldo ringkasan domain
        assertEquals(expectedCls1.balance, monthly.last().endingBalance)
        assertEquals(expectedCls1.totalIncome, analytics.incomeCategoryStats.sumOf { it.totalAmount })
        assertEquals(expectedCls1.totalExpense, analytics.expenseCategoryStats.sumOf { it.totalAmount })

        // Ekspor PDF, Poster PNG, HTML Baca-Saja & CSV memakai hasil summary domain yang identik
        val pdfBytes = ByteArrayOutputStream().also { out ->
            KasPdfExporter.writePdfToOutputStream(
                outputStream = out,
                summary = expectedCls1,
                transactions = activeScopedCls1,
                paidPayers = KasDomainCalculator.computePaidPayers(activeScopedCls1),
                classTitle = classes[0].displayTitle,
                openingSaldo = openingCls1
            )
        }.toByteArray()
        assertEquals("%PDF-", String(pdfBytes, 0, 5, Charsets.US_ASCII))

        val htmlOut = KasReadOnlyHtmlReportExporter.exportToCacheFile(
            context = context,
            classTitle = classes[0].nama,
            tahunAjaran = classes[0].tahunAjaran,
            schoolName = "SMA Negeri 1",
            openingSaldo = openingCls1,
            isArchived = false,
            summary = expectedCls1,
            transactions = activeScopedCls1,
            paidPayers = KasDomainCalculator.computePaidPayers(activeScopedCls1),
            unpaidMembers = emptyList(),
            goals = emptyList(),
            matrixSummary = DuesMatrixCalculator.calculate(
                roster = students,
                transactions = activeScopedCls1,
                monthlyTargetAmount = 10_000L,
                activeMonth = YearMonthKey(2026, Calendar.FEBRUARY),
                referenceCurrentMonth = YearMonthKey(2026, Calendar.FEBRUARY)
            ),
            periodLabel = "Semua",
            treasurerName = "Bendahara",
            presidentName = "Ketua"
        )
        val htmlStr = htmlOut.readText()
        assertTrue(htmlStr.contains(formatRupiah(expectedCls1.balance)))
        assertTrue(htmlStr.contains(formatRupiah(expectedCls1.totalIncome)))
        assertTrue(htmlStr.contains(formatRupiah(expectedCls1.totalExpense)))

        val posterBmp = VisualRecapPosterGenerator.generatePosterBitmap(
            summary = expectedCls1,
            unpaidSummary = UnpaidSummary(
                monthLabel = "Februari 2026",
                totalRosterCount = students.size,
                paidMembers = listOf("Andi"),
                unpaidMembers = listOf("Budi")
            ),
            classNameLabel = classes[0].nama,
            openingSaldo = openingCls1
        )
        assertEquals(1080, posterBmp.width)
        posterBmp.recycle()

        val csvRows = KasDataExporter.buildTransactionsRows(activeScopedCls1)
        assertEquals(expectedCls1.totalCount + 1, csvRows.size)

        // Multi-kelas total == jumlah saldoAwal semua kelas + seluruh transaksi aktif
        val multiSummary = KasDomainCalculator.computeMultiClassSummary(allTxs, classes)
        val expectedCls2 = KasDomainCalculator.computeSummary(allTxs, openingSaldo = classes[1].saldoAwal, kelasIdFilter = 2L)
        assertEquals(expectedCls1.balance + expectedCls2.balance, multiSummary.balance)

        // Target Dana pure Long percentage check (no Double rounding surprises)
        val goal = GoalEntity(title = "Proyektor", targetAmount = 300_000L, currentAmount = 150_000L)
        assertEquals(50, goal.percentInt)
        assertEquals(150_000L, goal.remainingAmount)
    }

    @Test
    fun widgetSnapshot_matchesDomainCalculator_usingRealDatabase() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = KasDatabase.getDatabase(app)
        val clsId = db.kelasDao().insertClass(
            KelasEntity(uuid = "cls-widget-uuid", nama = "XI IPA 2", tahunAjaran = "2025/2026", saldoAwal = 100_000L)
        )
        com.example.data.ActiveClassStore.setActiveClassId(app, clsId)
        val fixedNow = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
            clear()
            set(2026, Calendar.MARCH, 15, 12, 0, 0)
        }.timeInMillis
        db.transactionDao().insertTransaction(
            TransactionEntity(
                type = TransactionType.PEMASUKAN.name,
                title = "Kas Widget In",
                amount = 45_000L,
                category = KasCategory.IURAN_MINGGUAN.name,
                dateMillis = fixedNow,
                personName = "Andi",
                kelasId = clsId
            )
        )
        db.transactionDao().insertTransaction(
            TransactionEntity(
                type = TransactionType.PENGELUARAN.name,
                title = "Kas Widget Out",
                amount = 15_000L,
                category = KasCategory.ATK_KELAS.name,
                dateMillis = fixedNow,
                personName = "Bendahara",
                kelasId = clsId
            )
        )
        val snap = KasWidgetDataLoader.load(app, nowMillis = fixedNow)
        assertEquals(130_000L, snap.balance)
        assertEquals(45_000L, snap.monthIncome)
        assertEquals(15_000L, snap.monthExpense)
    }

    @Test
    fun resilience_nonIndonesianLocales_negativeBalance_leapYear_and_week5Matrix() {
        val previousLocale = Locale.getDefault()
        try {
            // Negative balance formatting in US and Arabic-Egypt locales stays Indonesian format "-Rp 50.000"
            Locale.setDefault(Locale.US)
            assertEquals("-Rp 50.000", formatRupiah(-50_000L))
            assertEquals("Rp 1.250.000", formatRupiah(1_250_000L))
            assertEquals("Rp 1,5jt", formatRupiahCompact(1_500_000L))
            assertEquals("-Rp 50rb", formatRupiahCompact(-50_000L))

            val arabicLocale = Locale.forLanguageTag("ar-EG")
            Locale.setDefault(arabicLocale)
            assertEquals("-Rp 50.000", formatRupiah(-50_000L))
            assertEquals("Rp 125.000", formatRupiah(125_000L))
        } finally {
            Locale.setDefault(previousLocale)
        }

        // Leap year 2024-02-29 end-of-month boundary & negative closing saldo
        val leapYm = YearMonthKey(2024, Calendar.FEBRUARY)
        val leapDayMillis = Calendar.getInstance().apply {
            clear()
            set(2024, Calendar.FEBRUARY, 29, 23, 30, 0)
        }.timeInMillis
        val txs = listOf(
            TransactionEntity(
                type = TransactionType.PEMASUKAN.name,
                title = "Iuran Kabisat",
                amount = 20_000L,
                category = KasCategory.IURAN_MINGGUAN.name,
                dateMillis = leapDayMillis,
                personName = "Andi"
            ),
            TransactionEntity(
                type = TransactionType.PENGELUARAN.name,
                title = "Spanduk Acara",
                amount = 70_000L,
                category = KasCategory.ACARA_KELAS.name,
                dateMillis = leapDayMillis,
                personName = "Panitia"
            )
        )
        val periodSaldo = KasDomainCalculator.computeMonthlyPeriodSaldo(txs, leapYm, openingSaldo = 0L)
        assertEquals(20_000L, periodSaldo.monthIncome)
        assertEquals(70_000L, periodSaldo.monthExpense)
        assertEquals(-50_000L, periodSaldo.closingBalance)

        // Month with 5th week (day 29..31 / showWeek5 = true)
        val jan5WeeksYm = YearMonthKey(2026, Calendar.JANUARY)
        val matrix = DuesMatrixCalculator.calculate(
            roster = listOf("Andi"),
            transactions = listOf(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran M5",
                    amount = 25_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = Calendar.getInstance().apply {
                        clear()
                        set(2026, Calendar.JANUARY, 30, 10, 0, 0)
                    }.timeInMillis,
                    personName = "Andi"
                )
            ),
            monthlyTargetAmount = 25_000L,
            activeMonth = jan5WeeksYm,
            referenceCurrentMonth = jan5WeeksYm,
            showWeek5 = true
        )
        assertTrue(matrix.showWeek5)
        assertEquals(5, matrix.rows.first().activeMonth.weekStatuses.size)
        assertEquals(1, matrix.settledMembersCount)
    }

    @Test
    fun ioResilience_corruptImagesSkipped_enospcFriendlyMessage_tmpIgnored_and_receiptFileProviderUri() {
        // 1. Corrupt & 0-byte receipt images do not crash decode or PDF rendering
        val receiptsDir = ReceiptImageStorage.getReceiptsDirectory(context)
        val zeroByteFile = File(receiptsDir, "zero_byte.jpg").apply { writeBytes(ByteArray(0)) }
        val corruptFile = File(receiptsDir, "corrupt_garbage.jpg").apply { writeText("bukan jpeg valid") }

        assertNull(ReceiptImageStorage.loadBitmap(context, zeroByteFile.absolutePath))
        assertNull(ReceiptImageStorage.loadBitmap(context, corruptFile.absolutePath))
        assertFalse(ReceiptImageStorage.isReceiptAvailableLocally(context, zeroByteFile.absolutePath))
        assertTrue(ReceiptImageStorage.saveReceiptFromFileResult(context, zeroByteFile).isFailure)
        assertNull(ReceiptImageStorage.exportReceiptJpegForBackup(context, corruptFile.absolutePath))

        val pdfOut = ByteArrayOutputStream()
        KasPdfExporter.writePdfToOutputStream(
            outputStream = pdfOut,
            summary = KasDomainCalculator.computeSummary(
                listOf(
                    TransactionEntity(
                        id = 1L,
                        type = TransactionType.PENGELUARAN.name,
                        title = "Nota Rusak",
                        amount = 10_000L,
                        category = KasCategory.ATK_KELAS.name,
                        receiptUri = corruptFile.absolutePath
                    )
                )
            ),
            transactions = listOf(
                TransactionEntity(
                    id = 1L,
                    type = TransactionType.PENGELUARAN.name,
                    title = "Nota Rusak",
                    amount = 10_000L,
                    category = KasCategory.ATK_KELAS.name,
                    receiptUri = corruptFile.absolutePath
                )
            ),
            paidPayers = emptyList(),
            receiptBitmapLoader = { uri -> ReceiptImageStorage.loadBitmap(context, uri, 960) }
        )
        assertEquals("%PDF-", String(pdfOut.toByteArray(), 0, 5, Charsets.US_ASCII))

        // 2. ENOSPC / disk full friendly Indonesian error message
        val enospcErr = IOException("write failed: ENOSPC (No space left on device)")
        val msg = FileSafetyUtils.toFriendlyStorageMessage(enospcErr, "Gagal")
        assertTrue(msg.contains("Penyimpanan perangkat penuh", ignoreCase = true))

        // 3. Atomic write & .tmp ignored when listing backups
        val backupsDir = File(context.filesDir, "backups").apply { mkdirs() }
        File(backupsDir, "KasKelas_incomplete.zip.tmp").writeText("partial")
        val targetAtomic = File(backupsDir, "KasKelas_valid.zip")
        FileSafetyUtils.writeBytesAtomic(targetAtomic, "PK\u0003\u0004dummy".toByteArray())
        val listed = KasZipBackupEngine.listLocalBackups(context)
        assertTrue(listed.any { it.fileName == "KasKelas_valid.zip" })
        assertTrue(listed.none { it.fileName.endsWith(".tmp") })

        // 4. Receipt exporter writes under cacheDir/exports/receipts and can build FileProvider URI
        val sampleTx = TransactionEntity(
            id = 9L,
            type = TransactionType.PEMASUKAN.name,
            title = "Iuran",
            amount = 10_000L,
            category = KasCategory.IURAN_MINGGUAN.name,
            personName = "Budi",
            receiptNumber = "KK/2026/0009"
        )
        val receiptPdf = KasReceiptExporter.exportReceiptPdfToCache(
            context = context,
            transaction = sampleTx,
            classNameLabel = "X-A",
            signatures = PdfSignatureData()
        )
        assertTrue(receiptPdf.absolutePath.contains("exports/receipts"))
        val providerUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", receiptPdf)
        assertEquals("content", providerUri.scheme)
    }

    @Test
    fun rotationStatePreservation_addTransactionFormKeepsInputsAcrossRecreation() {
        val stateRestorationTester = StateRestorationTester(composeTestRule)
        stateRestorationTester.setContent {
            MyApplicationTheme {
                AddTransactionScreen(
                    onNavigateBack = {},
                    onSave = { _, _, _, _, _, _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("amount_input_field").performScrollTo().performTextInput("75000")
        composeTestRule.onNodeWithTag("title_input_field").performScrollTo().performTextInput("Beli Papan Tulis")
        composeTestRule.onNodeWithTag("person_input_field").performScrollTo().performTextInput("Rina")

        stateRestorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("75000", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Beli Papan Tulis").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rina").assertIsDisplayed()
    }

    @Test
    fun localDiagnostics_redactsAllPii_caps50_counts14Tables_and_rendersInBackupScreen() {
        // 1. Verify strict PII redaction across names, Rp amounts, WA numbers, emails & OAuth tokens
        val rawMsg = """
            Gagal ekspor siswa: Andi Pratama nominal Rp 125.000 WA +62 812-3456-7890 email: bendahara@sekolah.sch.id token ya29.a0AfH6SMCsecretToken123 {"guardianWaNumber":"628123456789"}
        """.trimIndent()
        val redacted = LocalDiagnosticsLogger.redactPii(rawMsg)
        assertFalse(redacted.contains("Andi Pratama"))
        assertFalse(redacted.contains("125.000"))
        assertFalse(redacted.contains("812-3456-7890"))
        assertFalse(redacted.contains("bendahara@sekolah.sch.id"))
        assertFalse(redacted.contains("ya29.a0AfH6SMC"))
        assertFalse(redacted.contains("628123456789"))

        // 2. Verify 50-entry rolling cap
        for (i in 1..60) {
            LocalDiagnosticsLogger.logError(context, "UjiCap", "Error ke-$i Rp ${i * 1000}")
        }
        val entries = LocalDiagnosticsLogger.getRecentErrors(context)
        assertEquals(50, entries.size)
        assertTrue(entries.first().redactedMessage.contains("Error ke-60"))

        // 3. Collect diagnostics report across all 14 Room tables
        val db = KasDatabase.getDatabase(context)
        val snapshot = LocalDiagnosticsLogger.collectDiagnosticsReport(context, db)
        assertEquals(BuildConfig.VERSION_NAME, snapshot.appVersionName)
        assertEquals(BuildConfig.VERSION_CODE, snapshot.appVersionCode)
        assertEquals(KasDatabase.DATABASE_VERSION, snapshot.roomSchemaVersion)
        assertEquals(KasDatabase.DATABASE_VERSION, snapshot.sqliteUserVersion)
        assertEquals(14, snapshot.tableCounts.size)
        assertTrue(snapshot.tableCounts.all { it.rowCount >= 0L })
        val sharedText = snapshot.formatShareText()
        assertTrue(sharedText.contains("DIAGNOSTIK LOKAL KAS KELAS"))
        assertTrue(sharedText.contains("Skema Room: v${KasDatabase.DATABASE_VERSION}"))

        // 4. UI: tombol Diagnostik membuka dialog teredaksi & tombol Bagikan Teks Diagnostik tampil
        composeTestRule.setContent {
            MyApplicationTheme {
                KasBackupContent(
                    settings = DriveBackupSettings(),
                    uiState = BackupUiState(),
                    localTransactionCount = 0,
                    localRosterCount = 0,
                    onConnectOrBackupClick = {},
                    onUpdateSettings = {},
                    onCheckRemoteBackup = {},
                    onRestoreBackup = {},
                    onDisconnect = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("kas_backup_screen")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("open_diagnostics_button"))
        composeTestRule.onNodeWithTag("open_diagnostics_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            composeTestRule
                .onAllNodes(androidx.compose.ui.test.hasTestTag("diagnostics_dialog"))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        composeTestRule.onNodeWithTag("diagnostics_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Diagnostik Lokal").assertIsDisplayed()
        composeTestRule.onNodeWithTag("share_diagnostics_button").assertIsDisplayed()
    }

    @Test
    fun highLoadBenchmark_5000Transactions_60Members_500Photos_completesWithoutOom() = runBlocking {
        val db = KasDatabase.getDatabase(context)
        val report = DebugDummyDataGenerator.runBenchmarks(context, db, seed = 20260301L)

        println(
            "V301_BENCHMARK: tx=${report.transactionCount}, members=${report.memberCount}, " +
                "photos=${report.photoCount}, dbOpenQueryMs=${report.dbOpenAndQueryMs}, " +
                "historyGroupMs=${report.historyGroupMs}, pdfExportMs=${report.pdfExportMs}, " +
                "pdfBytes=${report.pdfSizeBytes}, zipBackupMs=${report.zipBackupMs}, " +
                "zipBytes=${report.zipSizeBytes}, zipInspectMs=${report.zipRestoreInspectMs}, " +
                "peakHeapMb=${report.peakUsedHeapMb}, afterHeapMb=${report.afterUsedHeapMb}"
        )

        assertEquals(5_000, report.transactionCount)
        assertEquals(60, report.memberCount)
        assertEquals(500, report.photoCount)
        assertTrue(report.pdfSizeBytes > 0L)
        assertTrue(report.zipSizeBytes > 50_000L)
    }
}
