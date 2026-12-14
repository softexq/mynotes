package com.mynotes.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.sin

/** The pen, highlighter and eraser choices, remembered between launches. */
class ToolSettings(context: Context) {
    private val prefs = context.getSharedPreferences("tools", Context.MODE_PRIVATE)

    var penKind by mutableStateOf(PenKind.entries[prefs.getInt("penKind", PenKind.Fountain.ordinal)])
    var penSize by mutableIntStateOf(prefs.getInt("penSize", 30))
    var penColor by mutableIntStateOf(prefs.getInt("penColor", 0xFF2FEBD2.toInt()))
    var markKind by mutableStateOf(PenKind.entries[prefs.getInt("markKind", PenKind.Highlighter.ordinal)])
    var markSize by mutableIntStateOf(prefs.getInt("markSize", 50))
    var markOpacity by mutableIntStateOf(prefs.getInt("markOpacity", 45))
    var markColor by mutableIntStateOf(prefs.getInt("markColor", 0xFFF7EB00.toInt()))
    var strokeEraser by mutableStateOf(prefs.getBoolean("strokeEraser", false))
    var eraserSize by mutableIntStateOf(prefs.getInt("eraserSize", 3))
    var highlighterOnly by mutableStateOf(prefs.getBoolean("highlighterOnly", false))
    var fingerDrawing by mutableStateOf(prefs.getBoolean("fingerDrawing", false))

    val eraserRadius get() = 6f + eraserSize * 8f

    fun stroke(marker: Boolean, points: FloatArray) = if (marker) {
        InkStroke(markKind, markColor, 6f + markSize * 0.9f, markOpacity / 100f, points)
    } else {
        InkStroke(penKind, penColor, 1f + penSize * 0.14f, if (penKind == PenKind.Pencil) 0.75f else 1f, points)
    }

    fun save() {
        prefs.edit()
            .putInt("penKind", penKind.ordinal).putInt("penSize", penSize).putInt("penColor", penColor)
            .putInt("markKind", markKind.ordinal).putInt("markSize", markSize)
            .putInt("markOpacity", markOpacity).putInt("markColor", markColor)
            .putBoolean("strokeEraser", strokeEraser).putInt("eraserSize", eraserSize)
            .putBoolean("highlighterOnly", highlighterOnly)
            .putBoolean("fingerDrawing", fingerDrawing)
            .apply()
    }
}

/** hw_toolbar_menu_container: same buttons, same order as the original. */
@Composable
fun PenBar(
    tool: Tool,
    settings: ToolSettings,
    tools: List<BarTool>,
    canUndo: Boolean,
    canRedo: Boolean,
    pick: (Tool) -> Unit,
    undo: () -> Unit,
    redo: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(42.dp).background(Colors.bar),
        Arrangement.SpaceEvenly,
        Alignment.CenterVertically,
    ) {
        BarButton(Icons.keyboard, "Text mode", tool == Tool.Text) { pick(Tool.Text) }
        // Which of these show, and in what order, is chosen in Settings > Customise toolbar.
        for (button in tools) {
            when (button) {
                BarTool.Pen -> BarButton(Icons.pen, "Pen mode", tool == Tool.Pen, swatch = Color(settings.penColor)) {
                    pick(Tool.Pen)
                }
                BarTool.Highlighter -> BarButton(
                    Icons.marker, "Highlighter mode", tool == Tool.Highlighter, swatch = Color(settings.markColor),
                ) { pick(Tool.Highlighter) }
                BarTool.Eraser -> BarButton(Icons.eraser, "Eraser mode", tool == Tool.Eraser) { pick(Tool.Eraser) }
                BarTool.Lasso -> BarButton(Icons.lasso, "Selection mode", tool == Tool.Select) { pick(Tool.Select) }
                BarTool.Undo -> BarButton(Icons.undo, "Undo", tint = if (canUndo) Colors.text else Colors.divider, onClick = undo)
                BarTool.Redo -> BarButton(Icons.redo, "Redo", tint = if (canRedo) Colors.text else Colors.divider, onClick = redo)
            }
        }
    }
}

@Composable
private fun BarButton(
    icon: ImageVector,
    label: String,
    on: Boolean = false,
    tint: Color = Colors.text,
    swatch: Color? = null,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(if (on) Colors.drawerSelected else Color.Transparent)
            .semantics { contentDescription = label }.clickable(onClick = onClick),
        Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint)
        if (swatch != null) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp).size(18.dp, 3.dp).background(swatch))
        }
    }
}

private val InkColors = listOf(
    0xFFC90000, 0xFFFFCB30, 0xFFF7EB00, 0xFF2FEBD2, 0xFF3396FF, 0xFF1447FF, 0xFF9933FF, 0xFFDADADA,
).map { it.toInt() }

