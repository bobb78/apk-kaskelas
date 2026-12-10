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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Keep
enum class AuditAction(val label: String) {
    BUAT("Buat"),
    UBAH("Ubah"),
    HAPUS("Hapus"),
    PULIHKAN("Pulihkan"),
    KUNCI("Tutup Buku"),
    BUKA_KUNCI("Buka Kunci"),
    OPNAME("Opname Kas");

    companion object {
        fun fromString(raw: String): AuditAction {
            return entries.find { it.name.equals(raw.trim(), ignoreCase = true) } ?: UBAH
        }
    }
}

@Keep
@Entity(
    tableName = "audit_log",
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
        Index(value = ["timestampMillis"]),
        Index(value = ["kelasId"]),
        Index(value = ["kelasId", "timestampMillis"])
    ]
)
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(defaultValue = "''")
    val uuid: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val entityType: String, // e.g. "TRANSAKSI", "TARGET_DANA", "SETORAN_TARGET", "OPNAME", "TUTUP_BUKU", "MATRIKS", "ANGGOTA", "BACKUP", "KELAS"
    val entityUuid: String = "",
    val action: String, // AuditAction.name
    val summary: String = "",
    val beforeJson: String = "",
    val afterJson: String = "",
    val reason: String = "",
    @ColumnInfo(defaultValue = "1")
    val kelasId: Long = 1L
) {
    val actionEnum: AuditAction
        get() = AuditAction.fromString(action)
}

/**
 * Append-only DAO: strictly exposes ONLY insert and read queries.
 * Intentionally omits @Update, @Delete, and any DELETE SQL statements.
 */
@Dao
interface AuditLogDao {

    @Query("INSERT OR IGNORE INTO kelas (id, uuid, nama, tahunAjaran, saldoAwal, archivedAt, createdAtMillis, updatedAtMillis) SELECT :kelasId, 'default-kelas-uuid-' || :kelasId, 'Kas Kelas', '2025/2026', 0, NULL, 0, 0 WHERE NOT EXISTS (SELECT 1 FROM kelas WHERE id = :kelasId)")
    suspend fun ensureClassExistsInternal(kelasId: Long = 1L)

