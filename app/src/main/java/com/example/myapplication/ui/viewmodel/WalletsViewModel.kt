package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.WalletRepository
import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.SavingsSession
import com.example.myapplication.domain.UpdateWallet
import com.example.myapplication.util.round
import kotlinx.coroutines.flow.StateFlow

/** Wallet management and the first-run setup wizard's seeding. */
class WalletsViewModel(
    private val month: MonthSession,
    savings: SavingsSession,
    balance: BalanceSession,
    private val walletRepository: WalletRepository,
    private val updateWalletUseCase: UpdateWallet,
    private val appScope: AppScope
) : ViewModel() {

    val monthlyData: StateFlow<MonthlyData> = month.monthlyData
    val walletReserved: StateFlow<Map<String, Double>> = savings.walletReserved

    /** Unsettled untracked differences between balance checkpoints, for the wallet card badge. */
    val balanceGaps: StateFlow<List<BalanceGap>> = balance.gaps

    fun addWallet(name: String, balance: Double, colorHex: String, iconName: String, isSavings: Boolean = false) {
        appScope.launch {
            walletRepository.addWallet(Wallet(name = name, colorHex = colorHex, iconName = iconName, isSavings = isSavings), balance.round())
        }
    }

    /** @param currentBalance when given and different from the balance shown, an adjustment is recorded. */
    fun updateWallet(wallet: Wallet, currentBalance: Double? = null) {
        appScope.launch { updateWalletUseCase.update(wallet, currentBalance, month.monthlyData.value) }
    }

    suspend fun getWalletTransactionCount(walletId: String): Int = walletRepository.getWalletTransactionCount(walletId)

    /** Hides an empty wallet, keeping its history (see [UpdateWallet.archive]). */
    fun archiveWallet(walletId: String) {
        appScope.launch { updateWalletUseCase.archive(walletId, month.monthlyData.value) }
    }

    fun unarchiveWallet(walletId: String) {
        appScope.launch { updateWalletUseCase.unarchive(walletId) }
    }

    fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean) {
        appScope.launch { updateWalletUseCase.delete(walletId, alsoDeleteTransactions) }
    }

    fun seedInitialData(
        wallets: List<Wallet>,
        categories: List<Category>,
        persons: List<Person> = emptyList(),
        initialBalances: Map<String, Double> = emptyMap()
    ) {
        appScope.launch { walletRepository.seedInitialData(wallets, categories, persons, initialBalances) }
    }
}
