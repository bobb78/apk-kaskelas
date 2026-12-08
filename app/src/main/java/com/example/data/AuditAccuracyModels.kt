package com.example.data

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import java.util.UUID

/**
 * Denominations supported in Cash Opname (Rupiah banknotes & coins).
 */
@Keep
data class CashOpnameDenominations(
    val d100000: Int = 0,
    val d50000: Int = 0,
    val d20000: Int = 0,
    val d10000: Int = 0,
    val d5000: Int = 0,
    val d2000: Int = 0,
    val d1000: Int = 0,
    val c1000: Int = 0,
    val c500: Int = 0,
    val c200: Int = 0,
    val c100: Int = 0
) {
    val totalAmount: Long
        get() = d100000.coerceAtLeast(0) * 100_000L +
            d50000.coerceAtLeast(0) * 50_000L +
            d20000.coerceAtLeast(0) * 20_000L +
            d10000.coerceAtLeast(0) * 10_000L +
            d5000.coerceAtLeast(0) * 5_000L +
            d2000.coerceAtLeast(0) * 2_000L +
            d1000.coerceAtLeast(0) * 1_000L +
            c1000.coerceAtLeast(0) * 1_000L +
            c500.coerceAtLeast(0) * 500L +
            c200.coerceAtLeast(0) * 200L +
            c100.coerceAtLeast(0) * 100L

    fun toJsonString(): String = JSONObject().apply {
        put("d100000", d100000)
        put("d50000", d50000)
        put("d20000", d20000)
        put("d10000", d10000)
        put("d5000", d5000)
        put("d2000", d2000)
        put("d1000", d1000)
        put("c1000", c1000)
        put("c500", c500)
        put("c200", c200)
        put("c100", c100)
    }.toString()

    companion object {
        fun fromJson(raw: String): CashOpnameDenominations {
            if (raw.isBlank()) return CashOpnameDenominations()
            return runCatching {
                val o = JSONObject(raw)
                CashOpnameDenominations(
                    d100000 = o.optInt("d100000", 0).coerceAtLeast(0),
                    d50000 = o.optInt("d50000", 0).coerceAtLeast(0),
                    d20000 = o.optInt("d20000", 0).coerceAtLeast(0),
                    d10000 = o.optInt("d10000", 0).coerceAtLeast(0),
                    d5000 = o.optInt("d5000", 0).coerceAtLeast(0),
                    d2000 = o.optInt("d2000", 0).coerceAtLeast(0),
                    d1000 = o.optInt("d1000", 0).coerceAtLeast(0),
                    c1000 = o.optInt("c1000", 0).coerceAtLeast(0),
                    c500 = o.optInt("c500", 0).coerceAtLeast(0),
                    c200 = o.optInt("c200", 0).coerceAtLeast(0),
                    c100 = o.optInt("c100", 0).coerceAtLeast(0)
                )
            }.getOrDefault(CashOpnameDenominations())
        }
    }
}

@Keep
@Entity(
    tableName = "cash_opname",
    indices = [Index(value = ["uuid"], unique = true)]
)
data class CashOpnameEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    val opnameDateMillis: Long = System.currentTimeMillis(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val countedAmount: Long,
    val expectedAmount: Long,
    val differenceAmount: Long, // countedAmount - expectedAmount
    val includeGoals: Boolean = true,
    val goalsBalanceAtTime: Long = 0L,
    val cashBalanceAtTime: Long = 0L,
    val denominationJson: String = "",
    val isManualTotal: Boolean = false,
    val notes: String = ""
)

@Dao
interface CashOpnameDao {
    @Query("SELECT * FROM cash_opname ORDER BY createdAtMillis DESC, id DESC")
    fun getAllOpnames(): Flow<List<CashOpnameEntity>>

