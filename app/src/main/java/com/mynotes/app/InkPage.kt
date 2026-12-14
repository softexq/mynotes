package com.mynotes.app

import android.view.InputDevice
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

enum class Tool { Text, Pen, Highlighter, Eraser, Select }

private val PointerInputChange.isPen get() = type == PointerType.Stylus || type == PointerType.Eraser

/**
 * The page: [content] (the typed text) with the handwriting drawn over it.
 * An S Pen always draws. A finger draws only when finger drawing is turned on; otherwise it scrolls.
 */
@Composable
fun InkPage(
    tool: Tool,
    settings: ToolSettings,
    strokes: List<InkStroke>,
    selected: Set<Int>,
    readOnly: Boolean,
    onPen: () -> Unit,
    onStrokes: (List<InkStroke>) -> Unit,
    onSelect: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val currentTool by rememberUpdatedState(tool)
    val locked by rememberUpdatedState(readOnly)
    val currentStrokes by rememberUpdatedState(strokes)
    val currentSelected by rememberUpdatedState(selected)
    val penStarted by rememberUpdatedState(onPen)
    val commit by rememberUpdatedState(onStrokes)
    val select by rememberUpdatedState(onSelect)

    // What is being drawn right now; `tick` tells the top layer to redraw.
    val live = remember { ArrayList<Float>() }
    var liveStroke by remember { mutableStateOf<InkStroke?>(null) }
    var loop by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var eraser by remember { mutableStateOf<Offset?>(null) }
    var preview by remember { mutableStateOf<List<InkStroke>?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    val view = LocalView.current
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 30) view.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER)
    }

    fun clearLive() {
        live.clear()
        liveStroke = null
        loop = emptyList()
        eraser = null
        preview = null
        tick++
    }

    Box(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                var down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (locked) return@awaitEachGesture
                if (!down.isPen && (currentTool == Tool.Text || !settings.fingerDrawing)) {
                    // Leave the finger to scrolling and typing, but still notice a pen landing next to it.
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pen = event.changes.firstOrNull { it.isPen && it.changedToDownIgnoreConsumed() }
                        if (pen != null) {
                            down = pen
                            break
                        }
                        if (event.changes.none { it.pressed }) return@awaitEachGesture
                    }
                }
                down.consume()

                val unit = size.width / PAGE_WIDTH
                val pen = down.isPen
                var active = currentTool
                if (active == Tool.Text) {
                    active = Tool.Pen
                    penStarted()
                }
                // The S Pen's side button erases while held.
                if (down.type == PointerType.Eraser || (pen && currentEvent.buttons.isPrimaryPressed)) active = Tool.Eraser

                val start = down.position / unit
                val before = currentStrokes
                val kind = if (active == Tool.Highlighter) settings.markKind else settings.penKind
                var moving = false
                var lasso = listOf<Offset>()

                fun sample(position: Offset, pressure: Float) {
                    val at = position / unit
                    val force = if (pen) pressure.coerceIn(0f, 1f) else 0.5f
                    when (active) {
                        Tool.Pen, Tool.Highlighter -> {
                            if (kind.isStraight && live.size >= 6) repeat(3) { live.removeAt(live.lastIndex) }
                            live.add(at.x)
                            live.add(at.y)
                            live.add(force)
                        }
                        Tool.Eraser -> {
                            eraser = at
                            erase(
                                preview ?: before, at.x, at.y, settings.eraserRadius,
                                settings.strokeEraser, settings.highlighterOnly,
                            )?.let { preview = it }
                        }
                        Tool.Select -> if (moving) {
                            val delta = at - start
                            preview = before.mapIndexed { i, s -> if (i in currentSelected) s.moved(delta.x, delta.y) else s }
                        } else {
                            lasso = lasso + at
                            loop = lasso
                        }
                        Tool.Text -> Unit
                    }
                }

                fun show() {
                    if (active == Tool.Pen || active == Tool.Highlighter) {
                        liveStroke = settings.stroke(active == Tool.Highlighter, live.toFloatArray())
                    }
                    tick++
                }

                if (active == Tool.Select) {
                    if (currentSelected.isNotEmpty()) {
                        val box = bounds(before.filterIndexed { i, _ -> i in currentSelected })
                        moving = start.x in box[0]..box[2] && start.y in box[1]..box[3]
                    }
                    if (!moving) select(emptySet())
                }
                sample(down.position, down.pressure)
                show()

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val fingers = event.changes.filter { it.pressed }
                    event.changes.forEach { it.consume() }

                    if (!pen && fingers.size >= 2) {
                        // Two fingers move and zoom the page (see Zoom.kt). What was being drawn is dropped.
                        clearLive()
                        do {
                            val next = awaitPointerEvent(PointerEventPass.Initial)
                            next.changes.forEach { it.consume() }
                        } while (next.changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                    if (!change.pressed) break
                    change.historical.forEach { sample(it.position, change.pressure) }
                    sample(change.position, change.pressure)
                    show()
                }

                when (active) {
                    Tool.Pen, Tool.Highlighter -> if (live.isNotEmpty()) {
                        commit(before + settings.stroke(active == Tool.Highlighter, densify(live)))
                    }
                    Tool.Eraser -> preview?.let { commit(it) }
                    Tool.Select -> if (moving) {
                        preview?.let { commit(it) }
                    } else if (lasso.size > 2) {
                        select(lassoed(before, lasso))
                    }
                    Tool.Text -> Unit
                }
                clearLive()
            }
        }
    ) {
        content()
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val unit = size.width / PAGE_WIDTH
            val shown = preview ?: strokes
            shown.forEach { drawInk(it, unit) }
            if (selected.isNotEmpty()) {
                val box = bounds(shown.filterIndexed { i, _ -> i in selected })
                drawRect(
                    Colors.accent,
                    Offset(box[0] * unit, box[1] * unit),
                    Size((box[2] - box[0]) * unit, (box[3] - box[1]) * unit),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
                )
            }
        }
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            tick.let { }
            val unit = size.width / PAGE_WIDTH
            liveStroke?.let { drawInk(it, unit) }
            eraser?.let {
                drawCircle(Colors.textGrey, settings.eraserRadius * unit, it * unit, style = Stroke(1.dp.toPx()))
            }
            if (loop.size > 1) {
                val path = Path()
                path.moveTo(loop[0].x * unit, loop[0].y * unit)
                loop.forEach { path.lineTo(it.x * unit, it.y * unit) }
                drawPath(
                    path, Colors.accent,
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
                )
            }
        }
    }
}
