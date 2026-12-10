package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MemberContactEntity
import com.example.data.formatRupiah
import com.example.data.formatRupiahCompact
import com.example.reminder.CrossMonthAccountStatus
import com.example.reminder.CrossMonthDuesSummary
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.GuardianPhoneHelper
import com.example.reminder.MemberDuesMatrixRow
import com.example.reminder.WeekCellStatus
import com.example.reminder.YearMonthKey
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasExpenseContainer
import com.example.ui.theme.kasGoldColor
import com.example.ui.theme.kasGoldContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrossMonthMatrixCard(
    matrixSummary: CrossMonthDuesSummary,
    onShiftMonth: (Int) -> Unit,
    onResetToCurrentMonth: () -> Unit,
    onTapWeekCell: (studentName: String, yearMonth: YearMonthKey, weekNumber: Int) -> Unit,
    onSwipePayRow: (MemberDuesMatrixRow) -> Unit,
    modifier: Modifier = Modifier,
    onToggleWeek5: ((Boolean) -> Unit)? = null,
    onToggleHolidayWeek: ((YearMonthKey, Int) -> Unit)? = null,
    onOpenStudentOptions: ((MemberDuesMatrixRow) -> Unit)? = null,
    contactsByKey: Map<String, MemberContactEntity> = emptyMap(),
    todayDayKey: String = GuardianPhoneHelper.todayDayKey(),
    onEditWaContact: ((MemberDuesMatrixRow) -> Unit)? = null,
    onBillViaWa: ((MemberDuesMatrixRow) -> Unit)? = null,
    onBillAllArrears: (() -> Unit)? = null,
    isReadOnly: Boolean = false
) {
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val expenseClr = kasExpenseColor()
    val expenseBg = kasExpenseContainer()
    val goldClr = kasGoldColor()
    val goldBg = kasGoldContainer()

    val currentRealMonth = YearMonthKey.fromMillis(System.currentTimeMillis())
    val isCurrentMonth = matrixSummary.activeMonth == currentRealMonth
    val weekRangeLabel = if (matrixSummary.showWeek5) "M1–M5" else "M1–M4"
    val maxWeeks = if (matrixSummary.showWeek5) 5 else 4

    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cross_month_matrix_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Matriks Iuran Mingguan & Lintas Bulan",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${formatRupiah(matrixSummary.weeklyAmount)} / minggu • $weekRangeLabel • Geser kanan lunasi sisa",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!isCurrentMonth) {
                    TextButton(
                        onClick = onResetToCurrentMonth,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("matrix_reset_month_button")
                    ) {
                        Text("Bulan Ini", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Month Switcher Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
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
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("matrix_prev_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Bulan Sebelumnya"
                        )
                    }
                    Text(
                        text = matrixSummary.activeMonth.formatLong(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("matrix_active_month_label")
                    )
                    IconButton(
                        onClick = { onShiftMonth(1) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("matrix_next_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Bulan Berikutnya"
                        )
                    }
                }
            }

            // Flexible Matrix Controls: Show Week 5 & Mark Holiday Weeks
            if (onToggleWeek5 != null || onToggleHolidayWeek != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onToggleWeek5 != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Tampilkan minggu ke-5",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Default mati (M1–M4); aktifkan untuk bulan 5 minggu",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = matrixSummary.showWeek5,
                                    onCheckedChange = onToggleWeek5,
                                    enabled = !isReadOnly,
                                    modifier = Modifier.testTag("matrix_week5_switch")
                                )
                            }
                        }

                        if (onToggleHolidayWeek != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.BeachAccess,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Tandai Minggu Libur (${matrixSummary.activeMonth.formatShort()}):",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    (1..maxWeeks).forEach { weekNum ->
                                        val isHoliday = weekNum in matrixSummary.activeMonthHolidayWeeks
                                        FilterChip(
                                            selected = isHoliday,
                                            enabled = !isReadOnly,
                                            onClick = {
                                                onToggleHolidayWeek(matrixSummary.activeMonth, weekNum)
                                            },
                                            label = {
                                                Text(
                                                    text = if (isHoliday) "M$weekNum Libur" else "M$weekNum",
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isHoliday) FontWeight.Bold else FontWeight.Medium
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                                            ),
                                            modifier = Modifier.testTag("matrix_holiday_chip_M$weekNum")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Cross-Month Summary Strip
            if (matrixSummary.rows.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MatrixMetricPill(
                        label = "Tunggakan",
                        value = formatRupiahCompact(matrixSummary.totalArrearsAmount),
                        sub = "${matrixSummary.arrearsMembersCount} siswa",
                        bgColor = if (matrixSummary.totalArrearsAmount > 0L) expenseBg else incomeBg,
                        accentColor = if (matrixSummary.totalArrearsAmount > 0L) expenseClr else incomeClr,
                        modifier = Modifier.weight(1f)
                    )
                    MatrixMetricPill(
                        label = "Bayar di Muka",
                        value = formatRupiahCompact(matrixSummary.totalAdvanceAmount),
                        sub = "${matrixSummary.advanceMembersCount} siswa",
                        bgColor = goldBg,
                        accentColor = goldClr,
                        modifier = Modifier.weight(1f)
                    )
                    MatrixMetricPill(
                        label = "Lunas",
                        value = "${matrixSummary.settledMembersCount}/${matrixSummary.rows.size}",
                        sub = "sejak ${matrixSummary.startMonth.formatShort()}",
                        bgColor = incomeBg,
                        accentColor = incomeClr,
                        modifier = Modifier.weight(1f)
                    )
                }

                val arrearsRowsCount = matrixSummary.rows.count {
                    it.arrearsAmount > 0L || it.activeMonth.remainingAmount > 0L
                }
                if (arrearsRowsCount > 0 && onBillAllArrears != null) {
                    FilledTonalButton(
                        onClick = onBillAllArrears,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("matrix_bill_all_wa_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tagih Semua Wali via WA ($arrearsRowsCount Siswa)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Matrix Rows with Swipe-to-Pay
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val idLocale = Locale.forLanguageTag("id-ID")
                    matrixSummary.rows.forEach { row ->
                        val contact = contactsByKey[row.studentName.trim().lowercase(idLocale)]
                        SwipeableMemberMatrixRow(
                            row = row,
                            globalWeeklyAmount = matrixSummary.weeklyAmount,
                            onTapWeekCell = { weekNum ->
                                onTapWeekCell(row.studentName, matrixSummary.activeMonth, weekNum)
                            },
                            onSwipePay = { onSwipePayRow(row) },
                            onOpenOptions = onOpenStudentOptions?.let { cb -> { cb(row) } },
                            contact = contact,
                            todayDayKey = todayDayKey,
                            onEditWaContact = onEditWaContact?.let { cb -> { cb(row) } },
                            onBillViaWa = onBillViaWa?.let { cb -> { cb(row) } },
                            isReadOnly = isReadOnly
                        )
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tambahkan anggota kelas di kolom 'Tambah Anggota Kelas' di bawah untuk melihat matriks mingguan ($weekRangeLabel) & akumulasi tunggakan.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MatrixMetricPill(
    label: String,
    value: String,
    sub: String,
    bgColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SwipeableMemberMatrixRow(
    row: MemberDuesMatrixRow,
    globalWeeklyAmount: Long,
    onTapWeekCell: (Int) -> Unit,
    onSwipePay: () -> Unit,
    onOpenOptions: (() -> Unit)? = null,
    contact: MemberContactEntity? = null,
    todayDayKey: String = "",
    onEditWaContact: (() -> Unit)? = null,
    onBillViaWa: (() -> Unit)? = null,
    isReadOnly: Boolean = false
) {
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val expenseClr = kasExpenseColor()
    val expenseBg = kasExpenseContainer()
    val goldClr = kasGoldColor()
    val goldBg = kasGoldContainer()

    val (_, swipeAmount) = DuesMatrixCalculator.calculateSwipePayFullRemainingAmount(row)

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (!isReadOnly && value == SwipeToDismissBoxValue.StartToEnd) {
                onSwipePay()
                false // Keep item visible and bounce cleanly back
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = !isReadOnly,
        enableDismissFromEndToStart = false,
        modifier = Modifier.testTag("matrix_swipe_row_${row.studentName}"),
        backgroundContent = {
            val bgColor by animateColorAsState(
                targetValue = if (dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd) {
                    incomeClr
                } else {
                    incomeClr.copy(alpha = 0.75f)
                },
                label = "swipe_pay_bg"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bgColor)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.SwipeRight,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (row.activeMonth.remainingAmount > 0L) {
                            "Lunasi ${formatRupiah(swipeAmount)}"
                        } else {
                            "Bayar Muka ${formatRupiah(swipeAmount)}"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header: Student Name + Cross-month status badge + Options button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = row.studentName.take(1).uppercase(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.studentName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (row.customMonthlyTarget != null) {
                                Text(
                                    text = "Nominal khusus: ${formatRupiah(row.customMonthlyTarget)}/bln",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (row.activeMonth.activeWeeksCount < row.activeMonth.totalWeeksCount && !row.activeMonth.isExempted) {
                                Text(
                                    text = "Target proporsional: ${formatRupiah(row.activeMonth.targetAmount)} (${row.activeMonth.activeWeeksCount}/${row.activeMonth.totalWeeksCount} mgg aktif)",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (globalWeeklyAmount != row.effectiveWeeklyUnit) {
                                Text(
                                    text = "Tarif ${formatRupiah(row.effectiveWeeklyUnit)}/mgg",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    val (badgeBg, badgeTextColor, badgeText, badgeIcon) = when {
                        row.activeMonth.isExempted -> Quad(
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            "Bebas Iuran",
                            Icons.Rounded.Check
                        )
                        row.accountStatus == CrossMonthAccountStatus.SETTLED -> Quad(
                            incomeBg,
                            incomeClr,
                            "Lunas",
                            Icons.Rounded.Check
                        )
                        row.accountStatus == CrossMonthAccountStatus.ARREARS -> Quad(
                            expenseBg,
                            expenseClr,
                            "Tunggak ${formatRupiahCompact(row.arrearsAmount)} (${row.arrearsWeeks}mgg)",
                            Icons.Rounded.WarningAmber
                        )
                        else -> Quad(
                            goldBg,
                            goldClr,
                            "Muka +${formatRupiahCompact(row.advanceAmount)}",
                            Icons.AutoMirrored.Rounded.TrendingUp
                        )
                    }

                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("matrix_status_${row.studentName}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = badgeIcon,
                                contentDescription = null,
                                tint = badgeTextColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = badgeText,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = badgeTextColor,
                                maxLines = 1
                            )
                        }
                    }

                    if (onOpenOptions != null) {
                        IconButton(
                            onClick = onOpenOptions,
                            enabled = !isReadOnly,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("matrix_options_${row.studentName}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Atur pembebasan & nominal ${row.studentName}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                if (row.activeMonth.isExempted && row.activeMonth.exemptionReason.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Dibebaskan: ${row.activeMonth.exemptionReason}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Weekly Matrix Cells: M1..M4 (or M5) for Active Month
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.activeMonth.weekStatuses.forEachIndexed { idx, cellStatus ->
                        val weekNum = idx + 1
                        val isBlockedTap = cellStatus == WeekCellStatus.PAID ||
                            cellStatus == WeekCellStatus.COVERED_BY_ADVANCE ||
                            cellStatus == WeekCellStatus.HOLIDAY ||
                            cellStatus == WeekCellStatus.EXEMPTED
                        val cellBg = when (cellStatus) {
                            WeekCellStatus.PAID -> incomeBg
                            WeekCellStatus.COVERED_BY_ADVANCE -> MaterialTheme.colorScheme.primaryContainer
                            WeekCellStatus.PARTIAL -> goldBg
                            WeekCellStatus.UNPAID -> MaterialTheme.colorScheme.surface
                            WeekCellStatus.HOLIDAY -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                            WeekCellStatus.EXEMPTED -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        }
                        val cellTextClr = when (cellStatus) {
                            WeekCellStatus.PAID -> incomeClr
                            WeekCellStatus.COVERED_BY_ADVANCE -> MaterialTheme.colorScheme.primary
                            WeekCellStatus.PARTIAL -> goldClr
                            WeekCellStatus.UNPAID -> MaterialTheme.colorScheme.onSurfaceVariant
                            WeekCellStatus.HOLIDAY -> MaterialTheme.colorScheme.onTertiaryContainer
                            WeekCellStatus.EXEMPTED -> MaterialTheme.colorScheme.onSecondaryContainer
                        }
                        val cellBorder = when (cellStatus) {
                            WeekCellStatus.PAID -> incomeClr.copy(alpha = 0.45f)
                            WeekCellStatus.COVERED_BY_ADVANCE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            WeekCellStatus.PARTIAL -> goldClr.copy(alpha = 0.45f)
                            WeekCellStatus.UNPAID -> MaterialTheme.colorScheme.outlineVariant
                            WeekCellStatus.HOLIDAY -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                            WeekCellStatus.EXEMPTED -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                        }
                        val statusShort = when (cellStatus) {
                            WeekCellStatus.PAID -> "✓"
                            WeekCellStatus.COVERED_BY_ADVANCE -> "★"
                            WeekCellStatus.PARTIAL -> "½"
                            WeekCellStatus.UNPAID -> "—"
                            WeekCellStatus.HOLIDAY -> "Libur"
                            WeekCellStatus.EXEMPTED -> "Bebas"
                        }

                        Surface(
                            color = cellBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, cellBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isBlockedTap && !isReadOnly) {
                                    onTapWeekCell(weekNum)
                                }
                                .testTag("matrix_week_${row.studentName}_$weekNum")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "M$weekNum",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = cellTextClr
                                )
                                Text(
                                    text = statusShort,
                                    fontSize = if (statusShort.length > 2) 9.sp else 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = cellTextClr,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Partial Payment Status Label: "Sebagian (Rp X dari Y)"
                val partialDetails = row.activeMonth.weekDetails.filter { it.status == WeekCellStatus.PARTIAL }
                if (partialDetails.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        partialDetails.forEach { partial ->
                            Text(
                                text = "M${partial.weekNumber}: ${partial.formattedPartialLabel()} • Ketuk sel M${partial.weekNumber} untuk melunasi sisa ${formatRupiah(partial.remainingAmount)}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = goldClr,
                                modifier = Modifier.testTag("matrix_partial_label_${row.studentName}_${partial.weekNumber}")
                            )
                        }
                    }
                }

                // 3-Month Mini History Track
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "3 Bulan:",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                    row.recentMonths.forEach { monthState ->
                        val denom = monthState.activeWeeksCount
                        val labelSuffix = when {
                            monthState.isExempted -> "Bebas"
                            denom <= 0 -> "Libur"
                            else -> "${monthState.paidWeeksCount}/$denom"
                        }
                        val allDone = monthState.isExempted || (denom > 0 && monthState.paidWeeksCount >= denom)
                        Surface(
                            color = if (allDone) incomeBg.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(
                                0.8.dp,
                                if (allDone) incomeClr.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Text(
                                text = "${monthState.shortLabel}: $labelSuffix",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (allDone) incomeClr else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Guardian WA number & direct billing row
                if (onEditWaContact != null || onBillViaWa != null) {
                    val hasArrears = row.arrearsAmount > 0L || row.activeMonth.remainingAmount > 0L
                    val hasWaNumber = !contact?.guardianWaNumber.isNullOrBlank()
                    val billedToday = !contact?.lastBilledDayKey.isNullOrBlank() &&
                        contact?.lastBilledDayKey == todayDayKey
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onEditWaContact != null) {
                                Surface(
                                    color = if (hasWaNumber) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isReadOnly, onClick = onEditWaContact)
                                        .testTag("matrix_wa_edit_${row.studentName}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Phone,
                                            contentDescription = "Nomor WA Wali ${row.studentName}",
                                            tint = if (hasWaNumber) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (hasWaNumber) {
                                                GuardianPhoneHelper.formatDisplayNumber(contact!!.guardianWaNumber)
                                            } else {
                                                "No. WA Wali"
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (hasWaNumber) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (billedToday) {
                                Surface(
                                    color = incomeBg,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.testTag("matrix_billed_today_${row.studentName}")
                                ) {
                                    Text(
                                        text = "Sudah ditagih hari ini",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = incomeClr,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (hasArrears && onBillViaWa != null) {
                            OutlinedButton(
                                onClick = onBillViaWa,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .height(32.dp)
                                    .testTag("matrix_bill_wa_${row.studentName}")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Tagih via WA",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
