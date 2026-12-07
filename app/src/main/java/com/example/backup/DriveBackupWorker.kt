package com.example.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * WorkManager background worker that automatically syncs .zip backups to Google Drive
 * with exponential backoff and honest error/timestamp recording (never fakes success).
 */
class DriveBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = DriveBackupManager.getSettings(applicationContext)
        if (!settings.autoBackupEnabled) {
            return Result.success()
        }
        if (!settings.isConnected) {
            DriveBackupManager.recordDriveError(
                applicationContext,
                BackupErrorType.NOT_SIGNED_IN,
                BackupErrorType.NOT_SIGNED_IN.label
            )
            return Result.failure()
        }

        if (settings.wifiOnly && !DriveBackupManager.hasWifiConnection(applicationContext)) {
            DriveBackupManager.recordDriveError(
                applicationContext,
                BackupErrorType.NO_WIFI,
                BackupErrorType.NO_WIFI.label
            )
            return Result.retry()
        }

        if (!DriveBackupManager.hasInternetConnection(applicationContext)) {
            DriveBackupManager.recordDriveError(
                applicationContext,
                BackupErrorType.NO_NETWORK,
                BackupErrorType.NO_NETWORK.label
            )
            return Result.retry()
        }

        return when (val auth = DriveBackupManager.authorizeDrive(applicationContext)) {
            is DriveAuthOutcome.Authorized -> {
                val backupResult = DriveBackupManager.performBackupNow(
                    context = applicationContext,
                    accessToken = auth.accessToken
                )
                if (backupResult.isSuccess) {
                    Result.success()
                } else {
                    val error = backupResult.exceptionOrNull()
                    when (error) {
                        is DriveAuthExpiredException -> {
                            DriveBackupManager.recordDriveError(
                                applicationContext,
                                BackupErrorType.TOKEN_EXPIRED,
                                BackupErrorType.TOKEN_EXPIRED.label
                            )
                            Result.failure()
                        }
                        is DriveQuotaExceededException -> {
                            DriveBackupManager.recordDriveError(
                                applicationContext,
                                BackupErrorType.DRIVE_FULL,
                                BackupErrorType.DRIVE_FULL.label
                            )
                            Result.failure()
                        }
                        else -> {
                            val (errType, msg) = DriveBackupManager.classifyDriveError(applicationContext, error)
                            DriveBackupManager.recordDriveError(applicationContext, errType, msg)
                            if (runAttemptCount < 4) Result.retry() else Result.failure()
                        }
                    }
                }
            }

            is DriveAuthOutcome.NeedsConsent -> {
                DriveBackupManager.recordDriveError(
                    applicationContext,
                    BackupErrorType.TOKEN_EXPIRED,
                    "Token Google Drive habis / perlu persetujuan ulang."
                )
                Result.failure()
            }

            is DriveAuthOutcome.Error -> {
                DriveBackupManager.recordDriveError(
                    applicationContext,
                    BackupErrorType.UNKNOWN,
                    auth.message
                )
                if (runAttemptCount < 4) Result.retry() else Result.failure()
            }
        }
    }
}
