package com.example.myapplication.data.backup

import com.example.myapplication.data.balance.pruneAllToCheckpoints
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.RecurringOccurrence
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Current backup file format. Bump when the bundle changes shape; restore refuses newer files. */
const val BACKUP_FORMAT_VERSION = 7

/**
 * Every table of the database, one list per table - a complete, restorable snapshot. (The older
 * per-month `MonthlyData` JSON cannot carry savings categories, budgets across months, etc.)
 *
 * The generated adapter keeps the JSON field names in minified builds.
 */
@JsonClass(generateAdapter = true)
data class BackupBundle(
    val backupVersion: Int = BACKUP_FORMAT_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    /** Display currency at export time; informational only (amounts are never converted). */
    val currencyCode: String = "USD",
    val wallets: List<Wallet> = emptyList(),
    val walletConfigs: List<WalletMonthlyConfig> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val categories: List<Category> = emptyList(),
    val subcategories: List<Subcategory> = emptyList(),
    val persons: List<Person> = emptyList(),
    val categoryBudgets: List<CategoryBudget> = emptyList(),
    val subcategoryBudgets: List<SubcategoryBudget> = emptyList(),
    // v7: budgets live on subcategories only; categoryBudgets is always empty (older files are folded on read).
    // v6: the pre-pots savings lists (goals, savings categories and budgets, monthly targets) are gone; older
    // files that carry them still parse because unknown JSON keys are ignored.
    // v4: walletConfigs are balance checkpoints (older files hold derived month rows and are pruned on read).
    // v3: transfers carry their destination in Transaction.toWalletId (older files are normalised on read).
    // v2: saving pots model.
    val savingPots: List<SavingPot> = emptyList(),
    val savingEntries: List<SavingEntry> = emptyList(),
    // v5: recurring rules and what was done with each occurrence (older files restore with none).
    val recurringRules: List<RecurringRule> = emptyList(),
    val recurringOccurrences: List<RecurringOccurrence> = emptyList()
)

/** True when there is nothing worth keeping: restoring it would only wipe the data. */
fun BackupBundle.isEmpty(): Boolean = wallets.isEmpty() && transactions.isEmpty() && categories.isEmpty()

/** Serialisation of [BackupBundle] (JSON) and a spreadsheet-friendly CSV of its transactions. */
object BackupCodec {
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(BackupBundle::class.java).indent("  ")

    fun toJson(bundle: BackupBundle): String = adapter.toJson(bundle)

    /** @return the bundle, or null when [json] is not a backup file (e.g. a legacy single-month export). */
    fun fromJson(json: String): BackupBundle? = try {
        // Cheap structural check first so a legacy MonthlyData file is not misread as an empty backup.
        if (!json.contains("\"backupVersion\"")) null else adapter.fromJson(json)?.normalized()
    } catch (e: Exception) {
        null
    }

    private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * CSV of the transactions of [monthYear] ("yyyy-MM") or of all months when null, newest first.
     * Columns: date, time, type, amount, wallet, category, subcategory, person, concept, note, pot.
     * Transfers show the destination wallet in the category column.
     */
    fun toCsv(bundle: BackupBundle, monthYear: String?, zone: ZoneId = ZoneId.systemDefault()): String {
        val wallets = bundle.wallets.associate { it.id to it.name }
        val categories = bundle.categories.associate { it.id to it.name }
        val subcategories = bundle.subcategories.associate { it.id to it.name }
        val persons = bundle.persons.associate { it.id to it.name }
        val pots = bundle.savingPots.associate { it.id to it.name }

        val rows = bundle.transactions
            .filter { monthYear == null || it.monthYear == monthYear }
            .sortedByDescending { it.dateTimestamp }

        return buildString {
            append("date,time,type,amount,wallet,category,subcategory,person,concept,note,pot\n")
            rows.forEach { tx ->
                val moment = Instant.ofEpochMilli(tx.dateTimestamp).atZone(zone)
                val category = if (tx.type.name == "TRANSFER") wallets[tx.toWalletId].orEmpty() else categories[tx.categoryId].orEmpty()
                val fields = listOf(
                    csvEscape(moment.format(dateFormat)),
                    csvEscape(moment.format(timeFormat)),
                    csvEscape(tx.type.name),
                    csvAmount(tx.amount),
                    csvEscape(wallets[tx.walletId].orEmpty()),
                    csvEscape(category),
                    csvEscape(subcategories[tx.subCategoryId].orEmpty()),
                    csvEscape(persons[tx.personId].orEmpty()),
                    csvEscape(tx.concept),
                    csvEscape(tx.note),
                    csvEscape(pots[tx.savingPotId].orEmpty())
                )
                append(fields.joinToString(","))
                append('\n')
            }
        }
    }

    /** A plain decimal ("10000000", "-3.5"): no exponent, and no formula guard, so spreadsheets read it as a number. */
    internal fun csvAmount(amount: Double): String = java.math.BigDecimal.valueOf(amount).toPlainString()

    /** RFC 4180 quoting; values starting with = + - @ get a leading apostrophe (spreadsheet formula injection). */
    internal fun csvEscape(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in "=+-@") "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else safe
    }
}

/**
 * Brings a bundle written by an older app version into the current shape: transfers get their
 * `toWalletId` ([normalizeLegacyTransfer]) and, before format v4, the derived month rows in
 * `walletConfigs` are reduced to real balance checkpoints without changing any balance
 * ([pruneAllToCheckpoints]); before format v7 category budgets move to the "General" subcategory
 * ([withCategoryBudgetsFolded]). Safe to apply more than once.
 */
fun BackupBundle.normalized(zone: ZoneId = ZoneId.systemDefault()): BackupBundle {
    val txs = transactions.map { it.normalizeLegacyTransfer() }
    val checkpoints = if (backupVersion < 4) pruneAllToCheckpoints(wallets, walletConfigs, txs, zone) else walletConfigs
    val normalized = copy(transactions = txs, walletConfigs = checkpoints)
    return if (backupVersion < 7) normalized.withCategoryBudgetsFolded() else normalized
}
