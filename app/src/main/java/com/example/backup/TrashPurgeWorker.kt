package com.example.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.DatabaseSafetyManager
import com.example.data.KasDatabase
import com.example.data.KasRepository
import java.util.concurrent.TimeUnit

class TrashPurgeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val dbFile = applicationContext.getDatabasePath(KasDatabase.DATABASE_NAME)
            val diskVersion = DatabaseSafetyManager.readDiskUserVersion(dbFile)
            if (diskVersion in 1 until KasDatabase.DATABASE_VERSION) {
                return Result.success()
            }
            val db = KasDatabase.getDatabase(applicationContext)
            val repository = KasRepository.fromDatabase(applicationContext, db)
            repository.purgeExpiredTrash(retentionDays = RETENTION_DAYS)
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "kas_trash_auto_purge"
        const val RETENTION_DAYS = 30

        fun scheduleDailyTrashPurge(context: Context) {
            val request = PeriodicWorkRequestBuilder<TrashPurgeWorker>(1, TimeUnit.DAYS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
        }
    }
}
