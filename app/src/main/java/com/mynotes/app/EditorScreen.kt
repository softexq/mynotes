package com.mynotes.app

import android.app.Activity
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** One undo step: the typed text and the handwriting. */
private data class Step(val rich: Rich, val ink: List<InkStroke>)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(store: Store, settings: Settings, screen: Screen.Editor, close: () -> Unit) {
    val opened = remember { store.note(screen.noteId) }
    var note by remember {
        mutableStateOf(
            opened ?: Note(
                id = screen.noteId, folderId = screen.folderId, template = settings.template,
                splitPages = settings.splitPages, landscape = settings.landscape,
            )
        )
    }
    var rich by remember {
        mutableStateOf(
            Rich(TextFieldValue(note.body, TextRange(note.body.length)), expand(note.styles, note.body.length))
        )
    }
    var ink by remember { mutableStateOf(store.ink(note)) }
    val openedInk = remember { ink }
    var typing by remember { mutableStateOf(rich.styleAtCursor()) }
    var tool by remember { mutableStateOf(Tool.Text) }
    var toolPanel by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    val undo = remember { mutableStateListOf<Step>() }
    val redo = remember { mutableStateListOf<Step>() }
    var menu by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableIntStateOf(0) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val view = LocalView.current
    val pens = remember { ToolSettings(context) }
    val scroll = rememberScrollState()
    val zoom = remember { Zoom() }
    val keyboard = WindowInsets.isImeVisible
    val pages = remember { if (note.pdf > 0) runCatching { PdfPages(store.pdfFile(note.id)) }.getOrNull() else null }

    /** Where the searched word starts, each time it appears. */
    val matches = find?.takeIf { it.isNotEmpty() }?.let { word ->
        generateSequence(rich.text.indexOf(word, 0, true).takeIf { it >= 0 }) { at ->
            rich.text.indexOf(word, at + word.length, true).takeIf { it >= 0 }
        }.toList()
    }.orEmpty()

    val links = remember(rich.text, settings.showLinks, settings.actionIcons) {
        if (settings.showLinks || settings.actionIcons) findLinks(rich.text) else emptyList()
    }
    val currentLinks by rememberUpdatedState(links)

    fun save(changed: Note) {
        note = changed.copy(modified = System.currentTimeMillis())
        // A note with nothing in it is not kept.
        if (note.isBlank) store.remove(listOf(note.id)) else store.put(note)
    }

    fun show(next: Rich) {
        val changed = next.text != rich.text || next.styles != rich.styles
        rich = next
        if (changed) save(note.copy(body = next.text, styles = compress(next.styles)))
    }

    fun showInk(next: List<InkStroke>) {
        ink = next
        store.putInk(note.id, next)
        save(note.copy(ink = next.size))
    }

    fun remember() {
        undo.add(Step(rich, ink))
        if (undo.size > 200) undo.removeAt(0)
        redo.clear()
    }

    fun apply(next: Rich) {
        if (next.text != rich.text || next.styles != rich.styles) remember()
        show(next)
    }

    fun applyInk(next: List<InkStroke>) {
        remember()
        showInk(next)
    }

    fun restore(step: Step) {
        selected = emptySet()
        show(step.rich)
        if (step.ink !== ink) showInk(step.ink)
        typing = step.rich.styleAtCursor()
    }

    fun onType(value: TextFieldValue) {
        if (value.text == rich.text) {
            val moved = value.selection != rich.selection
            rich = rich.copy(value = value)
            if (moved) typing = rich.styleAtCursor()
        } else {
            panel = null
            apply(rich.typed(value, typing).continueList(rich))
        }
    }

    fun tick(at: Int) {
        val box = if (rich.text[at] == '☐') "☑" else "☐"
        apply(rich.replace(at, at + 1, box, rich.styles[at]))
    }

    fun act(link: Found) {
        if (link.kind != LinkKind.Sum) openLink(context, link)
        else if (!reading) apply(rich.replace(link.end, link.end, link.result, rich.styles.getOrNull(link.end - 1) ?: Plain))
    }

    val current = if (rich.selection.collapsed) typing else rich.styleAtCursor()

