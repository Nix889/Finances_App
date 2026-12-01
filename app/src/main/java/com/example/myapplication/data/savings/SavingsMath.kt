package com.example.myapplication.data.savings

import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.PotRuleType
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.util.round

/**
 * Pure savings rules (no Android, no database) so they can be unit tested.
 *
 * Model: a savings wallet's balance is split into **reserved** (the sum of its pots) and
 * **unreserved** (everything else, which is spendable). A pot's balance is the sum of its entries.
 */

fun potBalance(potId: String, entries: List<SavingEntry>): Double =
    entries.filter { it.potId == potId }.sumOf { it.amount }.round()

/** potId -> balance, for every pot (pots without entries are 0). */
fun potBalances(pots: List<SavingPot>, entries: List<SavingEntry>): Map<String, Double> {
    val sums = entries.groupBy { it.potId }.mapValues { (_, list) -> list.sumOf { it.amount }.round() }
    return pots.associate { it.id to (sums[it.id] ?: 0.0) }
}

/** Sum of the balances of the active pots that live in [walletId]. */
fun walletReserved(walletId: String, pots: List<SavingPot>, balances: Map<String, Double>): Double =
    pots.filter { it.walletId == walletId && !it.archived }
        .sumOf { balances[it.id] ?: 0.0 }
        .round()

/** What can be spent from a savings wallet without touching its pots (never negative). */
fun unreserved(walletBalance: Double, reserved: Double): Double = maxOf(0.0, (walletBalance - reserved).round())

/** True when the pots claim more money than the wallet holds (allocations are not auto-funded). */
fun isOverReserved(walletBalance: Double, reserved: Double): Boolean = reserved > walletBalance + 0.004

/** A goal pot is reached once its balance covers its target; open pots never are. */
fun isReached(pot: SavingPot, balance: Double): Boolean =
    pot.kind == PotKind.GOAL && pot.targetAmount != null && pot.targetAmount > 0.0 && balance + 0.004 >= pot.targetAmount

sealed interface OutflowGuard {
    /** The money leaving does not touch the pots. */
    data object Safe : OutflowGuard

    /** [dip] is how much of the outflow would eat into reserved (pot) money. */
    data class DipsIntoPots(val dip: Double) : OutflowGuard
}

/**
 * Checks money leaving a savings wallet. [reserved] is the wallet's pots total *before* this
 * outflow; the outflow is safe as long as the remaining balance still covers it.
 */
fun outflowGuard(walletBalance: Double, reserved: Double, amount: Double): OutflowGuard {
    if (amount <= 0.0 || reserved <= 0.0) return OutflowGuard.Safe
    val dip = (reserved - (walletBalance - amount)).round()
    return if (dip > 0.004) OutflowGuard.DipsIntoPots(minOf(dip, amount)) else OutflowGuard.Safe
}

/**
 * Splits [amount] across [pots] in proportion to their current [balances]; if all are empty it is
 * split evenly. The last pot absorbs the rounding remainder so the parts always add up to [amount].
 */
fun proportionalSplit(amount: Double, pots: List<SavingPot>, balances: Map<String, Double>): Map<String, Double> {
    if (pots.isEmpty() || amount <= 0.0) return emptyMap()
    val weights = pots.map { maxOf(0.0, balances[it.id] ?: 0.0) }
    val total = weights.sum()
    val shares = pots.indices.map { i -> if (total > 0.0) weights[i] / total else 1.0 / pots.size }
    val result = LinkedHashMap<String, Double>()
    var assigned = 0.0
    pots.forEachIndexed { i, pot ->
        val part = if (i == pots.lastIndex) (amount - assigned).round() else (amount * shares[i]).round()
        assigned += part
        result[pot.id] = part
    }
    return result
}

/** A suggested contribution to one pot, with the rule that produced it. */
data class PotSuggestion(val pot: SavingPot, val suggested: Double, val alreadyApplied: Double) {
    val remaining: Double get() = maxOf(0.0, (suggested - alreadyApplied).round())
}

/**
 * Suggestions for the month [monthYear]. Only active, non-reached pots with a rule get one.
 * - INCOME_PERCENT applies only when [incomeAmount] is given (right after recording an income).
 * - LEFTOVER_PERCENT is a share of [availableToSave].
 * - MONTHLY_FIXED is the fixed amount.
 * What was already applied this month (entries with source SUGGESTION in [monthYear]) is
 * subtracted for the monthly rules so a suggestion is never offered twice.
 */
fun suggestions(
    pots: List<SavingPot>,
    balances: Map<String, Double>,
    entries: List<SavingEntry>,
    monthYear: String,
    availableToSave: Double,
    incomeAmount: Double? = null
): List<PotSuggestion> = pots
    .filter { !it.archived && it.ruleType != PotRuleType.NONE && it.ruleValue > 0.0 && !isReached(it, balances[it.id] ?: 0.0) }
    .mapNotNull { pot ->
        val applied = entries
            .filter { it.potId == pot.id && it.source == EntrySource.SUGGESTION && it.monthYear == monthYear }
            .sumOf { it.amount }.round()
        when (pot.ruleType) {
            PotRuleType.INCOME_PERCENT ->
                incomeAmount?.takeIf { it > 0.0 }?.let { PotSuggestion(pot, (it * pot.ruleValue / 100.0).round(), 0.0) }
            PotRuleType.LEFTOVER_PERCENT ->
                if (incomeAmount != null) null
                else PotSuggestion(pot, (maxOf(0.0, availableToSave) * pot.ruleValue / 100.0).round(), applied)
            PotRuleType.MONTHLY_FIXED ->
                if (incomeAmount != null) null else PotSuggestion(pot, pot.ruleValue.round(), applied)
            PotRuleType.NONE -> null
        }
    }
    .filter { it.remaining > 0.0 }

