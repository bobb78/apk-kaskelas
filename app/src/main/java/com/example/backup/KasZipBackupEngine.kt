package com.example.backup

import android.content.Context
import com.example.BuildConfig
import com.example.data.GoalDao
import com.example.data.KasDatabase
import com.example.data.ReceiptImageStorage
import com.example.data.TransactionDao
import com.example.data.TransactionEntity
import com.example.reminder.KasReminderManager
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class InspectedBackupData(
    val sourceLabel: String,
    val isZipArchive: Boolean,
    val isEncrypted: Boolean,
    val manifest: BackupManifest?,
    val payload: KasBackupPayload,
    val photoBytesByEntryPath: Map<String, ByteArray>
)

sealed class BackupInspectOutcome {
    data object NeedsPassword : BackupInspectOutcome()
    data class Invalid(val message: String, val errorType: BackupErrorType) : BackupInspectOutcome()
    data class Ready(
        val data: InspectedBackupData,
        val preview: RestorePreviewSummary
    ) : BackupInspectOutcome()
}

/**
 * Handles v2.2.0 .zip backup creation (data.json + photos/ JPEG q80 max 1600px + manifest.json SHA-256),
 * optional AES-256-GCM encryption wrapper, local 5-backup ring buffer, legacy .json import,
 * strict checksum/schema validation, and zero-mutation restore preview calculation.
 */
object KasZipBackupEngine {

    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_DATA = "data.json"
    private const val PHOTOS_PREFIX = "photos/"
    private const val LOCAL_BACKUPS_DIR = "backups"
    const val MAX_STORED_BACKUPS = 5

    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun createZipBackupBytes(
        context: Context,
        payload: KasBackupPayload,
        password: String? = null
    ): Pair<ByteArray, BackupManifest> {
        val photoEntries = linkedMapOf<String, ByteArray>()
        val bundledMap = linkedMapOf<String, String>()
        val usedFilenames = mutableSetOf<String>()

        val normalizedTxs = payload.transactions.map { tx ->
            val cleanUuid = tx.uuid.ifBlank { UUID.randomUUID().toString() }
            val txWithUuid = if (tx.uuid == cleanUuid) tx else tx.copy(uuid = cleanUuid)
            if (txWithUuid.receiptUri.isNotBlank()) {
                val jpegBytes = ReceiptImageStorage.exportReceiptJpegForBackup(context, txWithUuid.receiptUri)
                if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                    var baseName = "${PHOTOS_PREFIX}receipt_${cleanUuid}.jpg"
                    if (!usedFilenames.add(baseName)) {
                        baseName = "${PHOTOS_PREFIX}receipt_${cleanUuid}_${txWithUuid.id}.jpg"
                        usedFilenames.add(baseName)
                    }
                    photoEntries[baseName] = jpegBytes
                    bundledMap[cleanUuid] = baseName
                }
            }
            txWithUuid
        }

        val normalizedGoals = payload.goals.map { goal ->
            if (goal.uuid.isBlank()) goal.copy(uuid = UUID.randomUUID().toString()) else goal
        }
        val normalizedContribs = payload.goalContributions.map { c ->
            if (c.uuid.isBlank()) c.copy(uuid = UUID.randomUUID().toString()) else c
        }

        val normalizedLogs = payload.auditLogs.map {
            if (it.uuid.isBlank()) it.copy(uuid = UUID.randomUUID().toString()) else it
        }
        val normalizedOpnames = payload.cashOpnames.map {
            if (it.uuid.isBlank()) it.copy(uuid = UUID.randomUUID().toString()) else it
        }
        val normalizedHolidays = payload.matrixHolidays.map {
            if (it.uuid.isBlank()) it.copy(uuid = UUID.randomUUID().toString()) else it
        }
        val normalizedExemptions = payload.matrixExemptions.map {
            if (it.uuid.isBlank()) it.copy(uuid = UUID.randomUUID().toString()) else it
        }
        val normalizedOverrides = payload.memberOverrides.map {
            if (it.uuid.isBlank()) it.copy(uuid = UUID.randomUUID().toString()) else it
        }

        val enrichedPayload = payload.copy(
            schemaVersion = KasBackupPayload.CURRENT_SCHEMA_VERSION,
            dbSchemaVersion = KasDatabase.DATABASE_VERSION,
            transactions = normalizedTxs,
            goals = normalizedGoals,
            goalContributions = normalizedContribs,
            bundledPhotoPathsByTxUuid = bundledMap,
            auditLogs = normalizedLogs,
            cashOpnames = normalizedOpnames,
            matrixHolidays = normalizedHolidays,
            matrixExemptions = normalizedExemptions,
            memberOverrides = normalizedOverrides
        )

