package com.example.data

import android.content.Context
import androidx.room.withTransaction
import com.example.reminder.GuardianPhoneHelper
import com.example.reminder.KasReminderManager
import com.example.reminder.YearMonthKey
import com.example.widget.KasWidgetUpdater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed class RepoActionResult<out T> {
    data class Success<out T>(val data: T, val message: String = "") : RepoActionResult<T>()
    data class BlockedByLock(val message: String) : RepoActionResult<Nothing>()
    data class Error(val message: String) : RepoActionResult<Nothing>()
}

class BookLockedException(message: String) : IllegalStateException(message)

class KasRepository(
    private val transactionDao: TransactionDao,
    private val goalDao: GoalDao? = null,
    private val auditLogDao: AuditLogDao? = null,
    private val cashOpnameDao: CashOpnameDao? = null,
    private val bookLockDao: BookLockDao? = null,
    private val matrixConfigDao: MatrixConfigDao? = null,
    private val database: KasDatabase? = null,
    private val appContext: Context? = null,
    private val receiptSequenceDao: ReceiptSequenceDao? = null,
    private val memberContactDao: MemberContactDao? = null,
    private val kelasDao: KelasDao? = null,
    private val classSettingsDao: ClassSettingsDao? = null,
    private val memberDao: MemberDao? = null
) {

    // Default global flows (preserved for v2.x unit tests / callers without explicit class switcher)
    val allTransactions: Flow<List<TransactionEntity>> = transactionDao.getAllTransactions()
    val trashedTransactions: Flow<List<TransactionEntity>> = transactionDao.getTrashedTransactions()
    val allGoals: Flow<List<GoalEntity>> = goalDao?.getAllGoals() ?: flowOf(emptyList())
    val allGoalContributions: Flow<List<GoalContributionEntity>> =
        goalDao?.getAllContributions() ?: flowOf(emptyList())

    val allAuditLogs: Flow<List<AuditLogEntity>> = auditLogDao?.getAllLogs() ?: flowOf(emptyList())
    val allCashOpnames: Flow<List<CashOpnameEntity>> = cashOpnameDao?.getAllOpnames() ?: flowOf(emptyList())
    val bookLockState: Flow<BookLockEntity?> = bookLockDao?.observeBookLock() ?: flowOf(null)
    val matrixHolidays: Flow<List<MatrixHolidayEntity>> =
        matrixConfigDao?.observeHolidays() ?: flowOf(emptyList())
    val matrixExemptions: Flow<List<MatrixExemptionEntity>> =
        matrixConfigDao?.observeExemptions() ?: flowOf(emptyList())
    val memberOverrides: Flow<List<MemberDuesOverrideEntity>> =
        matrixConfigDao?.observeOverrides() ?: flowOf(emptyList())
    val allMemberContacts: Flow<List<MemberContactEntity>> =
        memberContactDao?.observeAllContacts() ?: flowOf(emptyList())

    // Multi-class flows (v3.0.0)
    fun hasMultiClassDao(): Boolean = kelasDao != null

    val allClasses: Flow<List<KelasEntity>> = kelasDao?.observeAllClasses() ?: flowOf(emptyList())

    fun observeClassById(kelasId: Long): Flow<KelasEntity?> =
        kelasDao?.observeClassById(kelasId) ?: flowOf(null)

    fun observeClassSettings(kelasId: Long): Flow<ClassSettingsEntity?> =
        classSettingsDao?.observeSettingsForClass(kelasId) ?: flowOf(null)

    fun observeMembersForClass(kelasId: Long): Flow<List<MemberEntity>> =
        memberDao?.observeMembersForClass(kelasId) ?: flowOf(emptyList())

    fun observeActiveMembersForClass(kelasId: Long): Flow<List<MemberEntity>> =
        memberDao?.observeActiveMembersForClass(kelasId) ?: flowOf(emptyList())

    fun observeTransactionsForClass(kelasId: Long): Flow<List<TransactionEntity>> =
        transactionDao.getAllTransactionsForClass(kelasId)

    fun observeTrashedTransactionsForClass(kelasId: Long): Flow<List<TransactionEntity>> =
        transactionDao.getTrashedTransactionsForClass(kelasId)

    fun observeGoalsForClass(kelasId: Long): Flow<List<GoalEntity>> =
        goalDao?.getAllGoalsForClass(kelasId) ?: flowOf(emptyList())

    fun observeGoalContributionsForClass(kelasId: Long): Flow<List<GoalContributionEntity>> =
        goalDao?.getAllContributionsForClass(kelasId) ?: flowOf(emptyList())

    fun observeAuditLogsForClass(kelasId: Long): Flow<List<AuditLogEntity>> =
        auditLogDao?.getAllLogsForClass(kelasId) ?: flowOf(emptyList())

    fun observeCashOpnamesForClass(kelasId: Long): Flow<List<CashOpnameEntity>> =
        cashOpnameDao?.getAllOpnamesForClass(kelasId) ?: flowOf(emptyList())

    fun observeBookLockForClass(kelasId: Long): Flow<BookLockEntity?> =
        bookLockDao?.observeBookLock(kelasId) ?: flowOf(null)

    fun observeHolidaysForClass(kelasId: Long): Flow<List<MatrixHolidayEntity>> =
        matrixConfigDao?.observeHolidaysForClass(kelasId) ?: flowOf(emptyList())

    fun observeExemptionsForClass(kelasId: Long): Flow<List<MatrixExemptionEntity>> =
        matrixConfigDao?.observeExemptionsForClass(kelasId) ?: flowOf(emptyList())

    fun observeOverridesForClass(kelasId: Long): Flow<List<MemberDuesOverrideEntity>> =
        matrixConfigDao?.observeOverridesForClass(kelasId) ?: flowOf(emptyList())

    fun observeContactsForClass(kelasId: Long): Flow<List<MemberContactEntity>> =
        memberContactDao?.observeAllContactsForClass(kelasId) ?: flowOf(emptyList())

    private suspend fun <T> runAtomic(block: suspend () -> T): T {
        val db = database
        return if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private suspend fun appendAuditLog(
        entityType: String,
        entityUuid: String,
        action: AuditAction,
        summary: String,
        beforeJson: String = "",
        afterJson: String = "",
        reason: String = "",
        kelasId: Long = 1L
    ) {
        auditLogDao?.insertLog(
            AuditLogEntity(
                uuid = UUID.randomUUID().toString(),
                timestampMillis = System.currentTimeMillis(),
                entityType = entityType,
                entityUuid = entityUuid,
                action = action.name,
                summary = summary,
                beforeJson = beforeJson,
                afterJson = afterJson,
                reason = reason.trim(),
                kelasId = kelasId
            )
        )
    }

    suspend fun checkClassEditable(kelasId: Long, actionLabel: String = "mengubah data"): String? {
        val k = kelasDao?.getClassById(kelasId) ?: return null
        if (k.isArchived) {
            return "Kelas '${k.nama} (${k.tahunAjaran})' telah diarsipkan (mode baca-saja). " +
                "Buka kembali arsip di Pengganti Kelas untuk $actionLabel."
        }
        return null
    }

    suspend fun getLockDateMillis(kelasId: Long = 1L): Long? {
        return bookLockDao?.getBookLockSync(kelasId)?.lockDateMillis?.let(::normalizeEndOfDayMillis)
    }

    suspend fun checkDateNotLocked(
        dateMillis: Long,
        actionLabel: String = "mengubah data",
        kelasId: Long = 1L
    ): String? {
        val lockMillis = getLockDateMillis(kelasId) ?: return null
        if (dateMillis <= lockMillis) {
            return "Periode sudah ditutup s.d. ${formatLockDate(lockMillis)}. " +
                "Tidak bisa $actionLabel pada tanggal tersebut. Buka kunci terlebih dahulu di menu Tutup Buku."
        }
        return null
    }

    suspend fun checkMonthNotLocked(
        yearMonth: String,
        actionLabel: String,
        kelasId: Long = 1L
    ): String? {
        val ym = YearMonthKey.parse(yearMonth) ?: return null
        val endOfMonth = monthEndMillis(ym)
        val lockMillis = getLockDateMillis(kelasId) ?: return null
        if (endOfMonth <= lockMillis) {
            return "Bulan ${ym.formatLong()} sudah ditutup buku (kunci s.d. ${formatLockDate(lockMillis)}). " +
                "Tidak bisa $actionLabel."
        }
        return null
    }

    private suspend fun deleteReceiptFileIfUnused(receiptUri: String, excludingTxId: Long) {
        if (receiptUri.isBlank()) return
        val otherRefs = transactionDao.countReceiptReferencesExcludingTx(receiptUri, excludingTxId)
        if (otherRefs == 0) {
            ReceiptImageStorage.deleteReceiptIfUnused(receiptUri)
        }
    }

    // --- Queries ---

    fun getTransactionsByType(type: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByType(type)

    fun getTransactionsByCategory(category: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByCategory(category)

    fun getTransactionsByTypeAndCategory(type: String, category: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsByTypeAndCategory(type, category)

    suspend fun getById(id: Long): TransactionEntity? =
        transactionDao.getTransactionById(id)

    fun searchTransactions(query: String): Flow<List<TransactionEntity>> =
        transactionDao.searchTransactions(query)

    // --- Initial Migration & Multi-Class Management (v3.0.0) ---

    suspend fun getClassByIdSync(kelasId: Long): KelasEntity? = kelasDao?.getClassById(kelasId)

    suspend fun getClassSettingsSync(kelasId: Long): ClassSettingsEntity? =
        classSettingsDao?.getSettingsForClassSync(kelasId)

    suspend fun ensureInitialClassAndLegacyMigration(context: Context): Long {
        val kDao = kelasDao ?: return 1L
        val csDao = classSettingsDao
        val mDao = memberDao

        return runAtomic {
            var classes = kDao.getAllClassesSync()
            if (classes.isEmpty()) {
                val now = System.currentTimeMillis()
                kDao.insertClass(
                    KelasEntity(
                        id = 1L,
                        uuid = "default-kelas-uuid-1",
                        nama = "Kas Kelas",
                        tahunAjaran = defaultAcademicYear(now),
                        saldoAwal = 0L,
                        archivedAt = null,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
                classes = kDao.getAllClassesSync()
            }
            val primaryClass = classes.firstOrNull { it.id == 1L } ?: classes.first()
            val legacySettings = KasReminderManager.getSettings(context)
            val legacyRoster = KasReminderManager.getStudentRoster(context)

            if (csDao != null && csDao.getSettingsForClassSync(primaryClass.id) == null) {
                val upgradedName = if (primaryClass.nama == "Kas Kelas" &&
                    legacySettings.classNameLabel.isNotBlank() &&
                    !legacySettings.classNameLabel.equals("Kas Kelas", ignoreCase = true)
                ) {
                    legacySettings.classNameLabel.trim()
                } else {
                    primaryClass.nama
                }
                if (upgradedName != primaryClass.nama) {
                    kDao.updateClass(primaryClass.copy(nama = upgradedName, updatedAtMillis = System.currentTimeMillis()))
                }
                csDao.upsertSettings(
                    ClassSettingsEntity(
                        kelasId = primaryClass.id,
                        namaSekolah = "",
                        monthlyTargetAmount = legacySettings.monthlyTargetAmount,
                        customNote = legacySettings.customNote,
                        showWeek5 = legacySettings.showWeek5,
                        personalWaTemplate = legacySettings.personalWaTemplate,
                        treasurerNameLabel = legacySettings.treasurerNameLabel,
                        presidentNameLabel = legacySettings.presidentNameLabel
                    )
                )
            }

            if (mDao != null && legacyRoster.isNotEmpty() && mDao.getMembersForClassSync(primaryClass.id).isEmpty()) {
                val now = System.currentTimeMillis()
                val entities = legacyRoster.mapNotNull { raw ->
                    val clean = raw.trim()
                    if (clean.isBlank()) null
                    else MemberEntity(
                        kelasId = primaryClass.id,
                        studentKey = normalizeStudentKey(clean),
                        studentName = clean,
                        isActive = true,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                }.distinctBy { it.studentKey }
                if (entities.isNotEmpty()) {
                    mDao.upsertMembers(entities)
                }
            }

            ActiveClassStore.resolveValidActiveClassId(context, kDao)
        }
    }

    suspend fun createClassSafely(
        nama: String,
        tahunAjaran: String,
        saldoAwal: Long = 0L,
        namaSekolah: String = "",
        monthlyTargetAmount: Long = 10_000L,
        treasurerNameLabel: String = "Bendahara Kelas",
        presidentNameLabel: String = "Ketua Kelas"
    ): RepoActionResult<KelasEntity> {
        val kDao = kelasDao ?: return RepoActionResult.Error("Manajemen kelas tidak tersedia.")
        val cleanName = nama.trim()
        val cleanTa = tahunAjaran.trim().ifBlank { defaultAcademicYear() }
        if (cleanName.isBlank()) return RepoActionResult.Error("Nama kelas wajib diisi.")
        if (saldoAwal < 0L) return RepoActionResult.Error("Saldo awal tidak boleh negatif.")

        val now = System.currentTimeMillis()
        val newClass = KelasEntity(
            uuid = UUID.randomUUID().toString(),
            nama = cleanName,
            tahunAjaran = cleanTa,
            saldoAwal = saldoAwal,
            archivedAt = null,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        val saved = runAtomic {
            val newId = kDao.insertClass(newClass)
            val inserted = newClass.copy(id = newId)
            classSettingsDao?.upsertSettings(
                ClassSettingsEntity(
                    kelasId = newId,
                    namaSekolah = namaSekolah.trim(),
                    monthlyTargetAmount = monthlyTargetAmount.coerceAtLeast(1_000L),
                    treasurerNameLabel = treasurerNameLabel.trim().ifBlank { "Bendahara Kelas" },
                    presidentNameLabel = presidentNameLabel.trim().ifBlank { "Ketua Kelas" },
                    updatedAtMillis = now
                )
            )
            appendAuditLog(
                entityType = "KELAS",
                entityUuid = inserted.uuid,
                action = AuditAction.BUAT,
                summary = "Buat kelas baru: ${inserted.displayTitle}",
                afterJson = JSONObject().apply {
                    put("nama", inserted.nama)
                    put("tahunAjaran", inserted.tahunAjaran)
                    put("nominal", inserted.saldoAwal)
                }.toString(),
                kelasId = newId
            )
            inserted
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(saved, "Kelas '${saved.displayTitle}' berhasil dibuat.")
    }

    suspend fun updateClassInfoAndSettingsSafely(
        kelasId: Long,
        nama: String,
        tahunAjaran: String,
        saldoAwal: Long,
        namaSekolah: String,
        monthlyTargetAmount: Long,
        customNote: String,
        showWeek5: Boolean,
        personalWaTemplate: String,
        treasurerNameLabel: String,
        presidentNameLabel: String
    ): RepoActionResult<KelasEntity> {
        val archiveErr = checkClassEditable(kelasId, "mengubah profil & pengaturan kelas")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val kDao = kelasDao ?: return RepoActionResult.Error("Manajemen kelas tidak tersedia.")
        val current = kDao.getClassById(kelasId) ?: return RepoActionResult.Error("Kelas tidak ditemukan.")
        val cleanName = nama.trim().ifBlank { return RepoActionResult.Error("Nama kelas wajib diisi.") }
        val cleanTa = tahunAjaran.trim().ifBlank { current.tahunAjaran }
        if (saldoAwal < 0L) return RepoActionResult.Error("Saldo awal tidak boleh negatif.")

        val now = System.currentTimeMillis()
        val updated = current.copy(
            nama = cleanName,
            tahunAjaran = cleanTa,
            saldoAwal = saldoAwal,
            updatedAtMillis = now
        )
        val existingSettings = classSettingsDao?.getSettingsForClassSync(kelasId)
        val nextSettings = (existingSettings ?: ClassSettingsEntity(kelasId = kelasId)).copy(
            kelasId = kelasId,
            namaSekolah = namaSekolah.trim(),
            monthlyTargetAmount = monthlyTargetAmount.coerceAtLeast(1_000L),
            customNote = customNote.trim().ifBlank { "Mohon segera melunasi iuran kas kelas bulan ini." },
            showWeek5 = showWeek5,
            personalWaTemplate = personalWaTemplate.trim().ifBlank { GuardianPhoneHelper.DEFAULT_PERSONAL_WA_TEMPLATE },
            treasurerNameLabel = treasurerNameLabel.trim().ifBlank { "Bendahara Kelas" },
            presidentNameLabel = presidentNameLabel.trim().ifBlank { "Ketua Kelas" },
            updatedAtMillis = now
        )

        runAtomic {
            kDao.updateClass(updated)
            classSettingsDao?.upsertSettings(nextSettings)
            appendAuditLog(
                entityType = "KELAS",
                entityUuid = updated.uuid,
                action = AuditAction.UBAH,
                summary = "Perbarui pengaturan kelas ${updated.displayTitle}",
                beforeJson = JSONObject().apply {
                    put("nama", current.nama)
                    put("tahunAjaran", current.tahunAjaran)
                    put("nominal", current.saldoAwal)
                }.toString(),
                afterJson = JSONObject().apply {
                    put("nama", updated.nama)
                    put("tahunAjaran", updated.tahunAjaran)
                    put("nominal", updated.saldoAwal)
                }.toString(),
                kelasId = kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(updated, "Pengaturan kelas '${updated.displayTitle}' disimpan.")
    }

    suspend fun updateClassSettingsEntitySafely(settings: ClassSettingsEntity): RepoActionResult<Unit> {
        val archiveErr = checkClassEditable(settings.kelasId, "mengubah pengaturan iuran kelas")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val dao = classSettingsDao ?: return RepoActionResult.Error("Pengaturan kelas tidak tersedia.")
        val now = System.currentTimeMillis()
        runAtomic {
            dao.upsertSettings(settings.copy(updatedAtMillis = now))
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit, "Pengaturan kelas diperbarui.")
    }

    suspend fun archiveClassSafely(kelasId: Long): RepoActionResult<KelasEntity> {
        val kDao = kelasDao ?: return RepoActionResult.Error("Manajemen kelas tidak tersedia.")
        val current = kDao.getClassById(kelasId) ?: return RepoActionResult.Error("Kelas tidak ditemukan.")
        if (current.isArchived) {
            return RepoActionResult.Success(current, "Kelas '${current.displayTitle}' sudah diarsipkan.")
        }
        val now = System.currentTimeMillis()
        val archived = current.copy(archivedAt = now, updatedAtMillis = now)
        runAtomic {
            kDao.updateArchivedAt(kelasId, now, now)
            appendAuditLog(
                entityType = "KELAS",
                entityUuid = current.uuid,
                action = AuditAction.KUNCI,
                summary = "Arsipkan kelas (baca-saja): ${current.displayTitle}",
                kelasId = kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(archived, "Kelas '${current.displayTitle}' diarsipkan (mode baca-saja).")
    }

    suspend fun unarchiveClassSafely(kelasId: Long): RepoActionResult<KelasEntity> {
        val kDao = kelasDao ?: return RepoActionResult.Error("Manajemen kelas tidak tersedia.")
        val current = kDao.getClassById(kelasId) ?: return RepoActionResult.Error("Kelas tidak ditemukan.")
        if (!current.isArchived) {
            return RepoActionResult.Success(current, "Kelas '${current.displayTitle}' sudah aktif.")
        }
        val now = System.currentTimeMillis()
        val reopened = current.copy(archivedAt = null, updatedAtMillis = now)
        runAtomic {
            kDao.updateArchivedAt(kelasId, null, now)
            appendAuditLog(
                entityType = "KELAS",
                entityUuid = current.uuid,
                action = AuditAction.BUKA_KUNCI,
                summary = "Buka kembali arsip kelas: ${current.displayTitle}",
                kelasId = kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(reopened, "Arsip kelas '${current.displayTitle}' dibuka kembali.")
    }

    /**
     * Tutup Tahun Ajaran: creates a new class from an existing class, copying ONLY active members
     * (and their optional WA numbers / custom dues overrides) plus class settings, with 0 transaction/audit history,
     * and sets saldoAwal = oldFinalBalance (old.saldoAwal + oldIncome - oldExpense).
     */
    suspend fun createNextYearClassFromExistingSafely(
        sourceKelasId: Long,
        newName: String,
        newTahunAjaran: String,
        archiveSourceClass: Boolean = false
    ): RepoActionResult<KelasEntity> {
        val kDao = kelasDao ?: return RepoActionResult.Error("Manajemen kelas tidak tersedia.")
        val sourceClass = kDao.getClassById(sourceKelasId)
            ?: return RepoActionResult.Error("Kelas sumber tidak ditemukan.")
        val cleanNewName = newName.trim().ifBlank { return RepoActionResult.Error("Nama kelas baru wajib diisi.") }
        val cleanNewTa = newTahunAjaran.trim().ifBlank { return RepoActionResult.Error("Tahun ajaran baru wajib diisi.") }

        val now = System.currentTimeMillis()
        val activeTxs = transactionDao.getAllTransactionsForClassSync(sourceKelasId)
        val oldFinalBalance = KasDomainCalculator.computeSummary(
            transactions = activeTxs,
            openingSaldo = sourceClass.saldoAwal,
            kelasIdFilter = sourceKelasId
        ).balance

        val sourceSettings = classSettingsDao?.getSettingsForClassSync(sourceKelasId)
        val activeMembers = memberDao?.getActiveMembersForClassSync(sourceKelasId).orEmpty()
        val activeKeys = activeMembers.map { it.studentKey }.toSet()
        val sourceContacts = memberContactDao?.getAllContactsForClassSync(sourceKelasId).orEmpty()
            .filter { it.studentKey in activeKeys }
        val sourceOverrides = matrixConfigDao?.getOverridesForClassSync(sourceKelasId).orEmpty()
            .filter { it.studentKey in activeKeys }

        val newUuid = UUID.randomUUID().toString()
        val newClassEntity = KelasEntity(
            uuid = newUuid,
            nama = cleanNewName,
            tahunAjaran = cleanNewTa,
            saldoAwal = oldFinalBalance,
            archivedAt = null,
            createdAtMillis = now,
            updatedAtMillis = now
        )

        val savedNewClass = runAtomic {
            val newId = kDao.insertClass(newClassEntity)
            val created = newClassEntity.copy(id = newId)

            val ctx = appContext
            val copiedTreasurerSig = if (ctx != null && !sourceSettings?.treasurerSignaturePath.isNullOrBlank()) {
                SignatureStorage.copySignatureForNewClass(
                    ctx,
                    sourceSettings!!.treasurerSignaturePath,
                    newUuid,
                    SignatureStorage.ROLE_TREASURER
                )
            } else ""
            val copiedPresidentSig = if (ctx != null && !sourceSettings?.presidentSignaturePath.isNullOrBlank()) {
                SignatureStorage.copySignatureForNewClass(
                    ctx,
                    sourceSettings!!.presidentSignaturePath,
                    newUuid,
                    SignatureStorage.ROLE_PRESIDENT
                )
            } else ""

            classSettingsDao?.upsertSettings(
                ClassSettingsEntity(
                    kelasId = newId,
                    namaSekolah = sourceSettings?.namaSekolah.orEmpty(),
                    monthlyTargetAmount = sourceSettings?.monthlyTargetAmount ?: 10_000L,
                    customNote = sourceSettings?.customNote
                        ?: "Mohon segera melunasi iuran kas kelas bulan ini.",
                    showWeek5 = sourceSettings?.showWeek5 ?: false,
                    personalWaTemplate = sourceSettings?.personalWaTemplate
                        ?: GuardianPhoneHelper.DEFAULT_PERSONAL_WA_TEMPLATE,
                    treasurerNameLabel = sourceSettings?.treasurerNameLabel ?: "Bendahara Kelas",
                    presidentNameLabel = sourceSettings?.presidentNameLabel ?: "Ketua Kelas",
                    treasurerSignaturePath = copiedTreasurerSig,
                    presidentSignaturePath = copiedPresidentSig,
                    updatedAtMillis = now
                )
            )

            if (activeMembers.isNotEmpty()) {
                memberDao?.upsertMembers(
                    activeMembers.map { m ->
                        MemberEntity(
                            uuid = UUID.randomUUID().toString(),
                            kelasId = newId,
                            studentKey = m.studentKey,
                            studentName = m.studentName,
                            isActive = true,
                            createdAtMillis = now,
                            updatedAtMillis = now
                        )
                    }
                )
            }

            if (sourceContacts.isNotEmpty()) {
                memberContactDao?.upsertContacts(
                    sourceContacts.map { c ->
                        MemberContactEntity(
                            studentKey = c.studentKey,
                            studentName = c.studentName,
                            guardianWaNumber = c.guardianWaNumber,
                            lastBilledDayKey = "",
                            updatedAtMillis = now,
                            uuid = UUID.randomUUID().toString(),
                            kelasId = newId
                        )
                    }
                )
            }

            if (sourceOverrides.isNotEmpty()) {
                matrixConfigDao?.insertOverrides(
                    sourceOverrides.map { o ->
                        MemberDuesOverrideEntity(
                            uuid = UUID.randomUUID().toString(),
                            studentKey = o.studentKey,
                            studentName = o.studentName,
                            customMonthlyAmount = o.customMonthlyAmount,
                            updatedAtMillis = now,
                            kelasId = newId
                        )
                    }
                )
            }

            if (archiveSourceClass && !sourceClass.isArchived) {
                kDao.updateArchivedAt(sourceKelasId, now, now)
                appendAuditLog(
                    entityType = "KELAS",
                    entityUuid = sourceClass.uuid,
                    action = AuditAction.KUNCI,
                    summary = "Arsipkan kelas saat tutup tahun ajaran → ${created.displayTitle}",
                    kelasId = sourceKelasId
                )
            }

            appendAuditLog(
                entityType = "KELAS",
                entityUuid = created.uuid,
                action = AuditAction.BUAT,
                summary = "Buat kelas baru dari ${sourceClass.displayTitle} (${activeMembers.size} anggota aktif, Saldo Awal ${formatRupiah(oldFinalBalance)})",
                afterJson = JSONObject().apply {
                    put("nama", created.nama)
                    put("tahunAjaran", created.tahunAjaran)
                    put("nominal", created.saldoAwal)
                }.toString(),
                kelasId = newId
            )

            created
        }

        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(
            savedNewClass,
            "Kelas '${savedNewClass.displayTitle}' dibuat dengan ${activeMembers.size} anggota aktif & Saldo Awal ${formatRupiah(oldFinalBalance)}."
        )
    }

    // --- Class Member Roster Management (Active / Inactive) ---

    suspend fun addMembersToClassSafely(
        kelasId: Long,
        names: List<String>
    ): RepoActionResult<Int> {
        val archiveErr = checkClassEditable(kelasId, "menambah anggota")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val mDao = memberDao ?: return RepoActionResult.Error("DAO anggota tidak tersedia.")
        val cleaned = names.map { it.trim() }.filter { it.isNotBlank() }
            .distinctBy { normalizeStudentKey(it) }
        if (cleaned.isEmpty()) return RepoActionResult.Success(0)

        val existing = mDao.getMembersForClassSync(kelasId).associateBy { it.studentKey }
        val now = System.currentTimeMillis()
        val toAdd = cleaned.mapNotNull { name ->
            val key = normalizeStudentKey(name)
            if (key in existing) null
            else MemberEntity(
                uuid = UUID.randomUUID().toString(),
                kelasId = kelasId,
                studentKey = key,
                studentName = name,
                isActive = true,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        }
        if (toAdd.isEmpty()) return RepoActionResult.Success(0, "Semua nama sudah terdaftar di kelas ini.")

        runAtomic {
            mDao.upsertMembers(toAdd)
            appendAuditLog(
                entityType = "ANGGOTA",
                entityUuid = "roster_${kelasId}_$now",
                action = AuditAction.BUAT,
                summary = "Tambah ${toAdd.size} anggota kelas (${toAdd.take(3).joinToString { it.studentName }})",
                kelasId = kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(toAdd.size)
    }

    suspend fun removeMemberFromClassSafely(kelasId: Long, studentName: String): RepoActionResult<Unit> {
        val archiveErr = checkClassEditable(kelasId, "menghapus anggota")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val mDao = memberDao ?: return RepoActionResult.Error("DAO anggota tidak tersedia.")
        val key = normalizeStudentKey(studentName)
        val existing = mDao.getMemberByKey(key, kelasId) ?: return RepoActionResult.Success(Unit)

        runAtomic {
            mDao.deleteMemberByKey(kelasId, key)
            appendAuditLog(
                entityType = "ANGGOTA",
                entityUuid = existing.uuid,
                action = AuditAction.HAPUS,
                summary = "Hapus anggota dari daftar aktif: ${existing.studentName}",
                kelasId = kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit)
    }

    suspend fun setMemberActiveStatusSafely(
        kelasId: Long,
        studentName: String,
        isActive: Boolean
    ): RepoActionResult<Unit> {
        val archiveErr = checkClassEditable(kelasId, "mengubah status aktif anggota")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val mDao = memberDao ?: return RepoActionResult.Error("DAO anggota tidak tersedia.")
        val key = normalizeStudentKey(studentName)
        val existing = mDao.getMemberByKey(key, kelasId)
            ?: return RepoActionResult.Error("Anggota '${studentName.trim()}' tidak ditemukan.")

        val now = System.currentTimeMillis()
        runAtomic {
            mDao.setMemberActiveStatus(kelasId, key, isActive, now)
            appendAuditLog(
                entityType = "ANGGOTA",
                entityUuid = existing.uuid,
                action = AuditAction.UBAH,
                summary = if (isActive) {
                    "Aktifkan kembali anggota: ${existing.studentName}"
                } else {
                    "Nonaktifkan anggota (tidak ditagih): ${existing.studentName}"
                },
                kelasId = kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(
            Unit,
            if (isActive) "${existing.studentName} diaktifkan kembali."
            else "${existing.studentName} dinonaktifkan (tidak ditagih, riwayat tetap tersimpan)."
        )
    }

    // --- Safe Transaction Mutations (Single Entry Point) ---

    suspend fun insertTransactionSafely(transaction: TransactionEntity): RepoActionResult<Long> {
        val archiveErr = checkClassEditable(transaction.kelasId, "mencatat transaksi")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val lockErr = checkDateNotLocked(transaction.dateMillis, "mencatat transaksi", transaction.kelasId)
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val normalized = normalizeTx(transaction).copy(deletedAt = null)
        val insertedId = runAtomic {
            val id = transactionDao.insertTransaction(normalized)
            val saved = normalized.copy(id = id)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = saved.uuid,
                action = AuditAction.BUAT,
                summary = "Catat ${if (saved.isIncome) "pemasukan" else "pengeluaran"}: ${saved.title}",
                afterJson = AuditSnapshotCodec.txToJson(saved),
                kelasId = saved.kelasId
            )
            id
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(insertedId)
    }

    suspend fun insertTransactionsBatchSafely(
        transactions: List<TransactionEntity>,
        batchLabel: String = "Pencatatan massal"
    ): RepoActionResult<Int> {
        if (transactions.isEmpty()) return RepoActionResult.Success(0)
        for (kelasId in transactions.map { it.kelasId }.distinct()) {
            val archiveErr = checkClassEditable(kelasId, "mencatat transaksi")
            if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        }
        for (tx in transactions) {
            val lockErr = checkDateNotLocked(tx.dateMillis, "mencatat transaksi", tx.kelasId)
            if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)
        }
        val normalizedList = transactions.map { normalizeTx(it).copy(deletedAt = null) }
        runAtomic {
            transactionDao.insertTransactions(normalizedList)
            val logs = normalizedList.map { tx ->
                AuditLogEntity(
                    uuid = UUID.randomUUID().toString(),
                    timestampMillis = System.currentTimeMillis(),
                    entityType = "TRANSAKSI",
                    entityUuid = tx.uuid,
                    action = AuditAction.BUAT.name,
                    summary = "$batchLabel: ${tx.title}",
                    afterJson = AuditSnapshotCodec.txToJson(tx),
                    kelasId = tx.kelasId
                )
            }
            auditLogDao?.insertLogs(logs)
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(normalizedList.size)
    }

    suspend fun updateTransactionSafely(transaction: TransactionEntity): RepoActionResult<Unit> {
        val before = transactionDao.getTransactionByIdAnyStatus(transaction.id)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan.")
        val archiveErr = checkClassEditable(before.kelasId, "mengubah transaksi")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val lockOldErr = checkDateNotLocked(before.dateMillis, "mengubah transaksi pada periode tertutup", before.kelasId)
        if (lockOldErr != null) return RepoActionResult.BlockedByLock(lockOldErr)
        val lockNewErr = checkDateNotLocked(transaction.dateMillis, "memindahkan transaksi ke tanggal tertutup", before.kelasId)
        if (lockNewErr != null) return RepoActionResult.BlockedByLock(lockNewErr)

        val normalized = normalizeTx(transaction).copy(
            uuid = before.uuid.ifBlank { transaction.uuid.ifBlank { UUID.randomUUID().toString() } },
            deletedAt = before.deletedAt,
            receiptNumber = before.receiptNumber.ifBlank { transaction.receiptNumber },
            kelasId = before.kelasId
        )
        runAtomic {
            transactionDao.updateTransaction(normalized)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = normalized.uuid,
                action = AuditAction.UBAH,
                summary = "Ubah transaksi: ${normalized.title}",
                beforeJson = AuditSnapshotCodec.txToJson(before),
                afterJson = AuditSnapshotCodec.txToJson(normalized),
                kelasId = normalized.kelasId
            )
        }
        if (before.receiptUri.isNotBlank() && before.receiptUri != normalized.receiptUri) {
            deleteReceiptFileIfUnused(before.receiptUri, normalized.id)
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit)
    }

    suspend fun softDeleteTransactionSafely(transaction: TransactionEntity): RepoActionResult<TransactionEntity> {
        val current = transactionDao.getTransactionByIdAnyStatus(transaction.id) ?: transaction
        val archiveErr = checkClassEditable(current.kelasId, "menghapus transaksi")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val lockErr = checkDateNotLocked(current.dateMillis, "menghapus transaksi pada periode tertutup", current.kelasId)
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val now = System.currentTimeMillis()
        val trashed = current.copy(deletedAt = now)
        runAtomic {
            transactionDao.softDeleteTransactionById(current.id, now)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = current.uuid.ifBlank { transaction.uuid },
                action = AuditAction.HAPUS,
                summary = "Pindah ke Tong Sampah: ${current.title}",
                beforeJson = AuditSnapshotCodec.txToJson(current),
                afterJson = AuditSnapshotCodec.txToJson(trashed),
                kelasId = current.kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(trashed)
    }

    suspend fun restoreFromTrashSafely(
        txId: Long,
        fromUndo: Boolean = false
    ): RepoActionResult<TransactionEntity> {
        val existing = transactionDao.getTransactionByIdAnyStatus(txId)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan di Tong Sampah.")
        val archiveErr = checkClassEditable(existing.kelasId, "memulihkan transaksi")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val lockErr = checkDateNotLocked(existing.dateMillis, "memulihkan transaksi pada periode tertutup", existing.kelasId)
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val restored = existing.copy(deletedAt = null)
        runAtomic {
            transactionDao.restoreTransactionFromTrashById(txId)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = existing.uuid,
                action = AuditAction.PULIHKAN,
                summary = if (fromUndo) {
                    "Urungkan hapus: ${existing.title}"
                } else {
                    "Pulihkan dari Tong Sampah: ${existing.title}"
                },
                beforeJson = AuditSnapshotCodec.txToJson(existing),
                afterJson = AuditSnapshotCodec.txToJson(restored),
                kelasId = existing.kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(restored)
    }

    suspend fun permanentlyDeleteFromTrashSafely(txId: Long): RepoActionResult<Unit> {
        val existing = transactionDao.getTransactionByIdAnyStatus(txId)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan.")
        val archiveErr = checkClassEditable(existing.kelasId, "menghapus transaksi permanen")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        if (existing.deletedAt == null) {
            val lockErr = checkDateNotLocked(existing.dateMillis, "menghapus transaksi aktif pada periode tertutup", existing.kelasId)
            if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)
        }

        runAtomic {
            transactionDao.deleteTransactionById(existing.id)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = existing.uuid,
                action = AuditAction.HAPUS,
                summary = "Hapus permanen: ${existing.title}",
                beforeJson = AuditSnapshotCodec.txToJson(existing),
                afterJson = "",
                kelasId = existing.kelasId
            )
        }
        deleteReceiptFileIfUnused(existing.receiptUri, existing.id)
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit)
    }

    suspend fun purgeExpiredTrash(retentionDays: Int = 30, nowMillis: Long = System.currentTimeMillis()): Int {
        val cutoffMillis = nowMillis - retentionDays.coerceAtLeast(1) * 86_400_000L
        val expired = transactionDao.getTrashedOlderThanSync(cutoffMillis)
        if (expired.isEmpty()) return 0

        val deletedCount = runAtomic {
            val count = transactionDao.purgeTrashedOlderThan(cutoffMillis)
            if (count > 0) {
                val perClassCounts = expired.groupingBy { it.kelasId }.eachCount()
                perClassCounts.forEach { (kelasId, clsCount) ->
                    appendAuditLog(
                        entityType = "TONG_SAMPAH",
                        entityUuid = "purge_${kelasId}_$nowMillis",
                        action = AuditAction.HAPUS,
                        summary = "Pembersihan otomatis $clsCount transaksi (> $retentionDays hari di Tong Sampah)",
                        kelasId = kelasId
                    )
                }
            }
            count
        }
        expired.forEach { tx ->
            deleteReceiptFileIfUnused(tx.receiptUri, tx.id)
        }
        appContext?.let { ctx ->
            runCatching {
                val activePaths = transactionDao.getAllTransactionsIncludingDeletedSync()
                    .map { it.receiptUri }
                    .filter { it.isNotBlank() }
                    .toSet()
                val receiptsDir = ReceiptImageStorage.getReceiptsDirectory(ctx)
                receiptsDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.absolutePath !in activePaths && file.lastModified() < cutoffMillis) {
                        file.delete()
                    }
                }
            }
        }
        return deletedCount
    }

    // --- Backward-compatible Transaction APIs (used by legacy callers & tests) ---

    suspend fun insert(transaction: TransactionEntity): Long {
        return when (val res = insertTransactionSafely(transaction)) {
            is RepoActionResult.Success -> res.data
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun restoreTransaction(transaction: TransactionEntity): Long {
        val inDb = if (transaction.id > 0L) transactionDao.getTransactionByIdAnyStatus(transaction.id) else null
        if (inDb != null) {
            return when (val res = restoreFromTrashSafely(inDb.id, fromUndo = true)) {
                is RepoActionResult.Success -> res.data.id
                is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
                is RepoActionResult.Error -> throw IllegalStateException(res.message)
            }
        }
        val archiveErr = checkClassEditable(transaction.kelasId, "memulihkan transaksi")
        if (archiveErr != null) throw BookLockedException(archiveErr)
        val lockErr = checkDateNotLocked(transaction.dateMillis, "memulihkan transaksi pada periode tertutup", transaction.kelasId)
        if (lockErr != null) throw BookLockedException(lockErr)
        val normalized = normalizeTx(transaction).copy(deletedAt = null)
        return runAtomic {
            val id = transactionDao.insertTransaction(normalized)
            appendAuditLog(
                entityType = "TRANSAKSI",
                entityUuid = normalized.uuid,
                action = AuditAction.PULIHKAN,
                summary = "Pulihkan transaksi: ${normalized.title}",
                afterJson = AuditSnapshotCodec.txToJson(normalized.copy(id = id)),
                kelasId = normalized.kelasId
            )
            id
        }
    }

    suspend fun insertAll(transactions: List<TransactionEntity>) {
        when (val res = insertTransactionsBatchSafely(transactions)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun update(transaction: TransactionEntity) {
        when (val res = updateTransactionSafely(transaction)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun delete(transaction: TransactionEntity) {
        when (val res = softDeleteTransactionSafely(transaction)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    suspend fun deleteById(id: Long) {
        val tx = transactionDao.getTransactionById(id) ?: return
        delete(tx)
    }

    suspend fun deleteAll() {
        transactionDao.deleteAllTransactions()
    }

    // --- Goals / Budgeting Buckets (through single repository + audit) ---

    suspend fun insertGoalSafely(goal: GoalEntity): RepoActionResult<Long> {
        val dao = goalDao ?: return RepoActionResult.Error("Fitur Target Dana tidak tersedia.")
        val archiveErr = checkClassEditable(goal.kelasId, "membuat Target Dana")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val normalized = if (goal.uuid.isBlank()) goal.copy(uuid = UUID.randomUUID().toString()) else goal
        val id = runAtomic {
            val newId = dao.insertGoal(normalized)
            val saved = normalized.copy(id = newId)
            appendAuditLog(
                entityType = "TARGET_DANA",
                entityUuid = saved.uuid,
                action = AuditAction.BUAT,
                summary = "Buat Target Dana: ${saved.title}",
                afterJson = AuditSnapshotCodec.goalToJson(saved),
                kelasId = saved.kelasId
            )
            newId
        }
        return RepoActionResult.Success(id)
    }

    suspend fun insertGoal(goal: GoalEntity): Long {
        return when (val res = insertGoalSafely(goal)) {
            is RepoActionResult.Success -> res.data
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> 0L
        }
    }

    suspend fun updateGoalSafely(goal: GoalEntity): RepoActionResult<Unit> {
        val dao = goalDao ?: return RepoActionResult.Error("Fitur Target Dana tidak tersedia.")
        val before = dao.getGoalById(goal.id)
        val targetKelasId = before?.kelasId ?: goal.kelasId
        val archiveErr = checkClassEditable(targetKelasId, "mengubah Target Dana")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val normalized = (if (goal.uuid.isBlank()) goal.copy(uuid = UUID.randomUUID().toString()) else goal)
            .copy(kelasId = targetKelasId)
        runAtomic {
            dao.updateGoal(normalized)
            appendAuditLog(
                entityType = "TARGET_DANA",
                entityUuid = normalized.uuid,
                action = AuditAction.UBAH,
                summary = "Ubah Target Dana: ${normalized.title}",
                beforeJson = before?.let { AuditSnapshotCodec.goalToJson(it) } ?: "",
                afterJson = AuditSnapshotCodec.goalToJson(normalized),
                kelasId = targetKelasId
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun updateGoal(goal: GoalEntity) {
        when (val res = updateGoalSafely(goal)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> Unit
        }
    }

    suspend fun deleteGoalSafely(goal: GoalEntity): RepoActionResult<Unit> {
        val dao = goalDao ?: return RepoActionResult.Error("Fitur Target Dana tidak tersedia.")
        val before = dao.getGoalById(goal.id) ?: goal
        val archiveErr = checkClassEditable(before.kelasId, "menghapus Target Dana")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        runAtomic {
            dao.deleteGoal(before)
            appendAuditLog(
                entityType = "TARGET_DANA",
                entityUuid = before.uuid,
                action = AuditAction.HAPUS,
                summary = "Hapus Target Dana: ${before.title}",
                beforeJson = AuditSnapshotCodec.goalToJson(before),
                kelasId = before.kelasId
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun deleteGoal(goal: GoalEntity) {
        when (val res = deleteGoalSafely(goal)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> Unit
        }
    }

    suspend fun recordGoalContributionSafely(
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ): RepoActionResult<Unit> {
        val dao = goalDao ?: return RepoActionResult.Error("Fitur Target Dana tidak tersedia.")
        val beforeGoal = dao.getGoalById(goalId)
            ?: return RepoActionResult.Error("Target Dana tidak ditemukan.")
        val archiveErr = checkClassEditable(beforeGoal.kelasId, "mencatat setoran/penarikan Target Dana")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val lockErr = checkDateNotLocked(dateMillis, "mencatat setoran/penarikan Target Dana", beforeGoal.kelasId)
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val contrib = GoalContributionEntity(
            uuid = UUID.randomUUID().toString(),
            goalId = goalId,
            contributorName = contributorName.trim(),
            amount = amount,
            isWithdrawal = isWithdrawal,
            dateMillis = dateMillis,
            notes = notes.trim(),
            kelasId = beforeGoal.kelasId
        )
        val delta = if (isWithdrawal) -amount else amount
        val newAmount = (beforeGoal.currentAmount + delta).coerceAtLeast(0L)
        val updatedGoal = beforeGoal.copy(
            currentAmount = newAmount,
            isCompleted = beforeGoal.targetAmount > 0L && newAmount >= beforeGoal.targetAmount
        )
        runAtomic {
            dao.insertContribution(contrib)
            dao.updateGoal(updatedGoal)
            appendAuditLog(
                entityType = "SETORAN_TARGET",
                entityUuid = contrib.uuid,
                action = AuditAction.BUAT,
                summary = "${if (isWithdrawal) "Penarikan" else "Setoran"} Target Dana: ${beforeGoal.title}",
                beforeJson = AuditSnapshotCodec.goalToJson(beforeGoal),
                afterJson = AuditSnapshotCodec.goalContributionToJson(contrib, beforeGoal.title),
                kelasId = beforeGoal.kelasId
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun recordGoalContribution(
        goalId: Long,
        contributorName: String,
        amount: Long,
        isWithdrawal: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = ""
    ) {
        when (val res = recordGoalContributionSafely(goalId, contributorName, amount, isWithdrawal, dateMillis, notes)) {
            is RepoActionResult.Success -> Unit
            is RepoActionResult.BlockedByLock -> throw BookLockedException(res.message)
            is RepoActionResult.Error -> throw IllegalStateException(res.message)
        }
    }

    // --- Opname Kas ---

    suspend fun saveOpnameSafely(opname: CashOpnameEntity): RepoActionResult<Long> {
        val dao = cashOpnameDao ?: return RepoActionResult.Error("DAO Opname tidak tersedia.")
        val archiveErr = checkClassEditable(opname.kelasId, "menyimpan catatan Opname Kas")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val normalized = if (opname.uuid.isBlank()) {
            opname.copy(uuid = UUID.randomUUID().toString())
        } else {
            opname
        }
        val id = runAtomic {
            val insertedId = dao.insertOpname(normalized)
            val saved = normalized.copy(id = insertedId)
            val statusWord = when {
                saved.differenceAmount > 0L -> "Lebih ${formatRupiah(saved.differenceAmount)}"
                saved.differenceAmount < 0L -> "Kurang ${formatRupiah(-saved.differenceAmount)}"
                else -> "Cocok"
            }
            appendAuditLog(
                entityType = "OPNAME",
                entityUuid = saved.uuid,
                action = AuditAction.OPNAME,
                summary = "Simpan catatan Opname Kas ($statusWord)",
                afterJson = AuditSnapshotCodec.opnameToJson(saved),
                reason = saved.notes,
                kelasId = saved.kelasId
            )
            insertedId
        }
        return RepoActionResult.Success(id, "Catatan opname disimpan tanpa mengubah saldo.")
    }

    suspend fun createOpnameAdjustmentTransactionSafely(
        differenceAmount: Long, // > 0 = physical surplus (PEMASUKAN), < 0 = shortage (PENGELUARAN)
        dateMillis: Long = System.currentTimeMillis(),
        notes: String = "",
        kelasId: Long = 1L
    ): RepoActionResult<Long> {
        if (differenceAmount == 0L) {
            return RepoActionResult.Error("Selisih kas nol, tidak perlu transaksi penyesuaian.")
        }
        val isSurplus = differenceAmount > 0L
        val absAmount = kotlin.math.abs(differenceAmount)
        val tx = TransactionEntity(
            type = if (isSurplus) TransactionType.PEMASUKAN.name else TransactionType.PENGELUARAN.name,
            title = if (isSurplus) "Penyesuaian Opname (Lebih Kas)" else "Penyesuaian Opname (Kurang Kas)",
            amount = absAmount,
            category = KasCategory.PENYESUAIAN_OPNAME.name,
            dateMillis = dateMillis,
            personName = "Bendahara",
            notes = notes.trim().ifBlank { "Penyesuaian selisih hasil Opname Kas" },
            kelasId = kelasId
        )
        return insertTransactionSafely(tx)
    }

    // --- Tutup Buku (Book Lock) ---

    suspend fun lockBookToDateSafely(
        lockDateMillis: Long,
        reason: String = "Tutup buku akhir periode",
        kelasId: Long = 1L
    ): RepoActionResult<BookLockEntity> {
        val archiveErr = checkClassEditable(kelasId, "menutup buku periode")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val dao = bookLockDao ?: return RepoActionResult.Error("DAO Tutup Buku tidak tersedia.")
        val endOfDay = normalizeEndOfDayMillis(lockDateMillis)
        val previous = dao.getBookLockSync(kelasId)
        val now = System.currentTimeMillis()
        val nextState = BookLockEntity(
            id = previous?.id ?: 0L,
            lockDateMillis = endOfDay,
            lockedAtMillis = now,
            lastReason = reason.trim().ifBlank { "Tutup buku akhir periode" },
            updatedAtMillis = now,
            kelasId = kelasId
        )
        runAtomic {
            dao.upsertBookLock(nextState)
            appendAuditLog(
                entityType = "TUTUP_BUKU",
                entityUuid = "book_lock_$kelasId",
                action = AuditAction.KUNCI,
                summary = "Tutup buku s.d. ${formatLockDate(endOfDay)}",
                beforeJson = AuditSnapshotCodec.lockToJson(previous?.lockDateMillis, previous?.lastReason.orEmpty()),
                afterJson = AuditSnapshotCodec.lockToJson(endOfDay, nextState.lastReason),
                reason = nextState.lastReason,
                kelasId = kelasId
            )
        }
        return RepoActionResult.Success(nextState, "Buku berhasil dikunci s.d. ${formatLockDate(endOfDay)}.")
    }

    suspend fun unlockBookSafely(reason: String, kelasId: Long = 1L): RepoActionResult<BookLockEntity> {
        val archiveErr = checkClassEditable(kelasId, "membuka kunci buku")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val trimmed = reason.trim()
        if (trimmed.isBlank()) {
            return RepoActionResult.Error("Alasan buka kunci wajib diisi.")
        }
        val dao = bookLockDao ?: return RepoActionResult.Error("DAO Tutup Buku tidak tersedia.")
        val previous = dao.getBookLockSync(kelasId)
        if (previous?.lockDateMillis == null) {
            return RepoActionResult.Error("Buku saat ini tidak sedang dikunci.")
        }
        val now = System.currentTimeMillis()
        val unlockedState = BookLockEntity(
            id = previous.id,
            lockDateMillis = null,
            lockedAtMillis = null,
            lastReason = trimmed,
            updatedAtMillis = now,
            kelasId = kelasId
        )
        runAtomic {
            dao.upsertBookLock(unlockedState)
            appendAuditLog(
                entityType = "TUTUP_BUKU",
                entityUuid = "book_lock_$kelasId",
                action = AuditAction.BUKA_KUNCI,
                summary = "Buka kunci buku (sebelumnya s.d. ${formatLockDate(previous.lockDateMillis)})",
                beforeJson = AuditSnapshotCodec.lockToJson(previous.lockDateMillis, previous.lastReason),
                afterJson = AuditSnapshotCodec.lockToJson(null, trimmed),
                reason = trimmed,
                kelasId = kelasId
            )
        }
        return RepoActionResult.Success(unlockedState, "Kunci buku dibuka.")
    }

    // --- Matriks Fleksibel & Roster Config Mutations ---

    suspend fun toggleMatrixHolidaySafely(
        yearMonth: String,
        weekNumber: Int,
        kelasId: Long = 1L
    ): RepoActionResult<Boolean> {
        val archiveErr = checkClassEditable(kelasId, "mengubah status Libur")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val lockErr = checkMonthNotLocked(yearMonth, "mengubah status Libur minggu M$weekNumber", kelasId)
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val existing = dao.getHolidaysForClassSync(kelasId).find { it.yearMonth == yearMonth && it.weekNumber == weekNumber }
        val isNowHoliday = existing == null
        runAtomic {
            if (isNowHoliday) {
                val item = MatrixHolidayEntity(yearMonth = yearMonth, weekNumber = weekNumber, kelasId = kelasId)
                dao.insertHoliday(item)
                appendAuditLog(
                    entityType = "MATRIKS",
                    entityUuid = item.uuid,
                    action = AuditAction.BUAT,
                    summary = "Tandai Minggu M$weekNumber ($yearMonth) sebagai Libur",
                    afterJson = JSONObject().apply {
                        put("periode", yearMonth)
                        put("minggu", "M$weekNumber Libur")
                    }.toString(),
                    kelasId = kelasId
                )
            } else {
                dao.deleteHoliday(yearMonth, weekNumber, kelasId)
                appendAuditLog(
                    entityType = "MATRIKS",
                    entityUuid = existing!!.uuid,
                    action = AuditAction.HAPUS,
                    summary = "Hapus status Libur Minggu M$weekNumber ($yearMonth)",
                    beforeJson = JSONObject().apply {
                        put("periode", yearMonth)
                        put("minggu", "M$weekNumber Libur")
                    }.toString(),
                    kelasId = kelasId
                )
            }
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(isNowHoliday)
    }

    suspend fun setStudentExemptionSafely(
        studentName: String,
        yearMonth: String,
        reason: String,
        kelasId: Long = 1L
    ): RepoActionResult<Unit> {
        val archiveErr = checkClassEditable(kelasId, "mengatur pembebasan iuran")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val trimmedReason = reason.trim()
        if (trimmedReason.isBlank()) {
            return RepoActionResult.Error("Alasan pembebasan wajib diisi.")
        }
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val lockErr = checkMonthNotLocked(yearMonth, "mengatur pembebasan iuran $studentName", kelasId)
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val key = normalizeStudentKey(studentName)
        val existing = dao.getExemptionsForClassSync(kelasId).find { it.studentKey == key && it.yearMonth == yearMonth }
        val entity = MatrixExemptionEntity(
            id = existing?.id ?: 0L,
            uuid = existing?.uuid ?: UUID.randomUUID().toString(),
            studentKey = key,
            studentName = studentName.trim(),
            yearMonth = yearMonth,
            reason = trimmedReason,
            kelasId = kelasId
        )
        runAtomic {
            dao.insertExemption(entity)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = entity.uuid,
                action = if (existing == null) AuditAction.BUAT else AuditAction.UBAH,
                summary = "Pembebasan iuran ${entity.studentName} ($yearMonth)",
                beforeJson = existing?.let {
                    JSONObject().apply {
                        put("siswa", it.studentName)
                        put("periode", it.yearMonth)
                        put("alasan", it.reason)
                    }.toString()
                } ?: "",
                afterJson = JSONObject().apply {
                    put("siswa", entity.studentName)
                    put("periode", entity.yearMonth)
                    put("alasan", entity.reason)
                }.toString(),
                reason = trimmedReason,
                kelasId = kelasId
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun clearStudentExemptionSafely(
        studentName: String,
        yearMonth: String,
        kelasId: Long = 1L
    ): RepoActionResult<Unit> {
        val archiveErr = checkClassEditable(kelasId, "membatalkan pembebasan iuran")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val lockErr = checkMonthNotLocked(yearMonth, "membatalkan pembebasan iuran $studentName", kelasId)
        if (lockErr != null) return RepoActionResult.BlockedByLock(lockErr)

        val key = normalizeStudentKey(studentName)
        val existing = dao.getExemptionsForClassSync(kelasId).find { it.studentKey == key && it.yearMonth == yearMonth }
            ?: return RepoActionResult.Success(Unit)
        runAtomic {
            dao.deleteExemption(key, yearMonth, kelasId)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = existing.uuid,
                action = AuditAction.HAPUS,
                summary = "Batalkan pembebasan iuran ${existing.studentName} ($yearMonth)",
                beforeJson = JSONObject().apply {
                    put("siswa", existing.studentName)
                    put("periode", existing.yearMonth)
                    put("alasan", existing.reason)
                }.toString(),
                kelasId = kelasId
            )
        }
        KasWidgetUpdater.requestUpdateAll(appContext)
        return RepoActionResult.Success(Unit)
    }

    suspend fun setMemberDuesOverrideSafely(
        studentName: String,
        customMonthlyAmount: Long,
        kelasId: Long = 1L
    ): RepoActionResult<Unit> {
        val archiveErr = checkClassEditable(kelasId, "mengubah nominal khusus anggota")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        if (customMonthlyAmount < 1_000L) {
            return RepoActionResult.Error("Nominal iuran khusus minimal Rp 1.000.")
        }
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val key = normalizeStudentKey(studentName)
        val existing = dao.getOverridesForClassSync(kelasId).find { it.studentKey == key }
        val entity = MemberDuesOverrideEntity(
            id = existing?.id ?: 0L,
            uuid = existing?.uuid ?: UUID.randomUUID().toString(),
            studentKey = key,
            studentName = studentName.trim(),
            customMonthlyAmount = customMonthlyAmount,
            updatedAtMillis = System.currentTimeMillis(),
            kelasId = kelasId
        )
        runAtomic {
            dao.insertOverride(entity)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = entity.uuid,
                action = if (existing == null) AuditAction.BUAT else AuditAction.UBAH,
                summary = "Override nominal iuran ${entity.studentName}",
                beforeJson = existing?.let {
                    JSONObject().apply {
                        put("siswa", it.studentName)
                        put("nominal", it.customMonthlyAmount)
                    }.toString()
                } ?: "",
                afterJson = JSONObject().apply {
                    put("siswa", entity.studentName)
                    put("nominal", entity.customMonthlyAmount)
                }.toString(),
                kelasId = kelasId
            )
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun clearMemberDuesOverrideSafely(
        studentName: String,
        kelasId: Long = 1L
    ): RepoActionResult<Unit> {
        val archiveErr = checkClassEditable(kelasId, "menghapus nominal khusus anggota")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val dao = matrixConfigDao ?: return RepoActionResult.Error("Konfigurasi Matriks tidak tersedia.")
        val key = normalizeStudentKey(studentName)
        val existing = dao.getOverridesForClassSync(kelasId).find { it.studentKey == key }
            ?: return RepoActionResult.Success(Unit)
        runAtomic {
            dao.deleteOverride(key, kelasId)
            appendAuditLog(
                entityType = "MATRIKS",
                entityUuid = existing.uuid,
                action = AuditAction.HAPUS,
                summary = "Kembalikan nominal iuran ${existing.studentName} ke nominal global",
                beforeJson = JSONObject().apply {
                    put("siswa", existing.studentName)
                    put("nominal", existing.customMonthlyAmount)
                }.toString(),
                kelasId = kelasId
            )
        }
        return RepoActionResult.Success(Unit)
    }

    // --- Official Receipt Numbering (KK/YYYY/0001 per class) & Member Guardian Contacts ---

    suspend fun issueReceiptNumberSafely(txId: Long): RepoActionResult<TransactionEntity> {
        val current = transactionDao.getTransactionById(txId)
            ?: return RepoActionResult.Error("Transaksi tidak ditemukan atau sudah dihapus.")
        if (!current.isIncome) {
            return RepoActionResult.Error("Kwitansi hanya diterbitkan untuk transaksi pemasukan.")
        }
        if (current.receiptNumber.isNotBlank()) {
            return RepoActionResult.Success(current)
        }
        val archiveErr = checkClassEditable(current.kelasId, "menerbitkan nomor kwitansi baru")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)

        val updated = runAtomic {
            val latest = transactionDao.getTransactionById(txId) ?: current
            if (latest.receiptNumber.isNotBlank()) {
                return@runAtomic latest
            }
            val cal = Calendar.getInstance().apply { timeInMillis = latest.dateMillis }
            val year = cal.get(Calendar.YEAR)
            val prefix = "KK/$year/"
            val seqFromTable = receiptSequenceDao?.getSequenceForYear(year, latest.kelasId)?.lastNumber ?: 0
            val maxFromTx = transactionDao.getReceiptNumbersForYearPrefixForClass(latest.kelasId, prefix)
                .mapNotNull { it.removePrefix(prefix).toIntOrNull() }
                .maxOrNull() ?: 0
            val nextNumber = maxOf(seqFromTable, maxFromTx) + 1
            val formattedNumber = String.format(Locale.US, "KK/%04d/%04d", year, nextNumber)
            receiptSequenceDao?.upsertSequence(
                ReceiptSequenceEntity(
                    year = year,
                    lastNumber = nextNumber,
                    kelasId = latest.kelasId
                )
            )
            transactionDao.updateReceiptNumber(txId, formattedNumber)
            latest.copy(receiptNumber = formattedNumber)
        }
        return RepoActionResult.Success(updated)
    }

    suspend fun upsertMemberContactSafely(
        studentName: String,
        rawWaInput: String,
        kelasId: Long = 1L
    ): RepoActionResult<MemberContactEntity> {
        val archiveErr = checkClassEditable(kelasId, "mengubah nomor WA wali")
        if (archiveErr != null) return RepoActionResult.BlockedByLock(archiveErr)
        val cleanName = studentName.trim()
        if (cleanName.isBlank()) {
            return RepoActionResult.Error("Nama anggota tidak valid.")
        }
        val dao = memberContactDao ?: return RepoActionResult.Error("DAO kontak wali tidak tersedia.")
        val validationError = GuardianPhoneHelper.validateWaInput(rawWaInput)
        if (validationError != null) {
            return RepoActionResult.Error(validationError)
        }
        val normalizedNumber = if (rawWaInput.trim().isBlank()) {
            ""
        } else {
            GuardianPhoneHelper.normalizeWaNumber(rawWaInput)
                ?: return RepoActionResult.Error("Nomor WA wali tidak valid.")
        }
        val key = normalizeStudentKey(cleanName)
        val now = System.currentTimeMillis()
        val existing = dao.getContactByKey(key, kelasId)
        val entity = MemberContactEntity(
            studentKey = key,
            studentName = cleanName,
            guardianWaNumber = normalizedNumber,
            lastBilledDayKey = existing?.lastBilledDayKey.orEmpty(),
            updatedAtMillis = now,
            uuid = existing?.uuid?.ifBlank { UUID.randomUUID().toString() } ?: UUID.randomUUID().toString(),
            id = existing?.id ?: 0L,
            kelasId = kelasId
        )
        runAtomic {
            dao.upsertContact(entity)
            appendAuditLog(
                entityType = "ANGGOTA",
                entityUuid = entity.uuid,
                action = if (existing == null) AuditAction.BUAT else AuditAction.UBAH,
                summary = if (entity.guardianWaNumber.isBlank()) {
                    "Hapus nomor WA wali: $cleanName"
                } else {
                    "Simpan nomor WA wali: $cleanName"
                },
                kelasId = kelasId
            )
        }
        return RepoActionResult.Success(
            entity,
            if (entity.guardianWaNumber.isBlank()) "Nomor WA wali dihapus." else "Nomor WA wali disimpan."
        )
    }

    suspend fun markMemberBilledTodaySafely(
        studentName: String,
        dayKey: String = GuardianPhoneHelper.todayDayKey(),
        kelasId: Long = 1L
    ): RepoActionResult<Unit> {
        val cleanName = studentName.trim()
        if (cleanName.isBlank()) return RepoActionResult.Success(Unit)
        val dao = memberContactDao ?: return RepoActionResult.Success(Unit)
        val key = normalizeStudentKey(cleanName)
        val now = System.currentTimeMillis()
        val existing = dao.getContactByKey(key, kelasId)
        runAtomic {
            if (existing != null) {
                dao.updateBilledDay(key, dayKey, now, kelasId)
            } else {
                dao.upsertContact(
                    MemberContactEntity(
                        studentKey = key,
                        studentName = cleanName,
                        guardianWaNumber = "",
                        lastBilledDayKey = dayKey,
                        updatedAtMillis = now,
                        uuid = UUID.randomUUID().toString(),
                        kelasId = kelasId
                    )
                )
            }
        }
        return RepoActionResult.Success(Unit)
    }

    suspend fun recordConfigOrRosterAudit(
        entityType: String,
        entityUuid: String,
        action: AuditAction,
        summary: String,
        beforeJson: String = "",
        afterJson: String = "",
        reason: String = "",
        kelasId: Long = 1L
    ) {
        appendAuditLog(entityType, entityUuid, action, summary, beforeJson, afterJson, reason, kelasId)
    }

    companion object {
        private val idLocale = Locale.forLanguageTag("id-ID")

        fun fromDatabase(context: Context, db: KasDatabase): KasRepository {
            return KasRepository(
                transactionDao = db.transactionDao(),
                goalDao = db.goalDao(),
                auditLogDao = db.auditLogDao(),
                cashOpnameDao = db.cashOpnameDao(),
                bookLockDao = db.bookLockDao(),
                matrixConfigDao = db.matrixConfigDao(),
                database = db,
                appContext = context.applicationContext,
                receiptSequenceDao = db.receiptSequenceDao(),
                memberContactDao = db.memberContactDao(),
                kelasDao = db.kelasDao(),
                classSettingsDao = db.classSettingsDao(),
                memberDao = db.memberDao()
            )
        }

        fun normalizeStudentKey(name: String): String = name.trim().lowercase(idLocale)

        fun normalizeEndOfDayMillis(millis: Long): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = millis
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }
            return cal.timeInMillis
        }

        fun monthEndMillis(ym: YearMonthKey): Long {
            val cal = Calendar.getInstance().apply {
                clear()
                set(ym.year, ym.month, 1)
                set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }
            return cal.timeInMillis
        }

        fun formatLockDate(millis: Long): String {
            return SimpleDateFormat("dd MMM yyyy", idLocale).format(Date(millis))
        }

        private fun normalizeTx(tx: TransactionEntity): TransactionEntity {
            return if (tx.uuid.isBlank()) tx.copy(uuid = UUID.randomUUID().toString()) else tx
        }
    }
}
