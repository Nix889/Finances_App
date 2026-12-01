package com.example.myapplication.data.stats

import com.example.myapplication.data.home.HomeInput
import com.example.myapplication.data.home.buildHomeReport
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class LoanPositionsTest {

    private val zone = ZoneOffset.UTC

    private fun millis(date: LocalDate) = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun loan(type: TransactionType, amount: Double, person: String, date: LocalDate = LocalDate.of(2026, 3, 1)) = Transaction(
        amount = amount, note = "", dateTimestamp = millis(date), categoryId = "", walletId = "w1",
        type = type, personId = person
    )

    @Test
    fun `repayments reduce what is owed and a person is netted on their own`() {
        val loans = listOf(
            loan(TransactionType.LOAN_GIVEN, 100.0, "ana"),
            loan(TransactionType.LOAN_TAKEN, 40.0, "ana"), // Ana paid back part
            loan(TransactionType.LOAN_TAKEN, 30.0, "bea")
        )
        val positions = loanPositions(loans)
        assertEquals(60.0, positions.owedToYou, 0.0)
        assertEquals(30.0, positions.youOwe, 0.0)
    }

    @Test
    fun `a settled person owes nothing either way`() {
        val loans = listOf(loan(TransactionType.LOAN_GIVEN, 0.1 + 0.2, "ana"), loan(TransactionType.LOAN_TAKEN, 0.3, "ana"))
        assertEquals(LoanPositions(0.0, 0.0), loanPositions(loans))
    }

    @Test
    fun `net worth on the dashboard ignores loans made after the month on screen`() {
        val wallet = Wallet("w1", "Cash", "#000000", "Wallet", millis(LocalDate.of(2026, 1, 1)), 0.0, false)
        val data = MonthlyData(
            monthYear = "2026-03",
            wallets = listOf(wallet),
            walletConfigs = listOf(WalletMonthlyConfig("w1", "2026-03", 1000.0))
        )
        val loans = listOf(
            loan(TransactionType.LOAN_GIVEN, 100.0, "ana", LocalDate.of(2026, 3, 20)),
            loan(TransactionType.LOAN_GIVEN, 500.0, "bea", LocalDate.of(2026, 4, 2))
        )
        val report = buildHomeReport(
            HomeInput(
                month = YearMonth.of(2026, 3), today = LocalDate.of(2026, 3, 25), data = data, reservedByWallet = emptyMap(),
                loans = loans, pots = emptyList(), potBalances = emptyMap(), entries = emptyList(), gaps = emptyList(), zone = zone
            )
        )
        assertEquals(100.0, report.strip.netWorth.owedToYou, 0.0)
    }
}
