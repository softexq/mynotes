package com.mynotes.app

import android.content.Context
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val DAY = 24 * 60 * 60 * 1000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(store: Store, open: (Screen) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var days by rememberSaveable { mutableStateOf(0) }
    var titleOnly by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("search", Context.MODE_PRIVATE) }
    var recent by remember {
        mutableStateOf(prefs.getString("recent", "").orEmpty().split('\n').filter { it.isNotEmpty() })
    }

    fun keep(list: List<String>) {
        recent = list
        prefs.edit().putString("recent", list.joinToString("\n")).apply()
    }

    fun remember() {
        val word = query.trim()
        if (word.isNotEmpty()) keep((listOf(word) + recent.filter { !it.equals(word, true) }).take(10))
    }

    LaunchedEffect(Unit) { focus.requestFocus() }

    val results = if (query.isBlank() && days == 0) emptyList() else store.live.filter { note ->
        (days == 0 || note.modified >= System.currentTimeMillis() - days * DAY) &&
            (note.displayName().contains(query, true) || (!titleOnly && note.body.contains(query, true)))
    }.sortedByDescending { it.modified }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Icons.back, "Navigate up") { back?.onBackPressed() }
            Field(
                query, { query = it }, "Search", TextStyle(Colors.text, fontSize = 22.sp),
                Modifier.weight(1f).focusRequester(focus), onDone = ::remember,
            )
            if (query.isNotEmpty()) IconTap(Icons.close, "Clear", tint = Colors.textGrey) { query = "" }
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text("Filters", Modifier.padding(start = 6.dp, bottom = 12.dp), Colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((label, value) in listOf("Yesterday" to 1, "Past 7 days" to 7, "Past 30 days" to 30)) {
                    Chip(label, days == value) { days = if (days == value) 0 else value }
                }
                Chip("Title", titleOnly) { titleOnly = !titleOnly }
            }
            if (query.isBlank() && days == 0 && recent.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp, start = 6.dp),
                    Arrangement.SpaceBetween,
                ) {
                    Text("Recent searches", color = Colors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Clear all", Modifier.clickable { keep(emptyList()) }, Colors.textGrey, fontSize = 14.sp)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (word in recent) {
                        Row(
                            Modifier.height(33.dp).clip(CircleShape).background(Colors.bar)
                                .clickable { query = word }.padding(start = 13.dp, end = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(word, color = Colors.text, fontSize = 14.sp)
                            Text("✕", Modifier.clickable { keep(recent - word) }.padding(8.dp), Colors.textGrey, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        LazyVerticalGrid(
            GridCells.Fixed(2),
            Modifier.weight(1f),
            flingBehavior = rememberListFling(),
            contentPadding = PaddingValues(Sizes.gridPadding),
            horizontalArrangement = Arrangement.spacedBy(Sizes.gridGap),
        ) {
            items(results, key = { it.id }) { note ->
                val show = {
                    remember()
                    open(Screen.Editor(note.id, note.folderId, query.trim()))
                }
                NoteCard(note, store.ink(note), null, show, show)
            }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(33.dp).clip(CircleShape).background(if (on) Colors.drawerSelected else Colors.bar)
            .border(1.dp, if (on) Colors.accent else Colors.chipBorder, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 13.dp),
        Alignment.Center,
    ) { Text(label, color = Colors.text, fontSize = 14.sp) }
}
