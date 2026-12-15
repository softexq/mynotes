package com.mynotes.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Style of one character. A null color or size means the note's default. */
data class CharStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val color: Int? = null,
    val highlight: Int? = null,
    val size: Int? = null,
)

val Plain = CharStyle()

/** Stretch of equally styled text, as saved in the file. */
/**
 * The size a note's text is shown at, against the size number it carries. Measured on the same note in the original,
 * whose letters are 4% smaller than 17 would give while its lines are as far apart.
 */
const val TEXT_SCALE = 0.96f

/** The distance between lines that matches the original at the usual size, as a part of the letter size. */
const val LINE_SPACING = 1.36f

data class StyleRun(val start: Int, val end: Int, val style: CharStyle)

fun expand(runs: List<StyleRun>, length: Int): List<CharStyle> {
    val styles = MutableList(length) { Plain }
    for (run in runs) {
        for (i in run.start.coerceAtLeast(0) until run.end.coerceAtMost(length)) styles[i] = run.style
    }
    return styles
}

fun compress(styles: List<CharStyle>): List<StyleRun> {
    val runs = mutableListOf<StyleRun>()
    var start = 0
    for (i in 1..styles.size) {
        if (i == styles.size || styles[i] != styles[start]) {
            if (styles[start] != Plain) runs.add(StyleRun(start, i, styles[start]))
            start = i
        }
    }
    return runs
}

private fun CharStyle.toSpan(scale: Float): SpanStyle {
    val lines = listOfNotNull(
        TextDecoration.Underline.takeIf { underline },
        TextDecoration.LineThrough.takeIf { strike },
    )
    val background = highlight?.let { Color(it) }
    val foreground = color?.let { Color(it) }
        ?: if (background != null && background.luminance() > 0.4f) Color.Black else null
    return SpanStyle(
        fontWeight = if (bold) FontWeight.Bold else null,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration = if (lines.isEmpty()) null else TextDecoration.combine(lines),
        color = foreground ?: Color.Unspecified,
        background = background ?: Color.Unspecified,
        fontSize = size?.let { (it * scale).sp } ?: TextUnit.Unspecified,
    )
}

fun annotate(text: String, runs: List<StyleRun>, scale: Float = 1f): AnnotatedString = buildAnnotatedString {
    append(text)
    for (run in runs) {
        val start = run.start.coerceIn(0, text.length)
        val end = run.end.coerceIn(start, text.length)
        if (end > start) addStyle(run.style.toSpan(scale), start, end)
    }
}

/** The text being edited with one style per character. */
data class Rich(val value: TextFieldValue, val styles: List<CharStyle>) {
    val text get() = value.text
    val selection get() = value.selection

    /** Applies what the keyboard did. New characters get [typing]; replaced ones keep their style. */
    fun typed(new: TextFieldValue, typing: CharStyle): Rich {
        val old = text
        val next = new.text
        if (old == next) return Rich(new, styles)
        val maxSuffix = minOf(old.length, next.length - new.selection.max)
        var suffix = 0
        while (suffix < maxSuffix && old[old.length - 1 - suffix] == next[next.length - 1 - suffix]) suffix++
        val maxPrefix = minOf(old.length, next.length) - suffix
        var prefix = 0
        while (prefix < maxPrefix && old[prefix] == next[prefix]) prefix++
        val removedEnd = old.length - suffix
        val style = if (removedEnd > prefix) styles[prefix] else typing
        val inserted = List(next.length - suffix - prefix) { style }
        return Rich(new, styles.subList(0, prefix) + inserted + styles.subList(removedEnd, old.length))
    }

    fun replace(start: Int, end: Int, with: String, style: CharStyle = styles.getOrNull(start) ?: Plain): Rich {
        fun moved(p: Int) = when {
            p < start -> p
            p == start && start != end -> p
            p >= end -> p - (end - start) + with.length
            else -> start + with.length
        }
        val value = TextFieldValue(
            text.replaceRange(start, end, with),
            TextRange(moved(selection.start), moved(selection.end)),
        )
        return Rich(value, styles.subList(0, start) + List(with.length) { style } + styles.subList(end, styles.size))
    }

