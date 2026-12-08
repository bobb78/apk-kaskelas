package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.backup.BackupErrorType
import com.example.backup.BackupInspectOutcome
import com.example.backup.BackupManifest
import com.example.backup.BackupUiState
import com.example.backup.DriveAuthExpiredException
import com.example.backup.DriveBackupManager
import com.example.backup.DriveBackupSettings
import com.example.backup.InspectedBackupData
import com.example.backup.KasZipBackupEngine
import com.example.backup.RestoreMode
import com.example.data.AuditAction
import com.example.data.AuditLogEntity
import com.example.data.BookLockEntity
import com.example.data.CashOpnameDenominations
import com.example.data.CashOpnameEntity
import com.example.data.GoalContributionEntity
import com.example.data.GoalEntity
import com.example.data.KasCategory
import com.example.data.KasDatabase
import com.example.data.KasRepository
import com.example.data.MatrixExemptionEntity
import com.example.data.MatrixHolidayEntity
import com.example.data.MemberContactEntity
import com.example.data.MemberDuesOverrideEntity
import com.example.data.MonthlyPeriodSaldo
import com.example.data.PdfSignatureData
import com.example.data.RepoActionResult
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.data.formatRupiah
import com.example.reminder.CrossMonthDuesSummary
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.KasReminderManager
import com.example.reminder.KasReminderScheduler
import com.example.reminder.MemberDuesMatrixRow
import com.example.reminder.ReminderSettings
import com.example.reminder.UnpaidSummary
import com.example.reminder.YearMonthKey
import com.example.widget.KasWidgetUpdater
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class FilterType(val label: String) {
    ALL("Semua"),
    INCOME("Pemasukan"),
    EXPENSE("Pengeluaran")
}

data class KasSummary(
    val totalIncome: Long = 0L,
    val totalExpense: Long = 0L,
    val balance: Long = 0L,
    val totalCount: Int = 0
)

data class CategoryStat(
    val categoryName: String,
    val displayName: String,
    val totalAmount: Long,
    val percentage: Float,
    val isIncome: Boolean,
    val count: Int
)

data class TimeTrendPoint(
    val label: String,
    val income: Long,
    val expense: Long,
    val balance: Long,
    val timestamp: Long
)

data class MonthlyTrendPoint(
    val monthKey: String,
    val label: String,
    val fullLabel: String,
    val income: Long,
    val expense: Long,
    val netChange: Long,
    val endingBalance: Long,
    val transactionCount: Int,
    val timestamp: Long
)

data class ReportAnalyticsData(
    val trendPoints: List<TimeTrendPoint> = emptyList(),
    val monthlyTrendPoints: List<MonthlyTrendPoint> = emptyList(),
    val incomeCategoryStats: List<CategoryStat> = emptyList(),
    val expenseCategoryStats: List<CategoryStat> = emptyList(),
    val highestExpenseCategory: CategoryStat? = null,
    val highestIncomeCategory: CategoryStat? = null,
    val averageTransactionAmount: Long = 0L,
    val totalSavingsRate: Float = 0f
)

class KasViewModel(application: Application) : AndroidViewModel(application) {

    private val idLocale = Locale.forLanguageTag("id-ID")
    private val repository: KasRepository
    val allTransactions: StateFlow<List<TransactionEntity>>

    val searchQuery = MutableStateFlow("")
    val selectedFilterType = MutableStateFlow(FilterType.ALL)
    val selectedCategoryFilter = MutableStateFlow<String?>(null)

    // Summary calculation derived from all transactions
    val summary: StateFlow<KasSummary>

    // Filtered transaction list for display
    val filteredTransactions: StateFlow<List<TransactionEntity>>

    // Category breakdown statistics
    val categoryStats: StateFlow<List<CategoryStat>>

    // Rich analytics & trends
    val analyticsData: StateFlow<ReportAnalyticsData>

    // Student roster & monthly reminder states
    private val _studentRoster = MutableStateFlow(KasReminderManager.getStudentRoster(application))
    val studentRoster: StateFlow<List<String>> = _studentRoster

    private val _reminderSettings = MutableStateFlow(KasReminderManager.getSettings(application))
    val reminderSettings: StateFlow<ReminderSettings> = _reminderSettings

    private val themePrefs = application.getSharedPreferences("kas_theme_prefs", Context.MODE_PRIVATE)
    private val _isDarkTheme = MutableStateFlow(themePrefs.getBoolean("is_dark_theme", false))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme

    private val _driveBackupSettings = MutableStateFlow(DriveBackupManager.getSettings(application))
    val driveBackupSettings: StateFlow<DriveBackupSettings> = _driveBackupSettings

    private val _backupUiState = MutableStateFlow(
        BackupUiState(localBackupsList = KasZipBackupEngine.listLocalBackups(application))
    )
    val backupUiState: StateFlow<BackupUiState> = _backupUiState

    val unpaidSummary: StateFlow<UnpaidSummary>

    // Cross-month weekly dues matrix
    private val _selectedMatrixMonth = MutableStateFlow(YearMonthKey.fromMillis(System.currentTimeMillis()))
    val selectedMatrixMonth: StateFlow<YearMonthKey> = _selectedMatrixMonth
    val crossMonthDuesSummary: StateFlow<CrossMonthDuesSummary>

    // Savings Goals / Target Dana (separate from daily cash)
    val allGoals: StateFlow<List<GoalEntity>>
    val allGoalContributions: StateFlow<List<GoalContributionEntity>>
    val totalGoalsCollected: StateFlow<Long>

    // v2.3.0 Audit, Trash, Opname, Tutup Buku, & Matriks Fleksibel
    val auditLogs: StateFlow<List<AuditLogEntity>>
    val trashedTransactions: StateFlow<List<TransactionEntity>>
    val cashOpnames: StateFlow<List<CashOpnameEntity>>
    val bookLockState: StateFlow<BookLockEntity?>
    val matrixHolidays: StateFlow<List<MatrixHolidayEntity>>
    val matrixExemptions: StateFlow<List<MatrixExemptionEntity>>
    val memberOverrides: StateFlow<List<MemberDuesOverrideEntity>>
    val memberContacts: StateFlow<List<MemberContactEntity>>

    private val _selectedReportMonth = MutableStateFlow(YearMonthKey.fromMillis(System.currentTimeMillis()))
    val selectedReportMonth: StateFlow<YearMonthKey> = _selectedReportMonth
    val monthlyPeriodSaldo: StateFlow<MonthlyPeriodSaldo>

    private val _actionMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val actionMessage: SharedFlow<String> = _actionMessage.asSharedFlow()

    // Undo delete cache
    private val _lastDeletedTransaction = MutableStateFlow<TransactionEntity?>(null)

    // PDF Digital Signatures (seeded with persisted treasurer/president labels)
    private val _pdfSignatures = MutableStateFlow(
        PdfSignatureData(
            treasurerName = _reminderSettings.value.treasurerNameLabel,
            presidentName = _reminderSettings.value.presidentNameLabel
        )
    )
    val pdfSignatures: StateFlow<PdfSignatureData> = _pdfSignatures

