package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.PotActions
import com.example.myapplication.domain.SavingsSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Saving pots: balances, reserving and releasing money, suggestions and the old-model reset. */
class SavingsViewModel(
    month: MonthSession,
    private val savings: SavingsSession,
    private val pots: PotActions,
    private val appScope: AppScope
) : ViewModel() {

    val monthlyData: StateFlow<MonthlyData> = month.monthlyData
    val savingPots: StateFlow<List<SavingPot>> = savings.pots
    val savingEntries: StateFlow<List<SavingEntry>> = savings.entries
    val potBalances: StateFlow<Map<String, Double>> = savings.potBalances
    val walletReserved: StateFlow<Map<String, Double>> = savings.walletReserved
    val plannedSavings: StateFlow<Double> = savings.plannedSavings
    val hasLegacySavings: StateFlow<Boolean> = savings.hasLegacySavings

    fun entriesForPot(potId: String): Flow<List<SavingEntry>> = savings.entriesForPot(potId)

    fun savePot(pot: SavingPot) {
        appScope.launch { pots.savePot(pot) }
    }

    fun allocateToPot(potId: String, amount: Double, note: String = "", source: EntrySource = EntrySource.ALLOCATION) {
        appScope.launch { pots.allocate(potId, amount, note, source) }
    }

    fun withdrawFromPot(potId: String, amount: Double, note: String = "") {
        appScope.launch { pots.withdraw(potId, amount, note) }
    }

    fun archivePot(potId: String) {
        appScope.launch { pots.archive(potId) }
    }

    fun restorePot(potId: String) {
        appScope.launch { pots.restore(potId) }
    }

    /** Permanently deletes an archived pot together with its history. */
    fun deletePot(potId: String) {
        appScope.launch { pots.delete(potId) }
    }

    fun applySuggestions(allocations: Map<String, Double>, note: String) {
        appScope.launch { pots.applySuggestions(allocations, note) }
    }

    fun startFreshSavings() {
        appScope.launch { pots.startFresh() }
    }
}
