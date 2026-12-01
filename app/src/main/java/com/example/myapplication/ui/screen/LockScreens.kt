package com.example.myapplication.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.domain.LockManager
import com.example.myapplication.domain.LockSecret
import com.example.myapplication.domain.MIN_PASSWORD_LENGTH
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Settings actions that go through their own full-screen security flow. */
enum class SecurityAction { CHANGE_PATTERN, CHANGE_PASSWORD, ENABLE_LOCK, DISABLE_LOCK, ERASE_DATA }

private const val ERASE_WORD = "ERASE"

/** Seconds left of the wait on [secret], counting down; re-read whenever [attempts] changes. */
@Composable
private fun lockoutSeconds(manager: LockManager, secret: LockSecret, attempts: Int): Int {
    fun read() = ((manager.lockoutRemainingMillis(secret) + 999) / 1000).toInt()
    var seconds by remember(secret, attempts) { mutableIntStateOf(read()) }
    LaunchedEffect(secret, attempts) {
        while (seconds > 0) {
            delay(500)
            seconds = read()
        }
    }
    return seconds
}

/** The screen shown while the app is locked, including recovery with the password. */
@Composable
fun LockScreen(
    manager: LockManager,
    biometricAllowed: Boolean,
    onRequestBiometric: () -> Unit,
    onUnlocked: () -> Unit
) {
    var recovering by rememberSaveable { mutableStateOf(false) }
    var passwordAccepted by rememberSaveable { mutableStateOf(false) }
    val patternRequired = remember { manager.patternRequired() }

    when {
        passwordAccepted -> {
            BackHandler { passwordAccepted = false; recovering = false }
            NewPatternScreen(title = "Draw your new pattern") { pattern ->
                manager.setPattern(pattern)
                onUnlocked()
            }
        }
        recovering -> RecoveryPasswordScreen(
            manager = manager,
            onVerified = { passwordAccepted = true },
            onCancel = { recovering = false }
        )
        else -> CurrentPatternScreen(manager, title = "Enter pattern to unlock", onVerified = onUnlocked) { waiting ->
            if (biometricAllowed && !waiting) {
                if (patternRequired) {
                    Text(
                        "Draw your pattern this time; it is asked every 3 days so you don't forget it.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                } else {
                    OutlinedButton(onClick = onRequestBiometric) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Use biometrics instead")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            TextButton(onClick = { recovering = true }) { Text("Forgot pattern?") }
        }
    }
}

/** Asks for the stored pattern, applying the wait after wrong attempts. [footer] gets whether a wait is running. */
@Composable
private fun CurrentPatternScreen(
    manager: LockManager,
    title: String,
    onVerified: () -> Unit,
    footer: @Composable ColumnScope.(waiting: Boolean) -> Unit
) {
    var attempts by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableStateOf(false) }
    val seconds = lockoutSeconds(manager, LockSecret.PATTERN, attempts)

    PatternScreen(
        title = title,
        submitLabel = "Unlock",
        enabled = seconds == 0,
        errorMessage = when {
            seconds > 0 -> "Too many attempts. Try again in ${seconds}s"
            wrong -> "Wrong pattern, try again"
            else -> null
        },
        onSubmit = { pattern ->
            if (manager.verifyPattern(pattern)) {
                onVerified()
            } else {
                wrong = true
                attempts++
            }
        },
        footer = { footer(seconds > 0) }
    )
}

/** Draws a new pattern twice; [onConfirmed] is called only when both match. */
@Composable
fun NewPatternScreen(title: String, onConfirmed: (String) -> Unit) {
    // Deliberately not saved across process death: the secret should not be written to saved state.
    var first by remember { mutableStateOf<String?>(null) }
    var mismatch by remember { mutableStateOf(false) }

    PatternScreen(
        title = if (first == null) title else "Draw it again to confirm",
        submitLabel = if (first == null) "Continue" else "Set pattern",
        errorMessage = if (mismatch) "The patterns don't match. Start again." else null,
        onSubmit = { pattern ->
            when (first) {
                null -> {
                    mismatch = false
                    first = pattern
                }
                pattern -> onConfirmed(pattern)
                else -> {
                    mismatch = true
                    first = null
                }
            }
        },
        footer = {
            if (first == null) {
                Text("Minimum 4 dots", style = MaterialTheme.typography.bodySmall)
            } else {
                TextButton(onClick = { first = null }) { Text("Start over") }
            }
        }
    )
}

@Composable
private fun SecurityForm(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        content()
    }
}

@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String, enabled: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Creates the recovery password (typed twice). */
@Composable
fun CreatePasswordScreen(onCreated: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val longEnough = password.length >= MIN_PASSWORD_LENGTH
    val matches = password == confirmation

    SecurityForm("Create a recovery password") {
        Text(
            "It lets you set a new pattern if you forget yours, without losing any data. " +
                "Keep it somewhere safe: the app cannot show it to you.",
            textAlign = TextAlign.Center
        )
        PasswordField(password, { password = it }, "Password (at least $MIN_PASSWORD_LENGTH characters)")
        PasswordField(confirmation, { confirmation = it }, "Repeat password")
        if (confirmation.isNotEmpty() && !matches) {
            Text("The passwords don't match", color = MaterialTheme.colorScheme.error)
        }
        Button(onClick = { onCreated(password) }, enabled = longEnough && matches, modifier = Modifier.fillMaxWidth()) {
            Text("Save password")
        }
    }
}

/** Asks for the recovery password. It has its own wait after wrong attempts and works during a pattern wait. */
@Composable
private fun RecoveryPasswordScreen(manager: LockManager, onVerified: () -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    val hasPassword = remember { manager.status().hasPassword }
    var password by remember { mutableStateOf("") }
    var attempts by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableStateOf(false) }
    val seconds = lockoutSeconds(manager, LockSecret.PASSWORD, attempts)

    SecurityForm("Recovery password") {
        if (!hasPassword) {
            Text(
                "No recovery password has been created yet; you can create one after unlocking. " +
                    "As a last resort, clearing this app's storage in Android settings erases everything on this phone.",
                textAlign = TextAlign.Center
            )
        } else {
            PasswordField(password, { password = it; wrong = false }, "Password", enabled = seconds == 0)
            if (seconds > 0) {
                Text("Too many attempts. Try again in ${seconds}s", color = MaterialTheme.colorScheme.error)
            } else if (wrong) {
                Text("Wrong password", color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    if (manager.verifyRecoveryPassword(password)) {
                        onVerified()
                    } else {
                        wrong = true
                        password = ""
                        attempts++
                    }
                },
                enabled = seconds == 0 && password.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Continue") }
        }
        TextButton(onClick = onCancel) { Text("Back") }
    }
}

/**
 * Runs one [SecurityAction] from Settings. While the lock is on, the user first proves who they are with
 * the pattern or the recovery password.
 *
 * @param onErase saves a safety copy and erases everything; returns false (nothing erased) if it cannot.
 */
@Composable
fun SecurityFlowScreen(
    action: SecurityAction,
    manager: LockManager,
    onErase: suspend () -> Boolean,
    onFinished: () -> Unit
) {
    BackHandler(onBack = onFinished)
    val needsVerification = remember(action) { action != SecurityAction.ENABLE_LOCK && manager.status().enabled }
    var verified by rememberSaveable(action) { mutableStateOf(false) }
    var usingPassword by rememberSaveable(action) { mutableStateOf(false) }
    var newPatternSet by rememberSaveable(action) { mutableStateOf(false) }

    if (needsVerification && !verified) {
        if (usingPassword) {
            RecoveryPasswordScreen(manager, onVerified = { verified = true }, onCancel = { usingPassword = false })
        } else {
            CurrentPatternScreen(manager, title = "Enter your current pattern", onVerified = { verified = true }) {
                TextButton(onClick = { usingPassword = true }) { Text("Use recovery password instead") }
                TextButton(onClick = onFinished) { Text("Cancel") }
            }
        }
        return
    }

    when (action) {
        SecurityAction.CHANGE_PATTERN -> NewPatternScreen("Draw your new pattern") {
            manager.setPattern(it)
            onFinished()
        }
        SecurityAction.CHANGE_PASSWORD -> CreatePasswordScreen {
            manager.setRecoveryPassword(it)
            onFinished()
        }
        SecurityAction.ENABLE_LOCK -> if (!newPatternSet) {
            NewPatternScreen("Set your pattern") {
                manager.setPattern(it)
                newPatternSet = true
            }
        } else {
            CreatePasswordScreen {
                manager.setRecoveryPassword(it)
                manager.enableLock()
                onFinished()
            }
        }
        SecurityAction.DISABLE_LOCK -> LaunchedEffect(Unit) {
            manager.disableLock()
            onFinished()
        }
        SecurityAction.ERASE_DATA -> EraseDataScreen(onErase = onErase, onCancel = onFinished)
    }
}

@Composable
private fun EraseDataScreen(onErase: suspend () -> Boolean, onCancel: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    SecurityForm("Erase all data") {
        Text(
            "This permanently erases every wallet, transaction, budget and your lock on this device. " +
                "A safety copy is saved in the app's private storage first, but it is lost if you uninstall " +
                "the app or clear its storage. Export a backup from Settings if you want to keep your data.",
            textAlign = TextAlign.Center
        )
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            label = { Text("Type $ERASE_WORD to confirm") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (failed) {
            Text("Could not save a safety copy, so nothing was erased.", color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                busy = true
                failed = false
                scope.launch {
                    if (!onErase()) {
                        failed = true
                        busy = false
                    }
                }
            },
            enabled = !busy && typed.trim() == ERASE_WORD,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Erase everything") }
        TextButton(onClick = onCancel, enabled = !busy) { Text("Cancel") }
    }
}
