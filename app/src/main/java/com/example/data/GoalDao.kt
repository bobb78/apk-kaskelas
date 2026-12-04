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
interface GoalDao {

    @Query("SELECT * FROM goals ORDER BY isCompleted ASC, createdAtMillis DESC")
    fun getAllGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals ORDER BY createdAtMillis DESC")
    suspend fun getAllGoalsSync(): List<GoalEntity>

    @Query("SELECT * FROM goals WHERE id = :id LIMIT 1")
    suspend fun getGoalById(id: Long): GoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoal(goal: GoalEntity): Long

    @Update
    suspend fun updateGoal(goal: GoalEntity)

    @Delete
    suspend fun deleteGoal(goal: GoalEntity)

    @Query("SELECT * FROM goal_contributions ORDER BY dateMillis DESC")
    fun getAllContributions(): Flow<List<GoalContributionEntity>>

    @Query("SELECT * FROM goal_contributions ORDER BY dateMillis DESC")
    suspend fun getAllContributionsSync(): List<GoalContributionEntity>

    @Query("SELECT * FROM goal_contributions WHERE goalId = :goalId ORDER BY dateMillis DESC")
    fun getContributionsForGoal(goalId: Long): Flow<List<GoalContributionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContribution(contribution: GoalContributionEntity): Long

    @Query("DELETE FROM goal_contributions")
    suspend fun deleteAllContributions()

    @Query("DELETE FROM goals")
    suspend fun deleteAllGoals()

    @Transaction
    suspend fun recordContributionAndAdjustGoal(
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ) {
        val goal = getGoalById(goalId) ?: return
        val delta = if (isWithdrawal) -amount else amount
        val newAmount = (goal.currentAmount + delta).coerceAtLeast(0L)
        insertContribution(
            GoalContributionEntity(
                goalId = goalId,
                contributorName = contributorName.trim(),
                amount = amount,
                isWithdrawal = isWithdrawal,
                dateMillis = dateMillis,
                notes = notes.trim()
            )
        )
        updateGoal(
            goal.copy(
                currentAmount = newAmount,
                isCompleted = goal.targetAmount > 0L && newAmount >= goal.targetAmount
            )
        )
    }
}
