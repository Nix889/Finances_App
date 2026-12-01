package com.example.myapplication.data.backup

import java.io.File

/**
 * Keeps the most recent safety copies of the user's data in the app's private storage. One is written right
 * before a restore replaces everything or before the user erases all data, so a mistake never destroys the
 * only copy. Each [prefix] is rotated on its own.
 */
class SafetyBackups(
    private val dir: File,
    private val keep: Int = DEFAULT_KEEP,
    private val prefix: String = BEFORE_RESTORE,
    private val now: () -> Long = System::currentTimeMillis
) {

    /** Writes [json] as a new file and removes all but the newest [keep]; throws when it cannot be written. */
    fun save(json: String): File {
        check(dir.isDirectory || dir.mkdirs()) { "Cannot create $dir" }
        val file = File(dir, "$prefix${now()}.json")
        file.writeText(json)
        check(file.length() > 0 || json.isEmpty()) { "Safety copy was not written" }
        existing().drop(keep).forEach { it.delete() }
        return file
    }

    /** Safety copies, newest first. */
    fun existing(): List<File> = dir.listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".json") }
        .orEmpty()
        .sortedByDescending { it.name.removePrefix(prefix).removeSuffix(".json").toLongOrNull() ?: 0L }

    companion object {
        const val BEFORE_RESTORE = "before-restore-"
        const val BEFORE_ERASE = "before-reset-"
        private const val DEFAULT_KEEP = 3
    }
}
