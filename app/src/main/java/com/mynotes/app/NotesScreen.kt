package com.mynotes.app

import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class Sort(val label: String) { Title("Title"), Modified("Date modified"), Created("Date created") }

/** The choices under More > View, in the original's order. */
enum class ViewMode(val label: String, val columns: Int, val wideColumns: Int, val aspect: Float) {
    GridSmall("Grid (small)", 3, 5, 1f),
    GridMedium("Grid (medium)", 3, 5, 285f / 401f),
    GridLarge("Grid (large)", 2, 4, 456f / 642f),
    Detailed("List", 1, 2, 1f),
    Simple("Simple list", 1, 1, 1f),
}

/** The original's size class: from this width on (a phone on its side, a tablet) the list has more columns. */
const val WIDE_DP = 600

/** What the list shows. Kept while other screens are open; the view choices survive restarts. */
class ListState(private val prefs: SharedPreferences) {
    var scope by mutableStateOf<Scope>(Scope.All)
    var sort by mutableStateOf(Sort.entries[prefs.getInt("sortedBy", Sort.Created.ordinal)])
    var ascending by mutableStateOf(prefs.getBoolean("ascending", false))
    var view by mutableStateOf(ViewMode.entries[prefs.getInt("viewMode", ViewMode.GridSmall.ordinal)])
    var pinFavourites by mutableStateOf(prefs.getBoolean("pinFavourites", true))
    var drawerOpen by mutableStateOf(false)
    var foldersExpanded by mutableStateOf(true)
    var openFolders by mutableStateOf(setOf<String>())

    fun save() {
        prefs.edit().putInt("sortedBy", sort.ordinal).putBoolean("ascending", ascending)
            .putInt("viewMode", view.ordinal).putBoolean("pinFavourites", pinFavourites).apply()
    }
}

private fun plural(count: Int, word: String) = "$count $word" + if (count == 1) "" else "s"

