package com.example.myapplication.domain

import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.data.savings.PotEntryPlan
import com.example.myapplication.util.round
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Saves, edits and deletes transactions together with the saving-pot entries linked to them, and
 * offers an Undo through [AppEvents] for each. Undo runs on [AppScope] so it still works after the
 * screen that made the change has been closed.
 */
class RecordTransactions(
    private val repository: TransactionRepository,
    private val events: AppEvents,
    private val scope: AppScope,
    private val zone: ZoneId = ZoneId.systemDefault()
) {

    /** Turns planned pot changes for [tx] into stored entries dated like the transaction. */
    private fun entriesFor(tx: Transaction, plans: List<PotEntryPlan>): List<SavingEntry> {
        val month = YearMonth.from(Instant.ofEpochMilli(tx.dateTimestamp).atZone(zone)).toString()
        return plans.map {
            SavingEntry(
                potId = it.potId, amount = it.amount, timestamp = tx.dateTimestamp, monthYear = month,
                source = it.source, note = tx.concept, transactionId = tx.id
            )
        }
    }

    /** @param potPlans pot entries to create per transaction id (from the entry form's pot choice). */
    suspend fun add(transactions: List<Transaction>, potPlans: Map<String, List<PotEntryPlan>> = emptyMap()) {
        val rounded = transactions.map { it.copy(amount = it.amount.round()) }
        repository.insertTransactionsWithEntries(rounded, rounded.associate { it.id to entriesFor(it, potPlans[it.id].orEmpty()) })
        val ids = rounded.map { it.id }
        events.post(UndoEvent(if (ids.size == 1) "Transaction saved" else "${ids.size} transactions saved") {
            scope.launch { repository.deleteTransactions(ids) }
        })
    }

    /** @param original the row before the edit; when given, an Undo is offered that restores it. */
    suspend fun update(updated: Transaction, original: Transaction? = null, potPlan: List<PotEntryPlan> = emptyList()) {
        val final = updated.copy(amount = updated.amount.round())
        val originalEntries = original?.let { repository.getSavingEntriesForTransaction(it.id) }.orEmpty()
        repository.insertTransactionsWithEntries(listOf(final), mapOf(final.id to entriesFor(final, potPlan)))
        if (original != null) {
            events.post(UndoEvent("Changes saved") {
                scope.launch { repository.insertTransactionsWithEntries(listOf(original), mapOf(original.id to originalEntries)) }
            })
        }
    }

    suspend fun delete(transactionId: String) {
        val original = repository.getTransactionById(transactionId) ?: return
        val linkedEntries = repository.getSavingEntriesForTransaction(transactionId)
        repository.deleteTransaction(transactionId)
        events.post(UndoEvent("Transaction deleted") {
            scope.launch { repository.insertTransactionsWithEntries(listOf(original), mapOf(original.id to linkedEntries)) }
        })
    }
}
