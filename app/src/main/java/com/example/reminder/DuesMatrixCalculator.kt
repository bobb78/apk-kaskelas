package com.example.reminder

import com.example.data.MatrixExemptionEntity
import com.example.data.MatrixHolidayEntity
import com.example.data.MemberDuesOverrideEntity
import com.example.data.TransactionEntity
import com.example.data.formatRupiah
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class YearMonthKey(
    val year: Int,
    val month: Int // 0..11 (Calendar.MONTH)
) : Comparable<YearMonthKey> {
    val monthIndex: Int
        get() = year * 12 + month

    override fun compareTo(other: YearMonthKey): Int = monthIndex.compareTo(other.monthIndex)

    fun plusMonths(delta: Int): YearMonthKey {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month, 1)
            add(Calendar.MONTH, delta)
        }
        return YearMonthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
    }

    fun formatLong(locale: Locale = Locale.forLanguageTag("id-ID")): String {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month, 1)
        }
        return SimpleDateFormat("MMMM yyyy", locale).format(cal.time)
    }

    fun formatShort(locale: Locale = Locale.forLanguageTag("id-ID")): String {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month, 1)
        }
        return SimpleDateFormat("MMM yy", locale).format(cal.time)
    }

    fun timestampForWeek(weekNumber: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            val targetDay = when (weekNumber.coerceIn(1, 5)) {
                1 -> 3
                2 -> 10
                3 -> 17
                4 -> 24
                else -> 29
            }.coerceAtMost(maxDay)
            set(Calendar.DAY_OF_MONTH, targetDay)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun toStorageString(): String = String.format(Locale.US, "%04d-%02d", year, month + 1)

    companion object {
        fun fromMillis(millis: Long): YearMonthKey {
            val cal = Calendar.getInstance().apply { timeInMillis = millis }
            return YearMonthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        }

        fun parse(raw: String): YearMonthKey? {
            val parts = raw.trim().split("-")
            if (parts.size != 2) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull()?.minus(1) ?: return null
            if (m !in 0..11) return null
            return YearMonthKey(y, m)
        }
    }
}

enum class WeekCellStatus {
    UNPAID,
    PARTIAL,
    PAID,
    COVERED_BY_ADVANCE,
    HOLIDAY,
    EXEMPTED
}

enum class CrossMonthAccountStatus {
    SETTLED,
    ARREARS,
    ADVANCE
}

data class WeekCellDetail(
    val weekNumber: Int,
    val status: WeekCellStatus,
    val paidAmount: Long,
    val targetAmount: Long,
    val isHoliday: Boolean = false,
    val isExempted: Boolean = false
) {
    val remainingAmount: Long
        get() = if (isHoliday || isExempted) 0L else (targetAmount - paidAmount).coerceAtLeast(0L)

    fun formattedPartialLabel(): String {
        val x = formatRupiah(paidAmount).replace("Rp ", "Rp")
        val y = formatRupiah(targetAmount).replace("Rp ", "Rp")
        return "Sebagian ($x dari $y)"
    }
}

data class MonthMatrixState(
    val yearMonth: YearMonthKey,
    val monthLabel: String,
    val shortLabel: String,
    val paidInMonthDirectly: Long,
    val effectiveAppliedAmount: Long,
    val targetAmount: Long,
    val weekStatuses: List<WeekCellStatus>, // size 4 or 5 depending on showWeek5
    val paidWeeksCount: Int,
    val weekDetails: List<WeekCellDetail> = emptyList(),
    val isExempted: Boolean = false,
    val exemptionReason: String = "",
    val activeWeeksCount: Int = weekStatuses.size,
    val totalWeeksCount: Int = weekStatuses.size,
    val baseMonthlyTarget: Long = targetAmount
) {
    val remainingAmount: Long
        get() = if (isExempted) 0L else (targetAmount - effectiveAppliedAmount).coerceAtLeast(0L)
}

data class MemberDuesMatrixRow(
    val studentName: String,
    val activeMonth: MonthMatrixState,
    val recentMonths: List<MonthMatrixState>, // last 3 months up to activeMonth
    val totalPaidAllTime: Long,
    val expectedTotalUpToRef: Long,
    val netBalanceDiff: Long, // > 0 means Bayar di Muka, < 0 means Tunggakan
    val accountStatus: CrossMonthAccountStatus,
    val arrearsAmount: Long,
    val arrearsWeeks: Int,
    val advanceAmount: Long,
    val advanceWeeks: Int,
    val customMonthlyTarget: Long? = null
) {
    val effectiveMonthlyTarget: Long
        get() = customMonthlyTarget ?: activeMonth.baseMonthlyTarget

    val effectiveWeeklyUnit: Long
        get() {
            val activeDetail = activeMonth.weekDetails.firstOrNull { !it.isHoliday && !it.isExempted && it.targetAmount > 0L }
            if (activeDetail != null) return activeDetail.targetAmount
            val slots = activeMonth.totalWeeksCount.coerceAtLeast(1)
            return (effectiveMonthlyTarget / slots).coerceAtLeast(250L)
        }
}