        val dataJsonBytes = BackupJsonCodec.encodePayload(enrichedPayload).toByteArray(Charsets.UTF_8)
        val checksums = linkedMapOf<String, String>()
        checksums[ENTRY_DATA] = BackupJsonCodec.sha256Hex(dataJsonBytes)
        for ((path, bytes) in photoEntries) {
            checksums[path] = BackupJsonCodec.sha256Hex(bytes)
        }

        val manifest = BackupManifest(
            format = "KasKelasBackupZip",
            formatVersion = 1,
            appVersion = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            schemaVersion = enrichedPayload.schemaVersion,
            dbSchemaVersion = enrichedPayload.dbSchemaVersion,
            createdAtMillis = enrichedPayload.exportedAtMillis,
            transactionCount = enrichedPayload.transactions.size,
            goalCount = enrichedPayload.goals.size,
            goalContributionCount = enrichedPayload.goalContributions.size,
            rosterCount = enrichedPayload.studentRoster.size,
            photoCount = photoEntries.size,
            checksums = checksums,
            auditLogCount = enrichedPayload.auditLogs.size,
            opnameCount = enrichedPayload.cashOpnames.size,
            isBookLocked = enrichedPayload.bookLock?.isLocked == true
        )
        val manifestBytes = encodeManifest(manifest).toByteArray(Charsets.UTF_8)

        val zipOutStream = ByteArrayOutputStream(dataJsonBytes.size + photoEntries.values.sumOf { it.size } + 4096)
        ZipOutputStream(zipOutStream).use { zos ->
            zos.putNextEntry(ZipEntry(ENTRY_MANIFEST))
            zos.write(manifestBytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry(ENTRY_DATA))
            zos.write(dataJsonBytes)
            zos.closeEntry()

            for ((entryName, bytes) in photoEntries) {
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        val rawZipBytes = zipOutStream.toByteArray()

        val finalBytes = if (!password.isNullOrBlank()) {
            KasCryptoStream.encryptBytes(rawZipBytes, password)
        } else {
            rawZipBytes
        }
        return finalBytes to manifest
    }

    fun saveToLocalArchive(
        context: Context,
        bytes: ByteArray,
        isEncrypted: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): File {
        val dir = File(context.filesDir, LOCAL_BACKUPS_DIR).apply {
            if (!exists()) mkdirs()
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestampMillis))
        val suffix = if (isEncrypted) "_enc.zip" else ".zip"
        var outFile = File(dir, "KasKelas_Backup_$stamp$suffix")
        if (outFile.exists()) {
            outFile = File(dir, "KasKelas_Backup_${stamp}_${timestampMillis % 1000}$suffix")
        }
        outFile.outputStream().use { it.write(bytes) }
        pruneLocalArchive(dir, MAX_STORED_BACKUPS)
        return outFile
    }

