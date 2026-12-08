package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY dateMillis DESC")
    fun getAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY dateMillis DESC")
    suspend fun getAllTransactionsSync(): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC")
    suspend fun getAllTransactionsIncludingDeletedSync(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, dateMillis DESC")
    fun getTrashedTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, dateMillis DESC")
    suspend fun getTrashedTransactionsSync(): List<TransactionEntity>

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
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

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

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAt IS NULL")
    suspend fun getTransactionCount(): Int
}
