package com.example.myapplication.data.backup

import java.io.File
import java.io.IOException

/** A place that holds backup copies: the app's private storage or a folder the user chose. Every call may throw. */
interface BackupStore {
    fun list(): List<String>
    fun write(name: String, content: String)
    fun read(name: String): String
    fun delete(name: String)
}

/** Copies as files in [dir]. A file appears under its name only once it was written completely. */
class FileBackupStore(private val dir: File) : BackupStore {

    override fun list(): List<String> =
        dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }.orEmpty().map { it.name }

    override fun write(name: String, content: String) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create $dir")
        val partial = File(dir, "$name.tmp")
        partial.writeText(content)
        if (!partial.renameTo(File(dir, name))) {
            partial.delete()
            throw IOException("Cannot save $name")
        }
    }

    override fun read(name: String): String = File(dir, name).readText()

    override fun delete(name: String) {
        val file = File(dir, name)
        if (file.exists() && !file.delete()) throw IOException("Cannot delete $name")
    }
}
