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
    version = 5,
    exportSchema = true
)
abstract class KasDatabase : RoomDatabase() {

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
        const val DATABASE_VERSION = 5

        @Volatile
        private var INSTANCE: KasDatabase? = null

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

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

        fun getDatabase(context: Context, scope: CoroutineScope? = null): KasDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    DatabaseSafetyManager.prepareDatabaseBeforeOpen(
                        context = context.applicationContext,
                        dbName = DATABASE_NAME,
                        targetVersion = DATABASE_VERSION
                    )
                    val instance = Room.databaseBuilder(
                        context.applicationContext,
                        KasDatabase::class.java,
                        DATABASE_NAME
                    )
                        .addMigrations(*ALL_MIGRATIONS)
                        .build()
                    INSTANCE = instance
                    instance
                }
            }
        }

        fun getInstanceOrNull(): KasDatabase? = INSTANCE

        fun resetInstance() {
            synchronized(this) {
                runCatching { INSTANCE?.close() }
                INSTANCE = null
            }
        }
    }
}
