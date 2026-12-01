package com.example.myapplication.domain

import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.backup.BackupCodec
import com.example.myapplication.data.backup.BackupStore
import com.example.myapplication.data.backup.SafetyBackups
import com.example.myapplication.data.backup.autoBackupName
import com.example.myapplication.data.backup.autoBackupsToDelete
import com.example.myapplication.data.backup.isEmpty
import com.example.myapplication.data.backup.parseAutoBackupName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** The folder the user chose for backups, outside the app's storage. */
interface BackupFolder {
    /** Null when no folder was chosen. */
    val name: String?
    fun store(): BackupStore?

    /** Remembers the folder [uri] returned by the system picker; throws when access cannot be kept. */
    fun choose(uri: String)
    fun forget()
}

enum class BackupSource(val label: String) {
    APP("In the app"),
    FOLDER("Backup folder"),
    BEFORE_RESTORE("Saved before a restore"),
    BEFORE_ERASE("Saved before erasing")
}

/** One copy that can be restored. [transactions] is null when the file name does not say. */
data class BackupCopy(val source: BackupSource, val name: String, val time: LocalDateTime, val transactions: Int?)

data class BackupStatus(
    val folderName: String? = null,
    val lastAppCopy: LocalDateTime? = null,
    val lastFolderCopy: LocalDateTime? = null,
    val appFailed: Boolean = false,
    val folderFailed: Boolean = false
) {
    /** What the user should know, or null when backups are in order. */
    val warning: String?
        get() = when {
            folderFailed -> "The last backup to your folder failed. Check it in Settings."
            appFailed -> "The last backup failed. Check it in Settings."
            folderName == null -> "Backups stay only inside the app. Choose a backup folder in Settings."
            else -> null
        }
}

enum class BackupResult { SAVED, UNCHANGED, EMPTY, FAILED }

private const val APP = "app"
private const val FOLDER = "folder"

/**
 * Automatic copies of the whole database, in the app's storage and in the user's folder. A copy is written
 * when the data changed since the last one, read back to check it, and older ones are rotated: one per day,
 * the last five days (see [autoBackupsToDelete]). Empty data is never backed up.
 */