/** Sum of the fixed monthly amounts of active pots: the "Planned savings this month" figure. */
fun plannedSavings(pots: List<SavingPot>): Double =
    pots.filter { !it.archived && it.ruleType == PotRuleType.MONTHLY_FIXED }.sumOf { it.ruleValue }.round()

/**
 * Money that could still be put aside this month: spendable balance minus the part of the expense
 * budget not yet spent. Purely a suggestion - it is never stored.
 */
fun availableToSave(spendableBalance: Double, expenseBudget: Double, expensesThisMonth: Double): Double {
    val remainingBudget = maxOf(0.0, expenseBudget - expensesThisMonth)
    return maxOf(0.0, (spendableBalance - remainingBudget).round())
}

// ---------------------------------------------------------------------------------------------
// Linking transactions to pots
// ---------------------------------------------------------------------------------------------

/** Marks a transaction whose deposit is divided across all pots of the wallet ("Split across pots"). */
const val SPLIT_ACROSS_POTS = "__split__"

enum class PotLinkMode {
    /** The transaction does not interact with savings pots. */
    NONE,
    /** Money enters a savings wallet; the user can reserve it for a pot (or split it). */
    DEPOSIT,
    /** Money leaves a savings wallet; if it eats into reserved money the user picks the pot it comes from. */
    WITHDRAW
}

/**
 * Which pot interaction a transaction has, from the type and whether its source / destination
 * wallets are savings wallets. For transfers [sourceIsSavings] is the source wallet and
 * [destIsSavings] the destination; for every other type only the transaction's own wallet
 * ([sourceIsSavings]) matters. A transfer between two savings wallets is handled on the Savings
 * screen instead (Reserve / Release), so it has no link.
 */
fun potLinkMode(
    type: TransactionType,
    sourceIsSavings: Boolean,
    destIsSavings: Boolean
): PotLinkMode = when (type) {
    TransactionType.INCOME,
    TransactionType.ADJUSTMENT ->
        if (sourceIsSavings) PotLinkMode.DEPOSIT else PotLinkMode.NONE
    TransactionType.EXPENSE,
    TransactionType.LOAN_GIVEN ->
        if (sourceIsSavings) PotLinkMode.WITHDRAW else PotLinkMode.NONE
    // Money someone pays back (or lends) arrives like income, so it can be reserved for a pot.
    TransactionType.LOAN_TAKEN -> if (sourceIsSavings) PotLinkMode.DEPOSIT else PotLinkMode.NONE
    TransactionType.TRANSFER -> when {
        destIsSavings && !sourceIsSavings -> PotLinkMode.DEPOSIT
        sourceIsSavings && !destIsSavings -> PotLinkMode.WITHDRAW
        else -> PotLinkMode.NONE
    }
}

/** One change to a pot's balance caused by a transaction. */
data class PotEntryPlan(val potId: String, val amount: Double, val source: EntrySource)

/**
 * Entries a transaction should produce.
 *
 * @param pots active pots of the savings wallet involved
 * @param balances current pot balances **excluding** entries this transaction already produced
 *        (when editing) so the plan is computed as if the transaction were new
 * @param walletBalanceBefore / [reservedBefore] the savings wallet's balance and reserved amount
 *        before this transaction (again excluding its own earlier effects)
 * @param selected a pot id, [SPLIT_ACROSS_POTS], or null for "no pot"
 */
fun planPotEntries(
    mode: PotLinkMode,
    type: TransactionType,
    amount: Double,
    selected: String?,
    pots: List<SavingPot>,
    balances: Map<String, Double>,
    walletBalanceBefore: Double,
    reservedBefore: Double
): List<PotEntryPlan> {
    if (amount <= 0.0 || selected == null) return emptyList()
    val active = pots.filter { !it.archived }
    return when (mode) {
        PotLinkMode.NONE -> emptyList()
        PotLinkMode.DEPOSIT -> {
            val source = if (type == TransactionType.TRANSFER) EntrySource.ALLOCATION else EntrySource.GAIN
            if (selected == SPLIT_ACROSS_POTS) {
                proportionalSplit(amount, active, balances).filterValues { it > 0.0 }.map { (id, part) -> PotEntryPlan(id, part, source) }
            } else if (active.any { it.id == selected }) {
                listOf(PotEntryPlan(selected, amount.round(), source))
            } else emptyList()
        }
        PotLinkMode.WITHDRAW -> {
            if (selected == SPLIT_ACROSS_POTS || active.none { it.id == selected }) return emptyList()
            val guard = outflowGuard(walletBalanceBefore, reservedBefore, amount)
            if (guard is OutflowGuard.DipsIntoPots) {
                val take = minOf(guard.dip, maxOf(0.0, balances[selected] ?: 0.0)).round()
                if (take > 0.0) listOf(PotEntryPlan(selected, -take, EntrySource.WITHDRAWAL)) else emptyList()
            } else emptyList()
        }
    }
}

/**
 * Money that can be spent: normal wallets in full, savings wallets only for the part their pots
 * do not reserve.
 */
fun spendableTotal(data: com.example.myapplication.data.model.MonthlyData, reservedByWallet: Map<String, Double>): Double =
    data.wallets.sumOf { w ->
        val balance = data.getWalletBalance(w.id)
        if (w.isSavings) unreserved(balance, reservedByWallet[w.id] ?: 0.0) else balance
    }.round()

/** Expenses recorded in the month (transfers, loans and income excluded). */
fun expensesThisMonth(data: com.example.myapplication.data.model.MonthlyData): Double =
    data.transactions.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }.round()