    fun restyle(change: (CharStyle) -> CharStyle) = copy(
        styles = styles.mapIndexed { i, style -> if (i >= selection.min && i < selection.max) change(style) else style }
    )

    /** Style new text would take at the current selection. */
    fun styleAtCursor(): CharStyle {
        val i = if (selection.collapsed) selection.start - 1 else selection.min
        return styles.getOrNull(i) ?: Plain
    }
}

private val LineStart = Regex("^( *)(• |☐ |☑ |\\d+\\. )?")
private const val INDENT = "    "

private class Line(val start: Int, val indent: String, val marker: String) {
    val isNumber get() = marker.firstOrNull()?.isDigit() == true
    val number get() = marker.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
}

private fun lineAt(text: String, start: Int): Line {
    val match = LineStart.find(text.substring(start).substringBefore('\n'))!!
    return Line(start, match.groupValues[1], match.groupValues[2])
}

private fun Rich.selectedLines(): List<Line> {
    var start = if (selection.min == 0) 0 else text.lastIndexOf('\n', selection.min - 1) + 1
    val lines = mutableListOf(lineAt(text, start))
    while (true) {
        start = text.indexOf('\n', start) + 1
        if (start == 0 || start >= selection.max) return lines
        lines.add(lineAt(text, start))
    }
}

/** Rewrites the indent and marker of every selected line. */
private fun Rich.editLines(edit: (Line, Int) -> String): Rich {
    val lines = selectedLines()
    val heads = lines.mapIndexed { i, line -> edit(line, i) }
    var result = this
    for (i in lines.indices.reversed()) {
        val line = lines[i]
        result = result.replace(line.start, line.start + line.indent.length + line.marker.length, heads[i], Plain)
    }
    return result
}

fun Rich.toggleBullets(): Rich {
    val off = selectedLines().all { it.marker == "• " }
    return editLines { line, _ -> line.indent + if (off) "" else "• " }
}

fun Rich.toggleNumbers(): Rich {
    val lines = selectedLines()
    val off = lines.all { it.isNumber }
    val before = lines.first().start
    val previous = if (before > 0) lineAt(text, text.lastIndexOf('\n', before - 2) + 1) else null
    val first = if (previous?.isNumber == true) previous.number + 1 else 1
    return editLines { line, i -> line.indent + if (off) "" else "${first + i}. " }
}

/** Cycles the selected lines: plain, unchecked box, checked box. */
fun Rich.toggleChecklist(): Rich {
    val lines = selectedLines()
    val marker = when {
        lines.all { it.marker == "☐ " } -> "☑ "
        lines.all { it.marker == "☑ " } -> ""
        else -> "☐ "
    }
    return editLines { line, _ -> line.indent + marker }
}

fun Rich.indent() = editLines { line, _ -> INDENT + line.indent + line.marker }
fun Rich.outdent() = editLines { line, _ -> line.indent.drop(INDENT.length) + line.marker }
fun Rich.canOutdent() = selectedLines().any { it.indent.isNotEmpty() }

/** After Enter: repeats the list marker, or ends the list if the item was left empty. */
fun Rich.continueList(before: Rich): Rich {
    val cursor = selection.start
    val pressedEnter = selection.collapsed && cursor > 0 && text[cursor - 1] == '\n' &&
        text.count { it == '\n' } == before.text.count { it == '\n' } + 1
    if (!pressedEnter) return this
    val start = if (cursor < 2) 0 else text.lastIndexOf('\n', cursor - 2) + 1
    val line = lineAt(text, start)
    val head = line.indent + line.marker
    if (head.isEmpty()) return this
    if (line.marker.isNotEmpty() && start + head.length == cursor - 1) return replace(start, cursor, "")
    val marker = when {
        line.isNumber -> "${line.number + 1}. "
        line.marker == "☑ " -> "☐ "
        else -> line.marker
    }
    return replace(cursor, cursor, line.indent + marker, Plain)
}
