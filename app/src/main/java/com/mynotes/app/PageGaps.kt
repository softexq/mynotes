package com.mynotes.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.unit.sp
import kotlin.math.floor

/**
 * How the original lays out the pages of a text note, measured on it at 1080 px wide; every number is
 * in those pixels and is scaled with the width of the page.
 */
object PageSize {
    /** The band between two pages. */
    const val BAND = 26f

    /** Where the first line of the first page starts, and of every page after it, from the top of the page. */
    const val TOP_FIRST = 98f

    /** Notes brought over from Samsung Notes keep the margin of the original; notes made here start higher. */
    fun topOf(note: Note) = if (note.id.startsWith("sn-") || note.id.startsWith("st-")) TOP_FIRST else TOP_FIRST / 2f
    const val TOP_NEXT = 29f

    /** A line stays on a page only if its bottom is this far above the end of the page, which leaves room for the number. */
    const val BOTTOM = 30f

    /** The text starts this far from the left edge and stops this far from the right one. */
    const val LEFT = 46f
    const val RIGHT = 74f

    /** The number of the page, at the bottom right of it. */
    const val NUMBER_RIGHT = 52f
    const val NUMBER_ABOVE_BAND = 5f
}

/**
 * Where a page ends: blank lines are put in the text there, so that the lines that do not fit on the page
 * start on the next one. They are only shown, never part of the note. [at] is where the next line starts in
 * the note's text, [soft] whether that is in the middle of a paragraph, [lines] how many blank lines.
 */
data class PageGap(val at: Int, val soft: Boolean, val lines: Int) {
    /** Letters put in: a line that was wrapped needs one more to end it. */
    val inserted get() = lines + if (soft) 1 else 0
}

/** The gaps, and where each page starts measured down the text field; pages follow at an even distance. */
data class PagePlan(val gaps: List<PageGap> = emptyList(), val tops: List<Float> = listOf(0f)) {
    val pages get() = tops.size
}

/** Offsets of the note's text against those of the text as shown, with the blank lines in it. */
class GapMapping(private val gaps: List<PageGap>) : OffsetMapping {
    private val starts = IntArray(gaps.size).also {
        var before = 0
        gaps.forEachIndexed { i, gap ->
            it[i] = gap.at + before
            before += gap.inserted
        }
    }

    /** Where [offset] of the note is, after any blank lines that come before it. */
    override fun originalToTransformed(offset: Int): Int {
        var added = 0
        for (gap in gaps) if (gap.at <= offset) added += gap.inserted else break
        return offset + added
    }

    /** Where a letter of the note ends: before the blank lines that follow it. */
    fun endToTransformed(offset: Int): Int {
        var added = 0
        for (gap in gaps) if (gap.at < offset) added += gap.inserted else break
        return offset + added
    }

    override fun transformedToOriginal(offset: Int): Int {
        var removed = 0
        for (i in gaps.indices) {
            if (offset <= starts[i]) break
            removed += minOf(offset - starts[i], gaps[i].inserted)
        }
        return offset - removed
    }
}

/** The text with the blank lines put in; letter styles stay on the letters they belong to. */
fun AnnotatedString.withGaps(gaps: List<PageGap>): AnnotatedString {
    if (gaps.isEmpty()) return this
    val map = GapMapping(gaps)
    val out = StringBuilder(text.length + gaps.sumOf { it.inserted })
    var from = 0
    for (gap in gaps) {
        out.append(text, from, gap.at)
        repeat(gap.inserted) { out.append('\n') }
        from = gap.at
    }
    out.append(text, from, text.length)
    return buildAnnotatedString {
        append(out.toString())
        for (span in spanStyles) {
            // A style that runs over a page break is split, so that it does not colour the blank lines.
            var start = span.start
            for (gap in gaps) {
                if (gap.at > start && gap.at < span.end) {
                    addStyle(span.item, map.originalToTransformed(start), map.endToTransformed(gap.at))
                    start = gap.at
                }
            }
            addStyle(span.item, map.originalToTransformed(start), map.endToTransformed(span.end))
        }
    }
}

/**
 * Works out where the pages of [text] end, from how tall its lines are in [layout] (shown with [shown] in it).
 * A page is as long as an A4 sheet, and a line that does not fit at the bottom starts the next page.
 * Null while [layout] is of some other text.
 */
fun planPages(layout: TextLayoutResult, text: String, shown: List<PageGap>, unit: Float, pageLength: Float, top: Float): PagePlan? {
    if (layout.layoutInput.text.length != text.length + shown.sumOf { it.inserted }) return null
    val map = GapMapping(shown)
    val blank = HashSet<Int>()
    var before = 0
    for (gap in shown) {
        val start = gap.at + before
        val first = start + if (gap.soft) 1 else 0
        for (t in first until start + gap.inserted) blank.add(layout.getLineForOffset(t))
        before += gap.inserted
    }
    class Line(val start: Int, val height: Float)
    val lines = ArrayList<Line>()
    var blankHeight = 0f
    for (i in 0 until layout.lineCount) {
        val height = layout.getLineBottom(i) - layout.getLineTop(i)
        if (i in blank) blankHeight += height else lines.add(Line(map.transformedToOriginal(layout.getLineStart(i)), height))
    }
    if (lines.isEmpty()) return PagePlan()
    // A blank line is as tall as the shortest one of the text, until there is one to measure.
    val blankLine = if (blank.isNotEmpty()) blankHeight / blank.size else lines.minOf { it.height }
    val band = PageSize.BAND * unit
    val next = PageSize.TOP_NEXT * unit
    val bottom = PageSize.BOTTOM * unit

    val gaps = ArrayList<PageGap>()
    val tops = arrayListOf(0f)
    var y = top * unit
    var first = true
    // Pages follow each other at an even distance; a page that came out a little long does not move the rest.
    val stride = pageLength + band
    for (line in lines) {
        if (!first && y + line.height > (tops.size - 1) * stride + pageLength - bottom) {
            val wanted = tops.size * stride + next
            // Whole blank lines only: the next page may start a little higher than it should, but not under the band.
            val count = floor((wanted - y + next * 0.8f) / blankLine).toInt().coerceAtLeast(1)
            gaps.add(PageGap(line.start, line.start > 0 && text[line.start - 1] != '\n', count))
            y += count * blankLine
            tops.add(tops.size * stride)
            first = true
        }
        y += line.height
        first = false
    }
    return PagePlan(gaps, tops)
}

/** The bands between pages, and the number at the bottom right of each page. */
fun DrawScope.drawPages(plan: PagePlan, measurer: TextMeasurer, unit: Float, pageLength: Float) {
    if (plan.pages < 2) return
    val band = PageSize.BAND * unit
    val line = maxOf(1f, unit)
    val style = TextStyle(color = Colors.pageFooter, fontSize = 12.sp, fontFamily = AppFont)
    for (k in plan.tops.indices) {
        val end = plan.tops[k] + pageLength
        if (k + 1 < plan.pages) {
            drawRect(Color(0xFF171717), Offset(0f, end), Size(size.width, band))
            drawRect(Color(0xFF363636), Offset(0f, end + line), Size(size.width, band - 2 * line))
            drawRect(Color(0xFF252525), Offset(0f, end + 2 * line), Size(size.width, band - 4 * line))
        }
        val number = measurer.measure("${k + 1}/${plan.pages}", style)
        drawText(
            number,
            topLeft = Offset(
                size.width - PageSize.NUMBER_RIGHT * unit - number.size.width,
                end - PageSize.NUMBER_ABOVE_BAND * unit - number.firstBaseline,
            ),
        )
    }
}
