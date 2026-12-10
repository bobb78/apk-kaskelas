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

    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM goals ORDER BY isCompleted ASC, createdAtMillis DESC")
    fun getAllGoals(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals WHERE kelasId = :kelasId ORDER BY isCompleted ASC, createdAtMillis DESC")
    fun getAllGoalsForClass(kelasId: Long): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals ORDER BY createdAtMillis DESC")
    suspend fun getAllGoalsSync(): List<GoalEntity>

    @Query("SELECT * FROM goals WHERE kelasId = :kelasId ORDER BY createdAtMillis DESC")
    suspend fun getAllGoalsForClassSync(kelasId: Long): List<GoalEntity>

    @Query("SELECT * FROM goals WHERE id = :id LIMIT 1")
    suspend fun getGoalById(id: Long): GoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoalRaw(goal: GoalEntity): Long

    @Transaction
    suspend fun insertGoal(goal: GoalEntity): Long {
        ensureClassExistsInternal(goal.kelasId)
        return insertGoalRaw(goal)
    }

    @Update
    suspend fun updateGoal(goal: GoalEntity)

    @Delete
    suspend fun deleteGoal(goal: GoalEntity)

    @Query("SELECT * FROM goal_contributions ORDER BY dateMillis DESC")
    fun getAllContributions(): Flow<List<GoalContributionEntity>>

    @Query("SELECT * FROM goal_contributions WHERE kelasId = :kelasId ORDER BY dateMillis DESC")
    fun getAllContributionsForClass(kelasId: Long): Flow<List<GoalContributionEntity>>

    @Query("SELECT * FROM goal_contributions ORDER BY dateMillis DESC")
    suspend fun getAllContributionsSync(): List<GoalContributionEntity>

    @Query("SELECT * FROM goal_contributions WHERE kelasId = :kelasId ORDER BY dateMillis DESC")
    suspend fun getAllContributionsForClassSync(kelasId: Long): List<GoalContributionEntity>

    @Query("SELECT * FROM goal_contributions WHERE goalId = :goalId ORDER BY dateMillis DESC")
    fun getContributionsForGoal(goalId: Long): Flow<List<GoalContributionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContributionRaw(contribution: GoalContributionEntity): Long

    @Transaction
    suspend fun insertContribution(contribution: GoalContributionEntity): Long {
        ensureClassExistsInternal(contribution.kelasId)
        return insertContributionRaw(contribution)
    }

    @Query("DELETE FROM goal_contributions")
    suspend fun deleteAllContributions()

    @Query("DELETE FROM goal_contributions WHERE kelasId = :kelasId")
    suspend fun deleteAllContributionsForClass(kelasId: Long)

    @Query("DELETE FROM goals")
    suspend fun deleteAllGoals()

    @Query("DELETE FROM goals WHERE kelasId = :kelasId")
    suspend fun deleteAllGoalsForClass(kelasId: Long)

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
                notes = notes.trim(),
                kelasId = goal.kelasId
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