@Composable
fun NotesScreen(store: Store, state: ListState, open: (Screen) -> Unit) {
    val scope = state.scope
    var selecting by remember(scope) { mutableStateOf(false) }
    var selected by remember(scope) { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var emptying by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<Note?>(null) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Folder?>(null) }
    var colouring by remember { mutableStateOf<List<Folder>>(emptyList()) }
    val context = LocalContext.current
    val coroutines = rememberCoroutineScope()

    val folderId = (scope as? Scope.InFolder)?.id
    val source = when (scope) {
        Scope.All -> store.live
        Scope.Folders -> store.live.filter { it.folderId == null }
        Scope.Bin -> store.binned
        is Scope.InFolder -> store.live.filter { it.folderId == scope.id }
    }
    val comparator: Comparator<Note> = when (state.sort) {
        Sort.Title -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName() }
        Sort.Modified -> compareBy { it.modified }
        Sort.Created -> compareBy { it.created }
    }
    val sorted = source.sortedWith(if (state.ascending) comparator else comparator.reversed())
    // Sorting is stable, so favourites keep the chosen order among themselves.
    val notes = if (state.pinFavourites && scope != Scope.Bin) sorted.sortedByDescending { it.favourite } else sorted
    val chosen = notes.filter { it.id in selected }
    val subfolders = when (scope) {
        Scope.All -> emptyList()
        Scope.Folders -> store.children(null)
        Scope.Bin -> store.binnedFolders.sortedByDescending { it.deleted }
        is Scope.InFolder -> store.children(scope.id)
    }
    val chosenFolders = subfolders.filter { it.id in selected }
    val everything = (notes.map { it.id } + subfolders.map { it.id }).toSet()
    // The open folder can be deleted from Manage folders.
    SideEffect { if (folderId != null && store.folder(folderId) == null) state.scope = Scope.Folders }
    // Anything past its 30 days goes when the bin is looked at.
    LaunchedEffect(scope) { if (scope == Scope.Bin) store.purge() }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val into = folderId
        coroutines.launch {
            withContext(Dispatchers.IO) { importPdf(context, store, uri, into) }
                .onSuccess {
                    store.put(it)
                    open(Screen.Editor(it.id, it.folderId))
                }
                .onFailure {
                    val why = if (it is IllegalArgumentException) it.message else "This PDF could not be opened"
                    Toast.makeText(context, why, Toast.LENGTH_LONG).show()
                }
        }
    }

    val count = plural(notes.size, "note")
    val title = when {
        selecting -> if (selected.isEmpty()) "Select notes" else "${selected.size} selected"
        scope == Scope.All -> "All notes"
        scope == Scope.Folders -> "Folders"
        scope == Scope.Bin -> "Recycle bin"
        else -> store.folder(folderId)?.name ?: "Folder"
    }
    val subtitle = when {
        selecting -> ""
        scope == Scope.Folders || subfolders.isNotEmpty() -> "${plural(subfolders.size, "folder")}, $count"
        else -> count
    }

    fun endSelection() {
        selecting = false
        selected = emptySet()
    }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    // Back closes the drawer, then ends selection, then goes up one folder at a time.
    BackHandler(enabled = state.drawerOpen || selecting || scope != Scope.All) {
        when {
            state.drawerOpen -> state.drawerOpen = false
            selecting -> endSelection()
            scope is Scope.InFolder ->
                state.scope = store.folder(scope.id)?.parentId?.let { Scope.InFolder(it) } ?: Scope.Folders
            else -> state.scope = Scope.All
        }
    }

    val progress by animateFloatAsState(if (state.drawerOpen) 1f else 0f, label = "drawer")
    var dragged by remember { mutableFloatStateOf(0f) }

    // As in the original: the create button hides on the way down the list and returns on the way up
    // or soon after it stops, and the arrow to the top stays a little longer than the movement.
    val grid = rememberLazyGridState()
    var goingDown by remember { mutableStateOf(false) }
    var arrow by remember { mutableStateOf(false) }
    val scrolling = grid.isScrollInProgress
    LaunchedEffect(scrolling) {
        if (scrolling) {
            arrow = true
        } else {
            delay(1800)
            goingDown = false
            delay(1500)
            arrow = false
        }
    }
    val scrollable = grid.canScrollBackward || grid.canScrollForward

    Box(
        Modifier.fillMaxSize().draggable(
            rememberDraggableState { dragged += it },
            Orientation.Horizontal,
            onDragStarted = { dragged = 0f },
            onDragStopped = {
                if (dragged > 100f) state.drawerOpen = true
                if (dragged < -100f) state.drawerOpen = false
            },
        )
    ) {
        Box(Modifier.fillMaxSize().offset(x = Sizes.drawerWidth * progress)) {
            CollapsingList(
                title = title,
                subtitle = subtitle,
                leading = {
                    if (selecting) {
                        val all = everything.isNotEmpty() && selected.size == everything.size
                        Column(
                            Modifier.align(Alignment.CenterStart).padding(start = 20.dp)
                                .clickable { selected = if (all) emptySet() else everything },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Check(all)
                            Text("All", color = Colors.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        IconTap(
                            Icons.menu, "Navigation drawer",
                            Modifier.align(Alignment.CenterStart).padding(start = Sizes.menuIconCenter - 24.dp),
                        ) { state.drawerOpen = true }
                    }
                },
                toolbar = {
                    when {
                        selecting -> Unit
                        scope == Scope.Bin -> BinToolbar({ selecting = true }, { if (everything.isNotEmpty()) emptying = true })
                        else -> ToolbarIcons(
                            state, open,
                            import = { importer.launch(arrayOf("application/pdf")) },
                            create = if (scope == Scope.All) null else ({ creating = true }),
                        ) { selecting = true }
                    }
                },
                grid = grid,
                onDirection = { goingDown = it },
            ) {
                LazyVerticalGrid(
                    GridCells.Fixed(if (LocalConfiguration.current.screenWidthDp >= WIDE_DP) state.view.wideColumns else state.view.columns),
                    Modifier.fillMaxSize(),
                    state = grid,
                    flingBehavior = rememberListFling(),
                    contentPadding = PaddingValues(start = Sizes.gridPadding, end = Sizes.gridPadding, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(Sizes.gridGap),
                ) {
                    if (folderId != null) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Breadcrumb(store.path(folderId), { state.scope = Scope.Folders }) {
                                state.scope = Scope.InFolder(it)
                            }
                        }
                    }
                    if (scope == Scope.Bin) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "Items show the days left until they're deleted forever.",
                                Modifier.padding(start = 6.dp, end = 6.dp, bottom = 24.dp), Colors.text, fontSize = 14.sp,
                            )
                        }
                    }
                    if (subfolders.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            FolderTiles(
                                store, subfolders,
                                selected = if (selecting) selected else null,
                                onClick = {
                                    when {
                                        selecting -> toggle(it.id)
                                        // A folder in the bin cannot be opened, only restored or deleted.
                                        scope == Scope.Bin -> {
                                            selecting = true
                                            selected = setOf(it.id)
                                        }
                                        else -> state.scope = Scope.InFolder(it.id)
                                    }
                                },
                                onLongClick = {
                                    selecting = true
                                    selected = selected + it.id
                                },
                                count = { if (scope == Scope.Bin) store.binnedCount(it.id) else store.itemCount(it.id) },
                            )
                        }
                    }
                    if (scope != Scope.Bin) {
                        item(span = { GridItemSpan(maxLineSpan) }) { SortRow(state) }
                    }
                    items(notes, key = { it.id }) { note ->
                        NoteCard(
                            note,
                            store.ink(note),
                            time = if (state.sort == Sort.Modified) note.modified else note.created,
                            selected = if (selecting) note.id in selected else null,
                            onClick = {
                                when {
                                    selecting -> toggle(note.id)
                                    scope == Scope.Bin -> {
                                        selecting = true
                                        selected = setOf(note.id)
                                    }
                                    else -> open(Screen.Editor(note.id, note.folderId))
                                }
                            },
                            onLongClick = {
                                selecting = true
                                selected = selected + note.id
                            },
                            mode = state.view,
                            daysLeft = if (scope == Scope.Bin) store.daysLeft(note.deleted) else null,
                        )
                    }
                }
            }

            if (selecting && (chosen.isNotEmpty() || chosenFolders.isNotEmpty())) {
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(62.dp).background(Colors.screen)) {
                    if (scope == Scope.Bin) {
                        BarAction(Icons.restore, "Restore", true) {
                            // Folders first, so a note restored with its folder can go back into it.
                            store.restoreFolders(chosenFolders.map { it.id })
                            store.restore(chosen.map { it.id })
                            endSelection()
                        }
                        BarAction(Icons.trash, "Delete", true) { deleting = true }
                    } else if (chosenFolders.isNotEmpty()) {
                        BarAction(Icons.moveTo, "Move", true) { moving = true }
                        if (chosen.isEmpty()) {
                            BarAction(Icons.palette, "Folder colour", true) { colouring = chosenFolders }
                            BarAction(Icons.rename, "Rename", chosenFolders.size == 1) { renaming = chosenFolders.single() }
                        }
                        BarAction(Icons.trash, "Delete", true) { deleting = true }
                    } else {
                        BarAction(Icons.moveTo, "Move", true) { moving = true }
                        BarAction(Icons.share, "Share", true) { shareNotes(context, store, chosen) }
                        BarAction(Icons.trash, "Delete", true) { deleting = true }
                        MoreAction(true) {
                            val favourite = chosen.all { it.favourite }
                            listOfNotNull(
                                "Duplicate note" to { store.duplicate(chosen); endSelection() },
                                (if (favourite) "Remove from favourites" else "Add to favourites") to {
                                    store.favourite(selected, !favourite)
                                    endSelection()
                                },
                                if (chosen.size == 1) "Details" to { details = chosen.single() } else null,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                !selecting && scope != Scope.Bin && !(goingDown && scrollable),
                Modifier.align(Alignment.BottomEnd).padding(Sizes.fabMargin),
                enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut(),
            ) {
                Box(
                    Modifier.size(Sizes.fab).clip(CircleShape).background(Colors.fab)
                        .clickable { open(Screen.Editor(Note().id, folderId)) },
                    Alignment.Center,
                ) { Icon(Icons.compose, "Create note", Modifier.size(24.dp), Colors.accent) }
            }
            AnimatedVisibility(
                !selecting && arrow && grid.canScrollBackward,
                Modifier.align(Alignment.BottomCenter).padding(bottom = Sizes.topButtonBottom),
                enter = fadeIn(), exit = fadeOut(),
            ) {
                Box(
                    Modifier.size(Sizes.topButton).clip(CircleShape).background(Colors.fab)
                        .clickable { coroutines.launch { grid.animateScrollToItem(0) } },
                    Alignment.Center,
                ) { Icon(Icons.toTop, "Go to top", Modifier.size(22.dp), Colors.text) }
            }
        }

        if (progress > 0f) {
            Box(
                Modifier.fillMaxSize().offset(x = Sizes.drawerWidth * progress)
                    .background(Color.Black.copy(alpha = 0.7f * progress))
                    .pointerInput(Unit) {
                        detectTapGestures { state.drawerOpen = false }
                    }
            )
            Drawer(
                store, state, open,
                Modifier.offset(x = Sizes.drawerWidth * (progress - 1f)),
            )
        }
    }

    if (moving) {
        FolderPicker(
            store, { moving = false },
            excluded = chosenFolders.flatMap { store.subtree(it.id) }.toSet(),
            rootLabel = if (chosen.isEmpty()) "Folders" else "No folder",
        ) {
            store.move(chosen.map { note -> note.id }, it)
            store.moveFolders(chosenFolders.map { folder -> folder.id }, it)
            endSelection()
        }
    }
    if (deleting) {
        val total = chosen.size + chosenFolders.size
        if (scope == Scope.Bin) {
            Confirm(
                "${plural(total, "item")} will be permanently deleted.", "Delete", { deleting = false },
                {
                    store.removeFolders(chosenFolders.map { it.id })
                    store.remove(chosen.map { it.id })
                    endSelection()
                },
                danger = true,
            )
        } else {
            val message = when {
                chosenFolders.isEmpty() -> "Move ${plural(chosen.size, "note")} to the Recycle bin?"
                chosen.isEmpty() ->
                    "Move ${plural(chosenFolders.size, "folder")} and all the items in " +
                        "${if (chosenFolders.size == 1) "it" else "them"} to the Recycle bin?"
                else ->
                    "Move ${plural(chosenFolders.size, "folder")}, ${plural(chosen.size, "note")} and all the items " +
                        "in the ${if (chosenFolders.size == 1) "folder" else "folders"} to the Recycle bin?"
            }
            Confirm(message, "Move to Recycle bin", { deleting = false }, {
                store.bin(chosen.map { it.id })
                chosenFolders.forEach { store.binFolder(it) }
                endSelection()
            })
        }
    }
    if (creating) {
        FolderDialog("Create folder", store.newFolderName(), Colors.defaultFolder, "Add", { creating = false }) { name, color ->
            store.put(Folder(name = name, color = color, parentId = folderId))
        }
    }
    renaming?.let { folder ->
        FolderDialog("Rename folder", folder.name, null, "Rename", { renaming = null }) { name, _ ->
            store.put(folder.copy(name = name))
            endSelection()
        }
    }
    if (colouring.isNotEmpty()) {
        FolderDialog("Folder colour", null, colouring.first().color, "Done", { colouring = emptyList() }) { _, color ->
            chosenFolders.forEach { store.put(it.copy(color = color)) }
            endSelection()
        }
    }
    if (emptying) {
        Confirm(
            "${plural(store.binned.size + store.binnedFolders.size, "item")} will be permanently deleted.",
            "Delete", { emptying = false }, { store.emptyBin() }, danger = true,
        )
    }
    details?.let { note -> Details(store, note) { details = null; endSelection() } }
}

