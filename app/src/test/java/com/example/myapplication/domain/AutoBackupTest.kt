package com.example.myapplication.domain

import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.backup.BackupCodec
import com.example.myapplication.data.backup.BackupStore
import com.example.myapplication.data.backup.FileBackupStore
import com.example.myapplication.data.backup.SafetyBackups
import com.example.myapplication.data.backup.autoBackupName
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneOffset

private class MapBackupStore : BackupStore {
    val files = linkedMapOf<String, String>()
    var broken = false
    var truncates = false

    private fun check() {
        if (broken) throw IOException("unavailable")
    }

    override fun list(): List<String> {
        check()
        return files.keys.toList()
    }

    override fun write(name: String, content: String) {
        check()
        files[name] = if (truncates) content.take(20) else content
    }

    override fun read(name: String): String {
        check()
        return files.getValue(name)
    }

    override fun delete(name: String) {
        check()
        files.remove(name)
    }
}

private class FakeFolder : BackupFolder {
    val files = MapBackupStore()
    override var name: String? = null
    override fun store(): BackupStore? = if (name == null) null else files
    override fun choose(uri: String) {
        name = uri
    }

    override fun forget() {
        name = null
    }
}

/** Keeps its name in the same store as the backup bookkeeping, the way the real folder does. */
private class StateBackedFolder(private val state: KeyValueStore, val files: MapBackupStore) : BackupFolder {
    override val name: String? get() = state.read("folder_display_name")
    override fun store(): BackupStore? = if (name == null) null else files
    override fun choose(uri: String) = state.write(mapOf("folder_uri" to uri, "folder_display_name" to "My folder"))
    override fun forget() = state.write(mapOf("folder_uri" to null, "folder_display_name" to null))
}

class AutoBackupTest {

    @get:Rule
    val temp = TemporaryFolder()

    private var clock = LocalDateTime.of(2026, 3, 1, 10, 0)
    private var data = bundle(3)
    private val app = MapBackupStore()
    private val safety = MapBackupStore()
    private val folder = FakeFolder()
    private val state = MapStore()

    private fun bundle(transactions: Int) = BackupBundle(
        // Changes on every read, like the real one; it must not count as a change in the data.
        exportedAt = System.nanoTime(),
        transactions = (1..transactions).map {
            Transaction(
                id = "t$it", amount = 1.0, note = "", dateTimestamp = 0, categoryId = "c", walletId = "w",
                type = TransactionType.EXPENSE, monthYear = "2026-03"
            )
        }
    )

    private fun TestScope.backups() = AutoBackup(
        readBundle = { data.copy(exportedAt = System.nanoTime()) },
        appStore = app,
        safetyStore = safety,
        folder = folder,
        state = state,
        dispatcher = StandardTestDispatcher(testScheduler),
        now = { clock },
        zone = ZoneOffset.UTC
    )

    @Test
    fun `a copy holds all the data and is not repeated without changes`() = runTest {
        val backups = backups()
        assertEquals(BackupResult.SAVED, backups.run())
        clock = clock.plusDays(1)
        assertEquals(BackupResult.UNCHANGED, backups.run())
        assertEquals(1, app.files.size)
        assertEquals(3, BackupCodec.fromJson(app.files.values.single())!!.transactions.size)
    }

    @Test
    fun `later changes replace the copy of the same day`() = runTest {
        val backups = backups()
        backups.run()
        clock = clock.plusHours(2)
        data = bundle(4)
        assertEquals(BackupResult.SAVED, backups.run())
        assertEquals(listOf(autoBackupName(clock, 4)), app.files.keys.toList())
    }

    @Test
    fun `back up now writes even without changes`() = runTest {
        val backups = backups()
        backups.run()
        clock = clock.plusDays(1)
        assertEquals(BackupResult.SAVED, backups.run(force = true))
        assertEquals(2, app.files.size)
    }

    @Test
    fun `only the last five days are kept`() = runTest {
        val backups = backups()
        repeat(8) {
            data = bundle(10 + it)
            backups.run()
            clock = clock.plusDays(1)
        }
        assertEquals(5, app.files.size)
        assertTrue(app.files.keys.first().endsWith("-t13.json"))
    }

    @Test
    fun `a full copy survives when most of the data disappears`() = runTest {
        val backups = backups()
        data = bundle(100)
        backups.run()
        val full = app.files.keys.single()
        repeat(8) {
            clock = clock.plusDays(1)
            data = bundle(1 + it)
            backups.run()
        }
        assertTrue(full in app.files.keys)
        assertEquals(6, app.files.size)
    }

