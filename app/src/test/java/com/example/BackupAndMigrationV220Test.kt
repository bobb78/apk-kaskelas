package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.backup.BackupErrorType
import com.example.backup.BackupInspectOutcome
import com.example.backup.BackupJsonCodec
import com.example.backup.DriveBackupManager
import com.example.backup.DriveBackupMetadata
import com.example.backup.DriveBackupSettings
import com.example.backup.DriveBackupWorker
import com.example.backup.GoogleDriveApi
import com.example.backup.KasCryptoStream
import com.example.backup.KasZipBackupEngine
import com.example.backup.RestoreMode
import com.example.data.DatabaseInitState
import com.example.data.DatabaseSafetyManager
import com.example.data.GoalContributionEntity
import com.example.data.GoalEntity
import com.example.data.KasCategory
import com.example.data.KasDatabase
import com.example.data.KasPdfExporter
import com.example.data.ReceiptImageStorage
import com.example.data.TransactionDao
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.reminder.KasReminderManager
import com.example.reminder.ReminderSettings
import com.example.ui.DatabaseRecoveryScreen
import com.example.ui.KasSummary
import com.example.ui.components.BackupHealthLevel
import com.example.ui.components.HomeBackupStatusCard
import com.example.ui.components.RestorePreviewDialog
import com.example.ui.components.TransactionDetailDialog
import com.example.ui.components.computeBackupHealthStatus
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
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
class BackupAndMigrationV220Test {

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
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        context.getSharedPreferences(DriveBackupManager.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "pre_migration").deleteRecursively()
        File(context.filesDir, "pre_restore").deleteRecursively()
        File(context.filesDir, "backups").deleteRecursively()
        File(context.filesDir, "receipts").deleteRecursively()
        KasDatabase.resetInstance()
    }

    @After
    fun tearDown() {
        KasDatabase.resetInstance()
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
    }

    private fun createSampleJpegFile(file: File, width: Int, height: Int, color: Int): File {
        file.parentFile?.mkdirs()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }
        try {
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
        } finally {
            bmp.recycle()
        }
        return file
    }

    private fun populateSampleRosterAndPrefs(count: Int = 30): List<String> {
        val roster = (1..count).map { idx -> "Siswa Kelas $idx" }
        KasReminderManager.saveStudentRoster(context, roster)
        KasReminderManager.saveSettings(
            context,
            ReminderSettings(
                enabled = true,
                dayOfMonth = 10,
                hour = 8,
                minute = 30,
                monthlyTargetAmount = 20_000L,
                customNote = "Bayar iuran minggu ini"
            )
        )
        return roster
    }

    @Test
    fun upgradeFromV210_with200Transactions30RosterAnd10Photos_preservesAllDataAndCreatesPreMigrationSnapshots() {
        val dbName = "migration_v2_to_v3_${System.currentTimeMillis()}.db"
        val receiptsDir = ReceiptImageStorage.getReceiptsDirectory(context)
        val photoPaths = (1..10).map { idx ->
            createSampleJpegFile(
                File(receiptsDir, "v210_photo_$idx.jpg"),
                width = 800,
                height = 600,
                color = if (idx % 2 == 0) Color.BLUE else Color.GREEN
            ).absolutePath
        }
        val roster = populateSampleRosterAndPrefs(30)

        // Build v2 (Kas Kelas v2.1.0) database using Room MigrationTestHelper
        val dbV2: SupportSQLiteDatabase = migrationHelper.createDatabase(dbName, 2)
        for (i in 1..200) {
            val isExpense = i % 5 == 0
            val type = if (isExpense) TransactionType.PENGELUARAN.name else TransactionType.PEMASUKAN.name
            val cat = if (isExpense) KasCategory.ATK_KELAS.name else KasCategory.IURAN_MINGGUAN.name
            val photoPath = if (i <= 10) photoPaths[i - 1] else ""
            val member = roster[(i - 1) % roster.size]
            dbV2.execSQL(
                "INSERT INTO transactions (type, title, amount, category, dateMillis, personName, notes, receiptUri) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(
                    type,
                    "Transaksi Lama #$i",
                    10_000L + (i * 500L),
                    cat,
                    1_760_000_000_000L + (i * 60_000L),
                    member,
                    "Catatan v2.1 #$i",
                    photoPath
                )
            )
        }
        dbV2.execSQL(
            "INSERT INTO goals (id, title, targetAmount, currentAmount, iconKey, categoryLabel, targetDateMillis, createdAtMillis, notes, isCompleted) VALUES (1, 'Study Tour', 5000000, 1200000, 'trip', 'Acara Kelas', NULL, 1760000000000, 'Tabungan', 0)"
        )
        dbV2.execSQL(
            "INSERT INTO goal_contributions (goalId, contributorName, amount, isWithdrawal, dateMillis, notes) VALUES (1, 'Siswa Kelas 1', 1200000, 0, 1760000050000, 'Setoran awal')"
        )
        dbV2.close()

        // Verify PRAGMA user_version check & pre_migration snapshot creation + 2-snapshot retention
        val dbFile = context.getDatabasePath(dbName)
        File("${dbFile.absolutePath}-wal").writeText("wal-test-bytes")
        File("${dbFile.absolutePath}-shm").writeText("shm-test-bytes")
        assertEquals(2, DatabaseSafetyManager.readDiskUserVersion(dbFile))

        repeat(3) {
            DatabaseSafetyManager.prepareDatabaseBeforeOpen(context, dbName, targetVersion = 3)
            Thread.sleep(15)
        }
        val preMigSnaps = DatabaseSafetyManager.listPreMigrationSnapshots(context)
        assertEquals(2, preMigSnaps.size)
        val latestSnapDir = File(preMigSnaps.first().path)
        assertTrue(File(latestSnapDir, dbName).exists())
        assertTrue(File(latestSnapDir, "$dbName-wal").exists())
        assertTrue(File(latestSnapDir, "$dbName-shm").exists())

        // Run explicit Room migration v2 -> v3 + schema validation
        val migratedDb = migrationHelper.runMigrationsAndValidate(
            dbName,
            3,
            true,
            KasDatabase.MIGRATION_1_2,
            KasDatabase.MIGRATION_2_3
        )
        migratedDb.close()

        // Open through Room KasDatabase and assert 200 transactions, 30 roster, 10 photos, unique UUIDs intact
        val roomDb = Room.databaseBuilder(context, KasDatabase::class.java, dbName)
            .addMigrations(*KasDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            val allTxs = roomDb.transactionDao().getAllTransactionsSync()
            assertEquals(200, allTxs.size)
            assertTrue(allTxs.all { it.uuid.isNotBlank() })
            assertEquals(200, allTxs.map { it.uuid }.distinct().size)
            assertEquals(10, allTxs.count { it.receiptUri.isNotBlank() && File(it.receiptUri).exists() })

            val goals = roomDb.goalDao().getAllGoalsSync()
            val contribs = roomDb.goalDao().getAllContributionsSync()
            assertEquals(1, goals.size)
            assertTrue(goals.first().uuid.isNotBlank())
            assertEquals(1, contribs.size)
            assertTrue(contribs.first().uuid.isNotBlank())
            assertEquals(30, KasReminderManager.getStudentRoster(context).size)
        }
        roomDb.close()
        File(dbFile.absolutePath).delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()
    }

    @Test
    fun migration1To3_andMigrationFailure_triggerRecoveryScreenWithoutWipingData() {
        val dbName = "migration_v1_test_${System.currentTimeMillis()}.db"
        val dbV1 = migrationHelper.createDatabase(dbName, 1)
        dbV1.execSQL(
            "INSERT INTO transactions (type, title, amount, category, dateMillis, personName, notes) VALUES ('PEMASUKAN', 'Kas v1', 25000, 'IURAN_MINGGUAN', 1750000000000, 'Andi', 'Dari v1')"
        )
        dbV1.close()

        val migrated = migrationHelper.runMigrationsAndValidate(
            dbName,
            3,
            true,
            KasDatabase.MIGRATION_1_2,
            KasDatabase.MIGRATION_2_3
        )
        migrated.query("SELECT uuid, receiptUri FROM transactions").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.getString(0).isNotBlank())
            assertEquals("", c.getString(1))
        }
        migrated.close()
        File(context.getDatabasePath(dbName).absolutePath).delete()

        // Simulate migration failure -> DatabaseSafetyManager reports MigrationFailed & UI displays recovery screen
        DatabaseSafetyManager.reportExternalMigrationFailure(
            context,
            IllegalStateException("Skema DB rusak / gagal migrasi")
        )
        val failState = DatabaseSafetyManager.initState.value as DatabaseInitState.MigrationFailed

        composeTestRule.setContent {
            MyApplicationTheme {
                DatabaseRecoveryScreen(
                    failureState = failState,
                    onRetryOpenDatabase = {},
                    onResetAndReopen = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("database_recovery_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recovery_retry_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("recovery_reset_button").assertIsDisplayed()
    }

    @Test
    fun backupZip_deleteAll_restoreIdentical_with200Transactions30Members10LargePhotos() = runBlocking {
        val dbName = "zip_roundtrip_${System.currentTimeMillis()}.db"
        val db = Room.databaseBuilder(context, KasDatabase::class.java, dbName)
            .addMigrations(*KasDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val dao = db.transactionDao()
        val goalDao = db.goalDao()

        val roster = populateSampleRosterAndPrefs(30)
        val receiptsDir = ReceiptImageStorage.getReceiptsDirectory(context)

        // Create 10 oversized receipt photos (>1600px) to verify downscaling <= 1600px JPEG q80
        val sampleTxs = (1..200).map { i ->
            val receiptPath = if (i <= 10) {
                createSampleJpegFile(
                    File(receiptsDir, "orig_large_$i.jpg"),
                    width = 2200,
                    height = 1800,
                    color = Color.rgb(30 + i * 10, 100, 200)
                ).absolutePath
            } else {
                ""
            }
            TransactionEntity(
                type = if (i % 4 == 0) TransactionType.PENGELUARAN.name else TransactionType.PEMASUKAN.name,
                title = "Transaksi Lengkap #$i",
                amount = 12_000L + i * 250L,
                category = if (i % 4 == 0) KasCategory.ATK_KELAS.name else KasCategory.IURAN_BULANAN.name,
                dateMillis = 1_762_000_000_000L + i * 100_000L,
                personName = roster[(i - 1) % roster.size],
                notes = "Nota #$i",
                receiptUri = receiptPath
            )
        }
        dao.insertTransactions(sampleTxs)
        val goalId = goalDao.insertGoal(
            GoalEntity(title = "Bakti Sosial", targetAmount = 1_000_000L, currentAmount = 350_000L)
        )
        goalDao.insertContribution(
            GoalContributionEntity(goalId = goalId, contributorName = roster.first(), amount = 350_000L)
        )

        val expectedBalance = dao.getAllTransactionsSync().sumOf { if (it.isIncome) it.amount else -it.amount }

        // 1. Create encrypted .zip backup
        val zipRes = DriveBackupManager.createLocalZipBackup(
            context = context,
            password = "BendaharaSuperAman!2026",
            saveToArchive = true,
            dao = dao,
            goalDao = goalDao
        )
        assertTrue(zipRes.isSuccess)
        val (zipBytes, manifest) = zipRes.getOrThrow()
        assertEquals(200, manifest.transactionCount)
        assertEquals(30, manifest.rosterCount)
        assertEquals(1, manifest.goalCount)
        assertEquals(1, manifest.goalContributionCount)
        assertEquals(10, manifest.photoCount)

        // Verify zipped photos were resized <= 1600px
        val decryptedZip = KasCryptoStream.decryptBytes(zipBytes, "BendaharaSuperAman!2026")
        var checkedPhotoCount = 0
        ZipInputStream(ByteArrayInputStream(decryptedZip)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name.startsWith("photos/")) {
                    val photoData = zis.readBytes()
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(photoData, 0, photoData.size, bounds)
                    assertTrue(
                        "Photo ${entry.name} should be <= 1600px, got ${bounds.outWidth}x${bounds.outHeight}",
                        bounds.outWidth <= 1600 && bounds.outHeight <= 1600
                    )
                    checkedPhotoCount++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertEquals(10, checkedPhotoCount)

        // 2. Delete all local data (DB, roster, photos)
        goalDao.deleteAllContributions()
        goalDao.deleteAllGoals()
        dao.deleteAllTransactions()
        KasReminderManager.saveStudentRoster(context, emptyList())
        receiptsDir.deleteRecursively()
        assertEquals(0, dao.getAllTransactionsSync().size)

        // 3. Inspect encrypted backup with correct password -> preview -> restore identical
        val outcome = DriveBackupManager.inspectBackupBytes(
            context = context,
            rawBytes = zipBytes,
            sourceLabel = "Backup Test .zip",
            password = "BendaharaSuperAman!2026",
            dao = dao,
            goalDao = goalDao
        )
        assertTrue(outcome is BackupInspectOutcome.Ready)
        val ready = outcome as BackupInspectOutcome.Ready
        assertEquals(200, ready.preview.totalTransactionsInBackup)
        assertEquals(10, ready.preview.photosCount)
        assertEquals(expectedBalance, ready.preview.replacePreview.resultingBalance)

        val summary = DriveBackupManager.executeInspectedRestore(
            context = context,
            inspected = ready.data,
            mode = RestoreMode.REPLACE_ALL,
            dao = dao,
            goalDao = goalDao,
            database = db
        )

        val restoredTxs = dao.getAllTransactionsSync()
        assertEquals(200, restoredTxs.size)
        assertEquals(10, summary.restoredPhotosCount)
        assertEquals(10, restoredTxs.count { it.receiptUri.isNotBlank() && File(it.receiptUri).exists() })
        assertEquals(expectedBalance, restoredTxs.sumOf { if (it.isIncome) it.amount else -it.amount })
        assertEquals(30, KasReminderManager.getStudentRoster(context).size)
        assertEquals(1, goalDao.getAllGoalsSync().size)
        assertEquals(1, goalDao.getAllContributionsSync().size)

        db.close()
        File(context.getDatabasePath(dbName).absolutePath).delete()
        Unit
    }

    @Test
    fun mergeSameZipTwice_andLegacyJsonTwice_doesNotDuplicateData_andPreviewCountsMatch() = runBlocking {
        val dbName = "merge_idempotent_${System.currentTimeMillis()}.db"
        val db = Room.databaseBuilder(context, KasDatabase::class.java, dbName)
            .addMigrations(*KasDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val dao = db.transactionDao()
        val goalDao = db.goalDao()

        populateSampleRosterAndPrefs(5)
        dao.insertTransactions(
            listOf(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Minggu 1",
                    amount = 20_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = 1_762_100_000_000L,
                    personName = "Andi"
                ),
                TransactionEntity(
                    type = TransactionType.PENGELUARAN.name,
                    title = "Spidol",
                    amount = 8_000L,
                    category = KasCategory.ATK_KELAS.name,
                    dateMillis = 1_762_110_000_000L,
                    personName = "Budi"
                )
            )
        )
        val gid = goalDao.insertGoal(GoalEntity(title = "Hadiah Guru", targetAmount = 100_000L, currentAmount = 25_000L))
        goalDao.insertContribution(GoalContributionEntity(goalId = gid, contributorName = "Andi", amount = 25_000L))

        val (zipBytes, _) = DriveBackupManager.createLocalZipBackup(
            context = context,
            password = null,
            saveToArchive = false,
            dao = dao,
            goalDao = goalDao
        ).getOrThrow()

        // Clear DB and execute Merge 2x
        goalDao.deleteAllContributions()
        goalDao.deleteAllGoals()
        dao.deleteAllTransactions()
        KasReminderManager.saveStudentRoster(context, listOf("Zara"))

        val firstInspect = DriveBackupManager.inspectBackupBytes(
            context, zipBytes, "Arsip.zip", dao = dao, goalDao = goalDao
        ) as BackupInspectOutcome.Ready
        assertEquals(2, firstInspect.preview.mergePreview.transactionsAdded)
        assertEquals(12_000L, firstInspect.preview.mergePreview.resultingBalance)

        val firstMerge = DriveBackupManager.executeInspectedRestore(
            context, firstInspect.data, RestoreMode.MERGE_MISSING, dao, goalDao, db
        )
        assertEquals(2, firstMerge.restoredTransactionsCount)
        assertEquals(2, dao.getAllTransactionsSync().size)

        // Merge SAME .zip second time -> 0 added, 2 skipped!
        val secondInspect = DriveBackupManager.inspectBackupBytes(
            context, zipBytes, "Arsip.zip", dao = dao, goalDao = goalDao
        ) as BackupInspectOutcome.Ready
        assertEquals(0, secondInspect.preview.mergePreview.transactionsAdded)
        assertEquals(2, secondInspect.preview.mergePreview.transactionsSkipped)

        val secondMerge = DriveBackupManager.executeInspectedRestore(
            context, secondInspect.data, RestoreMode.MERGE_MISSING, dao, goalDao, db
        )
        assertEquals(0, secondMerge.restoredTransactionsCount)
        assertEquals(2, secondMerge.skippedDuplicateCount)
        assertEquals(2, dao.getAllTransactionsSync().size)
        assertEquals(1, goalDao.getAllGoalsSync().size)
        assertEquals(1, goalDao.getAllContributionsSync().size)

        // Legacy v2.0/v2.1 .json WITHOUT uuid field
        val legacyJsonWithoutUuid = """
            {
              "schemaVersion": 1,
              "exportedAtMillis": 1762200000000,
              "transactions": [
                {
                  "id": 10,
                  "type": "PEMASUKAN",
                  "title": "Iuran Legacy Tanpa UUID",
                  "amount": 15000,
                  "category": "IURAN_BULANAN",
                  "dateMillis": 1762200000000,
                  "personName": "Citra",
                  "notes": "Dari v2.0",
                  "receiptUri": "/storage/emulated/0/old_deleted_photo.jpg"
                }
              ],
              "studentRoster": ["Citra", "Andi"],
              "unknownFutureField": "ignored-safely"
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val legacyInspect1 = DriveBackupManager.inspectBackupBytes(
            context, legacyJsonWithoutUuid, "legacy_v20.json", dao = dao, goalDao = goalDao
        ) as BackupInspectOutcome.Ready
        assertEquals(1, legacyInspect1.preview.mergePreview.transactionsAdded)
        DriveBackupManager.executeInspectedRestore(context, legacyInspect1.data, RestoreMode.MERGE_MISSING, dao, goalDao, db)
        assertEquals(3, dao.getAllTransactionsSync().size)

        // Import same legacy JSON again -> deduped via hash without duplicating!
        val legacyInspect2 = DriveBackupManager.inspectBackupBytes(
            context, legacyJsonWithoutUuid, "legacy_v20.json", dao = dao, goalDao = goalDao
        ) as BackupInspectOutcome.Ready
        assertEquals(0, legacyInspect2.preview.mergePreview.transactionsAdded)
        assertEquals(1, legacyInspect2.preview.mergePreview.transactionsSkipped)
        DriveBackupManager.executeInspectedRestore(context, legacyInspect2.data, RestoreMode.MERGE_MISSING, dao, goalDao, db)
        assertEquals(3, dao.getAllTransactionsSync().size)

        db.close()
        File(context.getDatabasePath(dbName).absolutePath).delete()
        Unit
    }

    @Test
    fun wrongPassword_corruptedZip_andAtomicTransactionRollback_neverModifyLocalData() = runBlocking {
        val dbName = "reject_bad_zip_${System.currentTimeMillis()}.db"
        val db = Room.databaseBuilder(context, KasDatabase::class.java, dbName)
            .addMigrations(*KasDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val dao = db.transactionDao()
        val goalDao = db.goalDao()

        dao.insertTransaction(
            TransactionEntity(
                type = TransactionType.PEMASUKAN.name,
                title = "Data Eksisting Penting",
                amount = 50_000L,
                category = KasCategory.IURAN_BULANAN.name,
                personName = "Ketua"
            )
        )

        val (encryptedZip, _) = DriveBackupManager.createLocalZipBackup(
            context = context,
            password = "PasswordBenar123",
            saveToArchive = false,
            dao = dao,
            goalDao = goalDao
        ).getOrThrow()

        // 1. Missing password -> NeedsPassword
        val needsPwd = DriveBackupManager.inspectBackupBytes(
            context, encryptedZip, "enc.zip", password = null, dao = dao, goalDao = goalDao
        )
        assertTrue(needsPwd is BackupInspectOutcome.NeedsPassword)

        // 2. Wrong password -> Invalid(WRONG_PASSWORD), data untouched
        val wrongPwd = DriveBackupManager.inspectBackupBytes(
            context, encryptedZip, "enc.zip", password = "PasswordSalah", dao = dao, goalDao = goalDao
        )
        assertTrue(wrongPwd is BackupInspectOutcome.Invalid)
        assertEquals(BackupErrorType.WRONG_PASSWORD, (wrongPwd as BackupInspectOutcome.Invalid).errorType)
        assertEquals(1, dao.getAllTransactionsSync().size)

        // 3. Corrupted / tampered plain zip -> Invalid(CORRUPTED_FILE), data untouched
        val (plainZip, _) = DriveBackupManager.createLocalZipBackup(
            context = context,
            password = null,
            saveToArchive = false,
            dao = dao,
            goalDao = goalDao
        ).getOrThrow()
        val corruptedZip = plainZip.copyOf().apply {
            val idx = (size / 3).coerceAtLeast(40)
            this[idx] = (this[idx].toInt() xor 0xFF).toByte()
        }
        val corruptOutcome = DriveBackupManager.inspectBackupBytes(
            context, corruptedZip, "corrupt.zip", dao = dao, goalDao = goalDao
        )
        assertTrue(corruptOutcome is BackupInspectOutcome.Invalid)
        assertEquals(BackupErrorType.CORRUPTED_FILE, (corruptOutcome as BackupInspectOutcome.Invalid).errorType)
        assertEquals(1, dao.getAllTransactionsSync().size)

        // 4. Atomic rollback if Room transaction throws mid-restore
        val validReady = DriveBackupManager.inspectBackupBytes(
            context, plainZip, "valid.zip", dao = dao, goalDao = goalDao
        ) as BackupInspectOutcome.Ready
        val throwingDao = object : TransactionDao by dao {
            override suspend fun insertTransactions(transactions: List<TransactionEntity>) {
                throw IllegalStateException("Simulated disk full mid-TX")
            }
        }
        val receiptsCountBefore = ReceiptImageStorage.getReceiptsDirectory(context).listFiles()?.size ?: 0
        val failedRestore = runCatching {
            DriveBackupManager.executeInspectedRestore(
                context = context,
                inspected = validReady.data,
                mode = RestoreMode.REPLACE_ALL,
                dao = throwingDao,
                goalDao = goalDao,
                database = db
            )
        }
        assertTrue(failedRestore.isFailure)
        // Because deleteAllTransactions + insertTransactions ran in ONE db.withTransaction, rollback restored the original row!
        val rowsAfterRollback = dao.getAllTransactionsSync()
        assertEquals(1, rowsAfterRollback.size)
        assertEquals("Data Eksisting Penting", rowsAfterRollback.first().title)
        assertEquals(receiptsCountBefore, ReceiptImageStorage.getReceiptsDirectory(context).listFiles()?.size ?: 0)

        db.close()
        File(context.getDatabasePath(dbName).absolutePath).delete()
        Unit
    }

    @Test
    fun missingReceiptPhoto_showsPlaceholderInDetailBackupAndPdfWithoutCrash() {
        val missingPath = "/nonexistent/deleted_device/nota_hilang_2026.jpg"
        assertFalse(ReceiptImageStorage.isReceiptAvailableLocally(context, missingPath))
        assertEquals(null, ReceiptImageStorage.exportReceiptJpegForBackup(context, missingPath))

        val missingTx = TransactionEntity(
            id = 77L,
            type = TransactionType.PENGELUARAN.name,
            title = "Fotokopi Soal",
            amount = 22_000L,
            category = KasCategory.ATK_KELAS.name,
            receiptUri = missingPath
        )

        // 1. PDF exporter handles missing photo cleanly without FileNotFoundException
        val out = ByteArrayOutputStream()
        KasPdfExporter.writePdfToOutputStream(
            outputStream = out,
            summary = KasSummary(totalIncome = 50_000L, totalExpense = 22_000L, balance = 28_000L, totalCount = 1),
            transactions = listOf(missingTx),
            paidPayers = emptyList(),
            receiptBitmapLoader = { path -> ReceiptImageStorage.loadBitmap(context, path, 960) }
        )
        assertTrue(String(out.toByteArray(), Charsets.US_ASCII).startsWith("%PDF-"))

        // 2. Detail dialog renders missing receipt banner placeholder cleanly
        composeTestRule.setContent {
            MyApplicationTheme {
                TransactionDetailDialog(
                    transaction = missingTx,
                    onDismiss = {},
                    onEdit = {},
                    onDelete = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("detail_receipt_missing_banner").assertIsDisplayed()
    }

    @Test
    fun localArchiveKeeps5Latest_andBackupStatusIndicatorAndWorkerErrorsWorkHonestly() = runBlocking {
        // 1. Verify 5-file retention locally
        repeat(7) { idx ->
            KasZipBackupEngine.saveToLocalArchive(
                context = context,
                bytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, idx.toByte()),
                isEncrypted = false,
                timestampMillis = 1_760_000_000_000L + idx * 1000L
            )
            Thread.sleep(5)
        }
        assertEquals(5, KasZipBackupEngine.listLocalBackups(context).size)

        // 2. Verify HomeBackupStatusCard traffic light rules (Green <3d, Yellow 3-7d, Red >7d/never)
        val now = 1_765_000_000_000L
        val dayMs = 86_400_000L
        val greenStatus = computeBackupHealthStatus(
            DriveBackupSettings(connectedEmail = "b@gmail.com", driveLastSuccessAt = now - 2 * dayMs),
            nowMillis = now
        )
        val yellowStatus = computeBackupHealthStatus(
            DriveBackupSettings(connectedEmail = "b@gmail.com", localLastSuccessAt = now - 4 * dayMs),
            nowMillis = now
        )
        val redOldStatus = computeBackupHealthStatus(
            DriveBackupSettings(connectedEmail = "b@gmail.com", localLastSuccessAt = now - 8 * dayMs),
            nowMillis = now
        )
        val redNeverTokenErr = computeBackupHealthStatus(
            DriveBackupSettings(
                connectedEmail = "b@gmail.com",
                driveErrorType = BackupErrorType.TOKEN_EXPIRED,
                driveLastError = BackupErrorType.TOKEN_EXPIRED.label
            ),
            nowMillis = now
        )
        assertEquals(BackupHealthLevel.GREEN, greenStatus.level)
        assertEquals(BackupHealthLevel.YELLOW, yellowStatus.level)
        assertEquals(BackupHealthLevel.RED, redOldStatus.level)
        assertEquals(BackupHealthLevel.RED, redNeverTokenErr.level)
        assertTrue(redNeverTokenErr.specificErrorBanner!!.contains("token Google Drive habis", ignoreCase = true))

        // 3. Render HomeBackupStatusCard + verify "Cadangkan sekarang" click & specific error banner
        var backupClicked = false
        composeTestRule.setContent {
            MyApplicationTheme {
                HomeBackupStatusCard(
                    settings = DriveBackupSettings(
                        connectedEmail = "b@gmail.com",
                        driveErrorType = BackupErrorType.DRIVE_FULL,
                        driveLastError = BackupErrorType.DRIVE_FULL.label
                    ),
                    onBackupNowClick = { backupClicked = true },
                    onManageBackupClick = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("home_backup_status_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_backup_error_banner")
            .assertIsDisplayed()
            .assertTextContains("Penyimpanan Google Drive penuh", substring = true)
        composeTestRule.onNodeWithTag("home_backup_now_button").performClick()
        assertTrue(backupClicked)
    }

    @Test
    fun restorePreviewDialog_andDriveBackupWorker_workAndFailHonestlyWithoutFakeSuccess() = runBlocking {
        // 1. Verify RestorePreviewDialog renders added/skipped counts + resulting balance
        val previewSummary = computePreviewFixture()
        var confirmedMode: RestoreMode? = null
        composeTestRule.setContent {
            MyApplicationTheme {
                RestorePreviewDialog(
                    preview = previewSummary,
                    onDismiss = {},
                    onConfirmRestore = { confirmedMode = it }
                )
            }
        }
        composeTestRule.onNodeWithTag("restore_preview_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_resulting_balance").assertTextContains("Rp 250.000", substring = true)
        composeTestRule.onNodeWithTag("confirm_execute_restore_button").performClick()
        assertEquals(RestoreMode.MERGE_MISSING, confirmedMode)

        // 2. Verify DriveBackupWorker fails honestly (no fake success) when not signed in or missing Wi-Fi
        DriveBackupManager.saveSettings(
            context,
            DriveBackupSettings(autoBackupEnabled = true, connectedEmail = null)
        )
        val workerNotSignedIn = TestListenableWorkerBuilder<DriveBackupWorker>(context).build()
        val resultNotSignedIn = workerNotSignedIn.doWork()
        assertEquals(ListenableWorker.Result.failure(), resultNotSignedIn)
        assertEquals(BackupErrorType.NOT_SIGNED_IN, DriveBackupManager.getSettings(context).driveErrorType)
        assertEquals(0L, DriveBackupManager.getSettings(context).driveLastSuccessAt)

        // Signed in + wifiOnly=true without Wi-Fi -> retries & records NO_WIFI honestly
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netCaps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(netCaps).apply {
            addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, netCaps)

        DriveBackupManager.saveSettings(
            context,
            DriveBackupSettings(autoBackupEnabled = true, connectedEmail = "b@gmail.com", wifiOnly = true)
        )
        val workerNoWifi = TestListenableWorkerBuilder<DriveBackupWorker>(context).build()
        val resultNoWifi = workerNoWifi.doWork()
        assertEquals(ListenableWorker.Result.retry(), resultNoWifi)
        assertEquals(BackupErrorType.NO_WIFI, DriveBackupManager.getSettings(context).driveErrorType)
        assertEquals(0L, DriveBackupManager.getSettings(context).driveLastSuccessAt)
        Unit
    }

    private fun computePreviewFixture() = com.example.backup.RestorePreviewSummary(
        sourceLabel = "KasKelas_Backup.zip",
        isZipArchive = true,
        isEncrypted = true,
        backupSchemaVersion = 2,
        backupAppVersion = "2.2.0",
        backupCreatedAtMillis = 1_765_000_000_000L,
        totalTransactionsInBackup = 15,
        totalGoalsInBackup = 2,
        totalContributionsInBackup = 4,
        totalRosterInBackup = 30,
        photosCount = 3,
        dateRangeStartMillis = 1_760_000_000_000L,
        dateRangeEndMillis = 1_765_000_000_000L,
        mergePreview = com.example.backup.ModePreviewCounts(
            transactionsAdded = 5,
            transactionsSkipped = 10,
            resultingBalance = 250_000L
        ),
        replacePreview = com.example.backup.ModePreviewCounts(
            transactionsReplaced = 15,
            resultingBalance = 200_000L
        )
    )
}
