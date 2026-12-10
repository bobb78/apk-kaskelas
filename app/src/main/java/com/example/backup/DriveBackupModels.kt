package com.example.backup

import android.os.Build
import androidx.annotation.Keep
import com.example.data.AuditAction
import com.example.data.AuditLogEntity
import com.example.data.BookLockEntity
import com.example.data.CashOpnameEntity
import com.example.data.ClassSettingsEntity
import com.example.data.GoalContributionEntity
import com.example.data.GoalEntity
import com.example.data.GoalPresetCategory
import com.example.data.KasCategory
import com.example.data.KelasEntity
import com.example.data.MatrixExemptionEntity
import com.example.data.MatrixHolidayEntity
import com.example.data.MemberContactEntity
import com.example.data.MemberDuesOverrideEntity
import com.example.data.MemberEntity
import com.example.data.ReceiptSequenceEntity
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.data.defaultAcademicYear
import com.example.reminder.GuardianPhoneHelper
import com.example.reminder.ReminderSettings
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Calendar
import java.util.UUID

@Keep
enum class BackupErrorType(val label: String) {
    NONE(""),
    NOT_SIGNED_IN("Belum login ke akun Google Drive."),
    TOKEN_EXPIRED("Sesi / token Google Drive habis, silakan login ulang."),
    NO_WIFI("Mode Hanya Wi-Fi aktif. Hubungkan ke Wi-Fi untuk mencadangkan."),
    NO_NETWORK("Tidak ada koneksi internet."),
    DRIVE_FULL("Penyimpanan Google Drive penuh."),
    CORRUPTED_FILE("File backup rusak atau checksum tidak cocok."),
    WRONG_PASSWORD("Password enkripsi salah."),
    UNKNOWN("Terjadi kesalahan saat mencadangkan data.")
}

@Keep
data class KasBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val accountEmail: String = "",
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
    val transactions: List<TransactionEntity>,
    val studentRoster: List<String>,
    val reminderSettings: ReminderSettings,
    val isDarkTheme: Boolean = false,
    val goals: List<GoalEntity> = emptyList(),
    val goalContributions: List<GoalContributionEntity> = emptyList(),
    val bundledPhotoPathsByTxUuid: Map<String, String> = emptyMap(),
    val dbSchemaVersion: Int = CURRENT_DB_SCHEMA_VERSION,
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val cashOpnames: List<CashOpnameEntity> = emptyList(),
    val bookLock: BookLockEntity? = null,
    val matrixHolidays: List<MatrixHolidayEntity> = emptyList(),
    val matrixExemptions: List<MatrixExemptionEntity> = emptyList(),
    val memberOverrides: List<MemberDuesOverrideEntity> = emptyList(),
    val receiptSequences: List<ReceiptSequenceEntity> = emptyList(),
    val memberContacts: List<MemberContactEntity> = emptyList(),
    val classes: List<KelasEntity> = emptyList(),
    val classSettings: List<ClassSettingsEntity> = emptyList(),
    val members: List<MemberEntity> = emptyList(),
    val bookLocks: List<BookLockEntity> = emptyList(),
    val bundledSignaturePathsByKey: Map<String, String> = emptyMap()
) {
    val activeTransactions: List<TransactionEntity>
        get() = com.example.data.KasDomainCalculator.filterTransactions(transactions)

    val totalSaldoAwal: Long
        get() = classes.sumOf { it.saldoAwal }

    val totalIncome: Long
        get() = com.example.data.KasDomainCalculator.computeMultiClassSummary(transactions, classes).totalIncome

    val totalExpense: Long
        get() = com.example.data.KasDomainCalculator.computeMultiClassSummary(transactions, classes).totalExpense

    val balance: Long
        get() = com.example.data.KasDomainCalculator.computeMultiClassSummary(transactions, classes).balance

    companion object {
        const val CURRENT_SCHEMA_VERSION = 5
        const val CURRENT_DB_SCHEMA_VERSION = 7
    }
}

@Keep
data class BackupManifest(
    val format: String = "KasKelasBackupZip",
    val formatVersion: Int = 1,
    val appVersion: String = "3.0.1",
    val appVersionCode: Int = 8,
    val schemaVersion: Int = KasBackupPayload.CURRENT_SCHEMA_VERSION,
    val dbSchemaVersion: Int = KasBackupPayload.CURRENT_DB_SCHEMA_VERSION,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val transactionCount: Int = 0,
    val goalCount: Int = 0,
    val goalContributionCount: Int = 0,
    val rosterCount: Int = 0,
    val photoCount: Int = 0,
    val checksums: Map<String, String> = emptyMap(),
    val auditLogCount: Int = 0,
    val opnameCount: Int = 0,
    val isBookLocked: Boolean = false,
    val classCount: Int = 0,
    val memberCount: Int = 0,
    val signatureCount: Int = 0
)

@Keep
data class LocalBackupFileInfo(
    val fileName: String,
    val filePath: String,
    val modifiedTimeMillis: Long,
    val sizeBytes: Long,
    val isEncrypted: Boolean
)

@Keep
data class ModePreviewCounts(
    val transactionsAdded: Int = 0,
    val transactionsReplaced: Int = 0,
    val transactionsSkipped: Int = 0,
    val goalsAdded: Int = 0,
    val goalsReplaced: Int = 0,
    val goalsSkipped: Int = 0,
    val contributionsAdded: Int = 0,
    val contributionsReplaced: Int = 0,
    val contributionsSkipped: Int = 0,
    val rosterAdded: Int = 0,
    val rosterReplaced: Int = 0,
    val rosterSkipped: Int = 0,
    val resultingBalance: Long = 0L
)

