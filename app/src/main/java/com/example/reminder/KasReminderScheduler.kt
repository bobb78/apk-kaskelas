package com.example.reminder

import android.content.Context
import android.os.Build
import androidx.annotation.Keep
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.backup.DriveBackupManager
import com.example.data.KasDatabase
import com.example.ui.components.BackupHealthLevel
import com.example.ui.components.computeBackupHealthStatus
import java.util.Calendar
import java.util.concurrent.TimeUnit

object KasReminderScheduler {

    const val UNIQUE_DUES_REMINDER_WORK = "kas_dues_scheduled_reminder_chain"
    const val UNIQUE_BACKUP_REMINDER_WORK = "kas_backup_red_reminder_periodic"

    /**
     * Pure calculation returning delay in milliseconds until the next matching weekday & HH:mm.
     * Uses Calendar.SUNDAY(1)..Calendar.SATURDAY(7).
     */
    fun computeNextDelayMillis(
        nowMillis: Long,
        daysOfWeek: List<Int>,
        hour: Int,
        minute: Int
    ): Long {
        val allowedDays = daysOfWeek
            .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
            .distinct()
            .ifEmpty { listOf(Calendar.FRIDAY) }
            .toSet()

        val targetHour = hour.coerceIn(0, 23)
        val targetMinute = minute.coerceIn(0, 59)

        val candidate = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, targetHour)
            set(Calendar.MINUTE, targetMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        for (dayOffset in 0..7) {
            if (dayOffset > 0) {
                candidate.add(Calendar.DAY_OF_YEAR, 1)
            }
            val dow = candidate.get(Calendar.DAY_OF_WEEK)
            if (dow in allowedDays && candidate.timeInMillis > nowMillis + 5_000L) {
                return (candidate.timeInMillis - nowMillis).coerceAtLeast(15_000L)
            }
        }
        return TimeUnit.DAYS.toMillis(7)
    }

    fun scheduleNextDuesReminder(
        context: Context,
        settings: ReminderSettings = KasReminderManager.getSettings(context)
    ) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        if (!settings.enabled) {
            wm.cancelUniqueWork(UNIQUE_DUES_REMINDER_WORK)
            return
        }
        val delayMs = computeNextDelayMillis(
            nowMillis = System.currentTimeMillis(),
            daysOfWeek = settings.scheduledDaysOfWeek,
            hour = settings.hour,
            minute = settings.minute
        )
        val request = OneTimeWorkRequestBuilder<KasReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniqueWork(
            UNIQUE_DUES_REMINDER_WORK,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun scheduleNextBackupCheck(
        context: Context,
        settings: ReminderSettings = KasReminderManager.getSettings(context)
    ) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        if (!settings.backupReminderEnabled) {
            wm.cancelUniqueWork(UNIQUE_BACKUP_REMINDER_WORK)
            return
        }
        val periodic = PeriodicWorkRequestBuilder<BackupHealthReminderWorker>(12, TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork(
            UNIQUE_BACKUP_REMINDER_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic
        )
    }

    fun rescheduleAll(context: Context) {
        val settings = KasReminderManager.getSettings(context)
        scheduleNextDuesReminder(context, settings)
        scheduleNextBackupCheck(context, settings)
    }

    fun isBatteryAggressiveOem(manufacturer: String = Build.MANUFACTURER, brand: String = Build.BRAND): Boolean {
        val combo = "$manufacturer $brand".lowercase()
        return listOf("vivo", "oppo", "xiaomi", "redmi", "poco", "realme").any { it in combo }
    }

    fun oemBrandDisplayName(manufacturer: String = Build.MANUFACTURER, brand: String = Build.BRAND): String {
        val combo = "$manufacturer $brand".lowercase()
        return when {
            "vivo" in combo -> "vivo"
            "oppo" in combo -> "OPPO"
            "realme" in combo -> "realme"
            "poco" in combo -> "POCO"
            "redmi" in combo -> "Redmi"
            "xiaomi" in combo -> "Xiaomi"
            else -> manufacturer.ifBlank { "HP Anda" }
        }
    }

    internal suspend fun evaluateAndMaybeNotifyBackupRed(context: Context) {
        val reminderSettings = KasReminderManager.getSettings(context)
        if (!reminderSettings.backupReminderEnabled) return
        val todayKey = GuardianPhoneHelper.todayDayKey()
        if (reminderSettings.lastBackupReminderDayKey == todayKey) return

        val driveSettings = DriveBackupManager.getSettings(context)
        val health = computeBackupHealthStatus(driveSettings)
        if (health.level != BackupHealthLevel.RED) return

        val txCount = runCatching {
            KasDatabase.getDatabase(context).transactionDao().getTransactionCount()
        }.getOrDefault(0)
        if (txCount <= 0) return

        val message = if (driveSettings.effectiveLastSuccessAt <= 0L) {
            "Belum ada cadangan data kas. Ketuk untuk membuat backup .zip atau Google Drive."
        } else {
            "Cadangan kas sudah lebih dari 7 hari (${health.badgeLabel}). Ketuk untuk mencadangkan sekarang."
        }
        KasNotificationHelper.showRedBackupReminderNotification(context, message)
        KasReminderManager.markBackupReminderSentToday(context, todayKey)
    }
}

@Keep
class KasReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = KasReminderManager.getSettings(applicationContext)
        if (!settings.enabled) {
            return Result.success()
        }

