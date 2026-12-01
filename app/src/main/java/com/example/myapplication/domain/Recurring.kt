package com.example.myapplication.domain

import com.example.myapplication.data.model.OccurrenceStatus
import com.example.myapplication.data.model.RecurringOccurrence
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.recurring.DueOccurrence
import com.example.myapplication.data.recurring.handledKeys
import com.example.myapplication.data.recurring.plannedTransaction
import com.example.myapplication.data.repository.RecurringRepository
import com.example.myapplication.data.repository.TransactionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private const val STOP_TIMEOUT_MS = 5_000L

/** The recurring rules and which occurrences were already handled, shared by Home and the Recurring screen. */
class RecurringSession(
    repository: RecurringRepository,
    scope: CoroutineScope
) {
    val rules: StateFlow<List<RecurringRule>> = repository.getRecurringRules()
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val occurrences: StateFlow<List<RecurringOccurrence>> = repository.getRecurringOccurrences()
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** "ruleId|yyyy-MM" of every occurrence that was added or skipped. */
    val handled: StateFlow<Set<String>> = occurrences.map { handledKeys(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())
}

/**
 * The only place where a rule turns into a transaction, and only because the user asked: adding (as
 * suggested or adjusted), adding several at once, or skipping. Each offers one Undo, which runs on
 * [AppScope] so it still works after the screen that made the change has closed.
 */
class ConfirmRecurring(
    private val transactions: TransactionRepository,
    private val recurring: RecurringRepository,
    private val events: AppEvents,
    private val scope: AppScope,
    private val zone: ZoneId = ZoneId.systemDefault()
) {

    /** Records [occurrence] (optionally with another amount, date or note) and marks it added. */
    suspend fun add(
        occurrence: DueOccurrence,
        amountOverride: Double? = null,
        dateOverride: LocalDate? = null,
        noteOverride: String? = null
    ) {
        val tx = plannedTransaction(occurrence, zone, amountOverride, dateOverride, noteOverride)
        transactions.insertTransaction(tx)
        recurring.saveOccurrence(RecurringOccurrence(occurrence.rule.id, occurrence.month.toString(), OccurrenceStatus.ADDED, tx.id))
        events.post(UndoEvent("Added ${occurrence.rule.concept.ifBlank { "recurring item" }}") {
            scope.launch {
                transactions.deleteTransaction(tx.id)
                recurring.clearOccurrence(occurrence.rule.id, occurrence.month.toString())
            }
        })
    }

    /** Records every occurrence in [occurrences] as suggested: one batch, one Undo. */
    suspend fun addAll(occurrences: List<DueOccurrence>) {
        if (occurrences.isEmpty()) return
        val planned = occurrences.map { it to plannedTransaction(it, zone) }
        transactions.insertTransactions(planned.map { it.second })
        planned.forEach { (o, tx) ->
            recurring.saveOccurrence(RecurringOccurrence(o.rule.id, o.month.toString(), OccurrenceStatus.ADDED, tx.id))
        }
        events.post(UndoEvent("${planned.size} recurring items added") {
            scope.launch {
                transactions.deleteTransactions(planned.map { it.second.id })
                planned.forEach { (o, _) -> recurring.clearOccurrence(o.rule.id, o.month.toString()) }
            }
        })
    }

    suspend fun skip(occurrence: DueOccurrence) = skipAll(listOf(occurrence))

    /** Marks [occurrences] skipped (nothing is recorded); one Undo makes them pending again. */
    suspend fun skipAll(occurrences: List<DueOccurrence>) {
        if (occurrences.isEmpty()) return
        occurrences.forEach {
            recurring.saveOccurrence(RecurringOccurrence(it.rule.id, it.month.toString(), OccurrenceStatus.SKIPPED))
        }
        events.post(UndoEvent(if (occurrences.size == 1) "Skipped" else "${occurrences.size} items skipped") {
            scope.launch { occurrences.forEach { recurring.clearOccurrence(it.rule.id, it.month.toString()) } }
        })
    }
}

/** Creating, editing, pausing and deleting rules. */
class ManageRecurring(
    private val recurring: RecurringRepository,
    private val events: AppEvents,
    private val scope: AppScope,
    private val today: () -> LocalDate = { LocalDate.now() }
) {

    /** True when [rule] can be stored: positive amount, a real day, and a transfer between two different wallets. */
    fun isValid(rule: RecurringRule): Boolean =
        rule.amount > 0.0 && rule.dayOfMonth in 1..31 && rule.walletId.isNotBlank() &&
            rule.type in listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER) &&
            (rule.type != TransactionType.TRANSFER || (!rule.toWalletId.isNullOrBlank() && rule.toWalletId != rule.walletId))

    /** @return false (nothing saved) when the rule is not valid. */
    suspend fun save(rule: RecurringRule): Boolean {
        if (!isValid(rule)) return false
        recurring.saveRecurringRule(rule)
        return true
    }

    /**
     * Pauses or resumes [rule]. The months it was paused are ignored: resuming moves its start to the current
     * month instead of suggesting everything that was skipped meanwhile.
     */
    suspend fun setPaused(rule: RecurringRule, paused: Boolean) {
        val current = YearMonth.from(today())
        val start = if (!paused && YearMonth.parse(rule.startMonth) < current) current.toString() else rule.startMonth
        recurring.saveRecurringRule(rule.copy(paused = paused, startMonth = start))
    }

    suspend fun delete(rule: RecurringRule) {
        val records = recurring.getRecurringOccurrences().first().filter { it.ruleId == rule.id }
        recurring.deleteRecurringRule(rule.id)
        events.post(UndoEvent("Recurring item deleted") {
            scope.launch {
                recurring.saveRecurringRule(rule)
                records.forEach { recurring.saveOccurrence(it) }
            }
        })
    }
}