@Composable
private fun CollapsingList(
    title: String,
    subtitle: String,
    leading: @Composable BoxScope.() -> Unit,
    toolbar: @Composable () -> Unit,
    grid: LazyGridState,
    onDirection: (down: Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    // On its side, the list keeps clear of the camera hole, as in the original.
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        // On a phone on its side there is no room for the large title, as in the original: only the toolbar shows.
        val compact = maxHeight < 480.dp
        val expanded: Dp = if (compact) Sizes.toolbarHeight else minOf(Sizes.appbarExpanded, maxHeight * 0.45f)
        val range = with(LocalDensity.current) { (expanded - Sizes.toolbarHeight).toPx() }.coerceAtLeast(1f)
        var collapsed by rememberSaveable { mutableFloatStateOf(0f) }
        var pressed by remember { mutableStateOf(false) }
        // Whether the list was already at its top when the finger went down.
        var fromTop by remember { mutableStateOf(true) }
        val direction by rememberUpdatedState(onDirection)
        // The title never rests half way: it settles fully open or fully closed.
        val resting = !pressed && !grid.isScrollInProgress
        LaunchedEffect(resting, range) {
            if (resting && collapsed > 0f && collapsed < range) {
                animate(collapsed, if (collapsed < range / 2) 0f else range) { value, _ -> collapsed = value }
            }
        }
        val connection = remember(range) {
            object : NestedScrollConnection {
                private fun consume(dy: Float): Offset {
                    val old = collapsed
                    collapsed = (collapsed - dy).coerceIn(0f, range)
                    return Offset(0f, old - collapsed)
                }

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (abs(available.y) > 1f) direction(available.y < 0)
                    return if (available.y < 0) consume(available.y) else Offset.Zero
                }

                // As in the original, a finger dragging past the top opens the title straight away, but a
                // flick back up the list stops at the top unless it started there.
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    val opens = source == NestedScrollSource.UserInput || fromTop || collapsed < range
                    return if (available.y > 0 && opens) consume(available.y) else Offset.Zero
                }
            }
        }
        val fraction = if (compact) 1f else (collapsed / range).coerceIn(0f, 1f)
        val height = expanded - (expanded - Sizes.toolbarHeight) * fraction

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(height)) {
                Column(
                    Modifier.fillMaxWidth().padding(top = Sizes.titleTop * (1f - fraction))
                        .graphicsLayer { alpha = (1f - fraction * 2f).coerceAtLeast(0f) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (height > 150.dp) {
                        Text(
                            title, Modifier.padding(horizontal = 24.dp), Colors.text, fontSize = Sizes.titleExpanded,
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(subtitle, Modifier.padding(top = 3.dp), color = Colors.textGrey, fontSize = Sizes.subtitle, fontWeight = FontWeight.Medium)
                    }
                }
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(Sizes.toolbarHeight).padding(top = 6.dp)) {
                    leading()
                    Text(
                        title,
                        Modifier.align(Alignment.CenterStart).padding(start = 61.dp, end = 164.dp)
                            .graphicsLayer { alpha = ((fraction - 0.5f) * 2f).coerceAtLeast(0f) },
                        Colors.text, fontSize = Sizes.titleCollapsed, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Box(Modifier.align(Alignment.CenterEnd)) { toolbar() }
                }
            }
            Box(
                Modifier.weight(1f).nestedScroll(connection).pointerInput(grid) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        fromTop = !grid.canScrollBackward
                        pressed = true
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                        pressed = false
                    }
                }
            ) { content() }
        }
    }
}

