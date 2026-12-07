package com.example.backup

import android.os.Build
import androidx.annotation.Keep
import com.example.data.GoalContributionEntity
import com.example.data.GoalEntity
import com.example.data.GoalPresetCategory
import com.example.data.KasCategory
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.reminder.ReminderSettings
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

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
    val dbSchemaVersion: Int = CURRENT_DB_SCHEMA_VERSION
) {
    val totalIncome: Long
        get() = transactions.filter { it.isIncome }.sumOf { it.amount }

    val totalExpense: Long
        get() = transactions.filter { !it.isIncome }.sumOf { it.amount }

    val balance: Long
        get() = totalIncome - totalExpense

    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
        const val CURRENT_DB_SCHEMA_VERSION = 3
    }
}

@Keep
data class BackupManifest(
    val format: String = "KasKelasBackupZip",
    val formatVersion: Int = 1,
    val appVersion: String = "2.2.0",
    val appVersionCode: Int = 4,
    val schemaVersion: Int = KasBackupPayload.CURRENT_SCHEMA_VERSION,
    val dbSchemaVersion: Int = KasBackupPayload.CURRENT_DB_SCHEMA_VERSION,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val transactionCount: Int = 0,
    val goalCount: Int = 0,
    val goalContributionCount: Int = 0,
    val rosterCount: Int = 0,
    val photoCount: Int = 0,
    val checksums: Map<String, String> = emptyMap()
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
    val replacePreview: ModePreviewCounts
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
    // v2.2.0 honest local & Drive indicator tracking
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
        val root = JSONObject().apply {
            put("schemaVersion", payload.schemaVersion)
            put("dbSchemaVersion", payload.dbSchemaVersion)
            put("appName", "Kas Kelas")
            put("exportedAtMillis", payload.exportedAtMillis)
            put("accountEmail", payload.accountEmail)
            put("deviceModel", payload.deviceModel)
            put("summary", JSONObject().apply {
                put("transactionCount", payload.transactions.size)
                put("rosterCount", payload.studentRoster.size)
                put("goalsCount", payload.goals.size)
                put("goalContributionsCount", payload.goalContributions.size)
                put("totalIncome", payload.totalIncome)
                put("totalExpense", payload.totalExpense)
                put("balance", payload.balance)
            })
            put("isDarkTheme", payload.isDarkTheme)

            val txArray = JSONArray()
            payload.transactions.forEach { tx ->
                txArray.put(JSONObject().apply {
                    put("id", tx.id)
                    put("uuid", tx.uuid)
                    put("type", tx.type)
                    put("title", tx.title)
                    put("amount", tx.amount)
                    put("category", tx.category)
                    put("dateMillis", tx.dateMillis)
                    put("personName", tx.personName)
                    put("notes", tx.notes)
                    put("receiptUri", tx.receiptUri)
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
            })

            val goalUuidById = payload.goals.associate { it.id to it.uuid }
            val goalsArray = JSONArray()
            payload.goals.forEach { goal ->
                goalsArray.put(JSONObject().apply {
                    put("id", goal.id)
                    put("uuid", goal.uuid)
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
        }
        return root.toString(2)
    }

    /**
     * Decodes both v1 (v2.0/v2.1 legacy .json) and v2 (v2.2+ with UUIDs and photo entries),
     * safely tolerating unknown/future fields.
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

            // Keep blank uuid empty if legacy backup didn't have one so legacy hash deduping triggers accurately.
            val uuid = obj.optString("uuid", "").trim()
            val receiptZipPath = obj.optString("receiptZipPath", "").trim()
            if (uuid.isNotBlank() && receiptZipPath.isNotBlank()) {
                bundledPhotos[uuid] = receiptZipPath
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
                    uuid = uuid
                )
            )
        }

        val roster = mutableListOf<String>()
        val rosterArray = root.optJSONArray("studentRoster") ?: JSONArray()
        for (i in 0 until rosterArray.length()) {
            val name = rosterArray.optString(i, "").trim()
            if (name.isNotBlank()) {
                roster.add(name)
            }
        }

        val reminderObj = root.optJSONObject("reminderSettings")
        val reminderSettings = if (reminderObj != null) {
            ReminderSettings(
                enabled = reminderObj.optBoolean("enabled", false),
                dayOfMonth = reminderObj.optInt("dayOfMonth", 1).coerceIn(1, 28),
                hour = reminderObj.optInt("hour", 8).coerceIn(0, 23),
                minute = reminderObj.optInt("minute", 0).coerceIn(0, 59),
                monthlyTargetAmount = reminderObj.optLong("monthlyTargetAmount", 10_000L).coerceAtLeast(1000L),
                customNote = reminderObj.optString("customNote", "")
                    .takeIf { it.isNotBlank() }
                    ?: "Mohon segera melunasi iuran kas kelas bulan ini."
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
                    uuid = obj.optString("uuid", "").trim()
                )
            )
        }

        val goalIdByUuid = goalsList.filter { it.uuid.isNotBlank() }.associate { it.uuid to it.id }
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
            contributionsList.add(
                GoalContributionEntity(
                    id = obj.optLong("id", 0L).coerceAtLeast(0L),
                    goalId = goalId,
                    contributorName = obj.optString("contributorName", ""),
                    amount = amount,
                    isWithdrawal = obj.optBoolean("isWithdrawal", false),
                    dateMillis = obj.optLong("dateMillis", exportedAtMillis),
                    notes = obj.optString("notes", ""),
                    uuid = obj.optString("uuid", "").trim()
                )
            )
        }

        return KasBackupPayload(
            schemaVersion = schemaVersion,
            exportedAtMillis = exportedAtMillis,
            accountEmail = accountEmail,
            deviceModel = deviceModel,
            transactions = txList,
            studentRoster = roster.distinctBy { it.lowercase() },
            reminderSettings = reminderSettings,
            isDarkTheme = isDarkTheme,
            goals = goalsList,
            goalContributions = contributionsList,
            bundledPhotoPathsByTxUuid = bundledPhotos,
            dbSchemaVersion = dbSchemaVersion
        )
    }

    /**
     * Idempotent merge deduplication key:
     * - If entity has a non-blank UUID, dedupe directly by `uuid:<uuid>`
     * - Otherwise (legacy backup without UUID), compute SHA-256 hash of:
     *   tanggal + nominal + jenis + kategori + nama + catatan
     */
    fun transactionDedupeKey(tx: TransactionEntity): String {
        val cleanUuid = tx.uuid.trim()
        if (cleanUuid.isNotBlank()) {
            return "uuid:$cleanUuid"
        }
        return legacyTransactionHash(tx)
    }

    fun legacyTransactionHash(tx: TransactionEntity): String {
        val normalizedCat = KasCategory.fromString(tx.category).name
        val normalizedInput = buildString {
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
        return "legacy:${goal.title.trim().lowercase()}|${goal.targetAmount}|${goal.createdAtMillis / 1000L}|${goal.categoryLabel.trim().lowercase()}"
    }

    fun goalContributionDedupeKey(mappedGoalId: Long, c: GoalContributionEntity): String {
        val cleanUuid = c.uuid.trim()
        if (cleanUuid.isNotBlank()) return "uuid:$cleanUuid"
        return "legacy:$mappedGoalId|${c.contributorName.trim().lowercase()}|${c.amount}|${c.isWithdrawal}|${c.dateMillis / 1000L}"
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
