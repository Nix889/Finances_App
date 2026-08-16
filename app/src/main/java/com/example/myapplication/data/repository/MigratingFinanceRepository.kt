package com.example.myapplication.data.repository

import android.content.Context
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.MonthlyData
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class MigratingFinanceRepository(
    private val context: Context,
    private val moshi: Moshi,
    private val roomRepository: RoomFinanceRepository
) : FinanceRepository {

    private val jsonRepository = JsonFinanceRepository(context, moshi)
    private val prefs = context.getSharedPreferences("migration_prefs", Context.MODE_PRIVATE)

    init {
        val isMigrated = prefs.getBoolean("is_migrated_to_sql_v2", false)
        if (!isMigrated) {
            migrateData()
        }
    }

    private fun migrateData() {
        CoroutineScope(Dispatchers.IO).launch {
            // 1. Check internal folder: finance_data/
            val internalDir = File(context.filesDir, "finance_data")
            if (internalDir.exists()) {
                internalDir.listFiles { _, name -> name.endsWith(".json") }?.forEach { file ->
                    importFile(file)
                }
            }

            // 2. Check root filesDir (for any legacy files)
            context.filesDir.listFiles { _, name -> name.endsWith(".json") }?.forEach { file ->
                importFile(file)
            }

            // 3. Check External/Selected Directory if it exists
            val storageUriString = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
                .getString("storage_uri", null)
            if (storageUriString != null) {
                try {
                    val rootUri = android.net.Uri.parse(storageUriString)
                    val rootDoc = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, rootUri)
                    rootDoc?.listFiles()?.filter { it.name?.endsWith(".json") == true }?.forEach { doc ->
                        context.contentResolver.openInputStream(doc.uri)?.use { input ->
                            val jsonContent = input.bufferedReader().use { it.readText() }
                            val data = moshi.adapter(MonthlyData::class.java).fromJson(jsonContent)
                            if (data != null) roomRepository.saveMonthlyData(data)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            prefs.edit().putBoolean("is_migrated_to_sql_v2", true).apply()
        }
    }

    private suspend fun importFile(file: File) {
        try {
            val jsonContent = file.readText()
            val data = moshi.adapter(MonthlyData::class.java).fromJson(jsonContent)
            if (data != null) {
                roomRepository.saveMonthlyData(data)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun getMonthlyData(monthYear: String): Flow<MonthlyData> {
        return roomRepository.getMonthlyData(monthYear)
    }

    override suspend fun saveMonthlyData(monthlyData: MonthlyData) {
        roomRepository.saveMonthlyData(monthlyData)
    }

    override fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<com.example.myapplication.data.model.Transaction>> {
        return roomRepository.getTransactionsForRange(startMonthYear, endMonthYear)
    }

    override fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<com.example.myapplication.data.model.CategoryBudget>> {
        return roomRepository.getBudgetsForRange(startMonthYear, endMonthYear)
    }

    override suspend fun importFromJson(jsonContent: String) {
        try {
            val data = moshi.adapter(MonthlyData::class.java).fromJson(jsonContent)
            if (data != null) {
                roomRepository.saveMonthlyData(data)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override suspend fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double) {
        roomRepository.updateWalletConfig(walletId, monthYear, initialBalance)
    }

    override suspend fun insertTransaction(transaction: com.example.myapplication.data.model.Transaction) {
        roomRepository.insertTransaction(transaction)
    }

    override suspend fun deleteTransaction(transactionId: String) {
        roomRepository.deleteTransaction(transactionId)
    }

    override suspend fun deleteWallet(walletId: String) {
        roomRepository.deleteWallet(walletId)
    }

    override suspend fun updateWallet(wallet: com.example.myapplication.data.model.Wallet) {
        roomRepository.updateWallet(wallet)
    }
}
