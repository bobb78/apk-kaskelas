package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import com.example.data.AuditAction
import com.example.data.AuditSnapshotCodec
import com.example.data.CashOpnameDenominations
import com.example.data.CashOpnameEntity
import com.example.data.GoalEntity
import com.example.data.KasCategory
import com.example.data.KasDatabase
import com.example.data.KasPdfExporter
import com.example.data.KasRepository
import com.example.data.MatrixExemptionEntity
import com.example.data.MatrixHolidayEntity
import com.example.data.MemberDuesOverrideEntity
import com.example.data.MonthlyPeriodSaldo
import com.example.data.ReceiptImageStorage
import com.example.data.RepoActionResult
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.KasReminderManager
import com.example.reminder.WeekCellStatus
import com.example.reminder.YearMonthKey
import com.example.ui.KasSummary
import com.example.ui.KasTrashContent
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    qualifiers = RobolectricDeviceQualifiers.Pixel8,
    sdk = [36],
    shadows = [ShadowPdfDocument::class, ShadowPdfDocumentPage::class]
)
class AuditAccuracyV230Test {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        KasDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @get:Rule
    val composeTestRule = createComposeRule()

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
        KasDatabase.resetInstance()
    }

    @After
    fun tearDown() {
        KasDatabase.resetInstance()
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
    fun migrationV3ToV4_preservesAllDataAndCreatesAuditAccuracyTables() = runBlocking {
        val dbName = "migration_v3_to_v4_${System.currentTimeMillis()}.db"
        val dbV3: SupportSQLiteDatabase = migrationHelper.createDatabase(dbName, 3)
        dbV3.execSQL(
            "INSERT INTO transactions (id, uuid, type, title, amount, category, dateMillis, personName, notes, receiptUri) " +
                "VALUES (1, 'tx-uuid-v3-1', 'PEMASUKAN', 'Iuran Lama v3', 20000, 'IURAN_MINGGUAN', 1760000000000, 'Andi', 'Catatan v3', '')"
        )
        dbV3.execSQL(
            "INSERT INTO transactions (id, uuid, type, title, amount, category, dateMillis, personName, notes, receiptUri) " +
                "VALUES (2, '', 'PENGELUARAN', 'Beli Spidol', 5000, 'ATK_KELAS', 1760080000000, 'Budi', '', '')"
        )
        dbV3.execSQL(
            "INSERT INTO goals (id, uuid, title, targetAmount, currentAmount, iconKey, categoryLabel, targetDateMillis, createdAtMillis, notes, isCompleted) " +
                "VALUES (1, 'goal-uuid-1', 'Study Tour', 500000, 100000, 'acara_kelas', 'Acara', NULL, 1760000000000, '', 0)"
        )
        dbV3.execSQL(
            "INSERT INTO goal_contributions (id, uuid, goalId, contributorName, amount, isWithdrawal, dateMillis, notes) " +
                "VALUES (1, 'contrib-uuid-1', 1, 'Andi', 100000, 0, 1760000010000, 'Setor')"
        )
        dbV3.close()

        val migrated = migrationHelper.runMigrationsAndValidate(
            dbName,
            4,
            true,
            KasDatabase.MIGRATION_2_3,
            KasDatabase.MIGRATION_3_4
        )
        migrated.close()

        val db = Room.databaseBuilder(context, KasDatabase::class.java, dbName)
            .addMigrations(*KasDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val txs = db.transactionDao().getAllTransactionsSync()
            assertEquals(2, txs.size)
            assertEquals("tx-uuid-v3-1", txs.first { it.id == 1L }.uuid)
            assertTrue(txs.first { it.id == 2L }.uuid.isNotBlank())
            assertTrue(txs.all { it.deletedAt == null })
            assertEquals(1, db.goalDao().getAllGoalsSync().size)
            assertEquals(1, db.goalDao().getAllContributionsSync().size)
            assertTrue(db.auditLogDao().getAllLogsSync().isEmpty())
            assertTrue(db.cashOpnameDao().getAllOpnamesSync().isEmpty())
            assertNull(db.bookLockDao().getBookLockSync())
        } finally {
            db.close()
            File(context.getDatabasePath(dbName).absolutePath).delete()
        }
    }

    @Test
    fun softDeleteTongSampah_excludesFromBalanceAndRestoresOrPurgesWithReceiptCleanup() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            val sharedReceipt = File(ReceiptImageStorage.getReceiptsDirectory(context), "shared_nota.jpg").apply {
                parentFile?.mkdirs()
                writeText("fake-jpg-1")
            }.absolutePath
            val soloReceipt = File(ReceiptImageStorage.getReceiptsDirectory(context), "solo_nota.jpg").apply {
                parentFile?.mkdirs()
                writeText("fake-jpg-2")
            }.absolutePath

            val t1Id = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Kas Masuk 1",
                    amount = 50_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 5),
                    receiptUri = sharedReceipt
                )
            ) as RepoActionResult.Success).data
            val t1 = repo.getById(t1Id)!!

            val t2Id = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Kas Masuk 2",
                    amount = 20_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 6),
                    receiptUri = soloReceipt
                )
            ) as RepoActionResult.Success).data
            val t2 = repo.getById(t2Id)!!

            val t3Id = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PENGELUARAN.name,
                    title = "Beli Sapu",
                    amount = 10_000L,
                    category = KasCategory.KEBERSIHAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 7),
                    receiptUri = sharedReceipt
                )
            ) as RepoActionResult.Success).data
            assertNotNull(repo.getById(t3Id))

            // Baseline balance: 50k + 20k - 10k = 60k
            val allActive0 = repo.allTransactions.first()
            assertEquals(3, allActive0.size)
            assertEquals(60_000L, allActive0.sumOf { if (it.isIncome) it.amount else -it.amount })

            // Soft delete t2 (20k) -> balance becomes 40k (same as if t2 did not exist)
            val delRes = repo.softDeleteTransactionSafely(t2)
            assertTrue(delRes is RepoActionResult.Success)
            val activeAfterSoftDelete = repo.allTransactions.first()
            assertEquals(2, activeAfterSoftDelete.size)
            assertEquals(40_000L, activeAfterSoftDelete.sumOf { if (it.isIncome) it.amount else -it.amount })

            val trashed = repo.trashedTransactions.first()
            assertEquals(1, trashed.size)
            assertEquals(t2.id, trashed.first().id)

            // Restore from trash -> balance back to 60k + PULIHKAN logged
            val restoreRes = repo.restoreFromTrashSafely(t2.id)
            assertTrue(restoreRes is RepoActionResult.Success)
            assertEquals(60_000L, repo.allTransactions.first().sumOf { if (it.isIncome) it.amount else -it.amount })
            val actions = repo.allAuditLogs.first().map { it.action }
            assertTrue(actions.contains(AuditAction.HAPUS.name))
            assertTrue(actions.contains(AuditAction.PULIHKAN.name))

            // Permanent delete of t2 deletes soloReceipt; purge after 30 days on t1 keeps sharedReceipt used by t3
            assertTrue(repo.softDeleteTransactionSafely(t2) is RepoActionResult.Success)
            assertTrue(repo.permanentlyDeleteFromTrashSafely(t2.id) is RepoActionResult.Success)
            assertFalse("Unreferenced solo receipt should be deleted", File(soloReceipt).exists())

            assertTrue(repo.softDeleteTransactionSafely(t1) is RepoActionResult.Success)
            val purged = repo.purgeExpiredTrash(
                retentionDays = 30,
                nowMillis = System.currentTimeMillis() + 31L * 86_400_000L
            )
            assertEquals(1, purged)
            assertTrue("Shared receipt referenced by active t3 must stay", File(sharedReceipt).exists())
        } finally {
            db.close()
        }
    }

    @Test
    fun auditLog_capturesBeforeAfterDiff_andIsAppendOnly() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            val insertedId = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Andi",
                    amount = 50_000L,
                    category = KasCategory.IURAN_BULANAN.name,
                    dateMillis = ymMillis(2026, Calendar.APRIL, 2),
                    personName = "Andi"
                )
            ) as RepoActionResult.Success).data
            val inserted = repo.getById(insertedId)!!

            val updated = inserted.copy(amount = 55_000L)
            assertTrue(repo.updateTransactionSafely(updated) is RepoActionResult.Success)

            val logs = db.auditLogDao().getAllLogsSync()
            val editLog = logs.first { it.action == AuditAction.UBAH.name }
            val diffText = AuditSnapshotCodec.formatConciseDiff(editLog).joinToString(" | ")
            assertTrue("Expected Nominal diff, got: $diffText", diffText.contains("Nominal") && diffText.contains("50.000") && diffText.contains("55.000"))

            // AuditLogDao is strictly append-only (no update/delete methods exposed)
            val methodNames = db.auditLogDao()::class.java.methods.map { it.name }
            assertFalse(methodNames.any { it.contains("delete", ignoreCase = true) || it.contains("update", ignoreCase = true) })
        } finally {
            db.close()
        }
    }

    @Test
    fun tutupBuku_blocksAllMutationPaths_andUnlockRequiresReason_andMonthlyPdfShowsSaldoAwalAkhir() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            val janId = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Saldo Awal Jan",
                    amount = 100_000L,
                    category = KasCategory.IURAN_BULANAN.name,
                    dateMillis = ymMillis(2026, Calendar.JANUARY, 15)
                )
            ) as RepoActionResult.Success).data
            val janTx = repo.getById(janId)!!

            val febInId = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Masuk Feb",
                    amount = 40_000L,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = ymMillis(2026, Calendar.FEBRUARY, 10)
                )
            ) as RepoActionResult.Success).data
            val febIn = repo.getById(febInId)!!

            val febOutId = (repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PENGELUARAN.name,
                    title = "Keluar Feb",
                    amount = 15_000L,
                    category = KasCategory.ATK_KELAS.name,
                    dateMillis = ymMillis(2026, Calendar.FEBRUARY, 18)
                )
            ) as RepoActionResult.Success).data
            val febOut = repo.getById(febOutId)!!

            val goalId = repo.insertGoal(
                GoalEntity(
                    title = "Lomba Kelas",
                    targetAmount = 200_000L,
                    currentAmount = 0L
                )
            )

            assertTrue(repo.softDeleteTransactionSafely(janTx) is RepoActionResult.Success)

            // Lock book up to end of Feb 2026
            val febEnd = KasRepository.monthEndMillis(YearMonthKey(2026, Calendar.FEBRUARY))
            val lockRes = repo.lockBookToDateSafely(febEnd, "Tutup buku Februari 2026")
            assertTrue(lockRes is RepoActionResult.Success)
            assertNotNull(repo.checkDateNotLocked(febIn.dateMillis))
            assertNull(repo.checkDateNotLocked(ymMillis(2026, Calendar.MARCH, 1)))

            // 1. Insert on locked date blocked
            assertTrue(
                repo.insertTransactionSafely(
                    TransactionEntity(
                        type = TransactionType.PEMASUKAN.name,
                        title = "Terlarang",
                        amount = 5_000L,
                        category = KasCategory.PEMASUKAN_LAIN.name,
                        dateMillis = ymMillis(2026, Calendar.FEBRUARY, 20)
                    )
                ) is RepoActionResult.BlockedByLock
            )
            // 2. Update locked transaction blocked (even moving date forward)
            assertTrue(repo.updateTransactionSafely(febIn.copy(amount = 99_000L)) is RepoActionResult.BlockedByLock)
            assertTrue(repo.updateTransactionSafely(febIn.copy(dateMillis = ymMillis(2026, Calendar.MARCH, 2))) is RepoActionResult.BlockedByLock)
            // 3. Soft delete locked transaction blocked
            assertTrue(repo.softDeleteTransactionSafely(febOut) is RepoActionResult.BlockedByLock)
            // 4. Restore locked trashed transaction blocked
            assertTrue(repo.restoreFromTrashSafely(janTx.id) is RepoActionResult.BlockedByLock)
            // 5. Batch insert containing locked date blocked
            assertTrue(
                repo.insertTransactionsBatchSafely(
                    listOf(
                        TransactionEntity(
                            type = TransactionType.PEMASUKAN.name,
                            title = "Batch Lock",
                            amount = 5_000L,
                            category = KasCategory.IURAN_MINGGUAN.name,
                            dateMillis = ymMillis(2026, Calendar.FEBRUARY, 25),
                            personName = "Siti"
                        )
                    ),
                    "Test Batch"
                ) is RepoActionResult.BlockedByLock
            )
            // 6. Matrix holiday & exemption inside locked month blocked
            assertTrue(repo.toggleMatrixHolidaySafely("2026-02", 2) is RepoActionResult.BlockedByLock)
            assertTrue(repo.setStudentExemptionSafely("Siti", "2026-02", "Sakit") is RepoActionResult.BlockedByLock)
            // 7. Opname adjustment on locked date blocked
            assertTrue(
                repo.createOpnameAdjustmentTransactionSafely(5_000L, ymMillis(2026, Calendar.FEBRUARY, 28), "Selisih") is RepoActionResult.BlockedByLock
            )
            // 8. Goal contribution on locked date blocked
            assertTrue(
                repo.recordGoalContributionSafely(
                    goalId = goalId,
                    contributorName = "Siti",
                    amount = 10_000L,
                    isWithdrawal = false,
                    dateMillis = ymMillis(2026, Calendar.FEBRUARY, 20),
                    notes = "Lock test"
                ) is RepoActionResult.BlockedByLock
            )

            // Unlock requires mandatory reason
            assertTrue(repo.unlockBookSafely("   ") is RepoActionResult.Error)
            assertTrue(repo.unlockBookSafely("Revisi nota tertinggal") is RepoActionResult.Success)
            val logsAfterUnlock = db.auditLogDao().getAllLogsSync()
            assertTrue(logsAfterUnlock.any { it.action == AuditAction.KUNCI.name })
            assertTrue(logsAfterUnlock.any { it.action == AuditAction.BUKA_KUNCI.name && it.reason.contains("Revisi nota tertinggal") })

            // Restoring janTx succeeds after unlock
            assertTrue(repo.restoreFromTrashSafely(janTx.id) is RepoActionResult.Success)

            // Monthly PDF with Saldo Awal & Saldo Akhir renders without error
            val bos = ByteArrayOutputStream()
            KasPdfExporter.writePdfToOutputStream(
                outputStream = bos,
                summary = KasSummary(totalIncome = 40_000L, totalExpense = 15_000L, balance = 25_000L, totalCount = 2),
                transactions = listOf(febIn, febOut),
                paidPayers = emptyList(),
                unpaidMembers = emptyList(),
                periodLabel = "Bulan Februari 2026",
                periodSaldo = MonthlyPeriodSaldo(
                    monthLabel = "Februari 2026",
                    openingBalance = 100_000L,
                    monthIncome = 40_000L,
                    monthExpense = 15_000L,
                    closingBalance = 125_000L
                )
            )
            assertTrue("Generated PDF should be non-empty", bos.size() > 100)
        } finally {
            db.close()
        }
    }

    @Test
    fun opnameKas_denominationsAndIncludeGoalsAndSeparateAdjustment() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Kas Awal",
                    amount = 100_000L,
                    category = KasCategory.IURAN_BULANAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 2)
                )
            )
            val denom = CashOpnameDenominations(
                d100000 = 1,
                d50000 = 1,
                d10000 = 2,
                c1000 = 3,
                c500 = 1
            )
            assertEquals(173_500L, denom.totalAmount)

            val opname = CashOpnameEntity(
                opnameDateMillis = ymMillis(2026, Calendar.MARCH, 10),
                countedAmount = denom.totalAmount,
                expectedAmount = 150_000L,
                differenceAmount = 23_500L,
                includeGoals = true,
                goalsBalanceAtTime = 50_000L,
                cashBalanceAtTime = 100_000L,
                denominationJson = denom.toJsonString(),
                isManualTotal = false,
                notes = "Hitung fisik mingguan"
            )
            val saveRes = repo.saveOpnameSafely(opname)
            assertTrue(saveRes is RepoActionResult.Success)

            // Saving opname must NOT automatically change ledger transaction balance
            assertEquals(100_000L, repo.allTransactions.first().sumOf { if (it.isIncome) it.amount else -it.amount })

            // Separate adjustment creates PENYESUAIAN_OPNAME transaction
            val adjRes = repo.createOpnameAdjustmentTransactionSafely(
                differenceAmount = 23_500L,
                dateMillis = ymMillis(2026, Calendar.MARCH, 10),
                notes = "Selisih uang koin"
            )
            assertTrue(adjRes is RepoActionResult.Success)
            val allTxs = repo.allTransactions.first()
            assertEquals(123_500L, allTxs.sumOf { if (it.isIncome) it.amount else -it.amount })
            assertTrue(allTxs.any { it.category == KasCategory.PENYESUAIAN_OPNAME.name })
        } finally {
            db.close()
        }
    }

    @Test
    fun matriksFleksibel_week5HolidayExemptionPartialSwipePayAndOverride_plusLegacyParity() {
        val month = YearMonthKey(2026, Calendar.MARCH)
        val roster = listOf("Andi", "Budi", "Citra")
        val initialTxs = listOf(
            TransactionEntity(
                id = 1L,
                type = TransactionType.PEMASUKAN.name,
                title = "Cicil M1",
                amount = 3_000L,
                category = KasCategory.IURAN_MINGGUAN.name,
                dateMillis = month.timestampForWeek(1),
                personName = "Andi"
            )
        )

        // Legacy parity baseline: showWeek5 = false, no holidays/exemptions/overrides
        val legacySummary = DuesMatrixCalculator.calculate(
            roster = roster,
            transactions = initialTxs,
            monthlyTargetAmount = 20_000L,
            activeMonth = month,
            referenceCurrentMonth = month
        )
        assertEquals(4, legacySummary.rows.first().activeMonth.weekStatuses.size)
        assertFalse(legacySummary.showWeek5)
        val andiLegacy = legacySummary.rows.first { it.studentName == "Andi" }
        assertEquals(WeekCellStatus.PARTIAL, andiLegacy.activeMonth.weekDetails[0].status)
        assertEquals("Sebagian (Rp3.000 dari Rp5.000)", andiLegacy.activeMonth.weekDetails[0].formattedPartialLabel())
        assertEquals(17_000L, DuesMatrixCalculator.calculateSwipePayFullRemainingAmount(andiLegacy).second)

        // Flexible mode: Week 5 ON, M2 Libur, Budi Exempted, Citra custom override 40_000L
        val flexSummary = DuesMatrixCalculator.calculate(
            roster = roster,
            transactions = initialTxs,
            monthlyTargetAmount = 20_000L,
            activeMonth = month,
            referenceCurrentMonth = month,
            showWeek5 = true,
            holidays = listOf(MatrixHolidayEntity(yearMonth = month.toStorageString(), weekNumber = 2)),
            exemptions = listOf(MatrixExemptionEntity(studentKey = "budi", studentName = "Budi", yearMonth = month.toStorageString(), reason = "Sakit")),
            overrides = listOf(MemberDuesOverrideEntity(studentKey = "citra", studentName = "Citra", customMonthlyAmount = 40_000L))
        )
        assertTrue(flexSummary.showWeek5)
        val andiFlex = flexSummary.rows.first { it.studentName == "Andi" }
        assertEquals(5, andiFlex.activeMonth.weekStatuses.size)
        assertEquals(WeekCellStatus.HOLIDAY, andiFlex.activeMonth.weekStatuses[1])
        // 4 active out of 5 weeks => proportional 20_000 * 4 / 5 = 16_000
        assertEquals(16_000L, andiFlex.activeMonth.targetAmount)
        assertEquals(13_000L, DuesMatrixCalculator.calculateSwipePayFullRemainingAmount(andiFlex).second)

        val budiFlex = flexSummary.rows.first { it.studentName == "Budi" }
        assertTrue(budiFlex.activeMonth.isExempted)
        assertEquals(0L, budiFlex.arrearsAmount)
        assertTrue(budiFlex.activeMonth.weekStatuses.contains(WeekCellStatus.EXEMPTED))

        val citraFlex = flexSummary.rows.first { it.studentName == "Citra" }
        // Custom 40_000 with 4 active out of 5 => 32_000 target
        assertEquals(40_000L, citraFlex.customMonthlyTarget)
        assertEquals(32_000L, citraFlex.activeMonth.targetAmount)
    }

    @Test
    fun backupRestore_v230ZipRoundTripAndV220JsonCompatibility() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = KasRepository.fromDatabase(context, db)
            KasReminderManager.saveStudentRoster(context, listOf("Andi", "Budi"))

            repo.insertTransactionSafely(
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "Iuran Maret",
                    amount = 20_000L,
                    category = KasCategory.IURAN_BULANAN.name,
                    dateMillis = ymMillis(2026, Calendar.MARCH, 4),
                    personName = "Andi"
                )
            )
            repo.saveOpnameSafely(
                CashOpnameEntity(
                    opnameDateMillis = ymMillis(2026, Calendar.MARCH, 5),
                    countedAmount = 20_000L,
                    expectedAmount = 20_000L,
                    differenceAmount = 0L,
                    includeGoals = true,
                    goalsBalanceAtTime = 0L,
                    cashBalanceAtTime = 20_000L,
                    denominationJson = "",
                    isManualTotal = true,
                    notes = "Sesuai"
                )
            )
            repo.toggleMatrixHolidaySafely("2026-03", 2)
            repo.setStudentExemptionSafely("Budi", "2026-03", "Piket lomba")
            repo.setMemberDuesOverrideSafely("Andi", 30_000L)

            val (zipBytes, manifest) = DriveBackupManager.createLocalZipBackup(
                context = context,
                password = null,
                saveToArchive = false,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            ).getOrThrow()
            assertEquals(1, manifest.transactionCount)
            assertEquals(1, manifest.opnameCount)
            assertTrue(manifest.auditLogCount >= 1)

            // Wipe ALL DB tables then restore v2.3.0 ZIP in REPLACE_ALL mode
            db.clearAllTables()
            val inspected = DriveBackupManager.inspectBackupBytes(
                context = context,
                rawBytes = zipBytes,
                sourceLabel = "backup_v23.zip",
                password = null,
                dao = db.transactionDao(),
                goalDao = db.goalDao()
            )
            assertTrue(inspected is BackupInspectOutcome.Ready)
            val ready = inspected as BackupInspectOutcome.Ready
            assertFalse(ready.data.payload.auditLogs.isEmpty())
            assertEquals(1, ready.data.payload.cashOpnames.size)
            assertEquals(1, ready.data.payload.matrixHolidays.size)
            assertEquals(1, ready.data.payload.matrixExemptions.size)
            assertEquals(1, ready.data.payload.memberOverrides.size)

            DriveBackupManager.executeInspectedRestore(
                context = context,
                inspected = ready.data,
                mode = RestoreMode.REPLACE_ALL,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            )
            assertEquals(1, db.transactionDao().getAllTransactionsSync().size)
            assertEquals(1, db.cashOpnameDao().getAllOpnamesSync().size)
            assertEquals(1, db.matrixConfigDao().getHolidaysSync().size)
            assertEquals(1, db.matrixConfigDao().getExemptionsSync().size)
            assertEquals(1, db.matrixConfigDao().getOverridesSync().size)

            // Verify legacy v2.2.0 JSON backup without v2.3.0 tables restores cleanly via MERGE_MISSING
            val v22Json = """
                {
                  "schemaVersion": 2,
                  "dbSchemaVersion": 3,
                  "exportedAtMillis": ${ymMillis(2026, Calendar.APRIL, 1)},
                  "transactions": [
                    {
                      "uuid": "legacy-220-uuid-1",
                      "type": "PEMASUKAN",
                      "title": "Iuran Legacy v2.2",
                      "amount": 25000,
                      "category": "IURAN_BULANAN",
                      "dateMillis": ${ymMillis(2026, Calendar.APRIL, 1)},
                      "personName": "Budi",
                      "notes": "Dari v2.2.0"
                    }
                  ],
                  "studentRoster": ["Andi", "Budi"]
                }
            """.trimIndent()
            val mergeResult = DriveBackupManager.restoreFromLocalJson(
                context = context,
                rawJson = v22Json,
                mode = RestoreMode.MERGE_MISSING,
                dao = db.transactionDao(),
                goalDao = db.goalDao(),
                database = db
            )
            assertTrue(mergeResult.isSuccess)
            assertEquals(2, db.transactionDao().getAllTransactionsSync().size)
            assertTrue(BackupJsonCodec.decodePayload(v22Json).auditLogs.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun trashScreenUi_rendersIndonesianRestoreAndPermanentDeleteButtons() {
        composeTestRule.setContent {
            MyApplicationTheme {
                KasTrashContent(
                    trashedTransactions = listOf(
                        TransactionEntity(
                            id = 10L,
                            type = TransactionType.PENGELUARAN.name,
                            title = "Nota Salah Input",
                            amount = 15_000L,
                            category = KasCategory.ATK_KELAS.name,
                            dateMillis = ymMillis(2026, Calendar.MARCH, 8),
                            deletedAt = ymMillis(2026, Calendar.MARCH, 9)
                        )
                    ),
                    onNavigateBack = {},
                    onRestore = {},
                    onPermanentDelete = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("kas_trash_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("trash_restore_10").assertIsDisplayed()
        composeTestRule.onNodeWithTag("trash_delete_forever_10").assertIsDisplayed()
    }
}
