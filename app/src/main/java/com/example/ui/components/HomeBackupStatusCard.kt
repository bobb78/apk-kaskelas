package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.backup.BackupErrorType
import com.example.backup.DriveBackupSettings
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasExpenseContainer
import com.example.ui.theme.kasGoldColor
import com.example.ui.theme.kasGoldContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BackupHealthLevel {
    GREEN,
    YELLOW,
    RED
}

data class BackupHealthStatus(
    val level: BackupHealthLevel,
    val badgeLabel: String,
    val headline: String,
    val detailText: String,
    val specificErrorBanner: String?
)

private const val BACKUP_DAY_MILLIS = 86_400_000L

fun computeBackupHealthStatus(
    settings: DriveBackupSettings,
    nowMillis: Long = System.currentTimeMillis()
): BackupHealthStatus {
    val lastSuccess = settings.effectiveLastSuccessAt
    val ageMillis = if (lastSuccess > 0L) (nowMillis - lastSuccess).coerceAtLeast(0L) else Long.MAX_VALUE
    val ageDays = if (lastSuccess > 0L) ageMillis / BACKUP_DAY_MILLIS else Long.MAX_VALUE

    val level = when {
        lastSuccess <= 0L -> BackupHealthLevel.RED
        ageMillis < 3L * BACKUP_DAY_MILLIS -> BackupHealthLevel.GREEN
        ageMillis <= 7L * BACKUP_DAY_MILLIS -> BackupHealthLevel.YELLOW
        else -> BackupHealthLevel.RED
    }

    val badgeLabel = when (level) {
        BackupHealthLevel.GREEN -> "Aman (<3 hari)"
        BackupHealthLevel.YELLOW -> "Segera Backup (${ageDays.coerceIn(3L, 7L)} hari)"
        BackupHealthLevel.RED -> if (lastSuccess <= 0L) "Belum Pernah Backup" else "Perlu Backup (>7 hari)"
    }

    val headline = when (level) {
        BackupHealthLevel.GREEN -> "Data Kas Terlindungi"
        BackupHealthLevel.YELLOW -> "Waktunya Mencadangkan Kas"
        BackupHealthLevel.RED -> if (lastSuccess <= 0L) "Belum Ada Cadangan Data" else "Cadangan Sudah Usang"
    }

    val specificError = when {
        settings.driveErrorType == BackupErrorType.TOKEN_EXPIRED ->
            settings.driveLastError ?: BackupErrorType.TOKEN_EXPIRED.label
        settings.driveErrorType == BackupErrorType.DRIVE_FULL ->
            settings.driveLastError ?: BackupErrorType.DRIVE_FULL.label
        settings.driveErrorType == BackupErrorType.NO_WIFI ->
            settings.driveLastError ?: BackupErrorType.NO_WIFI.label
        settings.driveErrorType == BackupErrorType.NO_NETWORK ->
            settings.driveLastError ?: BackupErrorType.NO_NETWORK.label
        !settings.isConnected ->
            "Google Drive belum login — cadangan hanya tersimpan di memori lokal."
        !settings.driveLastError.isNullOrBlank() && settings.driveLastAttemptAt >= settings.driveLastSuccessAt ->
            settings.driveLastError
        !settings.localLastError.isNullOrBlank() && settings.localLastAttemptAt >= settings.localLastSuccessAt ->
            settings.localLastError
        else -> null
    }

    val idLocale = Locale.forLanguageTag("id-ID")
    val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale)
    val localText = if (settings.localLastSuccessAt > 0L) {
        "Lokal: ${fmt.format(Date(settings.localLastSuccessAt))}"
    } else {
        "Lokal: belum ada"
    }
    val driveText = when {
        !settings.isConnected -> "Drive: belum login"
        settings.driveLastSuccessAt > 0L -> "Drive: ${fmt.format(Date(settings.driveLastSuccessAt))}"
        else -> "Drive: belum pernah"
    }
    val attemptNote = if (
        settings.effectiveLastAttemptAt > lastSuccess &&
        settings.effectiveLastAttemptAt > 0L
    ) {
        " • Coba terakhir: ${fmt.format(Date(settings.effectiveLastAttemptAt))}"
    } else {
        ""
    }

    return BackupHealthStatus(
        level = level,
        badgeLabel = badgeLabel,
        headline = headline,
        detailText = "$localText • $driveText$attemptNote",
        specificErrorBanner = specificError
    )
}

@Composable
fun HomeBackupStatusCard(
    settings: DriveBackupSettings,
    isBusy: Boolean = false,
    onBackupNowClick: () -> Unit,
    onManageBackupClick: () -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = System.currentTimeMillis()
) {
    val health = remember(settings, nowMillis) {
        computeBackupHealthStatus(settings = settings, nowMillis = nowMillis)
    }

    val accentColor = when (health.level) {
        BackupHealthLevel.GREEN -> kasIncomeColor()
        BackupHealthLevel.YELLOW -> kasGoldColor()
        BackupHealthLevel.RED -> kasExpenseColor()
    }
    val containerColor = when (health.level) {
        BackupHealthLevel.GREEN -> kasIncomeContainer()
        BackupHealthLevel.YELLOW -> kasGoldContainer()
        BackupHealthLevel.RED -> kasExpenseContainer()
    }
    val statusIcon = when (health.level) {
        BackupHealthLevel.GREEN -> Icons.Rounded.CheckCircle
        BackupHealthLevel.YELLOW -> Icons.Rounded.Schedule
        BackupHealthLevel.RED -> Icons.Rounded.ErrorOutline
    }
    val errorColor = kasExpenseColor()
    val errorContainer = kasExpenseContainer()
    val warnColor = kasGoldColor()
    val warnContainer = kasGoldContainer()

    val hasHardError = settings.driveErrorType in setOf(
        BackupErrorType.TOKEN_EXPIRED,
        BackupErrorType.DRIVE_FULL,
        BackupErrorType.NO_WIFI,
        BackupErrorType.NO_NETWORK,
        BackupErrorType.UNKNOWN
    ) || !settings.localLastError.isNullOrBlank()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_backup_status_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.40f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(containerColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = health.badgeLabel,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = health.headline,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = health.detailText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = containerColor,
                    modifier = Modifier.testTag("home_backup_status_badge")
                ) {
                    Text(
                        text = health.badgeLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Specific in-app error / warning banner (no OS notifications)
            val errBanner = health.specificErrorBanner
            if (!errBanner.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = (if (hasHardError) errorContainer else warnContainer).copy(alpha = 0.65f),
                    border = BorderStroke(
                        1.dp,
                        (if (hasHardError) errorColor else warnColor).copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .testTag("home_backup_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (hasHardError) Icons.Rounded.ErrorOutline else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (hasHardError) errorColor else warnColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = errBanner,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onBackupNowClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("home_backup_now_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBusy) "Mencadangkan..." else "Cadangkan sekarang",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onManageBackupClick,
                    enabled = !isBusy,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("home_open_backup_tab_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "Kelola",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