@Composable
private fun ToolbarIcons(
    state: ListState,
    open: (Screen) -> Unit,
    import: () -> Unit,
    create: (() -> Unit)?,
    edit: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var viewMenu by remember { mutableStateOf(false) }
    Box(Modifier.width(Sizes.importIconFromRight + 24.dp).height(48.dp)) {
        IconTap(Icons.importPdf, "Import PDF", Modifier.align(Alignment.CenterStart), onClick = import)
        IconTap(
            Icons.search, "Search",
            Modifier.align(Alignment.CenterEnd).padding(end = Sizes.searchIconFromRight - 24.dp),
        ) { open(Screen.Search) }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = Sizes.moreIconFromRight - 24.dp)) {
            IconTap(Icons.more, "More options") { menu = true }
            PopupMenu(
                menu, { menu = false },
                listOfNotNull(
                    "Edit" to edit,
                    "View" to { viewMenu = true },
                    create?.let { "Create folder" to it },
                    (if (state.pinFavourites) "Unpin favourites from top" else "Pin favourites to top") to {
                        state.pinFavourites = !state.pinFavourites
                        state.save()
                    },
                ),
            )
            PopupMenu(
                viewMenu, { viewMenu = false },
                ViewMode.entries.map { mode -> mode.label to { state.view = mode; state.save() } },
                checked = state.view.label,
            )
        }
    }
}

