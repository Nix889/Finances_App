package com.example.myapplication.ui.screen

import android.content.Context
import androidx.lifecycle.ViewModel
import com.example.myapplication.app.AppContainer
import com.example.myapplication.app.AppViewModelFactory
import com.example.myapplication.data.repository.FinanceRepository
import com.example.myapplication.data.settings.SettingsRepository
import com.example.myapplication.domain.BudgetRolloverStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Container over an in-memory repository for Compose tests; the rollover prompt is never due. */
internal fun testContainer(context: Context, repo: FinanceRepository): AppContainer = AppContainer(
    repository = repo,
    settingsRepository = SettingsRepository(context),
    rolloverStore = object : BudgetRolloverStore {
        private var last: String? = null
        override fun lastConfirmedMonth(): String? = last
        override fun setLastConfirmedMonth(month: String) {
            last = month
        }
    },
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
)

internal inline fun <reified T : ViewModel> AppContainer.createViewModel(): T =
    AppViewModelFactory(this).create(T::class.java)