    @Query("SELECT * FROM cash_opname ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getAllOpnamesSync(): List<CashOpnameEntity>

    @Query("SELECT * FROM cash_opname ORDER BY createdAtMillis DESC, id DESC LIMIT 1")
    suspend fun getLatestOpnameSync(): CashOpnameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOpname(opname: CashOpnameEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOpnames(opnames: List<CashOpnameEntity>)

    @Query("DELETE FROM cash_opname")
    suspend fun deleteAllOpnames()
}

@Keep
@Entity(tableName = "book_lock_state")
data class BookLockEntity(
    @PrimaryKey
    val id: Int = 1,
    val lockDateMillis: Long? = null,
    val lockedAtMillis: Long? = null,
    val lastReason: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val isLocked: Boolean
        get() = lockDateMillis != null
}

@Dao
interface BookLockDao {
    @Query("SELECT * FROM book_lock_state WHERE id = 1 LIMIT 1")
    fun observeBookLock(): Flow<BookLockEntity?>

    @Query("SELECT * FROM book_lock_state WHERE id = 1 LIMIT 1")
    suspend fun getBookLockSync(): BookLockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookLock(state: BookLockEntity)

    @Query("DELETE FROM book_lock_state")
    suspend fun deleteAllLockState()
}

@Keep
@Entity(
    tableName = "matrix_holidays",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["yearMonth", "weekNumber"], unique = true)
    ]
)
data class MatrixHolidayEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    val yearMonth: String, // "YYYY-MM"
    val weekNumber: Int,   // 1..5
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Keep
@Entity(
    tableName = "matrix_exemptions",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["studentKey", "yearMonth"], unique = true)
    ]
)
data class MatrixExemptionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    val studentKey: String,
    val studentName: String,
    val yearMonth: String, // "YYYY-MM"
    val reason: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Keep
@Entity(
    tableName = "member_dues_overrides",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["studentKey"], unique = true)
    ]
)
data class MemberDuesOverrideEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    val studentKey: String,
    val studentName: String,
    val customMonthlyAmount: Long,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface MatrixConfigDao {
    @Query("SELECT * FROM matrix_holidays ORDER BY yearMonth ASC, weekNumber ASC")
    fun observeHolidays(): Flow<List<MatrixHolidayEntity>>

    @Query("SELECT * FROM matrix_holidays ORDER BY yearMonth ASC, weekNumber ASC")
    suspend fun getHolidaysSync(): List<MatrixHolidayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHoliday(holiday: MatrixHolidayEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHolidays(holidays: List<MatrixHolidayEntity>)

    @Query("DELETE FROM matrix_holidays WHERE yearMonth = :yearMonth AND weekNumber = :weekNumber")
    suspend fun deleteHoliday(yearMonth: String, weekNumber: Int)

    @Query("DELETE FROM matrix_holidays")
    suspend fun deleteAllHolidays()

    @Query("SELECT * FROM matrix_exemptions ORDER BY yearMonth DESC, studentName ASC")
    fun observeExemptions(): Flow<List<MatrixExemptionEntity>>

    @Query("SELECT * FROM matrix_exemptions ORDER BY yearMonth DESC, studentName ASC")
    suspend fun getExemptionsSync(): List<MatrixExemptionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExemption(exemption: MatrixExemptionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExemptions(exemptions: List<MatrixExemptionEntity>)

    @Query("DELETE FROM matrix_exemptions WHERE studentKey = :studentKey AND yearMonth = :yearMonth")
    suspend fun deleteExemption(studentKey: String, yearMonth: String)

    @Query("DELETE FROM matrix_exemptions")
    suspend fun deleteAllExemptions()

    @Query("SELECT * FROM member_dues_overrides ORDER BY studentName ASC")
    fun observeOverrides(): Flow<List<MemberDuesOverrideEntity>>

    @Query("SELECT * FROM member_dues_overrides ORDER BY studentName ASC")
    suspend fun getOverridesSync(): List<MemberDuesOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverride(overrideEntity: MemberDuesOverrideEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverrides(overrides: List<MemberDuesOverrideEntity>)

    @Query("DELETE FROM member_dues_overrides WHERE studentKey = :studentKey")
    suspend fun deleteOverride(studentKey: String)

    @Query("DELETE FROM member_dues_overrides")
    suspend fun deleteAllOverrides()
}
