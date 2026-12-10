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
import androidx.room.Update
import com.example.reminder.GuardianPhoneHelper
import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import java.util.UUID

fun defaultAcademicYear(nowMillis: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH) // 0 = Jan, 6 = Jul
    return if (month >= Calendar.JULY) {
        "$year/${year + 1}"
    } else {
        "${year - 1}/$year"
    }
}

@Keep
@Entity(
    tableName = "kelas",
    indices = [Index(value = ["uuid"], unique = true)]
)
data class KelasEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    val nama: String = "Kas Kelas",
    @ColumnInfo(defaultValue = "'2025/2026'")
    val tahunAjaran: String = defaultAcademicYear(),
    @ColumnInfo(defaultValue = "0")
    val saldoAwal: Long = 0L,
    @ColumnInfo(defaultValue = "NULL")
    val archivedAt: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val isArchived: Boolean
        get() = archivedAt != null

    val displayTitle: String
        get() = if (tahunAjaran.isNotBlank()) "$nama ($tahunAjaran)" else nama
}

@Keep
@Entity(
    tableName = "class_settings",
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
        Index(value = ["kelasId"], unique = true)
    ]
)
data class ClassSettingsEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L,
    @ColumnInfo(defaultValue = "''")
    val namaSekolah: String = "",
    @ColumnInfo(defaultValue = "10000")
    val monthlyTargetAmount: Long = 10_000L,
    @ColumnInfo(defaultValue = "'Mohon segera melunasi iuran kas kelas bulan ini.'")
    val customNote: String = "Mohon segera melunasi iuran kas kelas bulan ini.",
    @ColumnInfo(defaultValue = "0")
    val showWeek5: Boolean = false,
    @ColumnInfo(defaultValue = "''")
    val personalWaTemplate: String = GuardianPhoneHelper.DEFAULT_PERSONAL_WA_TEMPLATE,
    @ColumnInfo(defaultValue = "'Bendahara Kelas'")
    val treasurerNameLabel: String = "Bendahara Kelas",
    @ColumnInfo(defaultValue = "'Ketua Kelas'")
    val presidentNameLabel: String = "Ketua Kelas",
    @ColumnInfo(defaultValue = "''")
    val treasurerSignaturePath: String = "",
    @ColumnInfo(defaultValue = "''")
    val presidentSignaturePath: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Keep
