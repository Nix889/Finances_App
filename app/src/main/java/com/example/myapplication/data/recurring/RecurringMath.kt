package com.example.myapplication.data.recurring

import com.example.myapplication.data.model.RecurringOccurrence
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.util.round
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** A rule's occurrence in one month, with the date it falls on. */
data class DueOccurrence(val rule: RecurringRule, val month: YearMonth, val date: LocalDate) {
    val key: String get() = "${rule.id}|$month"
}

/** How many months back a never-handled occurrence is still suggested; older ones are ignored. */
const val RECURRING_LOOK_BACK_MONTHS = 12

val RECURRING_TYPES = listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)

/** The day [rule] falls on in [month]; a day past the month's end (31 in April) is clamped to its last day. */
fun occurrenceDate(rule: RecurringRule, month: YearMonth): LocalDate =
    month.atDay(rule.dayOfMonth.coerceIn(1, month.lengthOfMonth()))

/** True when [rule] produces an occurrence in [month]: not paused, started, and not past its end date. */
fun isActiveIn(rule: RecurringRule, month: YearMonth): Boolean {
    if (rule.paused) return false
    if (month < YearMonth.parse(rule.startMonth)) return false
    val end = rule.endDate?.let { LocalDate.parse(it) } ?: return true
    return !occurrenceDate(rule, month).isAfter(end)
}

/** The ids ("ruleId|yyyy-MM") of occurrences the user already added or skipped. */
fun handledKeys(occurrences: List<RecurringOccurrence>): Set<String> =
    occurrences.mapTo(HashSet()) { "${it.ruleId}|${it.monthYear}" }

private fun occurrencesIn(rule: RecurringRule, month: YearMonth, handled: Set<String>): DueOccurrence? {
    if (!isActiveIn(rule, month)) return null
    val due = DueOccurrence(rule, month, occurrenceDate(rule, month))
    return due.takeUnless { it.key in handled }
}

/** Occurrences whose date has arrived (`<= today`), not yet handled, oldest first; looks back [lookBackMonths]. */
fun pendingOccurrences(
    rules: List<RecurringRule>,
    handled: Set<String>,
    today: LocalDate,
    lookBackMonths: Int = RECURRING_LOOK_BACK_MONTHS
): List<DueOccurrence> {
    val current = YearMonth.from(today)
    val first = current.minusMonths(lookBackMonths.toLong())
    val result = mutableListOf<DueOccurrence>()
    for (rule in rules) {
        var month = maxOf(first, YearMonth.parse(rule.startMonth))
        while (month <= current) {
            occurrencesIn(rule, month, handled)?.takeIf { !it.date.isAfter(today) }?.let { result += it }
            month = month.plusMonths(1)
        }
    }
    return result.sortedWith(compareBy<DueOccurrence> { it.date }.thenBy { it.rule.concept.lowercase() }.thenBy { it.rule.id })
}

/** Occurrences of [month] that fall after [today] and are not yet handled, soonest first. */
fun upcomingOccurrences(rules: List<RecurringRule>, handled: Set<String>, today: LocalDate, month: YearMonth): List<DueOccurrence> =
    rules.mapNotNull { occurrencesIn(it, month, handled) }
        .filter { it.date.isAfter(today) }
        .sortedWith(compareBy<DueOccurrence> { it.date }.thenBy { it.rule.id })

/** The next date [rule] will fall on from [today] (inclusive), or null when it has ended or is paused. */
fun nextOccurrenceDate(rule: RecurringRule, today: LocalDate): LocalDate? {
    if (rule.paused) return null
    var month = maxOf(YearMonth.from(today), YearMonth.parse(rule.startMonth))
    repeat(RECURRING_LOOK_BACK_MONTHS * 5) {
        if (isActiveIn(rule, month)) {
            val date = occurrenceDate(rule, month)
            if (!date.isBefore(today)) return date
        } else if (rule.endDate != null && month > YearMonth.from(LocalDate.parse(rule.endDate))) {
            return null
        }
        month = month.plusMonths(1)
    }
    return null
}

/** Deterministic id, so adding the same occurrence twice replaces one transaction instead of duplicating it. */
fun recurringTransactionId(ruleId: String, month: YearMonth): String = "rec-$ruleId-$month"

/**
 * The transaction to record for [occurrence]. Dated at noon on [date] (the due date unless the user
 * changed it) so it stays inside that day in any time zone.
 */
fun plannedTransaction(
    occurrence: DueOccurrence,
    zone: ZoneId,
    amountOverride: Double? = null,
    dateOverride: LocalDate? = null,
    noteOverride: String? = null
): Transaction {
    val rule = occurrence.rule
    val date = dateOverride ?: occurrence.date
    val transfer = rule.type == TransactionType.TRANSFER
    return Transaction(
        id = recurringTransactionId(rule.id, occurrence.month),
        amount = (amountOverride ?: rule.amount).round(),
        note = noteOverride ?: rule.note,
        dateTimestamp = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        categoryId = if (transfer) "" else rule.categoryId,
        walletId = rule.walletId,
        type = rule.type,
        monthYear = YearMonth.from(date).toString(),
        concept = rule.concept,
        subCategoryId = if (transfer) null else rule.subCategoryId,
        toWalletId = if (transfer) rule.toWalletId else null
    )
}

/**
 * Expenses still to come in [month] from rules: occurrences already due but not handled plus those
 * later in the month. Income and transfers are never counted; this is the figure `safeToSpend` subtracts.
 */
fun expectedRecurringExpenses(rules: List<RecurringRule>, handled: Set<String>, today: LocalDate, month: YearMonth): Double {
    val pendingNow = pendingOccurrences(rules, handled, today, lookBackMonths = 0).filter { it.month == month }
    val later = upcomingOccurrences(rules, handled, today, month)
    return (pendingNow + later).filter { it.rule.type == TransactionType.EXPENSE }.sumOf { it.rule.amount }.round()
}

/** A rule prefilled from an existing transaction ("Make recurring"): same day every month, from the next month. */
fun ruleFromTransaction(tx: Transaction, zone: ZoneId): RecurringRule {
    val date = java.time.Instant.ofEpochMilli(tx.dateTimestamp).atZone(zone).toLocalDate()
    val type = tx.type.takeIf { it in RECURRING_TYPES } ?: TransactionType.EXPENSE
    return RecurringRule(
        type = type,
        amount = tx.amount,
        walletId = tx.walletId,
        toWalletId = tx.toWalletId.takeIf { type == TransactionType.TRANSFER },
        categoryId = if (type == TransactionType.TRANSFER) "" else tx.categoryId,
        subCategoryId = tx.subCategoryId.takeIf { type != TransactionType.TRANSFER },
        concept = tx.concept,
        note = tx.note,
        dayOfMonth = date.dayOfMonth,
        // The transaction itself already covers its own month, so suggestions start the month after.
        startMonth = YearMonth.from(date).plusMonths(1).toString()
    )
}
