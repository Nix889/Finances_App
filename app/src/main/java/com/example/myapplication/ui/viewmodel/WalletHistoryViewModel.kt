package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.data.balance.CheckpointImpact
import com.example.myapplication.data.balance.checkpointImpact
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.WalletMonthlyConfig
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.ManageBalanceHistory
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.util.round
import kotlinx.coroutines.flow.StateFlow
import java.time.YearMonth

/** The per-wallet "Balance history" hub: checkpoints, periods, untracked differences and their settling. */
class WalletHistoryViewModel(
    month: MonthSession,
    balance: BalanceSession,
    private val manage: ManageBalanceHistory,
    private val appScope: AppScope,
    private val currentMonth: () -> YearMonth = { YearMonth.now() }
) : ViewModel() {

    val monthlyData: StateFlow<MonthlyData> = month.monthlyData
    val timeline: StateFlow<BalanceTimeline> = balance.timeline

    /** What adding or replacing the checkpoint would do to today's balance (for the confirmation dialog). */
    fun impactOfSet(walletId: String, monthYear: String, balance: Double): CheckpointImpact =
        checkpointImpact(
            timeline.value, walletId, currentMonth(),
            set = WalletMonthlyConfig(walletId, monthYear, balance.round())
        )

    fun impactOfRemove(walletId: String, monthYear: String): CheckpointImpact =
        checkpointImpact(timeline.value, walletId, currentMonth(), removeMonth = YearMonth.parse(monthYear))

    fun setCheckpoint(walletId: String, monthYear: String, balance: Double) {
        appScope.launch { manage.setCheckpoint(walletId, monthYear, balance) }
    }

    fun removeCheckpoint(walletId: String, monthYear: String) {
        appScope.launch { manage.removeCheckpoint(walletId, monthYear) }
    }

    fun settleGap(gap: BalanceGap) {
        appScope.launch { manage.settleGap(gap) }
    }
}
