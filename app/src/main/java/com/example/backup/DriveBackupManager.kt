package com.example.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.ActiveClassStore
import com.example.data.AuditAction
import com.example.data.AuditLogDao
import com.example.data.AuditLogEntity
import com.example.data.BookLockDao
import com.example.data.BookLockEntity
import com.example.data.CashOpnameDao
import com.example.data.ClassSettingsDao
import com.example.data.ClassSettingsEntity
import com.example.data.DatabaseSafetyManager
import com.example.data.GoalDao
import com.example.data.KasDatabase
import com.example.data.KelasDao
import com.example.data.KelasEntity
import com.example.data.MatrixConfigDao
import com.example.data.MemberContactDao
import com.example.data.MemberDao
import com.example.data.MemberEntity
import com.example.data.ReceiptImageStorage
import com.example.data.ReceiptSequenceDao
import com.example.data.ReceiptSequenceEntity
import com.example.data.SignatureStorage
import com.example.data.TransactionDao
import com.example.data.TransactionEntity
import com.example.data.defaultAcademicYear
import com.example.diagnostics.LocalDiagnosticsLogger
import com.example.reminder.KasReminderManager
import com.example.reminder.KasReminderScheduler
import com.example.widget.KasWidgetUpdater
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome()
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome()
    data class Error(val message: String) : DriveAuthOutcome()
}

object DriveBackupManager {

    const val PREFS_NAME = "kas_drive_backup_prefs"
    private const val KEY_AUTO_ENABLED = "auto_backup_enabled"
    private const val KEY_INTERVAL_HOURS = "interval_hours"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_SYNC_ON_CHANGE = "sync_on_data_change"
    private const val KEY_CONNECTED_EMAIL = "connected_email"
    private const val KEY_LAST_BACKUP_MILLIS = "last_backup_millis"
    private const val KEY_LAST_BACKUP_STATUS = "last_backup_status"
    private const val KEY_LAST_FILE_ID = "last_backup_file_id"
    private const val KEY_LAST_TX_COUNT = "last_tx_count"
    private const val KEY_LAST_RESTORE_MILLIS = "last_restore_millis"

    private const val KEY_LOCAL_LAST_ATTEMPT_AT = "local_last_attempt_at"
    private const val KEY_LOCAL_LAST_SUCCESS_AT = "local_last_success_at"
    private const val KEY_LOCAL_LAST_ERROR = "local_last_error"
    private const val KEY_DRIVE_LAST_ATTEMPT_AT = "drive_last_attempt_at"
    private const val KEY_DRIVE_LAST_SUCCESS_AT = "drive_last_success_at"
    private const val KEY_DRIVE_LAST_ERROR = "drive_last_error"
    private const val KEY_DRIVE_ERROR_TYPE = "drive_error_type"

    const val UNIQUE_PERIODIC_WORK = "kas_drive_auto_backup_periodic"
    const val UNIQUE_IMMEDIATE_WORK = "kas_drive_auto_backup_immediate"

    private const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    private const val SCOPE_USERINFO_EMAIL = "https://www.googleapis.com/auth/userinfo.email"

    private val driveScopes = listOf(
        Scope(SCOPE_DRIVE_FILE),
        Scope(SCOPE_USERINFO_EMAIL)
    )