    fun format(change: (CharStyle) -> CharStyle) {
        typing = change(current)
        if (!rich.selection.collapsed) apply(rich.restyle(change))
    }

    fun switchTo(next: Tool) {
        pens.save()
        panel = null
        selected = emptySet()
        // Tapping the tool already in use opens its settings.
        toolPanel = next == tool && !toolPanel && next in listOf(Tool.Pen, Tool.Highlighter, Tool.Eraser)
        tool = next
        if (next != Tool.Text) focusManager.clearFocus()
    }

    fun read(on: Boolean) {
        reading = on
        panel = null
        toolPanel = false
        selected = emptySet()
        focusManager.clearFocus()
    }

    // With auto save off, leaving a changed note asks what to do with the changes.
    val changed = if (opened == null) !note.isBlank else note.modified != opened.modified
    fun leave() {
        if (!settings.autoSave && changed) asking = true else close()
    }

    fun discard() {
        if (opened == null) {
            store.remove(listOf(note.id))
        } else {
            store.putInk(opened.id, openedInk)
            store.put(opened.copy(folderId = note.folderId, favourite = note.favourite))
        }
        close()
    }

    LaunchedEffect(Unit) { if (note.isBlank) focus.requestFocus() }
    DisposableEffect(Unit) {
        onDispose {
            pens.save()
            pages?.close()
        }
    }
    val hideNav = settings.hideNavBar && tool != Tool.Text && !reading
    DisposableEffect(hideNav) {
        val window = (view.context as? Activity)?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, view) }
        if (hideNav) {
            insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets?.hide(WindowInsetsCompat.Type.navigationBars())
        }
        onDispose { if (hideNav) insets?.show(WindowInsetsCompat.Type.navigationBars()) }
    }
    LaunchedEffect(find, found, layout) {
        val at = matches.getOrNull(found) ?: return@LaunchedEffect
        val text = layout ?: return@LaunchedEffect
        val top = text.getLineTop(text.getLineForOffset(at.coerceAtMost(text.layoutInput.text.length)))
        scroll.animateScrollTo((top - 100).toInt().coerceAtLeast(0))
    }
    // The panels of the format bar go away with the keyboard, like the bar.
    LaunchedEffect(keyboard) { if (!keyboard) panel = null }
    // While typing, the cursor is kept in sight, also on an enlarged page. Left alone, the scrolling takes
    // the whole text field as what must stay in sight, and on a long note jumps to its end as the keyboard opens.
    val density = LocalDensity.current
    LaunchedEffect(rich.value.selection, rich.text, keyboard, zoom.size) {
        if (!keyboard || !rich.selection.collapsed) return@LaunchedEffect
        // Once right away, and once more after anything else that scrolls has started.
        for (again in listOf(false, true)) {
            if (again) delay(250) else withFrameNanos {}
            val text = layout ?: return@LaunchedEffect
            val cursor = text.getCursorRect(rich.selection.end.coerceIn(0, text.layoutInput.text.length))
            // Stops that other scrolling.
            scroll.scrollBy(0f)
            with(density) {
                val field = Offset(15.dp.toPx(), 12.dp.toPx() - scroll.value)
                val from = zoom.onScreen(cursor.topLeft + field)
                val to = zoom.onScreen(cursor.bottomRight + field)
                val margin = 24.dp.toPx()
                fun shift(start: Float, end: Float, room: Int) = when {
                    end > room - margin -> room - margin - end
                    // The first line sits closer to the edge than the margin.
                    start < 0 -> margin - start
                    else -> 0f
                }
                val by = Offset(shift(from.x, to.x, zoom.size.width), shift(from.y, to.y, zoom.size.height))
                if (by != Offset.Zero) zoom.move(by, scroll)
            }
        }
    }
    // The one place that decides what Back does here: MainActivity leaves the editor to it.
    BackHandler {
        when {
            find != null -> find = null
            panel != null || toolPanel -> {
                panel = null
                toolPanel = false
                pens.save()
            }
            settings.blockBack && !reading -> Unit
            else -> leave()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val word = find
            if (word != null) {
                val search = remember { FocusRequester() }
                LaunchedEffect(Unit) { search.requestFocus() }
                fun step(by: Int) {
                    if (matches.isNotEmpty()) found = (found + by + matches.size) % matches.size
                }
                IconTap(Icons.back, "Close search") { find = null }
                Field(
                    word, { find = it; found = 0 }, "Search",
                    TextStyle(Colors.text, fontSize = 18.sp, fontFamily = AppFont),
                    Modifier.weight(1f).focusRequester(search), onDone = { step(1) },
                )
                Text(
                    if (matches.isEmpty()) "0/0" else "${found.coerceAtMost(matches.lastIndex) + 1}/${matches.size}",
                    color = Colors.textGrey, fontSize = 14.sp,
                )
                IconTap(Icons.collapse, "Previous", size = 40.dp) { step(-1) }
                IconTap(Icons.expand, "Next", size = 40.dp) { step(1) }
            } else {
                IconTap(Icons.back, "Navigate up", onClick = ::leave)
                Field(
                    note.title, { save(note.copy(title = it)) }, "Title",
                    TextStyle(Colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = AppFont),
                    Modifier.weight(1f), enabled = !reading,
                )
                IconTap(
                    Icons.book, if (reading) "Turn off Reading mode" else "Turn on Reading mode",
                    tint = if (reading) Colors.accent else Colors.text,
                ) { read(!reading) }
                Box {
                    IconTap(Icons.more, "More options") { menu = true }
                    PopupMenu(
                        menu, { menu = false },
                        listOfNotNull(
                            if (note.pdf > 0) {
                                null
                            } else {
                                "Search" to {
                                    find = ""
                                    found = 0
                                }
                            },
                            (if (pens.fingerDrawing) "Turn off finger drawing" else "Turn on finger drawing") to {
                                pens.fingerDrawing = !pens.fingerDrawing
                                pens.save()
                            },
                            (if (note.favourite) "Remove from favourites" else "Add to favourites") to {
                                note = note.copy(favourite = !note.favourite)
                                if (!note.isBlank) store.put(note)
                            },
                            "Share" to { shareNotes(context, store, listOf(note)) },
                            "Move to folder" to { moving = true },
                            "Delete" to { if (note.isBlank) close() else deleting = true },
                        ),
                    )
                }
            }
        }
        if (!reading) {
            PenBar(
                tool, pens, settings.shownTools, undo.isNotEmpty(), redo.isNotEmpty(), ::switchTo,
                undo = { undo.removeLastOrNull()?.let { redo.add(Step(rich, ink)); restore(it) } },
                redo = { redo.removeLastOrNull()?.let { undo.add(Step(rich, ink)); restore(it) } },
            )
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val runs = compress(rich.styles)
            // The page grows below the last handwriting so there is always room to carry on.
            val inkBottom = (ink.maxOfOrNull { it.bottom } ?: 0f) / PAGE_WIDTH
            // A page shown smaller than the window is taller, so more of it fits.
            val tall = maxHeight / minOf(zoom.scale, 1f)
            val pageHeight = if (ink.isEmpty()) tall else maxOf(tall, maxWidth * inkBottom + maxHeight * 0.6f)
            // A very long PDF is drawn a little narrower, as a page has a greatest height.
            val pdfWidth = pages?.let { minOf(constraints.maxWidth, (250_000f * PAGE_WIDTH / it.length).toInt()) }
            val viewport = constraints.maxHeight

            Box(
                Modifier.fillMaxSize().clipToBounds()
                    .background(if (zoom.scale < 1f) Colors.offPage else Colors.screen)
                    .zoomGestures(zoom, scroll, tool == Tool.Text || reading || !pens.fingerDrawing),
            ) {
            Column(
                Modifier
                    .layout { measurable, constraints ->
                        val height = (constraints.maxHeight / minOf(zoom.scale, 1f)).roundToInt()
                        val page = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                        layout(constraints.maxWidth, constraints.maxHeight) { page.place(0, 0) }
                    }
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = zoom.left
                        translationY = zoom.top
                    }
                    .fillMaxSize().background(Colors.screen).verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val width = if (pdfWidth == null) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.width(with(LocalDensity.current) { pdfWidth.toDp() })
                }
                InkPage(
                    tool, pens, ink, selected,
                    readOnly = reading,
                    onPen = {
                        tool = Tool.Pen
                        panel = null
                        focusManager.clearFocus()
                    },
                    onStrokes = {
                        toolPanel = false
                        applyInk(it)
                    },
                    onSelect = { selected = it },
                    modifier = width,
                ) {
                    if (pages != null && pdfWidth != null) {
                        PdfView(pages, scroll, viewport, pdfWidth, zoom.settled)
                    } else if (note.pdf > 0) {
                        Text(
                            "This PDF cannot be opened.", Modifier.fillMaxWidth().padding(24.dp),
                            Colors.textGrey, fontSize = 15.sp, textAlign = TextAlign.Center,
                        )
                    } else {
                        BasicTextField(
                            rich.value, ::onType,
                            Modifier.fillMaxWidth().heightIn(min = pageHeight)
                                .drawBehind {
                                    val unit = size.width / PAGE_WIDTH
                                    drawTemplate(note.template, unit, 12.dp.toPx())
                                    if (note.splitPages) drawPageBreaks(unit, note.landscape)
                                }
                                .padding(horizontal = 15.dp, vertical = 12.dp)
                                .pointerInput(Unit) {
                                    // Tapping a checklist box ticks it, without moving the cursor.
                                    // In Reading mode, tapping a link opens it.
                                    awaitEachGesture {
                                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                                        val box = boxAt(layout, down.position, 10.dp.toPx())
                                        val link = if (box == null && reading && settings.showLinks) {
                                            linkAt(layout, down.position, currentLinks)
                                        } else {
                                            null
                                        }
                                        if (box == null && link == null) return@awaitEachGesture
                                        down.consume()
                                        val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
                                        up.consume()
                                        if (box != null) tick(box) else if (link != null) openLink(context, link)
                                    }
                                }
                                .focusRequester(focus),
                            enabled = tool == Tool.Text && !reading,
                            textStyle = TextStyle(
                                Colors.text, fontSize = note.textSize.sp, fontFamily = AppFont,
                                textAlign = listOf(TextAlign.Left, TextAlign.Center, TextAlign.Right)[note.align],
                            ),
                            onTextLayout = { layout = it },
                            visualTransformation = VisualTransformation {
                                val marked = AnnotatedString.Builder(annotate(it.text, runs))
                                if (settings.showLinks) {
                                    for (link in links) {
                                        if (link.kind == LinkKind.Sum || link.end > it.text.length) continue
                                        val style = SpanStyle(color = Colors.link, textDecoration = TextDecoration.Underline)
                                        marked.addStyle(style, link.start, link.end)
                                    }
                                }
                                matches.forEachIndexed { i, at ->
                                    val end = at + (find?.length ?: 0)
                                    if (end <= it.text.length) {
                                        val strength = if (i == found) 0.9f else 0.4f
                                        marked.addStyle(SpanStyle(background = Colors.accent.copy(alpha = strength)), at, end)
                                    }
                                }
                                TransformedText(marked.toAnnotatedString(), OffsetMapping.Identity)
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            cursorBrush = SolidColor(Colors.accent),
                        )
                    }
                }
            }
            }
            if (!settings.hideScrollBar && scroll.maxValue != Int.MAX_VALUE && (scroll.maxValue > 0 || zoom.scale > 1f)) {
                Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(8.dp)) {
                    // Measured on screen: the whole page, and how far down it the window is.
                    val room = size.height / minOf(zoom.scale, 1f)
                    val total = (room + scroll.maxValue) * zoom.scale
                    val above = scroll.value * zoom.scale - zoom.top
                    val thumb = (size.height * size.height / total).coerceAtLeast(32.dp.toPx())
                    val top = (size.height - thumb) * (above / (total - size.height).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    drawRoundRect(
                        Colors.divider, Offset(size.width - 5.dp.toPx(), top), Size(3.dp.toPx(), thumb),
                        CornerRadius(2.dp.toPx()),
                    )
                }
            }
            ZoomFigure(zoom, Modifier.align(Alignment.TopEnd).padding(14.dp))
            panel?.let { open ->
                FormatPanel(
                    open, current, current.size ?: note.textSize, note.align,
                    close = { panel = null },
                    format = ::format,
                    pickSize = { size -> format { it.copy(size = size.takeIf { s -> s != note.textSize }) } },
                    pickAlign = { save(note.copy(align = it)) },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                )
            }
            if (toolPanel) {
                ToolPanel(
                    tool, pens,
                    close = { toolPanel = false; pens.save() },
                    eraseAll = {
                        if (ink.isNotEmpty()) applyInk(emptyList())
                        toolPanel = false
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                )
            }
            if (selected.isNotEmpty()) {
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                    Arrangement.spacedBy(12.dp),
                ) {
                    Pill("Delete") {
                        applyInk(ink.filterIndexed { i, _ -> i !in selected })
                        selected = emptySet()
                    }
                    Pill("Done") { selected = emptySet() }
                }
            }
        }
        if (tool == Tool.Text && find == null && note.pdf == 0) {
            // Buttons for what was found in the text. Without action icons, only for the link the cursor is in.
            val offered = if (settings.actionIcons) {
                links.take(12)
            } else {
                links.filter { it.kind != LinkKind.Sum && rich.selection.start in it.start..it.end }
            }
            if (offered.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    Arrangement.spacedBy(8.dp),
                ) {
                    for (link in offered) Pill(link.label()) { act(link) }
                }
            }
            // As in the original, the format bar comes and goes with the keyboard.
            if (!reading && keyboard) {
                FormatBar(
                    current, current.size ?: note.textSize, note.align, rich.canOutdent(), panel,
                    togglePanel = { panel = if (panel == it) null else it },
                    format = ::format,
                    checklist = { apply(rich.toggleChecklist()) },
                    numbers = { apply(rich.toggleNumbers()) },
                    bullets = { apply(rich.toggleBullets()) },
                    indent = { apply(rich.indent()) },
                    outdent = { apply(rich.outdent()) },
                )
            }
        }
    }

    if (moving) {
        FolderPicker(store, { moving = false }) {
            val moved = note.copy(folderId = it)
            if (moved.isBlank) note = moved else save(moved)
        }
    }
    if (deleting) {
        Confirm("Move 1 note to the Recycle bin?", "Move to Recycle bin", { deleting = false }, {
            store.bin(listOf(note.id))
            close()
        })
    }
    if (asking) {
        Confirm(
            "Save the changes to this note?", "Save", { asking = false }, close,
            cancel = "Discard", onCancel = ::discard,
        )
    }
}

