package com.example.myapplication.util

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import com.example.myapplication.data.backup.BackupStore
import com.example.myapplication.domain.BackupFolder
import com.example.myapplication.domain.KeyValueStore
import java.io.IOException

private const val KEY_URI = "folder_uri"
// Not "folder_name": older versions shared that key with the backup bookkeeping, which erased it.
private const val KEY_NAME = "folder_display_name"
private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

/** The backup folder the user picked with the system folder picker; access to it is kept across restarts. */
class DeviceBackupFolder(context: Context, private val state: KeyValueStore) : BackupFolder {
    private val resolver = context.applicationContext.contentResolver

    /** The folder's name, or null when none was chosen. A folder chosen by an older version gets its name read again. */
    override val name: String?
        get() = state.read(KEY_NAME) ?: state.read(KEY_URI)?.let { uri ->
            displayName(uri.toUri()).also { state.write(mapOf(KEY_NAME to it)) }
        }

    override fun store(): BackupStore? = state.read(KEY_URI)?.let { TreeBackupStore(resolver, it.toUri()) }

    override fun choose(uri: String) {
        val tree = uri.toUri()
        resolver.takePersistableUriPermission(tree, ACCESS)
        val previous = state.read(KEY_URI)
        state.write(mapOf(KEY_URI to uri, KEY_NAME to displayName(tree)))
        if (previous != null && previous != uri) release(previous)
    }

    override fun forget() {
        val previous = state.read(KEY_URI) ?: return
        state.write(mapOf(KEY_URI to null, KEY_NAME to null))
        release(previous)
    }

    private fun release(uri: String) {
        runCatching { resolver.releasePersistableUriPermission(uri.toUri(), ACCESS) }
    }

    private fun displayName(tree: Uri): String {
        val document = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val name = runCatching {
            resolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()
        return name ?: tree.lastPathSegment ?: "Chosen folder"
    }
}

/** [BackupStore] over a folder granted through the Storage Access Framework. */
private class TreeBackupStore(private val resolver: ContentResolver, private val tree: Uri) : BackupStore {

    private fun documents(): Map<String, Uri> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        val cursor = resolver.query(children, columns, null, null, null)
            ?: throw IOException("Cannot read the backup folder")
        return cursor.use {
            buildMap {
                while (it.moveToNext()) {
                    put(it.getString(1), DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)))
                }
            }
        }
    }

    private fun document(name: String): Uri = documents()[name] ?: throw IOException("$name is not in the folder")

    override fun list(): List<String> = documents().keys.toList()

    override fun write(name: String, content: String) {
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created = DocumentsContract.createDocument(resolver, folder, "application/json", name)
            ?: throw IOException("Cannot create $name")
        try {
            val stream = resolver.openOutputStream(created, "wt") ?: throw IOException("Cannot write $name")
            stream.use { it.write(content.toByteArray()) }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw e
        }
    }

    override fun read(name: String): String {
        val stream = resolver.openInputStream(document(name)) ?: throw IOException("Cannot read $name")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    override fun delete(name: String) {
        val uri = documents()[name] ?: return
        if (!DocumentsContract.deleteDocument(resolver, uri)) throw IOException("Cannot delete $name")
    }
}
