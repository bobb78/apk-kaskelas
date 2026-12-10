package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BookLockEntity
import com.example.data.CashOpnameEntity
import com.example.data.KasRepository
import com.example.data.MonthlyPeriodSaldo
import com.example.data.formatRupiah
import com.example.reminder.YearMonthKey
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.GeoBrandBlue
import com.example.ui.theme.GeoNavy
import com.example.ui.theme.GeoSoftBlueContainer
import com.example.ui.theme.LocalKasIsDark
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasExpenseContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KasBookCloseScreen(
    viewModel: KasViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onNavigateBack() }
    val lockState by viewModel.bookLockState.collectAsStateWithLifecycle()
    val allTransactions by viewModel.allTransactions.collectAsStateWithLifecycle()
    val opnames by viewModel.cashOpnames.collectAsStateWithLifecycle()
    val activeClass by viewModel.activeClass.collectAsStateWithLifecycle()
    val isArchived by viewModel.isActiveClassArchived.collectAsStateWithLifecycle()

    var selectedMonth by remember { mutableStateOf(YearMonthKey.fromMillis(System.currentTimeMillis())) }
    val openingSaldo = activeClass?.saldoAwal ?: 0L
    val periodSaldo = remember(allTransactions, selectedMonth, openingSaldo) {
        viewModel.computeMonthlyPeriodSaldo(allTransactions, selectedMonth, openingSaldo)
    }

    KasBookCloseContent(
        selectedMonth = selectedMonth,
        periodSaldo = periodSaldo,
        lockState = lockState,
        latestOpname = opnames.firstOrNull(),
        isReadOnly = isArchived,
        onShiftMonth = { delta -> selectedMonth = selectedMonth.plusMonths(delta) },
        onNavigateBack = onNavigateBack,
        onLockBook = { reason ->
            viewModel.lockBookToMonth(selectedMonth, reason) { _, msg -> onShowMessage(msg) }
        },
        onUnlockBook = { reason ->
            viewModel.unlockBook(reason) { _, msg -> onShowMessage(msg) }
        },
        modifier = modifier
    )
}