    @Test
    fun `empty data is never backed up`() = runTest {
        data = BackupBundle()
        assertEquals(BackupResult.EMPTY, backups().run(force = true))
        assertTrue(app.files.isEmpty())
    }

    @Test
    fun `a copy that cannot be read back is removed and reported`() = runTest {
        app.truncates = true
        val backups = backups()
        assertEquals(BackupResult.FAILED, backups.run())
        assertTrue(app.files.isEmpty())
        assertTrue(backups.status.value.appFailed)
        app.truncates = false
        assertEquals(BackupResult.SAVED, backups.run())
        assertEquals(false, backups.status.value.appFailed)
    }

    @Test
    fun `choosing a folder copies there at once`() = runTest {
        val backups = backups()
        backups.run()
        assertNotNull(backups.status.value.warning)
        clock = clock.plusMinutes(1)
        assertEquals(BackupResult.SAVED, backups.useFolder("my-folder"))
        assertEquals(1, folder.files.files.size)
        assertNull(backups.status.value.warning)
    }

    @Test
    fun `choosing a folder keeps it chosen, copies there and clears the warning, also after a restart`() = runTest {
        val shared = MapStore()
        val files = MapBackupStore()
        fun backups() = AutoBackup(
            readBundle = { data.copy(exportedAt = System.nanoTime()) },
            appStore = app,
            safetyStore = safety,
            folder = StateBackedFolder(shared, files),
            state = shared,
            dispatcher = StandardTestDispatcher(testScheduler),
            now = { clock },
            zone = ZoneOffset.UTC
        )
        val first = backups()
        assertNotNull(first.status.value.warning)

        assertEquals(BackupResult.SAVED, first.useFolder("tree"))

        assertEquals("My folder", first.status.value.folderName)
        assertNull(first.status.value.warning)
        assertEquals(1, files.files.size)
        // Its bookkeeping stays in its own namespace, so it can never overwrite what the folder keeps in the same store.
        assertTrue(shared.values.keys.all { it.startsWith("auto_") || it == "folder_uri" || it == "folder_display_name" })
        // The next launch builds everything again from what was stored.
        assertNull(backups().status.value.warning)
        assertEquals(BackupResult.UNCHANGED, backups().run())
    }

    @Test
    fun `an unavailable folder is reported, keeps the app copy and is retried`() = runTest {
        folder.name = "my-folder"
        folder.files.broken = true
        val backups = backups()
        assertEquals(BackupResult.FAILED, backups.run())
        assertEquals(1, app.files.size)
        assertTrue(backups.status.value.folderFailed)
        folder.files.broken = false
        assertEquals(BackupResult.SAVED, backups.run())
        assertEquals(1, folder.files.files.size)
        assertEquals(false, backups.status.value.folderFailed)
    }

    @Test
    fun `a copy deleted from the folder is written again`() = runTest {
        folder.name = "my-folder"
        val backups = backups()
        backups.run()
        folder.files.files.clear()
        clock = clock.plusMinutes(1)
        assertEquals(BackupResult.SAVED, backups.run())
        assertEquals(1, folder.files.files.size)
    }

    @Test
    fun `files that are not automatic copies are never deleted`() = runTest {
        folder.name = "my-folder"
        folder.files.files["finance-backup-2020-01-01.json"] = "mine"
        val backups = backups()
        repeat(8) {
            data = bundle(10 + it)
            backups.run()
            clock = clock.plusDays(1)
        }
        assertEquals("mine", folder.files.files["finance-backup-2020-01-01.json"])
    }

    @Test
    fun `all copies are listed newest first and can be read`() = runTest {
        folder.name = "my-folder"
        safety.files["${SafetyBackups.BEFORE_RESTORE}0.json"] = "old"
        val backups = backups()
        backups.run()
        val copies = backups.copies()
        assertEquals(
            listOf(BackupSource.APP, BackupSource.FOLDER, BackupSource.BEFORE_RESTORE),
            copies.map { it.source }
        )
        assertEquals("old", backups.read(copies.last()))
    }

    @Test
    fun `the file store writes whole files and lists only copies`() {
        val store = FileBackupStore(temp.root.resolve("backups"))
        assertTrue(store.list().isEmpty())
        store.write("a.json", "content")
        assertEquals(listOf("a.json"), store.list())
        assertEquals("content", store.read("a.json"))
        store.delete("a.json")
        assertTrue(store.list().isEmpty())
    }
}