data class CrossMonthDuesSummary(
    val activeMonth: YearMonthKey,
    val startMonth: YearMonthKey,
    val weeklyAmount: Long,
    val monthlyAmount: Long,
    val rows: List<MemberDuesMatrixRow>,
    val settledMembersCount: Int,
    val arrearsMembersCount: Int,
    val advanceMembersCount: Int,
    val totalArrearsAmount: Long,
    val totalAdvanceAmount: Long,
    val showWeek5: Boolean = false,
    val activeMonthHolidayWeeks: Set<Int> = emptySet()
)

object DuesMatrixCalculator {

    private val idLocale: Locale = Locale.forLanguageTag("id-ID")

    fun calculate(
        roster: List<String>,
        transactions: List<TransactionEntity>,
        monthlyTargetAmount: Long,
        activeMonth: YearMonthKey,
        referenceCurrentMonth: YearMonthKey = YearMonthKey.fromMillis(System.currentTimeMillis()),
        explicitStartMonth: YearMonthKey? = null,
        showWeek5: Boolean = false,
        holidays: List<MatrixHolidayEntity> = emptyList(),
        exemptions: List<MatrixExemptionEntity> = emptyList(),
        overrides: List<MemberDuesOverrideEntity> = emptyList()
    ): CrossMonthDuesSummary {
        val safeMonthly = monthlyTargetAmount.coerceAtLeast(1_000L)
        val totalSlots = if (showWeek5) 5 else 4
        val weeklyAmount = (safeMonthly / totalSlots.toLong()).coerceAtLeast(250L)

        val cleanedRoster = roster
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(idLocale) }

        val holidayWeeksByMonth: Map<String, Set<Int>> = holidays
            .groupBy { it.yearMonth }
            .mapValues { (_, items) ->
                items.map { it.weekNumber }.filter { it in 1..totalSlots }.toSet()
            }

        val exemptionByStudentAndMonth: Map<Pair<String, String>, MatrixExemptionEntity> = exemptions
            .associateBy { it.studentKey.trim().lowercase(idLocale) to it.yearMonth }

        val overrideByStudentKey: Map<String, Long> = overrides
            .associate { it.studentKey.trim().lowercase(idLocale) to it.customMonthlyAmount.coerceAtLeast(1_000L) }

        val incomeTxs = transactions.filter { it.isIncome && it.personName.isNotBlank() }
        val earliestTxMonth = incomeTxs
            .minOfOrNull { it.dateMillis }
            ?.let { YearMonthKey.fromMillis(it) }

        val rawStart = explicitStartMonth ?: earliestTxMonth ?: activeMonth
        val startMonth = if (rawStart > activeMonth && rawStart > referenceCurrentMonth) {
            minOf(activeMonth, referenceCurrentMonth)
        } else {
            val twelveBack = maxOf(activeMonth, referenceCurrentMonth).plusMonths(-11)
            maxOf(rawStart, twelveBack)
        }

        val timelineEnd = maxOf(activeMonth, referenceCurrentMonth)
        val timelineMonths = buildMonthRange(startMonth, timelineEnd)
        val evalRefMonth = maxOf(activeMonth, referenceCurrentMonth)