@Composable
fun KasBookCloseContent(
    selectedMonth: YearMonthKey,
    periodSaldo: MonthlyPeriodSaldo,
    lockState: BookLockEntity?,
    latestOpname: CashOpnameEntity?,
    onShiftMonth: (Int) -> Unit,
    onNavigateBack: () -> Unit,
    onLockBook: (reason: String) -> Unit,
    onUnlockBook: (reason: String) -> Unit,
    modifier: Modifier = Modifier,
    isReadOnly: Boolean = false
) {
    var lockNote by remember { mutableStateOf("") }
    var showLockConfirm by remember { mutableStateOf(false) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var unlockReason by remember { mutableStateOf("") }
    var unlockReasonError by remember { mutableStateOf<String?>(null) }

    val isLocked = lockState?.isLocked == true
    val lockDateLabel = lockState?.lockDateMillis?.let { KasRepository.formatLockDate(it) } ?: ""
    val heroBg = if (LocalKasIsDark.current) Color(0xFF0E233B) else GeoNavy
    val idLocale = remember { Locale.forLanguageTag("id-ID") }
    val dateFmt = remember(idLocale) { SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale) }

    if (showLockConfirm) {
        AlertDialog(
            onDismissRequest = { showLockConfirm = false },
            title = { Text("Tutup Buku ${periodSaldo.monthLabel}?") },
            text = {
                Text(
                    "Semua transaksi, edit, hapus, pelunasan iuran, dan aturan matriks hingga akhir " +
                        "${periodSaldo.monthLabel} tidak dapat diubah selama buku dikunci."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLockConfirm = false
                        onLockBook(lockNote.ifBlank { "Tutup buku akhir bulan ${periodSaldo.monthLabel}" })
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ExpenseRed),
                    modifier = Modifier.testTag("confirm_lock_book_button")
                ) {
                    Text("Tutup Buku Sekarang")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLockConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showUnlockDialog) {
        AlertDialog(
            onDismissRequest = { showUnlockDialog = false },
            title = { Text("Buka Kunci Tutup Buku") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Masukkan alasan pembukaan kunci buku. Tindakan ini dicatat permanen di Riwayat Perubahan.",
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = unlockReason,
                        onValueChange = {
                            unlockReason = it
                            unlockReasonError = null
                        },
                        label = { Text("Alasan Wajib *") },
                        placeholder = { Text("Misal: Koreksi salah input tanggal nota") },
                        isError = unlockReasonError != null,
                        supportingText = unlockReasonError?.let { err -> { Text(err) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unlock_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (unlockReason.isBlank()) {
                            unlockReasonError = "Alasan wajib diisi sebelum membuka kunci."
                        } else {
                            showUnlockDialog = false
                            val reason = unlockReason.trim()
                            unlockReason = ""
                            onUnlockBook(reason)
                        }
                    },
                    modifier = Modifier.testTag("confirm_unlock_book_button")
                ) {
                    Text("Buka Kunci")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("kas_book_close_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = heroBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("book_close_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali",
                            tint = Color.White
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(GeoBrandBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tutup Buku Periode",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White
                        )
                        Text(
                            text = if (isLocked) "Terkunci s.d. $lockDateLabel" else "Buku terbuka (periode belum dikunci)",
                            fontSize = 11.sp,
                            color = GeoSoftBlueContainer
                        )
                    }
                }
            }
        }

        if (isReadOnly) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("book_close_readonly_banner")
                ) {
                    Text(
                        text = "Mode Arsip (Baca-Saja): Penguncian dan pembukaan kunci periode dinonaktifkan.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            Surface(
                color = if (isLocked) kasExpenseContainer() else kasIncomeContainer(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (isLocked) kasExpenseColor().copy(alpha = 0.4f) else kasIncomeColor().copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("book_lock_status_banner")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isLocked) {
                            "Tutup Buku Aktif s.d. $lockDateLabel"
                        } else {
                            "Status Buku: Terbuka"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = if (isLocked) kasExpenseColor() else kasIncomeColor()
                    )
                    if (!lockState?.lastReason.isNullOrBlank()) {
                        Text(
                            text = "Catatan terakhir: ${lockState?.lastReason}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (isLocked) {
                        OutlinedButton(
                            onClick = { showUnlockDialog = true },
                            enabled = !isReadOnly,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("open_unlock_dialog_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Buka Kunci Buku", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Pilih Akhir Bulan Penutupan",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onShiftMonth(-1) },
                                modifier = Modifier.testTag("book_close_prev_month")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Bulan sebelumnya")
                            }
                            Text(
                                text = periodSaldo.monthLabel,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = { onShiftMonth(1) },
                                modifier = Modifier.testTag("book_close_next_month")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Bulan berikutnya")
                            }
                        }
                    }

                    HorizontalDivider()

                    PeriodRow("Saldo Awal", formatRupiah(periodSaldo.openingBalance), MaterialTheme.colorScheme.onSurface)
                    PeriodRow("Total Pemasukan", "+${formatRupiah(periodSaldo.monthIncome)}", kasIncomeColor())
                    PeriodRow("Total Pengeluaran", "-${formatRupiah(periodSaldo.monthExpense)}", kasExpenseColor())
                    HorizontalDivider()
                    PeriodRow("Saldo Akhir", formatRupiah(periodSaldo.closingBalance), MaterialTheme.colorScheme.primary, bold = true)

                    if (latestOpname != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "Opname Terakhir (${dateFmt.format(Date(latestOpname.opnameDateMillis))})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Fisik: ${formatRupiah(latestOpname.countedAmount)} • Selisih: ${formatRupiah(latestOpname.differenceAmount)}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Opname Terakhir: Belum ada catatan opname kas.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedTextField(
                        value = lockNote,
                        onValueChange = { lockNote = it },
                        label = { Text("Catatan Tutup Buku (Opsional)") },
                        placeholder = { Text("Contoh: Tutup buku akhir bulan disetujui wali kelas") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { showLockConfirm = true },
                        enabled = !isReadOnly,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("lock_book_submit_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tutup Buku s.d. Akhir ${periodSaldo.monthLabel}",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = if (bold) 14.sp else 12.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = if (bold) 15.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}