@Keep
data class RestorePreviewSummary(
    val sourceLabel: String,
    val isZipArchive: Boolean,
    val isEncrypted: Boolean,
    val backupSchemaVersion: Int,
    val backupAppVersion: String?,
    val backupCreatedAtMillis: Long,
    val totalTransactionsInBackup: Int,
    val totalGoalsInBackup: Int,
    val totalContributionsInBackup: Int,
    val totalRosterInBackup: Int,
    val photosCount: Int,
    val dateRangeStartMillis: Long?,
    val dateRangeEndMillis: Long?,
    val mergePreview: ModePreviewCounts,
    val replacePreview: ModePreviewCounts,
    val classesCount: Int = 0,
    val signaturesCount: Int = 0
)

@Keep
data class DriveBackupMetadata(
    val fileId: String,
    val fileName: String,
    val modifiedTimeMillis: Long,
    val sizeBytes: Long,
    val transactionCount: Int? = null,
    val rosterCount: Int? = null,
    val balance: Long? = null
)

@Keep
data class DriveBackupSettings(
    val autoBackupEnabled: Boolean = false,
    val intervalHours: Int = 24,
    val wifiOnly: Boolean = false,
    val syncOnDataChange: Boolean = true,
    val connectedEmail: String? = null,
    val lastBackupMillis: Long = 0L,
    val lastBackupStatus: String = "Belum pernah dicadangkan",
    val lastBackupFileId: String? = null,
    val lastBackedUpTransactionCount: Int = 0,
    val lastRestoreMillis: Long = 0L,
    val localLastAttemptAt: Long = 0L,
    val localLastSuccessAt: Long = 0L,
    val localLastError: String? = null,
    val driveLastAttemptAt: Long = 0L,
    val driveLastSuccessAt: Long = 0L,
    val driveLastError: String? = null,
    val driveErrorType: BackupErrorType = BackupErrorType.NONE
) {
    val isConnected: Boolean
        get() = !connectedEmail.isNullOrBlank()

    val effectiveLastSuccessAt: Long
        get() = maxOf(lastBackupMillis, localLastSuccessAt, driveLastSuccessAt)

    val effectiveLastAttemptAt: Long
        get() = maxOf(localLastAttemptAt, driveLastAttemptAt, lastBackupMillis)
}

@Keep
enum class RestoreMode(val title: String, val description: String) {
    MERGE_MISSING(
        title = "Gabungkan Data (Aman)",
        description = "Tambahkan transaksi & anggota dari cadangan tanpa menghapus data lokal saat ini."
    ),
    REPLACE_ALL(
        title = "Ganti Semua Data Lokal",
        description = "Cocok untuk perangkat baru/instal ulang: ganti data lokal dengan isi file cadangan."
    )
}

@Keep
data class RestoreSummary(
    val restoredTransactionsCount: Int,
    val skippedDuplicateCount: Int,
    val totalLocalTransactionsAfter: Int,
    val restoredRosterCount: Int,
    val backupTimestampMillis: Long,
    val mode: RestoreMode,
    val restoredGoalsCount: Int = 0,
    val totalLocalGoalsAfter: Int = 0,
    val restoredPhotosCount: Int = 0
)

@Keep
data class BackupUiState(
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val remoteBackup: DriveBackupMetadata? = null,
    val remoteBackupsList: List<DriveBackupMetadata> = emptyList(),
    val localBackupsList: List<LocalBackupFileInfo> = emptyList(),
    val needsReauth: Boolean = false
)

@Keep
object BackupJsonCodec {