@Composable
private fun BinToolbar(edit: () -> Unit, empty: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.padding(end = Sizes.moreIconFromRight - 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Edit", Modifier.clickable(onClick = edit).padding(12.dp), Colors.text,
            fontSize = 18.sp, fontWeight = FontWeight.Bold,
        )
        Box {
            IconTap(Icons.more, "More options") { menu = true }
            PopupMenu(menu, { menu = false }, listOf("Empty" to empty))
        }
    }
}

@Composable
private fun RowScope.BarAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val tint = if (enabled) Colors.text else Colors.divider
    Column(
        Modifier.weight(1f).clickable(enabled = enabled, onClick = onClick).padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint)
        Text(label, color = tint, fontSize = 12.sp)
    }
}

@Composable
private fun RowScope.MoreAction(enabled: Boolean, items: () -> List<Pair<String, () -> Unit>>) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.weight(1f)) {
        BarAction(Icons.more, "More", enabled) { menu = true }
        if (menu) PopupMenu(true, { menu = false }, items())
    }
}

@Composable
private fun Details(store: Store, note: Note, dismiss: () -> Unit) {
    val format = SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault())
    val rows = listOf(
        "Name" to note.displayName(),
        "Folder" to (store.folder(note.folderId)?.name ?: "No folder"),
        "Created" to format.format(Date(note.created)),
        "Modified" to format.format(Date(note.modified)),
        if (note.pdf > 0) "Pages" to "${note.pdf}" else "Characters" to "${note.body.length}",
    )
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = Colors.menu,
        title = { Text("Details", fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((label, value) in rows) {
                    Column {
                        Text(label, color = Colors.textGrey, fontSize = 12.sp)
                        Text(value, color = Colors.text, fontSize = 15.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("Close") } },
    )
}

@Composable
private fun SortRow(state: ListState) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(top = 0.dp, bottom = 12.dp).height(36.dp),
        Arrangement.End,
        Alignment.CenterVertically,
    ) {
        Box {
            Row(
                Modifier.clickable { menu = true }.padding(8.dp),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterVertically,
            ) {
                Icon(Icons.sort, "Sort by", Modifier.size(18.dp), Colors.textGrey)
                Text(state.sort.label, color = Colors.textGrey, fontSize = 13.sp)
            }
            PopupMenu(
                menu, { menu = false },
                Sort.entries.map { it.label to { state.sort = it; state.save() } },
                checked = state.sort.label,
            )
        }
        Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 16.dp).background(Colors.textGrey))
        IconTap(
            if (state.ascending) Icons.up else Icons.down,
            if (state.ascending) "Ascending" else "Descending",
            size = 36.dp, tint = Colors.textGrey,
        ) {
            state.ascending = !state.ascending
            state.save()
        }
    }
}
