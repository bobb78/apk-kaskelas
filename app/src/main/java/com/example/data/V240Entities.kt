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
import java.util.UUID

/**
 * Tracks sequential official receipt numbering per year per class (KK/YYYY/0001).
 */
@Keep
@Entity(
    tableName = "receipt_sequences",
    foreignKeys = [
        ForeignKey(
            entity = KelasEntity::class,
            parentColumns = ["id"],
            childColumns = ["kelasId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["kelasId"]),
        Index(value = ["kelasId", "year"], unique = true)
    ]
)
data class ReceiptSequenceEntity(
    val year: Int,
    val lastNumber: Int,
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
)

@Dao
interface ReceiptSequenceDao {
    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM receipt_sequences WHERE kelasId = :kelasId AND year = :year LIMIT 1")
    suspend fun getSequenceForYear(year: Int, kelasId: Long = 1L): ReceiptSequenceEntity?

    @Query("SELECT * FROM receipt_sequences ORDER BY kelasId ASC, year ASC")
    suspend fun getAllSequencesSync(): List<ReceiptSequenceEntity>

    @Query("SELECT * FROM receipt_sequences WHERE kelasId = :kelasId ORDER BY year ASC")
    suspend fun getAllSequencesForClassSync(kelasId: Long): List<ReceiptSequenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSequenceRaw(seq: ReceiptSequenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSequencesRaw(sequences: List<ReceiptSequenceEntity>)

    @Transaction
    suspend fun upsertSequence(seq: ReceiptSequenceEntity) {
        ensureClassExistsInternal(seq.kelasId)
        val existing = getSequenceForYear(seq.year, seq.kelasId)
        val toSave = if (existing != null && seq.id == 0L) seq.copy(id = existing.id) else seq
        upsertSequenceRaw(toSave)
    }

    @Transaction
    suspend fun insertSequences(sequences: List<ReceiptSequenceEntity>) {
        sequences.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        val normalized = sequences.map { seq ->
            val existing = getSequenceForYear(seq.year, seq.kelasId)
            if (existing != null && seq.id == 0L) seq.copy(id = existing.id) else seq
        }
        insertSequencesRaw(normalized)
    }

    @Query("DELETE FROM receipt_sequences")
    suspend fun deleteAllSequences()

    @Query("DELETE FROM receipt_sequences WHERE kelasId = :kelasId")
    suspend fun deleteAllSequencesForClass(kelasId: Long)
}

/**
 * Stores optional guardian WhatsApp number & daily billing tracking per student per class.
 * Strictly excluded from CSV, XLSX, PDF, PNG, HTML baca-saja, and text reports.
 */
@Keep
@Entity(
    tableName = "member_contacts",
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
data class MemberContactEntity(
    val studentKey: String,
    val studentName: String,
    @ColumnInfo(defaultValue = "''")
    val guardianWaNumber: String = "",
    @ColumnInfo(defaultValue = "''")
    val lastBilledDayKey: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
)

@Dao
interface MemberContactDao {
    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM member_contacts ORDER BY studentName ASC")
    fun observeAllContacts(): Flow<List<MemberContactEntity>>

    @Query("SELECT * FROM member_contacts WHERE kelasId = :kelasId ORDER BY studentName ASC")
    fun observeAllContactsForClass(kelasId: Long): Flow<List<MemberContactEntity>>

    @Query("SELECT * FROM member_contacts ORDER BY studentName ASC")
    suspend fun getAllContactsSync(): List<MemberContactEntity>

    @Query("SELECT * FROM member_contacts WHERE kelasId = :kelasId ORDER BY studentName ASC")
    suspend fun getAllContactsForClassSync(kelasId: Long): List<MemberContactEntity>

    @Query("SELECT * FROM member_contacts WHERE kelasId = :kelasId AND studentKey = :studentKey LIMIT 1")
    suspend fun getContactByKey(studentKey: String, kelasId: Long = 1L): MemberContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContactRaw(contact: MemberContactEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContactsRaw(contacts: List<MemberContactEntity>)

    @Transaction
    suspend fun upsertContact(contact: MemberContactEntity) {
        ensureClassExistsInternal(contact.kelasId)
        val existing = getContactByKey(contact.studentKey, contact.kelasId)
        val toSave = if (existing != null && contact.id == 0L) {
            contact.copy(id = existing.id, uuid = existing.uuid.ifBlank { contact.uuid })
        } else {
            contact
        }
        upsertContactRaw(toSave)
    }

    @Transaction
    suspend fun upsertContacts(contacts: List<MemberContactEntity>) {
        contacts.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        val normalized = contacts.map { c ->
            val existing = getContactByKey(c.studentKey, c.kelasId)
            if (existing != null && c.id == 0L) {
                c.copy(id = existing.id, uuid = existing.uuid.ifBlank { c.uuid })
            } else {
                c
            }
        }
        upsertContactsRaw(normalized)
    }

    @Query("UPDATE member_contacts SET lastBilledDayKey = :dayKey, updatedAtMillis = :updatedAt WHERE kelasId = :kelasId AND studentKey = :studentKey")
    suspend fun updateBilledDay(studentKey: String, dayKey: String, updatedAt: Long, kelasId: Long = 1L)

    @Query("DELETE FROM member_contacts WHERE kelasId = :kelasId AND studentKey = :studentKey")
    suspend fun deleteByStudentKey(studentKey: String, kelasId: Long = 1L)

    @Query("DELETE FROM member_contacts")
    suspend fun deleteAllContacts()

    @Query("DELETE FROM member_contacts WHERE kelasId = :kelasId")
    suspend fun deleteAllContactsForClass(kelasId: Long)
}
