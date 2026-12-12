package com.example.widget

import android.content.Context
import android.content.Intent
import androidx.annotation.Keep
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.MainActivity
import com.example.data.ActiveClassStore
import com.example.data.KasDatabase
import com.example.data.formatRupiah
import com.example.data.formatRupiahCompact
import com.example.reminder.DuesMatrixCalculator
import com.example.reminder.KasNotificationHelper
import com.example.reminder.KasReminderManager
import com.example.reminder.YearMonthKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

data class KasWidgetSnapshot(
    val balance: Long = 0L,
    val monthIncome: Long = 0L,
    val monthExpense: Long = 0L,
    val unpaidCount: Int = 0,
    val monthLabel: String = "",
    val classTitle: String = "Kas Kelas"
)

object KasWidgetDataLoader {
    private val idLocale = Locale.forLanguageTag("id-ID")

    suspend fun load(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): KasWidgetSnapshot = withContext(Dispatchers.IO) {
        val ym = YearMonthKey.fromMillis(nowMillis)

        val db = runCatching { KasDatabase.getDatabase(context) }.getOrNull()
        val activeKelasId = runCatching {
            val kDao = db?.kelasDao()
            if (kDao != null) ActiveClassStore.resolveValidActiveClassId(context, kDao)
            else ActiveClassStore.getActiveClassIdSync(context)
        }.getOrDefault(1L)

        val activeClass = runCatching { db?.kelasDao()?.getClassById(activeKelasId) }.getOrNull()
        val classSettings = runCatching { db?.classSettingsDao()?.getSettingsForClassSync(activeKelasId) }.getOrNull()
        val transactions = runCatching {
            db?.transactionDao()?.getAllTransactionsForClassSync(activeKelasId).orEmpty()
        }.getOrDefault(emptyList())

        val saldoAwal = activeClass?.saldoAwal ?: 0L
        val summaryAll = com.example.data.KasDomainCalculator.computeSummary(
            transactions = transactions,
            openingSaldo = saldoAwal,
            kelasIdFilter = activeKelasId
        )
        val monthTotals = com.example.data.KasDomainCalculator.computeMonthTotals(
            transactions = transactions,
            ym = ym,
            kelasIdFilter = activeKelasId
        )

        val dbMembers = runCatching { db?.memberDao()?.getMembersForClassSync(activeKelasId).orEmpty() }.getOrDefault(emptyList())
        val roster = if (dbMembers.isNotEmpty()) {
            dbMembers.filter { it.isActive }.map { it.studentName }
        } else if (activeKelasId == 1L) {
            KasReminderManager.getStudentRoster(context)
        } else {
            emptyList()
        }

        val globalSettings = KasReminderManager.getSettings(context)
        val targetMonthly = classSettings?.monthlyTargetAmount ?: globalSettings.monthlyTargetAmount
        val showWeek5 = classSettings?.showWeek5 ?: globalSettings.showWeek5

        val unpaidCount = if (roster.isEmpty()) {
            0
        } else {
            val holidays = runCatching { db?.matrixConfigDao()?.getHolidaysForClassSync(activeKelasId).orEmpty() }.getOrDefault(emptyList())
            val exemptions = runCatching { db?.matrixConfigDao()?.getExemptionsForClassSync(activeKelasId).orEmpty() }.getOrDefault(emptyList())
            val overrides = runCatching { db?.matrixConfigDao()?.getOverridesForClassSync(activeKelasId).orEmpty() }.getOrDefault(emptyList())
            val summary = DuesMatrixCalculator.calculate(
                roster = roster,
                transactions = transactions,
                monthlyTargetAmount = targetMonthly,
                activeMonth = ym,
                referenceCurrentMonth = ym,
                showWeek5 = showWeek5,
                holidays = holidays,
                exemptions = exemptions,
                overrides = overrides
            )
            summary.rows.count { !it.activeMonth.isExempted && it.activeMonth.remainingAmount > 0L }
        }

        val classTitle = activeClass?.displayTitle ?: "Kas Kelas"

        KasWidgetSnapshot(
            balance = summaryAll.balance,
            monthIncome = monthTotals.totalIncome,
            monthExpense = monthTotals.totalExpense,
            unpaidCount = unpaidCount,
            monthLabel = ym.formatShort(idLocale),
            classTitle = classTitle
        )
    }
}

object KasWidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun requestUpdateAll(context: Context?) {
        if (context == null) return
        val appCtx = context.applicationContext ?: return
        scope.launch {
            runCatching { KasBalanceWidget2x1().updateAll(appCtx) }
            runCatching { KasBalanceWidget4x2().updateAll(appCtx) }
        }
    }

    internal fun cancelPendingForTest() {
        val job = scope.coroutineContext[kotlinx.coroutines.Job] ?: return
        job.children.forEach { it.cancel() }
    }

    internal fun hasActiveJobsForTest(): Boolean {
        val job = scope.coroutineContext[kotlinx.coroutines.Job] ?: return false
        return job.children.any { !it.isCompleted }
    }
}

@Keep
class OpenHomeWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(KasNotificationHelper.EXTRA_INITIAL_TAB, 0)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(intent)
    }
}

@Keep
class OpenMatrixWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(KasNotificationHelper.EXTRA_INITIAL_TAB, 3)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(intent)
    }
}

@Keep
class OpenAddTxWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(KasNotificationHelper.EXTRA_INITIAL_TAB, 0)
            putExtra(KasNotificationHelper.EXTRA_OPEN_ADD_FORM, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(intent)
    }
}

class KasBalanceWidget2x1 : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = KasWidgetDataLoader.load(context)
        provideContent {
            GlanceTheme {
                Row(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.surface)
                        .cornerRadius(16.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clickable(actionRunCallback<OpenHomeWidgetAction>()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = snapshot.classTitle,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = formatRupiahCompact(snapshot.balance),
                            style = TextStyle(
                                color = GlanceTheme.colors.primary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier
                            .background(GlanceTheme.colors.primary)
                            .cornerRadius(12.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clickable(actionRunCallback<OpenAddTxWidgetAction>()),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+",
                            style = TextStyle(
                                color = GlanceTheme.colors.onPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }
}

class KasBalanceWidget4x2 : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = KasWidgetDataLoader.load(context)
        provideContent {
            GlanceTheme {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.surface)
                        .cornerRadius(18.dp)
                        .padding(14.dp)
                        .clickable(actionRunCallback<OpenHomeWidgetAction>())
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Text(
                                text = snapshot.classTitle,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = formatRupiah(snapshot.balance),
                                style = TextStyle(
                                    color = GlanceTheme.colors.primary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(8.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(GlanceTheme.colors.primary)
                                .cornerRadius(12.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .clickable(actionRunCallback<OpenAddTxWidgetAction>()),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+ Catat",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(10.dp))

                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .background(GlanceTheme.colors.primaryContainer)
                                .cornerRadius(10.dp)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "Masuk ${snapshot.monthLabel}",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onPrimaryContainer,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = formatRupiahCompact(snapshot.monthIncome),
                                style = TextStyle(
                                    color = GlanceTheme.colors.primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .background(GlanceTheme.colors.secondaryContainer)
                                .cornerRadius(10.dp)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "Keluar ${snapshot.monthLabel}",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSecondaryContainer,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = formatRupiahCompact(snapshot.monthExpense),
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSecondaryContainer,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .background(GlanceTheme.colors.tertiaryContainer)
                                .cornerRadius(10.dp)
                                .padding(8.dp)
                                .clickable(actionRunCallback<OpenMatrixWidgetAction>())
                        ) {
                            Text(
                                text = "Belum Bayar",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onTertiaryContainer,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = "${snapshot.unpaidCount} siswa",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onTertiaryContainer,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Keep
class KasBalanceWidget2x1Receiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KasBalanceWidget2x1()
}

@Keep
class KasBalanceWidget4x2Receiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KasBalanceWidget4x2()
}
