package com.example.myapplication.domain

import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.repository.SavingsRepository
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.round
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Everything a user can do with saving pots, with Undo where the old ViewModel offered it. */
class PotActions(
    private val repository: SavingsRepository,
    private val events: AppEvents,
    private val scope: AppScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault()
) {

    private fun newEntry(potId: String, amount: Double, source: EntrySource, note: String): SavingEntry {
        val timestamp = now()
        return SavingEntry(
            potId = potId, amount = amount, timestamp = timestamp,
            monthYear = YearMonth.from(Instant.ofEpochMilli(timestamp).atZone(zone)).toString(),
            source = source, note = note
        )
    }

    /** Creates or updates a pot (name, kind, target, wallet, appearance, rule). */
    suspend fun savePot(pot: SavingPot) {
        repository.saveSavingPot(
            pot.copy(
                name = pot.name.trim(),
                targetAmount = if (pot.kind == PotKind.GOAL) pot.targetAmount?.round() else null,
                ruleValue = pot.ruleValue.round()
            )
        )
    }

    /** Reserves [amount] of the pot's savings wallet for the pot. Offers Undo. */
    suspend fun allocate(potId: String, amount: Double, note: String = "", source: EntrySource = EntrySource.ALLOCATION) {
        val value = amount.round()
        if (value <= 0.0) return
        val entry = newEntry(potId, value, source, note)
        repository.addSavingEntry(entry)
        events.post(UndoEvent("Reserved ${formatCurrency(value)}") {
            scope.launch { repository.deleteSavingEntry(entry.id) }
        })
    }

    /** Releases up to [amount] (never more than the pot holds) back to the wallet's spendable part. */
    suspend fun withdraw(potId: String, amount: Double, note: String = "") {
        val balance = repository.getSavingPotBalance(potId)
        val value = minOf(amount.round(), balance)
        if (value <= 0.0) return
        val entry = newEntry(potId, -value, EntrySource.WITHDRAWAL, note)
        repository.addSavingEntry(entry)
        events.post(UndoEvent("Released ${formatCurrency(value)}") {
            scope.launch { repository.deleteSavingEntry(entry.id) }
        })
    }

    /** Archives a pot, releasing whatever it still holds so the wallet's reserved amount drops. */
    suspend fun archive(potId: String) {
        val pot = repository.getSavingPots().first().find { it.id == potId } ?: return
        val balance = repository.getSavingPotBalance(potId)
        if (balance > 0.0) repository.addSavingEntry(newEntry(potId, -balance, EntrySource.WITHDRAWAL, "Archived"))
        repository.saveSavingPot(pot.copy(archived = true))
    }

    suspend fun restore(potId: String) {
        val pot = repository.getSavingPots().first().find { it.id == potId } ?: return
        repository.saveSavingPot(pot.copy(archived = false))
    }

    /** Permanently deletes an archived pot together with its history. */
    suspend fun delete(potId: String) {
        repository.deleteSavingPot(potId)
    }

    /**
     * Applies accepted savings suggestions (pot id -> amount) as entries of source SUGGESTION in the
     * current month, with a single Undo for the whole batch.
     */
    suspend fun applySuggestions(allocations: Map<String, Double>, note: String) {
        val valid = allocations.filterValues { it > 0.0 }
        if (valid.isEmpty()) return
        val entries = valid.map { (potId, amount) -> newEntry(potId, amount.round(), EntrySource.SUGGESTION, note) }
        repository.addSavingEntries(entries)
        val total = entries.sumOf { it.amount }
        events.post(UndoEvent("Reserved ${formatCurrency(total)} for ${entries.size} pot(s)") {
            scope.launch { entries.forEach { repository.deleteSavingEntry(it.id) } }
        })
    }

    /** Discards the old savings data (goals, subcategories, allocations, targets, goal links). */
    suspend fun startFresh() {
        repository.startFreshSavings()
        events.post("Savings reset. Create your first pot.")
    }
}
