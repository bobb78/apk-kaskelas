package com.example.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.formatRupiah

object KasNotificationHelper {

    const val CHANNEL_DUES_REMINDER = "kas_dues_reminder"
    const val CHANNEL_BACKUP_REMINDER = "kas_backup_reminder"
    const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    const val EXTRA_OPEN_ADD_FORM = "extra_open_add_form"

    private const val NOTIF_ID_DUES = 2401
    private const val NOTIF_ID_BACKUP = 2402

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val duesChannel = NotificationChannel(
            CHANNEL_DUES_REMINDER,
            "Pengingat Iuran Kas",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Pengingat jadwal tagihan iuran kas kelas"
        }

        val backupChannel = NotificationChannel(
            CHANNEL_BACKUP_REMINDER,
            "Pengingat Backup Data",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Pengingat saat indikator backup berwarna merah (>7 hari atau belum pernah backup)"
        }

        manager.createNotificationChannel(duesChannel)
        manager.createNotificationChannel(backupChannel)
    }

    fun showDuesArrearsNotification(
        context: Context,
        unpaidCount: Int,
        activeWeekNumber: Int,
        totalArrearsAmount: Long,
        detailSummary: String? = null
    ) {
        if (unpaidCount <= 0 && totalArrearsAmount <= 0L) return
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_INITIAL_TAB, 3) // Tab Anggota & Matriks
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIF_ID_DUES,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = detailSummary?.takeIf { it.isNotBlank() } ?: buildString {
            append("$unpaidCount siswa belum bayar M$activeWeekNumber")
            if (totalArrearsAmount > 0L) {
                append(" • Tunggakan ${formatRupiah(totalArrearsAmount)}")
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_DUES_REMINDER)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Pengingat Iuran Kas Kelas")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_DUES, notification)
        }
    }

    fun showRedBackupReminderNotification(
        context: Context,
        detailMessage: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_INITIAL_TAB, 4) // Tab Backup
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIF_ID_BACKUP,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_BACKUP_REMINDER)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Cadangkan Data Kas Kelas")
            .setContentText(detailMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detailMessage))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_BACKUP, notification)
        }
    }
}