    init {
        val database = KasDatabase.getDatabase(application, viewModelScope)
        repository = KasRepository.fromDatabase(application, database)

        allTransactions = repository.allTransactions.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        trashedTransactions = repository.trashedTransactions.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        auditLogs = repository.allAuditLogs.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        cashOpnames = repository.allCashOpnames.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        bookLockState = repository.bookLockState.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

        matrixHolidays = repository.matrixHolidays.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        matrixExemptions = repository.matrixExemptions.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        memberOverrides = repository.memberOverrides.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        memberContacts = repository.allMemberContacts.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        allGoals = repository.allGoals.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        allGoalContributions = repository.allGoalContributions.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        totalGoalsCollected = allGoals.combine(MutableStateFlow(Unit)) { list, _ ->
            list.sumOf { it.currentAmount }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0L
        )

        unpaidSummary = combine(_studentRoster, allTransactions) { roster, txList ->
            KasReminderManager.computeUnpaidMembersForMonth(roster = roster, transactions = txList)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = KasReminderManager.computeUnpaidMembersForMonth(
                roster = _studentRoster.value,
                transactions = emptyList()
            )
        )

        val matrixConfigFlow = combine(matrixHolidays, matrixExemptions, memberOverrides) { holidays, exemptions, overrides ->
            Triple(holidays, exemptions, overrides)
        }

        crossMonthDuesSummary = combine(
            _studentRoster,
            allTransactions,
            _reminderSettings,
            _selectedMatrixMonth,
            matrixConfigFlow
        ) { roster, txList, settings, activeMonth, matrixConfig ->
            DuesMatrixCalculator.calculate(
                roster = roster,
                transactions = txList,
                monthlyTargetAmount = settings.monthlyTargetAmount,
                activeMonth = activeMonth,
                showWeek5 = settings.showWeek5,
                holidays = matrixConfig.first,
                exemptions = matrixConfig.second,
                overrides = matrixConfig.third
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DuesMatrixCalculator.calculate(
                roster = _studentRoster.value,
                transactions = emptyList(),
                monthlyTargetAmount = _reminderSettings.value.monthlyTargetAmount,
                activeMonth = _selectedMatrixMonth.value,
                showWeek5 = _reminderSettings.value.showWeek5
            )
        )

        monthlyPeriodSaldo = combine(allTransactions, _selectedReportMonth) { txList, ym ->
            computeMonthlyPeriodSaldo(txList, ym)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = computeMonthlyPeriodSaldo(emptyList(), _selectedReportMonth.value)
        )

        summary = allTransactions.combine(MutableStateFlow(Unit)) { txList, _ ->
            computeSummaryFor(txList)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = KasSummary()
        )

        filteredTransactions = combine(
            allTransactions,
            searchQuery,
            selectedFilterType,
            selectedCategoryFilter
        ) { list, query, filterType, categoryFilter ->
            list.filter { tx ->
                val resolvedCategory = KasCategory.fromString(tx.category)
                val matchesQuery = if (query.isBlank()) true else {
                    tx.title.contains(query, ignoreCase = true) ||
                        tx.personName.contains(query, ignoreCase = true) ||
                        tx.category.contains(query, ignoreCase = true) ||
                        resolvedCategory.displayName.contains(query, ignoreCase = true) ||
                        tx.notes.contains(query, ignoreCase = true)
                }

                val matchesType = when (filterType) {
                    FilterType.ALL -> true
                    FilterType.INCOME -> tx.isIncome
                    FilterType.EXPENSE -> !tx.isIncome
                }

                val matchesCategory = if (categoryFilter == null) true else {
                    resolvedCategory.name.equals(categoryFilter, ignoreCase = true) ||
                        tx.category.equals(categoryFilter, ignoreCase = true)
                }

                matchesQuery && matchesType && matchesCategory
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        categoryStats = allTransactions.combine(selectedFilterType) { txList, filterType ->
            val targetList = when (filterType) {
                FilterType.ALL -> txList
                FilterType.INCOME -> txList.filter { it.isIncome }
                FilterType.EXPENSE -> txList.filter { !it.isIncome }
            }

            val totalForFilter = targetList.sumOf { it.amount }
            val grouped = targetList.groupBy { KasCategory.fromString(it.category).name }

            grouped.map { (catName, items) ->
                val sum = items.sumOf { it.amount }
                val pct = if (totalForFilter > 0) (sum.toFloat() / totalForFilter) else 0f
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
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        analyticsData = allTransactions.combine(summary) { txList, sum ->
            computeAnalytics(txList, sum)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ReportAnalyticsData()
        )
    }

    internal fun computeAnalytics(txList: List<TransactionEntity>, sum: KasSummary): ReportAnalyticsData {
        if (txList.isEmpty()) {
            return ReportAnalyticsData()
        }

        // 1. Category stats for income and expense (normalized via KasCategory)
        val incomeList = txList.filter { it.isIncome }
        val expenseList = txList.filter { !it.isIncome }

        val totalIncome = sum.totalIncome
        val totalExpense = sum.totalExpense

        val incomeStats = incomeList.groupBy { KasCategory.fromString(it.category).name }.map { (cat, items) ->
            val amt = items.sumOf { it.amount }
            val pct = if (totalIncome > 0) amt.toFloat() / totalIncome else 0f
            CategoryStat(
                categoryName = cat,
                displayName = KasCategory.fromString(cat).displayName,
                totalAmount = amt,
                percentage = pct,
                isIncome = true,
                count = items.size
            )
        }.sortedByDescending { it.totalAmount }

        val expenseStats = expenseList.groupBy { KasCategory.fromString(it.category).name }.map { (cat, items) ->
            val amt = items.sumOf { it.amount }
            val pct = if (totalExpense > 0) amt.toFloat() / totalExpense else 0f
            CategoryStat(
                categoryName = cat,
                displayName = KasCategory.fromString(cat).displayName,
                totalAmount = amt,
                percentage = pct,
                isIncome = false,
                count = items.size
            )
        }.sortedByDescending { it.totalAmount }

        // 2. Daily trend points chronologically
        val sortedAsc = txList.sortedBy { it.dateMillis }
        val sdf = SimpleDateFormat("dd MMM", idLocale)
        val dayGrouped = sortedAsc.groupBy { tx ->
            val cal = Calendar.getInstance().apply { timeInMillis = tx.dateMillis }
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        }

        var runningBalance = 0L
        val trendPoints = dayGrouped.map { (dayMillis, dayTxs) ->
            val dayIncome = dayTxs.filter { it.isIncome }.sumOf { it.amount }
            val dayExpense = dayTxs.filter { !it.isIncome }.sumOf { it.amount }
            runningBalance += (dayIncome - dayExpense)
            TimeTrendPoint(
                label = sdf.format(Date(dayMillis)),
                income = dayIncome,
                expense = dayExpense,
                balance = runningBalance,
                timestamp = dayMillis
            )
        }

        // 3. Monthly balance trend points chronologically
        val monthlyTrendPoints = computeMonthlyTrends(sortedAsc)

        val avgAmount = if (txList.isNotEmpty()) txList.sumOf { it.amount } / txList.size else 0L
        val savingsRate = if (totalIncome > 0) ((totalIncome - totalExpense).toFloat() / totalIncome).coerceAtLeast(0f) else 0f

        return ReportAnalyticsData(
            trendPoints = trendPoints,
            monthlyTrendPoints = monthlyTrendPoints,
            incomeCategoryStats = incomeStats,
            expenseCategoryStats = expenseStats,
            highestExpenseCategory = expenseStats.firstOrNull(),
            highestIncomeCategory = incomeStats.firstOrNull(),
            averageTransactionAmount = avgAmount,
            totalSavingsRate = savingsRate
        )
    }

    internal fun computeMonthlyTrends(txList: List<TransactionEntity>): List<MonthlyTrendPoint> {
        if (txList.isEmpty()) return emptyList()

        val sortedAsc = txList.sortedBy { it.dateMillis }
        val keyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val shortFmt = SimpleDateFormat("MMM ''yy", idLocale)
        val fullFmt = SimpleDateFormat("MMMM yyyy", idLocale)

        val monthGrouped = sortedAsc.groupBy { tx ->
            val cal = Calendar.getInstance().apply {
                timeInMillis = tx.dateMillis
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            cal.timeInMillis
        }

        var cumulativeBalance = 0L
        return monthGrouped.entries.sortedBy { it.key }.map { (monthStartMillis, monthTxs) ->
            val monthDate = Date(monthStartMillis)
            val mIncome = monthTxs.filter { it.isIncome }.sumOf { it.amount }
            val mExpense = monthTxs.filter { !it.isIncome }.sumOf { it.amount }
            val net = mIncome - mExpense
            cumulativeBalance += net
            MonthlyTrendPoint(
                monthKey = keyFmt.format(monthDate),
                label = shortFmt.format(monthDate),
                fullLabel = fullFmt.format(monthDate),
                income = mIncome,
                expense = mExpense,
                netChange = net,
                endingBalance = cumulativeBalance,
                transactionCount = monthTxs.size,
                timestamp = monthStartMillis
            )
        }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setFilterType(type: FilterType) {
        selectedFilterType.value = type
        val currentCat = selectedCategoryFilter.value
        if (currentCat != null) {
            val catEnum = KasCategory.fromString(currentCat)
            val compatible = when (type) {
                FilterType.ALL -> true
                FilterType.INCOME -> catEnum.defaultType == TransactionType.PEMASUKAN || catEnum == KasCategory.PENYESUAIAN_OPNAME
                FilterType.EXPENSE -> catEnum.defaultType == TransactionType.PENGELUARAN
            }
            if (!compatible) {
                selectedCategoryFilter.value = null
            }
        }
    }

    fun setCategoryFilter(category: String?) {
        selectedCategoryFilter.value = category
    }

    fun filterByCategory(category: KasCategory?) {
        selectedCategoryFilter.value = category?.name
    }

    fun filterHistoryByCategory(
        category: KasCategory?,
        source: List<TransactionEntity> = allTransactions.value
    ): List<TransactionEntity> {
        if (category == null) return source
        return source.filter { tx ->
            KasCategory.fromString(tx.category) == category ||
                tx.category.equals(category.name, ignoreCase = true) ||
                tx.category.equals(category.displayName, ignoreCase = true)
        }
    }

    fun resetFilters() {
        searchQuery.value = ""
        selectedFilterType.value = FilterType.ALL
        selectedCategoryFilter.value = null
    }

    fun setDarkTheme(dark: Boolean) {
        _isDarkTheme.value = dark
        themePrefs.edit().putBoolean("is_dark_theme", dark).apply()
    }

    fun toggleTheme() {
        setDarkTheme(!_isDarkTheme.value)
    }

    fun addTransaction(
        type: TransactionType,
        title: String,
        amount: Long,
        category: String,
        dateMillis: Long = System.currentTimeMillis(),
        personName: String = "",
        notes: String = "",
        receiptUri: String = "",
        onInsertedTx: ((TransactionEntity) -> Unit)? = null,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val entity = TransactionEntity(
                type = type.name,
                title = title.trim(),
                amount = amount,
                category = category,
                dateMillis = dateMillis,
                personName = personName.trim(),
                notes = notes.trim(),
                receiptUri = receiptUri
            )
            when (val res = repository.insertTransactionSafely(entity)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    if (onInsertedTx != null) {
                        val inserted = repository.getById(res.data) ?: entity.copy(id = res.data)
                        onInsertedTx(inserted)
                    }
                    onResult?.invoke(true, "Transaksi berhasil dicatat!")
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun updateTransaction(
        transaction: TransactionEntity,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            when (val res = repository.updateTransactionSafely(transaction)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult?.invoke(true, "Transaksi berhasil diperbarui")
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun deleteTransaction(
        transaction: TransactionEntity,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            when (val res = repository.softDeleteTransactionSafely(transaction)) {
                is RepoActionResult.Success -> {
                    _lastDeletedTransaction.value = res.data
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult?.invoke(true, "Transaksi \"${transaction.title}\" dipindahkan ke Tong Sampah")
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun undoLastDelete(onRestored: (TransactionEntity) -> Unit = {}) {
        val toRestore = _lastDeletedTransaction.value ?: return
        _lastDeletedTransaction.value = null
        viewModelScope.launch {
            when (val res = repository.restoreFromTrashSafely(toRestore.id, fromUndo = true)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onRestored(res.data)
                }
                is RepoActionResult.BlockedByLock -> _actionMessage.tryEmit(res.message)
                is RepoActionResult.Error -> _actionMessage.tryEmit(res.message)
            }
        }
    }

    fun restoreFromTrash(txId: Long, onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            when (val res = repository.restoreFromTrashSafely(txId, fromUndo = false)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    val msg = "Transaksi \"${res.data.title}\" dipulihkan."
                    _actionMessage.tryEmit(msg)
                    onResult?.invoke(true, msg)
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun permanentlyDeleteFromTrash(txId: Long, onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            when (val res = repository.permanentlyDeleteFromTrashSafely(txId)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    val msg = "Transaksi dihapus permanen (foto nota dibersihkan)."
                    _actionMessage.tryEmit(msg)
                    onResult?.invoke(true, msg)
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    // --- Report Monthly Period & Saldo Awal / Akhir ---

    fun shiftReportMonth(deltaMonths: Int) {
        _selectedReportMonth.value = _selectedReportMonth.value.plusMonths(deltaMonths)
    }

    fun resetReportMonthToCurrent() {
        _selectedReportMonth.value = YearMonthKey.fromMillis(System.currentTimeMillis())
    }

    fun computeMonthlyPeriodSaldo(
        txList: List<TransactionEntity>,
        ym: YearMonthKey
    ): MonthlyPeriodSaldo {
        val monthStart = Calendar.getInstance().apply {
            clear()
            set(ym.year, ym.month, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monthEnd = KasRepository.monthEndMillis(ym)

        var opening = 0L
        var monthIncome = 0L
        var monthExpense = 0L
        for (tx in txList) {
            if (tx.isDeleted) continue
            when {
                tx.dateMillis < monthStart -> {
                    opening += if (tx.isIncome) tx.amount else -tx.amount
                }
                tx.dateMillis in monthStart..monthEnd -> {
                    if (tx.isIncome) monthIncome += tx.amount else monthExpense += tx.amount
                }
            }
        }
        return MonthlyPeriodSaldo(
            monthLabel = ym.formatLong(idLocale),
            openingBalance = opening,
            monthIncome = monthIncome,
            monthExpense = monthExpense,
            closingBalance = opening + monthIncome - monthExpense
        )
    }

    // --- Opname Kas & Tutup Buku ---

    fun saveCashOpname(
        countedAmount: Long,
        includeGoals: Boolean,
        denominations: CashOpnameDenominations,
        isManualTotal: Boolean,
        notes: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val cashBalance = summary.value.balance
            val goalsBalance = totalGoalsCollected.value
            val expected = cashBalance + if (includeGoals) goalsBalance else 0L
            val diff = countedAmount - expected
            val entity = CashOpnameEntity(
                opnameDateMillis = System.currentTimeMillis(),
                countedAmount = countedAmount,
                expectedAmount = expected,
                differenceAmount = diff,
                includeGoals = includeGoals,
                goalsBalanceAtTime = goalsBalance,
                cashBalanceAtTime = cashBalance,
                denominationJson = if (isManualTotal) "" else denominations.toJsonString(),
                isManualTotal = isManualTotal,
                notes = notes.trim()
            )
            when (val res = repository.saveOpnameSafely(entity)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, res.message)
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun createOpnameAdjustmentTransaction(
        differenceAmount: Long,
        notes: String,
        dateMillis: Long = System.currentTimeMillis(),
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = repository.createOpnameAdjustmentTransactionSafely(differenceAmount, dateMillis, notes)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, "Transaksi penyesuaian opname berhasil dicatat!")
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun lockBookToMonth(
        ym: YearMonthKey,
        reason: String = "Tutup buku akhir bulan ${ym.formatLong(idLocale)}",
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val monthEnd = KasRepository.monthEndMillis(ym)
            when (val res = repository.lockBookToDateSafely(monthEnd, reason)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, res.message)
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun unlockBook(reason: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            when (val res = repository.unlockBookSafely(reason)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, res.message)
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    // --- Cross-Month Dues Matrix Actions (Flexible M1-M5) ---

    fun shiftMatrixMonth(deltaMonths: Int) {
        _selectedMatrixMonth.value = _selectedMatrixMonth.value.plusMonths(deltaMonths)
    }

    fun resetMatrixMonthToCurrent() {
        _selectedMatrixMonth.value = YearMonthKey.fromMillis(System.currentTimeMillis())
    }

    fun setShowWeek5(enabled: Boolean) {
        val updated = _reminderSettings.value.copy(showWeek5 = enabled)
        updateReminderSettings(updated)
    }

    fun toggleMatrixHoliday(
        yearMonth: YearMonthKey = _selectedMatrixMonth.value,
        weekNumber: Int,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            when (val res = repository.toggleMatrixHolidaySafely(yearMonth.toStorageString(), weekNumber)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    val msg = if (res.data) {
                        "Minggu M$weekNumber (${yearMonth.formatShort(idLocale)}) ditandai Libur."
                    } else {
                        "Status Libur Minggu M$weekNumber (${yearMonth.formatShort(idLocale)}) dibatalkan."
                    }
                    onResult?.invoke(true, msg)
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun setStudentExemption(
        studentName: String,
        yearMonth: YearMonthKey = _selectedMatrixMonth.value,
        reason: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = repository.setStudentExemptionSafely(studentName, yearMonth.toStorageString(), reason)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, "$studentName dibebaskan untuk ${yearMonth.formatLong(idLocale)}.")
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun clearStudentExemption(
        studentName: String,
        yearMonth: YearMonthKey = _selectedMatrixMonth.value,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = repository.clearStudentExemptionSafely(studentName, yearMonth.toStorageString())) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, "Pembebasan $studentName untuk ${yearMonth.formatLong(idLocale)} dibatalkan.")
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun setMemberDuesOverride(
        studentName: String,
        customMonthlyAmount: Long,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = repository.setMemberDuesOverrideSafely(studentName, customMonthlyAmount)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, "Nominal iuran $studentName diubah menjadi ${formatRupiah(customMonthlyAmount)}/bln.")
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun clearMemberDuesOverride(
        studentName: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = repository.clearMemberDuesOverrideSafely(studentName)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, "Nominal iuran $studentName dikembalikan ke standar kelas.")
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun markStudentWeekPaid(
        studentName: String,
        yearMonth: YearMonthKey = _selectedMatrixMonth.value,
        weekNumber: Int,
        amount: Long? = null,
        onInsertedTx: ((TransactionEntity) -> Unit)? = null,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        val maxWeek = if (crossMonthDuesSummary.value.showWeek5) 5 else 4
        val cleanWeek = weekNumber.coerceIn(1, maxWeek)
        val row = crossMonthDuesSummary.value.rows.find {
            it.studentName.equals(studentName.trim(), ignoreCase = true)
        }
        val detail = row?.activeMonth?.weekDetails?.getOrNull(cleanWeek - 1)
        if (detail?.isHoliday == true) {
            val msg = "Minggu M$cleanWeek ditandai Libur dan tidak ditagihkan."
            _actionMessage.tryEmit(msg)
            onResult?.invoke(false, msg)
            return
        }
        if (detail?.isExempted == true) {
            val msg = "$studentName dibebaskan dari iuran pada bulan ini."
            _actionMessage.tryEmit(msg)
            onResult?.invoke(false, msg)
            return
        }
        val resolvedAmount = amount ?: (
            detail?.remainingAmount?.takeIf { it > 0L }
                ?: row?.effectiveWeeklyUnit
                ?: crossMonthDuesSummary.value.weeklyAmount
            )
        val monthShort = yearMonth.formatShort(idLocale)
        addTransaction(
            type = TransactionType.PEMASUKAN,
            title = "Iuran Mingguan M$cleanWeek ($monthShort) - $studentName",
            amount = resolvedAmount,
            category = KasCategory.IURAN_MINGGUAN.name,
            dateMillis = yearMonth.timestampForWeek(cleanWeek),
            personName = studentName.trim(),
            notes = "Dicatat dari Matriks Iuran Lintas Bulan",
            onInsertedTx = onInsertedTx,
            onResult = onResult
        )
    }

    fun swipePayNextForStudent(
        row: MemberDuesMatrixRow,
        onInsertedTx: ((TransactionEntity) -> Unit)? = null,
        onResult: ((Boolean, String) -> Unit)? = null
    ): String {
        val (targetMonth, fullRemaining) = DuesMatrixCalculator.calculateSwipePayFullRemainingAmount(row)
        val nextCell = if (targetMonth == row.activeMonth.yearMonth) {
            DuesMatrixCalculator.nextPayableWeekForRow(row)
        } else {
            null
        }
        val targetWeek = nextCell?.weekNumber ?: 1
        val targetDateMillis = targetMonth.timestampForWeek(targetWeek)
        val lockMillis = bookLockState.value?.lockDateMillis?.let { KasRepository.normalizeEndOfDayMillis(it) }
        if (lockMillis != null && targetDateMillis <= lockMillis) {
            val msg = "Periode sudah ditutup s.d. ${KasRepository.formatLockDate(lockMillis)}. " +
                "Tidak bisa mencatat iuran ${row.studentName} untuk ${targetMonth.formatLong(idLocale)}."
            _actionMessage.tryEmit(msg)
            onResult?.invoke(false, msg)
            return msg
        }

        val monthShort = targetMonth.formatShort(idLocale)
        val labelMsg = if (targetMonth == row.activeMonth.yearMonth) {
            "${row.studentName}: Sisa iuran $monthShort (${formatRupiah(fullRemaining)}) dilunasi!"
        } else {
            "${row.studentName}: Pembayaran di muka M1 $monthShort (${formatRupiah(fullRemaining)}) dicatat!"
        }
        addTransaction(
            type = TransactionType.PEMASUKAN,
            title = if (targetMonth == row.activeMonth.yearMonth) {
                "Pelunasan Iuran $monthShort - ${row.studentName}"
            } else {
                "Iuran Mingguan M1 ($monthShort) - ${row.studentName}"
            },
            amount = fullRemaining,
            category = KasCategory.IURAN_MINGGUAN.name,
            dateMillis = targetDateMillis,
            personName = row.studentName.trim(),
            notes = "Lunasi sisa via geser kanan Matriks Iuran",
            onInsertedTx = onInsertedTx,
            onResult = { ok, errOrOk ->
                onResult?.invoke(ok, if (ok) labelMsg else errOrOk)
            }
        )
        return labelMsg
    }

    // --- Savings Goals / Kantong Target Dana ---

    fun addOrUpdateGoal(
        existingGoal: GoalEntity? = null,
        title: String,
        targetAmount: Long,
        iconKey: String,
        categoryLabel: String,
        targetDateMillis: Long? = null,
        notes: String = ""
    ) {
        viewModelScope.launch {
            val cleanTitle = title.trim()
            val cleanTarget = targetAmount.coerceAtLeast(1000L)
            if (existingGoal != null) {
                repository.updateGoal(
                    existingGoal.copy(
                        title = cleanTitle,
                        targetAmount = cleanTarget,
                        iconKey = iconKey,
                        categoryLabel = categoryLabel,
                        targetDateMillis = targetDateMillis,
                        notes = notes.trim(),
                        isCompleted = existingGoal.currentAmount >= cleanTarget
                    )
                )
            } else {
                repository.insertGoal(
                    GoalEntity(
                        title = cleanTitle,
                        targetAmount = cleanTarget,
                        currentAmount = 0L,
                        iconKey = iconKey,
                        categoryLabel = categoryLabel,
                        targetDateMillis = targetDateMillis,
                        notes = notes.trim()
                    )
                )
            }
            DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
        }
    }

    fun deleteGoal(goal: GoalEntity) {
        viewModelScope.launch {
            repository.deleteGoal(goal)
            DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
        }
    }

    fun recordGoalContribution(
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean = false,
        notes: String = "",
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        if (amount <= 0L) return
        viewModelScope.launch {
            when (val res = repository.recordGoalContributionSafely(
                goalId = goalId,
                contributorName = contributorName,
                amount = amount,
                isWithdrawal = isWithdrawal,
                notes = notes
            )) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult?.invoke(true, "Setoran Target Dana tercatat.")
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    // --- PDF Digital Signature & Official Receipt Issuance (v2.4.0) ---

    fun updatePdfSignatures(signatures: PdfSignatureData, classNameLabel: String? = null) {
        _pdfSignatures.value = signatures
        val current = _reminderSettings.value
        val next = current.copy(
            treasurerNameLabel = signatures.treasurerName.trim().ifBlank { "Bendahara Kelas" },
            presidentNameLabel = signatures.presidentName.trim().ifBlank { "Ketua Kelas" },
            classNameLabel = classNameLabel?.trim()?.takeIf { it.isNotBlank() } ?: current.classNameLabel
        )
        if (next != current) {
            KasReminderManager.saveSettings(getApplication(), next)
            _reminderSettings.value = next
        }
    }

    fun issueOfficialReceipt(
        txId: Long,
        onResult: (RepoActionResult<TransactionEntity>) -> Unit
    ) {
        viewModelScope.launch {
            val res = repository.issueReceiptNumberSafely(txId)
            if (res is RepoActionResult.Success) {
                DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
            }
            onResult(res)
        }
    }

    fun saveGuardianWaContact(
        studentName: String,
        rawWaInput: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = repository.upsertMemberContactSafely(studentName, rawWaInput)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult(true, res.message)
                }
                is RepoActionResult.BlockedByLock -> onResult(false, res.message)
                is RepoActionResult.Error -> onResult(false, res.message)
            }
        }
    }

    fun markStudentBilledToday(studentName: String) {
        viewModelScope.launch {
            repository.markMemberBilledTodaySafely(studentName)
        }
    }

    fun dismissOemBatteryTip() {
        val app = getApplication<Application>()
        KasReminderManager.markOemTipShown(app)
        _reminderSettings.value = _reminderSettings.value.copy(oemTipShown = true)
    }

    fun computeSummaryFor(txList: List<TransactionEntity>): KasSummary {
        var income = 0L
        var expense = 0L
        for (tx in txList) {
            if (tx.isDeleted) continue
            if (tx.isIncome) {
                income += tx.amount
            } else {
                expense += tx.amount
            }
        }
        return KasSummary(
            totalIncome = income,
            totalExpense = expense,
            balance = income - expense,
            totalCount = txList.count { !it.isDeleted }
        )
    }

    fun getCurrentMonthTransactions(
        txList: List<TransactionEntity> = allTransactions.value,
        nowMillis: Long = System.currentTimeMillis()
    ): List<TransactionEntity> {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val targetYear = nowCal.get(Calendar.YEAR)
        val targetMonth = nowCal.get(Calendar.MONTH)
        val txCal = Calendar.getInstance()
        return txList.filter { tx ->
            if (tx.isDeleted) return@filter false
            txCal.timeInMillis = tx.dateMillis
            txCal.get(Calendar.YEAR) == targetYear && txCal.get(Calendar.MONTH) == targetMonth
        }
    }

    fun addStudentsToRoster(rawNames: String): Int {
        val entries = KasReminderManager.parseStudentNames(rawNames)
        if (entries.isEmpty()) return 0
        val current = _studentRoster.value.toMutableList()
        var added = 0
        val addedNames = mutableListOf<String>()
        for (entry in entries) {
            if (current.none { it.equals(entry, ignoreCase = true) }) {
                current.add(entry)
                addedNames.add(entry)
                added++
            }
        }
        if (added > 0) {
            KasReminderManager.saveStudentRoster(getApplication(), current)
            _studentRoster.value = KasReminderManager.getStudentRoster(getApplication())
            viewModelScope.launch {
                repository.recordConfigOrRosterAudit(
                    entityType = "ANGGOTA",
                    entityUuid = "roster_add_${System.currentTimeMillis()}",
                    action = AuditAction.BUAT,
                    summary = "Tambah $added anggota: ${addedNames.take(5).joinToString(", ")}"
                )
            }
            DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
            KasWidgetUpdater.requestUpdateAll(getApplication())
        }
        return added
    }

    fun removeStudentFromRoster(name: String) {
        val updated = _studentRoster.value.filterNot { it.equals(name, ignoreCase = true) }
        KasReminderManager.saveStudentRoster(getApplication(), updated)
        _studentRoster.value = updated
        viewModelScope.launch {
            repository.recordConfigOrRosterAudit(
                entityType = "ANGGOTA",
                entityUuid = "roster_del_${UUID.randomUUID()}",
                action = AuditAction.HAPUS,
                summary = "Hapus anggota dari daftar: $name"
            )
        }
        DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
        KasWidgetUpdater.requestUpdateAll(getApplication())
    }

    fun markStudentPaidThisMonth(
        studentName: String,
        amount: Long = _reminderSettings.value.monthlyTargetAmount,
        onInsertedTx: ((TransactionEntity) -> Unit)? = null,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        val monthLabel = SimpleDateFormat("MMMM yyyy", idLocale).format(Date())
        addTransaction(
            type = TransactionType.PEMASUKAN,
            title = "Iuran Kas $monthLabel - $studentName",
            amount = amount,
            category = KasCategory.IURAN_BULANAN.name,
            personName = studentName.trim(),
            notes = "Dicatat dari Anggota & Tagihan Kas",
            onInsertedTx = onInsertedTx,
            onResult = onResult
        )
    }

    fun updateReminderSettings(newSettings: ReminderSettings) {
        val app = getApplication<Application>()
        val prev = _reminderSettings.value
        KasReminderManager.saveSettings(app, newSettings)
        _reminderSettings.value = newSettings
        KasReminderScheduler.rescheduleAll(app)
        KasWidgetUpdater.requestUpdateAll(app)
        if (prev != newSettings) {
            viewModelScope.launch {
                repository.recordConfigOrRosterAudit(
                    entityType = "MATRIKS",
                    entityUuid = "settings_${System.currentTimeMillis()}",
                    action = AuditAction.UBAH,
                    summary = "Ubah pengaturan iuran & pengingat (target ${formatRupiah(newSettings.monthlyTargetAmount)}, minggu ke-5=${if (newSettings.showWeek5) "Aktif" else "Mati"})"
                )
            }
        }
        DriveBackupManager.scheduleDebouncedBackupOnDataChange(app)
    }

    fun generateReminderMessage(): String {
        val s = _reminderSettings.value
        return KasReminderManager.formatReminderShareMessage(
            unpaidSummary = unpaidSummary.value,
            targetAmount = s.monthlyTargetAmount,
            customNote = s.customNote
        )
    }

    fun recordQuickBatchIuran(
        amountPerStudent: Long,
        studentNames: List<String>,
        weekTitle: String,
        notes: String,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val txList = studentNames.mapIndexed { index, name ->
                TransactionEntity(
                    type = TransactionType.PEMASUKAN.name,
                    title = "$weekTitle - $name",
                    amount = amountPerStudent,
                    category = KasCategory.IURAN_MINGGUAN.name,
                    dateMillis = now + index,
                    personName = name.trim(),
                    notes = notes
                )
            }
            when (val res = repository.insertTransactionsBatchSafely(txList, "Catat Iuran Cepat")) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult?.invoke(true, "${studentNames.size} iuran siswa berhasil dicatat!")
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionMessage.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    // --- Google Drive Backup & Restore Actions ---

    fun refreshLocalBackupArchive() {
        val app = getApplication<Application>()
        _driveBackupSettings.value = DriveBackupManager.getSettings(app)
        _backupUiState.value = _backupUiState.value.copy(
            localBackupsList = KasZipBackupEngine.listLocalBackups(app)
        )
    }

    fun updateDriveBackupSettings(newSettings: DriveBackupSettings) {
        val app = getApplication<Application>()
        DriveBackupManager.saveSettings(app, newSettings)
        _driveBackupSettings.value = newSettings
        DriveBackupManager.syncWorkSchedule(app, newSettings)
    }

    fun handleGoogleDriveConnected(
        accessToken: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Memeriksa akun & backup di Google Drive...",
                needsReauth = false
            )
            val checkRes = DriveBackupManager.checkRemoteBackup(app, accessToken)
            checkRes.onSuccess { remoteMeta ->
                val refreshed = DriveBackupManager.getSettings(app)
                val updated = refreshed.copy(
                    autoBackupEnabled = true,
                    driveErrorType = BackupErrorType.NONE,
                    driveLastError = null,
                    lastBackupStatus = if (remoteMeta != null) {
                        "Terhubung • Backup ditemukan di Google Drive"
                    } else {
                        "Terhubung • Siap mencadangkan otomatis"
                    }
                )
                DriveBackupManager.saveSettings(app, updated)
                DriveBackupManager.syncWorkSchedule(app, updated)
                _driveBackupSettings.value = updated
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    remoteBackup = remoteMeta,
                    localBackupsList = KasZipBackupEngine.listLocalBackups(app),
                    needsReauth = false
                )

                val localTxCount = allTransactions.value.size
                if (remoteMeta == null && localTxCount > 0) {
                    backupToDriveWithToken(accessToken, onResult = onResult)
                } else {
                    val msg = if (remoteMeta != null) {
                        "Google Drive terhubung (${updated.connectedEmail ?: "Akun Google"}). Backup ditemukan (${remoteMeta.transactionCount ?: 0} transaksi)."
                    } else {
                        "Google Drive terhubung! Backup otomatis telah diaktifkan."
                    }
                    onResult(true, msg)
                }
            }.onFailure { err ->
                val (errType, friendlyMsg) = DriveBackupManager.classifyDriveError(app, err)
                DriveBackupManager.recordDriveError(app, errType, friendlyMsg)
                _driveBackupSettings.value = DriveBackupManager.getSettings(app)
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    needsReauth = err is DriveAuthExpiredException
                )
                onResult(false, friendlyMsg)
            }
        }
    }

    fun backupToDriveWithToken(
        accessToken: String,
        password: String? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Membuat arsip .zip (+ foto nota) & mengunggah ke Drive...",
                needsReauth = false
            )
            val result = DriveBackupManager.performBackupNow(
                context = app,
                accessToken = accessToken,
                password = password
            )
            val latestSettings = DriveBackupManager.getSettings(app)
            _driveBackupSettings.value = latestSettings
            result.onSuccess { meta ->
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    remoteBackup = meta,
                    localBackupsList = KasZipBackupEngine.listLocalBackups(app),
                    needsReauth = false
                )
                onResult(
                    true,
                    "Backup .zip berhasil! ${meta.transactionCount ?: latestSettings.lastBackedUpTransactionCount} transaksi tersimpan di Google Drive & arsip lokal."
                )
            }.onFailure { err ->
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    needsReauth = err is DriveAuthExpiredException
                )
                onResult(false, latestSettings.driveLastError ?: err.localizedMessage ?: "Gagal mencadangkan data ke Google Drive.")
            }
        }
    }

    fun checkRemoteDriveBackupWithToken(
        accessToken: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Memeriksa daftar backup di Google Drive...",
                needsReauth = false
            )
            val api = com.example.backup.OkHttpGoogleDriveApi()
            val listRes = runCatching {
                DriveBackupManager.checkRemoteBackup(app, accessToken, api).getOrThrow()
                api.listBackupFiles(accessToken)
            }
            _driveBackupSettings.value = DriveBackupManager.getSettings(app)
            listRes.onSuccess { list ->
                val latest = list.firstOrNull()
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    remoteBackup = latest,
                    remoteBackupsList = list,
                    needsReauth = false
                )
                val msg = if (latest != null) {
                    "${list.size} file backup ditemukan (terbaru: ${latest.fileName})."
                } else {
                    "Belum ada file backup Kas Kelas di akun Google Drive ini."
                }
                onResult(true, msg)
            }.onFailure { err ->
                val (errType, friendlyMsg) = DriveBackupManager.classifyDriveError(app, err)
                DriveBackupManager.recordDriveError(app, errType, friendlyMsg)
                _driveBackupSettings.value = DriveBackupManager.getSettings(app)
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    needsReauth = err is DriveAuthExpiredException
                )
                onResult(false, friendlyMsg)
            }
        }
    }

    fun downloadDriveBackupBytesForInspect(
        accessToken: String,
        fileId: String? = null,
        onResult: (Result<Pair<String, ByteArray>>) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Mengunduh & memverifikasi file backup dari Google Drive...",
                needsReauth = false
            )
            val res = DriveBackupManager.downloadBackupBytesFromDrive(
                context = app,
                accessToken = accessToken,
                fileId = fileId
            ).map { (meta, bytes) ->
                "Google Drive (${meta.fileName})" to bytes
            }
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = false,
                busyMessage = null,
                needsReauth = res.exceptionOrNull() is DriveAuthExpiredException
            )
            onResult(res)
        }
    }

    fun restoreFromDriveWithToken(
        accessToken: String,
        mode: RestoreMode,
        onResult: (Boolean, String) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Memulihkan data dari Google Drive...",
                needsReauth = false
            )
            val result = DriveBackupManager.restoreFromDrive(app, accessToken, mode)
            _driveBackupSettings.value = DriveBackupManager.getSettings(app)
            _studentRoster.value = KasReminderManager.getStudentRoster(app)
            _reminderSettings.value = KasReminderManager.getSettings(app)
            result.onSuccess { summary ->
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    localBackupsList = KasZipBackupEngine.listLocalBackups(app),
                    needsReauth = false
                )
                val goalsSuffix = if (summary.restoredGoalsCount > 0) {
                    " & ${summary.restoredGoalsCount} target dana"
                } else {
                    ""
                }
                val photoSuffix = if (summary.restoredPhotosCount > 0) {
                    ", ${summary.restoredPhotosCount} foto nota"
                } else {
                    ""
                }
                val msg = if (mode == RestoreMode.REPLACE_ALL) {
                    "Pemulihan berhasil! ${summary.restoredTransactionsCount} transaksi, ${summary.restoredRosterCount} anggota$goalsSuffix$photoSuffix dipulihkan."
                } else {
                    "Berhasil menggabungkan ${summary.restoredTransactionsCount} transaksi baru$goalsSuffix$photoSuffix (${summary.skippedDuplicateCount} duplikat dilewati)."
                }
                onResult(true, msg)
            }.onFailure { err ->
                _backupUiState.value = _backupUiState.value.copy(
                    isBusy = false,
                    busyMessage = null,
                    needsReauth = err is DriveAuthExpiredException
                )
                onResult(false, err.localizedMessage ?: "Gagal memulihkan data dari Google Drive.")
            }
        }
    }

    fun disconnectDriveAccount(onComplete: () -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            DriveBackupManager.disconnectAccount(app)
            _driveBackupSettings.value = DriveBackupManager.getSettings(app)
            _backupUiState.value = BackupUiState(
                localBackupsList = KasZipBackupEngine.listLocalBackups(app)
            )
            onComplete()
        }
    }

    fun exportLocalZipBackup(
        password: String? = null,
        onResult: (Result<Pair<ByteArray, BackupManifest>>) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = if (password.isNullOrBlank()) {
                    "Mengemas arsip backup .zip + foto nota..."
                } else {
                    "Mengenkripsi (AES-256-GCM) arsip backup .zip..."
                }
            )
            val result = DriveBackupManager.createLocalZipBackup(
                context = app,
                password = password,
                saveToArchive = true
            )
            _driveBackupSettings.value = DriveBackupManager.getSettings(app)
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = false,
                busyMessage = null,
                localBackupsList = KasZipBackupEngine.listLocalBackups(app)
            )
            onResult(result)
        }
    }

    fun inspectBackupBytes(
        rawBytes: ByteArray,
        sourceLabel: String,
        password: String? = null,
        onResult: (BackupInspectOutcome) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = if (password.isNullOrBlank()) {
                    "Memverifikasi manifest, checksum & skema backup..."
                } else {
                    "Membuka enkripsi AES-256-GCM (PBKDF2 600rb)..."
                }
            )
            val outcome = DriveBackupManager.inspectBackupBytes(
                context = app,
                rawBytes = rawBytes,
                sourceLabel = sourceLabel,
                password = password
            )
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = false,
                busyMessage = null
            )
            onResult(outcome)
        }
    }

    fun confirmAndExecuteRestore(
        inspected: InspectedBackupData,
        mode: RestoreMode,
        onResult: (Boolean, String) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Membuat snapshot pre_restore & memulihkan dalam transaksi atomik..."
            )
            val res = runCatching {
                DriveBackupManager.executeInspectedRestore(
                    context = app,
                    inspected = inspected,
                    mode = mode
                )
            }
            _studentRoster.value = KasReminderManager.getStudentRoster(app)
            _reminderSettings.value = KasReminderManager.getSettings(app)
            _driveBackupSettings.value = DriveBackupManager.getSettings(app)
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = false,
                busyMessage = null,
                localBackupsList = KasZipBackupEngine.listLocalBackups(app)
            )
            res.onSuccess { summary ->
                val goalsSuffix = if (summary.restoredGoalsCount > 0) {
                    " & ${summary.restoredGoalsCount} target dana"
                } else {
                    ""
                }
                val photoSuffix = if (summary.restoredPhotosCount > 0) {
                    ", ${summary.restoredPhotosCount} foto nota"
                } else {
                    ""
                }
                val msg = if (mode == RestoreMode.REPLACE_ALL) {
                    "Pemulihan berhasil! ${summary.restoredTransactionsCount} transaksi, ${summary.restoredRosterCount} anggota$goalsSuffix$photoSuffix dipulihkan."
                } else {
                    "Berhasil menggabungkan ${summary.restoredTransactionsCount} transaksi$goalsSuffix$photoSuffix (${summary.skippedDuplicateCount} duplikat dilewati)."
                }
                onResult(true, msg)
            }.onFailure { err ->
                onResult(false, "Pemulihan dibatalkan (data aman): ${err.localizedMessage ?: "Kesalahan transaksi"}")
            }
        }
    }

    fun exportLocalBackupJson(onResult: (Result<String>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Menyiapkan file backup JSON lokal..."
            )
            val result = DriveBackupManager.exportLocalBackupJson(app)
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = false,
                busyMessage = null
            )
            onResult(result)
        }
    }

    fun restoreFromLocalJson(
        rawJson: String,
        mode: RestoreMode,
        onResult: (Boolean, String) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = true,
                busyMessage = "Memulihkan data dari file JSON..."
            )
            val result = DriveBackupManager.restoreFromLocalJson(app, rawJson, mode)
            _studentRoster.value = KasReminderManager.getStudentRoster(app)
            _reminderSettings.value = KasReminderManager.getSettings(app)
            _backupUiState.value = _backupUiState.value.copy(
                isBusy = false,
                busyMessage = null
            )
            result.onSuccess { summary ->
                val goalsSuffix = if (summary.restoredGoalsCount > 0) {
                    " & ${summary.restoredGoalsCount} target dana"
                } else {
                    ""
                }
                val msg = if (mode == RestoreMode.REPLACE_ALL) {
                    "Pemulihan file berhasil! ${summary.restoredTransactionsCount} transaksi, ${summary.restoredRosterCount} anggota$goalsSuffix dipulihkan."
                } else {
                    "Berhasil menggabungkan ${summary.restoredTransactionsCount} transaksi$goalsSuffix dari file (${summary.skippedDuplicateCount} duplikat dilewati)."
                }
                onResult(true, msg)
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "File backup JSON tidak valid.")
            }
        }
    }

    data class PaidPayerSummary(
        val name: String,
        val totalPaid: Long,
        val paymentCount: Int
    )

    fun getPaidPayers(transactions: List<TransactionEntity> = allTransactions.value): List<PaidPayerSummary> {
        return transactions
            .filter { it.isIncome && it.personName.isNotBlank() }
            .groupBy { it.personName.trim().lowercase(idLocale) }
            .values
            .map { txs ->
                PaidPayerSummary(
                    name = txs.first().personName.trim(),
                    totalPaid = txs.sumOf { it.amount },
                    paymentCount = txs.size
                )
            }
            .sortedBy { it.name.lowercase(idLocale) }
    }

    fun getHistoricalPayerNames(transactions: List<TransactionEntity> = allTransactions.value): List<String> {
        return transactions
            .asSequence()
            .filter { it.isIncome && it.personName.isNotBlank() }
            .map { it.personName.trim() }
            .distinctBy { it.lowercase(idLocale) }
            .sortedBy { it.lowercase(idLocale) }
            .toList()
    }

    fun generateReportText(): String {
        val sdf = SimpleDateFormat("dd MMMM yyyy, HH:mm", idLocale)
        return formatShareReportText(
            currentSummary = summary.value,
            transactions = allTransactions.value,
            analytics = analyticsData.value,
            dateStr = sdf.format(Date())
        )
    }

    internal fun formatShareReportText(
        currentSummary: KasSummary,
        transactions: List<TransactionEntity>,
        analytics: ReportAnalyticsData,
        dateStr: String
    ): String {
        val builder = StringBuilder()
        builder.append("📊 *LAPORAN KEUANGAN KAS KELAS*\n")
        builder.append("📅 Per Tanggal: $dateStr\n")
        builder.append("═══════════════════════\n")
        builder.append("💰 *Saldo Kas Sekarang:* ${formatRupiah(currentSummary.balance)}\n")
        builder.append("📥 *Total Pemasukan:* ${formatRupiah(currentSummary.totalIncome)}\n")
        builder.append("📤 *Total Pengeluaran:* ${formatRupiah(currentSummary.totalExpense)}\n")
        builder.append("═══════════════════════\n\n")

        val paidPeople = getPaidPayers(transactions)

        builder.append("✅ *Daftar Yang Telah Bayar (${paidPeople.size} Orang):*\n")
        if (paidPeople.isEmpty()) {
            builder.append(" (Belum ada nama pembayar yang tercatat)\n\n")
        } else {
            paidPeople.forEachIndexed { index, payer ->
                val countSuffix = if (payer.paymentCount > 1) " (${payer.paymentCount} kali)" else ""
                builder.append(" ${index + 1}. ${payer.name} — ${formatRupiah(payer.totalPaid)}$countSuffix\n")
            }
            builder.append("\n")
        }

        if (analytics.expenseCategoryStats.isNotEmpty()) {
            builder.append("📌 *Ringkasan Pengeluaran Terbesar:*\n")
            analytics.expenseCategoryStats.take(4).forEach {
                val pct = (it.percentage * 100).toInt()
                builder.append(" • ${it.displayName}: ${formatRupiah(it.totalAmount)} ($pct%)\n")
            }
            builder.append("\n")
        }

        if (analytics.incomeCategoryStats.isNotEmpty()) {
            builder.append("📌 *Sumber Pemasukan Kas:*\n")
            analytics.incomeCategoryStats.take(4).forEach {
                val pct = (it.percentage * 100).toInt()
                builder.append(" • ${it.displayName}: ${formatRupiah(it.totalAmount)} ($pct%)\n")
            }
            builder.append("\n")
        }

        builder.append("═══════════════════════\n")
        builder.append("📝 *Catatan Transaksi Terakhir:*\n")
        val recent = transactions.take(6)
        if (recent.isEmpty()) {
            builder.append("(Belum ada transaksi)\n")
        } else {
            for (tx in recent) {
                val symbol = if (tx.isIncome) "🟢 [+]" else "🔴 [-]"
                val catName = KasCategory.fromString(tx.category).displayName
                val person = if (tx.personName.isNotBlank()) " • ${tx.personName}" else ""
                builder.append("$symbol ${tx.title} [$catName]$person: ${tx.formattedAmount}\n")
            }
        }
        builder.append("═══════════════════════\n")
        builder.append("🎓 Dikelola Transparan & Real-Time via Aplikasi Kas Kelas")
        return builder.toString()
    }
}
