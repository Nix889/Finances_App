package com.example.myapplication.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.myapplication.ui.viewmodel.BackupViewModel
import com.example.myapplication.util.screenLockGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Returns a function that asks for a destination with the system file picker and writes a full
 * JSON backup there. [onResult] receives whether the file was written (also reported through the
 * app-wide snackbar).
 */
@Composable
fun rememberBackupExporter(
    backupViewModel: BackupViewModel,
    currencyCode: String,
    onResult: (Boolean) -> Unit = {}
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) {
            onResult(false)
        } else scope.launch {
            val ok = runCatching {
                val json = backupViewModel.createBackupJson(currencyCode)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
                }
            }.isSuccess
            backupViewModel.postMessage(if (ok) "Backup saved." else "Could not save the backup.")
            onResult(ok)
        }
    }
    return {
        screenLockGuard.armForSystemPicker()
        launcher.launch("finance-backup-${LocalDate.now().format(DateTimeFormatter.ISO_DATE)}.json")
    }
}
