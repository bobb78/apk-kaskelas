package com.example.backup

import android.content.Context
import com.example.BuildConfig
import com.example.data.FileSafetyUtils
import com.example.data.GoalDao
import com.example.data.KasDatabase
import com.example.data.KasDomainCalculator
import com.example.data.ReceiptImageStorage
import com.example.data.SignatureStorage
import com.example.data.TransactionDao
import com.example.data.TransactionEntity
import com.example.diagnostics.LocalDiagnosticsLogger
import com.example.reminder.KasReminderManager
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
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
    val photoBytesByEntryPath: Map<String, ByteArray> = emptyMap(),
    val signatureBytesByEntryPath: Map<String, ByteArray> = emptyMap(),
    val photoFilesByEntryPath: Map<String, File> = emptyMap(),
    val signatureFilesByEntryPath: Map<String, File> = emptyMap(),
    val stagingDirToCleanup: File? = null
) {
    val photoEntryCount: Int
        get() = maxOf(photoBytesByEntryPath.size, photoFilesByEntryPath.size)

    val signatureEntryCount: Int
        get() = maxOf(signatureBytesByEntryPath.size, signatureFilesByEntryPath.size)

    fun hasSignatureEntry(entryPath: String?): Boolean {
        if (entryPath.isNullOrBlank()) return false
        return signatureBytesByEntryPath.containsKey(entryPath) ||
            signatureFilesByEntryPath[entryPath]?.let { it.exists() && it.length() > 0L } == true
    }

    fun readSignatureBytes(entryPath: String): ByteArray? {
        return signatureBytesByEntryPath[entryPath]
            ?: signatureFilesByEntryPath[entryPath]?.takeIf { it.exists() && it.length() > 0L }?.readBytes()
    }

    fun copyPhotoTo(entryPath: String, destFile: File): Boolean {
        val stagedFile = photoFilesByEntryPath[entryPath]
        if (stagedFile != null && stagedFile.exists() && stagedFile.length() > 0L) {
            FileSafetyUtils.writeAtomic(destFile) { out ->
                BufferedInputStream(FileInputStream(stagedFile)).use { it.copyTo(out) }
            }
            return true
        }
        val bytes = photoBytesByEntryPath[entryPath] ?: return false
        if (bytes.isEmpty()) return false
        FileSafetyUtils.writeBytesAtomic(destFile, bytes)
        return true
    }

    fun cleanupStaging() {
        runCatching { stagingDirToCleanup?.deleteRecursively() }
    }
}

sealed class BackupInspectOutcome {
    data object NeedsPassword : BackupInspectOutcome()
    data class Invalid(val message: String, val errorType: BackupErrorType) : BackupInspectOutcome()
    data class Ready(
        val data: InspectedBackupData,
        val preview: RestorePreviewSummary
    ) : BackupInspectOutcome()
}

/**
 * Handles v3.0.1 .zip backup creation via streaming disk writes (1 photo compressed & written at a time,
 * AES-256-GCM stream encryption, atomic .tmp -> fsync -> rename), plus streaming inspection/verification
 * directly to disk staging to keep peak heap bounded even with 5,000+ transactions and 500+ photos.
 */
object KasZipBackupEngine {

    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_DATA = "data.json"
    private const val PHOTOS_PREFIX = "photos/"
    private const val SIGNATURES_PREFIX = "signatures/"
    private const val LOCAL_BACKUPS_DIR = "backups"
    const val MAX_STORED_BACKUPS = 5

    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun createZipBackupToFile(
        context: Context,
        payload: KasBackupPayload,
        targetZipFile: File,
        password: String? = null
    ): BackupManifest {
        val rawZipTmp = File(context.cacheDir, ".zip_build_${System.nanoTime()}.tmp")
        try {
            val bundledMap = linkedMapOf<String, String>()
            val usedFilenames = mutableSetOf<String>()
            val checksums = linkedMapOf<String, String>()
            var photoCount = 0
            var signatureCount = 0

            val normalizedGoals = payload.goals.map { goal ->
                if (goal.uuid.isBlank()) goal.copy(uuid = UUID.randomUUID().toString()) else goal
            }
            val normalizedContribs = payload.goalContributions.map { c ->
                if (c.uuid.isBlank()) c.copy(uuid = UUID.randomUUID().toString()) else c
            }
            val normalizedClasses = payload.classes.map { cls ->
                if (cls.uuid.isBlank()) cls.copy(uuid = UUID.randomUUID().toString()) else cls
            }
            val classUuidById = normalizedClasses.associate { it.id to it.uuid }
            val normalizedSettings = payload.classSettings.map { cs ->
                if (cs.uuid.isBlank()) cs.copy(uuid = UUID.randomUUID().toString()) else cs
            }
            val normalizedMembers = payload.members.map { m ->
                if (m.uuid.isBlank()) m.copy(uuid = UUID.randomUUID().toString()) else m
            }

            val bundledSignatures = linkedMapOf<String, String>()
            lateinit var manifest: BackupManifest

            ZipOutputStream(BufferedOutputStream(FileOutputStream(rawZipTmp))).use { zos ->
                // 1. Stream photos 1-by-1 so peak heap never holds 500 compressed JPEGs at once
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
                            checksums[baseName] = BackupJsonCodec.sha256Hex(jpegBytes)
                            zos.putNextEntry(ZipEntry(baseName))
                            zos.write(jpegBytes)
                            zos.closeEntry()
                            bundledMap[cleanUuid] = baseName
                            photoCount++
                        }
                    }
                    txWithUuid
                }

