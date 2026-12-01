package com.example.myapplication.data.backup

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** How many days of automatic copies are kept. */
const val AUTO_BACKUPS_KEPT = 5

/** An automatic copy, as described by its file name. */
data class AutoBackupFile(val name: String, val time: LocalDateTime, val transactions: Int)

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
private val NAME = Regex("""finance-auto-(\d{8}-\d{6})-t(\d+)\.json""")

/** The name carries the date and the number of transactions, so copies can be rotated without opening them. */
fun autoBackupName(time: LocalDateTime, transactions: Int): String =
    "finance-auto-${time.format(STAMP)}-t$transactions.json"

/** @return null for any other file, which is therefore never rotated or deleted. */
fun parseAutoBackupName(name: String): AutoBackupFile? {
    val match = NAME.matchEntire(name) ?: return null
    val time = runCatching { LocalDateTime.parse(match.groupValues[1], STAMP) }.getOrNull() ?: return null
    val transactions = match.groupValues[2].toIntOrNull() ?: return null
    return AutoBackupFile(name, time, transactions)
}

/**
 * Which copies are no longer needed: the newest copy of each of the last [keep] days stays. When every one
 * of those holds less than half the transactions of some other copy (data was lost or erased), that largest
 * copy stays too, for as long as this remains true.
 */
fun autoBackupsToDelete(files: List<AutoBackupFile>, keep: Int = AUTO_BACKUPS_KEPT): List<AutoBackupFile> {
    val newestFirst = files.sortedByDescending { it.time }
    val kept = newestFirst.distinctBy { it.time.toLocalDate() }.take(keep)
    val largest = newestFirst.maxByOrNull { it.transactions } ?: return emptyList()
    val protectLargest = kept.all { it.transactions * 2 < largest.transactions }
    return newestFirst.filter { it !in kept && !(protectLargest && it == largest) }
}