    fun encodePayload(payload: KasBackupPayload): String {
        val classUuidById = payload.classes.associate { it.id to it.uuid }
        val root = JSONObject().apply {
            put("schemaVersion", payload.schemaVersion)
            put("dbSchemaVersion", payload.dbSchemaVersion)
            put("appName", "Kas Kelas")
            put("exportedAtMillis", payload.exportedAtMillis)
            put("accountEmail", payload.accountEmail)
            put("deviceModel", payload.deviceModel)
            put("summary", JSONObject().apply {
                put("classesCount", payload.classes.size)
                put("membersCount", payload.members.size)
                put("transactionCount", payload.activeTransactions.size)
                put("trashedCount", payload.transactions.count { it.isDeleted })
                put("rosterCount", payload.studentRoster.size)
                put("goalsCount", payload.goals.size)
                put("goalContributionsCount", payload.goalContributions.size)
                put("auditLogCount", payload.auditLogs.size)
                put("opnameCount", payload.cashOpnames.size)
                put("totalSaldoAwal", payload.totalSaldoAwal)
                put("totalIncome", payload.totalIncome)
                put("totalExpense", payload.totalExpense)
                put("balance", payload.balance)
            })
            put("isDarkTheme", payload.isDarkTheme)

            // v3.0.0 multi-class metadata
            val classesArray = JSONArray()
            payload.classes.forEach { k ->
                classesArray.put(JSONObject().apply {
                    put("id", k.id)
                    put("uuid", k.uuid)
                    put("nama", k.nama)
                    put("tahunAjaran", k.tahunAjaran)
                    put("saldoAwal", k.saldoAwal)
                    if (k.archivedAt != null) {
                        put("archivedAt", k.archivedAt)
                    } else {
                        put("archivedAt", JSONObject.NULL)
                    }
                    put("createdAtMillis", k.createdAtMillis)
                    put("updatedAtMillis", k.updatedAtMillis)
                })
            }
            put("classes", classesArray)

            val settingsArray = JSONArray()
            payload.classSettings.forEach { cs ->
                val clsUuid = classUuidById[cs.kelasId].orEmpty()
                settingsArray.put(JSONObject().apply {
                    put("id", cs.id)
                    put("uuid", cs.uuid)
                    put("kelasId", cs.kelasId)
                    if (clsUuid.isNotBlank()) put("classUuid", clsUuid)
                    put("namaSekolah", cs.namaSekolah)
                    put("monthlyTargetAmount", cs.monthlyTargetAmount)
                    put("customNote", cs.customNote)
                    put("showWeek5", cs.showWeek5)
                    put("personalWaTemplate", cs.personalWaTemplate)
                    put("treasurerNameLabel", cs.treasurerNameLabel)
                    put("presidentNameLabel", cs.presidentNameLabel)
                    put("treasurerSignaturePath", cs.treasurerSignaturePath)
                    put("presidentSignaturePath", cs.presidentSignaturePath)
                    payload.bundledSignaturePathsByKey["$clsUuid|treasurer"]?.let {
                        put("treasurerSignatureZipPath", it)
                    }
                    payload.bundledSignaturePathsByKey["$clsUuid|president"]?.let {
                        put("presidentSignatureZipPath", it)
                    }
                    put("updatedAtMillis", cs.updatedAtMillis)
                })
            }
            put("classSettings", settingsArray)

            val membersArray = JSONArray()
            payload.members.forEach { m ->
                membersArray.put(JSONObject().apply {
                    put("id", m.id)
                    put("uuid", m.uuid)
                    put("kelasId", m.kelasId)
                    classUuidById[m.kelasId]?.let { put("classUuid", it) }
                    put("studentKey", m.studentKey)
                    put("studentName", m.studentName)
                    put("isActive", m.isActive)
                    put("createdAtMillis", m.createdAtMillis)
                    put("updatedAtMillis", m.updatedAtMillis)
                })
            }
            put("members", membersArray)

            val txArray = JSONArray()
            payload.transactions.forEach { tx ->
                txArray.put(JSONObject().apply {
                    put("id", tx.id)
                    put("uuid", tx.uuid)
                    put("kelasId", tx.kelasId)
                    classUuidById[tx.kelasId]?.let { put("classUuid", it) }
                    put("type", tx.type)
                    put("title", tx.title)
                    put("amount", tx.amount)
                    put("category", tx.category)
                    put("dateMillis", tx.dateMillis)
                    put("personName", tx.personName)
                    put("notes", tx.notes)
                    put("receiptUri", tx.receiptUri)
                    if (tx.receiptNumber.isNotBlank()) {
                        put("receiptNumber", tx.receiptNumber)
                    }
                    if (tx.deletedAt != null) {
                        put("deletedAt", tx.deletedAt)
                    }
                    val bundledPath = payload.bundledPhotoPathsByTxUuid[tx.uuid]
                    if (!bundledPath.isNullOrBlank()) {
                        put("receiptZipPath", bundledPath)
                    }
                })
            }
            put("transactions", txArray)

            val rosterArray = JSONArray()
            payload.studentRoster.forEach { name ->
                rosterArray.put(name)
            }
            put("studentRoster", rosterArray)

            put("reminderSettings", JSONObject().apply {
                put("enabled", payload.reminderSettings.enabled)
                put("dayOfMonth", payload.reminderSettings.dayOfMonth)
                put("hour", payload.reminderSettings.hour)
                put("minute", payload.reminderSettings.minute)
                put("monthlyTargetAmount", payload.reminderSettings.monthlyTargetAmount)
                put("customNote", payload.reminderSettings.customNote)
                put("showWeek5", payload.reminderSettings.showWeek5)
                val daysArr = JSONArray()
                payload.reminderSettings.scheduledDaysOfWeek.forEach { daysArr.put(it) }
                put("scheduledDaysOfWeek", daysArr)
                put("backupReminderEnabled", payload.reminderSettings.backupReminderEnabled)
                put("personalWaTemplate", payload.reminderSettings.personalWaTemplate)
                put("classNameLabel", payload.reminderSettings.classNameLabel)
                put("treasurerNameLabel", payload.reminderSettings.treasurerNameLabel)
                put("presidentNameLabel", payload.reminderSettings.presidentNameLabel)
            })

            val goalUuidById = payload.goals.associate { it.id to it.uuid }
            val goalsArray = JSONArray()
            payload.goals.forEach { goal ->
                goalsArray.put(JSONObject().apply {
                    put("id", goal.id)
                    put("uuid", goal.uuid)
                    put("kelasId", goal.kelasId)
                    classUuidById[goal.kelasId]?.let { put("classUuid", it) }
                    put("title", goal.title)
                    put("targetAmount", goal.targetAmount)
                    put("currentAmount", goal.currentAmount)
                    put("iconKey", goal.iconKey)
                    put("categoryLabel", goal.categoryLabel)
                    if (goal.targetDateMillis != null) {
                        put("targetDateMillis", goal.targetDateMillis)
                    } else {
                        put("targetDateMillis", JSONObject.NULL)
                    }
                    put("createdAtMillis", goal.createdAtMillis)
                    put("notes", goal.notes)
                    put("isCompleted", goal.isCompleted)
                })
            }
            put("goals", goalsArray)

            val contribArray = JSONArray()
            payload.goalContributions.forEach { contrib ->
                contribArray.put(JSONObject().apply {
                    put("id", contrib.id)
                    put("uuid", contrib.uuid)
                    put("kelasId", contrib.kelasId)
                    classUuidById[contrib.kelasId]?.let { put("classUuid", it) }
                    put("goalId", contrib.goalId)
                    val parentUuid = goalUuidById[contrib.goalId]
                    if (!parentUuid.isNullOrBlank()) {
                        put("goalUuid", parentUuid)
                    }
                    put("contributorName", contrib.contributorName)
                    put("amount", contrib.amount)
                    put("isWithdrawal", contrib.isWithdrawal)
                    put("dateMillis", contrib.dateMillis)
                    put("notes", contrib.notes)
                })
            }
            put("goalContributions", contribArray)

            val auditArray = JSONArray()
            payload.auditLogs.forEach { log ->
                auditArray.put(JSONObject().apply {
                    put("uuid", log.uuid)
                    put("kelasId", log.kelasId)
                    classUuidById[log.kelasId]?.let { put("classUuid", it) }
                    put("timestampMillis", log.timestampMillis)
                    put("entityType", log.entityType)
                    put("entityUuid", log.entityUuid)
                    put("action", log.action)
                    put("summary", log.summary)
                    put("beforeJson", log.beforeJson)
                    put("afterJson", log.afterJson)
                    put("reason", log.reason)
                })
            }
            put("auditLogs", auditArray)

            val opnameArray = JSONArray()
            payload.cashOpnames.forEach { op ->
                opnameArray.put(JSONObject().apply {
                    put("uuid", op.uuid)
                    put("kelasId", op.kelasId)
                    classUuidById[op.kelasId]?.let { put("classUuid", it) }
                    put("opnameDateMillis", op.opnameDateMillis)
                    put("createdAtMillis", op.createdAtMillis)
                    put("countedAmount", op.countedAmount)
                    put("expectedAmount", op.expectedAmount)
                    put("differenceAmount", op.differenceAmount)
                    put("includeGoals", op.includeGoals)
                    put("goalsBalanceAtTime", op.goalsBalanceAtTime)
                    put("cashBalanceAtTime", op.cashBalanceAtTime)
                    put("denominationJson", op.denominationJson)
                    put("isManualTotal", op.isManualTotal)
                    put("notes", op.notes)
                })
            }
            put("cashOpnames", opnameArray)

            payload.bookLock?.let { lock ->
                put("bookLock", JSONObject().apply {
                    put("id", lock.id)
                    put("kelasId", lock.kelasId)
                    if (lock.lockDateMillis != null) {
                        put("lockDateMillis", lock.lockDateMillis)
                    } else {
                        put("lockDateMillis", JSONObject.NULL)
                    }
                    if (lock.lockedAtMillis != null) {
                        put("lockedAtMillis", lock.lockedAtMillis)
                    } else {
                        put("lockedAtMillis", JSONObject.NULL)
                    }
                    put("lastReason", lock.lastReason)
                    put("updatedAtMillis", lock.updatedAtMillis)
                })
            }

            val locksArray = JSONArray()
            payload.bookLocks.forEach { lock ->
                locksArray.put(JSONObject().apply {
                    put("id", lock.id)
                    put("kelasId", lock.kelasId)
                    classUuidById[lock.kelasId]?.let { put("classUuid", it) }
                    if (lock.lockDateMillis != null) {
                        put("lockDateMillis", lock.lockDateMillis)
                    } else {
                        put("lockDateMillis", JSONObject.NULL)
                    }
                    if (lock.lockedAtMillis != null) {
                        put("lockedAtMillis", lock.lockedAtMillis)
                    } else {
                        put("lockedAtMillis", JSONObject.NULL)
                    }
                    put("lastReason", lock.lastReason)
                    put("updatedAtMillis", lock.updatedAtMillis)
                })
            }
            put("bookLocks", locksArray)

            val holidayArray = JSONArray()
            payload.matrixHolidays.forEach { h ->
                holidayArray.put(JSONObject().apply {
                    put("uuid", h.uuid)
                    put("kelasId", h.kelasId)
                    classUuidById[h.kelasId]?.let { put("classUuid", it) }
                    put("yearMonth", h.yearMonth)
                    put("weekNumber", h.weekNumber)
                    put("createdAtMillis", h.createdAtMillis)
                })
            }
            put("matrixHolidays", holidayArray)

            val exemptionArray = JSONArray()
            payload.matrixExemptions.forEach { ex ->
                exemptionArray.put(JSONObject().apply {
                    put("uuid", ex.uuid)
                    put("kelasId", ex.kelasId)
                    classUuidById[ex.kelasId]?.let { put("classUuid", it) }
                    put("studentKey", ex.studentKey)
                    put("studentName", ex.studentName)
                    put("yearMonth", ex.yearMonth)
                    put("reason", ex.reason)
                    put("createdAtMillis", ex.createdAtMillis)
                })
            }
            put("matrixExemptions", exemptionArray)

            val overrideArray = JSONArray()
            payload.memberOverrides.forEach { ov ->
                overrideArray.put(JSONObject().apply {
                    put("uuid", ov.uuid)
                    put("kelasId", ov.kelasId)
                    classUuidById[ov.kelasId]?.let { put("classUuid", it) }
                    put("studentKey", ov.studentKey)
                    put("studentName", ov.studentName)
                    put("customMonthlyAmount", ov.customMonthlyAmount)
                    put("updatedAtMillis", ov.updatedAtMillis)
                })
            }
            put("memberOverrides", overrideArray)

            val seqArray = JSONArray()
            payload.receiptSequences.forEach { seq ->
                seqArray.put(JSONObject().apply {
                    put("kelasId", seq.kelasId)
                    classUuidById[seq.kelasId]?.let { put("classUuid", it) }
                    put("year", seq.year)
                    put("lastNumber", seq.lastNumber)
                })
            }
            put("receiptSequences", seqArray)

            val contactArray = JSONArray()
            payload.memberContacts.forEach { c ->
                contactArray.put(JSONObject().apply {
                    put("uuid", c.uuid)
                    put("kelasId", c.kelasId)
                    classUuidById[c.kelasId]?.let { put("classUuid", it) }
                    put("studentKey", c.studentKey)
                    put("studentName", c.studentName)
                    put("guardianWaNumber", c.guardianWaNumber)
                    put("lastBilledDayKey", c.lastBilledDayKey)
                    put("updatedAtMillis", c.updatedAtMillis)
                })
            }
            put("memberContacts", contactArray)
        }
        return root.toString(2)
    }