    fun listLocalBackups(context: Context): List<LocalBackupFileInfo> {
        val dir = File(context.filesDir, LOCAL_BACKUPS_DIR)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".zip", ignoreCase = true) || it.name.endsWith(".json", ignoreCase = true)) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val header = ByteArray(16)
                val readCount = runCatching {
                    file.inputStream().use { it.read(header) }
                }.getOrDefault(0)
                val isEnc = readCount >= 9 && KasCryptoStream.isEncryptedBytes(header.copyOf(readCount))
                LocalBackupFileInfo(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    modifiedTimeMillis = file.lastModified(),
                    sizeBytes = file.length(),
                    isEncrypted = isEnc
                )
            }
            .orEmpty()
    }

    private fun pruneLocalArchive(dir: File, maxKeep: Int) {
        val files = dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        if (files.size > maxKeep) {
            files.drop(maxKeep).forEach { it.delete() }
        }
    }

    suspend fun inspectBackupBytes(
        context: Context,
        rawBytes: ByteArray,
        sourceLabel: String,
        password: String? = null,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao()
    ): BackupInspectOutcome {
        if (rawBytes.isEmpty()) {
            return BackupInspectOutcome.Invalid("File backup kosong.", BackupErrorType.CORRUPTED_FILE)
        }

        val isEncrypted = KasCryptoStream.isEncryptedBytes(rawBytes)
        if (isEncrypted && password.isNullOrEmpty()) {
            return BackupInspectOutcome.NeedsPassword
        }

        val workingBytes = if (isEncrypted) {
            try {
                KasCryptoStream.decryptBytes(rawBytes, password!!)
            } catch (e: BackupDecryptionException) {
                return BackupInspectOutcome.Invalid(
                    e.message ?: "Password salah atau file backup terenkripsi rusak.",
                    BackupErrorType.WRONG_PASSWORD
                )
            }
        } else {
            rawBytes
        }

        val inspectedData = if (isZipBytes(workingBytes)) {
            parseAndVerifyZip(workingBytes, sourceLabel, isEncrypted)
                .getOrElse { err ->
                    return BackupInspectOutcome.Invalid(
                        err.message ?: "File backup .zip rusak atau checksum tidak valid.",
                        BackupErrorType.CORRUPTED_FILE
                    )
                }
        } else {
            // Support legacy .json backup v2.0 / v2.1 (or plaintext JSON exported directly)
            val jsonRes = runCatching {
                val jsonText = workingBytes.toString(Charsets.UTF_8)
                val payload = BackupJsonCodec.decodePayload(jsonText)
                InspectedBackupData(
                    sourceLabel = sourceLabel,
                    isZipArchive = false,
                    isEncrypted = isEncrypted,
                    manifest = null,
                    payload = payload,
                    photoBytesByEntryPath = emptyMap()
                )
            }
            jsonRes.getOrElse { err ->
                return BackupInspectOutcome.Invalid(
                    err.message ?: "Format file backup tidak dikenali (.zip/.json).",
                    BackupErrorType.CORRUPTED_FILE
                )
            }
        }

        val preview = computeRestorePreview(
            context = context,
            data = inspectedData,
            dao = dao,
            goalDao = goalDao
        )
        return BackupInspectOutcome.Ready(inspectedData, preview)
    }

    private fun parseAndVerifyZip(
        zipBytes: ByteArray,
        sourceLabel: String,
        isEncrypted: Boolean
    ): Result<InspectedBackupData> = runCatching {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val safeName = entry.name.replace('\\', '/').trimStart('/')
                    require(!safeName.contains("..")) { "Entri path berbahaya di dalam file .zip." }
                    val buffer = ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var totalRead = 0L
                    while (true) {
                        val n = zis.read(chunk)
                        if (n <= 0) break
                        totalRead += n
                        require(totalRead <= 64L * 1024L * 1024L) { "Ukuran entri backup melebihi batas aman." }
                        buffer.write(chunk, 0, n)
                    }
                    entries[safeName] = buffer.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val manifestBytes = entries[ENTRY_MANIFEST]
            ?: error("File manifest.json tidak ditemukan di dalam arsip backup .zip.")
        val dataBytes = entries[ENTRY_DATA]
            ?: error("File data.json tidak ditemukan di dalam arsip backup .zip.")

        val manifest = decodeManifest(manifestBytes.toString(Charsets.UTF_8))
        require(manifest.format == "KasKelasBackupZip") { "Format manifest backup tidak dikenali." }
        require(manifest.schemaVersion in 1..KasBackupPayload.CURRENT_SCHEMA_VERSION + 2) {
            "Versi skema backup (v${manifest.schemaVersion}) belum didukung oleh versi aplikasi ini."
        }

        // Strict SHA-256 verification for every listed entry AND every photo present
        val expectedDataSha = manifest.checksums[ENTRY_DATA]
            ?: error("Checksum data.json tidak tercatat pada manifest.")
        val actualDataSha = BackupJsonCodec.sha256Hex(dataBytes)
        require(expectedDataSha.equals(actualDataSha, ignoreCase = true)) {
            "Checksum data.json tidak cocok! File backup mungkin rusak atau dimodifikasi."
        }

        val photoBytes = linkedMapOf<String, ByteArray>()
        for ((path, expectedSha) in manifest.checksums) {
            if (path == ENTRY_DATA) continue
            val entryBytes = entries[path]
                ?: error("File lampiran '$path' hilang dari arsip backup.")
            val actualSha = BackupJsonCodec.sha256Hex(entryBytes)
            require(expectedSha.equals(actualSha, ignoreCase = true)) {
                "Checksum file '$path' tidak cocok! Arsip backup rusak."
            }
            if (path.startsWith(PHOTOS_PREFIX)) {
                photoBytes[path] = entryBytes
            }
        }

        val payload = BackupJsonCodec.decodePayload(dataBytes.toString(Charsets.UTF_8))
        if (manifest.transactionCount > 0 && payload.transactions.size != manifest.transactionCount) {
            error("Jumlah transaksi pada manifest tidak cocok dengan data.json.")
        }

        InspectedBackupData(
            sourceLabel = sourceLabel,
            isZipArchive = true,
            isEncrypted = isEncrypted,
            manifest = manifest,
            payload = payload,
            photoBytesByEntryPath = photoBytes
        )
    }

    suspend fun computeRestorePreview(
        context: Context,
        data: InspectedBackupData,
        dao: TransactionDao,
        goalDao: GoalDao?
    ): RestorePreviewSummary {
        val payload = data.payload
        val existingTxsAll = dao.getAllTransactionsIncludingDeletedSync()
        val existingActiveTxs = existingTxsAll.filter { !it.isDeleted }
        val existingTxKeys = mutableSetOf<String>()
        for (tx in existingTxsAll) {
            existingTxKeys.add(BackupJsonCodec.transactionDedupeKey(tx))
            existingTxKeys.add(BackupJsonCodec.legacyTransactionHash(tx))
        }

        var txAddMerge = 0
        var txSkipMerge = 0
        val mergeAddedTxs = mutableListOf<TransactionEntity>()
        val seenIncomingTxKeys = mutableSetOf<String>()

        for (tx in payload.transactions) {
            val uuidKey = tx.uuid.trim().takeIf { it.isNotBlank() }?.let { "uuid:$it" }
            val hashKey = BackupJsonCodec.legacyTransactionHash(tx)
            val alreadyExists = (uuidKey != null && (uuidKey in existingTxKeys || uuidKey in seenIncomingTxKeys)) ||
                hashKey in existingTxKeys ||
                hashKey in seenIncomingTxKeys
            if (alreadyExists) {
                txSkipMerge++
            } else {
                if (uuidKey != null) seenIncomingTxKeys.add(uuidKey)
                seenIncomingTxKeys.add(hashKey)
                txAddMerge++
                mergeAddedTxs.add(tx)
            }
        }

        val existingGoals = goalDao?.getAllGoalsSync().orEmpty()
        val existingGoalMap = existingGoals.associateBy { BackupJsonCodec.goalDedupeKey(it) }.toMutableMap()
        var goalsAddMerge = 0
        var goalsSkipMerge = 0
        val idMap = mutableMapOf<Long, Long>()
        var syntheticNextId = -1L

        for (goal in payload.goals) {
            val key = BackupJsonCodec.goalDedupeKey(goal)
            val match = existingGoalMap[key]
            if (match != null) {
                goalsSkipMerge++
                idMap[goal.id] = match.id
            } else {
                goalsAddMerge++
                val tempId = syntheticNextId--
                idMap[goal.id] = tempId
                existingGoalMap[key] = goal.copy(id = tempId)
            }
        }

        val existingContribs = goalDao?.getAllContributionsSync().orEmpty()
        val existingContribKeys = existingContribs.map {
            BackupJsonCodec.goalContributionDedupeKey(it.goalId, it)
        }.toMutableSet()
        var contribAddMerge = 0
        var contribSkipMerge = 0
        for (c in payload.goalContributions) {
            val mappedGoalId = idMap[c.goalId]
            if (mappedGoalId == null) {
                contribSkipMerge++
                continue
            }
            val key = BackupJsonCodec.goalContributionDedupeKey(mappedGoalId, c)
            if (key in existingContribKeys) {
                contribSkipMerge++
            } else {
                existingContribKeys.add(key)
                contribAddMerge++
            }
        }

        val existingRoster = KasReminderManager.getStudentRoster(context)
        val existingRosterLower = existingRoster.map { it.trim().lowercase() }.toMutableSet()
        var rosterAddMerge = 0
        var rosterSkipMerge = 0
        for (name in payload.studentRoster) {
            val norm = name.trim().lowercase()
            if (norm.isNotBlank() && norm !in existingRosterLower) {
                existingRosterLower.add(norm)
                rosterAddMerge++
            } else {
                rosterSkipMerge++
            }
        }

        val currentBalance = existingActiveTxs.sumOf { if (it.isIncome) it.amount else -it.amount }
        val mergeAddedBalance = mergeAddedTxs.filter { !it.isDeleted }.sumOf { if (it.isIncome) it.amount else -it.amount }
        val backupBalance = payload.balance

        val mergeCounts = ModePreviewCounts(
            transactionsAdded = txAddMerge,
            transactionsReplaced = 0,
            transactionsSkipped = txSkipMerge,
            goalsAdded = goalsAddMerge,
            goalsReplaced = 0,
            goalsSkipped = goalsSkipMerge,
            contributionsAdded = contribAddMerge,
            contributionsReplaced = 0,
            contributionsSkipped = contribSkipMerge,
            rosterAdded = rosterAddMerge,
            rosterReplaced = 0,
            rosterSkipped = rosterSkipMerge,
            resultingBalance = currentBalance + mergeAddedBalance
        )

        val replaceCounts = ModePreviewCounts(
            transactionsAdded = 0,
            transactionsReplaced = payload.transactions.size,
            transactionsSkipped = 0,
            goalsAdded = 0,
            goalsReplaced = payload.goals.size,
            goalsSkipped = 0,
            contributionsAdded = 0,
            contributionsReplaced = payload.goalContributions.size,
            contributionsSkipped = 0,
            rosterAdded = 0,
            rosterReplaced = payload.studentRoster.size,
            rosterSkipped = 0,
            resultingBalance = backupBalance
        )

        val dateSource = payload.activeTransactions.ifEmpty { payload.transactions }
        val minDate = dateSource.minOfOrNull { it.dateMillis }
        val maxDate = dateSource.maxOfOrNull { it.dateMillis }

        return RestorePreviewSummary(
            sourceLabel = data.sourceLabel,
            isZipArchive = data.isZipArchive,
            isEncrypted = data.isEncrypted,
            backupSchemaVersion = payload.schemaVersion,
            backupAppVersion = data.manifest?.appVersion,
            backupCreatedAtMillis = payload.exportedAtMillis,
            totalTransactionsInBackup = payload.transactions.size,
            totalGoalsInBackup = payload.goals.size,
            totalContributionsInBackup = payload.goalContributions.size,
            totalRosterInBackup = payload.studentRoster.size,
            photosCount = data.photoBytesByEntryPath.size,
            dateRangeStartMillis = minDate,
            dateRangeEndMillis = maxDate,
            mergePreview = mergeCounts,
            replacePreview = replaceCounts
        )
    }

    private fun encodeManifest(m: BackupManifest): String {
        val root = JSONObject().apply {
            put("format", m.format)
            put("formatVersion", m.formatVersion)
            put("appVersion", m.appVersion)
            put("appVersionCode", m.appVersionCode)
            put("schemaVersion", m.schemaVersion)
            put("dbSchemaVersion", m.dbSchemaVersion)
            put("createdAtMillis", m.createdAtMillis)
            put("counts", JSONObject().apply {
                put("transactions", m.transactionCount)
                put("goals", m.goalCount)
                put("goalContributions", m.goalContributionCount)
                put("studentRoster", m.rosterCount)
                put("photos", m.photoCount)
                put("auditLogs", m.auditLogCount)
                put("cashOpnames", m.opnameCount)
                put("isBookLocked", m.isBookLocked)
            })
            val cs = JSONObject()
            m.checksums.forEach { (k, v) -> cs.put(k, v) }
            put("checksums", cs)
        }
        return root.toString(2)
    }

    private fun decodeManifest(json: String): BackupManifest {
        val root = JSONObject(json)
        val counts = root.optJSONObject("counts")
        val csObj = root.optJSONObject("checksums") ?: JSONObject()
        val checksums = linkedMapOf<String, String>()
        val keys = csObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            checksums[k] = csObj.optString(k, "")
        }
        return BackupManifest(
            format = root.optString("format", ""),
            formatVersion = root.optInt("formatVersion", 1),
            appVersion = root.optString("appVersion", ""),
            appVersionCode = root.optInt("appVersionCode", 0),
            schemaVersion = root.optInt("schemaVersion", 1),
            dbSchemaVersion = root.optInt("dbSchemaVersion", 2),
            createdAtMillis = root.optLong("createdAtMillis", 0L),
            transactionCount = counts?.optInt("transactions", 0) ?: 0,
            goalCount = counts?.optInt("goals", 0) ?: 0,
            goalContributionCount = counts?.optInt("goalContributions", 0) ?: 0,
            rosterCount = counts?.optInt("studentRoster", 0) ?: 0,
            photoCount = counts?.optInt("photos", 0) ?: 0,
            checksums = checksums,
            auditLogCount = counts?.optInt("auditLogs", 0) ?: 0,
            opnameCount = counts?.optInt("cashOpnames", 0) ?: 0,
            isBookLocked = counts?.optBoolean("isBookLocked", false) ?: false
        )
    }

    private fun isZipBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == ZIP_MAGIC[0] &&
            bytes[1] == ZIP_MAGIC[1] &&
            bytes[2] == ZIP_MAGIC[2] &&
            bytes[3] == ZIP_MAGIC[3]
    }
}
