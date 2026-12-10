package com.example.data

import com.example.reminder.YearMonthKey
import com.example.ui.CategoryStat
import com.example.ui.FilterType
import com.example.ui.KasSummary
import com.example.ui.KasViewModel.PaidPayerSummary
import com.example.ui.MonthlyTrendPoint
import com.example.ui.ReportAnalyticsData
import com.example.ui.TimeTrendPoint
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Satu-satunya sumber kebenaran perhitungan domain keuangan Kas Kelas.
 * Semua jalur (Beranda, Riwayat, Laporan, Grafik, PDF, Poster PNG, HTML, CSV/XLSX, Widget,
 * Opname, Tutup Tahun Ajaran, dan Preview Backup) wajib melewati fungsi di sini.
 *
 * Seluruh nominal uang menggunakan [Long] murni tanpa aritmetika [Double].
 */
object KasDomainCalculator {

    private val idLocale: Locale = Locale.forLanguageTag("id-ID")

    fun filterTransactions(
        transactions: List<TransactionEntity>,
        kelasIdFilter: Long? = null,
        startMillis: Long? = null,
        endMillis: Long? = null,
        includeDeleted: Boolean = false
    ): List<TransactionEntity> {
        return transactions.filter { tx ->
            if (!includeDeleted && tx.isDeleted) return@filter false
            if (kelasIdFilter != null && tx.kelasId != kelasIdFilter) return@filter false
            if (startMillis != null && tx.dateMillis < startMillis) return@filter false
            if (endMillis != null && tx.dateMillis > endMillis) return@filter false
            true
        }
    }

    fun computeSummary(
        transactions: List<TransactionEntity>,
        openingSaldo: Long = 0L,
        kelasIdFilter: Long? = null,
        startMillis: Long? = null,
        endMillis: Long? = null,
        includeDeleted: Boolean = false
    ): KasSummary {
        var income = 0L
        var expense = 0L
        var count = 0
        for (tx in transactions) {
            if (!includeDeleted && tx.isDeleted) continue
            if (kelasIdFilter != null && tx.kelasId != kelasIdFilter) continue
            if (startMillis != null && tx.dateMillis < startMillis) continue
            if (endMillis != null && tx.dateMillis > endMillis) continue
            if (tx.isIncome) {
                income += tx.amount
            } else {
                expense += tx.amount
            }
            count++
        }
        return KasSummary(
            totalIncome = income,
            totalExpense = expense,
            balance = openingSaldo + income - expense,
            totalCount = count
        )
    }

    fun computeMultiClassSummary(
        transactions: List<TransactionEntity>,
        classes: List<KelasEntity>,
        includeDeleted: Boolean = false
    ): KasSummary {
        var openingSum = 0L
        for (cls in classes) {
            openingSum += cls.saldoAwal
        }
        return computeSummary(
            transactions = transactions,
            openingSaldo = openingSum,
            kelasIdFilter = null,
            includeDeleted = includeDeleted
        )
    }

    fun computeMonthlyPeriodSaldo(
        transactions: List<TransactionEntity>,
        ym: YearMonthKey,
        openingSaldo: Long = 0L,
        kelasIdFilter: Long? = null,
        locale: Locale = idLocale
    ): MonthlyPeriodSaldo {
        val monthStart = monthStartMillis(ym)
        val monthEnd = monthEndMillis(ym)

        val preMonth = computeSummary(
            transactions = transactions,
            openingSaldo = openingSaldo,
            kelasIdFilter = kelasIdFilter,
            endMillis = monthStart - 1L
        )
        val inMonth = computeSummary(
            transactions = transactions,
            openingSaldo = 0L,
            kelasIdFilter = kelasIdFilter,
            startMillis = monthStart,
            endMillis = monthEnd
        )

        return MonthlyPeriodSaldo(
            monthLabel = ym.formatLong(locale),
            openingBalance = preMonth.balance,
            monthIncome = inMonth.totalIncome,
            monthExpense = inMonth.totalExpense,
            closingBalance = preMonth.balance + inMonth.totalIncome - inMonth.totalExpense
        )
    }

