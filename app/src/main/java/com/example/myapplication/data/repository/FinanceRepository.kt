package com.example.myapplication.data.repository

import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.Wallet
import kotlinx.coroutines.flow.Flow

interface FinanceRepository {
    fun getMonthlyData(monthYear: String): Flow<MonthlyData>
    suspend fun saveMonthlyData(monthlyData: MonthlyData)
    suspend fun importFromJson(jsonContent: String)
    fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<Transaction>>
    fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<CategoryBudget>>
    suspend fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double)
    suspend fun insertTransaction(transaction: Transaction)
    suspend fun deleteTransaction(transactionId: String)
    suspend fun deleteWallet(walletId: String)
    suspend fun updateWallet(wallet: Wallet)
}
