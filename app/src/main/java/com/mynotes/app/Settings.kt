package com.mynotes.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The buttons of the handwriting bar that can be moved or removed. Text mode always stays first. */
enum class BarTool(val label: String, val icon: ImageVector) {
    Pen("Pen", Icons.pen),
    Highlighter("Highlighter", Icons.marker),
    Eraser("Eraser", Icons.eraser),
    Lasso("Selection", Icons.lasso),
    Undo("Undo", Icons.undo),
    Redo("Redo", Icons.redo),
}

/** Everything on the Settings screens. Defaults are the original's. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoSave by mutableStateOf(prefs.getBoolean("autoSave", true))
    var showLinks by mutableStateOf(prefs.getBoolean("showLinks", true))
    var actionIcons by mutableStateOf(prefs.getBoolean("actionIcons", true))
    var hideScrollBar by mutableStateOf(prefs.getBoolean("hideScrollBar", false))
    var hideNavBar by mutableStateOf(prefs.getBoolean("hideNavBar", false))
    var blockBack by mutableStateOf(prefs.getBoolean("blockBack", false))

    // The style new notes start with.
    var splitPages by mutableStateOf(prefs.getBoolean("splitPages", true))
    var landscape by mutableStateOf(prefs.getBoolean("landscape", false))
    var template by mutableIntStateOf(prefs.getInt("template", 0))

    var toolOrder by mutableStateOf(savedOrder())
    var hiddenTools by mutableStateOf(prefs.getString("hiddenTools", "").orEmpty().split(',').mapNotNull(::tool).toSet())

    val shownTools get() = toolOrder.filter { it !in hiddenTools }

    private fun tool(name: String) = BarTool.entries.firstOrNull { it.name == name }

    private fun savedOrder(): List<BarTool> {
        val saved = prefs.getString("toolOrder", "").orEmpty().split(',').mapNotNull(::tool)
        return saved + (BarTool.entries - saved.toSet())
    }

    fun change(edit: Settings.() -> Unit) {
        edit()
        prefs.edit()
            .putBoolean("autoSave", autoSave).putBoolean("showLinks", showLinks).putBoolean("actionIcons", actionIcons)
            .putBoolean("hideScrollBar", hideScrollBar).putBoolean("hideNavBar", hideNavBar).putBoolean("blockBack", blockBack)
            .putBoolean("splitPages", splitPages).putBoolean("landscape", landscape).putInt("template", template)
            .putString("toolOrder", toolOrder.joinToString(",") { it.name })
            .putString("hiddenTools", hiddenTools.joinToString(",") { it.name })
            .apply()
    }
}

/** A screen with a back arrow, a title and scrolling content. */
@Composable
fun SubPage(
    title: String,
    close: () -> Unit,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Icons.back, "Navigate up", onClick = close)
            Text(title, Modifier.weight(1f).padding(start = 4.dp), Colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            trailing()
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** A rounded group of rows with an optional heading. */
@Composable
fun Section(label: String?, content: @Composable ColumnScope.() -> Unit) {
    if (label != null) {
        Text(
            label, Modifier.padding(start = 28.dp, top = 14.dp, bottom = 7.dp), Colors.textGrey,
            fontSize = 14.sp, fontWeight = FontWeight.Bold,
        )
    } else {
        Spacer(Modifier.height(20.dp))
    }
    Column(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Colors.card),
        content = content,
    )
}

@Composable
fun Divider() {
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(0.7.dp).background(Colors.cardDivider))
}

@Composable
fun SettingRow(title: String, summary: String? = null, on: Boolean? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 18.dp, end = 22.dp).heightIn(min = 55.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(top = 14.dp, bottom = 14.dp, end = 14.dp)) {
            Text(title, color = Colors.text, fontSize = 17.5.sp)
            if (summary != null) Text(summary, color = Colors.textGrey, fontSize = 14.sp, lineHeight = 17.5.sp)
        }
        if (on != null) Toggle(on, title)
    }
}

@Composable
private fun Toggle(on: Boolean, label: String) {
    Box(
        Modifier.size(35.dp, 20.dp).clip(CircleShape).background(if (on) Colors.accent else Colors.switchOff)
            .semantics { contentDescription = "$label ${if (on) "on" else "off"}" },
    ) {
        Box(
            Modifier.align(Alignment.CenterStart).offset(x = if (on) 17.dp else 1.5.dp).size(16.5.dp)
                .clip(CircleShape).background(Colors.text),
        )
    }
}

