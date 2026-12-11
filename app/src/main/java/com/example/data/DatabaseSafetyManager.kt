package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.diagnostics.LocalDiagnosticsLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class DbSnapshotInfo(
    val name: String,
    val path: String,
    val createdAtMillis: Long,
    val sizeBytes: Long,
    val kind: String // "pre_migration" or "pre_restore"
)

sealed class DatabaseInitState {
    data object Ready : DatabaseInitState()
    data class MigrationFailed(
        val errorMessage: String,
        val diskUserVersion: Int,
        val preMigrationSnapshots: List<DbSnapshotInfo>,
        val preRestoreSnapshots: List<DbSnapshotInfo>
    ) : DatabaseInitState()
}

/**
 * Protects local SQLite database across app updates and restores:
 * - Reads PRAGMA user_version BEFORE Room opens the database.
 * - If diskUserVersion < KasDatabase.DATABASE_VERSION, snapshots db + -wal + -shm to filesDir/pre_migration/ (keeping 2 newest).
 * - Creates pre_restore snapshots in filesDir/pre_restore/ (keeping 2 newest) before executing restore transactions.
 * - Catches migration errors cleanly so the UI presents a recovery screen instead of crashing or wiping data.
 */
object DatabaseSafetyManager {

    private const val PRE_MIGRATION_DIR = "pre_migration"
    private const val PRE_RESTORE_DIR = "pre_restore"
    private const val MAX_PRE_MIGRATION_SNAPSHOTS = 2
    private const val MAX_PRE_RESTORE_SNAPSHOTS = 2

    private val _initState = MutableStateFlow<DatabaseInitState>(DatabaseInitState.Ready)
    val initState: StateFlow<DatabaseInitState> = _initState

    fun readDiskUserVersion(dbFile: File): Int {
        if (!dbFile.exists() || dbFile.length() == 0L) return 0
        return runCatching {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { sqlite ->
                sqlite.rawQuery("PRAGMA user_version", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getInt(0) else 0
                }
            }
        }.getOrDefault(0)
    }

    fun prepareDatabaseBeforeOpen(
        context: Context,
        dbName: String = KasDatabase.DATABASE_NAME,
        targetVersion: Int = KasDatabase.DATABASE_VERSION
    ): File? {
        val dbFile = context.getDatabasePath(dbName)
        if (!dbFile.exists() || dbFile.length() == 0L) return null

        val diskVersion = readDiskUserVersion(dbFile)
        if (diskVersion in 1 until targetVersion) {
            return copyDatabaseToSnapshotDir(
                context = context,
                dbFile = dbFile,
                folderName = PRE_MIGRATION_DIR,
                label = "v${diskVersion}_to_v${targetVersion}",
                maxKeep = MAX_PRE_MIGRATION_SNAPSHOTS
            )
        }
        return null
    }

    fun createPreRestoreSnapshot(
        context: Context,
        dbName: String = KasDatabase.DATABASE_NAME
    ): File? {
        val dbFile = context.getDatabasePath(dbName)
        if (!dbFile.exists() || dbFile.length() == 0L) return null
        return copyDatabaseToSnapshotDir(
            context = context,
            dbFile = dbFile,
            folderName = PRE_RESTORE_DIR,
            label = "pre_restore",
            maxKeep = MAX_PRE_RESTORE_SNAPSHOTS
        )
    }

    fun ensureDatabaseHealthy(
        context: Context,
        dbName: String = KasDatabase.DATABASE_NAME
    ): DatabaseInitState {
        return try {
            val dbFile = context.getDatabasePath(dbName)
            val diskVersion = readDiskUserVersion(dbFile)
            prepareDatabaseBeforeOpen(context, dbName, KasDatabase.DATABASE_VERSION)
            val db = KasDatabase.getDatabase(context)
            db.openHelper.writableDatabase
            val ready = DatabaseInitState.Ready
            _initState.value = ready
            ready
        } catch (t: Throwable) {
            LocalDiagnosticsLogger.logError(context, "DatabaseSafety", "Gagal membuka/migrasi database Room", t)
            KasDatabase.resetInstance()
            val dbFile = context.getDatabasePath(dbName)
            val diskVer = readDiskUserVersion(dbFile)
            val failed = DatabaseInitState.MigrationFailed(
                errorMessage = t.localizedMessage ?: t::class.java.simpleName,
                diskUserVersion = diskVer,
                preMigrationSnapshots = listSnapshots(context, PRE_MIGRATION_DIR, "pre_migration"),
                preRestoreSnapshots = listSnapshots(context, PRE_RESTORE_DIR, "pre_restore")
            )
            _initState.value = failed
            failed
        }
    }

