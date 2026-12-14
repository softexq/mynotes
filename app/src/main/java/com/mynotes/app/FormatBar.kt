package com.mynotes.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Panel { Color, Highlight, Size, Align }

private val TextColors: List<Int?> = listOf(
    0xFFC90000.toInt(), 0xFFFFCB30.toInt(), 0xFFF7EB00.toInt(), 0xFF2FEBD2.toInt(),
    0xFF3396FF.toInt(), 0xFF1447FF.toInt(), 0xFF9933FF.toInt(), null,
)
private val HighlightColors: List<Int?> = listOf(
    null, 0xFFFF3636.toInt(), 0xFFFFB425.toInt(), 0xFFFFF400.toInt(),
    0xFF00EBAD.toInt(), 0xFF0038FF.toInt(), 0xFFAD33FF.toInt(), 0xFFFCFCFC.toInt(),
)
private val DefaultTextSwatch = Color(0xFFDADADA)
private val FontSizes = (10..20).toList() + listOf(22, 24, 26, 28, 30, 32, 36, 40, 48, 64)
private val AlignIcons = listOf(
    Icons.alignLeft to "Align text to left",
    Icons.alignCenter to "Align text to centre",
    Icons.alignRight to "Align text to right",
)

/** rt_toolbar_menu_container: same buttons, same order as the original. */
@Composable
fun FormatBar(
    style: CharStyle,
    size: Int,
    align: Int,
    canOutdent: Boolean,
    panel: Panel?,
    togglePanel: (Panel) -> Unit,
    format: ((CharStyle) -> CharStyle) -> Unit,
    checklist: () -> Unit,
    numbers: () -> Unit,
    bullets: () -> Unit,
    indent: () -> Unit,
    outdent: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(42.dp).background(Colors.bar)
            .horizontalScroll(rememberScrollState()).padding(horizontal = 7.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(Icons.checkbox, "Checklist", onClick = checklist)
        SwatchButton("Font colour", style.color?.let { Color(it) } ?: DefaultTextSwatch, panel == Panel.Color) {
            togglePanel(Panel.Color)
        }
        SwatchButton("Font background", style.highlight?.let { Color(it) } ?: Color.Black, panel == Panel.Highlight) {
            togglePanel(Panel.Highlight)
        }
        ToolButton("Font size", panel == Panel.Size, onClick = { togglePanel(Panel.Size) }) {
            Text("$size▾", color = Colors.text, fontSize = 16.sp)
        }
        ToolButton("Bold", style.bold, onClick = { val on = !style.bold; format { it.copy(bold = on) } }) {
            Text("B", color = Colors.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        ToolButton("Italic", style.italic, onClick = { val on = !style.italic; format { it.copy(italic = on) } }) {
            Text("I", color = Colors.text, fontSize = 19.sp, fontStyle = FontStyle.Italic)
        }
        ToolButton("Underline", style.underline, onClick = { val on = !style.underline; format { it.copy(underline = on) } }) {
            Text("U", color = Colors.text, fontSize = 19.sp, textDecoration = TextDecoration.Underline)
        }
        ToolButton("Strikethrough", style.strike, onClick = { val on = !style.strike; format { it.copy(strike = on) } }) {
            Text("T", color = Colors.text, fontSize = 19.sp, textDecoration = TextDecoration.LineThrough)
        }
        IconButton(Icons.numbers, "Numbered list", onClick = numbers)
        IconButton(Icons.bullets, "Bullet points", onClick = bullets)
        IconButton(AlignIcons[align].first, "Align text", panel == Panel.Align) { togglePanel(Panel.Align) }
        IconButton(Icons.indent, "Indent", onClick = indent)
        IconButton(Icons.outdent, "Outdent", tint = if (canOutdent) Colors.text else Colors.divider, onClick = outdent)
    }
}

@Composable
private fun ToolButton(label: String, on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.width(46.8.dp).height(36.dp).semantics { contentDescription = label }
            .clickable(onClick = onClick),
        Alignment.Center,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(if (on) Colors.drawerSelected else Color.Transparent),
            Alignment.Center,
        ) { content() }
    }
}

@Composable
private fun IconButton(
    icon: ImageVector,
    label: String,
    on: Boolean = false,
    tint: Color = Colors.text,
    onClick: () -> Unit,
) = ToolButton(label, on, onClick) { Icon(icon, null, Modifier.size(22.dp), tint) }

@Composable
private fun SwatchButton(label: String, swatch: Color, on: Boolean, onClick: () -> Unit) =
    ToolButton(label, on, onClick) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("T", color = Colors.text, fontSize = 15.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.size(17.dp, 3.dp).background(swatch).border(0.5.dp, Colors.textGrey))
        }
    }

/** The pop-up shown above the bar. It does not take focus, so the keyboard stays open. */
@Composable
fun FormatPanel(
    panel: Panel,
    style: CharStyle,
    size: Int,
    align: Int,
    close: () -> Unit,
    format: ((CharStyle) -> CharStyle) -> Unit,
    pickSize: (Int) -> Unit,
    pickAlign: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (panel) {
        Panel.Color -> ColorPanel("Font colour", TextColors, style.color, DefaultTextSwatch, close, modifier) { color ->
            format { it.copy(color = color) }
        }
        Panel.Highlight -> ColorPanel("Font background", HighlightColors, style.highlight, Color.Black, close, modifier) { color ->
            format { it.copy(highlight = color) }
        }
        Panel.Size -> {
            val list = rememberLazyListState((FontSizes.indexOf(size) - 1).coerceAtLeast(0))
            LazyColumn(modifier.width(105.dp).height(208.dp).clip(RoundedCornerShape(26.dp)).background(Colors.menu), list) {
                items(FontSizes) { value ->
                    Row(
                        Modifier.fillMaxWidth().height(49.dp).clickable { pickSize(value); close() }.padding(horizontal = 24.dp),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically,
                    ) {
                        val color = if (value == size) Colors.accent else Colors.text
                        Text("$value", color = color, fontSize = 17.sp)
                        if (value == size) Text("✓", color = color, fontSize = 17.sp)
                    }
                }
            }
        }
        Panel.Align -> Row(
            modifier.clip(CircleShape).background(Colors.bar).padding(horizontal = 12.dp, vertical = 8.dp),
            Arrangement.spacedBy(6.dp),
        ) {
            AlignIcons.forEachIndexed { i, (icon, label) ->
                Box(
                    Modifier.size(34.dp).clip(CircleShape)
                        .background(if (i == align) Colors.drawerSelected else Color.Transparent)
                        .clickable { pickAlign(i); close() },
                    Alignment.Center,
                ) { Icon(icon, label, Modifier.size(22.dp), Colors.text) }
            }
        }
    }
}

@Composable
private fun ColorPanel(
    title: String,
    colors: List<Int?>,
    selected: Int?,
    none: Color,
    close: () -> Unit,
    modifier: Modifier,
    pick: (Int?) -> Unit,
) {
    Column(
        modifier.width(308.dp).clip(RoundedCornerShape(26.dp)).background(Colors.bar).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(60.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(title, color = Colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("✕", Modifier.clickable(onClick = close).padding(8.dp), Colors.text, fontSize = 18.sp)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            colors.forEachIndexed { i, value ->
                val swatch = value?.let { Color(it) } ?: none
                Box(
                    Modifier.size(27.dp).clip(CircleShape).background(swatch)
                        .semantics { contentDescription = "$title ${i + 1}" }
                        .clickable { pick(value) },
                    Alignment.Center,
                ) {
                    if (value == selected) {
                        Text("✓", color = if (swatch.luminance() > 0.5f) Color.Black else Color.White, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}
