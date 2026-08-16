package com.example.myapplication.data.repository

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Wallet
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import java.io.File

class JsonFinanceRepository(
    private val context: Context,
    private val moshi: Moshi
) : FinanceRepository {

    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val adapter = moshi.adapter(MonthlyData::class.java)
    private val _currentData = MutableStateFlow<MonthlyData?>(null)
    private var lastRequestedMonth: String? = null
    private val saveMutex = Mutex()

    private val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    override fun getMonthlyData(monthYear: String): Flow<MonthlyData> {
        if (lastRequestedMonth != monthYear) {
            lastRequestedMonth = monthYear
            repositoryScope.launch {
                loadDataInternal(monthYear)
            }
        }
        return _currentData.asStateFlow().filterNotNull()
    }

    private suspend fun loadDataInternal(monthYear: String) = withContext(Dispatchers.IO) {
        val storageUriString = prefs.getString("storage_uri", null)
        if (storageUriString == null) {
            _currentData.value = loadFromInternal(monthYear)
            return@withContext
        }

        try {
            val rootUri = Uri.parse(storageUriString)
            val rootDoc = DocumentFile.fromTreeUri(context, rootUri)
            val fileDoc = findMonthlyFile(rootDoc, monthYear)

            if (fileDoc != null && fileDoc.exists()) {
                context.contentResolver.openInputStream(fileDoc.uri)?.use { inputStream ->
                    val json = inputStream.bufferedReader().use { it.readText() }
                    val data = adapter.fromJson(json)
                    _currentData.value = data ?: MonthlyData(monthYear)
                }
            } else {
                _currentData.value = loadFromInternal(monthYear)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            _currentData.value = loadFromInternal(monthYear)
        }
    }

    private fun loadFromInternal(monthYear: String): MonthlyData {
        val file = getInternalFile(monthYear)
        if (file.exists()) {
            try {
                val json = file.readText()
                val data = adapter.fromJson(json)
                return data ?: MonthlyData(monthYear)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return MonthlyData(monthYear)
    }

    override suspend fun saveMonthlyData(monthlyData: MonthlyData) {
        saveMutex.withLock {
            withContext(Dispatchers.IO) {
                val storageUriString = prefs.getString("storage_uri", null)
                if (storageUriString == null) {
                    saveToInternal(monthlyData)
                    return@withContext
                }

                try {
                    val rootUri = Uri.parse(storageUriString)
                    val rootDoc = DocumentFile.fromTreeUri(context, rootUri)
                    val baseName = monthlyData.monthYear
                    
                    // Find existing file to overwrite or create new
                    var fileDoc = findMonthlyFile(rootDoc, baseName)
                    if (fileDoc == null) {
                        // createFile often appends the extension automatically based on MIME type
                        fileDoc = rootDoc?.createFile("application/json", baseName)
                    }

                    fileDoc?.let { doc ->
                        context.contentResolver.openOutputStream(doc.uri, "wt")?.use { outputStream ->
                            val json = adapter.toJson(monthlyData)
                            outputStream.bufferedWriter().use { it.write(json) }
                            if (lastRequestedMonth == monthlyData.monthYear) {
                                _currentData.value = monthlyData
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    saveToInternal(monthlyData)
                }
            }
        }
    }

    override suspend fun importFromJson(jsonContent: String) {
        try {
            val data = adapter.fromJson(jsonContent)
            if (data != null) {
                saveMonthlyData(data)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<com.example.myapplication.data.model.Transaction>> {
        // Simple implementation for JSON: just return empty flow for now as it's primarily used by Room
        return flowOf(emptyList())
    }

    override fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<com.example.myapplication.data.model.CategoryBudget>> {
        return flowOf(emptyList())
    }

    override suspend fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double) {
        val current = _currentData.value
        if (current != null && current.monthYear == monthYear) {
            val updatedConfigs = current.walletConfigs.toMutableList()
            val index = updatedConfigs.indexOfFirst { it.walletId == walletId }
            if (index != -1) {
                updatedConfigs[index] = updatedConfigs[index].copy(initialBalance = initialBalance)
            } else {
                updatedConfigs.add(com.example.myapplication.data.model.WalletMonthlyConfig(
                    walletId = walletId,
                    monthYear = monthYear,
                    initialBalance = initialBalance
                ))
            }
            saveMonthlyData(current.copy(walletConfigs = updatedConfigs))
        }
    }

    override suspend fun insertTransaction(transaction: com.example.myapplication.data.model.Transaction) {
        val current = _currentData.value
        if (current != null && current.monthYear == transaction.monthYear) {
            val updatedTransactions = current.transactions + transaction
            saveMonthlyData(current.copy(transactions = updatedTransactions))
        }
    }

    override suspend fun deleteTransaction(transactionId: String) {
        val current = _currentData.value
        if (current != null) {
            val updatedTransactions = current.transactions.filter { it.id != transactionId }
            saveMonthlyData(current.copy(transactions = updatedTransactions))
        }
    }

    override suspend fun deleteWallet(walletId: String) {
        val current = _currentData.value
        if (current != null) {
            val updatedWallets = current.wallets.filter { it.id != walletId }
            val updatedConfigs = current.walletConfigs.filter { it.walletId != walletId }
            saveMonthlyData(current.copy(wallets = updatedWallets, walletConfigs = updatedConfigs))
        }
    }

    override suspend fun updateWallet(wallet: Wallet) {
        val current = _currentData.value
        if (current != null) {
            val updatedWallets = current.wallets.map {
                if (it.id == wallet.id) wallet else it
            }
            saveMonthlyData(current.copy(wallets = updatedWallets))
        }
    }

    private fun findMonthlyFile(rootDoc: DocumentFile?, monthYear: String): DocumentFile? {
        return rootDoc?.findFile("$monthYear.json") ?: rootDoc?.findFile(monthYear)
    }

    private fun saveToInternal(monthlyData: MonthlyData) {
        try {
            val json = adapter.toJson(monthlyData)
            val file = getInternalFile(monthlyData.monthYear)
            file.writeText(json)
            if (lastRequestedMonth == monthlyData.monthYear) {
                _currentData.value = monthlyData
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun getInternalFile(monthYear: String): File {
        val directory = File(context.filesDir, "finance_data")
        if (!directory.exists()) {
            directory.mkdirs()
        }
        return File(directory, "$monthYear.json")
    }
}