        val rows = cleanedRoster.map { studentName ->
            val studentKey = studentName.lowercase(idLocale)
            val customMonthly = overrideByStudentKey[studentKey]
            val studentBaseMonthly = customMonthly ?: safeMonthly
            val studentWeeklyUnit = (studentBaseMonthly / totalSlots.toLong()).coerceAtLeast(250L)

            val studentTxs = incomeTxs.filter { it.personName.trim().lowercase(idLocale) == studentKey }
            val paidByMonth = studentTxs
                .groupBy { YearMonthKey.fromMillis(it.dateMillis) }
                .mapValues { (_, list) -> list.sumOf { it.amount } }

            var carryOverSurplus = 0L
            val monthStates = mutableMapOf<YearMonthKey, MonthMatrixState>()

            for (ym in timelineMonths) {
                val ymStorage = ym.toStorageString()
                val ymHolidays = holidayWeeksByMonth[ymStorage].orEmpty()
                val exemption = exemptionByStudentAndMonth[studentKey to ymStorage]
                val isExempted = exemption != null

                val state = computeMonthState(
                    ym = ym,
                    totalSlots = totalSlots,
                    studentBaseMonthly = studentBaseMonthly,
                    holidayWeeks = ymHolidays,
                    exemption = exemption,
                    directPaid = paidByMonth[ym] ?: 0L,
                    carryOverSurplus = carryOverSurplus
                )
                monthStates[ym] = state
                val available = (paidByMonth[ym] ?: 0L) + carryOverSurplus
                carryOverSurplus = if (isExempted) {
                    available
                } else {
                    (available - state.targetAmount).coerceAtLeast(0L)
                }
            }

            // Expected total up to evalRefMonth sums each elapsed month's effective target
            // (preserving exact elapsedMonths * safeMonthly when no holidays/exemptions/overrides exist)
            val expectedTotal = timelineMonths
                .filter { it <= evalRefMonth }
                .sumOf { ym -> monthStates[ym]?.targetAmount ?: studentBaseMonthly }

            val totalPaidAll = studentTxs.sumOf { it.amount }
            val netDiff = totalPaidAll - expectedTotal

            val status = when {
                netDiff > 0L -> CrossMonthAccountStatus.ADVANCE
                netDiff < 0L -> CrossMonthAccountStatus.ARREARS
                else -> CrossMonthAccountStatus.SETTLED
            }

            val arrearsAmt = (-netDiff).coerceAtLeast(0L)
            val advanceAmt = netDiff.coerceAtLeast(0L)
            val arrearsWks = if (arrearsAmt > 0L) {
                ((arrearsAmt + studentWeeklyUnit - 1L) / studentWeeklyUnit).toInt()
            } else 0
            val advanceWks = if (advanceAmt > 0L) {
                (advanceAmt / studentWeeklyUnit).toInt()
            } else 0

            val recent3Months = (-2..0).map { offset ->
                val targetYm = activeMonth.plusMonths(offset)
                monthStates[targetYm] ?: computeMonthState(
                    ym = targetYm,
                    totalSlots = totalSlots,
                    studentBaseMonthly = studentBaseMonthly,
                    holidayWeeks = holidayWeeksByMonth[targetYm.toStorageString()].orEmpty(),
                    exemption = exemptionByStudentAndMonth[studentKey to targetYm.toStorageString()],
                    directPaid = paidByMonth[targetYm] ?: 0L,
                    carryOverSurplus = 0L
                )
            }

            val activeMonthState = monthStates[activeMonth] ?: recent3Months.last()

            MemberDuesMatrixRow(
                studentName = studentName,
                activeMonth = activeMonthState,
                recentMonths = recent3Months,
                totalPaidAllTime = totalPaidAll,
                expectedTotalUpToRef = expectedTotal,
                netBalanceDiff = netDiff,
                accountStatus = status,
                arrearsAmount = arrearsAmt,
                arrearsWeeks = arrearsWks,
                advanceAmount = advanceAmt,
                advanceWeeks = advanceWks,
                customMonthlyTarget = customMonthly
            )
        }

