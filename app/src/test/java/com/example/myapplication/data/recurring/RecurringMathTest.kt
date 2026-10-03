package com.example.myapplication.data.recurring

import com.example.myapplication.data.model.OccurrenceStatus
import com.example.myapplication.data.model.RecurringOccurrence
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

class RecurringMathTest {

    private fun rule(
        day: Int = 1,
        start: String = "2026-01",
        end: String? = null,
        paused: Boolean = false,
        type: TransactionType = TransactionType.EXPENSE,
        amount: Double = 800.0,
        id: String = "r1"
    ) = RecurringRule(
        id = id, type = type, amount = amount, walletId = "w1", toWalletId = if (type == TransactionType.TRANSFER) "w2" else null,
        categoryId = if (type == TransactionType.TRANSFER) "" else "c1", concept = "Rent", dayOfMonth = day,
        startMonth = start, endDate = end, paused = paused
    )

    private fun handled(vararg keys: String) = keys.toSet()

    @Test
    fun `the 31st falls on the last day of shorter months`() {
        val r = rule(day = 31)
        assertEquals(LocalDate.of(2026, 1, 31), occurrenceDate(r, YearMonth.of(2026, 1)))
        assertEquals(LocalDate.of(2026, 2, 28), occurrenceDate(r, YearMonth.of(2026, 2)))
        assertEquals(LocalDate.of(2028, 2, 29), occurrenceDate(r, YearMonth.of(2028, 2)))
        assertEquals(LocalDate.of(2026, 4, 30), occurrenceDate(r, YearMonth.of(2026, 4)))
    }

    @Test
    fun `a rule is inactive before its start month, after its end date and while paused`() {
        val r = rule(start = "2026-03", end = "2026-06-15", day = 10)
        assertFalse(isActiveIn(r, YearMonth.of(2026, 2)))
        assertTrue(isActiveIn(r, YearMonth.of(2026, 3)))
        assertTrue(isActiveIn(r, YearMonth.of(2026, 6)))   // 10 June is before the 15th
        assertFalse(isActiveIn(r, YearMonth.of(2026, 7)))
        assertFalse(isActiveIn(r.copy(paused = true), YearMonth.of(2026, 4)))
    }

    @Test
    fun `the end date day itself still counts`() {
        val r = rule(day = 15, end = "2026-06-15")
        assertTrue(isActiveIn(r, YearMonth.of(2026, 6)))
        assertFalse(isActiveIn(r.copy(endDate = "2026-06-14"), YearMonth.of(2026, 6)))
    }

    @Test
    fun `today's occurrence is due and tomorrow's is upcoming`() {
        val r = rule(day = 15)
        val today = LocalDate.of(2026, 3, 15)
        assertEquals(listOf(YearMonth.of(2026, 3)), pendingOccurrences(listOf(r), handled("r1|2026-01", "r1|2026-02"), today).map { it.month })
        val tomorrow = rule(day = 16)
        assertTrue(pendingOccurrences(listOf(tomorrow), handled("r1|2026-01", "r1|2026-02"), today).isEmpty())
        assertEquals(listOf(LocalDate.of(2026, 3, 16)), upcomingOccurrences(listOf(tomorrow), emptySet(), today, YearMonth.of(2026, 3)).map { it.date })
    }

    @Test
    fun `missed months are all listed oldest first and handled ones are left out`() {
        val r = rule(day = 1, start = "2025-12")
        val today = LocalDate.of(2026, 3, 15)
        val due = pendingOccurrences(listOf(r), handled("r1|2026-01"), today)
        assertEquals(listOf("2025-12", "2026-02", "2026-03"), due.map { it.month.toString() })
    }

    @Test
    fun `suggestions look back at most twelve months`() {
        val r = rule(day = 1, start = "2020-01")
        val due = pendingOccurrences(listOf(r), emptySet(), LocalDate.of(2026, 3, 15))
        assertEquals(13, due.size)
        assertEquals(YearMonth.of(2025, 3), due.first().month)
        assertEquals(YearMonth.of(2026, 3), due.last().month)
    }

    @Test
    fun `occurrences across a year boundary are ordered by date`() {
        val rules = listOf(rule(day = 20, id = "a", start = "2025-11"), rule(day = 5, id = "b", start = "2025-11"))
        val due = pendingOccurrences(rules, emptySet(), LocalDate.of(2026, 1, 10))
        assertEquals(listOf("2025-11-05", "2025-11-20", "2025-12-05", "2025-12-20", "2026-01-05").map(LocalDate::parse), due.map { it.date })
    }

    @Test
    fun `a paused rule produces nothing`() {
        assertTrue(pendingOccurrences(listOf(rule(paused = true)), emptySet(), LocalDate.of(2026, 3, 15)).isEmpty())
    }

