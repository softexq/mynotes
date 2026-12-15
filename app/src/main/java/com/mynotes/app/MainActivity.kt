package com.mynotes.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle

sealed interface Scope {
    data object All : Scope
    data object Folders : Scope
    data object Bin : Scope
    data class InFolder(val id: String) : Scope
}

sealed interface Screen {
    /** [highlight] is the word that was searched for, shown in orange in the note. */
    data class Editor(val noteId: String, val folderId: String?, val highlight: String = "") : Screen
    data object Search : Screen
    data object ManageFolders : Screen
    data object Settings : Screen
    data object NoteStyle : Screen
    data object Toolbar : Screen
    data object Privacy : Screen
    data object About : Screen
    data object Backup : Screen
}

class MainActivity : ComponentActivity() {
    /** Files another app has just shared with this one, waiting to be added. */
    private var shared by mutableStateOf(emptyList<Incoming>())

    private fun take(intent: Intent) {
        val files = sharedFiles(this, intent)
        if (files.isNotEmpty()) shared = files
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(AndroidColor.BLACK)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val store = Store(applicationContext)
        if (savedInstanceState == null) take(intent)
        setContent { App(store) { SharedImport(store, shared) { shared = emptyList() } } }
    }
}

@Composable
private fun App(store: Store, over: @Composable () -> Unit) {
    val context = LocalContext.current
    val list = remember { ListState(context.getSharedPreferences("list", android.content.Context.MODE_PRIVATE)) }
    val settings = remember { Settings(context) }
    val stack = remember { mutableStateListOf<Screen>() }
    // Keeps each screen's scroll position and fields while another screen is on top of it.
    val saved = rememberSaveableStateHolder()
    fun key(depth: Int) = if (depth == 0) "list" else "$depth ${stack[depth - 1]}"
    val open = { screen: Screen -> stack.add(screen); Unit }
    val close = {
        if (stack.isNotEmpty()) {
            saved.removeState(key(stack.size))
            stack.removeAt(stack.lastIndex)
        }
        Unit
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Colors.accent, surface = Colors.menu)) {
        CompositionLocalProvider(
            LocalTextSelectionColors provides TextSelectionColors(Colors.accent, Colors.accent.copy(alpha = 0.4f)),
            LocalTextStyle provides TextStyle(fontFamily = AppFont),
        ) {
            Box(Modifier.fillMaxSize().background(Colors.screen).statusBarsPadding().navigationBarsPadding()) {
                val top = stack.lastOrNull()
                saved.SaveableStateProvider(key(stack.size)) {
                    when (top) {
                        null -> NotesScreen(store, list, open)
                        is Screen.Editor -> EditorScreen(store, settings, top, close)
                        Screen.Search -> SearchScreen(store, open)
                        Screen.ManageFolders -> ManageFoldersScreen(store, close)
                        Screen.Settings -> SettingsScreen(settings, open, close)
                        Screen.NoteStyle -> NoteStyleScreen(settings, close)
                        Screen.Toolbar -> ToolbarScreen(settings, close)
                        Screen.Privacy -> PrivacyScreen(close)
                        Screen.About -> AboutScreen(close)
                        Screen.Backup -> BackupScreen(store, close)
                    }
                }
            }
            over()
            // The editor has its own, as it may have to ask about saving or ignore Back.
            BackHandler(enabled = stack.isNotEmpty() && stack.last() !is Screen.Editor) { close() }
        }
    }
}
