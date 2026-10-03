package com.example.myapplication.data.balance

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth
import kotlin.random.Random

/**
 * The new computed balances must agree with the carry-forward chain they replace ([LegacyChainOracle]
 * functions): for random histories, every month before, at and after the wallet's anchor month.
 */
class WalletBalancesDifferentialTest {

    private val wallets = listOf("A", "B", "C")
    private val first = YearMonth.of(2024, 1)
    private val last = YearMonth.of(2027, 12)

    private fun randomHistory(random: Random, anchor: YearMonth): List<Transaction> {
        val count = random.nextInt(0, 60)
        return List(count) {
            val month = first.plusMonths(random.nextLong(0, 48))
            val type = TransactionType.entries.random(random)
            val from = wallets.random(random)
            Transaction(
                amount = random.nextInt(1, 200_000) / 100.0, note = "", dateTimestamp = 0L,
                categoryId = "", walletId = from, type = type, monthYear = month.toString(),
                toWalletId = if (type == TransactionType.TRANSFER) wallets.random(random) else null
            )
        }
    }

    /** Opening balance of [month] according to the old chain: forward from the anchor or backward to it. */
    private fun oracle(
        walletId: String, anchor: YearMonth, anchorBalance: Double, txs: List<Transaction>, month: YearMonth
    ): Double = when {
        month == anchor -> anchorBalance
        month > anchor -> forwardOpeningBalances(walletId, anchor, anchorBalance, txs, month).getValue(month)
        else -> backwardOpeningBalances(walletId, anchor, anchorBalance, txs, month).getValue(month)
    }

    @Test
    fun `computed openings equal the old chain for random histories`() {
        repeat(200) { seed ->
            val random = Random(seed)
            val anchor = first.plusMonths(random.nextLong(0, 48))
            val anchorBalances = wallets.associateWith { random.nextInt(-100_000, 500_000) / 100.0 }
            val txs = randomHistory(random, anchor)
            val checkpoints = wallets.map { WalletMonthlyConfig(it, anchor.toString(), anchorBalances.getValue(it)) }
            val deltas = groupDeltas(deltasFromTransactions(txs))

            for (w in wallets) {
                var month = first.minusMonths(6)
                while (month <= last) {
                    val expected = oracle(w, anchor, anchorBalances.getValue(w), txs, month)
                    val actual = openingBalance(checkpoints.filter { it.walletId == w }, deltas[w].orEmpty(), month)!!
                    assertEquals("seed $seed wallet $w month $month", expected, actual, 0.005)
                    month = month.plusMonths(1)
                }
            }
        }
    }

    @Test
    fun `after edits and deletes the computed openings still equal a chain rebuilt from scratch`() {
        repeat(100) { seed ->
            val random = Random(1_000 + seed)
            val anchor = first.plusMonths(random.nextLong(6, 30))
            val anchorBalance = random.nextInt(0, 300_000) / 100.0
            val txs = randomHistory(random, anchor).toMutableList()
            // Edit and delete a few transactions, as a user would.
            repeat(random.nextInt(0, 8)) {
                if (txs.isEmpty()) return@repeat
                val i = random.nextInt(txs.size)
                if (random.nextBoolean()) txs.removeAt(i)
                else txs[i] = txs[i].copy(
                    amount = random.nextInt(1, 100_000) / 100.0,
                    monthYear = first.plusMonths(random.nextLong(0, 48)).toString()
                )
            }
            val checkpoints = listOf(WalletMonthlyConfig("A", anchor.toString(), anchorBalance))
            val deltas = groupDeltas(deltasFromTransactions(txs))["A"].orEmpty()
            var month = first
            while (month <= last) {
                assertEquals(
                    "seed $seed month $month",
                    oracle("A", anchor, anchorBalance, txs, month),
                    openingBalance(checkpoints, deltas, month)!!,
                    0.005
                )
                month = month.plusMonths(1)
            }
        }
    }
}
