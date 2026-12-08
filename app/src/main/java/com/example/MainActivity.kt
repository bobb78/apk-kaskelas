package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.backup.TrashPurgeWorker
import com.example.data.DatabaseInitState
import com.example.data.DatabaseSafetyManager
import com.example.ui.DatabaseRecoveryScreen
import com.example.ui.KasHomeScreen
import com.example.ui.KasViewModel
import com.example.ui.TransactionViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : FragmentActivity() {
    private val viewModel: KasViewModel by viewModels()
    private val transactionViewModel: TransactionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialDbState = DatabaseSafetyManager.ensureDatabaseHealthy(this)
        if (initialDbState is DatabaseInitState.Ready) {
            TrashPurgeWorker.scheduleDailyTrashPurge(this)
        }
        val themePrefs = getSharedPreferences("kas_theme_prefs", Context.MODE_PRIVATE)
        val initialDark = themePrefs.getBoolean("is_dark_theme", false)

        setContent {
            var dbState by remember { mutableStateOf(initialDbState) }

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
                                transactionViewModel = transactionViewModel
                            )
                        }
                    }
                }
            }
        }
    }
}