class AutoBackup(
    private val readBundle: suspend () -> BackupBundle,
    private val appStore: BackupStore,
    private val safetyStore: BackupStore,
    private val folder: BackupFolder,
    private val state: KeyValueStore,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val logError: (message: String, error: Throwable) -> Unit = { _, _ -> }
) {
    private val mutex = Mutex()
    private val _status = MutableStateFlow(readStatus())
    val status: StateFlow<BackupStatus> = _status.asStateFlow()

    /** @param force write a copy even when nothing changed ("Back up now"). */
    suspend fun run(force: Boolean = false): BackupResult = withContext(dispatcher) {
        mutex.withLock { backUp(force).also { _status.value = readStatus() } }
    }

    /** Starts using the folder [uri] and copies the data there at once. */
    suspend fun useFolder(uri: String): BackupResult = withContext(dispatcher) {
        mutex.withLock {
            try {
                folder.choose(uri)
            } catch (e: Exception) {
                logError("Could not use the backup folder", e)
                return@withLock BackupResult.FAILED
            }
            forgetFolderState()
            backUp(force = false).also { _status.value = readStatus() }
        }
    }

    suspend fun stopUsingFolder() = withContext(dispatcher) {
        mutex.withLock {
            folder.forget()
            forgetFolderState()
            _status.value = readStatus()
        }
    }

    /** Every copy that can be restored, newest first. A place that cannot be read is left out. */
    suspend fun copies(): List<BackupCopy> = withContext(dispatcher) {
        val automatic = listOf(BackupSource.APP, BackupSource.FOLDER).flatMap { source ->
            names(source).mapNotNull { name ->
                parseAutoBackupName(name)?.let { BackupCopy(source, name, it.time, it.transactions) }
            }
        }
        val safety = listOf(
            BackupSource.BEFORE_RESTORE to SafetyBackups.BEFORE_RESTORE,
            BackupSource.BEFORE_ERASE to SafetyBackups.BEFORE_ERASE
        ).flatMap { (source, prefix) ->
            names(source).filter { it.startsWith(prefix) }.mapNotNull { name ->
                val millis = name.removePrefix(prefix).removeSuffix(".json").toLongOrNull() ?: return@mapNotNull null
                BackupCopy(source, name, LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone), null)
            }
        }
        (automatic + safety).sortedByDescending { it.time }
    }

    /** @return the content of [copy], or null when it cannot be read. */
    suspend fun read(copy: BackupCopy): String? = withContext(dispatcher) {
        try {
            storeFor(copy.source)?.read(copy.name)
        } catch (e: Exception) {
            logError("Could not read a backup copy", e)
            null
        }
    }

    // ---- internals ------------------------------------------------------------------------------

    private suspend fun backUp(force: Boolean): BackupResult {
        val bundle: BackupBundle
        val json: String
        val fingerprint: String
        try {
            bundle = readBundle()
            if (bundle.isEmpty()) return BackupResult.EMPTY
            json = BackupCodec.toJson(bundle)
            // The export time and display currency change without the data changing.
            fingerprint = sha256(BackupCodec.toJson(bundle.copy(exportedAt = 0, currencyCode = "")))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError("Could not read the data to back up", e)
            state.write(mapOf(field(APP, "failed") to "true"))
            return BackupResult.FAILED
        }

        val results = buildList {
            add(save(APP, { appStore }, bundle, json, fingerprint, force))
            if (folder.name != null) {
                add(save(FOLDER, { checkNotNull(folder.store()) }, bundle, json, fingerprint, force))
            }
        }
        return when {
            BackupResult.FAILED in results -> BackupResult.FAILED
            BackupResult.SAVED in results -> BackupResult.SAVED
            else -> BackupResult.UNCHANGED
        }
    }

    private fun save(
        key: String,
        open: () -> BackupStore,
        bundle: BackupBundle,
        json: String,
        fingerprint: String,
        force: Boolean
    ): BackupResult = try {
        val store = open()
        val existing = store.list()
        val unchanged = state.read(field(key, "fingerprint")) == fingerprint && state.read(field(key, "file")) in existing
        if (unchanged && !force) {
            state.write(mapOf(field(key, "failed") to null))
            BackupResult.UNCHANGED
        } else {
            val time = now()
            val name = autoBackupName(time, bundle.transactions.size)
            if (name !in existing) store.write(name, json)
            checkReadsBack(store, name, bundle)
            state.write(
                mapOf(
                    field(key, "file") to name,
                    field(key, "fingerprint") to fingerprint,
                    field(key, "time") to time.toString(),
                    field(key, "failed") to null
                )
            )
            rotate(store, justWritten = name)
            BackupResult.SAVED
        }
    } catch (e: Exception) {
        logError("Backup to the $key failed", e)
        state.write(mapOf(field(key, "failed") to "true"))
        BackupResult.FAILED
    }

    /** A copy only counts once it can be read back with the same contents; a bad one is removed. */
    private fun checkReadsBack(store: BackupStore, name: String, bundle: BackupBundle) {
        val saved = BackupCodec.fromJson(store.read(name))
        if (saved == null || saved.transactions.size != bundle.transactions.size || saved.wallets.size != bundle.wallets.size) {
            runCatching { store.delete(name) }
            error("The copy $name could not be read back")
        }
    }

    /** Failing to delete an old copy does not make the new one less good, so it is only logged. */
    private fun rotate(store: BackupStore, justWritten: String) {
        try {
            autoBackupsToDelete(store.list().mapNotNull(::parseAutoBackupName))
                .filter { it.name != justWritten }
                .forEach { store.delete(it.name) }
        } catch (e: Exception) {
            logError("Could not remove old backup copies", e)
        }
    }

    private fun storeFor(source: BackupSource): BackupStore? = when (source) {
        BackupSource.APP -> appStore
        BackupSource.FOLDER -> folder.store()
        BackupSource.BEFORE_RESTORE, BackupSource.BEFORE_ERASE -> safetyStore
    }

    private fun names(source: BackupSource): List<String> = try {
        storeFor(source)?.list().orEmpty()
    } catch (e: Exception) {
        logError("Could not list backup copies", e)
        emptyList()
    }

    /**
     * Keys of this class's own bookkeeping. The `auto_` prefix keeps them apart from whatever else shares [state]
     * (the chosen folder is stored there too: a clash once made choosing a folder erase its own name).
     */
    private fun field(key: String, name: String) = "auto_${key}_$name"

    private fun forgetFolderState() = state.write(
        listOf("file", "fingerprint", "time", "failed").associate { field(FOLDER, it) to null }
    )

    private fun readStatus(): BackupStatus {
        fun time(key: String) = state.read(field(key, "time"))?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        fun failed(key: String) = state.read(field(key, "failed")) == "true"
        val folderName = folder.name
        return BackupStatus(
            folderName = folderName,
            lastAppCopy = time(APP),
            lastFolderCopy = if (folderName == null) null else time(FOLDER),
            appFailed = failed(APP),
            folderFailed = folderName != null && failed(FOLDER)
        )
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
