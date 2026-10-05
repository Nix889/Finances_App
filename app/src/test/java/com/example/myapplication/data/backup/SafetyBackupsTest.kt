package com.example.myapplication.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SafetyBackupsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private var clock = 1_000L

    private fun backups(keep: Int = 3) = SafetyBackups(folder.root.resolve("safety"), keep) { clock++ }

    @Test
    fun `a copy is written with the given content`() {
        val file = backups().save("{\"a\":1}")
        assertEquals("{\"a\":1}", file.readText())
    }

    @Test
    fun `only the newest copies are kept`() {
        val b = backups(keep = 3)
        repeat(5) { b.save("copy $it") }
        val kept = b.existing()
        assertEquals(3, kept.size)
        assertEquals(listOf("copy 4", "copy 3", "copy 2"), kept.map { it.readText() })
    }

    @Test
    fun `files that are not safety copies are left alone`() {
        val dir = folder.root.resolve("safety").apply { mkdirs() }
        val other = dir.resolve("notes.txt").apply { writeText("keep me") }
        val b = backups(keep = 1)
        repeat(3) { b.save("x$it") }
        assertTrue(other.exists())
        assertEquals(1, b.existing().size)
    }
}