    /**
     * Decodes v1..v4 (v2.0..v2.4.0) and v5 (v3.0.0 multi-class),
     * safely tolerating missing or future fields.
     */
    fun decodePayload(jsonString: String): KasBackupPayload {
        require(jsonString.isNotBlank()) { "File backup kosong." }
        val root = JSONObject(jsonString)
        val schemaVersion = root.optInt("schemaVersion", 1)
        require(schemaVersion >= 1) { "Format versi backup tidak dikenali." }
        require(root.has("transactions")) { "File bukan backup valid Room Database Kas Kelas." }

        val exportedAtMillis = root.optLong("exportedAtMillis", System.currentTimeMillis())
        val dbSchemaVersion = root.optInt("dbSchemaVersion", 2)
        val accountEmail = root.optString("accountEmail", "")
        val deviceModel = root.optString("deviceModel", "")
        val isDarkTheme = root.optBoolean("isDarkTheme", false)

        val classesList = mutableListOf<KelasEntity>()
        val classesArray = root.optJSONArray("classes") ?: JSONArray()
        for (i in 0 until classesArray.length()) {
            val obj = classesArray.optJSONObject(i) ?: continue
            val id = obj.optLong("id", (i + 1).toLong()).coerceAtLeast(1L)
            val uuid = obj.optString("uuid", "").trim().ifBlank { "default-kelas-uuid-$id" }
            val nama = obj.optString("nama", "Kas Kelas").trim().ifBlank { "Kas Kelas" }
            val tahunAjaran = obj.optString("tahunAjaran", defaultAcademicYear(exportedAtMillis))
                .trim()
                .ifBlank { defaultAcademicYear(exportedAtMillis) }
            val archivedAt = if (obj.has("archivedAt") && !obj.isNull("archivedAt")) {
                obj.optLong("archivedAt", 0L).takeIf { it > 0L }
            } else {
                null
            }
            classesList.add(
                KelasEntity(
                    id = id,
                    uuid = uuid,
                    nama = nama,
                    tahunAjaran = tahunAjaran,
                    saldoAwal = obj.optLong("saldoAwal", 0L),
                    archivedAt = archivedAt,
                    createdAtMillis = obj.optLong("createdAtMillis", exportedAtMillis),
                    updatedAtMillis = obj.optLong("updatedAtMillis", exportedAtMillis)
                )
            )
        }
        val classUuidById = classesList.associate { it.id to it.uuid }

        val bundledSignatures = mutableMapOf<String, String>()
        val classSettingsList = mutableListOf<ClassSettingsEntity>()
        val settingsArray = root.optJSONArray("classSettings") ?: JSONArray()
        for (i in 0 until settingsArray.length()) {
            val obj = settingsArray.optJSONObject(i) ?: continue
            val kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
            val clsUuid = obj.optString("classUuid", classUuidById[kelasId].orEmpty()).trim()
                .ifBlank { "default-kelas-uuid-$kelasId" }
            val tZip = obj.optString("treasurerSignatureZipPath", "").trim()
            if (tZip.isNotBlank()) bundledSignatures["$clsUuid|treasurer"] = tZip
            val pZip = obj.optString("presidentSignatureZipPath", "").trim()
            if (pZip.isNotBlank()) bundledSignatures["$clsUuid|president"] = pZip
            classSettingsList.add(
                ClassSettingsEntity(
                    id = obj.optLong("id", 0L).coerceAtLeast(0L),
                    uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() },
                    kelasId = kelasId,
                    namaSekolah = obj.optString("namaSekolah", "").trim(),
                    monthlyTargetAmount = obj.optLong("monthlyTargetAmount", 10_000L).coerceAtLeast(1_000L),
                    customNote = obj.optString("customNote", "")
                        .takeIf { it.isNotBlank() }
                        ?: "Mohon segera melunasi iuran kas kelas bulan ini.",
                    showWeek5 = obj.optBoolean("showWeek5", false),
                    personalWaTemplate = obj.optString("personalWaTemplate", "")
                        .takeIf { it.isNotBlank() }
                        ?: GuardianPhoneHelper.DEFAULT_PERSONAL_WA_TEMPLATE,
                    treasurerNameLabel = obj.optString("treasurerNameLabel", "")
                        .takeIf { it.isNotBlank() }
                        ?: "Bendahara Kelas",
                    presidentNameLabel = obj.optString("presidentNameLabel", "")
                        .takeIf { it.isNotBlank() }
                        ?: "Ketua Kelas",
                    treasurerSignaturePath = obj.optString("treasurerSignaturePath", "").trim(),
                    presidentSignaturePath = obj.optString("presidentSignaturePath", "").trim(),
                    updatedAtMillis = obj.optLong("updatedAtMillis", exportedAtMillis)
                )
            )
        }

