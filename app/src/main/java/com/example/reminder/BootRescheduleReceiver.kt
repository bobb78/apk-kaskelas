package com.example.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.annotation.Keep
import com.example.backup.DriveBackupManager
import com.example.backup.TrashPurgeWorker

@Keep
class BootRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val appCtx = context.applicationContext
            KasReminderScheduler.rescheduleAll(appCtx)
            TrashPurgeWorker.scheduleDailyTrashPurge(appCtx)
            DriveBackupManager.syncWorkSchedule(appCtx, DriveBackupManager.getSettings(appCtx))
        }
    }
}
