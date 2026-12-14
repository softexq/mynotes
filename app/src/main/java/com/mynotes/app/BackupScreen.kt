package com.mynotes.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MIN_PASSWORD = 8

/** Which question is on screen. */
private sealed interface Ask {
    data object ChooseLock : Ask
    data object Samsung : Ask
    data object NewPassword : Ask
    data class NewKey(val key: String) : Ask
    data class Unlock(val uri: Uri, val lock: Lock, val problem: String? = null) : Ask
    data class Working(val what: String) : Ask
    data class Done(val message: String) : Ask
}

/** The system's file picker, opened in the backup folder where the phone allows it. */
private class PickBackup : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$BACKUP_FOLDER"),
        )
}

@Composable
fun BackupScreen(store: Store, close: () -> Unit) {
    val context = LocalContext.current
    val coroutines = rememberCoroutineScope()
    var ask by remember { mutableStateOf<Ask?>(null) }

    fun export(lock: Lock, secret: String) {
        ask = Ask.Working("Encrypting…")
        val contents = store.contents()
        coroutines.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { exportBackup(context.applicationContext, contents, lock, secret) }
            }
            ask = Ask.Done(
                result.fold(
                    { "Saved as $it in $BACKUP_FOLDER.\n\n${contents.notes.size} notes and ${contents.folders.size} folders." },
                    { backupProblem(it, lock) },
                )
            )
        }
    }

    fun import(uri: Uri, lock: Lock, secret: String) {
        ask = Ask.Working("Opening the backup…")
        val staging = File(context.cacheDir, "import")
        coroutines.launch {
            val opened = withContext(Dispatchers.IO) {
                runCatching { readBackup(context.applicationContext, uri, secret, staging) }
            }
            ask = opened.fold(
                {
                    val done = runCatching { store.merge(it.notes, it.folders, it.ink, it.pdfs) }
                    Ask.Done(
                        done.fold(
                            { added ->
                                "Backup imported.\n\nNotes added: ${added.notes}\nBrought back from the Recycle bin: " +
                                    "${added.restored}\nFolders added: ${added.folders}"
                            },
                            { error -> backupProblem(error, lock) },
                        )
                    )
                },
                { Ask.Unlock(uri, lock, backupProblem(it, lock)) },
            )
            withContext(Dispatchers.IO) { staging.deleteRecursively() }
        }
    }

    val picker = rememberLauncherForActivityResult(PickBackup()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutines.launch {
            val lock = withContext(Dispatchers.IO) { runCatching { backupLock(context, uri) } }
            ask = lock.fold({ Ask.Unlock(uri, it) }, { Ask.Done(backupProblem(it, null)) })
        }
    }

    SubPage("Backup and restore", close) {
        Section(null) {
            SettingRow(
                "Export backup",
                "Saves your notes, folders, handwriting and PDFs as one encrypted file in $BACKUP_FOLDER.",
            ) { ask = Ask.ChooseLock }
            Divider()
            SettingRow("Import backup", "Adds the notes from a backup file. Nothing you have now is deleted.") {
                picker.launch(arrayOf("*/*"))
            }
        }
        Section("From another app") {
            SettingRow("Import from Samsung Notes", "Brings your notes over, all at once.") { ask = Ask.Samsung }
        }
        Text(
            "Notes in the Recycle bin are not backed up. If you forget the password or lose the recovery key, " +
                "nobody can open that backup.",
            Modifier.padding(start = 28.dp, end = 28.dp, top = 14.dp), Colors.textGrey, fontSize = 14.sp, lineHeight = 19.sp,
        )
    }

    when (val open = ask) {
        null -> Unit
        Ask.Samsung -> {
            val samsung = remember { context.packageManager.getLaunchIntentForPackage(SAMSUNG_NOTES) }
            Question(
                "Import from Samsung Notes", cancel = { ask = null },
                action = if (samsung != null) "Open Samsung Notes" else null,
                confirm = {
                    ask = null
                    samsung?.let { context.startActivity(it) }
                },
            ) {
                Text(
                    "1.  Tap ⋮, then Edit, and tick All.\n" +
                        "2.  Tap Share, then Microsoft Word file.\n" +
                        "3.  If asked about handwriting, choose Image only.\n" +
                        "4.  Pick My Notes. If it is not there, swipe the row of apps left and tap More.",
                    color = Colors.text, fontSize = 15.sp, lineHeight = 26.sp,
                )
                Text(
                    "The notes arrive in a folder called Samsung Notes. Your own folders do not come across.",
                    color = Colors.textGrey, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }
        Ask.ChooseLock -> Question("Lock the backup with", cancel = { ask = null }) {
            SettingRow("A password", "One you choose and remember. Several words are best.") { ask = Ask.NewPassword }
            Divider()
            SettingRow("A recovery key", "Made by the app. Far too long to guess, but you have to store it.") {
                ask = Ask.NewKey(newRecoveryKey())
            }
        }
        Ask.NewPassword -> {
            var first by remember { mutableStateOf("") }
            var second by remember { mutableStateOf("") }
            var shown by remember { mutableStateOf(false) }
            val problem = when {
                first.length < MIN_PASSWORD -> "At least $MIN_PASSWORD characters."
                second != first -> "Type the same password twice."
                else -> null
            }
            Question(
                "Choose a password", cancel = { ask = null },
                action = "Export", ready = problem == null, confirm = { export(Lock.Password, first) },
            ) {
                Field(first, "Password", !shown) { first = it }
                Field(second, "Repeat password", !shown) { second = it }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(problem ?: "The passwords match.", Modifier.weight(1f), Colors.textGrey, fontSize = 13.sp)
                    Text(
                        if (shown) "Hide" else "Show",
                        Modifier.clickable { shown = !shown }.padding(8.dp), Colors.accent, fontSize = 14.sp,
                    )
                }
            }
        }
        is Ask.NewKey -> {
            var saved by remember { mutableStateOf(false) }
            Question(
                "Your recovery key", cancel = { ask = null },
                action = "Export", ready = saved, confirm = { export(Lock.RecoveryKey, open.key) },
            ) {
                Text(
                    open.key.split('-').chunked(4).joinToString("\n") { it.joinToString("-") },
                    Modifier.fillMaxWidth(), Colors.text, fontSize = 20.sp, lineHeight = 30.sp,
                    fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center,
                )
                Text(
                    "Write it down or keep it in a password manager, away from the backup file. " +
                        "It is shown only now.",
                    color = Colors.textGrey, fontSize = 13.sp, lineHeight = 18.sp,
                )
                Text(
                    "Copy key", Modifier.clickable { copyKey(context, open.key) }.padding(vertical = 8.dp),
                    Colors.accent, fontSize = 14.sp,
                )
                Row(
                    Modifier.fillMaxWidth().clickable { saved = !saved }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Check(saved)
                    Text("I have saved this key", Modifier.padding(start = 12.dp), Colors.text, fontSize = 15.sp)
                }
            }
        }
        is Ask.Unlock -> {
            var secret by remember(open) { mutableStateOf("") }
            val password = open.lock == Lock.Password
            Question(
                if (password) "Enter the backup's password" else "Enter the recovery key",
                cancel = { ask = null }, action = "Import",
                ready = if (password) secret.isNotEmpty() else decodeRecoveryKey(secret) != null,
                confirm = { import(open.uri, open.lock, secret) },
            ) {
                Field(secret, if (password) "Password" else "Recovery key", password) { secret = it }
                if (open.problem != null) Text(open.problem, color = Colors.danger, fontSize = 13.sp)
            }
        }
        is Ask.Working -> AlertDialog(
            onDismissRequest = {},
            containerColor = Colors.menu,
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp), Colors.accent)
                    Text(open.what, Modifier.padding(start = 18.dp), Colors.text, fontSize = 16.sp)
                }
            },
        )
        is Ask.Done -> AlertDialog(
            onDismissRequest = { ask = null },
            containerColor = Colors.menu,
            confirmButton = { TextButton({ ask = null }) { Text("OK", color = Colors.accent) } },
            text = { Text(open.message, color = Colors.text, fontSize = 16.sp, lineHeight = 22.sp) },
        )
    }
}