        val membersList = mutableListOf<MemberEntity>()
        val membersArray = root.optJSONArray("members") ?: JSONArray()
        for (i in 0 until membersArray.length()) {
            val obj = membersArray.optJSONObject(i) ?: continue
            val sName = obj.optString("studentName", "").trim()
            val sKey = obj.optString("studentKey", sName.lowercase()).trim().lowercase()
            if (sKey.isBlank() || sName.isBlank()) continue
            membersList.add(
                MemberEntity(
                    id = obj.optLong("id", 0L).coerceAtLeast(0L),
                    uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() },
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L),
                    studentKey = sKey,
                    studentName = sName,
                    isActive = obj.optBoolean("isActive", true),
                    createdAtMillis = obj.optLong("createdAtMillis", exportedAtMillis),
                    updatedAtMillis = obj.optLong("updatedAtMillis", exportedAtMillis)
                )
            )
        }

        val txList = mutableListOf<TransactionEntity>()
        val bundledPhotos = mutableMapOf<String, String>()
        val txArray = root.optJSONArray("transactions") ?: JSONArray()
        for (i in 0 until txArray.length()) {
            val obj = txArray.optJSONObject(i) ?: continue
            val rawType = obj.optString("type", TransactionType.PEMASUKAN.name)
            val normalizedType = if (rawType.equals(TransactionType.PENGELUARAN.name, ignoreCase = true)) {
                TransactionType.PENGELUARAN.name
            } else {
                TransactionType.PEMASUKAN.name
            }
            val title = obj.optString("title", "").trim()
            val amount = obj.optLong("amount", 0L)
            if (title.isBlank() || amount <= 0L) continue

            val uuid = obj.optString("uuid", "").trim()
            val receiptZipPath = obj.optString("receiptZipPath", "").trim()
            if (uuid.isNotBlank() && receiptZipPath.isNotBlank()) {
                bundledPhotos[uuid] = receiptZipPath
            }
            val deletedAt = if (obj.has("deletedAt") && !obj.isNull("deletedAt")) {
                obj.optLong("deletedAt", 0L).takeIf { it > 0L }
            } else {
                null
            }

            txList.add(
                TransactionEntity(
                    id = obj.optLong("id", 0L).coerceAtLeast(0L),
                    type = normalizedType,
                    title = title,
                    amount = amount,
                    category = obj.optString("category", ""),
                    dateMillis = obj.optLong("dateMillis", exportedAtMillis),
                    personName = obj.optString("personName", ""),
                    notes = obj.optString("notes", ""),
                    receiptUri = obj.optString("receiptUri", ""),
                    uuid = uuid,
                    deletedAt = deletedAt,
                    receiptNumber = obj.optString("receiptNumber", "").trim(),
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        val roster = mutableListOf<String>()
        val rosterArray = root.optJSONArray("studentRoster") ?: JSONArray()
        for (i in 0 until rosterArray.length()) {
            val name = rosterArray.optString(i, "").trim()
            if (name.isNotBlank()) roster.add(name)
        }

        val reminderObj = root.optJSONObject("reminderSettings")
        val reminderSettings = if (reminderObj != null) {
            val daysArray = reminderObj.optJSONArray("scheduledDaysOfWeek")
            val parsedDays = mutableListOf<Int>()
            if (daysArray != null) {
                for (i in 0 until daysArray.length()) {
                    val d = daysArray.optInt(i, -1)
                    if (d in Calendar.SUNDAY..Calendar.SATURDAY) parsedDays.add(d)
                }
            }
            ReminderSettings(
                enabled = reminderObj.optBoolean("enabled", false),
                dayOfMonth = reminderObj.optInt("dayOfMonth", 1).coerceIn(1, 28),
                hour = reminderObj.optInt("hour", 14).coerceIn(0, 23),
                minute = reminderObj.optInt("minute", 0).coerceIn(0, 59),
                monthlyTargetAmount = reminderObj.optLong("monthlyTargetAmount", 10_000L).coerceAtLeast(1000L),
                customNote = reminderObj.optString("customNote", "")
                    .takeIf { it.isNotBlank() }
                    ?: "Mohon segera melunasi iuran kas kelas bulan ini.",
                showWeek5 = reminderObj.optBoolean("showWeek5", false),
                scheduledDaysOfWeek = parsedDays.distinct().ifEmpty { listOf(Calendar.FRIDAY) },
                backupReminderEnabled = reminderObj.optBoolean("backupReminderEnabled", true),
                personalWaTemplate = reminderObj.optString("personalWaTemplate", "")
                    .takeIf { it.isNotBlank() }
                    ?: GuardianPhoneHelper.DEFAULT_PERSONAL_WA_TEMPLATE,
                classNameLabel = reminderObj.optString("classNameLabel", "")
                    .takeIf { it.isNotBlank() }
                    ?: "Kas Kelas",
                treasurerNameLabel = reminderObj.optString("treasurerNameLabel", "")
                    .takeIf { it.isNotBlank() }
                    ?: "Bendahara Kelas",
                presidentNameLabel = reminderObj.optString("presidentNameLabel", "")
                    .takeIf { it.isNotBlank() }
                    ?: "Ketua Kelas"
            )
        } else {
            ReminderSettings()
        }

        val goalsList = mutableListOf<GoalEntity>()
        val goalsArray = root.optJSONArray("goals") ?: JSONArray()
        for (i in 0 until goalsArray.length()) {
            val obj = goalsArray.optJSONObject(i) ?: continue
            val title = obj.optString("title", "").trim()
            val targetAmount = obj.optLong("targetAmount", 0L)
            if (title.isBlank() || targetAmount <= 0L) continue
            val rawIconKey = obj.optString("iconKey", GoalPresetCategory.ACARA_KELAS.key)
            val resolvedPreset = GoalPresetCategory.fromKey(rawIconKey)
            val targetDate = if (obj.has("targetDateMillis") && !obj.isNull("targetDateMillis")) {
                obj.optLong("targetDateMillis", 0L).takeIf { it > 0L }
            } else {
                null
            }
            val currentAmount = obj.optLong("currentAmount", 0L).coerceAtLeast(0L)
            goalsList.add(
                GoalEntity(
                    id = obj.optLong("id", 0L).coerceAtLeast(0L),
                    title = title,
                    targetAmount = targetAmount,
                    currentAmount = currentAmount,
                    iconKey = rawIconKey.ifBlank { resolvedPreset.key },
                    categoryLabel = obj.optString("categoryLabel", resolvedPreset.label)
                        .ifBlank { resolvedPreset.label },
                    targetDateMillis = targetDate,
                    createdAtMillis = obj.optLong("createdAtMillis", exportedAtMillis),
                    notes = obj.optString("notes", ""),
                    isCompleted = obj.optBoolean("isCompleted", currentAmount >= targetAmount),
                    uuid = obj.optString("uuid", "").trim(),
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        val goalIdByUuid = goalsList.filter { it.uuid.isNotBlank() }.associate { it.uuid to it.id }
        val goalKelasById = goalsList.associate { it.id to it.kelasId }
        val contributionsList = mutableListOf<GoalContributionEntity>()
        val contribArray = root.optJSONArray("goalContributions") ?: JSONArray()
        for (i in 0 until contribArray.length()) {
            val obj = contribArray.optJSONObject(i) ?: continue
            var goalId = obj.optLong("goalId", 0L)
            val goalUuid = obj.optString("goalUuid", "").trim()
            if (goalId <= 0L && goalUuid.isNotBlank()) {
                goalId = goalIdByUuid[goalUuid] ?: 0L
            }
            val amount = obj.optLong("amount", 0L)
            if (goalId <= 0L || amount <= 0L) continue
            val fallbackKelasId = goalKelasById[goalId] ?: 1L
            contributionsList.add(
                GoalContributionEntity(
                    id = obj.optLong("id", 0L).coerceAtLeast(0L),
                    goalId = goalId,
                    contributorName = obj.optString("contributorName", ""),
                    amount = amount,
                    isWithdrawal = obj.optBoolean("isWithdrawal", false),
                    dateMillis = obj.optLong("dateMillis", exportedAtMillis),
                    notes = obj.optString("notes", ""),
                    uuid = obj.optString("uuid", "").trim(),
                    kelasId = obj.optLong("kelasId", fallbackKelasId).coerceAtLeast(1L)
                )
            )
        }

        val auditList = mutableListOf<AuditLogEntity>()
        val auditArray = root.optJSONArray("auditLogs") ?: JSONArray()
        for (i in 0 until auditArray.length()) {
            val obj = auditArray.optJSONObject(i) ?: continue
            val uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() }
            auditList.add(
                AuditLogEntity(
                    uuid = uuid,
                    timestampMillis = obj.optLong("timestampMillis", exportedAtMillis),
                    entityType = obj.optString("entityType", "TRANSAKSI"),
                    entityUuid = obj.optString("entityUuid", ""),
                    action = AuditAction.fromString(obj.optString("action", "UBAH")).name,
                    summary = obj.optString("summary", ""),
                    beforeJson = obj.optString("beforeJson", ""),
                    afterJson = obj.optString("afterJson", ""),
                    reason = obj.optString("reason", ""),
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        val opnameList = mutableListOf<CashOpnameEntity>()
        val opnameArray = root.optJSONArray("cashOpnames") ?: JSONArray()
        for (i in 0 until opnameArray.length()) {
            val obj = opnameArray.optJSONObject(i) ?: continue
            val uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() }
            opnameList.add(
                CashOpnameEntity(
                    uuid = uuid,
                    opnameDateMillis = obj.optLong("opnameDateMillis", exportedAtMillis),
                    createdAtMillis = obj.optLong("createdAtMillis", exportedAtMillis),
                    countedAmount = obj.optLong("countedAmount", 0L),
                    expectedAmount = obj.optLong("expectedAmount", 0L),
                    differenceAmount = obj.optLong("differenceAmount", 0L),
                    includeGoals = obj.optBoolean("includeGoals", true),
                    goalsBalanceAtTime = obj.optLong("goalsBalanceAtTime", 0L),
                    cashBalanceAtTime = obj.optLong("cashBalanceAtTime", 0L),
                    denominationJson = obj.optString("denominationJson", ""),
                    isManualTotal = obj.optBoolean("isManualTotal", false),
                    notes = obj.optString("notes", ""),
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        fun parseBookLockObj(lockObj: JSONObject): BookLockEntity {
            val lockDate = if (lockObj.has("lockDateMillis") && !lockObj.isNull("lockDateMillis")) {
                lockObj.optLong("lockDateMillis", 0L).takeIf { it > 0L }
            } else {
                null
            }
            val lockedAt = if (lockObj.has("lockedAtMillis") && !lockObj.isNull("lockedAtMillis")) {
                lockObj.optLong("lockedAtMillis", 0L).takeIf { it > 0L }
            } else {
                null
            }
            return BookLockEntity(
                id = 0L,
                lockDateMillis = lockDate,
                lockedAtMillis = lockedAt,
                lastReason = lockObj.optString("lastReason", ""),
                updatedAtMillis = lockObj.optLong("updatedAtMillis", exportedAtMillis),
                kelasId = lockObj.optLong("kelasId", 1L).coerceAtLeast(1L)
            )
        }

        val bookLockObj = root.optJSONObject("bookLock")
        val bookLock = if (bookLockObj != null) parseBookLockObj(bookLockObj) else null

        val bookLocksList = mutableListOf<BookLockEntity>()
        val locksArray = root.optJSONArray("bookLocks")
        if (locksArray != null) {
            for (i in 0 until locksArray.length()) {
                val obj = locksArray.optJSONObject(i) ?: continue
                bookLocksList.add(parseBookLockObj(obj))
            }
        }
        if (bookLocksList.isEmpty() && bookLock != null) {
            bookLocksList.add(bookLock)
        }

        val holidayList = mutableListOf<MatrixHolidayEntity>()
        val holidayArray = root.optJSONArray("matrixHolidays") ?: JSONArray()
        for (i in 0 until holidayArray.length()) {
            val obj = holidayArray.optJSONObject(i) ?: continue
            val ym = obj.optString("yearMonth", "").trim()
            val wk = obj.optInt("weekNumber", 0)
            if (ym.isBlank() || wk !in 1..5) continue
            holidayList.add(
                MatrixHolidayEntity(
                    uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() },
                    yearMonth = ym,
                    weekNumber = wk,
                    createdAtMillis = obj.optLong("createdAtMillis", exportedAtMillis),
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        val exemptionList = mutableListOf<MatrixExemptionEntity>()
        val exemptionArray = root.optJSONArray("matrixExemptions") ?: JSONArray()
        for (i in 0 until exemptionArray.length()) {
            val obj = exemptionArray.optJSONObject(i) ?: continue
            val sKey = obj.optString("studentKey", "").trim().lowercase()
            val ym = obj.optString("yearMonth", "").trim()
            if (sKey.isBlank() || ym.isBlank()) continue
            exemptionList.add(
                MatrixExemptionEntity(
                    uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() },
                    studentKey = sKey,
                    studentName = obj.optString("studentName", sKey),
                    yearMonth = ym,
                    reason = obj.optString("reason", ""),
                    createdAtMillis = obj.optLong("createdAtMillis", exportedAtMillis),
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        val overrideList = mutableListOf<MemberDuesOverrideEntity>()
        val overrideArray = root.optJSONArray("memberOverrides") ?: JSONArray()
        for (i in 0 until overrideArray.length()) {
            val obj = overrideArray.optJSONObject(i) ?: continue
            val sKey = obj.optString("studentKey", "").trim().lowercase()
            val amt = obj.optLong("customMonthlyAmount", 0L)
            if (sKey.isBlank() || amt < 1_000L) continue
            overrideList.add(
                MemberDuesOverrideEntity(
                    uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() },
                    studentKey = sKey,
                    studentName = obj.optString("studentName", sKey),
                    customMonthlyAmount = amt,
                    updatedAtMillis = obj.optLong("updatedAtMillis", exportedAtMillis),
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        val seqList = mutableListOf<ReceiptSequenceEntity>()
        val seqArray = root.optJSONArray("receiptSequences") ?: JSONArray()
        for (i in 0 until seqArray.length()) {
            val obj = seqArray.optJSONObject(i) ?: continue
            val y = obj.optInt("year", 0)
            val last = obj.optInt("lastNumber", 0)
            if (y in 2000..2100 && last >= 0) {
                seqList.add(
                    ReceiptSequenceEntity(
                        year = y,
                        lastNumber = last,
                        kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                    )
                )
            }
        }

        val contactList = mutableListOf<MemberContactEntity>()
        val contactArray = root.optJSONArray("memberContacts") ?: JSONArray()
        for (i in 0 until contactArray.length()) {
            val obj = contactArray.optJSONObject(i) ?: continue
            val sKey = obj.optString("studentKey", "").trim().lowercase()
            val sName = obj.optString("studentName", "").trim()
            val resolvedKey = sKey.ifBlank { sName.lowercase() }
            if (resolvedKey.isBlank()) continue
            contactList.add(
                MemberContactEntity(
                    studentKey = resolvedKey,
                    studentName = sName.ifBlank { resolvedKey },
                    guardianWaNumber = GuardianPhoneHelper.normalizeWaNumber(obj.optString("guardianWaNumber", "")) ?: "",
                    lastBilledDayKey = obj.optString("lastBilledDayKey", "").trim(),
                    updatedAtMillis = obj.optLong("updatedAtMillis", exportedAtMillis),
                    uuid = obj.optString("uuid", "").trim().ifBlank { UUID.randomUUID().toString() },
                    kelasId = obj.optLong("kelasId", 1L).coerceAtLeast(1L)
                )
            )
        }

        val effectiveRoster = if (roster.isNotEmpty()) {
            roster.distinctBy { it.lowercase() }
        } else {
            membersList.filter { it.isActive }.map { it.studentName }.distinctBy { it.lowercase() }
        }

        return KasBackupPayload(
            schemaVersion = schemaVersion,
            exportedAtMillis = exportedAtMillis,
            accountEmail = accountEmail,
            deviceModel = deviceModel,
            transactions = txList,
            studentRoster = effectiveRoster,
            reminderSettings = reminderSettings,
            isDarkTheme = isDarkTheme,
            goals = goalsList,
            goalContributions = contributionsList,
            bundledPhotoPathsByTxUuid = bundledPhotos,
            dbSchemaVersion = dbSchemaVersion,
            auditLogs = auditList,
            cashOpnames = opnameList,
            bookLock = bookLock,
            matrixHolidays = holidayList,
            matrixExemptions = exemptionList,
            memberOverrides = overrideList,
            receiptSequences = seqList,
            memberContacts = contactList,
            classes = classesList,
            classSettings = classSettingsList,
            members = membersList,
            bookLocks = bookLocksList,
            bundledSignaturePathsByKey = bundledSignatures
        )
    }

    fun transactionDedupeKey(tx: TransactionEntity): String {
        val cleanUuid = tx.uuid.trim()
        if (cleanUuid.isNotBlank()) return "uuid:$cleanUuid"
        return legacyTransactionHash(tx)
    }

    fun legacyTransactionHash(tx: TransactionEntity, targetKelasId: Long = tx.kelasId): String {
        val normalizedCat = KasCategory.fromString(tx.category).name
        val normalizedInput = buildString {
            append(targetKelasId)
            append('|')
            append(tx.dateMillis)
            append('|')
            append(tx.amount)
            append('|')
            append(tx.type.trim().uppercase())
            append('|')
            append(normalizedCat)
            append('|')
            append(tx.personName.trim().lowercase())
            append('|')
            append(tx.notes.trim().lowercase())
        }
        return "hash:${sha256Hex(normalizedInput.toByteArray(Charsets.UTF_8))}"
    }

    fun goalDedupeKey(goal: GoalEntity): String {
        val cleanUuid = goal.uuid.trim()
        if (cleanUuid.isNotBlank()) return "uuid:$cleanUuid"
        return "legacy:${goal.kelasId}|${goal.title.trim().lowercase()}|${goal.targetAmount}|${goal.createdAtMillis / 1000L}|${goal.categoryLabel.trim().lowercase()}"
    }

    fun goalContributionDedupeKey(mappedGoalId: Long, c: GoalContributionEntity): String {
        val cleanUuid = c.uuid.trim()
        if (cleanUuid.isNotBlank()) return "uuid:$cleanUuid"
        return "legacy:$mappedGoalId|${c.contributorName.trim().lowercase()}|${c.amount}|${c.isWithdrawal}|${c.dateMillis / 1000L}"
    }

    fun holidayDedupeKey(h: MatrixHolidayEntity, targetKelasId: Long = h.kelasId): String =
        "$targetKelasId|${h.yearMonth.trim()}|${h.weekNumber}"

    fun exemptionDedupeKey(e: MatrixExemptionEntity, targetKelasId: Long = e.kelasId): String =
        "$targetKelasId|${e.studentKey.trim().lowercase()}|${e.yearMonth.trim()}"

    fun overrideDedupeKey(o: MemberDuesOverrideEntity, targetKelasId: Long = o.kelasId): String =
        "$targetKelasId|${o.studentKey.trim().lowercase()}"

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
