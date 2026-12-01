package com.example.myapplication.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.domain.BackupCopy
import com.example.myapplication.ui.viewmodel.BackupViewModel
import com.example.myapplication.util.screenLockGuard
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val COPY_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d yyyy, HH:mm")

private fun LocalDateTime?.orNever(): String = this?.format(COPY_DATE) ?: "never"

/**
 * Automatic backups in Settings: their state, the backup folder, "back up now" and the list of copies.
 * [onRestore] receives the content of a chosen copy, which the caller restores after confirmation.
 */
@Composable
fun BackupSection(backupViewModel: BackupViewModel, onRestore: (String) -> Unit) {
    val status by backupViewModel.backupStatus.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showCopies by remember { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) backupViewModel.useBackupFolder(uri.toString())
    }

    SettingsSection("Backups") {
        Text(
            "When you leave the app after a change, all your data is copied automatically. One copy per day is " +
                "kept for the last 5 days. Copies are not encrypted and do not include the lock or settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text("Last copy in the app: ${status.lastAppCopy.orNever()}")
        val folder = status.folderName
        if (folder == null) {
            Text(
                "No backup folder: copies are lost if the app is uninstalled or the phone is lost.",
                color = MaterialTheme.colorScheme.error
            )
        } else {
            Text("Folder \"$folder\", last copy: ${status.lastFolderCopy.orNever()}")
        }
        if (status.appFailed || status.folderFailed) {
            Text(
                if (status.folderFailed) {
                    "The last copy to the folder failed. Choose the folder again or check that it still exists."
                } else "The last backup failed.",
                color = MaterialTheme.colorScheme.error
            )
        }
        Button(
            onClick = {
                screenLockGuard.armForSystemPicker()
                folderPicker.launch(null)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (folder == null) "Choose backup folder" else "Change backup folder") }
        Text(
            "Pick or create a subfolder; Android does not allow choosing the Download folder itself.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = { backupViewModel.backUpNow() }, modifier = Modifier.fillMaxWidth()) {
            Text("Back up now")
        }
        OutlinedButton(onClick = { showCopies = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Restore a copy")
        }
        if (folder != null) {
            TextButton(onClick = { backupViewModel.stopUsingBackupFolder() }) { Text("Stop using this folder") }
        }
    }

    if (showCopies) {
        BackupCopiesDialog(
            backupViewModel = backupViewModel,
            onPick = { copy ->
                showCopies = false
                scope.launch {
                    val text = backupViewModel.readCopy(copy)
                    if (text == null) backupViewModel.postMessage("Could not read that copy.") else onRestore(text)
                }
            },
            onDismiss = { showCopies = false }
        )
    }
}

/**
 * The copies available to restore, newest first.
 *
 * @param onChooseFile when given, a button to pick any backup file instead.
 */
@Composable
fun BackupCopiesDialog(
    backupViewModel: BackupViewModel,
    onPick: (BackupCopy) -> Unit,
    onDismiss: () -> Unit,
    onChooseFile: (() -> Unit)? = null
) {
    // Null while loading.
    val copies by produceState<List<BackupCopy>?>(null) { value = backupViewModel.backupCopies() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore a copy") },
        text = {
            val loaded = copies
            when {
                loaded == null -> CircularProgressIndicator()
                loaded.isEmpty() -> Text("There are no copies on this device yet.")
                else -> LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(loaded, key = { it.source.name + it.name }) { copy ->
                        ListItem(
                            headlineContent = { Text(copy.time.format(COPY_DATE)) },
                            supportingContent = {
                                Text(
                                    listOfNotNull(copy.source.label, copy.transactions?.let { "$it transactions" })
                                        .joinToString(" · ")
                                )
                            },
                            modifier = Modifier.clickable { onPick(copy) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (onChooseFile != null) TextButton(onClick = onChooseFile) { Text("Choose a file") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
