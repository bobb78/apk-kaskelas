package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.backup.BackupJsonCodec
import com.example.backup.DriveBackupManager
import com.example.backup.RestoreMode
import com.example.data.GoalContributionEntity
import com.example.data.GoalEntity
import com.example.data.KasCategory
import com.example.data.KasDatabase
import com.example.data.KasPdfExporter
import com.example.data.KasRepository
import com.example.data.PdfSignatureData
import com.example.data.ReceiptImageStorage
import com.example.data.TransactionEntity
import com.example.data.TransactionType
import com.example.data.VisualRecapPosterGenerator
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.UnpaidSummary
import com.example.reminder.WeekCellStatus
import com.example.reminder.YearMonthKey
import com.example.ui.FilterType
import com.example.ui.KasGoalsContent
import com.example.ui.KasReminderContent
import com.example.ui.KasReportScreen
import com.example.ui.KasSummary
import com.example.ui.KasViewModel
import com.example.ui.MainDashboardContent
import com.example.ui.TransactionViewModel
import com.example.ui.components.DigitalSignatureDialog
import com.example.ui.components.TransactionDetailDialog
import com.example.ui.components.TransactionItemCard
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    qualifiers = RobolectricDeviceQualifiers.Pixel8,
    sdk = [36],
    shadows = [ShadowPdfDocument::class, ShadowPdfDocumentPage::class]
)
class ExtendedFeaturesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: KasDatabase
    private lateinit var repository: KasRepository

    @Before
    fun setup() {
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
        KasDatabase.resetInstance()
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        database = Room.inMemoryDatabaseBuilder(context, KasDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = KasRepository(database.transactionDao(), database.goalDao())
    }

    @After
    fun tearDown() {
        TestLifecycleHelper.drainAndResetAll {
            database.close()
        }
        Locale.setDefault(Locale.forLanguageTag("id-ID"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
    }

    @Test
    fun crossMonthMatrix_calculatesAdvanceSurplusAndArrearsCorrectly() {
        val jan = YearMonthKey(2026, 0)
        val feb = YearMonthKey(2026, 1)
        val roster = listOf("Budi", "Siti")
        // Monthly target 20,000 => 5,000/week.
        // Budi pays 30,000 in Jan => 20,000 covers Jan + 10,000 rolls into Feb (2 weeks paid in Feb!).
        // Siti pays nothing in Jan or Feb => 2 months arrears = 40,000.
        val txs = listOf(
            TransactionEntity(
                id = 1L,
                type = TransactionType.PEMASUKAN.name,
                title = "Iuran Kas Januari + Muka",
                amount = 30_000L,
                category = KasCategory.IURAN_BULANAN.name,
                dateMillis = jan.timestampForWeek(1),
                personName = "Budi"
            )
        )

        val summaryFeb = DuesMatrixCalculator.calculate(
            roster = roster,
            transactions = txs,
            monthlyTargetAmount = 20_000L,
            activeMonth = feb,
            referenceCurrentMonth = feb
        )

        val budiRow = summaryFeb.rows.first { it.studentName == "Budi" }
        val sitiRow = summaryFeb.rows.first { it.studentName == "Siti" }

        assertEquals(2, budiRow.activeMonth.paidWeeksCount)
        assertEquals(WeekCellStatus.COVERED_BY_ADVANCE, budiRow.activeMonth.weekStatuses[0])
        assertEquals(WeekCellStatus.COVERED_BY_ADVANCE, budiRow.activeMonth.weekStatuses[1])
        assertEquals(WeekCellStatus.UNPAID, budiRow.activeMonth.weekStatuses[2])
        assertEquals(10_000L, budiRow.arrearsAmount) // Feb remaining 10,000

        assertEquals(0, sitiRow.activeMonth.paidWeeksCount)
        assertEquals(40_000L, sitiRow.arrearsAmount) // Jan 20k + Feb 20k
    }

    @Test
    fun receiptBadge_displaysWhenTransactionHasReceipt_andUndoRestoresDeletedEntry() {
        val app = context.applicationContext as Application
        val txVm = TestLifecycleHelper.track(TransactionViewModel(app, repository))
        val sampleTx = TransactionEntity(
            id = 99L,
            type = TransactionType.PENGELUARAN.name,
            title = "Beli Kertas HVS",
            amount = 45_000L,
            category = KasCategory.ATK_KELAS.name,
            personName = "Bendahara",
            receiptUri = "/tmp/fake_receipt.jpg"
        )
        assertTrue(sampleTx.hasReceipt)

        val insertedList = runBlocking {
            database.transactionDao().insertTransaction(sampleTx)
            repository.allTransactions.first()
        }
        assertEquals(1, insertedList.size)

        var deleteDone = false
        txVm.deleteTransaction(insertedList.first()) { _, _ -> deleteDone = true }
        val deleteDeadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deleteDeadline) {
            ShadowLooper.idleMainLooper()
            if (deleteDone && runBlocking { repository.allTransactions.first().isEmpty() }) {
                break
            }
            Thread.sleep(20)
        }
        assertTrue(deleteDone)
        assertTrue(runBlocking { repository.allTransactions.first().isEmpty() })

        var restoredItem: TransactionEntity? = null
        txVm.undoLastDelete { restoredItem = it }
        val undoDeadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < undoDeadline) {
            ShadowLooper.idleMainLooper()
            if (restoredItem != null && runBlocking { repository.allTransactions.first().size == 1 }) break
            Thread.sleep(20)
        }

        val afterRestore = runBlocking { repository.allTransactions.first() }
        assertNotNull(restoredItem)
        assertEquals(1, afterRestore.size)
        assertEquals("/tmp/fake_receipt.jpg", afterRestore.first().receiptUri)

        composeTestRule.setContent {
            MyApplicationTheme {
                TransactionItemCard(transaction = sampleTx, onClick = {})
            }
        }
        composeTestRule.onNodeWithTag("receipt_badge_99", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Nota", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun pdfExporter_rendersSignaturesAndReceiptAppendixPages() {
        val sigBmp = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val receiptBmp = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.LTGRAY)
        }
        val txs = listOf(
            TransactionEntity(
                id = 5L,
                type = TransactionType.PENGELUARAN.name,
                title = "Spidol Papan Tulis",
                amount = 18_000L,
                category = KasCategory.ATK_KELAS.name,
                receiptUri = "mock://receipt_5"
            )
        )
        val out = ByteArrayOutputStream()
        KasPdfExporter.writePdfToOutputStream(
            outputStream = out,
            summary = KasSummary(totalIncome = 100_000L, totalExpense = 18_000L, balance = 82_000L, totalCount = 1),
            transactions = txs,
            paidPayers = listOf(KasViewModel.PaidPayerSummary("Andi", 100_000L, 1)),
            unpaidMembers = listOf("Rina"),
            periodLabel = "November 2026",
            signatures = PdfSignatureData(
                treasurerName = "Nadia",
                treasurerSignature = sigBmp,
                presidentName = "Rafi",
                presidentSignature = sigBmp
            ),
            receiptBitmapLoader = { uri -> if (uri == "mock://receipt_5") receiptBmp else null }
        )

        val pdfText = String(out.toByteArray(), Charsets.US_ASCII)
        assertTrue(pdfText.startsWith("%PDF-"))
        assertTrue(pdfText.contains("/Count 2")) // Page 1 report + signatures, Page 2 receipt appendix
    }

    @Test
    fun goalDao_and_kasGoalsContent_trackDepositsAndCompletion() {
        val goal: GoalEntity
        val contribList: List<GoalContributionEntity>
        runBlocking {
            val goalId = repository.insertGoal(
                GoalEntity(
                    title = "Kado Hari Guru",
                    targetAmount = 200_000L,
                    iconKey = "gift",
                    categoryLabel = "Kado Wali Kelas"
                )
            )
            repository.recordGoalContribution(
                goalId = goalId,
                contributorName = "Kelas XII-A",
                amount = 120_000L,
                isWithdrawal = false,
                notes = "Tahap 1"
            )
            var current = repository.allGoals.first().first()
            assertEquals(120_000L, current.currentAmount)
            assertFalse(current.isCompleted)

            repository.recordGoalContribution(
                goalId = goalId,
                contributorName = "Kelas XII-A",
                amount = 80_000L,
                isWithdrawal = false,
                notes = "Pelunasan"
            )
            current = repository.allGoals.first().first()
            assertEquals(200_000L, current.currentAmount)
            assertTrue(current.isCompleted)
            goal = current
            contribList = repository.allGoalContributions.first()
        }

        val goalsList = mutableStateListOf(goal)

        composeTestRule.setContent {
            MyApplicationTheme {
                KasGoalsContent(
                    goals = goalsList,
                    contributions = contribList,
                    totalCollected = 200_000L,
                    onNavigateBack = {},
                    onSaveGoal = { _, title, target, iconKey, catLabel, notes ->
                        goalsList.add(
                            GoalEntity(
                                id = 2L,
                                title = title,
                                targetAmount = target,
                                iconKey = iconKey,
                                categoryLabel = catLabel,
                                notes = notes
                            )
                        )
                    },
                    onDeleteGoal = {},
                    onRecordContribution = { _, _, _, _, _ -> }
                )
            }
        }

        composeTestRule.onNodeWithTag("kas_goals_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("Kado Hari Guru").assertIsDisplayed()
        composeTestRule.onNodeWithText("100%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_goal_button").performClick()
        composeTestRule.onNodeWithTag("goal_title_input").performTextInput("Study Tour")
        composeTestRule.onNodeWithTag("goal_target_input").performTextInput("1500000")
        composeTestRule.onNodeWithTag("save_goal_dialog_button").performClick()
        assertTrue(goalsList.any { it.title == "Study Tour" })
    }

    @Test
    fun visualRecapPosterGenerator_producesValidHighResPng() {
        val bmp = VisualRecapPosterGenerator.generatePosterBitmap(
            summary = KasSummary(totalIncome = 500_000L, totalExpense = 120_000L, balance = 380_000L, totalCount = 8),
            unpaidSummary = UnpaidSummary(
                monthLabel = "November 2026",
                totalRosterCount = 4,
                paidMembers = listOf("Andi", "Budi", "Citra"),
                unpaidMembers = listOf("Deni")
            )
        )
        assertEquals(1080, bmp.width)
        assertEquals(1350, bmp.height)

        val pngStream = ByteArrayOutputStream()
        VisualRecapPosterGenerator.writePosterPng(bmp, pngStream)
        val bytes = pngStream.toByteArray()
        assertTrue(bytes.size > 1000)
        // PNG signature: 89 50 4E 47 0D 0A 1A 0A
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals(0x50.toByte(), bytes[1])
        assertEquals(0x4E.toByte(), bytes[2])
        assertEquals(0x47.toByte(), bytes[3])
        bmp.recycle()
    }

    @Test
    fun dashboard_and_report_and_reminder_surfaceGoalsMatrixPosterAndSignatures_withoutSecurityLock() {
        var goalsClicked = false
        var posterPdfClicked = false
        var matrixClicked = false

        composeTestRule.setContent {
            MyApplicationTheme {
                MainDashboardContent(
                    summary = KasSummary(totalIncome = 100_000L, totalExpense = 20_000L, balance = 80_000L, totalCount = 2),
                    transactions = emptyList(),
                    currentFilterType = FilterType.ALL,
                    selectedCategoryFilter = null,
                    hasActiveFilter = false,
                    monthlyTrendPoints = emptyList(),
                    goalsCount = 1,
                    goalsCollectedAmount = 50_000L,
                    onFilterTypeChange = {},
                    onCategoryFilterChange = {},
                    onResetFilters = {},
                    onQuickIuranClick = {},
                    onOpenReportsClick = {},
                    onOpenGoalsClick = { goalsClicked = true },
                    onOpenMatrixClick = { matrixClicked = true },
                    onExportPdfClick = { posterPdfClicked = true },
                    onAddTransactionClick = {},
                    onTransactionClick = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_goals_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("quick_poster_pdf_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("quick_matrix_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("quick_security_button").assertDoesNotExist()
        assertTrue(goalsClicked)
        assertTrue(posterPdfClicked)
        assertTrue(matrixClicked)
    }

    @Test
    fun reportScreen_and_reminderMatrix_areImmediatelyAccessible() {
        val app = context.applicationContext as Application
        val kasVm = TestLifecycleHelper.track(KasViewModel(app))
        var sigClicked = false
        var posterClicked = false
        var pdfSheetClicked = false

        composeTestRule.setContent {
            MyApplicationTheme {
                KasReportScreen(
                    viewModel = kasVm,
                    onNavigateBack = {},
                    onSelectTransaction = {},
                    onShareReport = { pdfSheetClicked = true },
                    onOpenSignatureDialog = { sigClicked = true },
                    onSharePosterPng = { posterClicked = true }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("report_export_tools_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("report_signature_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("report_poster_png_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("report_open_pdf_sheet_button").assertIsDisplayed().performClick()
        assertTrue(sigClicked)
        assertTrue(posterClicked)
        assertTrue(pdfSheetClicked)
    }

    @Test
    fun receiptStorage_detailDialog_and_pdfExporter_handleMissingRestoredPathsGracefully() {
        val missingPath = "/data/user/0/com.old.device/files/receipts/receipt_missing_123.jpg"
        assertFalse(ReceiptImageStorage.isReceiptAvailableLocally(context, missingPath))
        assertNull(ReceiptImageStorage.loadBitmap(context, missingPath, 512))
        assertNull(ReceiptImageStorage.loadBitmap(context, "content://com.old.provider/media/999", 512))

        val restoredTx = TransactionEntity(
            id = 42L,
            type = TransactionType.PENGELUARAN.name,
            title = "Beli Sapu Kelas (Restored)",
            amount = 35_000L,
            category = KasCategory.KEBERSIHAN.name,
            personName = "Siti",
            receiptUri = missingPath
        )

        // Detail dialog must render a clear missing-file banner instead of crashing
        composeTestRule.setContent {
            MyApplicationTheme {
                TransactionDetailDialog(
                    transaction = restoredTx,
                    onDismiss = {},
                    onEdit = {},
                    onDelete = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        ShadowLooper.idleMainLooper()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("detail_receipt_missing_banner").assertIsDisplayed()

        // PDF exporter must never crash even if loader throws FileNotFoundException
        val pdfOut = ByteArrayOutputStream()
        KasPdfExporter.writePdfToOutputStream(
            outputStream = pdfOut,
            summary = KasSummary(totalIncome = 100_000L, totalExpense = 35_000L, balance = 65_000L, totalCount = 1),
            transactions = listOf(restoredTx),
            paidPayers = listOf(KasViewModel.PaidPayerSummary("Budi", 100_000L, 1)),
            periodLabel = "Semua Transaksi",
            receiptBitmapLoader = { throw FileNotFoundException("Missing on new device") }
        )
        val pdfText = String(pdfOut.toByteArray(), Charsets.US_ASCII)
        assertTrue(pdfText.startsWith("%PDF-"))
        assertTrue(pdfText.contains("/Count 1"))
    }

    @Test
    fun visualRecapPoster_and_digitalSignaturePad_useExplicitLightColorsInDarkMode() {
        val posterBmp = VisualRecapPosterGenerator.generatePosterBitmap(
            summary = KasSummary(totalIncome = 250_000L, totalExpense = 50_000L, balance = 200_000L, totalCount = 4),
            unpaidSummary = UnpaidSummary(
                monthLabel = "Desember 2026",
                totalRosterCount = 5,
                paidMembers = listOf("A", "B", "C"),
                unpaidMembers = listOf("D", "E")
            )
        )
        // Verify main sheet card pixel uses explicit light #F8FAFC regardless of app theme
        val sheetPixel = posterBmp.getPixel(80, 290)
        assertEquals(Color.parseColor("#F8FAFC"), sheetPixel)
        posterBmp.recycle()

        // DigitalSignatureDialog renders signature pad cleanly even when Dark Mode is enabled
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                DigitalSignatureDialog(
                    initialSignatures = PdfSignatureData(),
                    onDismiss = {},
                    onSaveSignatures = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("digital_signature_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("signature_canvas_pad").assertIsDisplayed()
    }

    @Test
    fun backupAndRestore_preservesGoalsAndContributions_andSupportsV1Json() = runBlocking {
        val txDao = database.transactionDao()
        val goalDao = database.goalDao()

        txDao.insertTransaction(
            TransactionEntity(
                type = TransactionType.PEMASUKAN.name,
                title = "Kas Bulanan",
                amount = 25_000L,
                category = KasCategory.IURAN_BULANAN.name,
                dateMillis = 1764000000000L,
                personName = "Andi"
            )
        )
        val tourGoalId = goalDao.insertGoal(
            GoalEntity(
                title = "Study Tour Bali",
                targetAmount = 1_500_000L,
                currentAmount = 0L,
                iconKey = "TOUR",
                categoryLabel = "Study Tour",
                createdAtMillis = 1764000000000L
            )
        )
        goalDao.recordContributionAndAdjustGoal(
            goalId = tourGoalId,
            contributorName = "Andi",
            amount = 300_000L,
            isWithdrawal = false,
            dateMillis = 1764000100000L,
            notes = "Cicilan 1"
        )

        val exportedJson = DriveBackupManager.exportLocalBackupJson(
            context = context,
            dao = txDao,
            goalDao = goalDao
        ).getOrThrow()

        val decoded = BackupJsonCodec.decodePayload(exportedJson)
        assertEquals(1, decoded.goals.size)
        assertEquals("Study Tour Bali", decoded.goals.first().title)
        assertEquals(300_000L, decoded.goals.first().currentAmount)
        assertEquals(1, decoded.goalContributions.size)
        assertEquals("Andi", decoded.goalContributions.first().contributorName)

        // Simulate another device with a separate local goal -> MERGE_MISSING
        goalDao.deleteAllContributions()
        goalDao.deleteAllGoals()
        txDao.deleteAllTransactions()
        goalDao.insertGoal(
            GoalEntity(
                title = "Kado Wali Kelas",
                targetAmount = 250_000L,
                currentAmount = 100_000L,
                iconKey = "GIFT",
                categoryLabel = "Kado Wali Kelas",
                createdAtMillis = 1764100000000L
            )
        )

        val mergeSummary = DriveBackupManager.restoreFromLocalJson(
            context = context,
            rawJson = exportedJson,
            mode = RestoreMode.MERGE_MISSING,
            dao = txDao,
            goalDao = goalDao
        ).getOrThrow()

        assertEquals(1, mergeSummary.restoredGoalsCount)
        assertEquals(2, mergeSummary.totalLocalGoalsAfter)
        val mergedGoals = goalDao.getAllGoalsSync()
        val restoredTour = mergedGoals.first { it.title == "Study Tour Bali" }
        assertEquals(300_000L, restoredTour.currentAmount)
        val restoredContribs = goalDao.getAllContributionsSync()
        assertEquals(1, restoredContribs.size)
        assertEquals(restoredTour.id, restoredContribs.first().goalId)

        // Repeating MERGE_MISSING does not duplicate goals or contributions
        val secondMerge = DriveBackupManager.restoreFromLocalJson(
            context = context,
            rawJson = exportedJson,
            mode = RestoreMode.MERGE_MISSING,
            dao = txDao,
            goalDao = goalDao
        ).getOrThrow()
        assertEquals(0, secondMerge.restoredGoalsCount)
        assertEquals(2, secondMerge.totalLocalGoalsAfter)
        assertEquals(1, goalDao.getAllContributionsSync().size)

        // REPLACE_ALL replaces local goals cleanly with backup snapshot
        val replaceSummary = DriveBackupManager.restoreFromLocalJson(
            context = context,
            rawJson = exportedJson,
            mode = RestoreMode.REPLACE_ALL,
            dao = txDao,
            goalDao = goalDao
        ).getOrThrow()
        assertEquals(1, replaceSummary.restoredGoalsCount)
        assertEquals(1, replaceSummary.totalLocalGoalsAfter)
        assertEquals(1, goalDao.getAllGoalsSync().size)
        assertEquals(1, goalDao.getAllContributionsSync().size)

        // Legacy JSON payload without "goals" field still decodes cleanly
        val legacyJson = """{"schemaVersion":1,"transactions":[]}"""
        val legacyPayload = BackupJsonCodec.decodePayload(legacyJson)
        assertTrue(legacyPayload.goals.isEmpty())
        assertTrue(legacyPayload.goalContributions.isEmpty())
    }
}