    @Test
    fun `the planned transaction has a deterministic id and sits at noon on the due date`() {
        val occurrence = pendingOccurrences(listOf(rule(day = 5, start = "2026-03")), emptySet(), LocalDate.of(2026, 3, 15)).single()
        val ny = ZoneId.of("America/New_York")
        val a = plannedTransaction(occurrence, ny)
        val b = plannedTransaction(occurrence, ny)
        assertEquals("rec-r1-2026-03", a.id)
        assertEquals(a, b)
        assertEquals(LocalDate.of(2026, 3, 5).atTime(12, 0).atZone(ny).toInstant().toEpochMilli(), a.dateTimestamp)
        assertEquals("2026-03", a.monthYear)
        assertEquals("Rent", a.concept)
        assertEquals(TransactionType.EXPENSE, a.type)
    }

    @Test
    fun `an adjusted amount and date are used and the month follows the date`() {
        val occurrence = pendingOccurrences(listOf(rule(day = 31, start = "2026-03")), emptySet(), LocalDate.of(2026, 3, 31)).single()
        val tx = plannedTransaction(occurrence, ZoneOffset.UTC, amountOverride = 812.345, dateOverride = LocalDate.of(2026, 4, 2))
        assertEquals(812.35, tx.amount, 0.0)
        assertEquals("2026-04", tx.monthYear)
        assertEquals("rec-r1-2026-03", tx.id)
    }

    @Test
    fun `a transfer keeps its destination and has no category`() {
        val occurrence = pendingOccurrences(listOf(rule(type = TransactionType.TRANSFER, start = "2026-03")), emptySet(), LocalDate.of(2026, 3, 15)).single()
        val tx: Transaction = plannedTransaction(occurrence, ZoneOffset.UTC)
        assertEquals("w2", tx.toWalletId)
        assertEquals("", tx.categoryId)
        assertNull(plannedTransaction(pendingOccurrences(listOf(rule(start = "2026-03")), emptySet(), LocalDate.of(2026, 3, 15)).single(), ZoneOffset.UTC).toWalletId)
    }

    @Test
    fun `the forecast counts pending and upcoming expenses of the running month only`() {
        val today = LocalDate.of(2026, 3, 15)
        val month = YearMonth.of(2026, 3)
        val rules = listOf(
            rule(day = 1, id = "rent", amount = 800.0, start = "2026-03"),           // pending now
            rule(day = 20, id = "gym", amount = 30.0, start = "2026-03"),            // later this month
            rule(day = 20, id = "salary", type = TransactionType.INCOME, amount = 2000.0, start = "2026-03"),
            rule(day = 25, id = "save", type = TransactionType.TRANSFER, amount = 100.0, start = "2026-03"),
            rule(day = 1, id = "old", amount = 50.0, start = "2026-01")              // January/February are not this month's spending
        )
        val handledKeys = handled("old|2026-01", "old|2026-02")
        // rent 800 + gym 30 + the March occurrence of the old rule 50 (its Jan/Feb ones are handled).
        assertEquals(880.0, expectedRecurringExpenses(rules, handledKeys, today, month), 0.0)
        // Once rent is added it no longer counts as still to come.
        assertEquals(80.0, expectedRecurringExpenses(rules, handledKeys + "rent|2026-03", today, month), 0.0)
    }

    @Test
    fun `next occurrence skips paused and ended rules`() {
        val today = LocalDate.of(2026, 3, 15)
        assertEquals(LocalDate.of(2026, 3, 20), nextOccurrenceDate(rule(day = 20), today))
        assertEquals(LocalDate.of(2026, 4, 10), nextOccurrenceDate(rule(day = 10), today))
        assertNull(nextOccurrenceDate(rule(day = 10, paused = true), today))
        assertNull(nextOccurrenceDate(rule(day = 10, end = "2026-03-31"), today))
    }

    @Test
    fun `a rule made from a transaction starts next month on the same day`() {
        val tx = Transaction(
            id = "t", amount = 12.0, note = "n", dateTimestamp = LocalDate.of(2026, 1, 31).atTime(12, 0).atZone(ZoneOffset.UTC).toInstant().toEpochMilli(),
            categoryId = "c1", walletId = "w1", type = TransactionType.EXPENSE, monthYear = "2026-01", concept = "Gym", subCategoryId = "s1"
        )
        val r = ruleFromTransaction(tx, ZoneOffset.UTC)
        assertEquals(31, r.dayOfMonth)
        assertEquals("2026-02", r.startMonth)
        assertEquals("Gym", r.concept)
        assertEquals("s1", r.subCategoryId)
        // Loans are not recurring types; the prefill falls back to an expense.
        assertEquals(TransactionType.EXPENSE, ruleFromTransaction(tx.copy(type = TransactionType.LOAN_GIVEN), ZoneOffset.UTC).type)
    }

    @Test
    fun `handled keys match the occurrence key format`() {
        val keys = handledKeys(listOf(RecurringOccurrence("r1", "2026-03", OccurrenceStatus.SKIPPED)))
        val occurrence = pendingOccurrences(listOf(rule(start = "2026-03")), emptySet(), LocalDate.of(2026, 3, 15)).single()
        assertTrue(occurrence.key in keys)
    }
}
