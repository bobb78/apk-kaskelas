package com.example.data

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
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
    foreignKeys = [
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["kelasId"])
    ]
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
    val notes: String = "",
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
)

@Dao
interface CashOpnameDao {
    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM cash_opname ORDER BY createdAtMillis DESC, id DESC")
    fun getAllOpnames(): Flow<List<CashOpnameEntity>>

    @Query("SELECT * FROM cash_opname WHERE kelasId = :kelasId ORDER BY createdAtMillis DESC, id DESC")
    fun getAllOpnamesForClass(kelasId: Long): Flow<List<CashOpnameEntity>>

    @Query("SELECT * FROM cash_opname ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getAllOpnamesSync(): List<CashOpnameEntity>

    @Query("SELECT * FROM cash_opname WHERE kelasId = :kelasId ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getAllOpnamesForClassSync(kelasId: Long): List<CashOpnameEntity>

    @Query("SELECT * FROM cash_opname WHERE kelasId = :kelasId ORDER BY createdAtMillis DESC, id DESC LIMIT 1")
    suspend fun getLatestOpnameSync(kelasId: Long = 1L): CashOpnameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOpnameRaw(opname: CashOpnameEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOpnamesRaw(opnames: List<CashOpnameEntity>)

    @Transaction
    suspend fun insertOpname(opname: CashOpnameEntity): Long {
        ensureClassExistsInternal(opname.kelasId)
        return insertOpnameRaw(opname)
    }

    @Transaction
    suspend fun insertOpnames(opnames: List<CashOpnameEntity>) {
        opnames.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        insertOpnamesRaw(opnames)
    }

    @Query("DELETE FROM cash_opname")
    suspend fun deleteAllOpnames()

    @Query("DELETE FROM cash_opname WHERE kelasId = :kelasId")
    suspend fun deleteAllOpnamesForClass(kelasId: Long)
}

@Keep
@Entity(
    tableName = "book_lock_state",
    foreignKeys = [
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["kelasId"], unique = true)
    ]
)
data class BookLockEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val lockDateMillis: Long? = null,
    val lockedAtMillis: Long? = null,
    val lastReason: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
) {
    val isLocked: Boolean
        get() = lockDateMillis != null
}

@Dao
interface BookLockDao {
    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM book_lock_state WHERE kelasId = :kelasId LIMIT 1")
    fun observeBookLock(kelasId: Long = 1L): Flow<BookLockEntity?>

    @Query("SELECT * FROM book_lock_state WHERE kelasId = :kelasId LIMIT 1")
    suspend fun getBookLockSync(kelasId: Long = 1L): BookLockEntity?

    @Query("SELECT * FROM book_lock_state ORDER BY kelasId ASC")
    suspend fun getAllBookLocksSync(): List<BookLockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookLockRaw(state: BookLockEntity)

    @Transaction
    suspend fun upsertBookLock(state: BookLockEntity) {
        ensureClassExistsInternal(state.kelasId)
        val existing = getBookLockSync(state.kelasId)
        val toSave = if (existing != null) state.copy(id = existing.id) else state
        upsertBookLockRaw(toSave)
    }

    @Query("DELETE FROM book_lock_state")
    suspend fun deleteAllLockState()

    @Query("DELETE FROM book_lock_state WHERE kelasId = :kelasId")
    suspend fun deleteLockStateForClass(kelasId: Long)
}

@Keep
@Entity(
    tableName = "matrix_holidays",
    foreignKeys = [
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["kelasId"]),
        Index(value = ["kelasId", "yearMonth", "weekNumber"], unique = true)
    ]
)
data class MatrixHolidayEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    val yearMonth: String, // "YYYY-MM"
    val weekNumber: Int,   // 1..5
    val createdAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
)

@Keep
@Entity(
    tableName = "matrix_exemptions",
    foreignKeys = [
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["kelasId"]),
        Index(value = ["kelasId", "studentKey", "yearMonth"], unique = true)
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
    val createdAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
)

@Keep
@Entity(
    tableName = "member_dues_overrides",
    foreignKeys = [
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["kelasId"]),
        Index(value = ["kelasId", "studentKey"], unique = true)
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
    val updatedAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
)

@Dao
interface MatrixConfigDao {
    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM matrix_holidays ORDER BY yearMonth ASC, weekNumber ASC")
    fun observeHolidays(): Flow<List<MatrixHolidayEntity>>

    @Query("SELECT * FROM matrix_holidays WHERE kelasId = :kelasId ORDER BY yearMonth ASC, weekNumber ASC")
    fun observeHolidaysForClass(kelasId: Long): Flow<List<MatrixHolidayEntity>>

    @Query("SELECT * FROM matrix_holidays ORDER BY yearMonth ASC, weekNumber ASC")
    suspend fun getHolidaysSync(): List<MatrixHolidayEntity>

