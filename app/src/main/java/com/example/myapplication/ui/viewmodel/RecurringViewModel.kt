package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.recurring.DueOccurrence
import com.example.myapplication.data.recurring.nextOccurrenceDate
import com.example.myapplication.data.recurring.pendingOccurrences
import com.example.myapplication.data.recurring.ruleFromTransaction
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.ConfirmRecurring
import com.example.myapplication.domain.ManageRecurring
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.RecurringSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** One rule with the next date it will be suggested (null when paused or ended). */
data class RuleRow(val rule: RecurringRule, val next: LocalDate?)

data class RecurringUiState(
    val today: LocalDate = LocalDate.now(),
    /** Occurrences waiting for a decision, oldest first. */
    val due: List<DueOccurrence> = emptyList(),
    val rules: List<RuleRow> = emptyList(),
    val wallets: List<Wallet> = emptyList(),
    val categories: List<Category> = emptyList(),
    val subcategories: List<Subcategory> = emptyList()
)

/**
 * The Recurring screen: the rules, what is due, and the add/edit form. Rules only ever produce
 * suggestions, and [ConfirmRecurring] is the only way one becomes a transaction.
 */
class RecurringViewModel(
    month: MonthSession,
    recurring: RecurringSession,
    private val confirm: ConfirmRecurring,
    private val manage: ManageRecurring,
    private val transactions: TransactionRepository,
    private val appScope: AppScope,
    private val today: () -> LocalDate = { LocalDate.now() },
    private val zone: ZoneId = ZoneId.systemDefault()
) : ViewModel() {

    val state: StateFlow<RecurringUiState> = combine(recurring.rules, recurring.handled, month.monthlyData) { rules, handled, data ->
        val now = today()
        RecurringUiState(
            today = now,
            due = pendingOccurrences(rules, handled, now),
            rules = rules.map { RuleRow(it, nextOccurrenceDate(it, now)) },
            wallets = data.wallets,
            categories = data.categories,
            subcategories = data.subcategories
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecurringUiState())

    /** The rule being created or edited (the form is open while this is not null). */
    private val _draft = MutableStateFlow<RecurringRule?>(null)
    val draft: StateFlow<RecurringRule?> = _draft.asStateFlow()

    private val _draftIsNew = MutableStateFlow(true)
    val draftIsNew: StateFlow<Boolean> = _draftIsNew.asStateFlow()

    fun startNew(walletId: String) {
        _draftIsNew.value = true
        _draft.value = RecurringRule(
            type = TransactionType.EXPENSE, amount = 0.0, walletId = walletId,
            dayOfMonth = today().dayOfMonth, startMonth = YearMonth.from(today()).toString()
        )
    }

    fun edit(rule: RecurringRule) {
        _draftIsNew.value = false
        _draft.value = rule
    }

    /** Opens the form prefilled from an existing transaction ("Make recurring"). */
    fun startFromTransaction(transactionId: String) {
        appScope.launch {
            val tx = transactions.getTransactionById(transactionId) ?: return@launch
            _draftIsNew.value = true
            _draft.value = ruleFromTransaction(tx, zone)
        }
    }

    fun dismissForm() {
        _draft.value = null
    }

    /** Saves [rule]; the form closes only when it was valid. */
    fun save(rule: RecurringRule) {
        appScope.launch {
            if (manage.save(rule)) _draft.value = null
        }
    }

    fun isValid(rule: RecurringRule): Boolean = manage.isValid(rule)

    fun setPaused(rule: RecurringRule, paused: Boolean) {
        appScope.launch { manage.setPaused(rule, paused) }
    }

    fun delete(rule: RecurringRule) {
        appScope.launch { manage.delete(rule) }
    }

    fun add(occurrence: DueOccurrence, amount: Double? = null, date: LocalDate? = null) {
        appScope.launch { confirm.add(occurrence, amount, date) }
    }

    fun skip(occurrence: DueOccurrence) {
        appScope.launch { confirm.skip(occurrence) }
    }

    /** Adds every occurrence currently due, as suggested (the screen asks first). */
    fun addAll() {
        val due = state.value.due
        appScope.launch { confirm.addAll(due) }
    }

    fun skipAll() {
        val due = state.value.due
        appScope.launch { confirm.skipAll(due) }
    }
}
