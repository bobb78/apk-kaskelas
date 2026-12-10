package com.example.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MemberContactEntity
import com.example.data.TransactionEntity
import com.example.data.formatRupiah
import com.example.reminder.CrossMonthDuesSummary
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.GuardianPhoneHelper
import com.example.reminder.KasNotificationHelper
import com.example.reminder.KasReminderScheduler
import com.example.reminder.MemberDuesMatrixRow
import com.example.reminder.ReminderSettings
import com.example.reminder.UnpaidSummary
import com.example.reminder.WeekCellDetail
import com.example.reminder.WeekCellStatus
import com.example.reminder.YearMonthKey
import com.example.ui.components.BulkStudentImportDialog
import com.example.ui.components.CrossMonthMatrixCard
import com.example.ui.theme.GeoBrandBlue
import com.example.ui.theme.GeoNavy
import com.example.ui.theme.GeoSoftBlueContainer
import com.example.ui.theme.LocalKasIsDark
import com.example.ui.theme.kasGoldColor
import com.example.ui.theme.kasGoldContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import java.util.Calendar
import java.util.Locale

private data class WeekTapTarget(
    val row: MemberDuesMatrixRow,
    val yearMonth: YearMonthKey,
    val detail: WeekCellDetail
)

private data class WaFallbackData(
    val studentName: String,
    val waNumberDisplay: String,
    val message: String
)