    fun computeMonthTotals(
        transactions: List<TransactionEntity>,
        ym: YearMonthKey,
        kelasIdFilter: Long? = null
    ): KasSummary {
        return computeSummary(
            transactions = transactions,
            openingSaldo = 0L,
            kelasIdFilter = kelasIdFilter,
            startMillis = monthStartMillis(ym),
            endMillis = monthEndMillis(ym)
        )
    }

    fun computeCategoryStats(
        transactions: List<TransactionEntity>,
        filterType: FilterType = FilterType.ALL,
        kelasIdFilter: Long? = null,
        startMillis: Long? = null,
        endMillis: Long? = null
    ): List<CategoryStat> {
        val scoped = filterTransactions(
            transactions = transactions,
            kelasIdFilter = kelasIdFilter,
            startMillis = startMillis,
            endMillis = endMillis
        )
        val targetList = when (filterType) {
            FilterType.ALL -> scoped
            FilterType.INCOME -> scoped.filter { it.isIncome }
            FilterType.EXPENSE -> scoped.filter { !it.isIncome }
        }
        var totalForFilter = 0L
        for (tx in targetList) {
            totalForFilter += tx.amount
        }

        val grouped = targetList.groupBy { KasCategory.fromString(it.category).name }
        return grouped.map { (catName, items) ->
            var sum = 0L
            for (tx in items) sum += tx.amount
            val pct = if (totalForFilter > 0L) sum.toFloat() / totalForFilter.toFloat() else 0f
            val catEnum = KasCategory.fromString(catName)
            CategoryStat(
                categoryName = catName,
                displayName = catEnum.displayName,
                totalAmount = sum,
                percentage = pct,
                isIncome = items.firstOrNull()?.isIncome ?: true,
                count = items.size
            )
        }.sortedByDescending { it.totalAmount }
    }

    fun computeAnalytics(
        transactions: List<TransactionEntity>,
        openingSaldo: Long = 0L,
        kelasIdFilter: Long? = null,
        startMillis: Long? = null,
        endMillis: Long? = null
    ): ReportAnalyticsData {
        val scoped = filterTransactions(
            transactions = transactions,
            kelasIdFilter = kelasIdFilter,
            startMillis = startMillis,
            endMillis = endMillis
        )
        if (scoped.isEmpty()) return ReportAnalyticsData()

        val summary = computeSummary(
            transactions = scoped,
            openingSaldo = openingSaldo,
            kelasIdFilter = kelasIdFilter,
            startMillis = startMillis,
            endMillis = endMillis
        )

        val incomeStats = computeCategoryStats(scoped, FilterType.INCOME)
        val expenseStats = computeCategoryStats(scoped, FilterType.EXPENSE)

        val sortedAsc = scoped.sortedBy { it.dateMillis }
        val sdf = SimpleDateFormat("dd MMM", idLocale)
        val cal = Calendar.getInstance()
        val dayGrouped = LinkedHashMap<Long, MutableList<TransactionEntity>>()
        for (tx in sortedAsc) {
            cal.timeInMillis = tx.dateMillis
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val dayStart = cal.timeInMillis
            dayGrouped.getOrPut(dayStart) { mutableListOf() }.add(tx)
        }

        var runningBalance = openingSaldo
        val trendPoints = dayGrouped.map { (dayMillis, dayTxs) ->
            val daySum = computeSummary(dayTxs, openingSaldo = 0L)
            runningBalance += (daySum.totalIncome - daySum.totalExpense)
            TimeTrendPoint(
                label = sdf.format(Date(dayMillis)),
                income = daySum.totalIncome,
                expense = daySum.totalExpense,
                balance = runningBalance,
                timestamp = dayMillis
            )
        }

        val monthlyTrends = computeMonthlyTrends(sortedAsc, openingSaldo = openingSaldo)
        var amountSum = 0L
        for (tx in scoped) amountSum += tx.amount
        val avgAmount = amountSum / scoped.size.toLong()
        val savingsRate = if (summary.totalIncome > 0L) {
            ((summary.totalIncome - summary.totalExpense).toFloat() / summary.totalIncome.toFloat()).coerceAtLeast(0f)
        } else {
            0f
        }

        return ReportAnalyticsData(
            trendPoints = trendPoints,
            monthlyTrendPoints = monthlyTrends,
            incomeCategoryStats = incomeStats,
            expenseCategoryStats = expenseStats,
            highestExpenseCategory = expenseStats.firstOrNull(),
            highestIncomeCategory = incomeStats.firstOrNull(),
            averageTransactionAmount = avgAmount,
            totalSavingsRate = savingsRate
        )
    }

