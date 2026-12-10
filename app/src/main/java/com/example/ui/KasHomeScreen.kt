package com.example.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.backup.DriveAuthOutcome
import com.example.backup.DriveBackupManager
import com.example.data.FileSafetyUtils
import com.example.data.KasPdfExporter
import com.example.data.KasReadOnlyHtmlReportExporter
import com.example.data.KasRepository
import com.example.data.ReceiptImageStorage
import com.example.data.RepoActionResult
import com.example.data.TransactionEntity
import com.example.data.VisualRecapPosterGenerator
import com.example.reminder.YearMonthKey
import com.example.ui.components.AddEditTransactionSheet
import com.example.ui.components.ClassSwitcherSheet
import com.example.ui.components.DigitalSignatureDialog
import com.example.ui.components.PdfExportScope
import com.example.ui.components.QuickIuranSheet
import com.example.ui.components.ReceiptPreviewDialog
import com.example.ui.components.ShareReportSheet
import com.example.ui.components.TransactionDetailDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class KasSecondaryScreen {
    NONE,
    GOALS,
    AUDIT_LOG,
    TRASH,
    OPNAME,
    BOOK_CLOSE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KasHomeScreen(
    viewModel: KasViewModel,
    transactionViewModel: TransactionViewModel? = null,
    initialTab: Int = 0,
    openAddFormTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val summary by (transactionViewModel?.summary ?: viewModel.summary).collectAsStateWithLifecycle()
    val transactions by (transactionViewModel?.filteredTransactions ?: viewModel.filteredTransactions).collectAsStateWithLifecycle()
    val allTransactions by (transactionViewModel?.transactions ?: viewModel.allTransactions).collectAsStateWithLifecycle()
    val currentFilterType by (transactionViewModel?.selectedFilterType ?: viewModel.selectedFilterType).collectAsStateWithLifecycle()
    val searchQuery by (transactionViewModel?.searchQuery ?: viewModel.searchQuery).collectAsStateWithLifecycle()
    val selectedCategoryFilter by (transactionViewModel?.selectedCategoryFilter ?: viewModel.selectedCategoryFilter).collectAsStateWithLifecycle()
    val studentRoster by viewModel.studentRoster.collectAsStateWithLifecycle()
    val unpaidSummary by viewModel.unpaidSummary.collectAsStateWithLifecycle()
    val analyticsData by viewModel.analyticsData.collectAsStateWithLifecycle()
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val pdfSignatures by viewModel.pdfSignatures.collectAsStateWithLifecycle()
    val allGoals by viewModel.allGoals.collectAsStateWithLifecycle()
    val totalGoalsCollected by viewModel.totalGoalsCollected.collectAsStateWithLifecycle()
    val driveBackupSettings by viewModel.driveBackupSettings.collectAsStateWithLifecycle()
    val backupUiState by viewModel.backupUiState.collectAsStateWithLifecycle()
    val bookLockState by viewModel.bookLockState.collectAsStateWithLifecycle()
    val trashedTransactions by viewModel.trashedTransactions.collectAsStateWithLifecycle()
    val reminderSettings by viewModel.reminderSettings.collectAsStateWithLifecycle()
    val allClasses by viewModel.allClasses.collectAsStateWithLifecycle()
    val activeClass by viewModel.activeClass.collectAsStateWithLifecycle()
    val isArchived by viewModel.isActiveClassArchived.collectAsStateWithLifecycle()
    val classSettings by viewModel.classSettings.collectAsStateWithLifecycle()
    val activeMemberNames by viewModel.activeMemberNames.collectAsStateWithLifecycle()
    val matrixSummary by viewModel.crossMonthDuesSummary.collectAsStateWithLifecycle()
    val classTitle = activeClass?.displayTitle ?: reminderSettings.classNameLabel
    val classNameOnly = activeClass?.nama?.ifBlank { reminderSettings.classNameLabel } ?: reminderSettings.classNameLabel
    val tahunAjaran = activeClass?.tahunAjaran.orEmpty()
    val schoolName = classSettings?.namaSekolah.orEmpty()
    val openingSaldo = activeClass?.saldoAwal ?: 0L
    val historicalPayerNames = remember(allTransactions) {
        viewModel.getHistoricalPayerNames(allTransactions)
    }

    LaunchedEffect(viewModel) {
        viewModel.actionMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(transactionViewModel) {
        transactionViewModel?.actionFeedback?.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val homeDriveConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val tokenRes = DriveBackupManager.extractTokenFromIntent(context, result.data)
            tokenRes.onSuccess { token ->
                viewModel.backupToDriveWithToken(token) { _, msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            }.onFailure { err ->
                scope.launch {
                    snackbarHostState.showSnackbar(err.localizedMessage ?: "Otorisasi Google Drive dibatalkan.")
                }
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("Persetujuan Google Drive dibatalkan.") }
        }
    }

    val triggerHomeBackupNow: () -> Unit = {
        if (driveBackupSettings.isConnected && !backupUiState.needsReauth) {
            scope.launch {
                when (val auth = DriveBackupManager.authorizeDrive(context)) {
                    is DriveAuthOutcome.Authorized -> {
                        viewModel.backupToDriveWithToken(auth.accessToken) { _, msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    }

                    is DriveAuthOutcome.NeedsConsent -> {
                        runCatching {
                            homeDriveConsentLauncher.launch(
                                IntentSenderRequest.Builder(auth.pendingIntent.intentSender).build()
                            )
                        }.onFailure {
                            snackbarHostState.showSnackbar("Gagal membuka persetujuan Google Drive.")
                        }
                    }

                    is DriveAuthOutcome.Error -> {
                        viewModel.exportLocalZipBackup { res ->
                            res.onSuccess { (_, manifest) ->
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        "Arsip lokal .zip tersimpan (${manifest.transactionCount} transaksi). Drive gagal: ${auth.message}"
                                    )
                                }
                            }.onFailure {
                                scope.launch { snackbarHostState.showSnackbar(auth.message) }
                            }
                        }
                    }
                }
            }
        } else {
            viewModel.exportLocalZipBackup { res ->
                res.onSuccess { (_, manifest) ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            "Arsip lokal .zip tersimpan (${manifest.transactionCount} transaksi, ${manifest.photoCount} foto). Hubungkan Google Drive di tab Backup untuk salinan cloud."
                        )
                    }
                }.onFailure { err ->
                    scope.launch {
                        snackbarHostState.showSnackbar(err.localizedMessage ?: "Gagal membuat arsip backup lokal.")
                    }
                }
            }
        }
    }

    var showSearchField by rememberSaveable { mutableStateOf(false) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var showQuickIuranSheet by rememberSaveable { mutableStateOf(false) }
    var showShareSheet by rememberSaveable { mutableStateOf(false) }
    var showClassSwitcherSheet by rememberSaveable { mutableStateOf(false) }
    var activeSecondaryName by rememberSaveable { mutableStateOf(KasSecondaryScreen.NONE.name) }
    val activeSecondary = runCatching { KasSecondaryScreen.valueOf(activeSecondaryName) }
        .getOrDefault(KasSecondaryScreen.NONE)
    val setActiveSecondary: (KasSecondaryScreen) -> Unit = { activeSecondaryName = it.name }
    var showSignatureDialog by rememberSaveable { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var isExportingPoster by remember { mutableStateOf(false) }
    var isExportingHtml by remember { mutableStateOf(false) }
    var posterPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedPdfScopeName by rememberSaveable { mutableStateOf(PdfExportScope.ALL.name) }
    val selectedPdfScope = runCatching { PdfExportScope.valueOf(selectedPdfScopeName) }
        .getOrDefault(PdfExportScope.ALL)
    val setSelectedPdfScope: (PdfExportScope) -> Unit = { selectedPdfScopeName = it.name }
    var selectedTransactionForDetailId by rememberSaveable { mutableStateOf<Long?>(null) }
    var transactionToEditId by rememberSaveable { mutableStateOf<Long?>(null) }
    var activeReceiptTxId by rememberSaveable { mutableStateOf<Long?>(null) }
    var cachedReceiptTx by remember { mutableStateOf<TransactionEntity?>(null) }
    val selectedTransactionForDetail = remember(selectedTransactionForDetailId, allTransactions) {
        selectedTransactionForDetailId?.let { id -> allTransactions.firstOrNull { it.id == id } }
    }
    val transactionToEdit = remember(transactionToEditId, allTransactions) {
        transactionToEditId?.let { id -> allTransactions.firstOrNull { it.id == id } }
    }
    val activeReceiptTx = remember(activeReceiptTxId, allTransactions, cachedReceiptTx) {
        activeReceiptTxId?.let { id ->
            cachedReceiptTx?.takeIf { it.id == id } ?: allTransactions.firstOrNull { it.id == id }
        }
    }
    var currentNavTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 4)) } // 0: Beranda, 1: Riwayat, 2: Laporan, 3: Anggota, 4: Backup

    val openReceiptForTx: (TransactionEntity) -> Unit = { tx ->
        viewModel.issueOfficialReceipt(tx.id) { res ->
            when (res) {
                is RepoActionResult.Success -> {
                    cachedReceiptTx = res.data
                    activeReceiptTxId = res.data.id
                }
                is RepoActionResult.BlockedByLock -> {
                    scope.launch { snackbarHostState.showSnackbar(res.message) }
                }
                is RepoActionResult.Error -> {
                    scope.launch { snackbarHostState.showSnackbar(res.message) }
                }
            }
        }
    }

    LaunchedEffect(initialTab) {
        if (initialTab in 0..4) {
            currentNavTab = initialTab
        }
    }

    LaunchedEffect(openAddFormTrigger) {
        if (openAddFormTrigger > 0) {
            setActiveSecondary(KasSecondaryScreen.NONE)
            currentNavTab = 0
            if (isArchived) {
                snackbarHostState.showSnackbar("Kelas ini berstatus arsip (mode baca-saja).")
            } else {
                transactionToEditId = null
                showAddSheet = true
            }
        }
    }

    BackHandler(enabled = activeSecondary != KasSecondaryScreen.NONE || currentNavTab != 0) {
        if (activeSecondary != KasSecondaryScreen.NONE) {
            setActiveSecondary(KasSecondaryScreen.NONE)
        } else {
            currentNavTab = 0
        }
    }

    val addSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val quickIuranSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val shareSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val classSwitcherSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val hasActiveFilter = searchQuery.isNotBlank() ||
        currentFilterType != FilterType.ALL ||
        selectedCategoryFilter != null

    val effectivePdfScope = if (selectedPdfScope == PdfExportScope.FILTERED && !hasActiveFilter) {
        PdfExportScope.ALL
    } else {
        selectedPdfScope
    }

    val scopedPdfTransactions = remember(effectivePdfScope, allTransactions, transactions) {
        when (effectivePdfScope) {
            PdfExportScope.ALL -> allTransactions
            PdfExportScope.THIS_MONTH -> viewModel.getCurrentMonthTransactions(allTransactions)
            PdfExportScope.FILTERED -> transactions
        }
    }

    val scopedPdfSummary = remember(scopedPdfTransactions, summary, effectivePdfScope) {
        if (effectivePdfScope == PdfExportScope.ALL) summary
        else viewModel.computeSummaryFor(scopedPdfTransactions)
    }

    val scopedPdfPaidPayers = remember(scopedPdfTransactions) {
        viewModel.getPaidPayers(scopedPdfTransactions)
    }

    val scopedPeriodLabel = remember(effectivePdfScope, unpaidSummary.monthLabel) {
        when (effectivePdfScope) {
            PdfExportScope.ALL -> "Semua Transaksi"
            PdfExportScope.THIS_MONTH -> "Bulan ${unpaidSummary.monthLabel}"
            PdfExportScope.FILTERED -> "Hasil Filter Aktif"
        }
    }

    val scopedPdfPeriodSaldo = remember(effectivePdfScope, allTransactions, openingSaldo) {
        if (effectivePdfScope == PdfExportScope.THIS_MONTH) {
            viewModel.computeMonthlyPeriodSaldo(
                allTransactions,
                YearMonthKey.fromMillis(System.currentTimeMillis()),
                openingSaldo
            )
        } else {
            null
        }
    }

    LaunchedEffect(showShareSheet, scopedPdfSummary, unpaidSummary, classNameOnly, tahunAjaran, schoolName, openingSaldo) {
        if (showShareSheet) {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    VisualRecapPosterGenerator.generatePosterBitmap(
                        summary = scopedPdfSummary,
                        unpaidSummary = unpaidSummary,
                        classNameLabel = classNameOnly,
                        tahunAjaran = tahunAjaran,
                        schoolName = schoolName,
                        openingSaldo = openingSaldo
                    )
                }.getOrNull()
            }
            posterPreviewBitmap = bmp
        }
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            isExportingPdf = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { outStream ->
                            KasPdfExporter.writePdfToOutputStream(
                                outputStream = outStream,
                                summary = scopedPdfSummary,
                                transactions = scopedPdfTransactions,
                                paidPayers = scopedPdfPaidPayers,
                                unpaidMembers = unpaidSummary.unpaidMembers,
                                periodLabel = scopedPeriodLabel,
                                signatures = pdfSignatures,
                                receiptBitmapLoader = { receiptPath ->
                                    ReceiptImageStorage.loadBitmap(context, receiptPath, 960)
                                },
                                periodSaldo = scopedPdfPeriodSaldo,
                                classTitle = classTitle,
                                schoolName = schoolName,
                                openingSaldo = openingSaldo
                            )
                        } ?: error("Gagal membuka berkas tujuan")
                    }
                }
                isExportingPdf = false
                showShareSheet = false
                snackbarHostState.showSnackbar(
                    res.fold(
                        onSuccess = { "Laporan PDF berhasil disimpan!" },
                        onFailure = { FileSafetyUtils.toFriendlyStorageMessage(it, "Gagal menyimpan laporan PDF.") }
                    )
                )
            }
        }
    }

    val savePosterLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) {
            isExportingPoster = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bmp = VisualRecapPosterGenerator.generatePosterBitmap(
                            summary = scopedPdfSummary,
                            unpaidSummary = unpaidSummary,
                            classNameLabel = classNameOnly,
                            tahunAjaran = tahunAjaran,
                            schoolName = schoolName,
                            openingSaldo = openingSaldo
                        )
                        try {
                            context.contentResolver.openOutputStream(uri)?.use { outStream ->
                                VisualRecapPosterGenerator.writePosterPng(bmp, outStream)
                            } ?: error("Gagal membuka berkas tujuan")
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
                isExportingPoster = false
                showShareSheet = false
                snackbarHostState.showSnackbar(
                    res.fold(
                        onSuccess = { "Kartu rekap visual (.png) berhasil disimpan!" },
                        onFailure = { FileSafetyUtils.toFriendlyStorageMessage(it, "Gagal menyimpan kartu rekap visual.") }
                    )
                )
            }
        }
    }

    val saveHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            isExportingHtml = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val html = KasReadOnlyHtmlReportExporter.buildHtmlString(
                            classTitle = classTitle,
                            tahunAjaran = tahunAjaran,
                            schoolName = schoolName,
                            openingSaldo = openingSaldo,
                            isArchived = isArchived,
                            summary = scopedPdfSummary,
                            transactions = scopedPdfTransactions,
                            paidPayers = scopedPdfPaidPayers,
                            unpaidMembers = unpaidSummary.unpaidMembers,
                            goals = allGoals,
                            matrixSummary = matrixSummary,
                            periodLabel = scopedPeriodLabel,
                            treasurerName = pdfSignatures.treasurerName,
                            presidentName = pdfSignatures.presidentName
                        )
                        context.contentResolver.openOutputStream(uri)?.use { outStream ->
                            KasReadOnlyHtmlReportExporter.writeHtmlToStream(outStream, html)
                        } ?: error("Gagal membuka berkas tujuan")
                    }
                }
                isExportingHtml = false
                showShareSheet = false
                snackbarHostState.showSnackbar(
                    res.fold(
                        onSuccess = { "Laporan wali kelas (.html) berhasil disimpan!" },
                        onFailure = { FileSafetyUtils.toFriendlyStorageMessage(it, "Gagal menyimpan laporan HTML.") }
                    )
                )
            }
        }
    }

    val printPdfReport: () -> Unit = {
        val started = KasPdfExporter.printPdfReport(
            context = context,
            summary = scopedPdfSummary,
            transactions = scopedPdfTransactions,
            paidPayers = scopedPdfPaidPayers,
            unpaidMembers = unpaidSummary.unpaidMembers,
            periodLabel = scopedPeriodLabel,
            signatures = pdfSignatures,
            periodSaldo = scopedPdfPeriodSaldo,
            classTitle = classTitle,
            schoolName = schoolName,
            openingSaldo = openingSaldo
        )
        showShareSheet = false
        if (!started) {
            scope.launch {
                snackbarHostState.showSnackbar("Layanan cetak tidak tersedia pada perangkat ini.")
            }
        }
    }

    val sharePdfReport: () -> Unit = {
        isExportingPdf = true
        scope.launch {
            val shareIntentResult = withContext(Dispatchers.IO) {
                runCatching {
                    val pdfFile = KasPdfExporter.exportToCacheFile(
                        context = context,
                        summary = scopedPdfSummary,
                        transactions = scopedPdfTransactions,
                        paidPayers = scopedPdfPaidPayers,
                        unpaidMembers = unpaidSummary.unpaidMembers,
                        periodLabel = scopedPeriodLabel,
                        signatures = pdfSignatures,
                        periodSaldo = scopedPdfPeriodSaldo,
                        classTitle = classTitle,
                        schoolName = schoolName,
                        openingSaldo = openingSaldo
                    )
                    val pdfUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        pdfFile
                    )
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, pdfUri)
                        putExtra(Intent.EXTRA_SUBJECT, "Laporan Keuangan $classTitle ($scopedPeriodLabel)")
                        putExtra(Intent.EXTRA_TEXT, "Berikut terlampir laporan keuangan $classTitle dalam format PDF.")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }
            isExportingPdf = false
            showShareSheet = false
            shareIntentResult.onSuccess { intent ->
                runCatching {
                    context.startActivity(Intent.createChooser(intent, "Bagikan Laporan PDF Kas Kelas"))
                }.onFailure {
                    snackbarHostState.showSnackbar("Tidak ada aplikasi pembuka yang tersedia.")
                }
            }.onFailure { err ->
                snackbarHostState.showSnackbar(
                    FileSafetyUtils.toFriendlyStorageMessage(err, "Gagal mengekspor laporan PDF.")
                )
            }
        }
    }

    val sharePosterPng: () -> Unit = {
        isExportingPoster = true
        scope.launch {
            val shareIntentResult = withContext(Dispatchers.IO) {
                runCatching {
                    val posterFile = VisualRecapPosterGenerator.exportToCacheFile(
                        context = context,
                        summary = scopedPdfSummary,
                        unpaidSummary = unpaidSummary,
                        classNameLabel = classNameOnly,
                        tahunAjaran = tahunAjaran,
                        schoolName = schoolName,
                        openingSaldo = openingSaldo
                    )
                    val posterUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        posterFile
                    )
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, posterUri)
                        putExtra(Intent.EXTRA_SUBJECT, "Kartu Rekap $classTitle ($scopedPeriodLabel)")
                        putExtra(Intent.EXTRA_TEXT, "Berikut ringkasan visual saldo & progres iuran $classTitle.")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }
            isExportingPoster = false
            showShareSheet = false
            shareIntentResult.onSuccess { intent ->
                runCatching {
                    context.startActivity(Intent.createChooser(intent, "Bagikan Kartu Rekap ke WhatsApp"))
                }.onFailure {
                    snackbarHostState.showSnackbar("Tidak ada aplikasi pembuka yang tersedia.")
                }
            }.onFailure { err ->
                snackbarHostState.showSnackbar(
                    FileSafetyUtils.toFriendlyStorageMessage(err, "Gagal mengekspor kartu rekap visual.")
                )
            }
        }
    }

    val shareHtmlReport: () -> Unit = {
        isExportingHtml = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    KasReadOnlyHtmlReportExporter.exportToCacheFile(
                        context = context,
                        classTitle = classTitle,
                        tahunAjaran = tahunAjaran,
                        schoolName = schoolName,
                        openingSaldo = openingSaldo,
                        isArchived = isArchived,
                        summary = scopedPdfSummary,
                        transactions = scopedPdfTransactions,
                        paidPayers = scopedPdfPaidPayers,
                        unpaidMembers = unpaidSummary.unpaidMembers,
                        goals = allGoals,
                        matrixSummary = matrixSummary,
                        periodLabel = scopedPeriodLabel,
                        treasurerName = pdfSignatures.treasurerName,
                        presidentName = pdfSignatures.presidentName
                    )
                }
            }
            isExportingHtml = false
            showShareSheet = false
            res.onSuccess { htmlFile ->
                runCatching {
                    KasReadOnlyHtmlReportExporter.shareHtmlFile(context, htmlFile, classTitle)
                }.onFailure {
                    snackbarHostState.showSnackbar("Tidak ada aplikasi pembuka yang tersedia.")
                }
            }.onFailure { err ->
                snackbarHostState.showSnackbar(
                    FileSafetyUtils.toFriendlyStorageMessage(err, "Gagal menyiapkan laporan HTML wali kelas.")
                )
            }
        }
    }

    val todayFormatted = remember {
        val sdf = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.forLanguageTag("id-ID"))
        sdf.format(Date())
    }

    val shareReport: () -> Unit = {
        showShareSheet = true
    }

    val launchExternalShare: (String, String) -> Unit = { title, text ->
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        runCatching {
            context.startActivity(Intent.createChooser(sendIntent, title))
        }
    }

    val copyToClipboard: (String, String) -> Unit = { text, toastMessage ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Kas Kelas", text))
        scope.launch {
            snackbarHostState.showSnackbar(toastMessage)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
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
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (activeSecondary) {
                                        KasSecondaryScreen.GOALS -> "Target Dana (Goals)"
                                        KasSecondaryScreen.AUDIT_LOG -> "Riwayat Perubahan"
                                        KasSecondaryScreen.TRASH -> "Tong Sampah"
                                        KasSecondaryScreen.OPNAME -> "Opname Kas"
                                        KasSecondaryScreen.BOOK_CLOSE -> "Tutup Buku"
                                        KasSecondaryScreen.NONE -> when (currentNavTab) {
                                            1 -> "Riwayat Transaksi"
                                            2 -> "Laporan Kas Kelas"
                                            3 -> "Anggota & Tagihan Kas"
                                            4 -> "Backup & Pulihkan"
                                            else -> "Buku Kas Kelas"
                                        }
                                    },
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.5).sp
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when (activeSecondary) {
                                        KasSecondaryScreen.GOALS -> "Dana Khusus di Luar Kas Harian"
                                        KasSecondaryScreen.AUDIT_LOG -> "Log Audit Permanen Semua Perubahan"
                                        KasSecondaryScreen.TRASH -> "Pulihkan atau Hapus Permanen (30 Hari)"
                                        KasSecondaryScreen.OPNAME -> "Hitung Fisik Pecahan Uang vs Sistem"
                                        KasSecondaryScreen.BOOK_CLOSE -> "Kunci Periode & Saldo Awal/Akhir"
                                        KasSecondaryScreen.NONE -> when (currentNavTab) {
                                            1 -> "Filter Kategori, Jenis & Tanggal"
                                            2 -> "Visualisasi Tren, Audit & Opname"
                                            3 -> "Pantau Iuran & Kirim Tagihan WA"
                                            4 -> "Cadangkan & Pulihkan Data Room DB"
                                            else -> todayFormatted
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Material 3 48dp+ Tappable Top Action Buttons
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (currentNavTab == 0 && activeSecondary == KasSecondaryScreen.NONE) {
                                FilledTonalIconButton(
                                    onClick = {
                                        showSearchField = !showSearchField
                                        if (!showSearchField) {
                                            transactionViewModel?.setSearchQuery("") ?: viewModel.setSearchQuery("")
                                        }
                                    },
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = if (showSearchField) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        contentColor = if (showSearchField) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    ),
                                    modifier = Modifier.testTag("search_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (showSearchField) Icons.Rounded.Clear else Icons.Rounded.Search,
                                        contentDescription = "Cari transaksi"
                                    )
                                }
                            }

                            if (activeSecondary == KasSecondaryScreen.NONE) {
                                FilledTonalIconButton(
                                    onClick = { setActiveSecondary(KasSecondaryScreen.GOALS) },
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = if (allGoals.isNotEmpty()) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        contentColor = if (allGoals.isNotEmpty()) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    ),
                                    modifier = Modifier.testTag("goals_topbar_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Savings,
                                        contentDescription = "Target Dana (Goals)"
                                    )
                                }
                            }

                            FilledTonalIconButton(
                                onClick = { viewModel.toggleTheme() },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (isDarkTheme) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    contentColor = if (isDarkTheme) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                ),
                                modifier = Modifier.testTag("theme_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = if (isDarkTheme) "Aktifkan mode terang" else "Aktifkan mode gelap"
                                )
                            }

                            FilledTonalIconButton(
                                onClick = shareReport,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("share_report_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureAsPdf,
                                    contentDescription = "Ekspor PDF & Bagikan Laporan"
                                )
                            }
                        }
                    }

                    // Active Class Switcher Pill Bar
                    if (activeSecondary == KasSecondaryScreen.NONE) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showClassSwitcherSheet = true }
                                .testTag("class_switcher_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.School,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = classTitle,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (schoolName.isNotBlank()) {
                                            Text(
                                                text = schoolName,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (allClasses.size > 1) {
                                        Text(
                                            text = "${allClasses.size} kelas",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Ganti kelas & tahun ajaran",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (isArchived) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .testTag("archived_class_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Archive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Mode Arsip (Baca-Saja)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        viewModel.unarchiveClass { _, msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    },
                                    modifier = Modifier.testTag("unarchive_class_banner_button")
                                ) {
                                    Text("Buka Kembali", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Expandable Search Field
                    AnimatedVisibility(
                        visible = showSearchField && currentNavTab == 0 && activeSecondary == KasSecondaryScreen.NONE,
                        enter = slideInVertically() + fadeIn(),
                        exit = slideOutVertically() + fadeOut()
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { q ->
                                transactionViewModel?.setSearchQuery(q) ?: viewModel.setSearchQuery(q)
                            },
                            placeholder = {
                                Text(
                                    "Cari catatan, nama siswa, atau kategori...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            transactionViewModel?.setSearchQuery("") ?: viewModel.setSearchQuery("")
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = "Hapus pencarian"
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .testTag("search_bar_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp,
                windowInsets = NavigationBarDefaults.windowInsets
            ) {
                val navItemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val isHomeSelected = currentNavTab == 0 && activeSecondary == KasSecondaryScreen.NONE
                NavigationBarItem(
                    selected = isHomeSelected,
                    onClick = {
                        setActiveSecondary(KasSecondaryScreen.NONE)
                        currentNavTab = 0
                    },
                    icon = {
                        Icon(
                            imageVector = if (isHomeSelected) Icons.Filled.Home else Icons.Outlined.Home,
                            contentDescription = "Beranda"
                        )
                    },
                    label = {
                        Text(
                            "Beranda",
                            fontWeight = if (isHomeSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = navItemColors,
                    modifier = Modifier.testTag("nav_tab_home")
                )

                val isHistorySelected = currentNavTab == 1 && activeSecondary == KasSecondaryScreen.NONE
                NavigationBarItem(
                    selected = isHistorySelected,
                    onClick = {
                        setActiveSecondary(KasSecondaryScreen.NONE)
                        currentNavTab = 1
                    },
                    icon = {
                        Icon(
                            imageVector = if (isHistorySelected) Icons.Filled.History else Icons.Outlined.History,
                            contentDescription = "Riwayat"
                        )
                    },
                    label = {
                        Text(
                            "Riwayat",
                            fontWeight = if (isHistorySelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = navItemColors,
                    modifier = Modifier.testTag("nav_tab_history")
                )

                val isReportSelected = currentNavTab == 2 && activeSecondary == KasSecondaryScreen.NONE
                NavigationBarItem(
                    selected = isReportSelected,
                    onClick = {
                        setActiveSecondary(KasSecondaryScreen.NONE)
                        currentNavTab = 2
                    },
                    icon = {
                        Icon(
                            imageVector = if (isReportSelected) Icons.Filled.Leaderboard else Icons.Outlined.Leaderboard,
                            contentDescription = "Laporan"
                        )
                    },
                    label = {
                        Text(
                            "Laporan",
                            fontWeight = if (isReportSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = navItemColors,
                    modifier = Modifier.testTag("nav_tab_report")
                )

                val unpaidCount = unpaidSummary.unpaidMembers.size
                val isReminderSelected = currentNavTab == 3 && activeSecondary == KasSecondaryScreen.NONE
                NavigationBarItem(
                    selected = isReminderSelected,
                    onClick = {
                        setActiveSecondary(KasSecondaryScreen.NONE)
                        currentNavTab = 3
                    },
                    icon = {
                            if (unpaidCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            Text("$unpaidCount")
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isReminderSelected) Icons.Filled.Group else Icons.Outlined.Group,
                                        contentDescription = "Anggota"
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (isReminderSelected) Icons.Filled.Group else Icons.Outlined.Group,
                                    contentDescription = "Anggota"
                                )
                            }
                        },
                        label = {
                            Text(
                                "Anggota",
                                fontWeight = if (isReminderSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                    colors = navItemColors,
                    modifier = Modifier.testTag("nav_tab_reminder")
                )

                val isBackupSelected = currentNavTab == 4 && activeSecondary == KasSecondaryScreen.NONE
                NavigationBarItem(
                    selected = isBackupSelected,
                    onClick = {
                        setActiveSecondary(KasSecondaryScreen.NONE)
                        currentNavTab = 4
                    },
                    icon = {
                        Icon(
                            imageVector = if (isBackupSelected) Icons.Filled.CloudDone else Icons.Outlined.CloudUpload,
                            contentDescription = "Backup"
                        )
                    },
                    label = {
                        Text(
                            "Backup",
                            fontWeight = if (isBackupSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = navItemColors,
                    modifier = Modifier.testTag("nav_tab_backup")
                )
            }
        },
        floatingActionButton = {
            if (activeSecondary == KasSecondaryScreen.NONE && currentNavTab <= 2 && !isArchived) {
                ExtendedFloatingActionButton(
                    onClick = {
                        transactionToEditId = null
                        showAddSheet = true
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Catat Kas"
                        )
                    },
                    text = {
                        Text(
                            text = "Catat Kas",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("add_transaction_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            when (activeSecondary) {
                KasSecondaryScreen.GOALS -> {
                    KasGoalsScreen(
                        viewModel = viewModel,
                        onNavigateBack = { setActiveSecondary(KasSecondaryScreen.NONE) },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }

                KasSecondaryScreen.AUDIT_LOG -> {
                    KasAuditLogScreen(
                        viewModel = viewModel,
                        onNavigateBack = { setActiveSecondary(KasSecondaryScreen.NONE) },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }

                KasSecondaryScreen.TRASH -> {
                    KasTrashScreen(
                        viewModel = viewModel,
                        onNavigateBack = { setActiveSecondary(KasSecondaryScreen.NONE) },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }

                KasSecondaryScreen.OPNAME -> {
                    KasOpnameScreen(
                        viewModel = viewModel,
                        onNavigateBack = { setActiveSecondary(KasSecondaryScreen.NONE) },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }

                KasSecondaryScreen.BOOK_CLOSE -> {
                    KasBookCloseScreen(
                        viewModel = viewModel,
                        onNavigateBack = { setActiveSecondary(KasSecondaryScreen.NONE) },
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }

                KasSecondaryScreen.NONE -> when (currentNavTab) {
                    1 -> {
                        KasHistoryScreen(
                            transactionViewModel = transactionViewModel,
                            kasViewModel = viewModel,
                            onAddTransactionClick = {
                                if (isArchived) {
                                    scope.launch { snackbarHostState.showSnackbar("Kelas sedang diarsipkan (mode baca-saja).") }
                                } else {
                                    transactionToEditId = null
                                    showAddSheet = true
                                }
                            },
                            onTransactionClick = { selectedTransactionForDetailId = it.id },
                            trashedCount = trashedTransactions.size,
                            onOpenTrashClick = { setActiveSecondary(KasSecondaryScreen.TRASH) },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            activeClassTitle = classTitle,
                            isReadOnly = isArchived
                        )
                    }

                    2 -> {
                        KasReportScreen(
                            viewModel = viewModel,
                            onNavigateBack = { currentNavTab = 0 },
                            onSelectTransaction = { selectedTransactionForDetailId = it.id },
                            onShareReport = shareReport,
                            pdfSignatures = pdfSignatures,
                            onOpenSignatureDialog = { showSignatureDialog = true },
                            onSharePosterPng = sharePosterPng,
                            onOpenAuditLogClick = { setActiveSecondary(KasSecondaryScreen.AUDIT_LOG) },
                            onOpenOpnameClick = { setActiveSecondary(KasSecondaryScreen.OPNAME) },
                            onOpenBookCloseClick = { setActiveSecondary(KasSecondaryScreen.BOOK_CLOSE) },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            modifier = Modifier.widthIn(max = 680.dp),
                            activeClassTitle = classTitle,
                            schoolName = schoolName,
                            openingSaldo = openingSaldo,
                            isReadOnly = isArchived,
                            onShareHtmlReport = shareHtmlReport
                        )
                    }

                    3 -> {
                        KasReminderScreen(
                            viewModel = viewModel,
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            onCopyReminderText = { text ->
                                copyToClipboard(text, "Pesan pengingat iuran berhasil disalin!")
                            },
                            onShareReminderText = { text ->
                                launchExternalShare("Kirim Pengingat Iuran Kas", text)
                            },
                            onOpenReceipt = { tx ->
                                openReceiptForTx(tx)
                            },
                            modifier = Modifier.widthIn(max = 680.dp)
                        )
                    }

                    4 -> {
                        KasBackupScreen(
                            viewModel = viewModel,
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                            modifier = Modifier.widthIn(max = 680.dp)
                        )
                    }

                    else -> {
                        val guardedQuickIuran: () -> Unit = {
                            if (isArchived) {
                                scope.launch { snackbarHostState.showSnackbar("Kelas sedang diarsipkan (mode baca-saja).") }
                            } else {
                                showQuickIuranSheet = true
                            }
                        }
                        val guardedAddTx: () -> Unit = {
                            if (isArchived) {
                                scope.launch { snackbarHostState.showSnackbar("Kelas sedang diarsipkan (mode baca-saja).") }
                            } else {
                                transactionToEditId = null
                                showAddSheet = true
                            }
                        }
                        if (transactionViewModel != null) {
                            MainDashboardScreen(
                                transactionViewModel = transactionViewModel,
                                monthlyTrendPoints = analyticsData.monthlyTrendPoints,
                                goalsCount = allGoals.size,
                                goalsCollectedAmount = totalGoalsCollected,
                                onQuickIuranClick = guardedQuickIuran,
                                onOpenHistoryClick = { currentNavTab = 1 },
                                onOpenReportsClick = { currentNavTab = 2 },
                                onOpenGoalsClick = { setActiveSecondary(KasSecondaryScreen.GOALS) },
                                onOpenMatrixClick = { currentNavTab = 3 },
                                onExportPdfClick = shareReport,
                                onAddTransactionClick = guardedAddTx,
                                onTransactionClick = { selectedTransactionForDetailId = it.id },
                                driveBackupSettings = driveBackupSettings,
                                isBackupBusy = backupUiState.isBusy,
                                onBackupNowClick = triggerHomeBackupNow,
                                onOpenBackupClick = { currentNavTab = 4 },
                                classTitle = classTitle,
                                openingSaldo = openingSaldo,
                                isArchived = isArchived
                            )
                        } else {
                            MainDashboardContent(
                                summary = summary,
                                transactions = transactions,
                                currentFilterType = currentFilterType,
                                selectedCategoryFilter = selectedCategoryFilter,
                                hasActiveFilter = hasActiveFilter,
                                monthlyTrendPoints = analyticsData.monthlyTrendPoints,
                                goalsCount = allGoals.size,
                                goalsCollectedAmount = totalGoalsCollected,
                                onFilterTypeChange = { viewModel.setFilterType(it) },
                                onCategoryFilterChange = { viewModel.setCategoryFilter(it) },
                                onResetFilters = { viewModel.resetFilters() },
                                onQuickIuranClick = guardedQuickIuran,
                                onOpenHistoryClick = { currentNavTab = 1 },
                                onOpenReportsClick = { currentNavTab = 2 },
                                onOpenGoalsClick = { setActiveSecondary(KasSecondaryScreen.GOALS) },
                                onOpenMatrixClick = { currentNavTab = 3 },
                                onExportPdfClick = shareReport,
                                onAddTransactionClick = guardedAddTx,
                                onTransactionClick = { selectedTransactionForDetailId = it.id },
                                driveBackupSettings = driveBackupSettings,
                                isBackupBusy = backupUiState.isBusy,
                                onBackupNowClick = triggerHomeBackupNow,
                                onOpenBackupClick = { currentNavTab = 4 },
                                classTitle = classTitle,
                                openingSaldo = openingSaldo,
                                isArchived = isArchived
                            )
                        }
                    }
                }
            }
        }
    }

    // Modal BottomSheet for Add / Edit
    if (showAddSheet || transactionToEdit != null) {
        val activeLockEnd = bookLockState?.takeIf { it.isLocked }?.lockDateMillis?.let {
            KasRepository.normalizeEndOfDayMillis(it)
        }
        AddEditTransactionSheet(
            sheetState = addSheetState,
            initialTransaction = transactionToEdit,
            lockedUntilMillis = activeLockEnd,
            onDismiss = {
                showAddSheet = false
                transactionToEditId = null
            },
            onSaveWithReceipt = { type, title, amount, category, dateMillis, personName, notes, receiptUri ->
                val resultCallback: (Boolean, String) -> Unit = { _, msg ->
                    scope.launch {
                        snackbarHostState.showSnackbar(msg)
                    }
                }
                if (transactionToEdit != null) {
                    val updated = transactionToEdit.copy(
                        type = type.name,
                        title = title,
                        amount = amount,
                        category = category,
                        dateMillis = dateMillis,
                        personName = personName,
                        notes = notes,
                        receiptUri = receiptUri
                    )
                    transactionViewModel?.updateTransaction(updated, onResult = resultCallback)
                        ?: viewModel.updateTransaction(updated, onResult = resultCallback)
                } else {
                    if (transactionViewModel != null) {
                        transactionViewModel.addTransaction(
                            type = type,
                            title = title,
                            amount = amount,
                            category = category,
                            dateMillis = dateMillis,
                            personName = personName,
                            notes = notes,
                            receiptUri = receiptUri,
                            onResult = resultCallback
                        )
                    } else {
                        viewModel.addTransaction(
                            type = type,
                            title = title,
                            amount = amount,
                            category = category,
                            dateMillis = dateMillis,
                            personName = personName,
                            notes = notes,
                            receiptUri = receiptUri,
                            onResult = resultCallback
                        )
                    }
                }
                showAddSheet = false
                transactionToEditId = null
            }
        )
    }

    // Quick Iuran Sheet (synced with shared studentRoster)
    if (showQuickIuranSheet) {
        QuickIuranSheet(
            sheetState = quickIuranSheetState,
            externalRoster = studentRoster,
            pastPayerNames = historicalPayerNames,
            onRosterAdded = { raw -> viewModel.addStudentsToRoster(raw) },
            onRosterRemoved = { name -> viewModel.removeStudentFromRoster(name) },
            onDismiss = { showQuickIuranSheet = false },
            onSubmitBatch = { amount, students, weekTitle, notes ->
                viewModel.recordQuickBatchIuran(
                    amountPerStudent = amount,
                    studentNames = students,
                    weekTitle = weekTitle,
                    notes = notes
                ) { _, msg ->
                    scope.launch {
                        snackbarHostState.showSnackbar(msg)
                    }
                }
                showQuickIuranSheet = false
            }
        )
    }

    // Share & PDF Export/Print + Visual Poster + Read-Only HTML Sheet
    if (showShareSheet) {
        val reportText = remember(allTransactions, summary, activeClass, classSettings) {
            viewModel.generateReportText()
        }
        val receiptCount = remember(scopedPdfTransactions) {
            scopedPdfTransactions.count { it.hasReceipt }
        }
        ShareReportSheet(
            sheetState = shareSheetState,
            reportText = reportText,
            paidPayers = scopedPdfPaidPayers,
            isExportingPdf = isExportingPdf,
            selectedScope = effectivePdfScope,
            hasActiveFilter = hasActiveFilter,
            pdfTransactionCount = scopedPdfTransactions.size,
            receiptAttachmentCount = receiptCount,
            pdfSignatures = pdfSignatures,
            posterPreviewBitmap = posterPreviewBitmap,
            isExportingPoster = isExportingPoster,
            isExportingHtml = isExportingHtml,
            onScopeChange = { setSelectedPdfScope(it) },
            onDismiss = { showShareSheet = false },
            onCopyReport = {
                copyToClipboard(reportText, "Laporan & daftar pembayar berhasil disalin!")
                showShareSheet = false
            },
            onShareExternal = {
                launchExternalShare("Bagikan Laporan $classTitle", reportText)
                showShareSheet = false
            },
            onPrintPdf = printPdfReport,
            onSharePdf = sharePdfReport,
            onSavePdf = {
                runCatching {
                    savePdfLauncher.launch(KasPdfExporter.defaultPdfFileName(classTitle))
                }
            },
            onOpenSignatureDialog = { showSignatureDialog = true },
            onSharePosterPng = sharePosterPng,
            onSavePosterPng = {
                runCatching {
                    savePosterLauncher.launch(VisualRecapPosterGenerator.defaultPosterFileName())
                }
            },
            onShareHtmlReport = shareHtmlReport,
            onSaveHtmlReport = {
                runCatching {
                    saveHtmlLauncher.launch(KasReadOnlyHtmlReportExporter.defaultHtmlFileName(classTitle))
                }
            }
        )
    }

    if (showSignatureDialog) {
        DigitalSignatureDialog(
            initialSignatures = pdfSignatures,
            initialClassName = classNameOnly,
            initialSchoolName = schoolName,
            onDismiss = { showSignatureDialog = false },
            onSaveSignatures = { updatedSigs ->
                viewModel.updatePdfSignatures(updatedSigs)
                showSignatureDialog = false
            },
            onSaveAllDetails = { updatedSigs, cleanClassName, cleanSchoolName ->
                viewModel.updatePdfSignatures(updatedSigs, cleanClassName, cleanSchoolName)
                showSignatureDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar("Tanda tangan digital & profil kelas siap disertakan di PDF & Kwitansi!")
                }
            }
        )
    }

    // Transaction Detail Dialog with Soft Delete & Undo Snackbar + Kwitansi
    if (selectedTransactionForDetail != null) {
        TransactionDetailDialog(
            transaction = selectedTransactionForDetail,
            isReadOnly = isArchived,
            onDismiss = { selectedTransactionForDetailId = null },
            onOpenReceipt = if (selectedTransactionForDetail.isIncome) {
                { tx ->
                    selectedTransactionForDetailId = null
                    openReceiptForTx(tx)
                }
            } else {
                null
            },
            onEdit = {
                transactionToEditId = selectedTransactionForDetail.id
                selectedTransactionForDetailId = null
            },
            onDelete = {
                val toDelete = selectedTransactionForDetail
                val onDeleteDone: (Boolean, String) -> Unit = { ok, msg ->
                    scope.launch {
                        if (ok) {
                            val result = snackbarHostState.showSnackbar(
                                message = msg,
                                actionLabel = "Batalkan",
                                duration = SnackbarDuration.Long
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                if (transactionViewModel != null) {
                                    transactionViewModel.undoLastDelete { restored ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Transaksi \"${restored.title}\" dipulihkan!")
                                        }
                                    }
                                } else {
                                    viewModel.undoLastDelete { restored ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Transaksi \"${restored.title}\" dipulihkan!")
                                        }
                                    }
                                }
                            }
                        } else {
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                }
                transactionViewModel?.deleteTransaction(toDelete, onResult = onDeleteDone)
                    ?: viewModel.deleteTransaction(toDelete, onResult = onDeleteDone)
                selectedTransactionForDetailId = null
            }
        )
    }

    // Official Receipt PNG / PDF A5 Preview Dialog
    activeReceiptTx?.let { receiptTx ->
        ReceiptPreviewDialog(
            transaction = receiptTx,
            classNameLabel = classNameOnly,
            signatures = pdfSignatures,
            schoolName = schoolName,
            tahunAjaran = tahunAjaran,
            onDismiss = {
                activeReceiptTxId = null
                cachedReceiptTx = null
            },
            onShowMessage = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    // Multi-Class & Tahun Ajaran Switcher Bottom Sheet
    if (showClassSwitcherSheet) {
        ClassSwitcherSheet(
            sheetState = classSwitcherSheetState,
            classes = allClasses,
            activeClass = activeClass,
            activeClassSettings = classSettings,
            activeMemberCount = activeMemberNames.size,
            projectedClosingBalance = summary.balance,
            onDismiss = { showClassSwitcherSheet = false },
            onSelectClass = { targetId ->
                viewModel.selectActiveClass(targetId)
            },
            onCreateClass = { nama, tahun, saldoAwal, school, monthlyTarget ->
                viewModel.createNewClass(
                    nama = nama,
                    tahunAjaran = tahun,
                    saldoAwal = saldoAwal,
                    namaSekolah = school,
                    monthlyTargetAmount = monthlyTarget,
                    switchToNewClass = true
                ) { _, msg, _ ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            },
            onUpdateActiveClass = { nama, tahun, saldoAwal, school, monthlyTarget, treasurer, president ->
                viewModel.updateActiveClassProfile(
                    nama = nama,
                    tahunAjaran = tahun,
                    saldoAwal = saldoAwal,
                    namaSekolah = school,
                    monthlyTargetAmount = monthlyTarget,
                    treasurerNameLabel = treasurer,
                    presidentNameLabel = president
                ) { _, msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            },
            onArchiveActiveClass = {
                viewModel.archiveClass { _, msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            },
            onUnarchiveActiveClass = {
                viewModel.unarchiveClass { _, msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            },
            onCreateNextYearClass = { newName, newTahunAjaran, archiveSource ->
                viewModel.createNextYearClassFromExisting(
                    newName = newName,
                    newTahunAjaran = newTahunAjaran,
                    archiveSourceClass = archiveSource,
                    switchToNewClass = true
                ) { _, msg, _ ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            }
        )
    }
    }
}