    @Query("SELECT * FROM audit_log ORDER BY timestampMillis DESC, id DESC")
    fun getAllLogs(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_log WHERE kelasId = :kelasId ORDER BY timestampMillis DESC, id DESC")
    fun getAllLogsForClass(kelasId: Long): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_log ORDER BY timestampMillis DESC, id DESC")
    suspend fun getAllLogsSync(): List<AuditLogEntity>

    @Query("SELECT * FROM audit_log WHERE kelasId = :kelasId ORDER BY timestampMillis DESC, id DESC")
    suspend fun getAllLogsForClassSync(kelasId: Long): List<AuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLogRaw(log: AuditLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLogsRaw(logs: List<AuditLogEntity>)

    @Transaction
    suspend fun insertLog(log: AuditLogEntity): Long {
        ensureClassExistsInternal(log.kelasId)
        return insertLogRaw(log)
    }

    @Transaction
    suspend fun insertLogs(logs: List<AuditLogEntity>) {
        logs.map { it.kelasId }.distinct().forEach { ensureClassExistsInternal(it) }
        insertLogsRaw(logs)
    }
}

object AuditSnapshotCodec {
    private val idLocale = Locale.forLanguageTag("id-ID")

    fun txToJson(tx: TransactionEntity): String {
        val catDisplay = KasCategory.fromString(tx.category).displayName
        return JSONObject().apply {
            put("uuid", tx.uuid)
            put("jenis", if (tx.isIncome) "Pemasukan" else "Pengeluaran")
            put("nominal", tx.amount)
            put("keterangan", tx.title)
            put("kategori", catDisplay)
            put("tanggal", tx.dateMillis)
            put("siswa", tx.personName)
            put("catatan", tx.notes)
            put("terhapus", tx.deletedAt != null)
            put("lampiranNota", tx.receiptUri.isNotBlank())
        }.toString()
    }

    fun goalToJson(goal: GoalEntity): String {
        return JSONObject().apply {
            put("uuid", goal.uuid)
            put("judul", goal.title)
            put("target", goal.targetAmount)
            put("terkumpul", goal.currentAmount)
            put("kategori", goal.categoryLabel)
            put("selesai", goal.isCompleted)
        }.toString()
    }

    fun goalContributionToJson(contrib: GoalContributionEntity, goalTitle: String): String {
        return JSONObject().apply {
            put("uuid", contrib.uuid)
            put("targetDana", goalTitle)
            put("penyumbang", contrib.contributorName)
            put("nominal", contrib.amount)
            put("penarikan", contrib.isWithdrawal)
            put("tanggal", contrib.dateMillis)
            put("catatan", contrib.notes)
        }.toString()
    }

    fun opnameToJson(opname: CashOpnameEntity): String {
        return JSONObject().apply {
            put("uuid", opname.uuid)
            put("tanggal", opname.opnameDateMillis)
            put("kasFisik", opname.countedAmount)
            put("seharusnya", opname.expectedAmount)
            put("selisih", opname.differenceAmount)
            put("sertakanTargetDana", opname.includeGoals)
            put("catatan", opname.notes)
        }.toString()
    }

    fun lockToJson(lockDateMillis: Long?, reason: String): String {
        val fmt = SimpleDateFormat("dd MMM yyyy", idLocale)
        return JSONObject().apply {
            put("tanggalKunci", lockDateMillis?.let { fmt.format(Date(it)) } ?: "Terbuka")
            if (reason.isNotBlank()) put("alasan", reason)
        }.toString()
    }

    fun formatConciseDiff(entry: AuditLogEntity): List<String> {
        val beforeObj = runCatching {
            if (entry.beforeJson.isNotBlank()) JSONObject(entry.beforeJson) else null
        }.getOrNull()
        val afterObj = runCatching {
            if (entry.afterJson.isNotBlank()) JSONObject(entry.afterJson) else null
        }.getOrNull()

        val diffs = mutableListOf<String>()
        val dateFmt = SimpleDateFormat("dd MMM yyyy", idLocale)

        fun formatValue(key: String, raw: Any?): String {
            if (raw == null || raw == JSONObject.NULL) return "-"
            return when (key) {
                "nominal", "target", "terkumpul", "kasFisik", "seharusnya", "selisih" -> {
                    val num = (raw as? Number)?.toLong() ?: raw.toString().toLongOrNull()
                    if (num != null) formatRupiah(num).replace("Rp ", "Rp") else raw.toString()
                }
                "tanggal" -> {
                    val millis = (raw as? Number)?.toLong() ?: raw.toString().toLongOrNull()
                    if (millis != null && millis > 0L) dateFmt.format(Date(millis)) else raw.toString()
                }
                "terhapus" -> if (raw == true) "Di Tong Sampah" else "Aktif"
                "penarikan" -> if (raw == true) "Penarikan" else "Setoran"
                "sertakanTargetDana" -> if (raw == true) "Ya" else "Tidak"
                "lampiranNota" -> if (raw == true) "Ada" else "Tidak ada"
                else -> raw.toString().ifBlank { "-" }
            }
        }

        fun labelForKey(key: String): String = when (key) {
            "nominal" -> "Nominal"
            "keterangan" -> "Keterangan"
            "jenis" -> "Jenis"
            "kategori" -> "Kategori"
            "tanggal" -> "Tanggal"
            "siswa" -> "Siswa/PIC"
            "catatan" -> "Catatan"
            "terhapus" -> "Status"
            "lampiranNota" -> "Foto Nota"
            "judul" -> "Judul"
            "target" -> "Target"
            "terkumpul" -> "Terkumpul"
            "kasFisik" -> "Kas Fisik"
            "seharusnya" -> "Seharusnya"
            "selisih" -> "Selisih"
            "tanggalKunci" -> "Tanggal Kunci"
            "alasan" -> "Alasan"
            "minggu" -> "Minggu"
            "periode" -> "Periode"
            else -> key.replaceFirstChar { it.uppercase() }
        }

        val skipKeys = setOf("uuid")
        if (beforeObj != null && afterObj != null) {
            val allKeys = linkedSetOf<String>()
            beforeObj.keys().forEach { if (it !in skipKeys) allKeys.add(it) }
            afterObj.keys().forEach { if (it !in skipKeys) allKeys.add(it) }
            for (k in allKeys) {
                val oldVal = if (beforeObj.has(k)) formatValue(k, beforeObj.opt(k)) else "-"
                val newVal = if (afterObj.has(k)) formatValue(k, afterObj.opt(k)) else "-"
                if (oldVal != newVal) {
                    diffs.add("${labelForKey(k)} $oldVal → $newVal")
                }
            }
        } else if (afterObj != null) {
            val keys = listOf("nominal", "kasFisik", "seharusnya", "selisih", "target", "tanggal", "siswa", "tanggalKunci", "alasan")
            for (k in keys) {
                if (afterObj.has(k)) {
                    val v = formatValue(k, afterObj.opt(k))
                    if (v != "-") diffs.add("${labelForKey(k)}: $v")
                }
            }
        } else if (beforeObj != null) {
            val keys = listOf("nominal", "keterangan", "tanggal", "siswa", "tanggalKunci")
            for (k in keys) {
                if (beforeObj.has(k)) {
                    val v = formatValue(k, beforeObj.opt(k))
                    if (v != "-") diffs.add("${labelForKey(k)}: $v")
                }
            }
        }

        if (entry.reason.isNotBlank() && diffs.none { it.startsWith("Alasan:") }) {
            diffs.add("Alasan: ${entry.reason}")
        }
        return diffs
    }
}