private fun Found.label(): String {
    val label = when (kind) {
        LinkKind.Web -> "Open $text"
        LinkKind.Email -> "Email $text"
        LinkKind.Phone -> "Call $text"
        LinkKind.Sum -> "= $result"
    }
    return if (label.length > 30) label.take(29) + "…" else label
}

/** The link under [spot], if there is one. */
private fun linkAt(layout: TextLayoutResult?, spot: Offset, links: List<Found>): Found? {
    if (layout == null) return null
    val length = layout.layoutInput.text.length
    return links.firstOrNull { link ->
        link.kind != LinkKind.Sum && (link.start until minOf(link.end, length)).any { layout.getBoundingBox(it).contains(spot) }
    }
}

/** The position of the checklist box under [spot], if there is one. */
private fun boxAt(layout: TextLayoutResult?, spot: Offset, slack: Float): Int? {
    if (layout == null) return null
    val text = layout.layoutInput.text.text
    val start = layout.getLineStart(layout.getLineForVerticalPosition(spot.y))
    if (start > 0 && text[start - 1] != '\n') return null
    var at = start
    while (at < text.length && text[at] == ' ') at++
    if (at >= text.length || text[at] !in "☐☑") return null
    return at.takeIf { layout.getBoundingBox(it).inflate(slack).contains(spot) }
}

@Composable
fun Field(
    value: String,
    change: (String) -> Unit,
    hint: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDone: (() -> Unit)? = null,
) {
    BasicTextField(
        value, change, modifier.padding(horizontal = 4.dp),
        enabled = enabled,
        textStyle = style,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = if (onDone != null) ImeAction.Search else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onSearch = { onDone?.invoke() }),
        cursorBrush = SolidColor(Colors.accent),
        decorationBox = { field ->
            Box {
                if (value.isEmpty()) Text(hint, style = style.copy(color = Colors.textGrey))
                field()
            }
        },
    )
}
