package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.UUID

class KasRepository(
    private val transactionDao: TransactionDao,
    private val goalDao: GoalDao? = null
) {

    val allTransactions: Flow<List<TransactionEntity>> = transactionDao.getAllTransactions()
    val allGoals: Flow<List<GoalEntity>> = goalDao?.getAllGoals() ?: flowOf(emptyList())
    val allGoalContributions: Flow<List<GoalContributionEntity>> =
        goalDao?.getAllContributions() ?: flowOf(emptyList())

    fun getTransactionsByType(type: String): Flow<List<TransactionEntity>> {
        return transactionDao.getTransactionsByType(type)
    }

    fun getTransactionsByCategory(category: String): Flow<List<TransactionEntity>> {
        return transactionDao.getTransactionsByCategory(category)
    }

    fun getTransactionsByTypeAndCategory(type: String, category: String): Flow<List<TransactionEntity>> {
        return transactionDao.getTransactionsByTypeAndCategory(type, category)
    }

    suspend fun getById(id: Long): TransactionEntity? {
        return transactionDao.getTransactionById(id)
    }

    fun searchTransactions(query: String): Flow<List<TransactionEntity>> {
        return transactionDao.searchTransactions(query)
    }

    suspend fun insert(transaction: TransactionEntity): Long {
        val normalized = if (transaction.uuid.isBlank()) {
            transaction.copy(uuid = UUID.randomUUID().toString())
        } else {
            transaction
        }
        return transactionDao.insertTransaction(normalized)
    }

    suspend fun restoreTransaction(transaction: TransactionEntity): Long {
        val normalized = if (transaction.uuid.isBlank()) {
            transaction.copy(uuid = UUID.randomUUID().toString())
        } else {
            transaction
        }
        return transactionDao.insertTransaction(normalized)
    }

    suspend fun insertAll(transactions: List<TransactionEntity>) {
        val normalized = transactions.map { tx ->
            if (tx.uuid.isBlank()) tx.copy(uuid = UUID.randomUUID().toString()) else tx
        }
        transactionDao.insertTransactions(normalized)
    }

    suspend fun update(transaction: TransactionEntity) {
        val normalized = if (transaction.uuid.isBlank()) {
            transaction.copy(uuid = UUID.randomUUID().toString())
        } else {
            transaction
        }
        transactionDao.updateTransaction(normalized)
    }

    suspend fun delete(transaction: TransactionEntity) {
        transactionDao.deleteTransaction(transaction)
    }

    suspend fun deleteById(id: Long) {
        transactionDao.deleteTransactionById(id)
    }

    suspend fun deleteAll() {
        transactionDao.deleteAllTransactions()
    }

    // --- Goals / Budgeting Buckets ---

    suspend fun insertGoal(goal: GoalEntity): Long {
        val normalized = if (goal.uuid.isBlank()) {
            goal.copy(uuid = UUID.randomUUID().toString())
        } else {
            goal
        }
        return goalDao?.insertGoal(normalized) ?: 0L
    }

    suspend fun updateGoal(goal: GoalEntity) {
        val normalized = if (goal.uuid.isBlank()) {
            goal.copy(uuid = UUID.randomUUID().toString())
        } else {
            goal
        }
        goalDao?.updateGoal(normalized)
    }

    suspend fun deleteGoal(goal: GoalEntity) {
        goalDao?.deleteGoal(goal)
    }

    suspend fun recordGoalContribution(
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ) {
        goalDao?.recordContributionAndAdjustGoal(
            goalId = goalId,
            contributorName = contributorName,
            amount = amount,
            isWithdrawal = isWithdrawal,
            dateMillis = dateMillis,
            notes = notes
        )
    }
}
