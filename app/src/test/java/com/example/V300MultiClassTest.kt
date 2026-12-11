package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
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
import com.example.data.ActiveClassStore
import com.example.data.CashOpnameEntity
import com.example.data.GoalEntity
import com.example.data.KasCategory
import com.example.data.KasDatabase
import com.example.data.KasReadOnlyHtmlReportExporter
import com.example.data.KasRepository
import com.example.data.RepoActionResult
import com.example.data.SignatureStorage
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.KasReminderManager
import com.example.reminder.YearMonthKey
import com.example.ui.KasSummary
import com.example.ui.KasViewModel
import com.example.ui.KasViewModel.PaidPayerSummary
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(
    qualifiers = RobolectricDeviceQualifiers.Pixel8,
    sdk = [36]
)
class V300MultiClassTest {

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
        File(context.filesDir, "signatures").deleteRecursively()
        File(context.filesDir, "datastore").deleteRecursively()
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
    fun migrationV5ToV6_assignsAllLegacyV240DataToDefaultClassIntact() {
        val dbName = "migration_v5_to_v6_${System.currentTimeMillis()}.db"
        val dbV5: SupportSQLiteDatabase = migrationHelper.createDatabase(dbName, 5)

        dbV5.execSQL(
            """
            INSERT INTO transactions (id, type, title, amount, category, dateMillis, personName, notes, receiptUri, uuid, deletedAt, receiptNumber)
            VALUES (10, 'PEMASUKAN', 'Iuran Kas v2.4', 25000, 'IURAN_MINGGUAN', 1760000000000, 'Andi', 'Catatan lama', '', 'tx-v5-uuid-10', NULL, 'KK/2026/0001')
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO goals (id, title, targetAmount, currentAmount, iconKey, categoryLabel, targetDateMillis, createdAtMillis, notes, isCompleted, uuid)
            VALUES (5, 'Beli Proyektor', 1000000, 200000, 'star', 'Sarana', NULL, 1760000000000, 'Target lama', 0, 'goal-v5-uuid-5')
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO goal_contributions (id, goalId, contributorName, amount, isWithdrawal, dateMillis, notes, uuid)
            VALUES (2, 5, 'Andi', 200000, 0, 1760000000000, 'Setor awal', 'gc-v5-uuid-2')
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO audit_log (id, uuid, timestampMillis, entityType, entityUuid, action, summary, beforeJson, afterJson, reason)
            VALUES (3, 'audit-v5-uuid-3', 1760000000000, 'TRANSAKSI', 'tx-v5-uuid-10', 'BUAT', 'Catat v5', '', '{}', '')
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO cash_opname (id, uuid, opnameDateMillis, createdAtMillis, countedAmount, expectedAmount, differenceAmount, includeGoals, goalsBalanceAtTime, cashBalanceAtTime, denominationJson, isManualTotal, notes)
            VALUES (4, 'opname-v5-uuid-4', 1760000000000, 1760000000000, 225000, 225000, 0, 1, 200000, 25000, '', 1, 'Opname lama')
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO book_lock_state (id, lockDateMillis, lockedAtMillis, lastReason, updatedAtMillis)
            VALUES (1, 1759000000000, 1759000001000, 'Tutup buku lama', 1759000001000)
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO matrix_holidays (id, uuid, yearMonth, weekNumber, createdAtMillis)
            VALUES (6, 'hol-v5-uuid-6', '2026-03', 4, 1760000000000)
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO matrix_exemptions (id, uuid, studentKey, studentName, yearMonth, reason, createdAtMillis)
            VALUES (7, 'ex-v5-uuid-7', 'budi', 'Budi', '2026-03', 'Keringanan', 1760000000000)
            """.trimIndent()
        )
        dbV5.execSQL(
            """
            INSERT INTO member_dues_overrides (id, uuid, studentKey, studentName, customMonthlyAmount, updatedAtMillis)
            VALUES (8, 'ov-v5-uuid-8', 'citra', 'Citra', 5000, 1760000000000)
            """.trimIndent()
        )
        dbV5.execSQL("INSERT INTO receipt_sequences (year, lastNumber) VALUES (2026, 7)")
        dbV5.execSQL(
            """
            INSERT INTO member_contacts (studentKey, studentName, guardianWaNumber, lastBilledDayKey, updatedAtMillis, uuid)
            VALUES ('andi', 'Andi', '6281234567890', '2026-03-01', 1760000000000, 'contact-v5-uuid-1')
            """.trimIndent()
        )
        dbV5.close()

        val migratedDb = migrationHelper.runMigrationsAndValidate(
            dbName,
            6,
            true,
            KasDatabase.MIGRATION_5_6
        )

        migratedDb.query("SELECT id, uuid, nama, saldoAwal, archivedAt FROM kelas WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("default-kelas-uuid-1", c.getString(1))
            assertEquals("Kas Kelas", c.getString(2))
            assertEquals(0L, c.getLong(3))
            assertTrue(c.isNull(4))
        }
        migratedDb.query("SELECT kelasId, title, amount, receiptNumber FROM transactions WHERE id = 10").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("Iuran Kas v2.4", c.getString(1))
            assertEquals(25_000L, c.getLong(2))
            assertEquals("KK/2026/0001", c.getString(3))
        }
        migratedDb.query("SELECT kelasId, title FROM goals WHERE id = 5").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("Beli Proyektor", c.getString(1))
        }
        migratedDb.query("SELECT kelasId, amount FROM goal_contributions WHERE id = 2").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals(200_000L, c.getLong(1))
        }
        migratedDb.query("SELECT kelasId, summary FROM audit_log WHERE id = 3").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("Catat v5", c.getString(1))
        }
        migratedDb.query("SELECT kelasId, countedAmount FROM cash_opname WHERE id = 4").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals(225_000L, c.getLong(1))
        }
        migratedDb.query("SELECT kelasId, lastReason FROM book_lock_state WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("Tutup buku lama", c.getString(1))
        }
        migratedDb.query("SELECT kelasId, weekNumber FROM matrix_holidays WHERE id = 6").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals(4, c.getInt(1))
        }
        migratedDb.query("SELECT kelasId, studentKey FROM matrix_exemptions WHERE id = 7").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("budi", c.getString(1))
        }
        migratedDb.query("SELECT kelasId, customMonthlyAmount FROM member_dues_overrides WHERE id = 8").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals(5_000L, c.getLong(1))
        }
        migratedDb.query("SELECT kelasId, lastNumber FROM receipt_sequences WHERE year = 2026").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals(7, c.getInt(1))
        }
        migratedDb.query("SELECT kelasId, guardianWaNumber FROM member_contacts WHERE studentKey = 'andi'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1L, c.getLong(0))
            assertEquals("6281234567890", c.getString(1))
        }
        migratedDb.close()
    }

    @Test
    fun saldoAwal_increasesBalanceWithoutInflatingIncomeTotals() {
        val vm = TestLifecycleHelper.track(KasViewModel(ApplicationProvider.getApplicationContext<Application>()))
        val mar1 = ymMillis(2026, Calendar.MARCH, 5)
        val apr10 = ymMillis(2026, Calendar.APRIL, 10)
        val txs = listOf(
            TransactionEntity(
                id = 1L,
                type = TransactionType.PEMASUKAN.name,
                title = "Iuran Maret",
                amount = 100_000L,
                category = KasCategory.IURAN_MINGGUAN.name,
                dateMillis = mar1
            ),
            TransactionEntity(
                id = 2L,
                type = TransactionType.PENGELUARAN.name,
                title = "Spidol April",
                amount = 30_000L,
                category = KasCategory.ATK_KELAS.name,
                dateMillis = apr10
            ),
            TransactionEntity(
                id = 3L,
                type = TransactionType.PEMASUKAN.name,
                title = "Donasi April",
                amount = 50_000L,
                category = KasCategory.DONASI.name,
                dateMillis = apr10
            )
        )

        val summary = vm.computeSummaryFor(txs, openingSaldo = 500_000L)
        assertEquals(150_000L, summary.totalIncome)
        assertEquals(30_000L, summary.totalExpense)
        assertEquals(620_000L, summary.balance)
        assertEquals(3, summary.totalCount)

        val aprilPeriod = vm.computeMonthlyPeriodSaldo(
            txList = txs,
            ym = YearMonthKey(2026, Calendar.APRIL),
            openingSaldo = 500_000L
        )
        assertEquals(600_000L, aprilPeriod.openingBalance)
        assertEquals(50_000L, aprilPeriod.monthIncome)
        assertEquals(30_000L, aprilPeriod.monthExpense)
        assertEquals(620_000L, aprilPeriod.closingBalance)
    }

    @Test
    fun multiClassIsolation_signaturesAndActiveClassStoreStaySeparate() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            repo.ensureInitialClassAndLegacyMigration(context)

            val clsA = (repo.createClassSafely("X IPA 1", "2025/2026", saldoAwal = 100_000L) as RepoActionResult.Success).data
            val clsB = (repo.createClassSafely("XI IPA 1", "2026/2027", saldoAwal = 250_000L) as RepoActionResult.Success).data

            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Masuk Kelas A",
                    amount = 40_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 2),
                    personName = "Andi",
                    kelasId = clsA.id
                )
            )
            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PENGELUARAN.name,
                    title = "Keluar Kelas B",
                    amount = 20_000L,
                    category = KasCategory.ATK_KELAS.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 3),
                    kelasId = clsB.id
                )
            )

            assertEquals(1, db.transactionDao().getAllTransactionsForClassSync(clsA.id).size)
            assertEquals("Masuk Kelas A", db.transactionDao().getAllTransactionsForClassSync(clsA.id).first().title)
            assertEquals(1, db.transactionDao().getAllTransactionsForClassSync(clsB.id).size)
            assertEquals("Keluar Kelas B", db.transactionDao().getAllTransactionsForClassSync(clsB.id).first().title)

            // ActiveClassStore persistence
            ActiveClassStore.setActiveClassId(context, clsB.id)
            assertEquals(clsB.id, ActiveClassStore.getActiveClassIdSync(context))

            // Per-class signature isolation
            val bmpA = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF0000FF.toInt()) }
            val bmpB = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFF0000.toInt()) }
            val pathA = SignatureStorage.saveSignatureBitmap(context, clsA.uuid, SignatureStorage.ROLE_TREASURER, bmpA)
            val pathB = SignatureStorage.saveSignatureBitmap(context, clsB.uuid, SignatureStorage.ROLE_TREASURER, bmpB)
            assertTrue(pathA != pathB)
            assertEquals(12, SignatureStorage.loadSignatureBitmap(pathA)?.width)
            assertEquals(20, SignatureStorage.loadSignatureBitmap(pathB)?.width)
            bmpA.recycle()
            bmpB.recycle()
        } finally {
            db.close()
        }
    }

    @Test
    fun tutupTahunAjaran_andArchiveReadOnlyProtection_behaveAccurately() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            repo.ensureInitialClassAndLegacyMigration(context)

            val oldClass = (repo.createClassSafely(
                nama = "XI IPS 2",
                tahunAjaran = "2025/2026",
                saldoAwal = 150_000L,
                namaSekolah = "SMA Nusantara",
                monthlyTargetAmount = 20_000L,
                treasurerNameLabel = "Nadia",
                presidentNameLabel = "Raka"
            ) as RepoActionResult.Success).data

            repo.addMembersToClassSafely(oldClass.id, listOf("Andi", "Budi", "Citra"))
            assertTrue(repo.setMemberActiveStatusSafely(oldClass.id, "Budi", isActive = false) is RepoActionResult.Success)
            repo.upsertMemberContactSafely("Andi", "081234567890", oldClass.id)
            repo.upsertMemberContactSafely("Budi", "089988776655", oldClass.id)
            repo.setMemberDuesOverrideSafely("Citra", 12_000L, oldClass.id)

            val sigBmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
            val sigPath = SignatureStorage.saveSignatureBitmap(context, oldClass.uuid, SignatureStorage.ROLE_TREASURER, sigBmp)
            sigBmp.recycle()
            val oldSettings = repo.getClassSettingsSync(oldClass.id)!!.copy(treasurerSignaturePath = sigPath)
            repo.updateClassSettingsEntitySafely(oldSettings)

            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran",
                    amount = 80_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 5),
                    personName = "Andi",
                    kelasId = oldClass.id
                )
            )
            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PENGELUARAN.name,
                    title = "Fotokopi",
                    amount = 30_000L,
                    category = KasCategory.FOTOKOPI.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 6),
                    kelasId = oldClass.id
                )
            )
            repo.insertGoalSafely(
                GoalEntity(
                    title = "Target Lama",
                    targetAmount = 500_000L,
                    currentAmount = 100_000L,
                    kelasId = oldClass.id
                )
            )

            // Tutup Tahun Ajaran -> new class
            val createNextRes = repo.createNextYearClassFromExistingSafely(
                sourceKelasId = oldClass.id,
                newName = "XII IPS 2",
                newTahunAjaran = "2026/2027",
                archiveSourceClass = true
            ) as RepoActionResult.Success
            val newClass = createNextRes.data

            // saldoAwal = 150.000 + 80.000 - 30.000 = 200.000
            assertEquals(200_000L, newClass.saldoAwal)
            assertFalse(newClass.isArchived)

            // Old class is now archived (read-only)
            val archivedOld = repo.getClassByIdSync(oldClass.id)!!
            assertTrue(archivedOld.isArchived)

            // New class has ONLY active members (Andi & Citra, NOT Budi), no transactions, no goals, settings+sig preserved
            val newMembers = db.memberDao().getMembersForClassSync(newClass.id)
            assertEquals(listOf("Andi", "Citra"), newMembers.map { it.studentName })
            assertTrue(db.transactionDao().getAllTransactionsForClassSync(newClass.id).isEmpty())
            assertTrue(db.goalDao().getAllGoalsForClassSync(newClass.id).isEmpty())

            val newContacts = db.memberContactDao().getAllContactsForClassSync(newClass.id)
            assertEquals(1, newContacts.size)
            assertEquals("6281234567890", newContacts.first().guardianWaNumber)

            val newOverrides = db.matrixConfigDao().getOverridesForClassSync(newClass.id)
            assertEquals(1, newOverrides.size)
            assertEquals(12_000L, newOverrides.first().customMonthlyAmount)

            val newSettings = repo.getClassSettingsSync(newClass.id)!!
            assertEquals("SMA Nusantara", newSettings.namaSekolah)
            assertEquals(20_000L, newSettings.monthlyTargetAmount)
            assertEquals("Nadia", newSettings.treasurerNameLabel)
            assertTrue(newSettings.treasurerSignaturePath.isNotBlank())
            assertTrue(File(newSettings.treasurerSignaturePath).exists())

            // Archived old class blocks ALL write operations
            assertTrue(
                repo.insertTransactionSafely(
                    TransactionEntity(
                        type = TransactionType.PEMASUKAN.name,
                        title = "Ditolak",
                        amount = 10_000L,
                        category = KasCategory.DONASI.name,
                        kelasId = oldClass.id
                    )
                ) is RepoActionResult.BlockedByLock
            )
            assertTrue(
                repo.saveOpnameSafely(
                    CashOpnameEntity(countedAmount = 200_000L, expectedAmount = 200_000L, differenceAmount = 0L, kelasId = oldClass.id)
                ) is RepoActionResult.BlockedByLock
            )
            assertTrue(
                repo.addMembersToClassSafely(oldClass.id, listOf("Baru")) is RepoActionResult.BlockedByLock
            )
            assertTrue(
                repo.lockBookToDateSafely(ymMillis(2026, Calendar.MARCH, 10), kelasId = oldClass.id) is RepoActionResult.BlockedByLock
            )

            // Reopening old class allows writes & reactivating inactive member
            assertTrue(repo.unarchiveClassSafely(oldClass.id) is RepoActionResult.Success)
            assertTrue(repo.setMemberActiveStatusSafely(oldClass.id, "Budi", isActive = true) is RepoActionResult.Success)
            assertEquals(3, db.memberDao().getActiveMembersForClassSync(oldClass.id).size)
        } finally {
            db.close()
        }
    }

    @Test
    fun backupV300ZipRoundTrip_preservesMultipleClassesAndAcceptsLegacyV240() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            repo.ensureInitialClassAndLegacyMigration(context)

            val clsA = repo.getClassByIdSync(1L)!!
            repo.updateClassInfoAndSettingsSafely(
                kelasId = clsA.id,
                nama = "X Merdeka",
                tahunAjaran = "2025/2026",
                saldoAwal = 75_000L,
                namaSekolah = "SMA 1",
                monthlyTargetAmount = 15_000L,
                customNote = "Catatan A",
                showWeek5 = true,
                personalWaTemplate = "Halo {nama}",
                treasurerNameLabel = "Sari",
                presidentNameLabel = "Dito"
            )
            val clsB = (repo.createClassSafely("XI Merdeka", "2026/2027", saldoAwal = 300_000L, namaSekolah = "SMA 1") as RepoActionResult.Success).data
            repo.addMembersToClassSafely(clsA.id, listOf("Andi", "Budi"))
            repo.setMemberActiveStatusSafely(clsA.id, "Budi", isActive = false)
            repo.archiveClassSafely(clsA.id)

            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Kas B",
                    amount = 50_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = ymMillis(2026, Calendar.AUGUST, 10),
                    personName = "Caca",
                    kelasId = clsB.id
                )
            )
            val sigBmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            val sigPath = SignatureStorage.saveSignatureBitmap(context, clsB.uuid, SignatureStorage.ROLE_PRESIDENT, sigBmp)
            sigBmp.recycle()
            val clsBSettings = repo.getClassSettingsSync(clsB.id)!!.copy(presidentSignaturePath = sigPath)
            repo.updateClassSettingsEntitySafely(clsBSettings)

            val (zipBytes, _) = DriveBackupManager.createLocalZipBackup(
                context = context,
                password = null,
                saveToArchive = false,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            ).getOrThrow()

            // Clear all data and restore
            db.clearAllTables()
            File(context.filesDir, "signatures").deleteRecursively()

            val inspected = DriveBackupManager.inspectBackupBytes(
                context = context,
                rawBytes = zipBytes,
                sourceLabel = "v300.zip",
                password = null,
                dao = db.transactionDao(),
                goalDao = db.goalDao()
            ) as BackupInspectOutcome.Ready

            assertEquals(2, inspected.data.payload.classes.size)
            assertEquals(2, inspected.data.payload.members.size)

            DriveBackupManager.executeInspectedRestore(
                context = context,
                inspected = inspected.data,
                mode = RestoreMode.REPLACE_ALL,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            )

            val restoredClasses = db.kelasDao().getAllClassesSync()
            assertEquals(2, restoredClasses.size)
            val restoredA = restoredClasses.find { it.nama == "X Merdeka" }!!
            val restoredB = restoredClasses.find { it.nama == "XI Merdeka" }!!
            assertEquals(75_000L, restoredA.saldoAwal)
            assertTrue(restoredA.isArchived)
            assertEquals(300_000L, restoredB.saldoAwal)
            assertFalse(restoredB.isArchived)

            val restoredAMembers = db.memberDao().getMembersForClassSync(restoredA.id)
            assertEquals(2, restoredAMembers.size)
            assertFalse(restoredAMembers.first { it.studentName == "Budi" }.isActive)

            val restoredBSettings = db.classSettingsDao().getSettingsForClassSync(restoredB.id)!!
            assertTrue(restoredBSettings.presidentSignaturePath.isNotBlank())
            assertTrue(File(restoredBSettings.presidentSignaturePath).exists())

            // Backward compatibility: restore v2.4.0 JSON payload (schemaVersion = 4, no classes array)
            val v24Json = """
                {
                  "schemaVersion": 4,
                  "dbSchemaVersion": 5,
                  "exportedAtMillis": ${ymMillis(2026, Calendar.MARCH, 20)},
                  "transactions": [
                    {
                      "uuid": "legacy-240-uuid-1",
                      "type": "PEMASUKAN",
                      "title": "Iuran Legacy v2.4",
                      "amount": 15000,
                      "category": "IURAN_MINGGUAN",
                      "dateMillis": ${ymMillis(2026, Calendar.MARCH, 20)},
                      "personName": "Dina",
                      "notes": "Dari v2.4.0",
                      "receiptNumber": "KK/2026/0009"
                    }
                  ],
                  "studentRoster": ["Dina"]
                }
            """.trimIndent()

            val decodedV24 = BackupJsonCodec.decodePayload(v24Json)
            assertTrue(decodedV24.classes.isEmpty())

            val mergeRes = DriveBackupManager.restoreFromLocalJson(
                context = context,
                rawJson = v24Json,
                mode = RestoreMode.MERGE_MISSING,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            )
            assertTrue(mergeRes.isSuccess)
            val allTxsAfterLegacy = db.transactionDao().getAllTransactionsSync()
            assertTrue(allTxsAfterLegacy.any { it.uuid == "legacy-240-uuid-1" && it.receiptNumber == "KK/2026/0009" })
        } finally {
            db.close()
        }
    }

    @Test
    fun readOnlyHtmlReportExporter_isOfflineSafeEscapedAndNeverLeaksGuardianWaNumbers() {
        val month = YearMonthKey(2026, Calendar.MARCH)
        val secretWa = "6281234998877"
        val secretWaRaw = "081234998877"
        val tx = TransactionEntity(
            id = 1L,
            type = TransactionType.PEMASUKAN.name,
            title = "Iuran <script>alert(1)</script>",
            amount = 20_000L,
            category = KasCategory.IURAN_MINGGUAN.name,
            dateMillis = month.timestampForWeek(1),
            personName = "Andi & Budi",
            receiptNumber = "KK/2026/0001"
        )
        val matrix = DuesMatrixCalculator.calculate(
            roster = listOf("Andi & Budi", "Citra"),
            transactions = listOf(tx),
            monthlyTargetAmount = 20_000L,
            activeMonth = month,
            referenceCurrentMonth = month
        )
        val html = KasReadOnlyHtmlReportExporter.buildHtmlString(
            classTitle = "XI IPA 2 <script>",
            tahunAjaran = "2026/2027",
            schoolName = "SMAN 1 Nusantara",
            openingSaldo = 250_000L,
            isArchived = true,
            summary = KasSummary(totalIncome = 20_000L, totalExpense = 0L, balance = 270_000L, totalCount = 1),
            transactions = listOf(tx),
            paidPayers = listOf(PaidPayerSummary("Andi & Budi", 20_000L, 1)),
            unpaidMembers = listOf("Citra"),
            goals = listOf(GoalEntity(title = "Beli Proyektor", targetAmount = 1_000_000L, currentAmount = 400_000L)),
            matrixSummary = matrix,
            periodLabel = "Maret 2026",
            treasurerName = "Sari",
            presidentName = "Raka"
        )

        assertTrue(html.contains("LAPORAN BACA-SAJA"))
        assertTrue(html.contains("XI IPA 2 &lt;script&gt;"))
        assertTrue(html.contains("2026/2027"))
        assertTrue(html.contains("SMAN 1 Nusantara"))
        assertTrue(html.contains("Saldo Awal Kelas"))
        assertTrue(html.contains("250.000"))
        assertTrue(html.contains("Beli Proyektor"))
        assertTrue(html.contains("KK/2026/0001"))
        assertTrue(html.contains("Andi &amp; Budi"))
        assertTrue(html.contains("ARSIP"))

        // Offline & XSS security guarantees
        val lowerHtml = html.lowercase()
        assertFalse("Must never include executable <script tags", lowerHtml.contains("<script"))
        assertFalse("Must never reference external http:// CDN", lowerHtml.contains("http://"))
        assertFalse("Must never reference external https:// CDN", lowerHtml.contains("https://"))
        assertFalse(html.contains(secretWa))
        assertFalse(html.contains(secretWaRaw))
    }
}