@Composable
fun SettingsScreen(settings: Settings, open: (Screen) -> Unit, close: () -> Unit) {
    SubPage("My Notes settings", close) {
        Section("General") {
            SettingRow("Default note style") { open(Screen.NoteStyle) }
            Divider()
            SettingRow("Auto save notes", on = settings.autoSave) { settings.change { autoSave = !autoSave } }
        }
        Section("Advanced") {
            SettingRow("Show links in notes", on = settings.showLinks) { settings.change { showLinks = !showLinks } }
            Divider()
            SettingRow(
                "Action icons",
                "Call numbers, send emails, solve sums and go to websites from buttons that appear with your typed notes.",
                settings.actionIcons,
            ) { settings.change { actionIcons = !actionIcons } }
            Divider()
            SettingRow("Hide scroll bar while editing", on = settings.hideScrollBar) {
                settings.change { hideScrollBar = !hideScrollBar }
            }
            Divider()
            SettingRow(
                "Hide navigation bar while handwriting",
                "Swipe in from the bottom of the screen to show it again.",
                settings.hideNavBar,
            ) { settings.change { hideNavBar = !hideNavBar } }
            Divider()
            SettingRow("Block Back button while editing", on = settings.blockBack) {
                settings.change { blockBack = !blockBack }
            }
            Divider()
            SettingRow("Customise toolbar") { open(Screen.Toolbar) }
        }
        Section("Your data") {
            SettingRow("Backup and restore") { open(Screen.Backup) }
            Divider()
            SettingRow("Privacy Notice") { open(Screen.Privacy) }
        }
        Section(null) { SettingRow("About My Notes") { open(Screen.About) } }
    }
}

@Composable
private fun RadioDot(on: Boolean) {
    Canvas(Modifier.size(22.dp)) {
        drawCircle(if (on) Colors.accent else Colors.textGrey, size.width / 2 - 1.dp.toPx(), style = Stroke(1.8.dp.toPx()))
        if (on) drawCircle(Colors.accent, size.width / 4.5f)
    }
}

/** A small picture of a page: with a break between pages, or one long sheet. */
@Composable
private fun PagePicture(split: Boolean) {
    Canvas(Modifier.size(80.dp, 147.dp).border(1.dp, Colors.textGrey, RoundedCornerShape(8.dp))) {
        fun line(x: Float, y: Float, width: Float) =
            drawRect(Colors.text, Offset(x.dp.toPx(), y.dp.toPx()), Size(width.dp.toPx(), 3.dp.toPx()))
        line(9f, 16f, 62f); line(9f, 23f, 33f); line(9f, 30f, 55f); line(9f, 37f, 44f)
        if (split) {
            drawRect(Colors.textGrey, Offset(1.dp.toPx(), 101.dp.toPx()), Size(size.width - 2.dp.toPx(), 6.dp.toPx()))
            line(9f, 118f, 55f); line(9f, 125f, 33f)
        } else {
            line(9f, 64f, 55f); line(9f, 71f, 33f)
        }
    }
}

