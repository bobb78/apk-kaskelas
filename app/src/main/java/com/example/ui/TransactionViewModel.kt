package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.backup.DriveBackupManager
import com.example.data.ActiveClassStore
import com.example.data.BookLockEntity
import com.example.data.KasCategory
import com.example.data.KasDatabase
import com.example.data.KasRepository
import com.example.data.KelasEntity
import com.example.data.RepoActionResult
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TransactionDashboardUiState(
    val isLoading: Boolean = true,
    val transactions: List<TransactionEntity> = emptyList(),
    val totalBalance: Long = 0L,
    val totalIncome: Long = 0L,
    val totalExpense: Long = 0L,
    val transactionCount: Int = 0
)

/**
 * ViewModel responsible for managing the state of the Room-backed transaction list
 * and exposing the real-time total balance calculation for the main dashboard.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TransactionViewModel(
    application: Application,
    private val repository: KasRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = KasRepository.fromDatabase(application, KasDatabase.getDatabase(application))
    )

    private val lifecycleJob = SupervisorJob(viewModelScope.coroutineContext[Job])
    private val txScope = CoroutineScope(viewModelScope.coroutineContext + lifecycleJob)

    override fun onCleared() {
        super.onCleared()
        lifecycleJob.cancel()
    }

    internal fun clearForTest() {
        lifecycleJob.cancel()
    }

    internal fun hasActiveJobs(): Boolean = !lifecycleJob.isCompleted || lifecycleJob.children.any { !it.isCompleted }

    val searchQuery = MutableStateFlow("")
    val selectedFilterType = MutableStateFlow(FilterType.ALL)
    val selectedCategoryFilter = MutableStateFlow<String?>(null)

    private val _hasLoadedFromRoom = MutableStateFlow(false)
    private val _lastDeletedTransaction = MutableStateFlow<TransactionEntity?>(null)
    private val _actionFeedback = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val actionFeedback: SharedFlow<String> = _actionFeedback.asSharedFlow()

    val activeClassId: StateFlow<Long> = (
        if (repository.hasMultiClassDao()) ActiveClassStore.observeActiveClassId(application) else flowOf(1L)
        ).stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = 1L
        )

    val activeClass: StateFlow<KelasEntity?> = activeClassId
        .flatMapLatest { id -> repository.observeClassById(id) }
        .stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    val bookLockState: StateFlow<BookLockEntity?> = (
        if (repository.hasMultiClassDao()) {
            activeClassId.flatMapLatest { id -> repository.observeBookLockForClass(id) }
        } else {
            repository.bookLockState
        }
        ).stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    val transactions: StateFlow<List<TransactionEntity>> = (
        if (repository.hasMultiClassDao()) {
            activeClassId.flatMapLatest { id -> repository.observeTransactionsForClass(id) }
        } else {
            repository.allTransactions
        }
        ).map { list ->
            _hasLoadedFromRoom.value = true
            list
        }.stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val summary: StateFlow<KasSummary> = combine(transactions, activeClass) { txList, cls ->
        computeSummary(txList, cls?.saldoAwal ?: 0L)
    }.stateIn(
        scope = txScope,
        started = SharingStarted.Eagerly,
        initialValue = KasSummary()
    )

    val totalBalance: StateFlow<Long> = summary
        .map { it.balance }
        .stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = 0L
        )

    val totalIncome: StateFlow<Long> = summary
        .map { it.totalIncome }
        .stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = 0L
        )

    val totalExpense: StateFlow<Long> = summary
        .map { it.totalExpense }
        .stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = 0L
        )

    val filteredTransactions: StateFlow<List<TransactionEntity>> = combine(
        transactions,
        searchQuery,
        selectedFilterType,
        selectedCategoryFilter
    ) { list, query, filterType, categoryFilter ->
        filterTransactions(
            list = list,
            query = query,
            filterType = filterType,
            categoryFilter = categoryFilter
        )
    }.stateIn(
        scope = txScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val filteredSummary: StateFlow<KasSummary> = filteredTransactions
        .map { computeSummary(it) }
        .stateIn(
            scope = txScope,
            started = SharingStarted.Eagerly,
            initialValue = KasSummary()
        )

    val uiState: StateFlow<TransactionDashboardUiState> = combine(
        _hasLoadedFromRoom,
        filteredTransactions,
        summary
    ) { loaded, visibleTransactions, currentSummary ->
        TransactionDashboardUiState(
            isLoading = !loaded,
            transactions = visibleTransactions,
            totalBalance = currentSummary.balance,
            totalIncome = currentSummary.totalIncome,
            totalExpense = currentSummary.totalExpense,
            transactionCount = currentSummary.totalCount
        )
    }.stateIn(
        scope = txScope,
        started = SharingStarted.Eagerly,
        initialValue = TransactionDashboardUiState()
    )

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

    /**
     * Memfilter riwayat transaksi berdasarkan kategori tertentu (atau null untuk semua kategori).
     */
    fun filterByCategory(category: KasCategory?) {
        selectedCategoryFilter.value = category?.name
    }

    fun filterHistoryByCategory(
        category: KasCategory?,
        source: List<TransactionEntity> = transactions.value
    ): List<TransactionEntity> {
        return filterTransactionsByCategory(source, category?.name)
    }

    fun filterTransactionsByCategory(
        source: List<TransactionEntity>,
        categoryFilter: String?
    ): List<TransactionEntity> {
        if (categoryFilter.isNullOrBlank()) return source
        val targetCategory = KasCategory.fromString(categoryFilter)
        return source.filter { tx ->
            val resolvedCategory = KasCategory.fromString(tx.category)
            resolvedCategory == targetCategory ||
                tx.category.equals(categoryFilter, ignoreCase = true) ||
                resolvedCategory.displayName.equals(categoryFilter, ignoreCase = true)
        }
    }

    fun filterTransactions(
        list: List<TransactionEntity>,
        query: String = "",
        filterType: FilterType = FilterType.ALL,
        categoryFilter: String? = null
    ): List<TransactionEntity> {
        return list.filter { tx ->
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

            val matchesCategory = if (categoryFilter.isNullOrBlank()) true else {
                val targetCategory = KasCategory.fromString(categoryFilter)
                resolvedCategory == targetCategory ||
                    tx.category.equals(categoryFilter, ignoreCase = true) ||
                    resolvedCategory.displayName.equals(categoryFilter, ignoreCase = true)
            }

            matchesQuery && matchesType && matchesCategory
        }
    }

    fun resetFilters() {
        searchQuery.value = ""
        selectedFilterType.value = FilterType.ALL
        selectedCategoryFilter.value = null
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
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        txScope.launch {
            val entity = TransactionEntity(
                type = type.name,
                title = title.trim(),
                amount = amount,
                category = category,
                dateMillis = dateMillis,
                personName = personName.trim(),
                notes = notes.trim(),
                receiptUri = receiptUri,
                kelasId = activeClassId.value
            )
            when (val res = repository.insertTransactionSafely(entity)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    val msg = "Transaksi berhasil dicatat!"
                    onResult?.invoke(true, msg)
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionFeedback.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionFeedback.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun updateTransaction(
        transaction: TransactionEntity,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        txScope.launch {
            when (val res = repository.updateTransactionSafely(transaction)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    val msg = "Transaksi berhasil diperbarui"
                    onResult?.invoke(true, msg)
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionFeedback.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionFeedback.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun deleteTransaction(
        transaction: TransactionEntity,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        txScope.launch {
            when (val res = repository.softDeleteTransactionSafely(transaction)) {
                is RepoActionResult.Success -> {
                    _lastDeletedTransaction.value = res.data
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onResult?.invoke(true, "Transaksi \"${transaction.title}\" dipindahkan ke Tong Sampah")
                }
                is RepoActionResult.BlockedByLock -> {
                    _actionFeedback.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
                is RepoActionResult.Error -> {
                    _actionFeedback.tryEmit(res.message)
                    onResult?.invoke(false, res.message)
                }
            }
        }
    }

    fun undoLastDelete(onRestored: (TransactionEntity) -> Unit = {}) {
        val toRestore = _lastDeletedTransaction.value ?: return
        _lastDeletedTransaction.value = null
        txScope.launch {
            when (val res = repository.restoreFromTrashSafely(toRestore.id, fromUndo = true)) {
                is RepoActionResult.Success -> {
                    DriveBackupManager.scheduleDebouncedBackupOnDataChange(getApplication())
                    onRestored(res.data)
                }
                is RepoActionResult.BlockedByLock -> _actionFeedback.tryEmit(res.message)
                is RepoActionResult.Error -> _actionFeedback.tryEmit(res.message)
            }
        }
    }

    fun calculateTotalBalance(txList: List<TransactionEntity>, openingSaldo: Long = 0L): Long {
        return computeSummary(txList, openingSaldo).balance
    }

    fun computeSummary(txList: List<TransactionEntity>, openingSaldo: Long = 0L): KasSummary {
        return com.example.data.KasDomainCalculator.computeSummary(
            transactions = txList,
            openingSaldo = openingSaldo
        )
    }
}