/** The settings card that opens when the selected tool is tapped again. */
@Composable
fun ToolPanel(tool: Tool, settings: ToolSettings, close: () -> Unit, eraseAll: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.width(308.dp).clip(RoundedCornerShape(26.dp)).background(Colors.menu)
            .clickable(enabled = false) {}.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val title = when (tool) {
                Tool.Pen -> settings.penKind.label
                Tool.Highlighter -> settings.markKind.label
                else -> "Handwriting eraser"
            }
            Text(title, color = Colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("✕", Modifier.clickable(onClick = close).padding(8.dp), Colors.text, fontSize = 18.sp)
        }
        when (tool) {
            Tool.Pen -> {
                KindRow(PenKind.entries.filter { !it.isMarker }, settings.penKind, settings.penColor) { settings.penKind = it }
                StrokePreview(settings, marker = false)
                Amount(settings.penSize, 1..100) { settings.penSize = it }
                Swatches(settings.penColor) { settings.penColor = it }
            }
            Tool.Highlighter -> {
                KindRow(PenKind.entries.filter { it.isMarker }, settings.markKind, settings.markColor) { settings.markKind = it }
                StrokePreview(settings, marker = true)
                Amount(settings.markSize, 1..100) { settings.markSize = it }
                Text("Opacity", color = Colors.textGrey, fontSize = 13.sp)
                Amount(settings.markOpacity, 10..100) { settings.markOpacity = it }
                Swatches(settings.markColor) { settings.markColor = it }
            }
            else -> {
                Choice("Stroke eraser", settings.strokeEraser) { settings.strokeEraser = true }
                Choice("Area eraser", !settings.strokeEraser) { settings.strokeEraser = false }
                SizePreview(72.dp) { unit -> drawCircle(Colors.textGrey, settings.eraserRadius * unit, style = Stroke(1.dp.toPx())) }
                Amount(settings.eraserSize, 1..10) { settings.eraserSize = it }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Erase highlighter only", color = Colors.text, fontSize = 15.sp)
                    Switch(settings.highlighterOnly, { settings.highlighterOnly = it })
                }
                Text(
                    "Erase all handwriting",
                    Modifier.fillMaxWidth().clickable(onClick = eraseAll).padding(vertical = 10.dp),
                    Colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

/** A box showing how big the tool is on the page. [draw] gets the size of one page unit in pixels. */
@Composable
private fun SizePreview(height: Dp, draw: DrawScope.(unit: Float) -> Unit) {
    // A page is as wide as the window, so the sample comes out the same size as on the page.
    val unit = LocalWindowInfo.current.containerSize.width / PAGE_WIDTH
    Canvas(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(14.dp)).background(Colors.screen)
            .semantics { contentDescription = "Size preview" },
    ) { draw(unit) }
}

/** A sample line in the chosen kind, colour, size and opacity, redrawn as the sliders move. */
@Composable
private fun StrokePreview(settings: ToolSettings, marker: Boolean) {
    SizePreview(64.dp) { unit ->
        val straight = marker && settings.markKind.isStraight
        val inset = 32.dp.toPx()
        val points = (0..30).flatMap { i ->
            val x = inset + i * (size.width - inset * 2) / 30
            val y = size.height / 2 + if (straight) 0f else 7.dp.toPx() * sin(i / 30f * 6.28f)
            listOf(x / unit, y / unit, 0.2f + 0.6f * sin(i / 30f * 3.14f))
        }
        drawInk(settings.stroke(marker, points.toFloatArray()), unit)
    }
}

/** Each kind is shown by a sample line drawn with it. */
@Composable
private fun KindRow(kinds: List<PenKind>, selected: PenKind, color: Int, pick: (PenKind) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        for (kind in kinds) {
            Box(
                Modifier.size(50.dp, 58.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (kind == selected) Colors.drawerSelected else Color.Transparent)
                    .semantics { contentDescription = kind.label }.clickable { pick(kind) },
            ) {
                Canvas(Modifier.size(50.dp, 58.dp)) {
                    val unit = size.width / 100f
                    val points = (0..30).flatMap { i ->
                        val x = 15f + i * 70f / 30
                        val y = if (kind.isStraight) 58f else 58f + 22f * sin(i / 30f * 6.28f)
                        listOf(x, y, 0.2f + 0.6f * sin(i / 30f * 3.14f))
                    }
                    val width = if (kind.isMarker) 18f else 4f
                    drawInk(InkStroke(kind, color, width, if (kind.isMarker) 0.6f else 1f, points.toFloatArray()), unit)
                }
            }
        }
    }
}

@Composable
private fun Amount(value: Int, range: IntRange, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("−", Modifier.clickable { change((value - 1).coerceIn(range)) }.padding(8.dp), Colors.text, fontSize = 22.sp)
        Slider(
            value.toFloat(), { change(it.roundToInt()) }, Modifier.weight(1f).height(32.dp),
            valueRange = range.first.toFloat()..range.last.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = Colors.textGrey, activeTrackColor = Colors.textGrey, inactiveTrackColor = Colors.drawerSelected,
            ),
        )
        Text("$value", Modifier.width(32.dp).padding(start = 6.dp), Colors.text, fontSize = 14.sp)
        Text("+", Modifier.clickable { change((value + 1).coerceIn(range)) }.padding(8.dp), Colors.text, fontSize = 22.sp)
    }
}

@Composable
private fun Swatches(selected: Int, pick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        InkColors.forEachIndexed { i, value ->
            val color = Color(value)
            Box(
                Modifier.size(27.dp).clip(CircleShape).background(color)
                    .semantics { contentDescription = "Ink colour ${i + 1}" }.clickable { pick(value) },
                Alignment.Center,
            ) {
                if (value == selected) {
                    Text("✓", color = if (color.luminance() > 0.5f) Color.Black else Color.White, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, pick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = pick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(on, pick)
        Text(label, color = Colors.text, fontSize = 15.sp)
    }
}
