package com.example.myapplication.app

import android.app.Application
import android.util.Log
import androidx.room.Room
import com.example.myapplication.data.backup.FileBackupStore
import com.example.myapplication.data.local.ALL_MIGRATIONS
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.repository.MigratingFinanceRepository
import com.example.myapplication.data.repository.RoomFinanceRepository
import com.example.myapplication.data.settings.SettingsRepository
import com.example.myapplication.domain.AutoBackup
import com.example.myapplication.util.DbStats
import com.example.myapplication.util.DeviceBackupFolder
import com.example.myapplication.util.PrefsKeyValueStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.Executor

/** Builds the database and the [AppContainer] once per process. */
class FinanceApp : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

        val isDebuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        database = Room.databaseBuilder(applicationContext, AppDatabase::class.java, "finance-db")
            .addMigrations(*ALL_MIGRATIONS)
            .apply {
                if (isDebuggable) {
                    DbStats.enabled = true
                    setQueryCallback({ _, _ -> DbStats.statements.incrementAndGet() }, Executor { it.run() })
                }
            }
            .build()

        val repository = MigratingFinanceRepository(applicationContext, moshi, RoomFinanceRepository(database))
        val settingsRepository = SettingsRepository(applicationContext)
        val safetyBackupDir = java.io.File(filesDir, "safety-backups")
        // Its own preferences file: the chosen backup folder survives "Erase all data".
        val backupState = PrefsKeyValueStore(applicationContext, "backup_prefs")
        val autoBackup = AutoBackup(
            readBundle = { repository.readBackup(settingsRepository.settings.value.currencyCode) },
            appStore = FileBackupStore(java.io.File(filesDir, "backups")),
            safetyStore = FileBackupStore(safetyBackupDir),
            folder = DeviceBackupFolder(applicationContext, backupState),
            state = backupState,
            logError = { message, error -> Log.e("FinanceApp", message, error) }
        )

        container = AppContainer(
            repository = repository,
            settingsRepository = settingsRepository,
            rolloverStore = PrefsBudgetRolloverStore(applicationContext),
            // Background work (saves, undo, the shared flows) must not take the whole app down: log and carry on.
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
                Log.e("FinanceApp", "Unhandled error in background work", error)
            }),
            logError = { message, error -> Log.e("FinanceApp", message, error) },
            safetyBackupDir = safetyBackupDir,
            autoBackup = autoBackup,
            quickPickStore = PrefsKeyValueStore(applicationContext, "quick_picks")
        )
    }
}