@Composable
private fun Question(
    title: String,
    cancel: () -> Unit,
    action: String? = null,
    ready: Boolean = true,
    confirm: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = cancel,
        containerColor = Colors.menu,
        title = { Text(title, fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        },
        dismissButton = { TextButton(cancel) { Text("Cancel", color = Colors.text) } },
        confirmButton = {
            if (action != null) {
                TextButton(confirm, enabled = ready) {
                    Text(action, color = if (ready) Colors.accent else Colors.textGrey, fontWeight = FontWeight.Bold)
                }
            }
        },
    )
}

/** A line to type a secret into. The keyboard is told not to learn or suggest what goes here. */
@Composable
private fun Field(value: String, label: String, hidden: Boolean, change: (String) -> Unit) {
    Column {
        Text(label, color = Colors.textGrey, fontSize = 13.sp)
        BasicTextField(
            value, change,
            Modifier.fillMaxWidth().semantics { contentDescription = label }.drawBehind {
                drawRect(Colors.textGrey, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            }.padding(vertical = 8.dp),
            textStyle = TextStyle(Colors.text, fontSize = 17.sp, fontFamily = AppFont),
            singleLine = true,
            cursorBrush = SolidColor(Colors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        )
    }
}

private fun copyKey(context: Context, key: String) {
    val clip = ClipData.newPlainText("Recovery key", key)
    // Keeps the key out of the on-screen preview of what was copied.
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