    fun getSettings(context: Context): DriveBackupSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val errTypeName = prefs.getString(KEY_DRIVE_ERROR_TYPE, BackupErrorType.NONE.name).orEmpty()
        val parsedErrType = runCatching { BackupErrorType.valueOf(errTypeName) }
            .getOrDefault(BackupErrorType.NONE)
        return DriveBackupSettings(
            autoBackupEnabled = prefs.getBoolean(KEY_AUTO_ENABLED, false),
            intervalHours = prefs.getInt(KEY_INTERVAL_HOURS, 24).let { if (it == 12) 12 else 24 },
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false),
            syncOnDataChange = prefs.getBoolean(KEY_SYNC_ON_CHANGE, true),
            connectedEmail = prefs.getString(KEY_CONNECTED_EMAIL, null)?.takeIf { it.isNotBlank() },
            lastBackupMillis = prefs.getLong(KEY_LAST_BACKUP_MILLIS, 0L),
            lastBackupStatus = prefs.getString(KEY_LAST_BACKUP_STATUS, null)
                ?.takeIf { it.isNotBlank() }
                ?: "Belum pernah dicadangkan",
            lastBackupFileId = prefs.getString(KEY_LAST_FILE_ID, null)?.takeIf { it.isNotBlank() },
            lastBackedUpTransactionCount = prefs.getInt(KEY_LAST_TX_COUNT, 0),
            lastRestoreMillis = prefs.getLong(KEY_LAST_RESTORE_MILLIS, 0L),
            localLastAttemptAt = prefs.getLong(KEY_LOCAL_LAST_ATTEMPT_AT, 0L),
            localLastSuccessAt = prefs.getLong(KEY_LOCAL_LAST_SUCCESS_AT, 0L),
            localLastError = prefs.getString(KEY_LOCAL_LAST_ERROR, null)?.takeIf { it.isNotBlank() },
            driveLastAttemptAt = prefs.getLong(KEY_DRIVE_LAST_ATTEMPT_AT, 0L),
            driveLastSuccessAt = prefs.getLong(KEY_DRIVE_LAST_SUCCESS_AT, 0L),
            driveLastError = prefs.getString(KEY_DRIVE_LAST_ERROR, null)?.takeIf { it.isNotBlank() },
            driveErrorType = parsedErrType
        )
    }

    fun saveSettings(context: Context, settings: DriveBackupSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_ENABLED, settings.autoBackupEnabled)
            .putInt(KEY_INTERVAL_HOURS, if (settings.intervalHours == 12) 12 else 24)
            .putBoolean(KEY_WIFI_ONLY, settings.wifiOnly)
            .putBoolean(KEY_SYNC_ON_CHANGE, settings.syncOnDataChange)
            .putString(KEY_CONNECTED_EMAIL, settings.connectedEmail)
            .putLong(KEY_LAST_BACKUP_MILLIS, settings.lastBackupMillis)
            .putString(KEY_LAST_BACKUP_STATUS, settings.lastBackupStatus)
            .putString(KEY_LAST_FILE_ID, settings.lastBackupFileId)
            .putInt(KEY_LAST_TX_COUNT, settings.lastBackedUpTransactionCount)
            .putLong(KEY_LAST_RESTORE_MILLIS, settings.lastRestoreMillis)
            .putLong(KEY_LOCAL_LAST_ATTEMPT_AT, settings.localLastAttemptAt)
            .putLong(KEY_LOCAL_LAST_SUCCESS_AT, settings.localLastSuccessAt)
            .putString(KEY_LOCAL_LAST_ERROR, settings.localLastError)
            .putLong(KEY_DRIVE_LAST_ATTEMPT_AT, settings.driveLastAttemptAt)
            .putLong(KEY_DRIVE_LAST_SUCCESS_AT, settings.driveLastSuccessAt)
            .putString(KEY_DRIVE_LAST_ERROR, settings.driveLastError)
            .putString(KEY_DRIVE_ERROR_TYPE, settings.driveErrorType.name)
            .apply()
    }

    fun updateStatus(context: Context, status: String) {
        val current = getSettings(context)
        saveSettings(context, current.copy(lastBackupStatus = status))
    }

    fun recordDriveError(
        context: Context,
        errorType: BackupErrorType,
        message: String,
        attemptAt: Long = System.currentTimeMillis()
    ) {
        LocalDiagnosticsLogger.logError(context, "DriveBackup", "${errorType.name}: $message")
        val current = getSettings(context)
        saveSettings(
            context,
            current.copy(
                driveLastAttemptAt = attemptAt,
                driveLastError = message,
                driveErrorType = errorType,
                lastBackupStatus = message
            )
        )
    }

    fun classifyDriveError(context: Context, err: Throwable?): Pair<BackupErrorType, String> {
        return when {
            err is DriveAuthExpiredException -> {
                BackupErrorType.TOKEN_EXPIRED to "Token Google Drive habis, silakan login ulang."
            }
            err is DriveQuotaExceededException -> {
                BackupErrorType.DRIVE_FULL to "Penyimpanan Google Drive penuh."
            }
            err is UnknownHostException || err is ConnectException || err is SocketTimeoutException || err is IOException -> {
                val settings = getSettings(context)
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val activeNet = cm?.activeNetwork
                val caps = cm?.getNetworkCapabilities(activeNet)
                val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                when {
                    !hasInternet -> BackupErrorType.NO_NETWORK to BackupErrorType.NO_NETWORK.label
                    settings.wifiOnly && !hasWifi -> BackupErrorType.NO_WIFI to BackupErrorType.NO_WIFI.label
                    else -> BackupErrorType.UNKNOWN to (err.localizedMessage ?: "Gagal terhubung ke Google Drive.")
                }
            }
            else -> {
                val msg = err?.localizedMessage ?: "Gagal mencadangkan ke Google Drive."
                when {
                    msg.contains("quota", ignoreCase = true) || msg.contains("penuh", ignoreCase = true) ->
                        BackupErrorType.DRIVE_FULL to BackupErrorType.DRIVE_FULL.label
                    msg.contains("401", ignoreCase = true) || msg.contains("token", ignoreCase = true) ->
                        BackupErrorType.TOKEN_EXPIRED to BackupErrorType.TOKEN_EXPIRED.label
                    else -> BackupErrorType.UNKNOWN to msg
                }
            }
        }
    }

    fun hasWifiConnection(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun hasInternetConnection(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun buildAuthorizationRequest(): AuthorizationRequest {
        return AuthorizationRequest.builder()
            .setRequestedScopes(driveScopes)
            .build()
    }

    suspend fun authorizeDrive(context: Context): DriveAuthOutcome {
        return try {
            val result = Identity.getAuthorizationClient(context)
                .authorize(buildAuthorizationRequest())
                .awaitTask()

            val pending = result.pendingIntent
            val token = result.accessToken
            when {
                result.hasResolution() && pending != null -> DriveAuthOutcome.NeedsConsent(pending)
                !token.isNullOrBlank() -> DriveAuthOutcome.Authorized(token)
                else -> DriveAuthOutcome.Error("Token akses Google Drive tidak tersedia di perangkat ini.")
            }
        } catch (e: Exception) {
            DriveAuthOutcome.Error(
                e.localizedMessage ?: "Gagal membuka otorisasi Google Drive. Pastikan Google Play Services aktif."
            )
        }
    }

    fun extractTokenFromIntent(context: Context, data: Intent?): Result<String> {
        return runCatching {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            authResult.accessToken?.takeIf { it.isNotBlank() }
                ?: error("Izin akses Google Drive tidak diberikan.")
        }
    }

    suspend fun disconnectAccount(context: Context) {
        val current = getSettings(context)
        saveSettings(
            context,
            current.copy(
                autoBackupEnabled = false,
                connectedEmail = null,
                driveErrorType = BackupErrorType.NOT_SIGNED_IN,
                driveLastError = null,
                lastBackupStatus = "Akun Google Drive diputuskan"
            )
        )
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_IMMEDIATE_WORK)
        }
        runCatching {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        }
    }

    suspend fun buildBackupPayload(
        context: Context,
        accountEmail: String = "",
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null,
        auditLogDao: AuditLogDao? = database?.auditLogDao(),
        cashOpnameDao: CashOpnameDao? = database?.cashOpnameDao(),
        bookLockDao: BookLockDao? = database?.bookLockDao(),
        matrixConfigDao: MatrixConfigDao? = database?.matrixConfigDao(),
        receiptSequenceDao: ReceiptSequenceDao? = database?.receiptSequenceDao(),
        memberContactDao: MemberContactDao? = database?.memberContactDao(),
        kelasDao: KelasDao? = database?.kelasDao(),
        classSettingsDao: ClassSettingsDao? = database?.classSettingsDao(),
        memberDao: MemberDao? = database?.memberDao()
    ): KasBackupPayload = withContext(Dispatchers.IO) {
        val singleton = KasDatabase.getInstanceOrNull()
        val defaultDb = when {
            database != null -> database
            auditLogDao != null || cashOpnameDao != null || bookLockDao != null ||
                matrixConfigDao != null || kelasDao != null -> null
            singleton != null && dao === singleton.transactionDao() -> singleton
            else -> null
        }
        val effAuditDao = auditLogDao ?: defaultDb?.auditLogDao()
        val effOpnameDao = cashOpnameDao ?: defaultDb?.cashOpnameDao()
        val effLockDao = bookLockDao ?: defaultDb?.bookLockDao()
        val effMatrixDao = matrixConfigDao ?: defaultDb?.matrixConfigDao()
        val effSeqDao = receiptSequenceDao ?: defaultDb?.receiptSequenceDao()
        val effContactDao = memberContactDao ?: defaultDb?.memberContactDao()
        val effKelasDao = kelasDao ?: defaultDb?.kelasDao()
        val effClassSettingsDao = classSettingsDao ?: defaultDb?.classSettingsDao()
        val effMemberDao = memberDao ?: defaultDb?.memberDao()

        val classesList = effKelasDao?.getAllClassesSync().orEmpty()
        val classSettingsList = effClassSettingsDao?.getAllSettingsSync().orEmpty()
        val membersList = effMemberDao?.getAllMembersAllClassesSync().orEmpty()
        val transactions = dao.getAllTransactionsIncludingDeletedSync()
        val goals = goalDao?.getAllGoalsSync().orEmpty()
        val goalContributions = goalDao?.getAllContributionsSync().orEmpty()
        val auditLogs = effAuditDao?.getAllLogsSync().orEmpty()
        val cashOpnames = effOpnameDao?.getAllOpnamesSync().orEmpty()
        val bookLocks = effLockDao?.getAllBookLocksSync().orEmpty()
        val activeClsId = ActiveClassStore.getActiveClassIdSync(context)
        val bookLock = bookLocks.firstOrNull { it.kelasId == activeClsId }
            ?: bookLocks.firstOrNull { it.kelasId == 1L }
            ?: effLockDao?.getBookLockSync()
        val matrixHolidays = effMatrixDao?.getHolidaysSync().orEmpty()
        val matrixExemptions = effMatrixDao?.getExemptionsSync().orEmpty()
        val memberOverrides = effMatrixDao?.getOverridesSync().orEmpty()
        val receiptSequences = effSeqDao?.getAllSequencesSync().orEmpty()
        val memberContacts = effContactDao?.getAllContactsSync().orEmpty()

        val activeRosterFromMembers = membersList
            .filter { it.kelasId == activeClsId && it.isActive }
            .map { it.studentName }
        val roster = activeRosterFromMembers.ifEmpty {
            KasReminderManager.getStudentRoster(context).ifEmpty {
                membersList.filter { it.isActive }.map { it.studentName }.distinctBy { it.lowercase() }
            }
        }
        val reminderSettings = KasReminderManager.getSettings(context)
        val isDarkTheme = context.getSharedPreferences("kas_theme_prefs", Context.MODE_PRIVATE)
            .getBoolean("is_dark_theme", false)

        KasBackupPayload(
            exportedAtMillis = System.currentTimeMillis(),
            accountEmail = accountEmail,
            transactions = transactions,
            studentRoster = roster,
            reminderSettings = reminderSettings,
            isDarkTheme = isDarkTheme,
            goals = goals,
            goalContributions = goalContributions,
            auditLogs = auditLogs,
            cashOpnames = cashOpnames,
            bookLock = bookLock,
            matrixHolidays = matrixHolidays,
            matrixExemptions = matrixExemptions,
            memberOverrides = memberOverrides,
            receiptSequences = receiptSequences,
            memberContacts = memberContacts,
            classes = classesList,
            classSettings = classSettingsList,
            members = membersList,
            bookLocks = bookLocks
        )
    }

    suspend fun exportLocalBackupJson(
        context: Context,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildBackupPayload(
                context = context,
                accountEmail = "Backup Lokal",
                dao = dao,
                goalDao = goalDao,
                database = database
            )
            BackupJsonCodec.encodePayload(payload)
        }
    }

    suspend fun createLocalZipBackupFile(
        context: Context,
        password: String? = null,
        saveToArchive: Boolean = true,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): Result<Pair<File, BackupManifest>> = withContext(Dispatchers.IO) {
        val attemptAt = System.currentTimeMillis()
        val current = getSettings(context)
        saveSettings(context, current.copy(localLastAttemptAt = attemptAt))

        val tmpZip = File(context.cacheDir, ".local_backup_${System.nanoTime()}.tmp")
        runCatching {
            val payload = buildBackupPayload(
                context = context,
                accountEmail = "Backup Lokal",
                dao = dao,
                goalDao = goalDao,
                database = database
            )
            val cleanPassword = password?.takeIf { it.isNotBlank() }
            val manifest = KasZipBackupEngine.createZipBackupToFile(
                context = context,
                payload = payload,
                targetZipFile = tmpZip,
                password = cleanPassword
            )
            val resultFile = if (saveToArchive) {
                KasZipBackupEngine.saveFileToLocalArchive(
                    context = context,
                    sourceFile = tmpZip,
                    isEncrypted = cleanPassword != null,
                    timestampMillis = attemptAt
                )
            } else {
                tmpZip
            }
            if (saveToArchive) {
                runCatching { tmpZip.delete() }
            }
            val latest = getSettings(context)
            saveSettings(
                context,
                latest.copy(
                    localLastAttemptAt = attemptAt,
                    localLastSuccessAt = attemptAt,
                    localLastError = null,
                    lastBackupMillis = maxOf(latest.lastBackupMillis, attemptAt),
                    lastBackedUpTransactionCount = payload.transactions.size,
                    lastBackupStatus = "Backup lokal .zip tersimpan (${payload.transactions.size} transaksi, ${manifest.photoCount} foto)"
                )
            )
            resultFile to manifest
        }.onFailure { err ->
            LocalDiagnosticsLogger.logError(context, "LocalBackup", "Gagal membuat backup lokal .zip", err)
            runCatching { tmpZip.delete() }
            val friendly = com.example.data.FileSafetyUtils.toFriendlyStorageMessage(
                err,
                err.localizedMessage ?: "Gagal membuat file backup lokal .zip."
            )
            val latest = getSettings(context)
            saveSettings(
                context,
                latest.copy(
                    localLastAttemptAt = attemptAt,
                    localLastError = friendly
                )
            )
        }
    }

    suspend fun createLocalZipBackup(
        context: Context,
        password: String? = null,
        saveToArchive: Boolean = true,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): Result<Pair<ByteArray, BackupManifest>> = withContext(Dispatchers.IO) {
        val fileRes = createLocalZipBackupFile(
            context = context,
            password = password,
            saveToArchive = saveToArchive,
            dao = dao,
            goalDao = goalDao,
            database = database
        )
        fileRes.mapCatching { (file, manifest) ->
            try {
                file.readBytes() to manifest
            } finally {
                if (!saveToArchive) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    suspend fun inspectBackupBytes(
        context: Context,
        rawBytes: ByteArray,
        sourceLabel: String,
        password: String? = null,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): BackupInspectOutcome = withContext(Dispatchers.IO) {
        KasZipBackupEngine.inspectBackupBytes(
            context = context,
            rawBytes = rawBytes,
            sourceLabel = sourceLabel,
            password = password,
            dao = dao,
            goalDao = goalDao,
            database = database
        )
    }

    suspend fun restoreFromLocalJson(
        context: Context,
        rawJson: String,
        mode: RestoreMode,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): Result<RestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = BackupJsonCodec.decodePayload(rawJson)
            val inspected = InspectedBackupData(
                sourceLabel = "File JSON",
                isZipArchive = false,
                isEncrypted = false,
                manifest = null,
                payload = payload,
                photoBytesByEntryPath = emptyMap(),
                signatureBytesByEntryPath = emptyMap()
            )
            executeInspectedRestore(
                context = context,
                inspected = inspected,
                mode = mode,
                dao = dao,
                goalDao = goalDao,
                database = database
            )
        }.onFailure { err ->
            LocalDiagnosticsLogger.logError(context, "LocalRestore", "Gagal memulihkan backup JSON", err)
        }
    }

    suspend fun executeInspectedRestore(
        context: Context,
        inspected: InspectedBackupData,
        mode: RestoreMode,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): RestoreSummary = withContext(Dispatchers.IO) {
        // 1. Pre-restore DB snapshot before any mutation
        DatabaseSafetyManager.createPreRestoreSnapshot(context)

        // 2. Unpack/resolve photos from disk staging or legacy byte map
        val stagingDir = ReceiptImageStorage.createPhotoStagingDirectory(context)
        val receiptsDir = ReceiptImageStorage.getReceiptsDirectory(context)
        val stagedPhotosToFinalMove = mutableListOf<Pair<File, File>>()
        val signaturesToWrite = mutableListOf<Triple<String, String, String>>()
        val resolvedActiveClassIdHolder = longArrayOf(1L)

        try {
            val resolvedPhotoPathByTxUuid = mutableMapOf<String, String>()
            var seq = 0
            for ((txUuid, entryPath) in inspected.payload.bundledPhotoPathsByTxUuid) {
                val fileName = "receipt_${txUuid}_${System.currentTimeMillis()}_${seq++}.jpg"
                val stagedFile = File(stagingDir, fileName)
                val copied = inspected.copyPhotoTo(entryPath, stagedFile)
                if (!copied) continue
                val finalFile = File(receiptsDir, fileName)
                stagedPhotosToFinalMove.add(stagedFile to finalFile)
                resolvedPhotoPathByTxUuid[txUuid] = finalFile.absolutePath
            }

            val singleton = KasDatabase.getInstanceOrNull()
            val resolvedDb = database ?: singleton?.takeIf { dao === it.transactionDao() }

            // 3. Execute ALL database mutations in a SINGLE atomic Room transaction
            val dbOperation: suspend () -> Triple<Int, Int, Int> = {
                applyDatabaseMutationsInsideTx(
                    context = context,
                    payload = inspected.payload,
                    mode = mode,
                    dao = dao,
                    goalDao = goalDao,
                    auditLogDao = resolvedDb?.auditLogDao(),
                    cashOpnameDao = resolvedDb?.cashOpnameDao(),
                    bookLockDao = resolvedDb?.bookLockDao(),
                    matrixConfigDao = resolvedDb?.matrixConfigDao(),
                    receiptSequenceDao = resolvedDb?.receiptSequenceDao(),
                    memberContactDao = resolvedDb?.memberContactDao(),
                    kelasDao = resolvedDb?.kelasDao(),
                    classSettingsDao = resolvedDb?.classSettingsDao(),
                    memberDao = resolvedDb?.memberDao(),
                    sourceLabel = inspected.sourceLabel,
                    resolvedPhotoPathByTxUuid = resolvedPhotoPathByTxUuid,
                    inspected = inspected,
                    signaturesToWriteOut = signaturesToWrite,
                    resolvedActiveClassIdOut = resolvedActiveClassIdHolder
                )
            }

            val (restoredTxCount, skippedCount, restoredGoalsCount) = if (database != null) {
                database.withTransaction { dbOperation() }
            } else {
                val dbRef = resolvedDb
                if (dbRef != null && dbRef.openHelper.writableDatabase.isOpen) {
                    dbRef.withTransaction { dbOperation() }
                } else {
                    dbOperation()
                }
            }

            // 4. Move staged photos & signatures ONLY after Room transaction committed successfully!
            var movedPhotos = 0
            for ((staged, finalTarget) in stagedPhotosToFinalMove) {
                if (staged.exists() && staged.length() > 0L) {
                    com.example.data.FileSafetyUtils.writeAtomic(finalTarget) { out ->
                        staged.inputStream().buffered().use { it.copyTo(out) }
                    }
                    movedPhotos++
                }
            }
            for ((targetClassUuid, roleKey, entryZipPath) in signaturesToWrite) {
                val sigBytes = inspected.readSignatureBytes(entryZipPath) ?: continue
                SignatureStorage.importPngBytes(context, targetClassUuid, roleKey, sigBytes)
            }

            // 5. Sync ActiveClassStore & SharedPreferences roster/reminder settings
            val activeClsId = resolvedActiveClassIdHolder[0].coerceAtLeast(1L)
            if (resolvedDb != null) {
                if (mode == RestoreMode.REPLACE_ALL) {
                    ActiveClassStore.setActiveClassId(context, activeClsId)
                } else {
                    ActiveClassStore.resolveValidActiveClassId(context, resolvedDb.kelasDao())
                }
            }
            val currentActiveId = ActiveClassStore.getActiveClassIdSync(context)

            val totalGoalsAfter = goalDao?.getAllGoalsSync()?.size ?: 0
            val wasLocalRosterEmpty = KasReminderManager.getStudentRoster(context).isEmpty()
            val dbActiveRoster = resolvedDb?.memberDao()
                ?.getActiveMembersForClassSync(currentActiveId)
                ?.map { it.studentName }
                .orEmpty()
            val restoredRoster = if (dbActiveRoster.isNotEmpty()) {
                dbActiveRoster
            } else {
                when (mode) {
                    RestoreMode.REPLACE_ALL -> inspected.payload.studentRoster
                    RestoreMode.MERGE_MISSING -> {
                        val existingRoster = KasReminderManager.getStudentRoster(context)
                        (existingRoster + inspected.payload.studentRoster).distinctBy { it.lowercase() }
                    }
                }
            }
            KasReminderManager.saveStudentRoster(context, restoredRoster)
            if (mode == RestoreMode.REPLACE_ALL || wasLocalRosterEmpty) {
                KasReminderManager.saveSettings(context, inspected.payload.reminderSettings)
            }
            KasReminderScheduler.rescheduleAll(context)
            KasWidgetUpdater.requestUpdateAll(context)

            val totalAfter = dao.getAllTransactionsSync().size
            RestoreSummary(
                restoredTransactionsCount = restoredTxCount,
                skippedDuplicateCount = skippedCount,
                totalLocalTransactionsAfter = totalAfter,
                restoredRosterCount = restoredRoster.size,
                backupTimestampMillis = inspected.payload.exportedAtMillis,
                mode = mode,
                restoredGoalsCount = restoredGoalsCount,
                totalLocalGoalsAfter = totalGoalsAfter,
                restoredPhotosCount = movedPhotos
            )
        } finally {
            stagingDir.deleteRecursively()
            inspected.cleanupStaging()
        }
    }

    private suspend fun applyDatabaseMutationsInsideTx(
        context: Context,
        payload: KasBackupPayload,
        mode: RestoreMode,
        dao: TransactionDao,
        goalDao: GoalDao?,
        auditLogDao: AuditLogDao? = null,
        cashOpnameDao: CashOpnameDao? = null,
        bookLockDao: BookLockDao? = null,
        matrixConfigDao: MatrixConfigDao? = null,
        receiptSequenceDao: ReceiptSequenceDao? = null,
        memberContactDao: MemberContactDao? = null,
        kelasDao: KelasDao? = null,
        classSettingsDao: ClassSettingsDao? = null,
        memberDao: MemberDao? = null,
        sourceLabel: String = "Backup",
        resolvedPhotoPathByTxUuid: Map<String, String>,
        inspected: InspectedBackupData? = null,
        signaturesToWriteOut: MutableList<Triple<String, String, String>> = mutableListOf(),
        resolvedActiveClassIdOut: LongArray = longArrayOf(1L)
    ): Triple<Int, Int, Int> {
        val nowMillis = System.currentTimeMillis()
        val hasMultiClassMetadata = payload.classes.isNotEmpty()
        val incomingClasses = if (hasMultiClassMetadata) {
            payload.classes
        } else {
            listOf(
                KelasEntity(
                    id = 1L,
                    uuid = "default-kelas-uuid-1",
                    nama = payload.reminderSettings.classNameLabel.ifBlank { "Kas Kelas" },
                    tahunAjaran = defaultAcademicYear(payload.exportedAtMillis),
                    saldoAwal = 0L,
                    archivedAt = null,
                    createdAtMillis = payload.exportedAtMillis,
                    updatedAtMillis = nowMillis
                )
            )
        }
        val incomingClassUuidByOldId = incomingClasses.associate {
            it.id to it.uuid.ifBlank { "default-kelas-uuid-${it.id}" }
        }

        val classIdMap = mutableMapOf<Long, Long>()
        val classUuidByNewId = mutableMapOf<Long, String>()

        if (mode == RestoreMode.REPLACE_ALL) {
            // Clear all mutable child tables before updating/pruning kelas so audit_log stays append-only
            goalDao?.deleteAllContributions()
            goalDao?.deleteAllGoals()
            dao.deleteAllTransactions()
            cashOpnameDao?.deleteAllOpnames()
            bookLockDao?.deleteAllLockState()
            matrixConfigDao?.let {
                it.deleteAllHolidays()
                it.deleteAllExemptions()
                it.deleteAllOverrides()
            }
            receiptSequenceDao?.deleteAllSequences()
            memberContactDao?.deleteAllContacts()
            memberDao?.deleteAllMembers()
            classSettingsDao?.deleteAllSettings()
        }

        if (kelasDao != null) {
            val existingClasses = kelasDao.getAllClassesSync()
            val matchedExistingIds = mutableSetOf<Long>()

            for (inc in incomingClasses) {
                val cleanUuid = inc.uuid.trim().ifBlank { UUID.randomUUID().toString() }
                val match = when {
                    !hasMultiClassMetadata -> existingClasses.find { it.id == 1L } ?: existingClasses.firstOrNull()
                    else -> existingClasses.find { it.uuid.equals(cleanUuid, ignoreCase = true) }
                        ?: if (mode == RestoreMode.MERGE_MISSING) {
                            existingClasses.find {
                                it.nama.trim().equals(inc.nama.trim(), ignoreCase = true) &&
                                    it.tahunAjaran.trim().equals(inc.tahunAjaran.trim(), ignoreCase = true)
                            }
                        } else {
                            null
                        }
                }

                if (match != null) {
                    matchedExistingIds.add(match.id)
                    if (mode == RestoreMode.REPLACE_ALL) {
                        val finalUuid = if (!hasMultiClassMetadata) match.uuid else cleanUuid
                        val updated = inc.copy(id = match.id, uuid = finalUuid)
                        kelasDao.updateClass(updated)
                        classIdMap[inc.id] = match.id
                        classUuidByNewId[match.id] = finalUuid
                    } else {
                        classIdMap[inc.id] = match.id
                        classUuidByNewId[match.id] = match.uuid
                    }
                } else {
                    val requestedId = if (inc.id == 1L && existingClasses.isEmpty()) 1L else 0L
                    val newId = kelasDao.insertClass(inc.copy(id = requestedId, uuid = cleanUuid))
                    classIdMap[inc.id] = newId
                    classUuidByNewId[newId] = cleanUuid
                }
            }

            if (mode == RestoreMode.REPLACE_ALL) {
                for (oldCls in existingClasses) {
                    if (oldCls.id !in matchedExistingIds) {
                        val hasAuditLogs = auditLogDao?.getAllLogsForClassSync(oldCls.id)?.isNotEmpty() == true
                        if (hasAuditLogs) {
                            kelasDao.updateArchivedAt(oldCls.id, nowMillis, nowMillis)
                        } else {
                            kelasDao.deleteClassById(oldCls.id)
                        }
                    }
                }
            }
        } else {
            incomingClasses.forEach { inc ->
                classIdMap[inc.id] = 1L
                classUuidByNewId[1L] = inc.uuid.ifBlank { "default-kelas-uuid-1" }
            }
        }

        fun mapKelasId(oldId: Long): Long {
            return classIdMap[oldId] ?: classIdMap[1L] ?: classIdMap.values.firstOrNull() ?: 1L
        }

        val primaryIncoming = incomingClasses.firstOrNull { !it.isArchived } ?: incomingClasses.firstOrNull()
        resolvedActiveClassIdOut[0] = primaryIncoming?.let { mapKelasId(it.id) } ?: 1L

        // Restore per-class settings & signatures
        if (classSettingsDao != null) {
            val incomingSettings = if (payload.classSettings.isNotEmpty()) {
                payload.classSettings
            } else {
                listOf(
                    ClassSettingsEntity(
                        kelasId = primaryIncoming?.id ?: 1L,
                        monthlyTargetAmount = payload.reminderSettings.monthlyTargetAmount,
                        customNote = payload.reminderSettings.customNote,
                        showWeek5 = payload.reminderSettings.showWeek5,
                        personalWaTemplate = payload.reminderSettings.personalWaTemplate,
                        treasurerNameLabel = payload.reminderSettings.treasurerNameLabel,
                        presidentNameLabel = payload.reminderSettings.presidentNameLabel,
                        updatedAtMillis = payload.exportedAtMillis
                    )
                )
            }
            for (cs in incomingSettings) {
                val targetKelasId = mapKelasId(cs.kelasId)
                val targetClsUuid = classUuidByNewId[targetKelasId] ?: "default-kelas-uuid-$targetKelasId"
                val incomingClsUuid = incomingClassUuidByOldId[cs.kelasId] ?: "default-kelas-uuid-${cs.kelasId}"
                val tZipPath = payload.bundledSignaturePathsByKey["$incomingClsUuid|${SignatureStorage.ROLE_TREASURER}"]
                val pZipPath = payload.bundledSignaturePathsByKey["$incomingClsUuid|${SignatureStorage.ROLE_PRESIDENT}"]
                val existing = classSettingsDao.getSettingsForClassSync(targetKelasId)

                when (mode) {
                    RestoreMode.REPLACE_ALL -> {
                        val tPath = if (!tZipPath.isNullOrBlank() && inspected?.hasSignatureEntry(tZipPath) == true) {
                            signaturesToWriteOut.add(Triple(targetClsUuid, SignatureStorage.ROLE_TREASURER, tZipPath))
                            SignatureStorage.signatureFilePath(context, targetClsUuid, SignatureStorage.ROLE_TREASURER)
                        } else {
                            ""
                        }
                        val pPath = if (!pZipPath.isNullOrBlank() && inspected?.hasSignatureEntry(pZipPath) == true) {
                            signaturesToWriteOut.add(Triple(targetClsUuid, SignatureStorage.ROLE_PRESIDENT, pZipPath))
                            SignatureStorage.signatureFilePath(context, targetClsUuid, SignatureStorage.ROLE_PRESIDENT)
                        } else {
                            ""
                        }
                        classSettingsDao.upsertSettings(
                            cs.copy(
                                id = 0L,
                                uuid = cs.uuid.ifBlank { UUID.randomUUID().toString() },
                                kelasId = targetKelasId,
                                treasurerSignaturePath = tPath,
                                presidentSignaturePath = pPath
                            )
                        )
                    }
                    RestoreMode.MERGE_MISSING -> {
                        if (existing == null) {
                            val tPath = if (!tZipPath.isNullOrBlank() && inspected?.hasSignatureEntry(tZipPath) == true) {
                                signaturesToWriteOut.add(Triple(targetClsUuid, SignatureStorage.ROLE_TREASURER, tZipPath))
                                SignatureStorage.signatureFilePath(context, targetClsUuid, SignatureStorage.ROLE_TREASURER)
                            } else {
                                ""
                            }
                            val pPath = if (!pZipPath.isNullOrBlank() && inspected?.hasSignatureEntry(pZipPath) == true) {
                                signaturesToWriteOut.add(Triple(targetClsUuid, SignatureStorage.ROLE_PRESIDENT, pZipPath))
                                SignatureStorage.signatureFilePath(context, targetClsUuid, SignatureStorage.ROLE_PRESIDENT)
                            } else {
                                ""
                            }
                            classSettingsDao.upsertSettings(
                                cs.copy(
                                    id = 0L,
                                    uuid = cs.uuid.ifBlank { UUID.randomUUID().toString() },
                                    kelasId = targetKelasId,
                                    treasurerSignaturePath = tPath,
                                    presidentSignaturePath = pPath
                                )
                            )
                        } else {
                            var updated = existing
                            var changed = false
                            if (existing.treasurerSignaturePath.isBlank() &&
                                !tZipPath.isNullOrBlank() && inspected?.hasSignatureEntry(tZipPath) == true
                            ) {
                                signaturesToWriteOut.add(Triple(targetClsUuid, SignatureStorage.ROLE_TREASURER, tZipPath))
                                updated = updated.copy(
                                    treasurerSignaturePath = SignatureStorage.signatureFilePath(context, targetClsUuid, SignatureStorage.ROLE_TREASURER)
                                )
                                changed = true
                            }
                            if (existing.presidentSignaturePath.isBlank() &&
                                !pZipPath.isNullOrBlank() && inspected?.hasSignatureEntry(pZipPath) == true
                            ) {
                                signaturesToWriteOut.add(Triple(targetClsUuid, SignatureStorage.ROLE_PRESIDENT, pZipPath))
                                updated = updated.copy(
                                    presidentSignaturePath = SignatureStorage.signatureFilePath(context, targetClsUuid, SignatureStorage.ROLE_PRESIDENT)
                                )
                                changed = true
                            }
                            if (changed) {
                                classSettingsDao.upsertSettings(updated)
                            }
                        }
                    }
                }
            }
        }

        // Restore members (or synthesize from legacy studentRoster when payload.members is empty)
        if (memberDao != null) {
            val incomingMembers = if (payload.members.isNotEmpty()) {
                payload.members
            } else {
                val targetClsId = primaryIncoming?.id ?: 1L
                payload.studentRoster.map { name ->
                    MemberEntity(
                        kelasId = targetClsId,
                        studentKey = name.trim().lowercase(),
                        studentName = name.trim(),
                        isActive = true,
                        createdAtMillis = payload.exportedAtMillis,
                        updatedAtMillis = payload.exportedAtMillis
                    )
                }.filter { it.studentKey.isNotBlank() }
            }
            when (mode) {
                RestoreMode.REPLACE_ALL -> {
                    val prepared = incomingMembers.map { m ->
                        m.copy(
                            id = 0L,
                            uuid = m.uuid.trim().ifBlank { UUID.randomUUID().toString() },
                            kelasId = mapKelasId(m.kelasId)
                        )
                    }.distinctBy { "${it.kelasId}|${it.studentKey}" }
                    if (prepared.isNotEmpty()) memberDao.upsertMembers(prepared)
                }
                RestoreMode.MERGE_MISSING -> {
                    val existingKeys = memberDao.getAllMembersAllClassesSync()
                        .map { "${it.kelasId}|${it.studentKey.trim().lowercase()}" }
                        .toMutableSet()
                    val toAdd = mutableListOf<MemberEntity>()
                    for (m in incomingMembers) {
                        val mappedCls = mapKelasId(m.kelasId)
                        val key = "$mappedCls|${m.studentKey.trim().lowercase()}"
                        if (key !in existingKeys) {
                            existingKeys.add(key)
                            toAdd.add(
                                m.copy(
                                    id = 0L,
                                    uuid = m.uuid.trim().ifBlank { UUID.randomUUID().toString() },
                                    kelasId = mappedCls
                                )
                            )
                        }
                    }
                    if (toAdd.isNotEmpty()) memberDao.upsertMembers(toAdd)
                }
            }
        }

        var restoredTxCount = 0
        var skippedCount = 0

        fun prepareTxForInsert(tx: TransactionEntity, targetKelasId: Long): TransactionEntity {
            val cleanUuid = tx.uuid.trim().ifBlank { UUID.randomUUID().toString() }
            val resolvedReceipt = resolvedPhotoPathByTxUuid[tx.uuid]
                ?: resolvedPhotoPathByTxUuid[cleanUuid]
                ?: tx.receiptUri
            return tx.copy(
                id = 0L,
                uuid = cleanUuid,
                receiptUri = resolvedReceipt,
                kelasId = targetKelasId
            )
        }

        when (mode) {
            RestoreMode.REPLACE_ALL -> {
                val seenUuids = mutableSetOf<String>()
                val toInsert = payload.transactions.map { tx ->
                    prepareTxForInsert(tx, mapKelasId(tx.kelasId))
                }.map { tx ->
                    if (!seenUuids.add(tx.uuid)) {
                        tx.copy(uuid = UUID.randomUUID().toString())
                    } else {
                        tx
                    }
                }
                if (toInsert.isNotEmpty()) {
                    dao.insertTransactions(toInsert)
                }
                restoredTxCount = toInsert.size
            }

            RestoreMode.MERGE_MISSING -> {
                val existing = dao.getAllTransactionsIncludingDeletedSync()
                val existingKeys = mutableSetOf<String>()
                for (tx in existing) {
                    existingKeys.add(BackupJsonCodec.transactionDedupeKey(tx))
                    existingKeys.add(BackupJsonCodec.legacyTransactionHash(tx, tx.kelasId))
                }
                val missingToInsert = mutableListOf<TransactionEntity>()

                for (tx in payload.transactions) {
                    val mappedKelasId = mapKelasId(tx.kelasId)
                    val uuidKey = tx.uuid.trim().takeIf { it.isNotBlank() }?.let { "uuid:$it" }
                    val hashKey = BackupJsonCodec.legacyTransactionHash(tx, mappedKelasId)
                    val existsAlready = (uuidKey != null && uuidKey in existingKeys) || hashKey in existingKeys
                    if (!existsAlready) {
                        if (uuidKey != null) existingKeys.add(uuidKey)
                        existingKeys.add(hashKey)
                        missingToInsert.add(prepareTxForInsert(tx, mappedKelasId))
                    } else {
                        skippedCount++
                    }
                }

                if (missingToInsert.isNotEmpty()) {
                    dao.insertTransactions(missingToInsert)
                }
                restoredTxCount = missingToInsert.size
            }
        }

        var restoredGoalsCount = 0
        if (goalDao != null) {
            when (mode) {
                RestoreMode.REPLACE_ALL -> {
                    val idMap = mutableMapOf<Long, Long>()
                    val goalKelasByOldId = mutableMapOf<Long, Long>()
                    for (goal in payload.goals) {
                        val mappedKelasId = mapKelasId(goal.kelasId)
                        val cleanGoal = goal.copy(
                            id = 0L,
                            uuid = goal.uuid.trim().ifBlank { UUID.randomUUID().toString() },
                            kelasId = mappedKelasId
                        )
                        val newId = goalDao.insertGoal(cleanGoal)
                        idMap[goal.id] = newId
                        goalKelasByOldId[goal.id] = mappedKelasId
                        restoredGoalsCount++
                    }
                    for (contrib in payload.goalContributions) {
                        val mappedGoalId = idMap[contrib.goalId] ?: continue
                        val mappedKelasId = goalKelasByOldId[contrib.goalId] ?: mapKelasId(contrib.kelasId)
                        val cleanContrib = contrib.copy(
                            id = 0L,
                            goalId = mappedGoalId,
                            uuid = contrib.uuid.trim().ifBlank { UUID.randomUUID().toString() },
                            kelasId = mappedKelasId
                        )
                        goalDao.insertContribution(cleanContrib)
                    }
                }

                RestoreMode.MERGE_MISSING -> {
                    val existingGoals = goalDao.getAllGoalsSync()
                    val existingGoalsByKey = existingGoals.associateBy { BackupJsonCodec.goalDedupeKey(it) }.toMutableMap()
                    val idMap = mutableMapOf<Long, Long>()
                    val newlyInsertedGoalIds = mutableSetOf<Long>()

                    for (goal in payload.goals) {
                        val mappedKelasId = mapKelasId(goal.kelasId)
                        val remappedGoal = goal.copy(kelasId = mappedKelasId)
                        val key = BackupJsonCodec.goalDedupeKey(remappedGoal)
                        val match = existingGoalsByKey[key]
                        if (match != null) {
                            idMap[goal.id] = match.id
                        } else {
                            val cleanGoal = remappedGoal.copy(
                                id = 0L,
                                uuid = goal.uuid.trim().ifBlank { UUID.randomUUID().toString() }
                            )
                            val newId = goalDao.insertGoal(cleanGoal)
                            val insertedGoal = cleanGoal.copy(id = newId)
                            existingGoalsByKey[key] = insertedGoal
                            idMap[goal.id] = newId
                            newlyInsertedGoalIds.add(newId)
                            restoredGoalsCount++
                        }
                    }

                    val existingContribs = goalDao.getAllContributionsSync()
                    val existingContribKeys = existingContribs.map {
                        BackupJsonCodec.goalContributionDedupeKey(it.goalId, it)
                    }.toMutableSet()
                    val existingGoalDeltas = mutableMapOf<Long, Long>()

                    for (contrib in payload.goalContributions) {
                        val mappedGoalId = idMap[contrib.goalId] ?: continue
                        val targetGoal = goalDao.getGoalById(mappedGoalId)
                        val mappedKelasId = targetGoal?.kelasId ?: mapKelasId(contrib.kelasId)
                        val cKey = BackupJsonCodec.goalContributionDedupeKey(mappedGoalId, contrib)
                        if (cKey !in existingContribKeys) {
                            existingContribKeys.add(cKey)
                            val cleanContrib = contrib.copy(
                                id = 0L,
                                goalId = mappedGoalId,
                                uuid = contrib.uuid.trim().ifBlank { UUID.randomUUID().toString() },
                                kelasId = mappedKelasId
                            )
                            goalDao.insertContribution(cleanContrib)
                            if (mappedGoalId !in newlyInsertedGoalIds) {
                                val delta = if (contrib.isWithdrawal) -contrib.amount else contrib.amount
                                existingGoalDeltas[mappedGoalId] = (existingGoalDeltas[mappedGoalId] ?: 0L) + delta
                            }
                        }
                    }

                    for ((goalId, delta) in existingGoalDeltas) {
                        if (delta != 0L) {
                            val targetGoal = goalDao.getGoalById(goalId) ?: continue
                            val updatedAmount = (targetGoal.currentAmount + delta).coerceAtLeast(0L)
                            goalDao.updateGoal(
                                targetGoal.copy(
                                    currentAmount = updatedAmount,
                                    isCompleted = targetGoal.targetAmount > 0L && updatedAmount >= targetGoal.targetAmount
                                )
                            )
                        }
                    }
                }
            }
        }

        if (cashOpnameDao != null) {
            when (mode) {
                RestoreMode.REPLACE_ALL -> {
                    val toInsert = payload.cashOpnames.map {
                        it.copy(
                            id = 0L,
                            uuid = it.uuid.ifBlank { UUID.randomUUID().toString() },
                            kelasId = mapKelasId(it.kelasId)
                        )
                    }
                    if (toInsert.isNotEmpty()) cashOpnameDao.insertOpnames(toInsert)
                }
                RestoreMode.MERGE_MISSING -> {
                    val existingUuids = cashOpnameDao.getAllOpnamesSync().map { it.uuid }.toSet()
                    val missing = payload.cashOpnames
                        .filter { it.uuid.isNotBlank() && it.uuid !in existingUuids }
                        .map { it.copy(id = 0L, kelasId = mapKelasId(it.kelasId)) }
                    if (missing.isNotEmpty()) cashOpnameDao.insertOpnames(missing)
                }
            }
        }

        if (bookLockDao != null) {
            val locksToApply = payload.bookLocks.ifEmpty { listOfNotNull(payload.bookLock) }
            when (mode) {
                RestoreMode.REPLACE_ALL -> {
                    for (lock in locksToApply) {
                        val mappedKelas = mapKelasId(lock.kelasId)
                        bookLockDao.upsertBookLock(lock.copy(id = 0L, kelasId = mappedKelas))
                    }
                }
                RestoreMode.MERGE_MISSING -> {
                    for (lock in locksToApply) {
                        val mappedKelas = mapKelasId(lock.kelasId)
                        val localLock = bookLockDao.getBookLockSync(mappedKelas)
                        if (localLock?.lockDateMillis == null && lock.lockDateMillis != null) {
                            bookLockDao.upsertBookLock(lock.copy(id = 0L, kelasId = mappedKelas))
                        }
                    }
                }
            }
        }

        if (matrixConfigDao != null) {
            when (mode) {
                RestoreMode.REPLACE_ALL -> {
                    if (payload.matrixHolidays.isNotEmpty()) {
                        matrixConfigDao.insertHolidays(
                            payload.matrixHolidays.map {
                                it.copy(
                                    id = 0L,
                                    uuid = it.uuid.ifBlank { UUID.randomUUID().toString() },
                                    kelasId = mapKelasId(it.kelasId)
                                )
                            }
                        )
                    }
                    if (payload.matrixExemptions.isNotEmpty()) {
                        matrixConfigDao.insertExemptions(
                            payload.matrixExemptions.map {
                                it.copy(
                                    id = 0L,
                                    uuid = it.uuid.ifBlank { UUID.randomUUID().toString() },
                                    kelasId = mapKelasId(it.kelasId)
                                )
                            }
                        )
                    }
                    if (payload.memberOverrides.isNotEmpty()) {
                        matrixConfigDao.insertOverrides(
                            payload.memberOverrides.map {
                                it.copy(
                                    id = 0L,
                                    uuid = it.uuid.ifBlank { UUID.randomUUID().toString() },
                                    kelasId = mapKelasId(it.kelasId)
                                )
                            }
                        )
                    }
                }
                RestoreMode.MERGE_MISSING -> {
                    val existingHolidayKeys = matrixConfigDao.getHolidaysSync().map {
                        BackupJsonCodec.holidayDedupeKey(it, it.kelasId)
                    }.toSet()
                    val newHolidays = payload.matrixHolidays.mapNotNull { h ->
                        val mappedCls = mapKelasId(h.kelasId)
                        if (BackupJsonCodec.holidayDedupeKey(h, mappedCls) !in existingHolidayKeys) {
                            h.copy(id = 0L, uuid = h.uuid.ifBlank { UUID.randomUUID().toString() }, kelasId = mappedCls)
                        } else null
                    }
                    if (newHolidays.isNotEmpty()) matrixConfigDao.insertHolidays(newHolidays)

                    val existingExKeys = matrixConfigDao.getExemptionsSync().map {
                        BackupJsonCodec.exemptionDedupeKey(it, it.kelasId)
                    }.toSet()
                    val newExemptions = payload.matrixExemptions.mapNotNull { ex ->
                        val mappedCls = mapKelasId(ex.kelasId)
                        if (BackupJsonCodec.exemptionDedupeKey(ex, mappedCls) !in existingExKeys) {
                            ex.copy(id = 0L, uuid = ex.uuid.ifBlank { UUID.randomUUID().toString() }, kelasId = mappedCls)
                        } else null
                    }
                    if (newExemptions.isNotEmpty()) matrixConfigDao.insertExemptions(newExemptions)

                    val existingOvKeys = matrixConfigDao.getOverridesSync().map {
                        BackupJsonCodec.overrideDedupeKey(it, it.kelasId)
                    }.toSet()
                    val newOverrides = payload.memberOverrides.mapNotNull { ov ->
                        val mappedCls = mapKelasId(ov.kelasId)
                        if (BackupJsonCodec.overrideDedupeKey(ov, mappedCls) !in existingOvKeys) {
                            ov.copy(id = 0L, uuid = ov.uuid.ifBlank { UUID.randomUUID().toString() }, kelasId = mappedCls)
                        } else null
                    }
                    if (newOverrides.isNotEmpty()) matrixConfigDao.insertOverrides(newOverrides)
                }
            }
        }

        if (receiptSequenceDao != null) {
            when (mode) {
                RestoreMode.REPLACE_ALL -> {
                    if (payload.receiptSequences.isNotEmpty()) {
                        receiptSequenceDao.insertSequences(
                            payload.receiptSequences.map {
                                it.copy(id = 0L, kelasId = mapKelasId(it.kelasId))
                            }
                        )
                    }
                }
                RestoreMode.MERGE_MISSING -> {
                    val existing = receiptSequenceDao.getAllSequencesSync()
                        .associateBy { "${it.kelasId}|${it.year}" }
                    val merged = payload.receiptSequences.map { incoming ->
                        val mappedCls = mapKelasId(incoming.kelasId)
                        val localMax = existing["$mappedCls|${incoming.year}"]?.lastNumber ?: 0
                        ReceiptSequenceEntity(
                            year = incoming.year,
                            lastNumber = maxOf(localMax, incoming.lastNumber),
                            kelasId = mappedCls
                        )
                    }
                    if (merged.isNotEmpty()) {
                        receiptSequenceDao.insertSequences(merged)
                    }
                }
            }
        }

        if (memberContactDao != null) {
            when (mode) {
                RestoreMode.REPLACE_ALL -> {
                    if (payload.memberContacts.isNotEmpty()) {
                        memberContactDao.upsertContacts(
                            payload.memberContacts.map {
                                it.copy(
                                    id = 0L,
                                    uuid = it.uuid.ifBlank { UUID.randomUUID().toString() },
                                    kelasId = mapKelasId(it.kelasId)
                                )
                            }
                        )
                    }
                }
                RestoreMode.MERGE_MISSING -> {
                    val existingMap = memberContactDao.getAllContactsSync()
                        .associateBy { "${it.kelasId}|${it.studentKey}" }
                    val toUpsert = payload.memberContacts.mapNotNull { incoming ->
                        val mappedCls = mapKelasId(incoming.kelasId)
                        val current = existingMap["$mappedCls|${incoming.studentKey}"]
                        when {
                            current == null -> incoming.copy(
                                id = 0L,
                                uuid = incoming.uuid.ifBlank { UUID.randomUUID().toString() },
                                kelasId = mappedCls
                            )
                            current.guardianWaNumber.isBlank() && incoming.guardianWaNumber.isNotBlank() -> {
                                current.copy(
                                    guardianWaNumber = incoming.guardianWaNumber,
                                    updatedAtMillis = maxOf(current.updatedAtMillis, incoming.updatedAtMillis)
                                )
                            }
                            else -> null
                        }
                    }
                    if (toUpsert.isNotEmpty()) {
                        memberContactDao.upsertContacts(toUpsert)
                    }
                }
            }
        }

        // Audit log is strictly append-only (uses IGNORE on uuid uniqueness + appends PULIHKAN entry)
        if (auditLogDao != null) {
            if (payload.auditLogs.isNotEmpty()) {
                auditLogDao.insertLogs(
                    payload.auditLogs.map {
                        it.copy(
                            id = 0L,
                            uuid = it.uuid.ifBlank { UUID.randomUUID().toString() },
                            kelasId = mapKelasId(it.kelasId)
                        )
                    }
                )
            }
            auditLogDao.insertLog(
                AuditLogEntity(
                    uuid = UUID.randomUUID().toString(),
                    timestampMillis = nowMillis,
                    entityType = "BACKUP",
                    entityUuid = "restore_${payload.exportedAtMillis}",
                    action = AuditAction.PULIHKAN.name,
                    summary = "Pulihkan $sourceLabel (${mode.title}): ${incomingClasses.size} kelas, $restoredTxCount transaksi, $restoredGoalsCount target dana",
                    kelasId = resolvedActiveClassIdOut[0]
                )
            )
        }

        return Triple(restoredTxCount, skippedCount, restoredGoalsCount)
    }

    suspend fun performBackupNow(
        context: Context,
        accessToken: String,
        driveApi: GoogleDriveApi = OkHttpGoogleDriveApi(),
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        password: String? = null
    ): Result<DriveBackupMetadata> = withContext(Dispatchers.IO) {
        val attemptAt = System.currentTimeMillis()
        val initial = getSettings(context)
        saveSettings(
            context,
            initial.copy(
                driveLastAttemptAt = attemptAt,
                localLastAttemptAt = attemptAt
            )
        )

        runCatching {
            val settings = getSettings(context)
            val resolvedEmail = settings.connectedEmail
                ?: runCatching { driveApi.fetchUserEmail(accessToken) }.getOrNull()
                ?: "Akun Google Terhubung"

            val payload = buildBackupPayload(
                context = context,
                accountEmail = resolvedEmail,
                dao = dao,
                goalDao = goalDao
            )
            val cleanPassword = password?.takeIf { it.isNotBlank() }
            val tempZip = File(context.cacheDir, ".drive_backup_${System.nanoTime()}.tmp")
            try {
                val manifest = KasZipBackupEngine.createZipBackupToFile(
                    context = context,
                    payload = payload,
                    targetZipFile = tempZip,
                    password = cleanPassword
                )
                KasZipBackupEngine.saveFileToLocalArchive(
                    context = context,
                    sourceFile = tempZip,
                    isEncrypted = cleanPassword != null,
                    timestampMillis = attemptAt
                )

                val fileName = OkHttpGoogleDriveApi.generateTimestampedZipName(attemptAt)
                val uploaded = driveApi.uploadBackupZipFile(
                    accessToken = accessToken,
                    zipFile = tempZip,
                    fileName = fileName,
                    transactionCount = payload.transactions.size,
                    rosterCount = payload.studentRoster.size,
                    balance = payload.balance
                )

            val successAt = System.currentTimeMillis()
            val updatedSettings = settings.copy(
                connectedEmail = resolvedEmail,
                lastBackupMillis = successAt,
                lastBackupStatus = "Berhasil dicadangkan (${payload.transactions.size} transaksi, ${manifest.photoCount} foto)",
                lastBackupFileId = uploaded.fileId.ifBlank { settings.lastBackupFileId },
                lastBackedUpTransactionCount = payload.transactions.size,
                localLastAttemptAt = attemptAt,
                localLastSuccessAt = successAt,
                localLastError = null,
                driveLastAttemptAt = attemptAt,
                driveLastSuccessAt = successAt,
                driveLastError = null,
                driveErrorType = BackupErrorType.NONE
            )
            saveSettings(context, updatedSettings)

                uploaded.copy(
                    transactionCount = uploaded.transactionCount ?: payload.transactions.size,
                    rosterCount = uploaded.rosterCount ?: payload.studentRoster.size,
                    balance = uploaded.balance ?: payload.balance
                )
            } finally {
                runCatching { tempZip.delete() }
            }
        }.onFailure { err ->
            val (errType, friendlyMsg) = classifyDriveError(context, err)
            recordDriveError(context, errType, friendlyMsg, attemptAt)
        }
    }

    suspend fun checkRemoteBackup(
        context: Context,
        accessToken: String,
        driveApi: GoogleDriveApi = OkHttpGoogleDriveApi()
    ): Result<DriveBackupMetadata?> = withContext(Dispatchers.IO) {
        runCatching {
            val current = getSettings(context)
            val email = current.connectedEmail ?: runCatching {
                driveApi.fetchUserEmail(accessToken)
            }.getOrNull()
            if (!email.isNullOrBlank() && email != current.connectedEmail) {
                saveSettings(context, current.copy(connectedEmail = email))
            }

            val meta = driveApi.findLatestBackupFile(accessToken)
            if (meta != null && meta.fileId.isNotBlank()) {
                val latest = getSettings(context)
                saveSettings(context, latest.copy(lastBackupFileId = meta.fileId))
            }
            meta
        }
    }

    suspend fun downloadBackupBytesFromDrive(
        context: Context,
        accessToken: String,
        fileId: String? = null,
        driveApi: GoogleDriveApi = OkHttpGoogleDriveApi()
    ): Result<Pair<DriveBackupMetadata, ByteArray>> = withContext(Dispatchers.IO) {
        runCatching {
            val remoteMeta = if (!fileId.isNullOrBlank()) {
                driveApi.listBackupFiles(accessToken).find { it.fileId == fileId }
                    ?: driveApi.findLatestBackupFile(accessToken)
            } else {
                driveApi.findLatestBackupFile(accessToken)
            } ?: error("Belum ada file backup Kas Kelas di Google Drive akun ini.")

            val bytes = driveApi.downloadBackupBytes(accessToken, remoteMeta.fileId)
            remoteMeta to bytes
        }
    }

    suspend fun restoreFromDrive(
        context: Context,
        accessToken: String,
        mode: RestoreMode,
        driveApi: GoogleDriveApi = OkHttpGoogleDriveApi(),
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null,
        password: String? = null
    ): Result<RestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val remoteMeta = driveApi.findLatestBackupFile(accessToken)
                ?: error("Belum ada file backup Kas Kelas di Google Drive akun ini.")

            val bytes = driveApi.downloadBackupBytes(accessToken, remoteMeta.fileId)
            val outcome = inspectBackupBytes(
                context = context,
                rawBytes = bytes,
                sourceLabel = "Google Drive (${remoteMeta.fileName})",
                password = password,
                dao = dao,
                goalDao = goalDao
            )
            val inspected = when (outcome) {
                BackupInspectOutcome.NeedsPassword ->
                    error("File backup Drive terenkripsi. Masukkan password terlebih dahulu.")
                is BackupInspectOutcome.Invalid -> error(outcome.message)
                is BackupInspectOutcome.Ready -> outcome.data
            }

            val summary = executeInspectedRestore(
                context = context,
                inspected = inspected,
                mode = mode,
                dao = dao,
                goalDao = goalDao,
                database = database
            )

            val settings = getSettings(context)
            saveSettings(
                context,
                settings.copy(
                    connectedEmail = settings.connectedEmail
                        ?: inspected.payload.accountEmail.takeIf { it.isNotBlank() },
                    lastBackupFileId = remoteMeta.fileId,
                    lastRestoreMillis = System.currentTimeMillis(),
                    lastBackupStatus = "Berhasil dipulihkan (${summary.restoredTransactionsCount} transaksi)"
                )
            )
            summary
        }.onFailure { err ->
            LocalDiagnosticsLogger.logError(context, "DriveRestore", "Gagal memulihkan backup dari Drive", err)
        }
    }

    fun syncWorkSchedule(context: Context, settings: DriveBackupSettings) {
        val workManager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        if (!settings.autoBackupEnabled || !settings.isConnected) {
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val periodicRequest = PeriodicWorkRequestBuilder<DriveBackupWorker>(
            settings.intervalHours.toLong().coerceIn(12L, 24L),
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
    }

    fun scheduleDebouncedBackupOnDataChange(context: Context) {
        val settings = getSettings(context)
        if (!settings.autoBackupEnabled || !settings.syncOnDataChange || !settings.isConnected) {
            return
        }
        val workManager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val immediateRequest = OneTimeWorkRequestBuilder<DriveBackupWorker>()
            .setConstraints(constraints)
            .setInitialDelay(10, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK,
            ExistingWorkPolicy.REPLACE,
            immediateRequest
        )
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
