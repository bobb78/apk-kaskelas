package com.example.data

import android.content.Context
import androidx.room.withTransaction
import com.example.reminder.GuardianPhoneHelper
import com.example.reminder.YearMonthKey
import com.example.widget.KasWidgetUpdater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed class RepoActionResult<out T> {
    data class Success<out T>(val data: T, val message: String = "") : RepoActionResult<T>()
    data class BlockedByLock(val message: String) : RepoActionResult<Nothing>()
    data class Error(val message: String) : RepoActionResult<Nothing>()
}

class BookLockedException(message: String) : IllegalStateException(message)

class KasRepository(
    private val transactionDao: TransactionDao,
    private val goalDao: GoalDao? = null,
    private val auditLogDao: AuditLogDao? = null,
    private val cashOpnameDao: CashOpnameDao? = null,
    private val bookLockDao: BookLockDao? = null,
    private val matrixConfigDao: MatrixConfigDao? = null,
    private val database: KasDatabase? = null,
    private val appContext: Context? = null,
    private val receiptSequenceDao: ReceiptSequenceDao? = null,
    private val memberContactDao: MemberContactDao? = null
) {

    val allTransactions: Flow<List<TransactionEntity>> = transactionDao.getAllTransactions()
    val trashedTransactions: Flow<List<TransactionEntity>> = transactionDao.getTrashedTransactions()
    val allGoals: Flow<List<GoalEntity>> = goalDao?.getAllGoals() ?: flowOf(emptyList())
    val allGoalContributions: Flow<List<GoalContributionEntity>> =
        goalDao?.getAllContributions() ?: flowOf(emptyList())

    val allAuditLogs: Flow<List<AuditLogEntity>> = auditLogDao?.getAllLogs() ?: flowOf(emptyList())
    val allCashOpnames: Flow<List<CashOpnameEntity>> = cashOpnameDao?.getAllOpnames() ?: flowOf(emptyList())
    val bookLockState: Flow<BookLockEntity?> = bookLockDao?.observeBookLock() ?: flowOf(null)
    val matrixHolidays: Flow<List<MatrixHolidayEntity>> =
        matrixConfigDao?.observeHolidays() ?: flowOf(emptyList())
    val matrixExemptions: Flow<List<MatrixExemptionEntity>> =
        matrixConfigDao?.observeExemptions() ?: flowOf(emptyList())
    val memberOverrides: Flow<List<MemberDuesOverrideEntity>> =
        matrixConfigDao?.observeOverrides() ?: flowOf(emptyList())
    val allMemberContacts: Flow<List<MemberContactEntity>> =
        memberContactDao?.observeAllContacts() ?: flowOf(emptyList())

    private suspend fun <T> runAtomic(block: suspend () -> T): T {
        val db = database
        return if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private suspend fun appendAuditLog(
        entityType: String,
        entityUuid: String,
        action: AuditAction,
        summary: String,
        beforeJson: String = "",
        afterJson: String = "",
        reason: String = ""
    ) {
        auditLogDao?.insertLog(
            AuditLogEntity(
                uuid = UUID.randomUUID().toString(),
                timestampMillis = System.currentTimeMillis(),
                entityType = entityType,
                entityUuid = entityUuid,
                action = action.name,
                summary = summary,
                beforeJson = beforeJson,
                afterJson = afterJson,
                reason = reason.trim()
            )
        )
    }

    suspend fun getLockDateMillis(): Long? {
        return bookLockDao?.getBookLockSync()?.lockDateMillis?.let(::normalizeEndOfDayMillis)
    }

    suspend fun checkDateNotLocked(dateMillis: Long, actionLabel: String = "mengubah data"): String? {
        val lockMillis = getLockDateMillis() ?: return null
        if (dateMillis <= lockMillis) {
            return "Periode sudah ditutup s.d. ${formatLockDate(lockMillis)}. " +
                "Tidak bisa $actionLabel pada tanggal tersebut. Buka kunci terlebih dahulu di menu Tutup Buku."
        }
        return null
    }

    suspend fun checkMonthNotLocked(yearMonth: String, actionLabel: String): String? {
        val ym = YearMonthKey.parse(yearMonth) ?: return null
        val endOfMonth = monthEndMillis(ym)
        val lockMillis = getLockDateMillis() ?: return null
        if (endOfMonth <= lockMillis) {
            return "Bulan ${ym.formatLong()} sudah ditutup buku (kunci s.d. ${formatLockDate(lockMillis)}). " +
                "Tidak bisa $actionLabel."
        }
        return null
    }

    private suspend fun deleteReceiptFileIfUnused(receiptUri: String, excludingTxId: Long) {
        if (receiptUri.isBlank()) return
        val otherRefs = transactionDao.countReceiptReferencesExcludingTx(receiptUri, excludingTxId)
        if (otherRefs == 0) {
            ReceiptImageStorage.deleteReceiptIfUnused(receiptUri)
        }
    }

    // --- Queries ---

    fun getTransactionsByType(type: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByType(type)

    fun getTransactionsByCategory(category: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByCategory(category)

    fun getTransactionsByTypeAndCategory(type: String, category: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByTypeAndCategory(type, category)

    suspend fun getById(id: Long): TransactionEntity? =
        transactionDao.getTransactionById(id)

    fun searchTransactions(query: String): Flow<List<TransactionEntity>> =
        transactionDao.searchTransactions(query)

    // --- Safe Transaction Mutations (Single Entry Point) ---

    suspend fun insertTransactionSafely(transaction: TransactionEntity): RepoActionResult<Long> {
        val lockErr = checkDateNotLocked(transaction.dateMillis, "mencatat transaksi")
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val normalized = normalizeTx(transaction).copy(deletedAt = null)
        val insertedId = runAtomic {
            val id = transactionDao.insertTransaction(normalized)
            val saved = normalized.copy(id = id)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = saved.uuid,
                action = AuditAction.BUAT,
                summary = "Catat ${if (saved.isIncome) "pemasukan" else "pengeluaran"}: ${saved.title}",
                afterJson = AuditSnapshotCodec.txToJson(saved)
            )
            id
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(insertedId)
    }

    suspend fun insertTransactionsBatchSafely(
        transactions: List<TransactionEntity>,
        batchLabel: String = "Pencatatan massal"
    ): RepoActionResult<Int> {
        if (transactions.isEmpty()) return RepoActionResult.Success(0)
        for (tx in transactions) {
            val lockErr = checkDateNotLocked(tx.dateMillis, "mencatat transaksi")
            if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)
        }
        val normalizedList = transactions.map { normalizeTx(it).copy(deletedAt = null) }
        runAtomic {
            transactionDao.insertTransactions(normalizedList)
            val logs = normalizedList.map { tx ->
                AuditLogEntity(
                    uuid = UUID.randomUUID().toString(),
                    timestampMillis = System.currentTimeMillis(),
                    entityType = "TRANSAKSI",
                    entityUuid = tx.uuid,
                    action = AuditAction.BUAT.name,
                    summary = "$batchLabel: ${tx.title}",
                    afterJson = AuditSnapshotCodec.txToJson(tx)
                )
            }
            auditLogDao?.insertLogs(logs)
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(normalizedList.size)
    }

    suspend fun updateTransactionSafely(transaction: TransactionEntity): RepoActionResult<Unit> {
        val before = transactionDao.getTransactionByIdAnyStatus(transaction.id)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan.")
        val lockOldErr = checkDateNotLocked(before.dateMillis, "mengubah transaksi pada periode tertutup")
        if (lockOldErr != null) return RepoActionResult.BlockedByLock(lockOldErr)
        val lockNewErr = checkDateNotLocked(transaction.dateMillis, "memindahkan transaksi ke tanggal tertutup")
        if (lockNewErr != null) return RepoActionResult.BlockedByLock(lockNewErr)

        val normalized = normalizeTx(transaction).copy(
            uuid = before.uuid.ifBlank { transaction.uuid.ifBlank { UUID.randomUUID().toString() } },
            deletedAt = before.deletedAt,
            receiptNumber = before.receiptNumber.ifBlank { transaction.receiptNumber }
        )
        runAtomic {
            transactionDao.updateTransaction(normalized)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = normalized.uuid,
                action = AuditAction.UBAH,
                summary = "Ubah transaksi: ${normalized.title}",
                beforeJson = AuditSnapshotCodec.txToJson(before),
                afterJson = AuditSnapshotCodec.txToJson(normalized)
            )
        }
        if (before.receiptUri.isNotBlank() && before.receiptUri != normalized.receiptUri) {
            deleteReceiptFileIfUnused(before.receiptUri, normalized.id)
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit)
    }

    suspend fun softDeleteTransactionSafely(transaction: TransactionEntity): RepoActionResult<TransactionEntity> {
        val current = transactionDao.getTransactionByIdAnyStatus(transaction.id) ?: transaction
        val lockErr = checkDateNotLocked(current.dateMillis, "menghapus transaksi pada periode tertutup")
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val now = System.currentTimeMillis()
        val trashed = current.copy(deletedAt = now)
        runAtomic {
            transactionDao.softDeleteTransactionById(current.id, now)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = current.uuid.ifBlank { transaction.uuid },
                action = AuditAction.HAPUS,
                summary = "Pindah ke Tong Sampah: ${current.title}",
                beforeJson = AuditSnapshotCodec.txToJson(current),
                afterJson = AuditSnapshotCodec.txToJson(trashed)
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(trashed)
    }

    suspend fun restoreFromTrashSafely(
        txId: Long,
        fromUndo: Boolean = false
    ): RepoActionResult<TransactionEntity> {
        val existing = transactionDao.getTransactionByIdAnyStatus(txId)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan di Tong Sampah.")
        val lockErr = checkDateNotLocked(existing.dateMillis, "memulihkan transaksi pada periode tertutup")
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val restored = existing.copy(deletedAt = null)
        runAtomic {
            transactionDao.restoreTransactionFromTrashById(txId)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = existing.uuid,
                action = AuditAction.PULIHKAN,
                summary = if (fromUndo) {
                    "Urungkan hapus: ${existing.title}"
                } else {
                    "Pulihkan dari Tong Sampah: ${existing.title}"
                },
                beforeJson = AuditSnapshotCodec.txToJson(existing),
                afterJson = AuditSnapshotCodec.txToJson(restored)
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(restored)
    }

    suspend fun permanentlyDeleteFromTrashSafely(txId: Long): RepoActionResult<Unit> {
        val existing = transactionDao.getTransactionByIdAnyStatus(txId)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan.")
        if (existing.deletedAt == null) {
            val lockErr = checkDateNotLocked(existing.dateMillis, "menghapus transaksi aktif pada periode tertutup")
            if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)
        }

        runAtomic {
            transactionDao.deleteTransactionById(existing.id)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = existing.uuid,
                action = AuditAction.HAPUS,
                summary = "Hapus permanen: ${existing.title}",
                beforeJson = AuditSnapshotCodec.txToJson(existing),
                afterJson = ""
            )
        }
        deleteReceiptFileIfUnused(existing.receiptUri, existing.id)
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit)
    }

    suspend fun purgeExpiredTrash(retentionDays: Int = 30, nowMillis: Long = System.currentTimeMillis()): Int {
        val cutoffMillis = nowMillis - retentionDays.coerceAtLeast(1) * 86_400_000L
        val expired = transactionDao.getTrashedOlderThanSync(cutoffMillis)
        if (expired.isEmpty()) return 0

        val deletedCount = runAtomic {
            val count = transactionDao.purgeTrashedOlderThan(cutoffMillis)
            if (count > 0) {
                appendAuditLog(
                    entityType = "TONG_SAMPAH",
                    entityUuid = "purge_$nowMillis",
                    action = AuditAction.HAPUS,
                    summary = "Pembersihan otomatis $count transaksi (> $retentionDays hari di Tong Sampah)"
                )
            }
            count
        }
        expired.forEach { tx ->
            deleteReceiptFileIfUnused(tx.receiptUri, tx.id)
        }
        // Clean unreferenced orphaned files in internal receipts directory if appContext is present
        appContext?.let { ctx ->
            runCatching {
                val activePaths = transactionDao.getAllTransactionsIncludingDeletedSync()
                    .map { it.receiptUri }
                    .filter { it.isNotBlank() }
                    .toSet()
                val receiptsDir = ReceiptImageStorage.getReceiptsDirectory(ctx)
                receiptsDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.absolutePath !in activePaths && file.lastModified() < cutoffMillis) {
                        file.delete()
                    }
                }
            }
        }
        return deletedCount
    }

    // --- Backward-compatible Transaction APIs (used by legacy callers & tests) ---

    suspend fun insert(transaction: TransactionEntity): Long {
        return when (val res = insertTransactionSafely(transaction)) {
            is RepoActionResult.Success -> res.data
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun restoreTransaction(transaction: TransactionEntity): Long {
        val inDb = if (transaction.id > 0L) transactionDao.getTransactionByIdAnyStatus(transaction.id) else null
        if (inDb != null) {
            return when (val res = restoreFromTrashSafely(inDb.id, fromUndo = true)) {
                is RepoActionResult.Success -> res.data.id
                is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
                is RepoActionResult.Error -> throw IllegalStateException(res.message)
            }
        }
        val lockErr = checkDateNotLocked(transaction.dateMillis, "memulihkan transaksi pada periode tertutup")
        if (lockErr != null) throw BookLockedException(lockErr)
        val normalized = normalizeTx(transaction).copy(deletedAt = null)
        return runAtomic {
            val id = transactionDao.insertTransaction(normalized)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = normalized.uuid,
                action = AuditAction.PULIHKAN,
                summary = "Pulihkan transaksi: ${normalized.title}",
                afterJson = AuditSnapshotCodec.txToJson(normalized.copy(id = id))
            )
            id
        }
    }

    suspend fun insertAll(transactions: List<TransactionEntity>) {
        when (val res = insertTransactionsBatchSafely(transactions)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun update(transaction: TransactionEntity) {
        when (val res = updateTransactionSafely(transaction)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun delete(transaction: TransactionEntity) {
        when (val res = softDeleteTransactionSafely(transaction)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun deleteById(id: Long) {
        val tx = transactionDao.getTransactionById(id) ?: return
        delete(tx)
    }

    suspend fun deleteAll() {
        transactionDao.deleteAllTransactions()
    }

    // --- Goals / Budgeting Buckets (through single repository + audit) ---

    suspend fun insertGoal(goal: GoalEntity): Long {
        val dao = goalDao ?: return 0L
        val normalized = if (goal.uuid.isBlank()) goal.copy(uuid = UUID.randomUUID().toString()) else goal
        return runAtomic {
            val id = dao.insertGoal(normalized)
            val saved = normalized.copy(id = id)
            appendAuditLog(
                entityType = "TARGET_DANA",
                entityUuid = saved.uuid,
                action = AuditAction.BUAT,
                summary = "Buat Target Dana: ${saved.title}",
                afterJson = AuditSnapshotCodec.goalToJson(saved)
            )
            id
        }
    }

    suspend fun updateGoal(goal: GoalEntity) {
        val dao = goalDao ?: return
        val before = dao.getGoalById(goal.id)
        val normalized = if (goal.uuid.isBlank()) goal.copy(uuid = UUID.randomUUID().toString()) else goal
        runAtomic {
            dao.updateGoal(normalized)
            appendAuditLog(
                entityType = "TARGET_DANA",
                entityUuid = normalized.uuid,
                action = AuditAction.UBAH,
                summary = "Ubah Target Dana: ${normalized.title}",
                beforeJson = before?.let { AuditSnapshotCodec.goalToJson(it) } ?: "",
                afterJson = AuditSnapshotCodec.goalToJson(normalized)
            )
        }
    }

    suspend fun deleteGoal(goal: GoalEntity) {
        val dao = goalDao ?: return
        val before = dao.getGoalById(goal.id) ?: goal
        runAtomic {
            dao.deleteGoal(before)
            appendAuditLog(
                entityType = "TARGET_DANA",
                entityUuid = before.uuid,
                action = AuditAction.HAPUS,
                summary = "Hapus Target Dana: ${before.title}",
                beforeJson = AuditSnapshotCodec.goalToJson(before)
            )
        }
    }

    suspend fun recordGoalContributionSafely(
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ): RepoActionResult<Unit> {
        val dao = goalDao ?: return RepoActionResult.Error("Fitur Target Dana tidak tersedia.")
        val lockErr = checkDateNotLocked(dateMillis, "mencatat setoran/penarikan Target Dana")
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val beforeGoal = dao.getGoalById(goalId)
            ?: return RepoActionResult.Error("Target Dana tidak ditemukan.")

        val contrib = GoalContributionEntity(
            uuid = UUID.randomUUID().toString(),
            goalId = goalId,
            contributorName = contributorName.trim(),
            amount = amount,
            isWithdrawal = isWithdrawal,
            dateMillis = dateMillis,
            notes = notes.trim()
        )
        val delta = if (isWithdrawal) -amount else amount
        val newAmount = (beforeGoal.currentAmount + delta).coerceAtLeast(0L)
        val updatedGoal = beforeGoal.copy(
            currentAmount = newAmount,
            isCompleted = beforeGoal.targetAmount > 0L && newAmount >= beforeGoal.targetAmount
        )
        runAtomic {
            dao.insertContribution(contrib)
            dao.updateGoal(updatedGoal)
            appendAuditLog(
                entityType = "SETORAN_TARGET",
                entityUuid = contrib.uuid,
                action = AuditAction.BUAT,
                summary = "${if (isWithdrawal) "Penarikan" else "Setoran"} Target Dana: ${beforeGoal.title}",
                beforeJson = AuditSnapshotCodec.goalToJson(beforeGoal),
                afterJson = AuditSnapshotCodec.goalContributionToJson(contrib, beforeGoal.title)
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun recordGoalContribution(
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ) {
        when (val res = recordGoalContributionSafely(goalId, contributorName, amount, isWithdrawal, dateMillis, notes)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    // --- Opname Kas ---

    suspend fun saveOpnameSafely(opname: CashOpnameEntity): RepoActionResult<Long> {
        val dao = cashOpnameDao ?: return RepoActionResult.Error("DAO Opname tidak tersedia.")
        val normalized = if (opname.uuid.isBlank()) {
            opname.copy(uuid = UUID.randomUUID().toString())
        } else {
            opname
        }
        val id = runAtomic {
            val insertedId = dao.insertOpname(normalized)
            val saved = normalized.copy(id = insertedId)
            val statusWord = when {
                saved.differenceAmount > 0L -> "Lebih ${formatRupiah(saved.differenceAmount)}"
                saved.differenceAmount < 0L -> "Kurang ${formatRupiah(-saved.differenceAmount)}"
                else -> "Cocok"
            }
            appendAuditLog(
                entityType = "OPNAME",
                entityUuid = saved.uuid,
                action = AuditAction.OPNAME,
                summary = "Simpan catatan Opname Kas ($statusWord)",
                afterJson = AuditSnapshotCodec.opnameToJson(saved),
                reason = saved.notes
            )
            insertedId
        }
        return RepoActionResult.Success(id, "Catatan opname disimpan tanpa mengubah saldo.")
    }

    suspend fun createOpnameAdjustmentTransactionSafely(
        differenceAmount: Long, // > 0 = physical surplus (PEMASUKAN), < 0 = shortage (PENGELUARAN)
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ): RepoActionResult<Long> {
        if (differenceAmount == 0L) {
            return RepoActionResult.Error("Selisih kas nol, tidak perlu transaksi penyesuaian.")
        }
        val isSurplus = differenceAmount > 0L
        val absAmount = kotlin.math.abs(differenceAmount)
        val tx = TransactionEntity(
            type = if (isSurplus) TransactionType.PEMASUKAN.name else TransactionType.PENGELUARAN.name,
            title = if (isSurplus) "Penyesuaian Opname (Lebih Kas)" else "Penyesuaian Opname (Kurang Kas)",
            amount = absAmount,
            category = KasCategory.PENYESUAIAN_OPNAME.name,
            dateMillis = dateMillis,
            personName = "Bendahara",
            notes = notes.trim().ifBlank { "Penyesuaian selisih hasil Opname Kas" }
        )
        return insertTransactionSafely(tx)
    }

    // --- Tutup Buku (Book Lock) ---

    suspend fun lockBookToDateSafely(
        lockDateMillis: Long,
        reason: String = "Tutup buku akhir periode"
    ): RepoActionResult<BookLockEntity> {
        val dao = bookLockDao ?: return RepoActionResult.Error("DAO Tutup Buku tidak tersedia.")
        val endOfDay = normalizeEndOfDayMillis(lockDateMillis)
        val previous = dao.getBookLockSync()
        val now = System.currentTimeMillis()
        val nextState = BookLockEntity(
            id = 1,
            lockDateMillis = endOfDay,
            lockedAtMillis = now,
            lastReason = reason.trim().ifBlank { "Tutup buku akhir periode" },
            updatedAtMillis = now
        )
        runAtomic {
            dao.upsertBookLock(nextState)
            appendAuditLog(
                entityType = "TUTUP_BUKU",
                entityUuid = "book_lock_1",
                action = AuditAction.KUNCI,
                summary = "Tutup buku s.d. ${formatLockDate(endOfDay)}",
                beforeJson = AuditSnapshotCodec.lockToJson(previous?.lockDateMillis, previous?.lastReason.orEmpty()),
                afterJson = AuditSnapshotCodec.lockToJson(endOfDay, nextState.lastReason),
                reason = nextState.lastReason
            )
        }
        return RepoActionResult.Success(nextState, "Buku berhasil dikunci s.d. ${formatLockDate(endOfDay)}.")
    }

    suspend fun unlockBookSafely(reason: String): RepoActionResult<BookLockEntity> {
        val trimmed = reason.trim()
        if (trimmed.isBlank()) {
            return RepoActionResult.Error("Alasan buka kunci wajib diisi.")
        }
        val dao = bookLockDao ?: return RepoActionResult.Error("DAO Tutup Buku tidak tersedia.")
        val previous = dao.getBookLockSync()
        if (previous?.lockDateMillis == null) {
            return RepoActionResult.Error("Buku saat ini tidak sedang dikunci.")
        }
        val now = System.currentTimeMillis()
        val unlockedState = BookLockEntity(
            id = 1,
            lockDateMillis = null,
            lockedAtMillis = null,
            lastReason = trimmed,
            updatedAtMillis = now
        )
        runAtomic {
            dao.upsertBookLock(unlockedState)
            appendAuditLog(
                entityType = "TUTUP_BUKU",
                entityUuid = "book_lock_1",
                action = AuditAction.BUKA_KUNCI,
                summary = "Buka kunci buku (sebelumnya s.d. ${formatLockDate(previous.lockDateMillis)})",
                beforeJson = AuditSnapshotCodec.lockToJson(previous.lockDateMillis, previous.lastReason),
                afterJson = AuditSnapshotCodec.lockToJson(null, trimmed),
                reason = trimmed
            )
        }
        return RepoActionResult.Success(unlockedState, "Kunci buku dibuka.")
    }

    // --- Matriks Fleksibel & Roster Config Mutations ---

    suspend fun toggleMatrixHolidaySafely(yearMonth: String, weekNumber: Int): RepoActionResult<Boolean> {
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val lockErr = checkMonthNotLocked(yearMonth, "mengubah status Libur minggu M$weekNumber")
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val existing = dao.getHolidaysSync().find { it.yearMonth == yearMonth && it.weekNumber == weekNumber }
        val isNowHoliday = existing == null
        runAtomic {
            if (isNowHoliday) {
                val item = MatrixHolidayEntity(yearMonth = yearMonth, weekNumber = weekNumber)
                dao.insertHoliday(item)
                appendAuditLog(
                    entityType = "MATRIKS",
                    entityUuid = item.uuid,
                    action = AuditAction.BUAT,
                    summary = "Tandai Minggu M$weekNumber ($yearMonth) sebagai Libur",
                    afterJson = JSONObject().apply {
                        put("periode", yearMonth)
                        put("minggu", "M$weekNumber Libur")
                    }.toString()
                )
            } else {
                dao.deleteHoliday(yearMonth, weekNumber)
                appendAuditLog(
                    entityType = "MATRIKS",
                    entityUuid = existing!!.uuid,
                    action = AuditAction.HAPUS,
                    summary = "Hapus status Libur Minggu M$weekNumber ($yearMonth)",
                    beforeJson = JSONObject().apply {
                        put("periode", yearMonth)
                        put("minggu", "M$weekNumber Libur")
                    }.toString()
                )
            }
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(isNowHoliday)
    }

    suspend fun setStudentExemptionSafely(
        studentName: String,
        yearMonth: String,
        reason: String
    ): RepoActionResult<Unit> {
        val trimmedReason = reason.trim()
        if (trimmedReason.isBlank()) {
            return RepoActionResult.Error("Alasan pembebasan wajib diisi.")
        }
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val lockErr = checkMonthNotLocked(yearMonth, "mengatur pembebasan iuran $studentName")
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val key = normalizeStudentKey(studentName)
        val existing = dao.getExemptionsSync().find { it.studentKey == key && it.yearMonth == yearMonth }
        val entity = MatrixExemptionEntity(
            id = existing?.id ?: 0L,
            uuid = existing?.uuid ?: UUID.randomUUID().toString(),
            studentKey = key,
            studentName = studentName.trim(),
            yearMonth = yearMonth,
            reason = trimmedReason
        )
        runAtomic {
            dao.insertExemption(entity)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = entity.uuid,
                action = if (existing == null) AuditAction.BUAT else AuditAction.UBAH,
                summary = "Pembebasan iuran ${entity.studentName} ($yearMonth)",
                beforeJson = existing?.let {
                    JSONObject().apply {
                        put("siswa", it.studentName)
                        put("periode", it.yearMonth)
                        put("alasan", it.reason)
                    }.toString()
                } ?: "",
                afterJson = JSONObject().apply {
                    put("siswa", entity.studentName)
                    put("periode", entity.yearMonth)
                    put("alasan", entity.reason)
                }.toString(),
                reason = trimmedReason
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun clearStudentExemptionSafely(studentName: String, yearMonth: String): RepoActionResult<Unit> {
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val lockErr = checkMonthNotLocked(yearMonth, "membatalkan pembebasan iuran $studentName")
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val key = normalizeStudentKey(studentName)
        val existing = dao.getExemptionsSync().find { it.studentKey == key && it.yearMonth == yearMonth }
            ?: return RepoActionResult.Success(Unit)
        runAtomic {
            dao.deleteExemption(key, yearMonth)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = existing.uuid,
                action = AuditAction.HAPUS,
                summary = "Batalkan pembebasan iuran ${existing.studentName} ($yearMonth)",
                beforeJson = JSONObject().apply {
                    put("siswa", existing.studentName)
                    put("periode", existing.yearMonth)
                    put("alasan", existing.reason)
                }.toString()
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit)
    }

    suspend fun setMemberDuesOverrideSafely(
        studentName: String,
        customMonthlyAmount: Long
    ): RepoActionResult<Unit> {
        if (customMonthlyAmount < 1_000L) {
            return RepoActionResult.Error("Nominal iuran khusus minimal Rp 1.000.")
        }
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val key = normalizeStudentKey(studentName)
        val existing = dao.getOverridesSync().find { it.studentKey == key }
        val entity = MemberDuesOverrideEntity(
            id = existing?.id ?: 0L,
            uuid = existing?.uuid ?: UUID.randomUUID().toString(),
            studentKey = key,
            studentName = studentName.trim(),
            customMonthlyAmount = customMonthlyAmount,
            updatedAtMillis = System.currentTimeMillis()
        )
        runAtomic {
            dao.insertOverride(entity)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = entity.uuid,
                action = if (existing == null) AuditAction.BUAT else AuditAction.UBAH,
                summary = "Override nominal iuran ${entity.studentName}",
                beforeJson = existing?.let {
                    JSONObject().apply {
                        put("siswa", it.studentName)
                        put("nominal", it.customMonthlyAmount)
                    }.toString()
                } ?: "",
                afterJson = JSONObject().apply {
                    put("siswa", entity.studentName)
                    put("nominal", entity.customMonthlyAmount)
                }.toString()
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun clearMemberDuesOverrideSafely(studentName: String): RepoActionResult<Unit> {
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val key = normalizeStudentKey(studentName)
        val existing = dao.getOverridesSync().find { it.studentKey == key }
            ?: return RepoActionResult.Success(Unit)
        runAtomic {
            dao.deleteOverride(key)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = existing.uuid,
                action = AuditAction.HAPUS,
                summary = "Kembalikan nominal iuran ${existing.studentName} ke nominal global",
                beforeJson = JSONObject().apply {
                    put("siswa", existing.studentName)
                    put("nominal", existing.customMonthlyAmount)
                }.toString()
            )
        }
        return RepoActionResult.Success(Unit)
    }

    // --- Official Receipt Numbering (KK/YYYY/0001) & Member Guardian Contacts ---

    suspend fun issueReceiptNumberSafely(txId: Long): RepoActionResult<TransactionEntity> {
        val current = transactionDao.getTransactionById(txId)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan atau sudah dihapus.")
        if (!current.isIncome) {
            return RepoActionResult.Error("Kwitansi hanya diterbitkan untuk transaksi pemasukan.")
        }
        if (current.receiptNumber.isNotBlank()) {
            return RepoActionResult.Success(current)
        }

        val updated = runAtomic {
            val latest = transactionDao.getTransactionById(txId) ?: current
            if (latest.receiptNumber.isNotBlank()) {
                return@runAtomic latest
            }
            val cal = Calendar.getInstance().apply { timeInMillis = latest.dateMillis }
            val year = cal.get(Calendar.YEAR)
            val prefix = "KK/$year/"
            val seqFromTable = receiptSequenceDao?.getSequenceForYear(year)?.lastNumber ?: 0
            val maxFromTx = transactionDao.getReceiptNumbersForYearPrefix(prefix)
                .mapNotNull { it.removePrefix(prefix).toIntOrNull() }
                .maxOrNull() ?: 0
            val nextNumber = maxOf(seqFromTable, maxFromTx) + 1
            val formattedNumber = String.format(Locale.US, "KK/%04d/%04d", year, nextNumber)
            receiptSequenceDao?.upsertSequence(ReceiptSequenceEntity(year = year, lastNumber = nextNumber))
            transactionDao.updateReceiptNumber(txId, formattedNumber)
            latest.copy(receiptNumber = formattedNumber)
        }
        return RepoActionResult.Success(updated)
    }

    suspend fun upsertMemberContactSafely(
        studentName: String,
        rawWaInput: String
    ): RepoActionResult<MemberContactEntity> {
        val cleanName = studentName.trim()
        if (cleanName.isBlank()) {
            return RepoActionResult.Error("Nama anggota tidak valid.")
        }
        val dao = memberContactDao ?: return RepoActionResult.Error("DAO kontak wali tidak tersedia.")
        val validationError = GuardianPhoneHelper.validateWaInput(rawWaInput)
        if (validationError != null) {
            return RepoActionResult.Error(validationError)
        }
        val normalizedNumber = if (rawWaInput.trim().isBlank()) {
            ""
        } else {
            GuardianPhoneHelper.normalizeWaNumber(rawWaInput)
                ?: return RepoActionResult.Error("Nomor WA wali tidak valid.")
        }
        val key = normalizeStudentKey(cleanName)
        val now = System.currentTimeMillis()
        val existing = dao.getContactByKey(key)
        val entity = MemberContactEntity(
            studentKey = key,
            studentName = cleanName,
            guardianWaNumber = normalizedNumber,
            lastBilledDayKey = existing?.lastBilledDayKey.orEmpty(),
            updatedAtMillis = now,
            uuid = existing?.uuid?.ifBlank { UUID.randomUUID().toString() } ?: UUID.randomUUID().toString()
        )
        runAtomic {
            dao.upsertContact(entity)
            appendAuditLog(
                entityType = "ANGGOTA",
                entityUuid = entity.uuid,
                action = if (existing == null) AuditAction.BUAT else AuditAction.UBAH,
                summary = if (entity.guardianWaNumber.isBlank()) {
                    "Hapus nomor WA wali: $cleanName"
                } else {
                    "Simpan nomor WA wali: $cleanName"
                }
            )
        }
        return RepoActionResult.Success(
            entity,
            if (entity.guardianWaNumber.isBlank()) "Nomor WA wali dihapus." else "Nomor WA wali disimpan."
        )
    }

    suspend fun markMemberBilledTodaySafely(
        studentName: String,
        dayKey: String = GuardianPhoneHelper.todayDayKey()
    ): RepoActionResult<Unit> {
        val cleanName = studentName.trim()
        if (cleanName.isBlank()) return RepoActionResult.Success(Unit)
        val dao = memberContactDao ?: return RepoActionResult.Success(Unit)
        val key = normalizeStudentKey(cleanName)
        val now = System.currentTimeMillis()
        val existing = dao.getContactByKey(key)
        runAtomic {
            if (existing != null) {
                dao.updateBilledDay(key, dayKey, now)
            } else {
                dao.upsertContact(
                    MemberContactEntity(
                        studentKey = key,
                        studentName = cleanName,
                        guardianWaNumber = "",
                        lastBilledDayKey = dayKey,
                        updatedAtMillis = now,
                        uuid = UUID.randomUUID().toString()
                    )
                )
            }
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun recordConfigOrRosterAudit(
        entityType: String,
        entityUuid: String,
        action: AuditAction,
        summary: String,
        beforeJson: String = "",
        afterJson: String = "",
        reason: String = ""
    ) {
        appendAuditLog(entityType, entityUuid, action, summary, beforeJson, afterJson, reason)
    }

    companion object {
        private val idLocale = Locale.forLanguageTag("id-ID")

        fun fromDatabase(context: Context, db: KasDatabase): KasRepository {
            return KasRepository(
                transactionDao = db.transactionDao(),
                goalDao = db.goalDao(),
                auditLogDao = db.auditLogDao(),
                cashOpnameDao = db.cashOpnameDao(),
                bookLockDao = db.bookLockDao(),
                matrixConfigDao = db.matrixConfigDao(),
                database = db,
                appContext = context.applicationContext,
                receiptSequenceDao = db.receiptSequenceDao(),
                memberContactDao = db.memberContactDao()
            )
        }

        fun normalizeStudentKey(name: String): String = name.trim().lowercase(idLocale)

        fun normalizeEndOfDayMillis(millis: Long): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = millis
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }
            return cal.timeInMillis
        }

        fun monthEndMillis(ym: YearMonthKey): Long {
            val cal = Calendar.getInstance().apply {
                clear()
                set(ym.year, ym.month, 1)
                set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }
            return cal.timeInMillis
        }

        fun formatLockDate(millis: Long): String {
            return SimpleDateFormat("dd MMM yyyy", idLocale).format(Date(millis))
        }

        private fun normalizeTx(tx: TransactionEntity): TransactionEntity {
            return if (tx.uuid.isBlank()) tx.copy(uuid = UUID.randomUUID().toString()) else tx
        }
    }
}