    fun computeMonthlyTrends(
        transactions: List<TransactionEntity>,
        openingSaldo: Long = 0L,
        kelasIdFilter: Long? = null
    ): List<MonthlyTrendPoint> {
        val scoped = filterTransactions(transactions, kelasIdFilter = kelasIdFilter)
        if (scoped.isEmpty()) return emptyList()

        val sortedAsc = scoped.sortedBy { it.dateMillis }
        val keyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val shortFmt = SimpleDateFormat("MMM ''yy", idLocale)
        val fullFmt = SimpleDateFormat("MMMM yyyy", idLocale)
        val cal = Calendar.getInstance()

        val monthGrouped = LinkedHashMap<Long, MutableList<TransactionEntity>>()
        for (tx in sortedAsc) {
            cal.timeInMillis = tx.dateMillis
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val mStart = cal.timeInMillis
            monthGrouped.getOrPut(mStart) { mutableListOf() }.add(tx)
        }

        var cumulativeBalance = openingSaldo
        return monthGrouped.entries.sortedBy { it.key }.map { (monthStartMillis, monthTxs) ->
            val monthDate = Date(monthStartMillis)
            val monthSum = computeSummary(monthTxs, openingSaldo = 0L)
            val net = monthSum.totalIncome - monthSum.totalExpense
            cumulativeBalance += net
            MonthlyTrendPoint(
                monthKey = keyFmt.format(monthDate),
                label = shortFmt.format(monthDate),
                fullLabel = fullFmt.format(monthDate),
                income = monthSum.totalIncome,
                expense = monthSum.totalExpense,
                netChange = net,
                endingBalance = cumulativeBalance,
                transactionCount = monthTxs.size,
                timestamp = monthStartMillis
            )
        }
    }

    fun computePaidPayers(
        transactions: List<TransactionEntity>,
        kelasIdFilter: Long? = null,
        startMillis: Long? = null,
        endMillis: Long? = null
    ): List<PaidPayerSummary> {
        val scoped = filterTransactions(
            transactions = transactions,
            kelasIdFilter = kelasIdFilter,
            startMillis = startMillis,
            endMillis = endMillis
        )
        return scoped
            .filter { it.isIncome && it.personName.isNotBlank() }
            .groupBy { it.personName.trim().lowercase(idLocale) }
            .values
            .map { txs ->
                var paidSum = 0L
                for (t in txs) paidSum += t.amount
                PaidPayerSummary(
                    name = txs.first().personName.trim(),
                    totalPaid = paidSum,
                    paymentCount = txs.size
                )
            }
            .sortedBy { it.name.lowercase(idLocale) }
    }

    fun monthStartMillis(ym: YearMonthKey): Long {
        return Calendar.getInstance().apply {
            clear()
            set(ym.year, ym.month, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun monthEndMillis(ym: YearMonthKey): Long {
        return Calendar.getInstance().apply {
            clear()
            set(ym.year, ym.month, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }
}
