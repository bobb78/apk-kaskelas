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
import java.util.UUID

/**
 * Tracks sequential official receipt numbering per year (KK/YYYY/0001).
 */
@Keep
@Entity(tableName = "receipt_sequences")
data class ReceiptSequenceEntity(
    @PrimaryKey
    val year: Int,
    val lastNumber: Int
)

@Dao
interface ReceiptSequenceDao {
    @Query("SELECT * FROM receipt_sequences WHERE year = :year LIMIT 1")
    suspend fun getSequenceForYear(year: Int): ReceiptSequenceEntity?

    @Query("SELECT * FROM receipt_sequences ORDER BY year ASC")
    suspend fun getAllSequencesSync(): List<ReceiptSequenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSequence(seq: ReceiptSequenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSequences(sequences: List<ReceiptSequenceEntity>)

    @Query("DELETE FROM receipt_sequences")
    suspend fun deleteAllSequences()
}

/**
 * Stores optional guardian WhatsApp number & daily billing tracking per student.
 * Strictly excluded from CSV, XLSX, PDF, PNG, and text reports.
 */
@Keep
@Entity(
    tableName = "member_contacts",
    indices = [Index(value = ["uuid"], unique = true)]
)
data class MemberContactEntity(
    @PrimaryKey
    val studentKey: String,
    val studentName: String,
    @ColumnInfo(defaultValue = "''")
    val guardianWaNumber: String = "",
    @ColumnInfo(defaultValue = "''")
    val lastBilledDayKey: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString()
)

@Dao
interface MemberContactDao {
    @Query("SELECT * FROM member_contacts ORDER BY studentName ASC")
    fun observeAllContacts(): Flow<List<MemberContactEntity>>

    @Query("SELECT * FROM member_contacts ORDER BY studentName ASC")
    suspend fun getAllContactsSync(): List<MemberContactEntity>

    @Query("SELECT * FROM member_contacts WHERE studentKey = :studentKey LIMIT 1")
    suspend fun getContactByKey(studentKey: String): MemberContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: MemberContactEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContacts(contacts: List<MemberContactEntity>)

    @Query("UPDATE member_contacts SET lastBilledDayKey = :dayKey, updatedAtMillis = :updatedAt WHERE studentKey = :studentKey")
    suspend fun updateBilledDay(studentKey: String, dayKey: String, updatedAt: Long)

    @Query("DELETE FROM member_contacts WHERE studentKey = :studentKey")
    suspend fun deleteByStudentKey(studentKey: String)

    @Query("DELETE FROM member_contacts")
    suspend fun deleteAllContacts()
}