    fun reportExternalMigrationFailure(
        context: Context,
        error: Throwable,
        dbName: String = KasDatabase.DATABASE_NAME
    ) {
        LocalDiagnosticsLogger.logError(context, "DatabaseSafety", "Migrasi eksternal gagal", error)
        KasDatabase.resetInstance()
        val diskVer = readDiskUserVersion(context.getDatabasePath(dbName))
        _initState.value = DatabaseInitState.MigrationFailed(
            errorMessage = error.localizedMessage ?: error::class.java.simpleName,
            diskUserVersion = diskVer,
            preMigrationSnapshots = listSnapshots(context, PRE_MIGRATION_DIR, "pre_migration"),
            preRestoreSnapshots = listSnapshots(context, PRE_RESTORE_DIR, "pre_restore")
        )
    }

    fun listPreMigrationSnapshots(context: Context): List<DbSnapshotInfo> {
        return listSnapshots(context, PRE_MIGRATION_DIR, "pre_migration")
    }

    fun listPreRestoreSnapshots(context: Context): List<DbSnapshotInfo> {
        return listSnapshots(context, PRE_RESTORE_DIR, "pre_restore")
    }

    fun getLatestPreMigrationDbFile(context: Context): File? {
        val newestDir = listSnapshots(context, PRE_MIGRATION_DIR, "pre_migration").firstOrNull()
            ?: return null
        val candidate = File(newestDir.path, KasDatabase.DATABASE_NAME)
        return candidate.takeIf { it.exists() && it.length() > 0L }
    }

    /**
     * Only invoked after explicit user confirmation on the recovery screen if all automatic retries fail.
     * Ensures pre_migration snapshot is preserved before clearing the unreadable working DB file.
     */
    fun resetCorruptWorkingDatabaseForCleanStart(
        context: Context,
        dbName: String = KasDatabase.DATABASE_NAME
    ): Boolean {
        return runCatching {
            val dbFile = context.getDatabasePath(dbName)
            if (dbFile.exists()) {
                copyDatabaseToSnapshotDir(
                    context = context,
                    dbFile = dbFile,
                    folderName = PRE_MIGRATION_DIR,
                    label = "before_recovery_reset",
                    maxKeep = MAX_PRE_MIGRATION_SNAPSHOTS
                )
            }
            KasDatabase.resetInstance()
            File(dbFile.absolutePath).delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
            val db = KasDatabase.getDatabase(context)
            db.openHelper.writableDatabase
            _initState.value = DatabaseInitState.Ready
            true
        }.onFailure { err ->
            LocalDiagnosticsLogger.logError(context, "DatabaseSafety", "Gagal mereset database rusak", err)
        }.getOrDefault(false)
    }

    private fun copyDatabaseToSnapshotDir(
        context: Context,
        dbFile: File,
        folderName: String,
        label: String,
        maxKeep: Int
    ): File? {
        return runCatching {
            val parent = File(context.filesDir, folderName).apply {
                if (!exists()) mkdirs()
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("Asia/Jakarta")
            }.format(Date())
            var snapshotDir = File(parent, "${stamp}_$label")
            var suffix = 1
            while (snapshotDir.exists()) {
                snapshotDir = File(parent, "${stamp}_${label}_$suffix")
                suffix++
            }
            snapshotDir.mkdirs()

            copyIfExists(dbFile, File(snapshotDir, dbFile.name))
            copyIfExists(File("${dbFile.absolutePath}-wal"), File(snapshotDir, "${dbFile.name}-wal"))
            copyIfExists(File("${dbFile.absolutePath}-shm"), File(snapshotDir, "${dbFile.name}-shm"))

            pruneOldSnapshots(parent, maxKeep)
            snapshotDir
        }.getOrNull()
    }

    private fun copyIfExists(src: File, dst: File) {
        if (src.exists() && src.isFile && src.length() > 0L) {
            src.inputStream().use { input ->
                dst.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }

    private fun pruneOldSnapshots(parent: File, maxKeep: Int) {
        val dirs = parent.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            ?: return
        if (dirs.size > maxKeep) {
            dirs.drop(maxKeep).forEach { obsolete ->
                obsolete.deleteRecursively()
            }
        }
    }

    private fun listSnapshots(context: Context, folderName: String, kind: String): List<DbSnapshotInfo> {
        val parent = File(context.filesDir, folderName)
        if (!parent.exists() || !parent.isDirectory) return emptyList()
        return parent.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            ?.map { dir ->
                val totalSize = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                DbSnapshotInfo(
                    name = dir.name,
                    path = dir.absolutePath,
                    createdAtMillis = dir.lastModified(),
                    sizeBytes = totalSize,
                    kind = kind
                )
            }
            .orEmpty()
    }
}