private val WEEKDAY_OPTIONS: List<Pair<Int, String>> = listOf(
    Calendar.MONDAY to "Sen",
    Calendar.TUESDAY to "Sel",
    Calendar.WEDNESDAY to "Rab",
    Calendar.THURSDAY to "Kam",
    Calendar.FRIDAY to "Jum",
    Calendar.SATURDAY to "Sab",
    Calendar.SUNDAY to "Min"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KasReminderScreen(
    viewModel: KasViewModel,
    onShowMessage: (String) -> Unit,
    onCopyReminderText: (String) -> Unit,
    onShareReminderText: (String) -> Unit,
    onOpenReceipt: (TransactionEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val settings by viewModel.reminderSettings.collectAsStateWithLifecycle()
    val unpaidSummary by viewModel.unpaidSummary.collectAsStateWithLifecycle()
    val matrixSummary by viewModel.crossMonthDuesSummary.collectAsStateWithLifecycle()
    val allTransactions by viewModel.allTransactions.collectAsStateWithLifecycle()
    val studentRoster by viewModel.studentRoster.collectAsStateWithLifecycle()
    val memberContacts by viewModel.memberContacts.collectAsStateWithLifecycle()
    val isArchived by viewModel.isActiveClassArchived.collectAsStateWithLifecycle()
    val inactiveMembers by viewModel.inactiveMemberNames.collectAsStateWithLifecycle()
    val contactsByKey = remember(memberContacts) {
        memberContacts.associateBy { it.studentKey }
    }
    val pastPayerNames = remember(allTransactions) {
        viewModel.getHistoricalPayerNames(allTransactions)
    }

    var latestPaidTxForReceipt by remember { mutableStateOf<TransactionEntity?>(null) }

    KasReminderContent(
        settings = settings,
        unpaidSummary = unpaidSummary,
        matrixSummary = matrixSummary,
        existingRoster = studentRoster,
        inactiveMembers = inactiveMembers,
        isReadOnly = isArchived,
        onToggleMemberActive = { studentName, isActive ->
            viewModel.setMemberActiveStatus(studentName, isActive) { _, msg ->
                onShowMessage(msg)
            }
        },
        pastPayerNames = pastPayerNames,
        contactsByKey = contactsByKey,
        latestPaidTxForReceipt = latestPaidTxForReceipt,
        onDismissPaidTxReceipt = { latestPaidTxForReceipt = null },
        onOpenReceipt = { tx ->
            latestPaidTxForReceipt = null
            onOpenReceipt(tx)
        },
        onSaveSettings = { updated ->
            viewModel.updateReminderSettings(updated)
            onShowMessage("Pengaturan iuran, template WA & jadwal pengingat disimpan.")
        },
        onUpdateScheduleSettings = { updated, message ->
            viewModel.updateReminderSettings(updated)
            if (message.isNotBlank()) onShowMessage(message)
        },
        onDismissOemTip = { viewModel.dismissOemBatteryTip() },
        onSaveGuardianWa = { studentName, rawInput, onDone ->
            viewModel.saveGuardianWaContact(studentName, rawInput) { ok, msg ->
                onShowMessage(msg)
                onDone(ok)
            }
        },
        onMarkBilledToday = { studentName ->
            viewModel.markStudentBilledToday(studentName)
        },
        onCopyPersonalBill = { text -> onCopyReminderText(text) },
        onSharePersonalBill = { text -> onShareReminderText(text) },
        onShowMessage = onShowMessage,
        onAddStudents = { raw ->
            val added = viewModel.addStudentsToRoster(raw)
            if (added > 0) {
                onShowMessage("$added anggota kelas ditambahkan ke daftar anggota.")
            }
        },
        onRemoveStudent = { name ->
            viewModel.removeStudentFromRoster(name)
            onShowMessage("$name dihapus dari daftar anggota.")
        },
        onMarkStudentPaid = { name, amount ->
            viewModel.markStudentPaidThisMonth(
                studentName = name,
                amount = amount,
                onInsertedTx = { tx -> latestPaidTxForReceipt = tx }
            ) { _, msg ->
                onShowMessage(msg)
            }
        },
        onShiftMatrixMonth = { delta -> viewModel.shiftMatrixMonth(delta) },
        onResetMatrixMonth = { viewModel.resetMatrixMonthToCurrent() },
        onTapMatrixWeek = { name, ym, weekNum ->
            viewModel.markStudentWeekPaid(
                studentName = name,
                yearMonth = ym,
                weekNumber = weekNum,
                onInsertedTx = { tx -> latestPaidTxForReceipt = tx }
            ) { _, msg ->
                onShowMessage(msg)
            }
        },
        onPayWeekAmount = { name, ym, weekNum, amount ->
            viewModel.markStudentWeekPaid(
                studentName = name,
                yearMonth = ym,
                weekNumber = weekNum,
                amount = amount,
                onInsertedTx = { tx -> latestPaidTxForReceipt = tx }
            ) { _, msg ->
                onShowMessage(msg)
            }
        },
        onSwipePayRow = { row ->
            viewModel.swipePayNextForStudent(
                row = row,
                onInsertedTx = { tx -> latestPaidTxForReceipt = tx }
            ) { _, msg ->
                onShowMessage(msg)
            }
        },
        onToggleWeek5 = { enabled ->
            viewModel.setShowWeek5(enabled)
            onShowMessage(
                if (enabled) "Minggu ke-5 (M5) ditampilkan di matriks."
                else "Matriks kembali menampilkan 4 minggu (M1–M4)."
            )
        },
        onToggleHolidayWeek = { ym, weekNum ->
            viewModel.toggleMatrixHoliday(ym, weekNum) { _, msg ->
                onShowMessage(msg)
            }
        },
        onSetStudentExemption = { name, ym, reason ->
            viewModel.setStudentExemption(name, ym, reason) { _, msg ->
                onShowMessage(msg)
            }
        },
        onClearStudentExemption = { name, ym ->
            viewModel.clearStudentExemption(name, ym) { _, msg ->
                onShowMessage(msg)
            }
        },
        onSetMemberOverride = { name, amount ->
            viewModel.setMemberDuesOverride(name, amount) { _, msg ->
                onShowMessage(msg)
            }
        },
        onClearMemberOverride = { name ->
            viewModel.clearMemberDuesOverride(name) { _, msg ->
                onShowMessage(msg)
            }
        },
        onCopyReminder = {
            onCopyReminderText(viewModel.generateReminderMessage())
        },
        onShareReminder = {
            onShareReminderText(viewModel.generateReminderMessage())
        },
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KasReminderContent(
    settings: ReminderSettings,
    unpaidSummary: UnpaidSummary,
    onSaveSettings: (ReminderSettings) -> Unit,
    onAddStudents: (String) -> Unit,
    onRemoveStudent: (String) -> Unit,
    onMarkStudentPaid: (String, Long) -> Unit,
    onCopyReminder: () -> Unit,
    onShareReminder: () -> Unit,
    modifier: Modifier = Modifier,
    existingRoster: List<String> = unpaidSummary.paidMembers + unpaidSummary.unpaidMembers,
    pastPayerNames: List<String> = emptyList(),
    matrixSummary: CrossMonthDuesSummary? = null,
    onShiftMatrixMonth: (Int) -> Unit = {},
    onResetMatrixMonth: () -> Unit = {},
    onTapMatrixWeek: (String, YearMonthKey, Int) -> Unit = { _, _, _ -> },
    onSwipePayRow: (MemberDuesMatrixRow) -> Unit = {},
    onToggleWeek5: ((Boolean) -> Unit)? = null,
    onToggleHolidayWeek: ((YearMonthKey, Int) -> Unit)? = null,
    onPayWeekAmount: ((String, YearMonthKey, Int, Long?) -> Unit)? = null,
    onSetStudentExemption: ((String, YearMonthKey, String) -> Unit)? = null,
    onClearStudentExemption: ((String, YearMonthKey) -> Unit)? = null,
    onSetMemberOverride: ((String, Long) -> Unit)? = null,
    onClearMemberOverride: ((String) -> Unit)? = null,
    contactsByKey: Map<String, MemberContactEntity> = emptyMap(),
    latestPaidTxForReceipt: TransactionEntity? = null,
    onDismissPaidTxReceipt: () -> Unit = {},
    onOpenReceipt: ((TransactionEntity) -> Unit)? = null,
    onUpdateScheduleSettings: ((ReminderSettings, String) -> Unit)? = null,
    onDismissOemTip: (() -> Unit)? = null,
    onSaveGuardianWa: ((studentName: String, rawWa: String, onDone: (Boolean) -> Unit) -> Unit)? = null,
    onMarkBilledToday: ((String) -> Unit)? = null,
    onCopyPersonalBill: ((String) -> Unit)? = null,
    onSharePersonalBill: ((String) -> Unit)? = null,
    onShowMessage: ((String) -> Unit)? = null,
    isReadOnly: Boolean = false,
    inactiveMembers: List<String> = emptyList(),
    onToggleMemberActive: ((studentName: String, isActive: Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val idLocale = remember { Locale.forLanguageTag("id-ID") }

    var targetAmountText by remember(settings.monthlyTargetAmount) {
        mutableStateOf(settings.monthlyTargetAmount.toString())
    }
    var customNote by remember(settings.customNote) { mutableStateOf(settings.customNote) }
    var personalWaTemplateInput by remember(settings.personalWaTemplate) {
        mutableStateOf(settings.personalWaTemplate)
    }
    var newStudentInput by remember { mutableStateOf("") }
    var showBulkImportDialog by remember { mutableStateOf(false) }
    var selectedWeekTap by remember { mutableStateOf<WeekTapTarget?>(null) }
    var selectedStudentOptionsRow by remember { mutableStateOf<MemberDuesMatrixRow?>(null) }

    // v2.4.0 Guardian WhatsApp & Scheduled Reminder states
    var editingWaRow by remember { mutableStateOf<MemberDuesMatrixRow?>(null) }
    var billAllQueueRows by remember { mutableStateOf<List<MemberDuesMatrixRow>>(emptyList()) }
    var billAllQueueIndex by remember { mutableIntStateOf(0) }
    var waFallbackData by remember { mutableStateOf<WaFallbackData?>(null) }
    var notificationPermissionDenied by remember { mutableStateOf(false) }
    var pendingEnableAfterPermission by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            notificationPermissionDenied = false
            if (pendingEnableAfterPermission) {
                pendingEnableAfterPermission = false
                val updated = settings.copy(enabled = true)
                onUpdateScheduleSettings?.invoke(
                    updated,
                    "Pengingat jadwal otomatis diaktifkan."
                ) ?: onSaveSettings(updated)
            }
        } else {
            pendingEnableAfterPermission = false
            notificationPermissionDenied = true
            onShowMessage?.invoke("Izin notifikasi ditolak. Aktifkan di Pengaturan agar pengingat bisa tampil.")
        }
    }

    LaunchedEffect(settings) {
        targetAmountText = settings.monthlyTargetAmount.toString()
        customNote = settings.customNote
        personalWaTemplateInput = settings.personalWaTemplate
    }

    val targetAmount = targetAmountText.toLongOrNull()?.coerceAtLeast(1000L) ?: settings.monthlyTargetAmount
    val todayDayKey = remember { GuardianPhoneHelper.todayDayKey() }

    fun buildEditedSettings(): ReminderSettings {
        return settings.copy(
            enabled = settings.enabled,
            monthlyTargetAmount = targetAmount,
            customNote = customNote.ifBlank { "Mohon segera melunasi iuran kas kelas bulan ini." },
            personalWaTemplate = personalWaTemplateInput.trim().ifBlank {
                GuardianPhoneHelper.DEFAULT_PERSONAL_WA_TEMPLATE
            }
        )
    }

    fun buildPersonalMessageForRow(row: MemberDuesMatrixRow): String {
        val nextCell = DuesMatrixCalculator.nextPayableWeekForRow(row)
        val weekLabel = if (nextCell != null) {
            "M${nextCell.weekNumber} (${row.activeMonth.yearMonth.formatShort(idLocale)})"
        } else {
            row.activeMonth.yearMonth.formatShort(idLocale)
        }
        val nominalAmount = (nextCell?.remainingAmount?.takeIf { it > 0L } ?: row.effectiveWeeklyUnit)
        val arrearsTotal = row.arrearsAmount.coerceAtLeast(row.activeMonth.remainingAmount)
        return GuardianPhoneHelper.formatPersonalBillMessage(
            template = personalWaTemplateInput,
            studentName = row.studentName,
            weekLabel = weekLabel,
            weekNominalFormatted = formatRupiah(nominalAmount),
            totalArrearsFormatted = formatRupiah(arrearsTotal)
        )
    }

    fun launchWhatsAppForRow(row: MemberDuesMatrixRow, number62: String) {
        val message = buildPersonalMessageForRow(row)
        val url = GuardianPhoneHelper.buildWaUrl(number62, message)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            context.startActivity(intent)
            onMarkBilledToday?.invoke(row.studentName)
        } catch (_: ActivityNotFoundException) {
            waFallbackData = WaFallbackData(
                studentName = row.studentName,
                waNumberDisplay = GuardianPhoneHelper.formatDisplayNumber(number62),
                message = message
            )
        } catch (_: Exception) {
            waFallbackData = WaFallbackData(
                studentName = row.studentName,
                waNumberDisplay = GuardianPhoneHelper.formatDisplayNumber(number62),
                message = message
            )
        }
    }

    val totalMembers = unpaidSummary.totalRosterCount
    val paidCount = unpaidSummary.paidMembers.size
    val unpaidCount = unpaidSummary.unpaidMembers.size
    val paidProgress = if (totalMembers > 0) paidCount.toFloat() / totalMembers else 0f
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val goldClr = kasGoldColor()
    val goldBg = kasGoldContainer()
    val heroBg = if (LocalKasIsDark.current) Color(0xFF0E233B) else GeoNavy

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("kas_reminder_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Summary Banner for Class Dues Progress
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_hero_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = heroBg),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(GeoBrandBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Group,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Anggota & Tagihan Kas",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Target ${formatRupiah(targetAmount)} / bln • Matriks ${if (settings.showWeek5) "M1–M5" else "M1–M4"} & tagihan WA",
                                fontSize = 11.sp,
                                color = GeoSoftBlueContainer.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Progress for Current Month
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Status ${unpaidSummary.monthLabel}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                        Text(
                            text = if (totalMembers > 0) "$paidCount/$totalMembers Lunas" else "Belum ada anggota",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (unpaidCount == 0 && totalMembers > 0) Color(0xFF86EFAC) else Color(0xFFFDE68A)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { paidProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (unpaidCount == 0 && totalMembers > 0) Color(0xFF4ADE80) else Color(0xFF38BDF8),
                        trackColor = Color.White.copy(alpha = 0.18f)
                    )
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
                        .testTag("reminder_readonly_banner")
                ) {
                    Text(
                        text = "Mode Arsip (Baca-Saja): Pencatatan iuran & edit anggota dinonaktifkan, namun tagihan WA dan jadwal pengingat tetap dapat digunakan.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // 1b. Post-payment Kwitansi Banner (triggered right after paying in Matriks / Anggota)
        if (latestPaidTxForReceipt != null && onOpenReceipt != null) {
            item {
                Surface(
                    color = incomeBg,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, incomeClr.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("matrix_post_pay_receipt_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                Icon(
                                    imageVector = Icons.Rounded.ReceiptLong,
                                    contentDescription = null,
                                    tint = incomeClr,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Kwitansi siap (${latestPaidTxForReceipt.title})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = incomeClr,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Nominal ${formatRupiah(latestPaidTxForReceipt.amount)} • Terbit nomor urut resmi KK/tahun",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = onDismissPaidTxReceipt) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Tutup banner kwitansi",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = { onOpenReceipt(latestPaidTxForReceipt) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("matrix_post_pay_receipt_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = incomeClr,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReceiptLong,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Buat Kwitansi (PNG/PDF)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 2. Cross-Month Weekly Matrix & Arrears/Advance Card right at the top
        if (matrixSummary != null) {
            item {
                CrossMonthMatrixCard(
                    matrixSummary = matrixSummary,
                    isReadOnly = isReadOnly,
                    onShiftMonth = onShiftMatrixMonth,
                    onResetToCurrentMonth = onResetMatrixMonth,
                    onTapWeekCell = { studentName, ym, weekNum ->
                        val tappedRow = matrixSummary.rows.find {
                            it.studentName.equals(studentName, ignoreCase = true)
                        }
                        val detail = tappedRow?.activeMonth?.weekDetails?.getOrNull(weekNum - 1)
                        if (onPayWeekAmount != null && tappedRow != null && detail != null) {
                            selectedWeekTap = WeekTapTarget(tappedRow, ym, detail)
                        } else {
                            onTapMatrixWeek(studentName, ym, weekNum)
                        }
                    },
                    onSwipePayRow = onSwipePayRow,
                    onToggleWeek5 = onToggleWeek5,
                    onToggleHolidayWeek = onToggleHolidayWeek,
                    onOpenStudentOptions = if (onSetStudentExemption != null || onSetMemberOverride != null) {
                        { row -> selectedStudentOptionsRow = row }
                    } else null,
                    contactsByKey = contactsByKey,
                    todayDayKey = todayDayKey,
                    onEditWaContact = if (onSaveGuardianWa != null) {
                        { row -> editingWaRow = row }
                    } else null,
                    onBillViaWa = if (onSaveGuardianWa != null) {
                        { row ->
                            val key = row.studentName.trim().lowercase(idLocale)
                            val number = contactsByKey[key]?.guardianWaNumber.orEmpty()
                            if (number.isBlank()) {
                                editingWaRow = row
                                onShowMessage?.invoke("Atur nomor WA wali ${row.studentName} terlebih dahulu.")
                            } else {
                                launchWhatsAppForRow(row, number)
                            }
                        }
                    } else null,
                    onBillAllArrears = if (onSaveGuardianWa != null) {
                        {
                            val queue = matrixSummary.rows.filter {
                                it.arrearsAmount > 0L || it.activeMonth.remainingAmount > 0L
                            }
                            if (queue.isEmpty()) {
                                onShowMessage?.invoke("Semua anggota sudah lunas, tidak ada tunggakan untuk ditagih.")
                            } else {
                                billAllQueueRows = queue
                                billAllQueueIndex = 0
                            }
                        }
                    } else null
                )
            }
        }

        // 2. Target Nominal & Share Message Settings Card
        item {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dues_settings_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Payments,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Nominal Iuran & Pesan Tagihan",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = targetAmountText,
                        onValueChange = { input -> targetAmountText = input.filter { it.isDigit() } },
                        enabled = !isReadOnly,
                        label = { Text("Target Iuran Kas Bulanan (Rp)") },
                        prefix = {
                            Text(
                                "Rp ",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = customNote,
                        onValueChange = { customNote = it },
                        enabled = !isReadOnly,
                        label = { Text("Catatan Pesan Tagihan (untuk Grup WA)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Template Pesan Tagihan WA Personal",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(
                            onClick = {
                                personalWaTemplateInput = GuardianPhoneHelper.DEFAULT_PERSONAL_WA_TEMPLATE
                            },
                            enabled = !isReadOnly,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("reset_personal_wa_template_button")
                        ) {
                            Text("Reset Default", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedTextField(
                        value = personalWaTemplateInput,
                        onValueChange = { personalWaTemplateInput = it },
                        enabled = !isReadOnly,
                        label = { Text("Pesan WA Wali ({nama}, {minggu}, {nominal}, {total_tunggakan})") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("personal_wa_template_input"),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    Text(
                        text = "Placeholder: {nama}, {minggu}, {nominal}, {total_tunggakan}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = { onSaveSettings(buildEditedSettings()) },
                        enabled = !isReadOnly,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_dues_settings_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Simpan Pengaturan Tagihan",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 3. Unpaid Members Monitoring & Action Card
        item {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("unpaid_members_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Anggota Belum Bayar (${unpaidSummary.monthLabel})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Daftar anggota otomatis tersinkron dengan menu Iuran Cepat & transaksi bulan ini.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Add Class Member Inline Field
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newStudentInput,
                            onValueChange = { newStudentInput = it },
                            enabled = !isReadOnly,
                            label = { Text("Tambah Anggota Kelas") },
                            placeholder = { Text("Misal: Andi, Budi, Siti") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reminder_add_student_input"),
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                if (!isReadOnly && newStudentInput.isNotBlank()) {
                                    onAddStudents(newStudentInput)
                                    newStudentInput = ""
                                }
                            }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (newStudentInput.isNotBlank()) {
                                    onAddStudents(newStudentInput)
                                    newStudentInput = ""
                                }
                            },
                            enabled = !isReadOnly,
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("reminder_add_student_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = "Tambah anggota")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = { showBulkImportDialog = true },
                        enabled = !isReadOnly,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reminder_open_bulk_import_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GroupAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Impor File CSV / Daftar Nama Massal",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    when {
                        totalMembers == 0 -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonAdd,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Belum ada anggota kelas terdaftar",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Unggah file CSV absensi atau tempel daftar siswa di atas untuk memantau yang belum bayar tiap bulan.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        unpaidCount == 0 -> {
                            Surface(
                                color = incomeBg,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = incomeClr,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Semua $totalMembers anggota kelas sudah membayar iuran kas bulan ${unpaidSummary.monthLabel}!",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = incomeClr
                                    )
                                }
                            }
                        }

                        else -> {
                            Text(
                                text = "Belum Bayar ($unpaidCount Orang) • Geser kanan untuk lunasi",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = goldClr
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                unpaidSummary.unpaidMembers.forEach { memberName ->
                                    val swipeState = rememberSwipeToDismissBoxState(
                                        confirmValueChange = { value ->
                                            if (value == SwipeToDismissBoxValue.StartToEnd) {
                                                onMarkStudentPaid(memberName, targetAmount)
                                                false
                                            } else {
                                                false
                                            }
                                        }
                                    )
                                    SwipeToDismissBox(
                                        state = swipeState,
                                        enableDismissFromStartToEnd = !isReadOnly,
                                        enableDismissFromEndToStart = false,
                                        backgroundContent = {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(incomeClr)
                                                    .padding(horizontal = 16.dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = Color.White
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "Lunasi ${formatRupiah(targetAmount)}",
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp
                                                    )
                                                }
                                            }
                                        }
                                    ) {
                                        Surface(
                                            color = goldBg.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, goldClr.copy(alpha = 0.35f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .clip(CircleShape)
                                                            .background(goldClr.copy(alpha = 0.2f)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = memberName.take(1).uppercase(),
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = goldClr,
                                                            fontSize = 13.sp
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Column {
                                                        Text(
                                                            text = memberName,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.sp,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "Tagihan: ${formatRupiah(targetAmount)}",
                                                            fontSize = 11.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }

                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    FilledTonalButton(
                                                        onClick = { onMarkStudentPaid(memberName, targetAmount) },
                                                        enabled = !isReadOnly,
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                        shape = RoundedCornerShape(10.dp),
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("mark_paid_$memberName")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("Bayar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                    IconButton(
                                                        onClick = { onRemoveStudent(memberName) },
                                                        enabled = !isReadOnly,
                                                        modifier = Modifier.minimumInteractiveComponentSize()
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Close,
                                                            contentDescription = "Hapus $memberName",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (unpaidSummary.paidMembers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Sudah Bayar Bulan Ini ($paidCount Orang)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = incomeClr
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            unpaidSummary.paidMembers.forEach { member ->
                                Surface(
                                    color = incomeBg,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = incomeClr,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = member,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = incomeClr
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (inactiveMembers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Anggota Nonaktif (${inactiveMembers.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("inactive_members_section")
                        ) {
                            inactiveMembers.forEach { member ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = member,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        TextButton(
                                            onClick = { onToggleMemberActive?.invoke(member, true) },
                                            enabled = !isReadOnly && onToggleMemberActive != null,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("activate_member_$member")
                                        ) {
                                            Text("Aktifkan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (totalMembers > 0) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCopyReminder,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("copy_reminder_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Salin Pesan",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = onShareReminder,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_reminder_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Kirim Tagihan",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Scheduled Reminder & Backup Red Reminder Card (WorkManager)
        item {
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scheduled_reminder_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Pengingat Jadwal Otomatis",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Notifikasi hanya muncul bila masih ada siswa menunggak (±15 mnt)",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.enabled,
                            onCheckedChange = { enable ->
                                if (!enable) {
                                    notificationPermissionDenied = false
                                    val updated = settings.copy(enabled = false)
                                    onUpdateScheduleSettings?.invoke(
                                        updated,
                                        "Pengingat jadwal otomatis dimatikan."
                                    ) ?: onSaveSettings(updated)
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !KasNotificationHelper.hasNotificationPermission(context)
                                ) {
                                    pendingEnableAfterPermission = true
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    notificationPermissionDenied = false
                                    val updated = settings.copy(enabled = true)
                                    onUpdateScheduleSettings?.invoke(
                                        updated,
                                        "Pengingat jadwal otomatis diaktifkan."
                                    ) ?: onSaveSettings(updated)
                                }
                            },
                            modifier = Modifier.testTag("reminder_schedule_switch")
                        )
                    }

                    if (notificationPermissionDenied) {
                        Surface(
                            color = goldBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, goldClr.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notification_permission_denied_box")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Izin notifikasi belum diberikan. Tanpa izin ini, Android 13+ tidak dapat menampilkan pengingat tagihan kas.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedButton(
                                    onClick = {
                                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            }
                                        } else {
                                            Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", context.packageName, null)
                                            )
                                        }
                                        runCatching { context.startActivity(intent) }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("open_notification_settings_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Buka Pengaturan Notifikasi", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Hari Pengingat (bisa pilih lebih dari satu):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            WEEKDAY_OPTIONS.forEach { (calDay, label) ->
                                val selected = calDay in settings.scheduledDaysOfWeek
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val nextDays = if (selected) {
                                            (settings.scheduledDaysOfWeek - calDay)
                                                .ifEmpty { listOf(calDay) }
                                        } else {
                                            (settings.scheduledDaysOfWeek + calDay).distinct()
                                        }
                                        val updated = settings.copy(scheduledDaysOfWeek = nextDays)
                                        onUpdateScheduleSettings?.invoke(updated, "") ?: onSaveSettings(updated)
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.testTag("reminder_day_chip_$calDay")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Jam Pengingat",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Default pukul 14:00 (toleransi ±15 menit)",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, selectedHour, selectedMinute ->
                                        val updated = settings.copy(
                                            hour = selectedHour,
                                            minute = selectedMinute
                                        )
                                        onUpdateScheduleSettings?.invoke(
                                            updated,
                                            String.format(
                                                Locale.US,
                                                "Jam pengingat diatur ke %02d:%02d.",
                                                selectedHour,
                                                selectedMinute
                                            )
                                        ) ?: onSaveSettings(updated)
                                    },
                                    settings.hour,
                                    settings.minute,
                                    true
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("reminder_time_picker_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccessTime,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = String.format(Locale.US, "%02d:%02d", settings.hour, settings.minute),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Text(
                                text = "Pengingat Backup Merah (maks 1×/hari)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Ingatkan jika indikator cadangan merah (>7 hari / belum backup)",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.backupReminderEnabled,
                            onCheckedChange = { checked ->
                                val updated = settings.copy(backupReminderEnabled = checked)
                                onUpdateScheduleSettings?.invoke(
                                    updated,
                                    if (checked) "Pengingat backup merah diaktifkan."
                                    else "Pengingat backup merah dimatikan."
                                ) ?: onSaveSettings(updated)
                            },
                            modifier = Modifier.testTag("backup_red_reminder_switch")
                        )
                    }

                    if (KasReminderScheduler.isBatteryAggressiveOem() && !settings.oemTipShown) {
                        val oemName = KasReminderScheduler.oemBrandDisplayName()
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("oem_battery_tip_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(
                                        imageVector = Icons.Rounded.BatteryAlert,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Tips Perangkat $oemName: Agar pengingat terjadwal & backup tetap berjalan tepat waktu, izinkan 'Mulai Otomatis' (Autostart) dan pilih 'Latar Belakang Tanpa Batas' pada pengaturan baterai aplikasi.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    FilledTonalButton(
                                        onClick = { onDismissOemTip?.invoke() },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("oem_battery_tip_dismiss_button")
                                    ) {
                                        Text("Saya Mengerti", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBulkImportDialog) {
        BulkStudentImportDialog(
            existingRoster = existingRoster,
            pastPayerNames = pastPayerNames,
            onDismiss = { showBulkImportDialog = false },
            onImportNames = { imported ->
                onAddStudents(imported.joinToString("\n"))
                showBulkImportDialog = false
            }
        )
    }

    selectedWeekTap?.let { tap ->
        val detail = tap.detail
        val remaining = detail.remainingAmount.coerceAtLeast(1L)
        var partialInput by remember(tap) {
            mutableStateOf((remaining / 2L).coerceAtLeast(1_000L).coerceAtMost(remaining).toString())
        }
        AlertDialog(
            onDismissRequest = { selectedWeekTap = null },
            title = {
                Text(
                    text = "Iuran M${detail.weekNumber} • ${tap.row.studentName}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (detail.status == WeekCellStatus.PARTIAL) {
                            "Status saat ini: ${detail.formattedPartialLabel()}\nSisa yang perlu dilunasi: ${formatRupiah(remaining)}"
                        } else {
                            "Tagihan minggu M${detail.weekNumber} (${tap.yearMonth.formatShort()}): ${formatRupiah(remaining)}"
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            onPayWeekAmount?.invoke(tap.row.studentName, tap.yearMonth, detail.weekNumber, remaining)
                            selectedWeekTap = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("matrix_pay_full_remaining_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = if (detail.status == WeekCellStatus.PARTIAL) {
                                "Lunasi Sisa (${formatRupiah(remaining)})"
                            } else {
                                "Bayar Penuh (${formatRupiah(remaining)})"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    HorizontalDivider()

                    Text(
                        text = "Atau catat bayar sebagian (cicilan):",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = partialInput,
                        onValueChange = { partialInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Nominal Sebagian (Rp)") },
                        prefix = { Text("Rp ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("matrix_partial_amount_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                val parsed = partialInput.toLongOrNull() ?: 0L
                FilledTonalButton(
                    onClick = {
                        if (parsed > 0L) {
                            onPayWeekAmount?.invoke(tap.row.studentName, tap.yearMonth, detail.weekNumber, parsed)
                            selectedWeekTap = null
                        }
                    },
                    enabled = parsed > 0L,
                    modifier = Modifier.testTag("matrix_pay_partial_button")
                ) {
                    Text("Bayar Sebagian", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedWeekTap = null }) {
                    Text("Batal")
                }
            }
        )
    }

    selectedStudentOptionsRow?.let { studentRow ->
        val activeYm = studentRow.activeMonth.yearMonth
        var exemptionReason by remember(studentRow) {
            mutableStateOf(studentRow.activeMonth.exemptionReason.ifBlank { "Izin / Keringanan Bendahara" })
        }
        var overrideInput by remember(studentRow) {
            mutableStateOf((studentRow.customMonthlyTarget ?: settings.monthlyTargetAmount).toString())
        }
        AlertDialog(
            onDismissRequest = { selectedStudentOptionsRow = null },
            title = {
                Text(
                    text = "Atur Matriks • ${studentRow.studentName}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Section A: Per-Student Exemption
                    Text(
                        text = "Pembebasan Iuran (${activeYm.formatLong()})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (studentRow.activeMonth.isExempted) {
                        Text(
                            text = "Saat ini dibebaskan (${studentRow.activeMonth.exemptionReason}). Tidak dihitung sebagai tunggakan.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                onClearStudentExemption?.invoke(studentRow.studentName, activeYm)
                                selectedStudentOptionsRow = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("matrix_clear_exemption_button")
                        ) {
                            Text("Batalkan Pembebasan Bulan Ini")
                        }
                    } else {
                        OutlinedTextField(
                            value = exemptionReason,
                            onValueChange = { exemptionReason = it },
                            label = { Text("Alasan Pembebasan (Wajib)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("matrix_exemption_reason_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                        FilledTonalButton(
                            onClick = {
                                if (exemptionReason.isNotBlank()) {
                                    onSetStudentExemption?.invoke(
                                        studentRow.studentName,
                                        activeYm,
                                        exemptionReason.trim()
                                    )
                                    selectedStudentOptionsRow = null
                                }
                            },
                            enabled = exemptionReason.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("matrix_save_exemption_button")
                        ) {
                            Text("Bebaskan Bulan ${activeYm.formatShort()}", fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider()

                    // Section B: Per-Student Monthly Override
                    Text(
                        text = "Override Nominal per Siswa (Default Global: ${formatRupiah(settings.monthlyTargetAmount)}/bln)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = overrideInput,
                        onValueChange = { overrideInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Nominal Bulanan Khusus (Rp)") },
                        prefix = { Text("Rp ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("matrix_override_amount_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (studentRow.customMonthlyTarget != null) {
                            OutlinedButton(
                                onClick = {
                                    onClearMemberOverride?.invoke(studentRow.studentName)
                                    selectedStudentOptionsRow = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("matrix_reset_override_button")
                            ) {
                                Text("Reset Global", fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        val parsedOverride = overrideInput.toLongOrNull() ?: 0L
                        Button(
                            onClick = {
                                if (parsedOverride >= 1_000L) {
                                    onSetMemberOverride?.invoke(studentRow.studentName, parsedOverride)
                                    selectedStudentOptionsRow = null
                                }
                            },
                            enabled = parsedOverride >= 1_000L,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("matrix_save_override_button")
                        ) {
                            Text("Simpan Nominal", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    if (onToggleMemberActive != null) {
                        HorizontalDivider()
                        OutlinedButton(
                            onClick = {
                                onToggleMemberActive(studentRow.studentName, false)
                                selectedStudentOptionsRow = null
                            },
                            enabled = !isReadOnly,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("matrix_deactivate_student_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Nonaktifkan Anggota Ini",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedStudentOptionsRow = null }) {
                    Text("Tutup")
                }
            }
        )
    }

    // Dialog: Atur Nomor WA Wali per anggota
    editingWaRow?.let { targetRow ->
        val existingNumber = contactsByKey[targetRow.studentName.trim().lowercase(idLocale)]
            ?.guardianWaNumber.orEmpty()
        var waInput by remember(targetRow.studentName, existingNumber) {
            mutableStateOf(
                if (existingNumber.isNotBlank()) GuardianPhoneHelper.formatDisplayNumber(existingNumber) else ""
            )
        }
        val validationError = remember(waInput) {
            GuardianPhoneHelper.validateWaInput(waInput)
        }
        AlertDialog(
            onDismissRequest = { editingWaRow = null },
            modifier = Modifier.testTag("guardian_wa_edit_dialog"),
            title = {
                Text(
                    text = "No. WA Wali • ${targetRow.studentName}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Nomor WA wali disimpan khusus di perangkat/backup dan TIDAK pernah masuk ekspor PDF, PNG, CSV, atau Excel.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = waInput,
                        onValueChange = { waInput = it },
                        label = { Text("Nomor WhatsApp Wali") },
                        placeholder = { Text("0812-3456-7890 atau +62812...") },
                        isError = validationError != null,
                        supportingText = validationError?.let { err ->
                            { Text(err, color = MaterialTheme.colorScheme.error) }
                        },
                        leadingIcon = {
                            Icon(imageVector = Icons.Rounded.Phone, contentDescription = null)
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guardian_wa_number_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (existingNumber.isNotBlank()) {
                        TextButton(
                            onClick = {
                                onSaveGuardianWa?.invoke(targetRow.studentName, "") { ok ->
                                    if (ok) editingWaRow = null
                                }
                            },
                            modifier = Modifier.testTag("guardian_wa_clear_button")
                        ) {
                            Text("Hapus Nomor WA", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveGuardianWa?.invoke(targetRow.studentName, waInput) { ok ->
                            if (ok) editingWaRow = null
                        }
                    },
                    enabled = validationError == null,
                    modifier = Modifier.testTag("guardian_wa_save_button")
                ) {
                    Text("Simpan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingWaRow = null }) {
                    Text("Batal")
                }
            }
        )
    }

    // Dialog: Antrean "Tagih Semua Wali via WA" (satu per satu)
    LaunchedEffect(billAllQueueRows, billAllQueueIndex) {
        if (billAllQueueRows.isNotEmpty() && billAllQueueIndex >= billAllQueueRows.size) {
            billAllQueueRows = emptyList()
        }
    }
    if (billAllQueueRows.isNotEmpty()) {
        val currentRow = billAllQueueRows.getOrNull(billAllQueueIndex)
        if (currentRow != null) {
            val contact = contactsByKey[currentRow.studentName.trim().lowercase(idLocale)]
            val waNumber = contact?.guardianWaNumber.orEmpty()
            val messagePreview = buildPersonalMessageForRow(currentRow)
            val arrearsDisplay = formatRupiah(
                currentRow.arrearsAmount.coerceAtLeast(currentRow.activeMonth.remainingAmount)
            )
            AlertDialog(
                onDismissRequest = { billAllQueueRows = emptyList() },
                modifier = Modifier.testTag("bill_all_wa_queue_dialog"),
                title = {
                    Text(
                        text = "Tagih Wali (${billAllQueueIndex + 1}/${billAllQueueRows.size})",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = currentRow.studentName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tunggakan: $arrearsDisplay",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (waNumber.isNotBlank()) {
                                    "WA: ${GuardianPhoneHelper.formatDisplayNumber(waNumber)}"
                                } else {
                                    "Nomor WA wali belum diatur"
                                },
                                fontSize = 12.sp,
                                color = if (waNumber.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                            )
                            TextButton(
                                onClick = { editingWaRow = currentRow }
                            ) {
                                Text(if (waNumber.isNotBlank()) "Ubah" else "Atur No. WA")
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = messagePreview,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = {
                                if (billAllQueueIndex + 1 < billAllQueueRows.size) {
                                    billAllQueueIndex++
                                } else {
                                    billAllQueueRows = emptyList()
                                    onShowMessage?.invoke("Antrean tagihan WA selesai.")
                                }
                            },
                            modifier = Modifier.testTag("bill_all_skip_button")
                        ) {
                            Text(if (billAllQueueIndex + 1 < billAllQueueRows.size) "Lewati / Berikutnya" else "Selesai")
                        }
                        Button(
                            onClick = {
                                if (waNumber.isBlank()) {
                                    editingWaRow = currentRow
                                } else {
                                    launchWhatsAppForRow(currentRow, waNumber)
                                    if (billAllQueueIndex + 1 < billAllQueueRows.size) {
                                        billAllQueueIndex++
                                    } else {
                                        billAllQueueRows = emptyList()
                                    }
                                }
                            },
                            modifier = Modifier.testTag("bill_all_send_wa_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (waNumber.isBlank()) "Atur WA" else "Buka WhatsApp",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { billAllQueueRows = emptyList() }) {
                        Text("Tutup")
                    }
                }
            )
        }
    }

    // Dialog: Fallback ketika WhatsApp tidak terpasang (ActivityNotFoundException)
    waFallbackData?.let { fallback ->
        AlertDialog(
            onDismissRequest = { waFallbackData = null },
            modifier = Modifier.testTag("wa_fallback_dialog"),
            title = {
                Text(
                    text = "WhatsApp Tidak Ditemukan",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Aplikasi WhatsApp tidak tersedia untuk membuka chat ke ${fallback.studentName} (${fallback.waNumberDisplay}). Anda bisa menyalin atau membagikan pesan tagihan ini:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = fallback.message,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            onCopyPersonalBill?.invoke(fallback.message) ?: onCopyReminder()
                            onMarkBilledToday?.invoke(fallback.studentName)
                            waFallbackData = null
                        },
                        modifier = Modifier.testTag("wa_fallback_copy_button")
                    ) {
                        Text("Salin Pesan")
                    }
                    Button(
                        onClick = {
                            onSharePersonalBill?.invoke(fallback.message) ?: onShareReminder()
                            onMarkBilledToday?.invoke(fallback.studentName)
                            waFallbackData = null
                        },
                        modifier = Modifier.testTag("wa_fallback_share_button")
                    ) {
                        Text("Bagikan", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { waFallbackData = null }) {
                    Text("Tutup")
                }
            }
        )
    }
}
