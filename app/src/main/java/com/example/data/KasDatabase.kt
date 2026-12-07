package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope

@Database(
    entities = [TransactionEntity::class, GoalEntity::class, GoalContributionEntity::class],
    version = 3,
    exportSchema = true
)
abstract class KasDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao
    abstract fun goalDao(): GoalDao

    companion object {
        const val DATABASE_NAME = "kas_kelas_clean_db"
        const val DATABASE_VERSION = 3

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

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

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

        fun resetInstance() {
            synchronized(this) {
                runCatching { INSTANCE?.close() }
                INSTANCE = null
            }
        }
    }
}