        return CrossMonthDuesSummary(
            activeMonth = activeMonth,
            startMonth = startMonth,
            weeklyAmount = weeklyAmount,
            monthlyAmount = safeMonthly,
            rows = rows,
            settledMembersCount = rows.count { it.accountStatus == CrossMonthAccountStatus.SETTLED },
            arrearsMembersCount = rows.count { it.accountStatus == CrossMonthAccountStatus.ARREARS },
            advanceMembersCount = rows.count { it.accountStatus == CrossMonthAccountStatus.ADVANCE },
            totalArrearsAmount = rows.sumOf { it.arrearsAmount },
            totalAdvanceAmount = rows.sumOf { it.advanceAmount },
            showWeek5 = showWeek5,
            activeMonthHolidayWeeks = holidayWeeksByMonth[activeMonth.toStorageString()].orEmpty()
        )
    }

    private fun computeMonthState(
        ym: YearMonthKey,
        totalSlots: Int,
        studentBaseMonthly: Long,
        holidayWeeks: Set<Int>,
        exemption: MatrixExemptionEntity?,
        directPaid: Long,
        carryOverSurplus: Long
    ): MonthMatrixState {
        val isExempted = exemption != null
        val activeSlotIndices = (1..totalSlots).filter { it !in holidayWeeks }
        val activeCount = activeSlotIndices.size

        val effectiveTarget = when {
            isExempted || activeCount == 0 -> 0L
            activeCount == totalSlots -> studentBaseMonthly
            else -> (studentBaseMonthly * activeCount.toLong()) / totalSlots.toLong()
        }

        // Compute per-slot targets cleanly so sum(active slots) == effectiveTarget
        val slotTargets = LongArray(totalSlots) { 0L }
        if (!isExempted && activeCount > 0) {
            val baseSlot = effectiveTarget / activeCount.toLong()
            var remainder = effectiveTarget % activeCount.toLong()
            for (slotNum in activeSlotIndices) {
                val extra = if (remainder > 0L) {
                    remainder--
                    1L
                } else {
                    0L
                }
                slotTargets[slotNum - 1] = baseSlot + extra
            }
        }

        val available = directPaid + carryOverSurplus
        val applied = available.coerceAtMost(effectiveTarget)

        var cumPrevTarget = 0L
        val details = (1..totalSlots).map { weekNum ->
            val isHoliday = weekNum in holidayWeeks
            val weekTarget = slotTargets[weekNum - 1]
            when {
                isHoliday -> WeekCellDetail(
                    weekNumber = weekNum,
                    status = WeekCellStatus.HOLIDAY,
                    paidAmount = 0L,
                    targetAmount = 0L,
                    isHoliday = true
                )
                isExempted -> WeekCellDetail(
                    weekNumber = weekNum,
                    status = WeekCellStatus.EXEMPTED,
                    paidAmount = 0L,
                    targetAmount = 0L,
                    isExempted = true
                )
                else -> {
                    val paidForWeek = (applied - cumPrevTarget).coerceIn(0L, weekTarget)
                    val directForWeek = (directPaid - cumPrevTarget).coerceIn(0L, weekTarget)
                    cumPrevTarget += weekTarget
                    val cellStatus = when {
                        weekTarget > 0L && paidForWeek >= weekTarget -> {
                            if (directForWeek >= weekTarget) WeekCellStatus.PAID
                            else WeekCellStatus.COVERED_BY_ADVANCE
                        }
                        paidForWeek > 0L -> WeekCellStatus.PARTIAL
                        else -> WeekCellStatus.UNPAID
                    }
                    WeekCellDetail(
                        weekNumber = weekNum,
                        status = cellStatus,
                        paidAmount = paidForWeek,
                        targetAmount = weekTarget
                    )
                }
            }
        }

        val statuses = details.map { it.status }
        val paidWeeks = details.count {
            it.status == WeekCellStatus.PAID || it.status == WeekCellStatus.COVERED_BY_ADVANCE
        }

        return MonthMatrixState(
            yearMonth = ym,
            monthLabel = ym.formatLong(idLocale),
            shortLabel = ym.formatShort(idLocale),
            paidInMonthDirectly = directPaid,
            effectiveAppliedAmount = applied,
            targetAmount = effectiveTarget,
            weekStatuses = statuses,
            paidWeeksCount = paidWeeks,
            weekDetails = details,
            isExempted = isExempted,
            exemptionReason = exemption?.reason.orEmpty(),
            activeWeeksCount = if (isExempted) 0 else activeCount,
            totalWeeksCount = totalSlots,
            baseMonthlyTarget = studentBaseMonthly
        )
    }

    fun nextPayableWeekForRow(row: MemberDuesMatrixRow): WeekCellDetail? {
        return row.activeMonth.weekDetails.firstOrNull {
            it.status == WeekCellStatus.PARTIAL || it.status == WeekCellStatus.UNPAID
        }
    }

    /**
     * Full remaining payment amount for swipe-to-pay:
     * settles the entire remaining balance for the student in activeMonth (or next week in next month if active month is already complete).
     */
    fun calculateSwipePayFullRemainingAmount(row: MemberDuesMatrixRow): Pair<YearMonthKey, Long> {
        val rem = row.activeMonth.remainingAmount
        return if (rem > 0L) {
            row.activeMonth.yearMonth to rem
        } else {
            val nextMonth = row.activeMonth.yearMonth.plusMonths(1)
            nextMonth to row.effectiveWeeklyUnit
        }
    }

    private fun buildMonthRange(start: YearMonthKey, end: YearMonthKey): List<YearMonthKey> {
        if (start > end) return listOf(end)
        val result = mutableListOf<YearMonthKey>()
        var current = start
        while (current <= end) {
            result.add(current)
            current = current.plusMonths(1)
        }
        return result
    }
}
