package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.backup.TrashPurgeWorker
import com.example.data.DatabaseInitState
import com.example.data.DatabaseSafetyManager
import com.example.reminder.KasNotificationHelper
import com.example.reminder.KasReminderScheduler
import com.example.ui.DatabaseRecoveryScreen
import com.example.ui.KasHomeScreen
import com.example.ui.KasViewModel
import com.example.ui.TransactionViewModel
import com.example.ui.theme.MyApplicationTheme
import com.example.update.ReleaseUpdateChecker
import com.example.update.ReleaseUpdateInfo

class MainActivity : FragmentActivity() {
    private val viewModel: KasViewModel by viewModels()
    private val transactionViewModel: TransactionViewModel by viewModels()

    private val requestedTabState = mutableIntStateOf(0)
    private val openAddFormTriggerState = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleLaunchIntent(intent)

        val initialDbState = DatabaseSafetyManager.ensureDatabaseHealthy(this)
        if (initialDbState is DatabaseInitState.Ready) {
            TrashPurgeWorker.scheduleDailyTrashPurge(this)
            KasReminderScheduler.rescheduleAll(this)
        }
        val themePrefs = getSharedPreferences("kas_theme_prefs", Context.MODE_PRIVATE)
        val initialDark = themePrefs.getBoolean("is_dark_theme", false)

        setContent {
            var dbState by remember { mutableStateOf(initialDbState) }
            val requestedTab by requestedTabState
            val openAddFormTrigger by openAddFormTriggerState
            var availableUpdate by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }

            LaunchedEffect(dbState) {
                if (dbState is DatabaseInitState.Ready) {
                    val info = ReleaseUpdateChecker.autoCheckIfDue(this@MainActivity)
                    if (info != null) {
                        availableUpdate = info
                    }
                }
            }

            when (val currentDbState = dbState) {
                is DatabaseInitState.MigrationFailed -> {
                    MyApplicationTheme(darkTheme = initialDark) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            DatabaseRecoveryScreen(
                                failureState = currentDbState,
                                onRetryOpenDatabase = {
                                    dbState = DatabaseSafetyManager.ensureDatabaseHealthy(this)
                                },
                                onResetAndReopen = {
                                    if (DatabaseSafetyManager.resetCorruptWorkingDatabaseForCleanStart(this)) {
                                        dbState = DatabaseInitState.Ready
                                    } else {
                                        dbState = DatabaseSafetyManager.ensureDatabaseHealthy(this)
                                    }
                                }
                            )
                        }
                    }
                }

                DatabaseInitState.Ready -> {
                    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
                    MyApplicationTheme(darkTheme = isDarkTheme) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            KasHomeScreen(
                                viewModel = viewModel,
                                transactionViewModel = transactionViewModel,
                                initialTab = requestedTab,
                                openAddFormTrigger = openAddFormTrigger
                            )

                            availableUpdate?.let { updateInfo ->
                                AlertDialog(
                                    onDismissRequest = { availableUpdate = null },
                                    title = {
                                        Text(
                                            text = "Pembaruan Tersedia (${updateInfo.tagName})",
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = updateInfo.releaseName,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = updateInfo.releaseNotes,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    confirmButton = {
                                        Button(
                                            onClick = {
                                                ReleaseUpdateChecker.openReleaseDownloadPage(
                                                    this@MainActivity,
                                                    updateInfo.htmlUrl
                                                )
                                                availableUpdate = null
                                            }
                                        ) {
                                            Text("Unduh")
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { availableUpdate = null }) {
                                            Text("Nanti")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.hasExtra(KasNotificationHelper.EXTRA_INITIAL_TAB)) {
            requestedTabState.intValue = intent.getIntExtra(KasNotificationHelper.EXTRA_INITIAL_TAB, 0).coerceIn(0, 4)
        }
        if (intent.getBooleanExtra(KasNotificationHelper.EXTRA_OPEN_ADD_FORM, false)) {
            requestedTabState.intValue = 0
            openAddFormTriggerState.intValue += 1
            intent.removeExtra(KasNotificationHelper.EXTRA_OPEN_ADD_FORM)
        }
    }
}