        runCatching {
            val now = System.currentTimeMillis()
            val roster = KasReminderManager.getStudentRoster(applicationContext)
            if (roster.isNotEmpty()) {
                val db = KasDatabase.getDatabase(applicationContext)
                val transactions = db.transactionDao().getAllTransactionsSync()
                val holidays = db.matrixConfigDao().getHolidaysSync()
                val exemptions = db.matrixConfigDao().getExemptionsSync()
                val overrides = db.matrixConfigDao().getOverridesSync()

                val activeYm = YearMonthKey.fromMillis(now)
                val maxWeeks = if (settings.showWeek5) 5 else 4
                val cal = Calendar.getInstance().apply { timeInMillis = now }
                val activeWeek = ((cal.get(Calendar.DAY_OF_MONTH) - 1) / 7 + 1).coerceIn(1, maxWeeks)

                val summary = DuesMatrixCalculator.calculate(
                    roster = roster,
                    transactions = transactions,
                    monthlyTargetAmount = settings.monthlyTargetAmount,
                    activeMonth = activeYm,
                    showWeek5 = settings.showWeek5,
                    holidays = holidays,
                    exemptions = exemptions,
                    overrides = overrides,
                    referenceCurrentMonth = activeYm
                )

                val weekUnpaidCount = summary.rows.count { row ->
                    val status = row.activeMonth.weekStatuses.getOrNull(activeWeek - 1)
                    status == WeekCellStatus.UNPAID || status == WeekCellStatus.PARTIAL
                }.let { count ->
                    if (count > 0) count else summary.arrearsMembersCount
                }

                if (weekUnpaidCount > 0 || summary.totalArrearsAmount > 0L) {
                    KasNotificationHelper.showDuesArrearsNotification(
                        context = applicationContext,
                        unpaidCount = weekUnpaidCount.coerceAtLeast(summary.arrearsMembersCount),
                        activeWeekNumber = activeWeek,
                        totalArrearsAmount = summary.totalArrearsAmount
                    )
                }
            }
            KasReminderScheduler.evaluateAndMaybeNotifyBackupRed(applicationContext)
        }

        // Chain the next scheduled reminder occurrence
        KasReminderScheduler.scheduleNextDuesReminder(applicationContext, KasReminderManager.getSettings(applicationContext))
        return Result.success()
    }
}

@Keep
class BackupHealthReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        runCatching {
            KasReminderScheduler.evaluateAndMaybeNotifyBackupRed(applicationContext)
        }
        return Result.success()
    }
}
