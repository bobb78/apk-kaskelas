package com.example.reminder

import com.example.data.TransactionEntity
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
            val targetDay = when (weekNumber.coerceIn(1, 4)) {
                1 -> 3
                2 -> 10
                3 -> 17
                else -> 24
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
    COVERED_BY_ADVANCE
}

enum class CrossMonthAccountStatus {
    SETTLED,
    ARREARS,
    ADVANCE
}

data class MonthMatrixState(
    val yearMonth: YearMonthKey,
    val monthLabel: String,
    val shortLabel: String,
    val paidInMonthDirectly: Long,
    val effectiveAppliedAmount: Long,
    val targetAmount: Long,
    val weekStatuses: List<WeekCellStatus>, // size 4 (Minggu 1..4)
    val paidWeeksCount: Int
)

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
    val advanceWeeks: Int
)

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
    val totalAdvanceAmount: Long
)

object DuesMatrixCalculator {

    private val idLocale: Locale = Locale.forLanguageTag("id-ID")

    fun calculate(
        roster: List<String>,
        transactions: List<TransactionEntity>,
        monthlyTargetAmount: Long,
        activeMonth: YearMonthKey,
        referenceCurrentMonth: YearMonthKey = YearMonthKey.fromMillis(System.currentTimeMillis()),
        explicitStartMonth: YearMonthKey? = null
    ): CrossMonthDuesSummary {
        val safeMonthly = monthlyTargetAmount.coerceAtLeast(1_000L)
        val weeklyAmount = (safeMonthly / 4L).coerceAtLeast(250L)

        val cleanedRoster = roster
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(idLocale) }

        val incomeTxs = transactions.filter { it.isIncome && it.personName.isNotBlank() }
        val earliestTxMonth = incomeTxs
            .minOfOrNull { it.dateMillis }
            ?.let { YearMonthKey.fromMillis(it) }

        val rawStart = explicitStartMonth ?: earliestTxMonth ?: activeMonth
        val startMonth = if (rawStart > activeMonth && rawStart > referenceCurrentMonth) {
            minOf(activeMonth, referenceCurrentMonth)
        } else {
            // Cap window at 12 months back to keep calculations bounded and focused on school year
            val twelveBack = maxOf(activeMonth, referenceCurrentMonth).plusMonths(-11)
            maxOf(rawStart, twelveBack)
        }

        val timelineEnd = maxOf(activeMonth, referenceCurrentMonth)
        val timelineMonths = buildMonthRange(startMonth, timelineEnd)

        val rows = cleanedRoster.map { studentName ->
            val studentKey = studentName.lowercase(idLocale)
            val studentTxs = incomeTxs.filter { it.personName.trim().lowercase(idLocale) == studentKey }
            val paidByMonth = studentTxs
                .groupBy { YearMonthKey.fromMillis(it.dateMillis) }
                .mapValues { (_, list) -> list.sumOf { it.amount } }

            var carryOverSurplus = 0L
            val monthStates = mutableMapOf<YearMonthKey, MonthMatrixState>()

            for (ym in timelineMonths) {
                val directPaid = paidByMonth[ym] ?: 0L
                val availableForMonth = directPaid + carryOverSurplus
                val applied = availableForMonth.coerceAtMost(safeMonthly)
                val overflowAfterMonth = (availableForMonth - safeMonthly).coerceAtLeast(0L)

                val weekStatuses = (1..4).map { weekIdx ->
                    val weekThreshold = weeklyAmount * weekIdx
                    val prevThreshold = weeklyAmount * (weekIdx - 1)
                    val directBeforeWeek = (directPaid - prevThreshold).coerceAtLeast(0L)
                    when {
                        applied >= weekThreshold -> {
                            if (directPaid >= weekThreshold) WeekCellStatus.PAID
                            else WeekCellStatus.COVERED_BY_ADVANCE
                        }
                        applied > prevThreshold -> WeekCellStatus.PARTIAL
                        else -> WeekCellStatus.UNPAID
                    }
                }
                val paidWeeks = weekStatuses.count {
                    it == WeekCellStatus.PAID || it == WeekCellStatus.COVERED_BY_ADVANCE
                }

                monthStates[ym] = MonthMatrixState(
                    yearMonth = ym,
                    monthLabel = ym.formatLong(idLocale),
                    shortLabel = ym.formatShort(idLocale),
                    paidInMonthDirectly = directPaid,
                    effectiveAppliedAmount = applied,
                    targetAmount = safeMonthly,
                    weekStatuses = weekStatuses,
                    paidWeeksCount = paidWeeks
                )
                carryOverSurplus = overflowAfterMonth
            }

            // Include any payments recorded for future months beyond timelineEnd
            val futurePaidBeyondTimeline = paidByMonth
                .filterKeys { it > timelineEnd }
                .values
                .sum()

            val evalRefMonth = maxOf(activeMonth, referenceCurrentMonth)
            val elapsedMonths = (evalRefMonth.monthIndex - startMonth.monthIndex + 1).coerceAtLeast(1)
            val expectedTotal = elapsedMonths * safeMonthly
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
                ((arrearsAmt + weeklyAmount - 1L) / weeklyAmount).toInt()
            } else 0
            val advanceWks = if (advanceAmt > 0L) {
                (advanceAmt / weeklyAmount).toInt()
            } else 0

            val recent3Months = (-2..0).map { offset ->
                val targetYm = activeMonth.plusMonths(offset)
                monthStates[targetYm] ?: MonthMatrixState(
                    yearMonth = targetYm,
                    monthLabel = targetYm.formatLong(idLocale),
                    shortLabel = targetYm.formatShort(idLocale),
                    paidInMonthDirectly = paidByMonth[targetYm] ?: 0L,
                    effectiveAppliedAmount = (paidByMonth[targetYm] ?: 0L).coerceAtMost(safeMonthly),
                    targetAmount = safeMonthly,
                    weekStatuses = List(4) { WeekCellStatus.UNPAID },
                    paidWeeksCount = 0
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
                advanceWeeks = advanceWks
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
            totalAdvanceAmount = rows.sumOf { it.advanceAmount }
        )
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