@Entity(
    tableName = "members",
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
data class MemberEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L,
    val studentKey: String,
    val studentName: String,
    @ColumnInfo(defaultValue = "1")
    val isActive: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface KelasDao {
    @Query("SELECT * FROM kelas ORDER BY (archivedAt IS NOT NULL) ASC, createdAtMillis ASC, id ASC")
    fun observeAllClasses(): Flow<List<KelasEntity>>

    @Query("SELECT * FROM kelas ORDER BY (archivedAt IS NOT NULL) ASC, createdAtMillis ASC, id ASC")
    suspend fun getAllClassesSync(): List<KelasEntity>

    @Query("SELECT * FROM kelas WHERE archivedAt IS NULL ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getActiveClassesSync(): List<KelasEntity>

    @Query("SELECT * FROM kelas WHERE id = :id LIMIT 1")
    fun observeClassById(id: Long): Flow<KelasEntity?>

    @Query("SELECT * FROM kelas WHERE id = :id LIMIT 1")
    suspend fun getClassById(id: Long): KelasEntity?

    @Query("SELECT * FROM kelas WHERE uuid = :uuid LIMIT 1")
    suspend fun getClassByUuid(uuid: String): KelasEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClass(kelas: KelasEntity): Long

    @Update
    suspend fun updateClass(kelas: KelasEntity)

    @Query("UPDATE kelas SET archivedAt = :archivedAt, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateArchivedAt(id: Long, archivedAt: Long?, updatedAt: Long)

    @Query("DELETE FROM kelas WHERE id = :id")
    suspend fun deleteClassById(id: Long)
}

@Dao
interface ClassSettingsDao {
    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM class_settings WHERE kelasId = :kelasId LIMIT 1")
    fun observeSettingsForClass(kelasId: Long = 1L): Flow<ClassSettingsEntity?>

    @Query("SELECT * FROM class_settings WHERE kelasId = :kelasId LIMIT 1")
    suspend fun getSettingsForClassSync(kelasId: Long = 1L): ClassSettingsEntity?

    @Query("SELECT * FROM class_settings ORDER BY kelasId ASC")
    suspend fun getAllSettingsSync(): List<ClassSettingsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettingsRaw(settings: ClassSettingsEntity): Long

    @Transaction
    suspend fun upsertSettings(settings: ClassSettingsEntity): Long {
        ensureClassExistsInternal(settings.kelasId)
        val existing = getSettingsForClassSync(settings.kelasId)
        val toSave = if (existing != null && settings.id == 0L) {
            settings.copy(id = existing.id, uuid = existing.uuid.ifBlank { settings.uuid })
        } else {
            settings
        }
        return upsertSettingsRaw(toSave)
    }

    @Query("DELETE FROM class_settings")
    suspend fun deleteAllSettings()
}

@Dao
interface MemberDao {
    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM members WHERE kelasId = :kelasId ORDER BY isActive DESC, studentName ASC")
    fun observeMembersForClass(kelasId: Long = 1L): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE kelasId = :kelasId AND isActive = 1 ORDER BY studentName ASC")
    fun observeActiveMembersForClass(kelasId: Long = 1L): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE kelasId = :kelasId ORDER BY isActive DESC, studentName ASC")
    suspend fun getMembersForClassSync(kelasId: Long = 1L): List<MemberEntity>

    @Query("SELECT * FROM members WHERE kelasId = :kelasId AND isActive = 1 ORDER BY studentName ASC")
    suspend fun getActiveMembersForClassSync(kelasId: Long = 1L): List<MemberEntity>

    @Query("SELECT * FROM members ORDER BY kelasId ASC, studentName ASC")
    suspend fun getAllMembersAllClassesSync(): List<MemberEntity>

    @Query("SELECT * FROM members WHERE kelasId = :kelasId AND studentKey = :studentKey LIMIT 1")
    suspend fun getMemberByKey(studentKey: String, kelasId: Long = 1L): MemberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemberRaw(member: MemberEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembersRaw(members: List<MemberEntity>)

    @Transaction
    suspend fun upsertMember(member: MemberEntity): Long {
        ensureClassExistsInternal(member.kelasId)
        val existing = getMemberByKey(member.studentKey, member.kelasId)
        val toSave = if (existing != null && member.id == 0L) {
            member.copy(
                id = existing.id,
                uuid = existing.uuid.ifBlank { member.uuid },
                createdAtMillis = existing.createdAtMillis
            )
        } else {
            member
        }
        return insertMemberRaw(toSave)
    }

    @Transaction
    suspend fun upsertMembers(members: List<MemberEntity>) {
        members.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        val normalized = members.map { m ->
            val existing = getMemberByKey(m.studentKey, m.kelasId)
            if (existing != null && m.id == 0L) {
                m.copy(
                    id = existing.id,
                    uuid = existing.uuid.ifBlank { m.uuid },
                    createdAtMillis = existing.createdAtMillis
                )
            } else {
                m
            }
        }
        if (normalized.isNotEmpty()) insertMembersRaw(normalized)
    }

    @Query("UPDATE members SET isActive = :isActive, updatedAtMillis = :updatedAt WHERE kelasId = :kelasId AND studentKey = :studentKey")
    suspend fun setMemberActiveStatus(kelasId: Long, studentKey: String, isActive: Boolean, updatedAt: Long)

    @Query("DELETE FROM members WHERE kelasId = :kelasId AND studentKey = :studentKey")
    suspend fun deleteMemberByKey(kelasId: Long, studentKey: String)

    @Query("DELETE FROM members WHERE kelasId = :kelasId")
    suspend fun deleteMembersForClass(kelasId: Long)

    @Query("DELETE FROM members")
    suspend fun deleteAllMembers()
}
