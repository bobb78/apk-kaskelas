package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY dateMillis DESC")
    fun getAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE kelasId = :kelasId AND deletedAt IS NULL ORDER BY dateMillis DESC")
    fun getAllTransactionsForClass(kelasId: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY dateMillis DESC")
    suspend fun getAllTransactionsSync(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE kelasId = :kelasId AND deletedAt IS NULL ORDER BY dateMillis DESC")
    suspend fun getAllTransactionsForClassSync(kelasId: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC")
    suspend fun getAllTransactionsIncludingDeletedSync(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE kelasId = :kelasId ORDER BY dateMillis DESC")
    suspend fun getAllTransactionsIncludingDeletedForClassSync(kelasId: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, dateMillis DESC")
    fun getTrashedTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE kelasId = :kelasId AND deletedAt IS NOT NULL ORDER BY deletedAt DESC, dateMillis DESC")
    fun getTrashedTransactionsForClass(kelasId: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, dateMillis DESC")
    suspend fun getTrashedTransactionsSync(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE kelasId = :kelasId AND deletedAt IS NOT NULL ORDER BY deletedAt DESC, dateMillis DESC")
    suspend fun getTrashedTransactionsForClassSync(kelasId: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getTransactionById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionByIdAnyStatus(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE type = :type AND deletedAt IS NULL ORDER BY dateMillis DESC")
    fun getTransactionsByType(type: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE LOWER(category) = LOWER(:category) AND deletedAt IS NULL ORDER BY dateMillis DESC")
    fun getTransactionsByCategory(category: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE type = :type AND LOWER(category) = LOWER(:category) AND deletedAt IS NULL ORDER BY dateMillis DESC")
    fun getTransactionsByTypeAndCategory(type: String, category: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND (title LIKE '%' || :query || '%' OR personName LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%') ORDER BY dateMillis DESC")
    fun searchTransactions(query: String): Flow<List<TransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactionRaw(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactionsRaw(transactions: List<TransactionEntity>)

    @Transaction
    suspend fun insertTransaction(transaction: TransactionEntity): Long {
        ensureClassExistsInternal(transaction.kelasId)
        return insertTransactionRaw(transaction)
    }

    @Transaction
    suspend fun insertTransactions(transactions: List<TransactionEntity>) {
        transactions.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        insertTransactionsRaw(transactions)
    }

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Query("UPDATE transactions SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteTransactionById(id: Long, deletedAt: Long)

    @Query("UPDATE transactions SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreTransactionFromTrashById(id: Long)

    @Query("SELECT * FROM transactions WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoffMillis")
    suspend fun getTrashedOlderThanSync(cutoffMillis: Long): List<TransactionEntity>

    @Query("DELETE FROM transactions WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoffMillis")
    suspend fun purgeTrashedOlderThan(cutoffMillis: Long): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE receiptUri = :receiptUri AND id != :excludeTxId")
    suspend fun countReceiptReferencesExcludingTx(receiptUri: String, excludeTxId: Long): Int

    @Query("UPDATE transactions SET receiptNumber = :receiptNumber WHERE id = :id")
    suspend fun updateReceiptNumber(id: Long, receiptNumber: String)

    @Query("SELECT receiptNumber FROM transactions WHERE receiptNumber LIKE :yearPrefix || '%'")
    suspend fun getReceiptNumbersForYearPrefix(yearPrefix: String): List<String>

    @Query("SELECT receiptNumber FROM transactions WHERE kelasId = :kelasId AND receiptNumber LIKE :yearPrefix || '%'")
    suspend fun getReceiptNumbersForYearPrefixForClass(kelasId: Long, yearPrefix: String): List<String>

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM transactions WHERE kelasId = :kelasId")
    suspend fun deleteAllTransactionsForClass(kelasId: Long)

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAt IS NULL")
    suspend fun getTransactionCount(): Int
}
