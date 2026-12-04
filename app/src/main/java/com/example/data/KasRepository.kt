package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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
        return transactionDao.insertTransaction(transaction)
    }

    suspend fun restoreTransaction(transaction: TransactionEntity): Long {
        return transactionDao.insertTransaction(transaction)
    }

    suspend fun insertAll(transactions: List<TransactionEntity>) {
        transactionDao.insertTransactions(transactions)
    }

    suspend fun update(transaction: TransactionEntity) {
        transactionDao.updateTransaction(transaction)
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
        return goalDao?.insertGoal(goal) ?: 0L
    }

    suspend fun updateGoal(goal: GoalEntity) {
        goalDao?.updateGoal(goal)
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