    @Query("SELECT * FROM matrix_holidays WHERE kelasId = :kelasId ORDER BY yearMonth ASC, weekNumber ASC")
    suspend fun getHolidaysForClassSync(kelasId: Long): List<MatrixHolidayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHolidayRaw(holiday: MatrixHolidayEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHolidaysRaw(holidays: List<MatrixHolidayEntity>)

    @Transaction
    suspend fun insertHoliday(holiday: MatrixHolidayEntity): Long {
        ensureClassExistsInternal(holiday.kelasId)
        return insertHolidayRaw(holiday)
    }

    @Transaction
    suspend fun insertHolidays(holidays: List<MatrixHolidayEntity>) {
        holidays.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        insertHolidaysRaw(holidays)
    }

    @Query("DELETE FROM matrix_holidays WHERE kelasId = :kelasId AND yearMonth = :yearMonth AND weekNumber = :weekNumber")
    suspend fun deleteHoliday(yearMonth: String, weekNumber: Int, kelasId: Long = 1L)

    @Query("DELETE FROM matrix_holidays")
    suspend fun deleteAllHolidays()

    @Query("DELETE FROM matrix_holidays WHERE kelasId = :kelasId")
    suspend fun deleteAllHolidaysForClass(kelasId: Long)

    @Query("SELECT * FROM matrix_exemptions ORDER BY yearMonth DESC, studentName ASC")
    fun observeExemptions(): Flow<List<MatrixExemptionEntity>>

    @Query("SELECT * FROM matrix_exemptions WHERE kelasId = :kelasId ORDER BY yearMonth DESC, studentName ASC")
    fun observeExemptionsForClass(kelasId: Long): Flow<List<MatrixExemptionEntity>>

    @Query("SELECT * FROM matrix_exemptions ORDER BY yearMonth DESC, studentName ASC")
    suspend fun getExemptionsSync(): List<MatrixExemptionEntity>

    @Query("SELECT * FROM matrix_exemptions WHERE kelasId = :kelasId ORDER BY yearMonth DESC, studentName ASC")
    suspend fun getExemptionsForClassSync(kelasId: Long): List<MatrixExemptionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExemptionRaw(exemption: MatrixExemptionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExemptionsRaw(exemptions: List<MatrixExemptionEntity>)

    @Transaction
    suspend fun insertExemption(exemption: MatrixExemptionEntity): Long {
        ensureClassExistsInternal(exemption.kelasId)
        return insertExemptionRaw(exemption)
    }

    @Transaction
    suspend fun insertExemptions(exemptions: List<MatrixExemptionEntity>) {
        exemptions.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        insertExemptionsRaw(exemptions)
    }

    @Query("DELETE FROM matrix_exemptions WHERE kelasId = :kelasId AND studentKey = :studentKey AND yearMonth = :yearMonth")
    suspend fun deleteExemption(studentKey: String, yearMonth: String, kelasId: Long = 1L)

    @Query("DELETE FROM matrix_exemptions")
    suspend fun deleteAllExemptions()

    @Query("DELETE FROM matrix_exemptions WHERE kelasId = :kelasId")
    suspend fun deleteAllExemptionsForClass(kelasId: Long)

    @Query("SELECT * FROM member_dues_overrides ORDER BY studentName ASC")
    fun observeOverrides(): Flow<List<MemberDuesOverrideEntity>>

    @Query("SELECT * FROM member_dues_overrides WHERE kelasId = :kelasId ORDER BY studentName ASC")
    fun observeOverridesForClass(kelasId: Long): Flow<List<MemberDuesOverrideEntity>>

    @Query("SELECT * FROM member_dues_overrides ORDER BY studentName ASC")
    suspend fun getOverridesSync(): List<MemberDuesOverrideEntity>

    @Query("SELECT * FROM member_dues_overrides WHERE kelasId = :kelasId ORDER BY studentName ASC")
    suspend fun getOverridesForClassSync(kelasId: Long): List<MemberDuesOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverrideRaw(overrideEntity: MemberDuesOverrideEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverridesRaw(overrides: List<MemberDuesOverrideEntity>)

    @Transaction
    suspend fun insertOverride(overrideEntity: MemberDuesOverrideEntity): Long {
        ensureClassExistsInternal(overrideEntity.kelasId)
        return insertOverrideRaw(overrideEntity)
    }

    @Transaction
    suspend fun insertOverrides(overrides: List<MemberDuesOverrideEntity>) {
        overrides.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        insertOverridesRaw(overrides)
    }

    @Query("DELETE FROM member_dues_overrides WHERE kelasId = :kelasId AND studentKey = :studentKey")
    suspend fun deleteOverride(studentKey: String, kelasId: Long = 1L)

    @Query("DELETE FROM member_dues_overrides")
    suspend fun deleteAllOverrides()

    @Query("DELETE FROM member_dues_overrides WHERE kelasId = :kelasId")
    suspend fun deleteAllOverridesForClass(kelasId: Long)
}