                // 2. Stream signatures 1-by-1
                normalizedSettings.forEach { cs ->
                    val clsUuid = classUuidById[cs.kelasId] ?: "default-kelas-uuid-${cs.kelasId}"
                    val safeUuid = clsUuid.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }
                    SignatureStorage.exportPngBytes(cs.treasurerSignaturePath)?.let { bytes ->
                        val path = "${SIGNATURES_PREFIX}sig_${safeUuid}_${SignatureStorage.ROLE_TREASURER}.png"
                        checksums[path] = BackupJsonCodec.sha256Hex(bytes)
                        zos.putNextEntry(ZipEntry(path))
                        zos.write(bytes)
                        zos.closeEntry()
                        bundledSignatures["$clsUuid|${SignatureStorage.ROLE_TREASURER}"] = path
                        signatureCount++
                    }
                    SignatureStorage.exportPngBytes(cs.presidentSignaturePath)?.let { bytes ->
                        val path = "${SIGNATURES_PREFIX}sig_${safeUuid}_${SignatureStorage.ROLE_PRESIDENT}.png"
                        checksums[path] = BackupJsonCodec.sha256Hex(bytes)
                        zos.putNextEntry(ZipEntry(path))
                        zos.write(bytes)
                        zos.closeEntry()
                        bundledSignatures["$clsUuid|${SignatureStorage.ROLE_PRESIDENT}"] = path
                        signatureCount++
                    }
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
                    memberOverrides = normalizedOverrides,
                    classes = normalizedClasses,
                    classSettings = normalizedSettings,
                    members = normalizedMembers,
                    bundledSignaturePathsByKey = bundledSignatures
                )

                // 3. Encode & write data.json
                val dataJsonBytes = BackupJsonCodec.encodePayload(enrichedPayload).toByteArray(Charsets.UTF_8)
                checksums[ENTRY_DATA] = BackupJsonCodec.sha256Hex(dataJsonBytes)
                zos.putNextEntry(ZipEntry(ENTRY_DATA))
                zos.write(dataJsonBytes)
                zos.closeEntry()

                // 4. Write manifest.json
                manifest = BackupManifest(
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
                    photoCount = photoCount,
                    checksums = checksums,
                    auditLogCount = enrichedPayload.auditLogs.size,
                    opnameCount = enrichedPayload.cashOpnames.size,
                    isBookLocked = enrichedPayload.bookLock?.isLocked == true || enrichedPayload.bookLocks.any { it.isLocked },
                    classCount = enrichedPayload.classes.size,
                    memberCount = enrichedPayload.members.size,
                    signatureCount = signatureCount
                )
                val manifestBytes = encodeManifest(manifest).toByteArray(Charsets.UTF_8)
                zos.putNextEntry(ZipEntry(ENTRY_MANIFEST))
                zos.write(manifestBytes)
                zos.closeEntry()
                zos.flush()
            }

            if (!password.isNullOrBlank()) {
                FileSafetyUtils.writeAtomic(targetZipFile) { out ->
                    BufferedInputStream(FileInputStream(rawZipTmp)).use { input ->
                        KasCryptoStream.encryptStream(input, out, password)
                    }
                }
            } else {
                FileSafetyUtils.writeAtomic(targetZipFile) { out ->
                    BufferedInputStream(FileInputStream(rawZipTmp)).use { input ->
                        input.copyTo(out)
                    }
                }
            }
            return manifest
        } finally {
            runCatching { rawZipTmp.delete() }
        }
    }

    fun createZipBackupBytes(
        context: Context,
        payload: KasBackupPayload,
        password: String? = null
    ): Pair<ByteArray, BackupManifest> {
        val tmpZip = File(context.cacheDir, ".zip_mem_${System.nanoTime()}.tmp")
        return try {
            val manifest = createZipBackupToFile(context, payload, tmpZip, password)
            tmpZip.readBytes() to manifest
        } finally {
            runCatching { tmpZip.delete() }
        }
    }

    fun saveToLocalArchive(
        context: Context,
        bytes: ByteArray,
        isEncrypted: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): File {
        val outFile = buildLocalArchiveTargetFile(context, isEncrypted, timestampMillis)
        FileSafetyUtils.writeBytesAtomic(outFile, bytes)
        pruneLocalArchive(outFile.parentFile!!, MAX_STORED_BACKUPS)
        return outFile
    }

    fun saveFileToLocalArchive(
        context: Context,
        sourceFile: File,
        isEncrypted: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): File {
        val outFile = buildLocalArchiveTargetFile(context, isEncrypted, timestampMillis)
        BufferedInputStream(FileInputStream(sourceFile)).use { input ->
            FileSafetyUtils.copyStreamAtomic(input, outFile)
        }
        pruneLocalArchive(outFile.parentFile!!, MAX_STORED_BACKUPS)
        return outFile
    }

    private fun buildLocalArchiveTargetFile(
        context: Context,
        isEncrypted: Boolean,
        timestampMillis: Long
    ): File {
        val dir = File(context.filesDir, LOCAL_BACKUPS_DIR).apply {
            if (!exists()) mkdirs()
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Jakarta")
        }.format(Date(timestampMillis))
        val suffix = if (isEncrypted) "_enc.zip" else ".zip"
        var outFile = File(dir, "KasKelas_Backup_$stamp$suffix")
        if (outFile.exists()) {
            var seq = 1
            val msPart = (timestampMillis % 1000).toString().padStart(3, '0')
            outFile = File(dir, "KasKelas_Backup_${stamp}_$msPart$suffix")
            while (outFile.exists()) {
                outFile = File(dir, "KasKelas_Backup_${stamp}_${msPart}_$seq$suffix")
                seq++
            }
        }
        return outFile
    }

    fun listLocalBackups(context: Context): List<LocalBackupFileInfo> {
        val dir = File(context.filesDir, LOCAL_BACKUPS_DIR)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter {
                it.isFile &&
                    !it.name.startsWith(".") &&
                    !it.name.endsWith(".tmp", ignoreCase = true) &&
                    (it.name.endsWith(".zip", ignoreCase = true) || it.name.endsWith(".json", ignoreCase = true))
            }
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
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
            ?.filter {
                it.isFile &&
                    !it.name.startsWith(".") &&
                    !it.name.endsWith(".tmp", ignoreCase = true)
            }
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            ?: return
        if (files.size > maxKeep) {
            files.drop(maxKeep).forEach { it.delete() }
        }
    }

    suspend fun inspectBackupFile(
        context: Context,
        backupFile: File,
        sourceLabel: String,
        password: String? = null,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): BackupInspectOutcome {
        if (!backupFile.exists() || backupFile.length() <= 0L) {
            return BackupInspectOutcome.Invalid("File backup kosong atau tidak ditemukan.", BackupErrorType.CORRUPTED_FILE)
        }
        val header = ByteArray(16)
        val headerRead = runCatching {
            backupFile.inputStream().use { it.read(header) }
        }.getOrDefault(0)
        val headerSlice = header.copyOf(headerRead)
        val isEncrypted = KasCryptoStream.isEncryptedBytes(headerSlice)
        if (isEncrypted && password.isNullOrEmpty()) {
            return BackupInspectOutcome.NeedsPassword
        }

        val decryptedTemp = if (isEncrypted) {
            File(context.cacheDir, ".zip_dec_${System.nanoTime()}.tmp")
        } else {
            null
        }

        return try {
            val workingFile = if (isEncrypted && decryptedTemp != null) {
                try {
                    BufferedInputStream(FileInputStream(backupFile)).use { input ->
                        BufferedOutputStream(FileOutputStream(decryptedTemp)).use { output ->
                            KasCryptoStream.decryptStream(input, output, password!!)
                        }
                    }
                    decryptedTemp
                } catch (e: BackupDecryptionException) {
                    return BackupInspectOutcome.Invalid(
                        e.message ?: "Password salah atau file backup terenkripsi rusak.",
                        BackupErrorType.WRONG_PASSWORD
                    )
                }
            } else {
                backupFile
            }

            val workHeader = ByteArray(4)
            val workHeaderRead = runCatching {
                workingFile.inputStream().use { it.read(workHeader) }
            }.getOrDefault(0)
            val isZip = workHeaderRead >= 4 && isZipBytes(workHeader)

            val inspectedData = if (isZip) {
                BufferedInputStream(FileInputStream(workingFile)).use { bis ->
                    parseAndVerifyZipStream(context, bis, sourceLabel, isEncrypted)
                }.getOrElse { err ->
                    LocalDiagnosticsLogger.logError(context, "ZipInspect", "Arsip .zip tidak valid", err)
                    return BackupInspectOutcome.Invalid(
                        err.message ?: "File backup .zip rusak atau checksum tidak valid.",
                        BackupErrorType.CORRUPTED_FILE
                    )
                }
            } else {
                val jsonRes = runCatching {
                    val jsonText = workingFile.readText(Charsets.UTF_8)
                    val payload = BackupJsonCodec.decodePayload(jsonText)
                    InspectedBackupData(
                        sourceLabel = sourceLabel,
                        isZipArchive = false,
                        isEncrypted = isEncrypted,
                        manifest = null,
                        payload = payload
                    )
                }
                jsonRes.getOrElse { err ->
                    LocalDiagnosticsLogger.logError(context, "ZipInspect", "Format backup file tidak valid", err)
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
                goalDao = goalDao,
                database = database
            )
            BackupInspectOutcome.Ready(inspectedData, preview)
        } finally {
            runCatching { decryptedTemp?.delete() }
        }
    }

    suspend fun inspectBackupBytes(
        context: Context,
        rawBytes: ByteArray,
        sourceLabel: String,
        password: String? = null,
        dao: TransactionDao = KasDatabase.getDatabase(context).transactionDao(),
        goalDao: GoalDao? = KasDatabase.getDatabase(context).goalDao(),
        database: KasDatabase? = null
    ): BackupInspectOutcome {
        if (rawBytes.isEmpty()) {
            return BackupInspectOutcome.Invalid("File backup kosong.", BackupErrorType.CORRUPTED_FILE)
        }

        val isEncrypted = KasCryptoStream.isEncryptedBytes(rawBytes)
        if (isEncrypted && password.isNullOrEmpty()) {
            return BackupInspectOutcome.NeedsPassword
        }

        val decryptedTemp = if (isEncrypted) {
            File(context.cacheDir, ".zip_dec_${System.nanoTime()}.tmp")
        } else {
            null
        }

        return try {
            val inspectedData = if (isEncrypted && decryptedTemp != null) {
                try {
                    BufferedOutputStream(FileOutputStream(decryptedTemp)).use { out ->
                        KasCryptoStream.decryptStream(ByteArrayInputStream(rawBytes), out, password!!)
                    }
                } catch (e: BackupDecryptionException) {
                    return BackupInspectOutcome.Invalid(
                        e.message ?: "Password salah atau file backup terenkripsi rusak.",
                        BackupErrorType.WRONG_PASSWORD
                    )
                }
                val hdr = ByteArray(4)
                val hdrRead = runCatching { decryptedTemp.inputStream().use { it.read(hdr) } }.getOrDefault(0)
                if (hdrRead >= 4 && isZipBytes(hdr)) {
                    BufferedInputStream(FileInputStream(decryptedTemp)).use { bis ->
                        parseAndVerifyZipStream(context, bis, sourceLabel, isEncrypted = true)
                    }.getOrElse { err ->
                        LocalDiagnosticsLogger.logError(context, "ZipInspect", "Arsip terenkripsi tidak valid", err)
                        return BackupInspectOutcome.Invalid(
                            err.message ?: "File backup .zip rusak atau checksum tidak valid.",
                            BackupErrorType.CORRUPTED_FILE
                        )
                    }
                } else {
                    val jsonRes = runCatching {
                        val payload = BackupJsonCodec.decodePayload(decryptedTemp.readText(Charsets.UTF_8))
                        InspectedBackupData(
                            sourceLabel = sourceLabel,
                            isZipArchive = false,
                            isEncrypted = true,
                            manifest = null,
                            payload = payload
                        )
                    }
                    jsonRes.getOrElse { err ->
                        LocalDiagnosticsLogger.logError(context, "ZipInspect", "Format backup terenkripsi tidak valid", err)
                        return BackupInspectOutcome.Invalid(
                            err.message ?: "Format file backup tidak dikenali (.zip/.json).",
                            BackupErrorType.CORRUPTED_FILE
                        )
                    }
                }
            } else if (isZipBytes(rawBytes)) {
                parseAndVerifyZipStream(context, ByteArrayInputStream(rawBytes), sourceLabel, isEncrypted = false)
                    .getOrElse { err ->
                        LocalDiagnosticsLogger.logError(context, "ZipInspect", "Arsip byte .zip tidak valid", err)
                        return BackupInspectOutcome.Invalid(
                            err.message ?: "File backup .zip rusak atau checksum tidak valid.",
                            BackupErrorType.CORRUPTED_FILE
                        )
                    }
            } else {
                val jsonRes = runCatching {
                    val jsonText = rawBytes.toString(Charsets.UTF_8)
                    val payload = BackupJsonCodec.decodePayload(jsonText)
                    InspectedBackupData(
                        sourceLabel = sourceLabel,
                        isZipArchive = false,
                        isEncrypted = false,
                        manifest = null,
                        payload = payload
                    )
                }
                jsonRes.getOrElse { err ->
                    LocalDiagnosticsLogger.logError(context, "ZipInspect", "Format byte backup tidak valid", err)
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
                goalDao = goalDao,
                database = database
            )
            BackupInspectOutcome.Ready(inspectedData, preview)
        } finally {
            runCatching { decryptedTemp?.delete() }
        }
    }

    private fun parseAndVerifyZipStream(
        context: Context,
        zipInputStream: InputStream,
        sourceLabel: String,
        isEncrypted: Boolean
    ): Result<InspectedBackupData> {
        val stagingDir = File(context.cacheDir, "zip_inspect_${System.nanoTime()}").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val res = runCatching {
            val stagingCanonical = stagingDir.canonicalPath + File.separator
            var manifestBytes: ByteArray? = null
            var dataBytes: ByteArray? = null
            val computedShaByPath = linkedMapOf<String, String>()
            val stagedFileByPath = linkedMapOf<String, File>()
            val chunk = ByteArray(16 * 1024)

            ZipInputStream(zipInputStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val safeName = entry.name.replace('\\', '/').trimStart('/')
                        require(!safeName.contains("..")) { "Entri path berbahaya di dalam file .zip." }
                        val digest = MessageDigest.getInstance("SHA-256")
                        var totalRead = 0L

                        if (safeName == ENTRY_MANIFEST || safeName == ENTRY_DATA) {
                            val baos = ByteArrayOutputStream()
                            while (true) {
                                val n = zis.read(chunk)
                                if (n <= 0) break
                                totalRead += n
                                require(totalRead <= 64L * 1024L * 1024L) { "Ukuran entri backup melebihi batas aman." }
                                digest.update(chunk, 0, n)
                                baos.write(chunk, 0, n)
                            }
                            val bytes = baos.toByteArray()
                            computedShaByPath[safeName] = digest.digest().joinToString("") { "%02x".format(it) }
                            if (safeName == ENTRY_MANIFEST) manifestBytes = bytes else dataBytes = bytes
                        } else {
                            val targetFile = File(stagingDir, safeName)
                            require(targetFile.canonicalPath.startsWith(stagingCanonical)) {
                                "Entri path berbahaya di dalam file .zip."
                            }
                            targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
                            BufferedOutputStream(FileOutputStream(targetFile)).use { out ->
                                while (true) {
                                    val n = zis.read(chunk)
                                    if (n <= 0) break
                                    totalRead += n
                                    require(totalRead <= 64L * 1024L * 1024L) { "Ukuran entri backup melebihi batas aman." }
                                    digest.update(chunk, 0, n)
                                    out.write(chunk, 0, n)
                                }
                            }
                            computedShaByPath[safeName] = digest.digest().joinToString("") { "%02x".format(it) }
                            stagedFileByPath[safeName] = targetFile
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val mBytes = manifestBytes
                ?: error("File manifest.json tidak ditemukan di dalam arsip backup .zip.")
            val dBytes = dataBytes
                ?: error("File data.json tidak ditemukan di dalam arsip backup .zip.")

            val manifest = decodeManifest(mBytes.toString(Charsets.UTF_8))
            require(manifest.format == "KasKelasBackupZip") { "Format manifest backup tidak dikenali." }
            require(manifest.schemaVersion in 1..KasBackupPayload.CURRENT_SCHEMA_VERSION + 2) {
                "Versi skema backup (v${manifest.schemaVersion}) belum didukung oleh versi aplikasi ini."
            }

            val expectedDataSha = manifest.checksums[ENTRY_DATA]
                ?: error("Checksum data.json tidak tercatat pada manifest.")
            val actualDataSha = computedShaByPath[ENTRY_DATA] ?: BackupJsonCodec.sha256Hex(dBytes)
            require(expectedDataSha.equals(actualDataSha, ignoreCase = true)) {
                "Checksum data.json tidak cocok! File backup mungkin rusak atau dimodifikasi."
            }

            val photoFiles = linkedMapOf<String, File>()
            val sigFiles = linkedMapOf<String, File>()
            for ((path, expectedSha) in manifest.checksums) {
                if (path == ENTRY_DATA) continue
                val stagedFile = stagedFileByPath[path]
                val actualSha = computedShaByPath[path]
                if (stagedFile == null || actualSha == null) {
                    error("File lampiran '$path' hilang dari arsip backup.")
                }
                require(expectedSha.equals(actualSha, ignoreCase = true)) {
                    "Checksum file '$path' tidak cocok! Arsip backup rusak."
                }
                when {
                    path.startsWith(PHOTOS_PREFIX) -> photoFiles[path] = stagedFile
                    path.startsWith(SIGNATURES_PREFIX) -> sigFiles[path] = stagedFile
                }
            }

            val payload = BackupJsonCodec.decodePayload(dBytes.toString(Charsets.UTF_8))
            if (manifest.transactionCount > 0 && payload.transactions.size != manifest.transactionCount) {
                error("Jumlah transaksi pada manifest tidak cocok dengan data.json.")
            }

            InspectedBackupData(
                sourceLabel = sourceLabel,
                isZipArchive = true,
                isEncrypted = isEncrypted,
                manifest = manifest,
                payload = payload,
                photoBytesByEntryPath = emptyMap(),
                signatureBytesByEntryPath = emptyMap(),
                photoFilesByEntryPath = photoFiles,
                signatureFilesByEntryPath = sigFiles,
                stagingDirToCleanup = stagingDir
            )
        }
        if (res.isFailure) {
            runCatching { stagingDir.deleteRecursively() }
        }
        return res
    }

    suspend fun computeRestorePreview(
        context: Context,
        data: InspectedBackupData,
        dao: TransactionDao,
        goalDao: GoalDao?,
        database: KasDatabase? = null
    ): RestorePreviewSummary {
        val payload = data.payload
        val existingTxsAll = dao.getAllTransactionsIncludingDeletedSync()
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

        val existingClasses = database?.kelasDao()?.getAllClassesSync().orEmpty()
        val existingClassUuids = existingClasses.map { it.uuid.trim().lowercase() }.toSet()
        val existingClassNameYears = existingClasses.map { "${it.nama.trim().lowercase()}|${it.tahunAjaran.trim().lowercase()}" }.toSet()
        val mergeAddedClasses = payload.classes.filter { cls ->
            cls.uuid.trim().lowercase() !in existingClassUuids &&
                "${cls.nama.trim().lowercase()}|${cls.tahunAjaran.trim().lowercase()}" !in existingClassNameYears
        }

        val currentBalance = KasDomainCalculator.computeMultiClassSummary(existingTxsAll, existingClasses).balance
        val mergeAddedBalance = KasDomainCalculator.computeMultiClassSummary(mergeAddedTxs, mergeAddedClasses).balance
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
            photosCount = data.photoEntryCount,
            dateRangeStartMillis = minDate,
            dateRangeEndMillis = maxDate,
            mergePreview = mergeCounts,
            replacePreview = replaceCounts,
            classesCount = payload.classes.size,
            signaturesCount = data.signatureEntryCount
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
                put("classes", m.classCount)
                put("members", m.memberCount)
                put("transactions", m.transactionCount)
                put("goals", m.goalCount)
                put("goalContributions", m.goalContributionCount)
                put("studentRoster", m.rosterCount)
                put("photos", m.photoCount)
                put("signatures", m.signatureCount)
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
            isBookLocked = counts?.optBoolean("isBookLocked", false) ?: false,
            classCount = counts?.optInt("classes", 0) ?: 0,
            memberCount = counts?.optInt("members", 0) ?: 0,
            signatureCount = counts?.optInt("signatures", 0) ?: 0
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
