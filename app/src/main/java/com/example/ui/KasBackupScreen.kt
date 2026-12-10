package com.example.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.backup.BackupErrorType
import com.example.backup.BackupInspectOutcome
import com.example.backup.BackupUiState
import com.example.backup.DriveAuthOutcome
import com.example.backup.DriveBackupManager
import com.example.backup.DriveBackupSettings
import com.example.backup.LocalBackupFileInfo
import com.example.backup.OkHttpGoogleDriveApi
import com.example.backup.RestoreMode
import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Share
import com.example.data.KasDatabase
import com.example.data.formatRupiah
import com.example.diagnostics.DiagnosticsSnapshot
import com.example.diagnostics.LocalDiagnosticsLogger
import com.example.ui.components.BackupExportOptionsDialog
import com.example.ui.components.RestorePasswordDialog
import com.example.ui.components.RestorePreviewDialog
import com.example.ui.theme.GeoBrandBlue
import com.example.ui.theme.GeoNavy
import com.example.ui.theme.GeoSoftBlueContainer
import com.example.ui.theme.LocalKasIsDark
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasGoldColor
import com.example.ui.theme.kasGoldContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import com.example.update.ReleaseUpdateChecker
import com.example.update.ReleaseUpdateInfo
import com.example.update.UpdateCheckOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PendingDriveAction {
    CONNECT,
    BACKUP_NOW,
    CHECK_REMOTE,
    INSPECT_DRIVE_RESTORE
}

private enum class ExportOptionsTarget {
    LOCAL_ZIP,
    GOOGLE_DRIVE_ZIP
}

