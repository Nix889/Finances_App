package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.repository.CatalogRepository
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.data.stats.personLoanBalance
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.MonthSession
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** People you lend to or borrow from, and every loan transaction. */
class LoansViewModel(
    month: MonthSession,
    transactions: TransactionRepository,
    private val catalog: CatalogRepository,
    private val appScope: AppScope
) : ViewModel() {

    val monthlyData: StateFlow<MonthlyData> = month.monthlyData

    val allLoanTransactions: StateFlow<List<Transaction>> = transactions.getAllLoanTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** @return the new person's id. */
    fun addPerson(name: String, colorHex: String): String {
        val person = Person(name = name, colorHex = colorHex)
        appScope.launch { catalog.addPerson(person) }
        return person.id
    }

    /** @return false (nothing deleted) while the person still owes you or you owe them: deleting would hide that money. */
    fun deletePerson(personId: String): Boolean {
        if (personLoanBalance(personId, allLoanTransactions.value) != 0.0) return false
        appScope.launch { catalog.deletePerson(personId) }
        return true
    }
}
