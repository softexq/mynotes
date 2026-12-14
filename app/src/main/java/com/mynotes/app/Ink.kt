package com.mynotes.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sin

/** Ink coordinates are in page units: the page is always this wide. */
const val PAGE_WIDTH = 1000f

enum class PenKind(val label: String) {
    Fountain("Fountain pen"),
    Calligraphy("Calligraphy pen"),
    Ball("Pen"),
    Pencil("Pencil"),
    Brush("Brush"),
    Highlighter("Highlighter"),
    StraightHighlighter("Straight highlighter"),
    Marker("Marker pen"),
    StraightMarker("Straight marker");

    val isMarker get() = ordinal >= Highlighter.ordinal
    val isStraight get() = this == StraightHighlighter || this == StraightMarker
}

/** One pen movement. [points] holds x, y, pressure for each sample. */
class InkStroke(val kind: PenKind, val color: Int, val width: Float, val alpha: Float, val points: FloatArray) {
    val count get() = points.size / 3
    fun x(i: Int) = points[i * 3]
    fun y(i: Int) = points[i * 3 + 1]
    fun pressure(i: Int) = points[i * 3 + 2]
    val bottom by lazy { (0 until count).maxOfOrNull { y(it) } ?: 0f }

    fun withPoints(changed: FloatArray) = InkStroke(kind, color, width, alpha, changed)
    fun moved(dx: Float, dy: Float) = withPoints(
        FloatArray(points.size) { points[it] + when (it % 3) { 0 -> dx; 1 -> dy; else -> 0f } }
    )
}

private fun InkStroke.widthAt(i: Int): Float {
    val p = (pressure(i) + pressure(i - 1)) / 2
    return width * when (kind) {
        PenKind.Fountain -> 0.5f + p
        PenKind.Calligraphy -> 0.35f + 1.3f * abs(sin(atan2(y(i) - y(i - 1), x(i) - x(i - 1)) - 0.785f))
        PenKind.Pencil -> 0.7f + 0.4f * p
        PenKind.Brush -> 0.2f + 2.2f * p
        else -> 1f
    }
}

/** [unit] is the number of pixels in one page unit. */
fun DrawScope.drawInk(stroke: InkStroke, unit: Float) {
    if (stroke.count == 0) return
    val color = Color(stroke.color).copy(alpha = stroke.alpha)
    fun point(i: Int) = Offset(stroke.x(i) * unit, stroke.y(i) * unit)
    if (stroke.kind.isMarker) {
        // One path, so a see-through marker does not darken where its samples overlap.
        val path = Path()
        path.moveTo(point(0).x, point(0).y)
        for (i in 0 until stroke.count) path.lineTo(point(i).x + 0.1f, point(i).y)
        val flat = stroke.kind == PenKind.Highlighter || stroke.kind == PenKind.StraightHighlighter
        val style = Stroke(stroke.width * unit, cap = if (flat) StrokeCap.Butt else StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(path, color, style = style)
    } else if (stroke.count == 1) {
        drawCircle(color, stroke.width * unit / 2, point(0))
    } else {
        for (i in 1 until stroke.count) {
            drawLine(color, point(i - 1), point(i), stroke.widthAt(i) * unit, StrokeCap.Round)
        }
    }
}

/** Adds samples so none are far apart, which lets the eraser cut a stroke anywhere. */
fun densify(points: List<Float>, gap: Float = 4f): FloatArray {
    val out = ArrayList<Float>(points.size)
    for (i in points.indices step 3) {
        if (i > 0) {
            val steps = ceil(hypot(points[i] - points[i - 3], points[i + 1] - points[i - 2]) / gap).toInt()
            for (s in 1 until steps) {
                val t = s.toFloat() / steps
                for (k in 0..2) out.add(points[i - 3 + k] + (points[i + k] - points[i - 3 + k]) * t)
            }
        }
        for (k in 0..2) out.add(points[i + k])
    }
    return out.toFloatArray()
}

/** Returns the ink left after erasing around a spot, or null if nothing was touched. */
fun erase(
    strokes: List<InkStroke>,
    x: Float,
    y: Float,
    radius: Float,
    wholeStrokes: Boolean,
    highlighterOnly: Boolean,
): List<InkStroke>? {
    var changed = false
    val result = ArrayList<InkStroke>(strokes.size)
    for (stroke in strokes) {
        val reach = radius + stroke.width / 2
        fun hit(i: Int) = hypot(stroke.x(i) - x, stroke.y(i) - y) <= reach
        if ((highlighterOnly && !stroke.kind.isMarker) || (0 until stroke.count).none(::hit)) {
            result.add(stroke)
            continue
        }
        changed = true
        if (wholeStrokes) continue
        var start = -1
        for (i in 0..stroke.count) {
            val keep = i < stroke.count && !hit(i)
            if (keep && start < 0) start = i
            if (!keep && start >= 0) {
                if (i - start > 1) result.add(stroke.withPoints(stroke.points.copyOfRange(start * 3, i * 3)))
                start = -1
            }
        }
    }
    return if (changed) result else null
}

private fun inside(polygon: List<Offset>, x: Float, y: Float): Boolean {
    var result = false
    var j = polygon.lastIndex
    for (i in polygon.indices) {
        val a = polygon[i]
        val b = polygon[j]
        if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) result = !result
        j = i
    }
    return result
}

/** Indices of the strokes that are at least half inside the loop. */
fun lassoed(strokes: List<InkStroke>, loop: List<Offset>): Set<Int> = strokes.indices.filter { s ->
    val stroke = strokes[s]
    (0 until stroke.count).count { inside(loop, stroke.x(it), stroke.y(it)) } * 2 >= stroke.count
}.toSet()

/** Left, top, right, bottom of some strokes. */
fun bounds(strokes: List<InkStroke>): FloatArray {
    val box = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
    for (stroke in strokes) for (i in 0 until stroke.count) {
        box[0] = minOf(box[0], stroke.x(i) - stroke.width)
        box[1] = minOf(box[1], stroke.y(i) - stroke.width)
        box[2] = maxOf(box[2], stroke.x(i) + stroke.width)
        box[3] = maxOf(box[3], stroke.y(i) + stroke.width)
    }
    return box
}

fun DataOutputStream.writeInk(strokes: List<InkStroke>) {
    writeInt(strokes.size)
    for (stroke in strokes) {
        writeInt(stroke.kind.ordinal)
        writeInt(stroke.color)
        writeFloat(stroke.width)
        writeFloat(stroke.alpha)
        writeInt(stroke.points.size)
        for (value in stroke.points) writeFloat(value)
    }
}

fun DataInputStream.readInk(): List<InkStroke> = List(readInt()) {
    val kind = PenKind.entries[readInt()]
    val color = readInt()
    val width = readFloat()
    val alpha = readFloat()
    InkStroke(kind, color, width, alpha, FloatArray(readInt()) { readFloat() })
}