@Composable
fun KasBackupScreen(
    viewModel: KasViewModel,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val backupSettings by viewModel.driveBackupSettings.collectAsStateWithLifecycle()
    val uiState by viewModel.backupUiState.collectAsStateWithLifecycle()
    val transactions by viewModel.allTransactions.collectAsStateWithLifecycle()
    val roster by viewModel.studentRoster.collectAsStateWithLifecycle()
    val goals by viewModel.allGoals.collectAsStateWithLifecycle()
    val allClasses by viewModel.allClasses.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshLocalBackupArchive()
    }

    var pendingAction by remember { mutableStateOf<PendingDriveAction?>(null) }
    var pendingDrivePassword by remember { mutableStateOf<String?>(null) }
    var pendingDriveFileIdToInspect by remember { mutableStateOf<String?>(null) }

    var exportOptionsTarget by remember { mutableStateOf<ExportOptionsTarget?>(null) }
    var pendingZipBytesToSave by remember { mutableStateOf<Pair<ByteArray, Int>?>(null) }
    var pendingPasswordBytes by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }
    var passwordDialogError by remember { mutableStateOf<String?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupInspectOutcome.Ready?>(null) }

    fun handleInspectBytes(bytes: ByteArray, sourceLabel: String, password: String? = null) {
        viewModel.inspectBackupBytes(
            rawBytes = bytes,
            sourceLabel = sourceLabel,
            password = password
        ) { outcome ->
            when (outcome) {
                BackupInspectOutcome.NeedsPassword -> {
                    passwordDialogError = null
                    pendingPasswordBytes = sourceLabel to bytes
                }

                is BackupInspectOutcome.Invalid -> {
                    if (pendingPasswordBytes != null && outcome.errorType == BackupErrorType.WRONG_PASSWORD) {
                        passwordDialogError = outcome.message
                    } else {
                        pendingPasswordBytes = null
                        passwordDialogError = null
                        onShowMessage(outcome.message)
                    }
                }

                is BackupInspectOutcome.Ready -> {
                    pendingPasswordBytes = null
                    passwordDialogError = null
                    pendingRestorePreview = outcome
                }
            }
        }
    }

    val saveBackupZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val pendingZip = pendingZipBytesToSave
        pendingZipBytesToSave = null
        if (uri != null && pendingZip != null) {
            scope.launch {
                val writeResult = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(pendingZip.first)
                        } ?: error("Gagal membuka berkas tujuan")
                    }
                }
                if (writeResult.isSuccess) {
                    onShowMessage("Backup .zip tersimpan (${transactions.size} transaksi, ${pendingZip.second} foto nota)!")
                } else {
                    onShowMessage("Gagal menulis file backup .zip.")
                }
            }
        }
    }

    val saveBackupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportLocalBackupJson { res ->
                res.onSuccess { jsonStr ->
                    val writeResult = runCatching {
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                            it.write(jsonStr)
                        } ?: error("Gagal membuka berkas tujuan")
                    }
                    if (writeResult.isSuccess) {
                        onShowMessage("Backup file JSON berhasil disimpan (${transactions.size} transaksi)!")
                    } else {
                        onShowMessage("Gagal menulis file backup JSON.")
                    }
                }.onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "Gagal menyiapkan backup JSON.")
                }
            }
        }
    }

    val openBackupDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val readRes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            input.readBytes()
                        } ?: error("Gagal membaca file backup")
                    }
                }
                readRes.onSuccess { bytes ->
                    if (bytes.isEmpty()) {
                        onShowMessage("File backup yang dipilih kosong.")
                    } else {
                        val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "File Pilihan"
                        handleInspectBytes(bytes, fileName)
                    }
                }.onFailure {
                    onShowMessage("Gagal membaca file backup yang dipilih.")
                }
            }
        }
    }

    fun executeAuthorizedAction(action: PendingDriveAction, accessToken: String) {
        when (action) {
            PendingDriveAction.CONNECT -> {
                viewModel.handleGoogleDriveConnected(accessToken) { _, msg ->
                    onShowMessage(msg)
                }
            }

            PendingDriveAction.BACKUP_NOW -> {
                val pwd = pendingDrivePassword
                pendingDrivePassword = null
                viewModel.backupToDriveWithToken(accessToken, password = pwd) { _, msg ->
                    onShowMessage(msg)
                }
            }

            PendingDriveAction.CHECK_REMOTE -> {
                viewModel.checkRemoteDriveBackupWithToken(accessToken) { _, msg ->
                    onShowMessage(msg)
                }
            }

            PendingDriveAction.INSPECT_DRIVE_RESTORE -> {
                val fileId = pendingDriveFileIdToInspect
                pendingDriveFileIdToInspect = null
                viewModel.downloadDriveBackupBytesForInspect(
                    accessToken = accessToken,
                    fileId = fileId
                ) { downloadRes ->
                    downloadRes.onSuccess { (label, bytes) ->
                        handleInspectBytes(bytes, label)
                    }.onFailure { err ->
                        onShowMessage(err.localizedMessage ?: "Gagal mengunduh file backup dari Google Drive.")
                    }
                }
            }
        }
    }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val action = pendingAction ?: PendingDriveAction.CONNECT
        pendingAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            val tokenRes = DriveBackupManager.extractTokenFromIntent(context, result.data)
            tokenRes.onSuccess { token ->
                executeAuthorizedAction(action, token)
            }.onFailure { err ->
                onShowMessage(err.localizedMessage ?: "Otorisasi Google Drive dibatalkan.")
            }
        } else {
            onShowMessage("Persetujuan Google Drive dibatalkan.")
        }
    }

    fun launchWithDriveAuth(action: PendingDriveAction) {
        scope.launch {
            when (val authOutcome = DriveBackupManager.authorizeDrive(context)) {
                is DriveAuthOutcome.Authorized -> {
                    executeAuthorizedAction(action, authOutcome.accessToken)
                }

                is DriveAuthOutcome.NeedsConsent -> {
                    pendingAction = action
                    runCatching {
                        authLauncher.launch(
                            IntentSenderRequest.Builder(authOutcome.pendingIntent.intentSender).build()
                        )
                    }.onFailure {
                        onShowMessage("Gagal membuka dialog izin Google Drive.")
                    }
                }

                is DriveAuthOutcome.Error -> {
                    onShowMessage(authOutcome.message)
                }
            }
        }
    }

    KasBackupContent(
        settings = backupSettings,
        uiState = uiState,
        localTransactionCount = transactions.size,
        localRosterCount = roster.size,
        localGoalCount = goals.size,
        localClassCount = allClasses.size,
        onConnectOrBackupClick = {
            if (!backupSettings.isConnected || uiState.needsReauth) {
                launchWithDriveAuth(PendingDriveAction.CONNECT)
            } else {
                exportOptionsTarget = ExportOptionsTarget.GOOGLE_DRIVE_ZIP
            }
        },
        onUpdateSettings = { updated ->
            viewModel.updateDriveBackupSettings(updated)
            if (updated.autoBackupEnabled && !updated.isConnected) {
                launchWithDriveAuth(PendingDriveAction.CONNECT)
            } else if (updated.autoBackupEnabled) {
                onShowMessage("Backup otomatis Google Drive diperbarui (setiap ${updated.intervalHours} jam).")
            } else {
                onShowMessage("Backup otomatis terjadwal dinonaktifkan.")
            }
        },
        onCheckRemoteBackup = { launchWithDriveAuth(PendingDriveAction.CHECK_REMOTE) },
        onRestoreBackup = { _ ->
            pendingDriveFileIdToInspect = uiState.remoteBackup?.fileId
            launchWithDriveAuth(PendingDriveAction.INSPECT_DRIVE_RESTORE)
        },
        onInspectDriveBackup = { selectedFileId ->
            pendingDriveFileIdToInspect = selectedFileId ?: uiState.remoteBackup?.fileId
            launchWithDriveAuth(PendingDriveAction.INSPECT_DRIVE_RESTORE)
        },
        onDisconnect = {
            viewModel.disconnectDriveAccount {
                onShowMessage("Akun Google Drive berhasil diputuskan.")
            }
        },
        onExportLocalZipClick = {
            exportOptionsTarget = ExportOptionsTarget.LOCAL_ZIP
        },
        onImportLocalZipClick = {
            runCatching {
                openBackupDocumentLauncher.launch(arrayOf("application/zip", "application/json", "application/octet-stream", "*/*"))
            }.onFailure {
                onShowMessage("Pemilih berkas tidak tersedia pada perangkat ini.")
            }
        },
        onInspectLocalArchiveFile = { info ->
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { File(info.filePath).readBytes() }.getOrNull()
                }
                if (bytes == null || bytes.isEmpty()) {
                    onShowMessage("File arsip '${info.fileName}' tidak ditemukan.")
                    viewModel.refreshLocalBackupArchive()
                } else {
                    handleInspectBytes(bytes, info.fileName)
                }
            }
        },
        onExportLocalJsonClick = {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            runCatching {
                saveBackupJsonLauncher.launch("KasKelas_Backup_$stamp.json")
            }.onFailure {
                onShowMessage("Pemilih berkas tidak tersedia pada perangkat ini.")
            }
        },
        onImportLocalJsonClick = {
            runCatching {
                openBackupDocumentLauncher.launch(arrayOf("application/zip", "application/json", "text/plain", "*/*"))
            }.onFailure {
                onShowMessage("Pemilih berkas tidak tersedia pada perangkat ini.")
            }
        },
        onShowMessage = onShowMessage,
        modifier = modifier
    )

    val activeExportTarget = exportOptionsTarget
    if (activeExportTarget != null) {
        BackupExportOptionsDialog(
            title = if (activeExportTarget == ExportOptionsTarget.GOOGLE_DRIVE_ZIP) {
                "Cadangkan .zip ke Google Drive"
            } else {
                "Simpan Arsip Backup (.zip)"
            },
            confirmLabel = if (activeExportTarget == ExportOptionsTarget.GOOGLE_DRIVE_ZIP) {
                "Unggah ke Drive"
            } else {
                "Simpan File .zip"
            },
            onDismiss = { exportOptionsTarget = null },
            onConfirm = { password ->
                exportOptionsTarget = null
                if (activeExportTarget == ExportOptionsTarget.GOOGLE_DRIVE_ZIP) {
                    pendingDrivePassword = password
                    launchWithDriveAuth(PendingDriveAction.BACKUP_NOW)
                } else {
                    viewModel.exportLocalZipBackup(password = password) { res ->
                        res.onSuccess { (bytes, manifest) ->
                            pendingZipBytesToSave = bytes to manifest.photoCount
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            val suffix = if (!password.isNullOrBlank()) "_enc.zip" else ".zip"
                            val launcherStarted = runCatching {
                                saveBackupZipLauncher.launch("KasKelas_Backup_$stamp$suffix")
                            }.isSuccess
                            if (!launcherStarted) {
                                pendingZipBytesToSave = null
                                onShowMessage("Arsip .zip tersimpan di folder cadangan aplikasi (${manifest.photoCount} foto).")
                            }
                        }.onFailure { err ->
                            onShowMessage(err.localizedMessage ?: "Gagal membuat file backup .zip.")
                        }
                    }
                }
            }
        )
    }

    val pendingPwd = pendingPasswordBytes
    if (pendingPwd != null) {
        RestorePasswordDialog(
            sourceLabel = pendingPwd.first,
            errorMessage = passwordDialogError,
            onDismiss = {
                pendingPasswordBytes = null
                passwordDialogError = null
            },
            onConfirm = { enteredPassword ->
                handleInspectBytes(
                    bytes = pendingPwd.second,
                    sourceLabel = pendingPwd.first,
                    password = enteredPassword
                )
            }
        )
    }

    val previewReady = pendingRestorePreview
    if (previewReady != null) {
        RestorePreviewDialog(
            preview = previewReady.preview,
            isBusy = uiState.isBusy,
            onDismiss = { pendingRestorePreview = null },
            onConfirmRestore = { chosenMode ->
                val dataToRestore = previewReady.data
                viewModel.confirmAndExecuteRestore(dataToRestore, chosenMode) { success, msg ->
                    if (success) {
                        pendingRestorePreview = null
                    }
                    onShowMessage(msg)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KasBackupContent(
    settings: DriveBackupSettings,
    uiState: BackupUiState,
    localTransactionCount: Int,
    localRosterCount: Int,
    onConnectOrBackupClick: () -> Unit,
    onUpdateSettings: (DriveBackupSettings) -> Unit,
    onCheckRemoteBackup: () -> Unit,
    onRestoreBackup: (RestoreMode) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    localGoalCount: Int = 0,
    localClassCount: Int = 1,
    onExportLocalJsonClick: () -> Unit = {},
    onImportLocalJsonClick: () -> Unit = {},
    onExportLocalZipClick: () -> Unit = onExportLocalJsonClick,
    onImportLocalZipClick: () -> Unit = onImportLocalJsonClick,
    onInspectLocalArchiveFile: (LocalBackupFileInfo) -> Unit = {},
    onInspectDriveBackup: ((fileId: String?) -> Unit)? = null,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalKasIsDark.current
    val incomeColor = kasIncomeColor()
    val incomeContainer = kasIncomeContainer()
    val goldColor = kasGoldColor()
    val goldContainer = kasGoldContainer()
    val expenseColor = kasExpenseColor()
    val heroCardBg = if (isDark) Color(0xFF0E233B) else GeoNavy
    val heroTextColor = Color.White
    val heroSubTextColor = Color(0xFFDBEAFE)

    var showRestoreDialog by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var showRepoNotConfiguredDialog by remember { mutableStateOf(false) }
    var availableUpdateInfo by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var isLoadingDiagnostics by remember { mutableStateOf(false) }
    var diagnosticsSnapshot by remember { mutableStateOf<DiagnosticsSnapshot?>(null) }

    val idLocale = remember { Locale.forLanguageTag("id-ID") }
    val dateFormatter = remember(idLocale) {
        SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("kas_backup_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Card: Google Drive Connection & Honest Backup Status
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_hero_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = heroCardBg),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (settings.isConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Backup Google Drive (.zip)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = heroTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = settings.connectedEmail ?: "Belum terhubung ke akun Google",
                                    fontSize = 12.sp,
                                    color = heroSubTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            color = when {
                                settings.isConnected && settings.autoBackupEnabled -> incomeContainer
                                settings.isConnected -> GeoSoftBlueContainer
                                else -> goldContainer
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = when {
                                    settings.isConnected && settings.autoBackupEnabled -> "Otomatis Aktif"
                                    settings.isConnected -> "Manual"
                                    else -> "Belum Aktif"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    settings.isConnected && settings.autoBackupEnabled -> incomeColor
                                    settings.isConnected -> GeoBrandBlue
                                    else -> goldColor
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Local data summary & honest timestamps
                    Surface(
                        color = Color.White.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Data Lokal: $localClassCount kelas • $localTransactionCount transaksi • $localRosterCount anggota • $localGoalCount target dana",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = heroTextColor
                            )
                            val localTimeStr = if (settings.localLastSuccessAt > 0L) {
                                dateFormatter.format(Date(settings.localLastSuccessAt))
                            } else {
                                "Belum pernah"
                            }
                            val driveTimeStr = if (settings.driveLastSuccessAt > 0L) {
                                dateFormatter.format(Date(settings.driveLastSuccessAt))
                            } else if (settings.lastBackupMillis > 0L) {
                                dateFormatter.format(Date(settings.lastBackupMillis))
                            } else {
                                "Belum pernah"
                            }
                            Text(
                                text = "Sukses Lokal: $localTimeStr • Sukses Drive: $driveTimeStr",
                                fontSize = 11.sp,
                                color = heroSubTextColor
                            )
                            Text(
                                text = settings.lastBackupStatus,
                                fontSize = 11.sp,
                                color = heroSubTextColor.copy(alpha = 0.9f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (settings.driveErrorType != BackupErrorType.NONE && !settings.driveLastError.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = Color(0xFFFCA5A5),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = settings.driveLastError,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFFECACA),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.isBusy) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = Color(0xFF93C5FD),
                                trackColor = Color.White.copy(alpha = 0.18f)
                            )
                            Text(
                                text = uiState.busyMessage ?: "Memproses arsip backup...",
                                fontSize = 11.sp,
                                color = heroSubTextColor
                            )
                        }
                    }

                    Button(
                        onClick = onConnectOrBackupClick,
                        enabled = !uiState.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("drive_connect_or_backup_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = GeoNavy
                        )
                    ) {
                        Icon(
                            imageVector = if (!settings.isConnected || uiState.needsReauth) {
                                Icons.Rounded.CloudUpload
                            } else {
                                Icons.Rounded.Backup
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                !settings.isConnected -> "Hubungkan Google Drive & Aktifkan Backup"
                                uiState.needsReauth -> "Otorisasi Ulang Google Drive"
                                else -> "Cadangkan Sekarang ke Drive"
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 2. Automatic Backup Settings Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auto_backup_settings_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CloudSync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Pengaturan Backup Otomatis",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Arsip .zip (+ foto nota) dicadangkan otomatis & disimpan maks 5 file terbaru",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Backup Otomatis Terjadwal",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Sinkronisasi rutin dengan backoff eksponensial",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.autoBackupEnabled,
                            onCheckedChange = { checked ->
                                onUpdateSettings(settings.copy(autoBackupEnabled = checked))
                            },
                            modifier = Modifier.testTag("auto_backup_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Frekuensi Backup Terjadwal",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(12 to "Setiap 12 Jam", 24 to "Setiap 24 Jam").forEach { (hours, label) ->
                                val selected = settings.intervalHours == hours
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateSettings(settings.copy(intervalHours = hours))
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .testTag("backup_interval_$hours"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = "Sinkron Otomatis Saat Ada Perubahan",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Unggah otomatis beberapa detik setelah catat/edit transaksi",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.syncOnDataChange,
                            onCheckedChange = { checked ->
                                onUpdateSettings(settings.copy(syncOnDataChange = checked))
                            },
                            enabled = settings.autoBackupEnabled,
                            modifier = Modifier.testTag("sync_on_change_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Hanya Backup via Wi-Fi",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Hemat kuota seluler saat sinkronisasi latar belakang",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.wifiOnly,
                            onCheckedChange = { checked ->
                                onUpdateSettings(settings.copy(wifiOnly = checked))
                            },
                            modifier = Modifier.testTag("wifi_only_backup_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
        }

        // 3. Restore from Google Drive Card (with Safe Preview & 5-file history)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_restore_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Pulihkan dari Google Drive",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Pratinjau isi backup & checksum sebelum memulihkan data",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val remote = uiState.remoteBackup
                    if (remote != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = incomeContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, incomeColor.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("remote_backup_info_box")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = incomeColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Backup Tersedia (${remote.fileName})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = incomeColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "Diperbarui: ${dateFormatter.format(Date(remote.modifiedTimeMillis))}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val detailParts = buildList {
                                    remote.transactionCount?.let { add("$it transaksi") }
                                    remote.rosterCount?.let { add("$it anggota") }
                                    remote.balance?.let { add("Saldo ${formatRupiah(it)}") }
                                }
                                if (detailParts.isNotEmpty()) {
                                    Text(
                                        text = detailParts.joinToString(" • "),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Ketuk 'Periksa Backup' untuk melihat hingga 5 arsip cadangan terbaru di Google Drive Anda.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (uiState.remoteBackupsList.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Arsip Drive Tersimpan (${uiState.remoteBackupsList.size}):",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            uiState.remoteBackupsList.take(5).forEach { driveFile ->
                                OutlinedCard(
                                    onClick = {
                                        onInspectDriveBackup?.invoke(driveFile.fileId)
                                            ?: run { showRestoreDialog = true }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = driveFile.fileName,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${dateFormatter.format(Date(driveFile.modifiedTimeMillis))} • ${driveFile.transactionCount ?: 0} transaksi",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "Pratinjau",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCheckRemoteBackup,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("check_remote_backup_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Periksa Backup",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                if (onInspectDriveBackup != null) {
                                    onInspectDriveBackup.invoke(uiState.remoteBackup?.fileId)
                                } else {
                                    showRestoreDialog = true
                                }
                            },
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("restore_drive_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Pulihkan Data",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 4. Local .ZIP (with Photos + optional AES-256 Encryption) & Legacy .JSON Backup Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("local_json_backup_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Archive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Backup File Lokal (.zip & JSON)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Arsip .zip membawa foto nota + SHA-256 (opsional enkripsi AES-256) & mendukung impor .json v2.0/v2.1",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Primary .zip buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onExportLocalZipClick,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_local_zip_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Archive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Simpan (.zip)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = onImportLocalZipClick,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_local_zip_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Impor (.zip/.json)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Legacy JSON actions row (preserves existing testTags)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportLocalJsonClick,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_local_json_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Simpan (.json)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onImportLocalJsonClick,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_local_json_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Impor (.json)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (uiState.localBackupsList.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "5 Cadangan Lokal Terbaru:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            uiState.localBackupsList.take(5).forEach { fileInfo ->
                                OutlinedCard(
                                    onClick = { onInspectLocalArchiveFile(fileInfo) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (fileInfo.isEncrypted) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Lock,
                                                    contentDescription = "Terenkripsi",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = fileInfo.fileName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val kb = (fileInfo.sizeBytes / 1024L).coerceAtLeast(1L)
                                                Text(
                                                    text = "${dateFormatter.format(Date(fileInfo.modifiedTimeMillis))} • ${kb} KB",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Pulihkan",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Security & Storage Location Info + Disconnect Option
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Keamanan Backup & Cakupan Data",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Arsip .zip disimpan di folder '${OkHttpGoogleDriveApi.BACKUP_FOLDER_NAME}' Google Drive Anda & memori lokal (5 backup terakhir). Berisi transaksi Room DB, lampiran foto nota terkompresi (JPEG maks 1600px), Target Dana & setoran, daftar anggota, dan pengaturan kas. Pemulihan selalu membuat snapshot pre_restore dalam satu transaksi atomik.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (settings.isConnected) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            enabled = !uiState.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("disconnect_drive_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, expenseColor.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = expenseColor)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LinkOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Putuskan Akun Google Drive", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 6. Pembaruan Aplikasi (Optional GitHub Releases check; safe when RELEASE_REPO_SLUG empty)
        item {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_update_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pembaruan Aplikasi (${BuildConfig.VERSION_NAME})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (ReleaseUpdateChecker.isConfigured()) {
                                    "Periksa rilis terbaru di repositori GitHub resmi"
                                } else {
                                    "Cek pembaruan siap dipakai setelah slug repositori GitHub dikonfigurasi"
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isCheckingUpdate = true
                                val outcome = ReleaseUpdateChecker.checkForUpdates()
                                isCheckingUpdate = false
                                when (outcome) {
                                    UpdateCheckOutcome.RepoNotConfigured -> {
                                        showRepoNotConfiguredDialog = true
                                    }
                                    is UpdateCheckOutcome.UpToDate -> {
                                        onShowMessage("Aplikasi Kas Kelas sudah versi terbaru (${outcome.currentVersion}).")
                                    }
                                    is UpdateCheckOutcome.UpdateAvailable -> {
                                        availableUpdateInfo = outcome.info
                                    }
                                    is UpdateCheckOutcome.Error -> {
                                        onShowMessage(outcome.message)
                                    }
                                }
                            }
                        },
                        enabled = !isCheckingUpdate && !uiState.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_app_update_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isCheckingUpdate) "Memeriksa Pembaruan..." else "Cek Pembaruan",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (isLoadingDiagnostics) return@OutlinedButton
                            scope.launch {
                                isLoadingDiagnostics = true
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val db = KasDatabase.getDatabase(context)
                                        LocalDiagnosticsLogger.collectDiagnosticsReport(context, db)
                                    }
                                }
                                isLoadingDiagnostics = false
                                result.onSuccess { snap ->
                                    diagnosticsSnapshot = snap
                                }.onFailure { err ->
                                    LocalDiagnosticsLogger.logError(context, "Diagnostik", "Gagal mengumpulkan diagnostik lokal", err)
                                    onShowMessage("Gagal mengumpulkan data diagnostik lokal.")
                                }
                            }
                        },
                        enabled = !isLoadingDiagnostics && !uiState.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_diagnostics_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = "Buka diagnostik lokal",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isLoadingDiagnostics) "Memuat Diagnostik..." else "Diagnostik",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // Legacy fallback mode picker preserved for direct KasBackupContent UI unit tests
    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            modifier = Modifier.testTag("restore_confirm_dialog"),
            title = {
                Text(
                    text = "Pilih Metode Pemulihan",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pilih cara memulihkan data dari file cadangan Google Drive:",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedCard(
                        onClick = {
                            showRestoreDialog = false
                            onRestoreBackup(RestoreMode.MERGE_MISSING)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_mode_merge"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = RestoreMode.MERGE_MISSING.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = RestoreMode.MERGE_MISSING.description,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedCard(
                        onClick = {
                            showRestoreDialog = false
                            onRestoreBackup(RestoreMode.REPLACE_ALL)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restore_mode_replace"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, expenseColor.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = RestoreMode.REPLACE_ALL.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = expenseColor
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = RestoreMode.REPLACE_ALL.description,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showRepoNotConfiguredDialog) {
        AlertDialog(
            onDismissRequest = { showRepoNotConfiguredDialog = false },
            modifier = Modifier.testTag("repo_not_configured_dialog"),
            title = {
                Text(
                    text = "Repositori Pembaruan Belum Diatur",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Pengecekan pembaruan otomatis dilewati karena konfigurasi RELEASE_REPO_SLUG belum diisi saat build. Saat sudah diisi (misalnya pemilik/repo GitHub), aplikasi dapat memeriksa rilis APK terbaru secara langsung tanpa izin pasang paket.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(onClick = { showRepoNotConfiguredDialog = false }) {
                    Text("Mengerti", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    availableUpdateInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { availableUpdateInfo = null },
            modifier = Modifier.testTag("backup_screen_update_dialog"),
            title = {
                Text(
                    text = "Pembaruan Tersedia (${info.tagName})",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = info.releaseName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = info.releaseNotes,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val url = info.htmlUrl
                        availableUpdateInfo = null
                        if (!ReleaseUpdateChecker.openReleaseDownloadPage(context, url)) {
                            onShowMessage("Tidak dapat membuka browser untuk tautan rilis.")
                        }
                    }
                ) {
                    Text("Unduh", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { availableUpdateInfo = null }) {
                    Text("Nanti")
                }
            }
        )
    }

    diagnosticsSnapshot?.let { snap ->
        AlertDialog(
            onDismissRequest = { diagnosticsSnapshot = null },
            modifier = Modifier.testTag("diagnostics_dialog"),
            title = {
                Text(
                    text = "Diagnostik Lokal",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Versi: v${snap.appVersionName} (kode ${snap.appVersionCode})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Skema Room: v${snap.roomSchemaVersion} • SQLite user_version: v${snap.sqliteUserVersion}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Jumlah Baris Tabel (${snap.tableCounts.size} tabel)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        snap.tableCounts.forEach { tc ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = tc.tableName,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (tc.rowCount >= 0L) "${tc.rowCount} baris" else "Tidak terbaca",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Text(
                        text = "Catatan Error Terakhir (maks 50, PII teredaksi): ${snap.recentErrors.size}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (snap.recentErrors.isEmpty()) {
                        Text(
                            text = "Tidak ada error tercatat.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            snap.recentErrors.forEach { entry ->
                                val timeStr = dateFormatter.format(Date(entry.timestampMillis))
                                Text(
                                    text = "[$timeStr] (${entry.source}) ${entry.redactedMessage}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val shareText = snap.formatShareText()
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Diagnostik Kas Kelas v${snap.appVersionName}")
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(sendIntent, "Bagikan Teks Diagnostik")
                            )
                        }.onFailure {
                            onShowMessage("Tidak ada aplikasi yang dapat menerima teks diagnostik.")
                        }
                    },
                    modifier = Modifier.testTag("share_diagnostics_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bagikan Teks Diagnostik", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { diagnosticsSnapshot = null }) {
                    Text("Tutup")
                }
            }
        )
    }
}
