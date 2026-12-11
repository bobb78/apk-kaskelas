package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope

@Database(
    entities = [
        KelasEntity::class,
        ClassSettingsEntity::class,
        MemberEntity::class,
        TransactionEntity::class,
        GoalEntity::class,
        GoalContributionEntity::class,
        AuditLogEntity::class,
        CashOpnameEntity::class,
        BookLockEntity::class,
        MatrixHolidayEntity::class,
        MatrixExemptionEntity::class,
        MemberDuesOverrideEntity::class,
        ReceiptSequenceEntity::class,
        MemberContactEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class KasDatabase : RoomDatabase() {

    abstract fun kelasDao(): KelasDao
    abstract fun classSettingsDao(): ClassSettingsDao
    abstract fun memberDao(): MemberDao
    abstract fun transactionDao(): TransactionDao
    abstract fun goalDao(): GoalDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun cashOpnameDao(): CashOpnameDao
    abstract fun bookLockDao(): BookLockDao
    abstract fun matrixConfigDao(): MatrixConfigDao
    abstract fun receiptSequenceDao(): ReceiptSequenceDao
    abstract fun memberContactDao(): MemberContactDao

    companion object {
        const val DATABASE_NAME = "kas_kelas_clean_db"
        const val DATABASE_VERSION = 7

        @Volatile
        private var INSTANCE: KasDatabase? = null

        @Volatile
        private var INSTANCE_PATH: String? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN receiptUri TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `targetAmount` INTEGER NOT NULL,
                        `currentAmount` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `categoryLabel` TEXT NOT NULL,
                        `targetDateMillis` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_contributions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `goalId` INTEGER NOT NULL,
                        `contributorName` TEXT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `isWithdrawal` INTEGER NOT NULL,
                        `dateMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_goal_contributions_goalId` ON `goal_contributions` (`goalId`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN uuid TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    UPDATE transactions SET uuid = lower(
                        hex(randomblob(4)) || '-' ||
                        hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', 1 + (abs(random()) % 4), 1) ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6))
                    ) WHERE uuid = ''
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_uuid` ON `transactions` (`uuid`)"
                )

                db.execSQL(
                    "ALTER TABLE goals ADD COLUMN uuid TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    UPDATE goals SET uuid = lower(
                        hex(randomblob(4)) || '-' ||
                        hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', 1 + (abs(random()) % 4), 1) ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6))
                    ) WHERE uuid = ''
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_goals_uuid` ON `goals` (`uuid`)"
                )

                db.execSQL(
                    "ALTER TABLE goal_contributions ADD COLUMN uuid TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    UPDATE goal_contributions SET uuid = lower(
                        hex(randomblob(4)) || '-' ||
                        hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', 1 + (abs(random()) % 4), 1) ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6))
                    ) WHERE uuid = ''
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_goal_contributions_uuid` ON `goal_contributions` (`uuid`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN `deletedAt` INTEGER DEFAULT NULL"
                )
                db.execSQL(
                    """
                    UPDATE transactions SET uuid = lower(
                        hex(randomblob(4)) || '-' ||
                        hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', 1 + (abs(random()) % 4), 1) ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6))
                    ) WHERE uuid = ''
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE goals SET uuid = lower(
                        hex(randomblob(4)) || '-' ||
                        hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', 1 + (abs(random()) % 4), 1) ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6))
                    ) WHERE uuid = ''
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    UPDATE goal_contributions SET uuid = lower(
                        hex(randomblob(4)) || '-' ||
                        hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', 1 + (abs(random()) % 4), 1) ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6))
                    ) WHERE uuid = ''
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audit_log` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `timestampMillis` INTEGER NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `entityUuid` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `beforeJson` TEXT NOT NULL,
                        `afterJson` TEXT NOT NULL,
                        `reason` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_audit_log_uuid` ON `audit_log` (`uuid`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_audit_log_timestampMillis` ON `audit_log` (`timestampMillis`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cash_opname` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `opnameDateMillis` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `countedAmount` INTEGER NOT NULL,
                        `expectedAmount` INTEGER NOT NULL,
                        `differenceAmount` INTEGER NOT NULL,
                        `includeGoals` INTEGER NOT NULL,
                        `goalsBalanceAtTime` INTEGER NOT NULL,
                        `cashBalanceAtTime` INTEGER NOT NULL,
                        `denominationJson` TEXT NOT NULL,
                        `isManualTotal` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_cash_opname_uuid` ON `cash_opname` (`uuid`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_lock_state` (
                        `id` INTEGER NOT NULL,
                        `lockDateMillis` INTEGER,
                        `lockedAtMillis` INTEGER,
                        `lastReason` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `matrix_holidays` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `yearMonth` TEXT NOT NULL,
                        `weekNumber` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_holidays_uuid` ON `matrix_holidays` (`uuid`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_holidays_yearMonth_weekNumber` ON `matrix_holidays` (`yearMonth`, `weekNumber`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `matrix_exemptions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `studentKey` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `yearMonth` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_exemptions_uuid` ON `matrix_exemptions` (`uuid`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_exemptions_studentKey_yearMonth` ON `matrix_exemptions` (`studentKey`, `yearMonth`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `member_dues_overrides` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `studentKey` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `customMonthlyAmount` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_member_dues_overrides_uuid` ON `member_dues_overrides` (`uuid`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_member_dues_overrides_studentKey` ON `member_dues_overrides` (`studentKey`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE transactions ADD COLUMN `receiptNumber` TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `receipt_sequences` (
                        `year` INTEGER NOT NULL,
                        `lastNumber` INTEGER NOT NULL,
                        PRIMARY KEY(`year`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `member_contacts` (
                        `studentKey` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `guardianWaNumber` TEXT NOT NULL DEFAULT '',
                        `lastBilledDayKey` TEXT NOT NULL DEFAULT '',
                        `updatedAtMillis` INTEGER NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`studentKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_member_contacts_uuid` ON `member_contacts` (`uuid`)"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val nowMillis = System.currentTimeMillis()
                val ta = defaultAcademicYear(nowMillis)

                // 1. Create kelas, class_settings, members tables
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `kelas` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `nama` TEXT NOT NULL,
                        `tahunAjaran` TEXT NOT NULL DEFAULT '2025/2026',
                        `saldoAwal` INTEGER NOT NULL DEFAULT 0,
                        `archivedAt` INTEGER DEFAULT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_kelas_uuid` ON `kelas` (`uuid`)")

                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `kelas` (`id`, `uuid`, `nama`, `tahunAjaran`, `saldoAwal`, `archivedAt`, `createdAtMillis`, `updatedAtMillis`)
                    VALUES (1, 'default-kelas-uuid-1', 'Kas Kelas', ?, 0, NULL, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any>(ta, nowMillis, nowMillis)
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `class_settings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        `namaSekolah` TEXT NOT NULL DEFAULT '',
                        `monthlyTargetAmount` INTEGER NOT NULL DEFAULT 10000,
                        `customNote` TEXT NOT NULL DEFAULT 'Mohon segera melunasi iuran kas kelas bulan ini.',
                        `showWeek5` INTEGER NOT NULL DEFAULT 0,
                        `personalWaTemplate` TEXT NOT NULL DEFAULT '',
                        `treasurerNameLabel` TEXT NOT NULL DEFAULT 'Bendahara Kelas',
                        `presidentNameLabel` TEXT NOT NULL DEFAULT 'Ketua Kelas',
                        `treasurerSignaturePath` TEXT NOT NULL DEFAULT '',
                        `presidentSignaturePath` TEXT NOT NULL DEFAULT '',
                        `updatedAtMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_class_settings_uuid` ON `class_settings` (`uuid`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_class_settings_kelasId` ON `class_settings` (`kelasId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `members` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        `studentKey` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL DEFAULT 1,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_members_uuid` ON `members` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_members_kelasId` ON `members` (`kelasId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_members_kelasId_studentKey` ON `members` (`kelasId`, `studentKey`)")

                // 2. Rebuild transactions with kelasId FK + index
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `type` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `dateMillis` INTEGER NOT NULL,
                        `personName` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `receiptUri` TEXT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `deletedAt` INTEGER DEFAULT NULL,
                        `receiptNumber` TEXT NOT NULL DEFAULT '',
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `transactions_new` (`id`, `type`, `title`, `amount`, `category`, `dateMillis`, `personName`, `notes`, `receiptUri`, `uuid`, `deletedAt`, `receiptNumber`, `kelasId`)
                    SELECT `id`, `type`, `title`, `amount`, `category`, `dateMillis`, `personName`, `notes`, `receiptUri`, `uuid`, `deletedAt`, `receiptNumber`, 1 FROM `transactions`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `transactions`")
                db.execSQL("ALTER TABLE `transactions_new` RENAME TO `transactions`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_uuid` ON `transactions` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_kelasId` ON `transactions` (`kelasId`)")

                // 3. Rebuild goals (before goal_contributions FK)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goals_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `targetAmount` INTEGER NOT NULL,
                        `currentAmount` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `categoryLabel` TEXT NOT NULL,
                        `targetDateMillis` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `goals_new` (`id`, `title`, `targetAmount`, `currentAmount`, `iconKey`, `categoryLabel`, `targetDateMillis`, `createdAtMillis`, `notes`, `isCompleted`, `uuid`, `kelasId`)
                    SELECT `id`, `title`, `targetAmount`, `currentAmount`, `iconKey`, `categoryLabel`, `targetDateMillis`, `createdAtMillis`, `notes`, `isCompleted`, `uuid`, 1 FROM `goals`
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `_tmp_gc` AS SELECT `id`, `goalId`, `contributorName`, `amount`, `isWithdrawal`, `dateMillis`, `notes`, `uuid` FROM `goal_contributions`"
                )
                db.execSQL("DROP TABLE `goal_contributions`")
                db.execSQL("DROP TABLE `goals`")
                db.execSQL("ALTER TABLE `goals_new` RENAME TO `goals`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_goals_uuid` ON `goals` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goals_kelasId` ON `goals` (`kelasId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_contributions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `goalId` INTEGER NOT NULL,
                        `contributorName` TEXT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `isWithdrawal` INTEGER NOT NULL,
                        `dateMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `goal_contributions` (`id`, `goalId`, `contributorName`, `amount`, `isWithdrawal`, `dateMillis`, `notes`, `uuid`, `kelasId`)
                    SELECT `id`, `goalId`, `contributorName`, `amount`, `isWithdrawal`, `dateMillis`, `notes`, `uuid`, 1 FROM `_tmp_gc`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `_tmp_gc`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_goalId` ON `goal_contributions` (`goalId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_goal_contributions_uuid` ON `goal_contributions` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_kelasId` ON `goal_contributions` (`kelasId`)")

                // 4. Rebuild audit_log
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audit_log_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `timestampMillis` INTEGER NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `entityUuid` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `beforeJson` TEXT NOT NULL,
                        `afterJson` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `audit_log_new` (`id`, `uuid`, `timestampMillis`, `entityType`, `entityUuid`, `action`, `summary`, `beforeJson`, `afterJson`, `reason`, `kelasId`)
                    SELECT `id`, `uuid`, `timestampMillis`, `entityType`, `entityUuid`, `action`, `summary`, `beforeJson`, `afterJson`, `reason`, 1 FROM `audit_log`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `audit_log`")
                db.execSQL("ALTER TABLE `audit_log_new` RENAME TO `audit_log`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_audit_log_uuid` ON `audit_log` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_audit_log_timestampMillis` ON `audit_log` (`timestampMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_audit_log_kelasId` ON `audit_log` (`kelasId`)")

                // 5. Rebuild cash_opname
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cash_opname_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `opnameDateMillis` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `countedAmount` INTEGER NOT NULL,
                        `expectedAmount` INTEGER NOT NULL,
                        `differenceAmount` INTEGER NOT NULL,
                        `includeGoals` INTEGER NOT NULL,
                        `goalsBalanceAtTime` INTEGER NOT NULL,
                        `cashBalanceAtTime` INTEGER NOT NULL,
                        `denominationJson` TEXT NOT NULL,
                        `isManualTotal` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `cash_opname_new` (`id`, `uuid`, `opnameDateMillis`, `createdAtMillis`, `countedAmount`, `expectedAmount`, `differenceAmount`, `includeGoals`, `goalsBalanceAtTime`, `cashBalanceAtTime`, `denominationJson`, `isManualTotal`, `notes`, `kelasId`)
                    SELECT `id`, `uuid`, `opnameDateMillis`, `createdAtMillis`, `countedAmount`, `expectedAmount`, `differenceAmount`, `includeGoals`, `goalsBalanceAtTime`, `cashBalanceAtTime`, `denominationJson`, `isManualTotal`, `notes`, 1 FROM `cash_opname`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `cash_opname`")
                db.execSQL("ALTER TABLE `cash_opname_new` RENAME TO `cash_opname`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cash_opname_uuid` ON `cash_opname` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cash_opname_kelasId` ON `cash_opname` (`kelasId`)")

                // 6. Rebuild book_lock_state
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_lock_state_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `lockDateMillis` INTEGER,
                        `lockedAtMillis` INTEGER,
                        `lastReason` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `book_lock_state_new` (`id`, `lockDateMillis`, `lockedAtMillis`, `lastReason`, `updatedAtMillis`, `kelasId`)
                    SELECT `id`, `lockDateMillis`, `lockedAtMillis`, `lastReason`, `updatedAtMillis`, 1 FROM `book_lock_state`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `book_lock_state`")
                db.execSQL("ALTER TABLE `book_lock_state_new` RENAME TO `book_lock_state`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_book_lock_state_kelasId` ON `book_lock_state` (`kelasId`)")

                // 7. Rebuild matrix_holidays
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `matrix_holidays_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `yearMonth` TEXT NOT NULL,
                        `weekNumber` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `matrix_holidays_new` (`id`, `uuid`, `yearMonth`, `weekNumber`, `createdAtMillis`, `kelasId`)
                    SELECT `id`, `uuid`, `yearMonth`, `weekNumber`, `createdAtMillis`, 1 FROM `matrix_holidays`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `matrix_holidays`")
                db.execSQL("ALTER TABLE `matrix_holidays_new` RENAME TO `matrix_holidays`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_holidays_uuid` ON `matrix_holidays` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_matrix_holidays_kelasId` ON `matrix_holidays` (`kelasId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_holidays_kelasId_yearMonth_weekNumber` ON `matrix_holidays` (`kelasId`, `yearMonth`, `weekNumber`)")

                // 8. Rebuild matrix_exemptions
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `matrix_exemptions_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `studentKey` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `yearMonth` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `matrix_exemptions_new` (`id`, `uuid`, `studentKey`, `studentName`, `yearMonth`, `reason`, `createdAtMillis`, `kelasId`)
                    SELECT `id`, `uuid`, `studentKey`, `studentName`, `yearMonth`, `reason`, `createdAtMillis`, 1 FROM `matrix_exemptions`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `matrix_exemptions`")
                db.execSQL("ALTER TABLE `matrix_exemptions_new` RENAME TO `matrix_exemptions`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_exemptions_uuid` ON `matrix_exemptions` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_matrix_exemptions_kelasId` ON `matrix_exemptions` (`kelasId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_matrix_exemptions_kelasId_studentKey_yearMonth` ON `matrix_exemptions` (`kelasId`, `studentKey`, `yearMonth`)")

                // 9. Rebuild member_dues_overrides
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `member_dues_overrides_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `studentKey` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `customMonthlyAmount` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `member_dues_overrides_new` (`id`, `uuid`, `studentKey`, `studentName`, `customMonthlyAmount`, `updatedAtMillis`, `kelasId`)
                    SELECT `id`, `uuid`, `studentKey`, `studentName`, `customMonthlyAmount`, `updatedAtMillis`, 1 FROM `member_dues_overrides`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `member_dues_overrides`")
                db.execSQL("ALTER TABLE `member_dues_overrides_new` RENAME TO `member_dues_overrides`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_member_dues_overrides_uuid` ON `member_dues_overrides` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_member_dues_overrides_kelasId` ON `member_dues_overrides` (`kelasId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_member_dues_overrides_kelasId_studentKey` ON `member_dues_overrides` (`kelasId`, `studentKey`)")

                // 10. Rebuild receipt_sequences
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `receipt_sequences_new` (
                        `year` INTEGER NOT NULL,
                        `lastNumber` INTEGER NOT NULL,
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `receipt_sequences_new` (`year`, `lastNumber`, `kelasId`)
                    SELECT `year`, `lastNumber`, 1 FROM `receipt_sequences`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `receipt_sequences`")
                db.execSQL("ALTER TABLE `receipt_sequences_new` RENAME TO `receipt_sequences`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_receipt_sequences_kelasId` ON `receipt_sequences` (`kelasId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_receipt_sequences_kelasId_year` ON `receipt_sequences` (`kelasId`, `year`)")

                // 11. Rebuild member_contacts
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `member_contacts_new` (
                        `studentKey` TEXT NOT NULL,
                        `studentName` TEXT NOT NULL,
                        `guardianWaNumber` TEXT NOT NULL DEFAULT '',
                        `lastBilledDayKey` TEXT NOT NULL DEFAULT '',
                        `updatedAtMillis` INTEGER NOT NULL,
                        `uuid` TEXT NOT NULL DEFAULT '',
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `kelasId` INTEGER NOT NULL DEFAULT 1,
                        FOREIGN KEY(`kelasId`) REFERENCES `kelas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `member_contacts_new` (`studentKey`, `studentName`, `guardianWaNumber`, `lastBilledDayKey`, `updatedAtMillis`, `uuid`, `kelasId`)
                    SELECT `studentKey`, `studentName`, `guardianWaNumber`, `lastBilledDayKey`, `updatedAtMillis`, `uuid`, 1 FROM `member_contacts`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `member_contacts`")
                db.execSQL("ALTER TABLE `member_contacts_new` RENAME TO `member_contacts`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_member_contacts_uuid` ON `member_contacts` (`uuid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_member_contacts_kelasId` ON `member_contacts` (`kelasId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_member_contacts_kelasId_studentKey` ON `member_contacts` (`kelasId`, `studentKey`)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_kelasId_deletedAt_dateMillis` ON `transactions` (`kelasId`, `deletedAt`, `dateMillis`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_audit_log_kelasId_timestampMillis` ON `audit_log` (`kelasId`, `timestampMillis`)"
                )
            }
        }

        val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7
        )

        fun getDatabase(context: Context, scope: CoroutineScope? = null): KasDatabase {
            val appContext = context.applicationContext ?: context
            val dbFile = appContext.getDatabasePath(DATABASE_NAME)
            val targetPath = runCatching { dbFile.canonicalPath }.getOrDefault(dbFile.absolutePath)
            val existing = INSTANCE
            if (existing != null && INSTANCE_PATH == targetPath && existing.isOpen) {
                return existing
            }
            return synchronized(this) {
                val current = INSTANCE
                if (current != null && INSTANCE_PATH == targetPath && current.isOpen) {
                    current
                } else {
                    if (current != null) {
                        runCatching { current.close() }
                        INSTANCE = null
                        INSTANCE_PATH = null
                    }
                    DatabaseSafetyManager.prepareDatabaseBeforeOpen(
                        context = appContext,
                        dbName = DATABASE_NAME,
                        targetVersion = DATABASE_VERSION
                    )
                    val instance = Room.databaseBuilder(
                        appContext,
                        KasDatabase::class.java,
                        DATABASE_NAME
                    )
                        .addMigrations(*ALL_MIGRATIONS)
                        .addCallback(object : Callback() {
                            override fun onCreate(db: SupportSQLiteDatabase) {
                                super.onCreate(db)
                                val now = System.currentTimeMillis()
                                val ta = defaultAcademicYear(now)
                                db.execSQL(
                                    """
                                    INSERT OR IGNORE INTO `kelas` (`id`, `uuid`, `nama`, `tahunAjaran`, `saldoAwal`, `archivedAt`, `createdAtMillis`, `updatedAtMillis`)
                                    VALUES (1, 'default-kelas-uuid-1', 'Kas Kelas', ?, 0, NULL, ?, ?)
                                    """.trimIndent(),
                                    arrayOf<Any>(ta, now, now)
                                )
                            }
                        })
                        .build()
                    INSTANCE = instance
                    INSTANCE_PATH = targetPath
                    instance
                }
            }
        }

        fun getInstanceOrNull(): KasDatabase? = INSTANCE

        fun resetInstance() {
            synchronized(this) {
                runCatching { INSTANCE?.close() }
                INSTANCE = null
                INSTANCE_PATH = null
            }
        }
    }
}
