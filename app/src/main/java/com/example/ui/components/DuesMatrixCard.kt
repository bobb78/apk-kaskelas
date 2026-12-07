package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SwipeRight
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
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
import com.example.data.formatRupiah
import com.example.data.formatRupiahCompact
import com.example.reminder.CrossMonthAccountStatus
import com.example.reminder.CrossMonthDuesSummary
import com.example.reminder.MemberDuesMatrixRow
import com.example.reminder.WeekCellStatus
import com.example.reminder.YearMonthKey
import com.example.ui.theme.kasExpenseColor
import com.example.ui.theme.kasExpenseContainer
import com.example.ui.theme.kasGoldColor
import com.example.ui.theme.kasGoldContainer
import com.example.ui.theme.kasIncomeColor
import com.example.ui.theme.kasIncomeContainer

@Composable
fun CrossMonthMatrixCard(
    matrixSummary: CrossMonthDuesSummary,
    onShiftMonth: (Int) -> Unit,
    onResetToCurrentMonth: () -> Unit,
    onTapWeekCell: (studentName: String, yearMonth: YearMonthKey, weekNumber: Int) -> Unit,
    onSwipePayRow: (MemberDuesMatrixRow) -> Unit,
    modifier: Modifier = Modifier
) {
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val expenseClr = kasExpenseColor()
    val expenseBg = kasExpenseContainer()
    val goldClr = kasGoldColor()
    val goldBg = kasGoldContainer()

    val currentRealMonth = YearMonthKey.fromMillis(System.currentTimeMillis())
    val isCurrentMonth = matrixSummary.activeMonth == currentRealMonth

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
                            text = "${formatRupiah(matrixSummary.weeklyAmount)} / minggu • M1–M4 • Geser kanan untuk bayar",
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

                // Matrix Rows with Swipe-to-Pay
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matrixSummary.rows.forEach { row ->
                        SwipeableMemberMatrixRow(
                            row = row,
                            weeklyAmount = matrixSummary.weeklyAmount,
                            onTapWeekCell = { weekNum ->
                                onTapWeekCell(row.studentName, matrixSummary.activeMonth, weekNum)
                            },
                            onSwipePay = { onSwipePayRow(row) }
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
                        text = "Tambahkan anggota kelas di kolom 'Tambah Anggota Kelas' di bawah untuk melihat matriks mingguan (M1–M4) & akumulasi tunggakan.",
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
    weeklyAmount: Long,
    onTapWeekCell: (Int) -> Unit,
    onSwipePay: () -> Unit
) {
    val incomeClr = kasIncomeColor()
    val incomeBg = kasIncomeContainer()
    val expenseClr = kasExpenseColor()
    val expenseBg = kasExpenseContainer()
    val goldClr = kasGoldColor()
    val goldBg = kasGoldContainer()

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) {
                onSwipePay()
                false // Keep item visible and bounce cleanly back
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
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
                        text = "Bayar ${formatRupiah(weeklyAmount)}",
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
                // Header: Student Name + Cross-month status badge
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
                        Text(
                            text = row.studentName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val (badgeBg, badgeTextColor, badgeText, badgeIcon) = when (row.accountStatus) {
                        CrossMonthAccountStatus.SETTLED -> Quad(
                            incomeBg,
                            incomeClr,
                            "Lunas",
                            Icons.Rounded.Check
                        )
                        CrossMonthAccountStatus.ARREARS -> Quad(
                            expenseBg,
                            expenseClr,
                            "Tunggak ${formatRupiahCompact(row.arrearsAmount)} (${row.arrearsWeeks}mgg)",
                            Icons.Rounded.WarningAmber
                        )
                        CrossMonthAccountStatus.ADVANCE -> Quad(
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
                }

                // Weekly Matrix Cells: M1..M4 for Active Month
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.activeMonth.weekStatuses.forEachIndexed { idx, cellStatus ->
                        val weekNum = idx + 1
                        val isPaid = cellStatus == WeekCellStatus.PAID ||
                            cellStatus == WeekCellStatus.COVERED_BY_ADVANCE
                        val cellBg = when (cellStatus) {
                            WeekCellStatus.PAID -> incomeBg
                            WeekCellStatus.COVERED_BY_ADVANCE -> MaterialTheme.colorScheme.primaryContainer
                            WeekCellStatus.PARTIAL -> goldBg
                            WeekCellStatus.UNPAID -> MaterialTheme.colorScheme.surface
                        }
                        val cellTextClr = when (cellStatus) {
                            WeekCellStatus.PAID -> incomeClr
                            WeekCellStatus.COVERED_BY_ADVANCE -> MaterialTheme.colorScheme.primary
                            WeekCellStatus.PARTIAL -> goldClr
                            WeekCellStatus.UNPAID -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val cellBorder = when (cellStatus) {
                            WeekCellStatus.PAID -> incomeClr.copy(alpha = 0.45f)
                            WeekCellStatus.COVERED_BY_ADVANCE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            WeekCellStatus.PARTIAL -> goldClr.copy(alpha = 0.45f)
                            WeekCellStatus.UNPAID -> MaterialTheme.colorScheme.outlineVariant
                        }
                        val statusShort = when (cellStatus) {
                            WeekCellStatus.PAID -> "✓"
                            WeekCellStatus.COVERED_BY_ADVANCE -> "★"
                            WeekCellStatus.PARTIAL -> "½"
                            WeekCellStatus.UNPAID -> "—"
                        }

                        Surface(
                            color = cellBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, cellBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isPaid) {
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
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = cellTextClr
                                )
                            }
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
                        val allDone = monthState.paidWeeksCount >= 4
                        Surface(
                            color = if (allDone) incomeBg.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(
                                0.8.dp,
                                if (allDone) incomeClr.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Text(
                                text = "${monthState.shortLabel}: ${monthState.paidWeeksCount}/4",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (allDone) incomeClr else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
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
