package com.mynotes.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class Pattern { None, Lines, Grid, Dots }

/** A page background. [spacing] is in page units. */
class Template(val label: String, val pattern: Pattern, val spacing: Float)

/** Saved notes hold a position in this list, so only add to the end. */
val Templates = listOf(
    Template("Blank", Pattern.None, 0f),
    Template("Narrow lines", Pattern.Lines, 67f),
    Template("Medium lines", Pattern.Lines, 96f),
    Template("Wide lines", Pattern.Lines, 158f),
    Template("Small grid", Pattern.Grid, 67f),
    Template("Medium grid", Pattern.Grid, 96f),
    Template("Large grid", Pattern.Grid, 157f),
    Template("Small dots", Pattern.Dots, 88f),
    Template("Medium dots", Pattern.Dots, 112f),
)

/** A4 in page units, upright and on its side. */
fun pageLength(landscape: Boolean) = if (landscape) PAGE_WIDTH / 1.414f else PAGE_WIDTH * 1.414f

/** [unit] is pixels per page unit. Ruled lines start [top] pixels down, level with the typed text. */
fun DrawScope.drawTemplate(index: Int, unit: Float, top: Float = 0f) {
    val template = Templates.getOrNull(index) ?: return
    val step = template.spacing * unit
    if (step <= 1f) return
    val color = Colors.paperLine
    val thin = 1f.coerceAtLeast(unit)
    when (template.pattern) {
        Pattern.None -> Unit
        Pattern.Lines, Pattern.Grid -> {
            var y = top + step
            while (y < size.height) {
                drawLine(color, Offset(0f, y), Offset(size.width, y), thin)
                y += step
            }
            if (template.pattern == Pattern.Grid) {
                var x = step / 2
                while (x < size.width) {
                    drawLine(color, Offset(x, 0f), Offset(x, size.height), thin)
                    x += step
                }
            }
        }
        Pattern.Dots -> {
            var y = step / 2
            while (y < size.height) {
                var x = step / 2
                while (x < size.width) {
                    drawCircle(Colors.textGrey, thin * 1.6f, Offset(x, y))
                    x += step
                }
                y += step
            }
        }
    }
}

/** The bands that show where one page ends and the next begins. */
fun DrawScope.drawPageBreaks(unit: Float, landscape: Boolean) {
    val page = pageLength(landscape) * unit
    var y = page
    while (y < size.height) {
        drawRect(Colors.pageBreak, Offset(0f, y - 4.dp.toPx()), Size(size.width, 8.dp.toPx()))
        y += page
    }
}

@Composable
fun TemplateGrid(selected: Int, pick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp)) {
        for (row in Templates.indices.chunked(3)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                for (i in row) {
                    Box(
                        Modifier.weight(1f).aspectRatio(277f / 390f).background(Color.Black)
                            .border(if (i == selected) 2.dp else 0.5.dp, if (i == selected) Colors.text else Colors.chipBorder)
                            .semantics { contentDescription = Templates[i].label }
                            .clickable { pick(i) },
                    ) {
                        Canvas(Modifier.fillMaxSize().clipToBounds()) { drawTemplate(i, size.width / PAGE_WIDTH) }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