@Composable
fun NoteStyleScreen(settings: Settings, close: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            SubPage("Default note style", close) {
                if (tab == 0) {
                    Section("Pages") {
                        Row(Modifier.fillMaxWidth().padding(vertical = 26.dp), Arrangement.SpaceEvenly) {
                            for ((label, split) in listOf("Split pages" to true, "Infinite scroll" to false)) {
                                Column(
                                    Modifier.clickable { settings.change { splitPages = split } },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    PagePicture(split)
                                    Text(label, Modifier.padding(vertical = 14.dp), Colors.textGrey, fontSize = 13.5.sp)
                                    RadioDot(settings.splitPages == split)
                                }
                            }
                        }
                    }
                    Section("Layout") {
                        for ((label, wide) in listOf("Normal" to false, "Landscape" to true)) {
                            Row(
                                Modifier.fillMaxWidth().clickable { settings.change { landscape = wide } }
                                    .padding(horizontal = 26.dp, vertical = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioDot(settings.landscape == wide)
                                Column(Modifier.weight(1f).padding(start = 20.dp)) {
                                    Text(label, color = Colors.text, fontSize = 15.sp)
                                    Text("A4", color = Colors.textGrey, fontSize = 13.5.sp)
                                }
                                val on = settings.landscape == wide
                                Box(
                                    Modifier.size(if (wide) 25.dp else 18.dp, if (wide) 18.dp else 25.dp)
                                        .background(if (on) Colors.accent.copy(alpha = 0.3f) else Colors.menu)
                                        .border(1.dp, if (on) Colors.accent else Colors.textGrey, RoundedCornerShape(2.dp)),
                                )
                            }
                        }
                    }
                } else {
                    Section("Default templates") {
                        TemplateGrid(settings.template) { settings.change { template = it } }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(56.dp)) {
            listOf("Page", "Template").forEachIndexed { i, label ->
                Box(Modifier.weight(1f).height(56.dp).clickable { tab = i }, Alignment.Center) {
                    Text(
                        label, color = if (tab == i) Colors.text else Colors.textGrey, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (tab == i) TextDecoration.Underline else null,
                    )
                }
            }
        }
    }
}

@Composable
fun ToolbarScreen(settings: Settings, close: () -> Unit) {
    fun move(tool: BarTool, by: Int) {
        val order = settings.toolOrder.toMutableList()
        val at = order.indexOf(tool)
        val to = at + by
        if (to !in order.indices) return
        order.removeAt(at)
        order.add(to, tool)
        settings.change { toolOrder = order }
    }

    SubPage(
        "Customise toolbar", close,
        trailing = {
            Text(
                "Reset",
                Modifier.clickable { settings.change { toolOrder = BarTool.entries; hiddenTools = emptySet() } }.padding(12.dp),
                Colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            )
        },
    ) {
        Text(
            "Preview", Modifier.padding(start = 28.dp, top = 14.dp, bottom = 10.dp), Colors.textGrey,
            fontSize = 14.sp, fontWeight = FontWeight.Bold,
        )
        Row(
            Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(42.dp).background(Colors.bar)
                .horizontalScroll(rememberScrollState()),
            Arrangement.SpaceEvenly, Alignment.CenterVertically,
        ) {
            Icon(Icons.keyboard, "Text mode", Modifier.padding(horizontal = 12.dp).size(22.dp), Colors.text)
            for (tool in settings.shownTools) {
                Icon(tool.icon, tool.label, Modifier.padding(horizontal = 12.dp).size(22.dp), Colors.text)
            }
        }
        Section("Available tools") {
            for ((i, tool) in settings.toolOrder.withIndex()) {
                if (i > 0) Divider()
                val shown = tool !in settings.hiddenTools
                Row(
                    Modifier.fillMaxWidth().height(56.dp).padding(start = 22.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(tool.icon, null, Modifier.size(22.dp), if (shown) Colors.text else Colors.divider)
                    Text(
                        tool.label, Modifier.weight(1f).padding(start = 18.dp),
                        if (shown) Colors.text else Colors.textGrey, fontSize = 17.sp,
                    )
                    Box(
                        Modifier.clickable {
                            settings.change { hiddenTools = if (shown) hiddenTools + tool else hiddenTools - tool }
                        }.padding(8.dp),
                    ) { Toggle(shown, tool.label) }
                    IconTap(Icons.collapse, "Move ${tool.label} up", size = 38.dp, tint = Colors.textGrey) { move(tool, -1) }
                    IconTap(Icons.expand, "Move ${tool.label} down", size = 38.dp, tint = Colors.textGrey) { move(tool, 1) }
                }
            }
        }
    }
}

@Composable
fun PrivacyScreen(close: () -> Unit) {
    SubPage("Privacy Notice", close) {
        Section(null) {
            Text(
                "My Notes keeps your notes, handwriting and imported PDFs on this phone.\n\n" +
                    "The app has no internet permission, so it cannot send anything anywhere itself.\n\n" +
                    "Something leaves the app only when you choose Share or Export backup, or open a link, phone number or " +
                    "email address, which hands it to the matching app. Backups are encrypted; shared notes are not.\n\n" +
                    "Android's own cloud backup is switched off for this app.",
                Modifier.padding(20.dp), Colors.text, fontSize = 15.sp, lineHeight = 21.sp,
            )
        }
    }
}

@Composable
fun AboutScreen(close: () -> Unit) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    SubPage("About My Notes", close) {
        Column(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("My Notes", color = Colors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Version $version", Modifier.padding(top = 8.dp), Colors.textGrey, fontSize = 15.sp)
        }
        Section(null) {
            SettingRow("App info") {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                )
            }
        }
        Section("Licence") {
            Text(
                "All rights reserved. This app is for private use only. " +
                    "Selling it, copying it or passing it on to others is not allowed.",
                Modifier.padding(20.dp), Colors.text, fontSize = 15.sp, lineHeight = 21.sp,
            )
        }
        // Other people's code keeps its own licence, whatever the app's says.
        Section("Third-party libraries") {
            Text(
                "AndroidX, Jetpack Compose and Kotlin belong to their authors and are used under the Apache License 2.0.",
                Modifier.padding(20.dp), Colors.textGrey, fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
    }
}
