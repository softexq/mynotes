package com.mynotes.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The subfolder cards above the notes. [selected] is null outside selection mode. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderTiles(
    store: Store,
    folders: List<Folder>,
    selected: Set<String>?,
    onClick: (Folder) -> Unit,
    onLongClick: (Folder) -> Unit,
    count: (Folder) -> Int = { store.itemCount(it.id) },
) {
    // The cards wrap onto more rows: four across on a phone, more on a wider screen.
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 11.dp, bottom = 27.dp)) {
    val gap = Sizes.folderTileGap
    val across = ((maxWidth + gap) / (Sizes.folderTileWidth + gap)).roundToInt().coerceAtLeast(1)
    val width = (maxWidth - gap * (across - 1)) / across
    Column(verticalArrangement = Arrangement.spacedBy(17.dp)) {
    for (row in folders.chunked(across)) {
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (folder in row) {
            Box(
                Modifier.size(width, Sizes.folderTileHeight)
                    .combinedClickable(onClick = { onClick(folder) }, onLongClick = { onLongClick(folder) })
                    .drawBehind {
                        val r = 10.dp.toPx()
                        val step = 10.dp.toPx()
                        drawRoundRect(
                            Colors.folders[folder.color],
                            topLeft = Offset(size.width * 0.3f, 2.dp.toPx()),
                            size = Size(size.width * 0.7f - 4.dp.toPx(), 20.dp.toPx()),
                            cornerRadius = CornerRadius(r),
                        )
                        val front = Path().apply {
                            moveTo(0f, r)
                            quadraticTo(0f, 0f, r, 0f)
                            lineTo(size.width * 0.42f, 0f)
                            cubicTo(size.width * 0.5f, 0f, size.width * 0.5f, step, size.width * 0.6f, step)
                            lineTo(size.width - r, step)
                            quadraticTo(size.width, step, size.width, step + r)
                            lineTo(size.width, size.height - r)
                            quadraticTo(size.width, size.height, size.width - r, size.height)
                            lineTo(r, size.height)
                            quadraticTo(0f, size.height, 0f, size.height - r)
                            close()
                        }
                        drawPath(front, Colors.card)
                        drawPath(front, Colors.tileBorder, style = Stroke(0.7.dp.toPx()))
                    }
            ) {
                if (selected == null) {
                    Text(
                        "${count(folder)}",
                        Modifier.padding(start = 8.dp, top = 3.dp), Colors.textGrey, fontSize = 12.sp,
                    )
                } else {
                    Check(folder.id in selected, Modifier.padding(5.dp))
                }
                Text(
                    folder.name,
                    Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 4.dp, bottom = 6.dp),
                    Colors.text, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    }
    }
    }
}

/** Folder icon > parent > this folder. Tapping a step goes there. */
@Composable
fun Breadcrumb(path: List<Folder>, root: () -> Unit, openFolder: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 13.5.dp, bottom = 9.5.dp).height(36.dp)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTap(Icons.folder, "Go to Folders", size = 28.dp, onClick = root)
        for (folder in path) {
            Text("›", Modifier.padding(horizontal = 14.dp), Colors.textGrey, fontSize = 27.sp)
            val here = folder == path.last()
            Text(
                folder.name, Modifier.clickable { openFolder(folder.id) }.padding(vertical = 6.dp),
                if (here) Colors.text else Colors.textGrey,
                fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            )
        }
    }
}

/**
 * One dialog for creating, renaming and recolouring a folder.
 * A null [name] hides the name field, a null [color] hides the colours.
 */
@Composable
fun FolderDialog(
    title: String,
    name: String?,
    color: Int?,
    action: String,
    dismiss: () -> Unit,
    done: (String, Int) -> Unit,
) {
    val start = name.orEmpty()
    var text by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    var chosen by remember { mutableIntStateOf(color ?: 0) }
    val focus = remember { FocusRequester() }

    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = Colors.menu,
        title = { Text(title, fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (name != null) {
                    BasicTextField(
                        text, { text = it },
                        Modifier.fillMaxWidth().focusRequester(focus).drawBehind {
                            drawRect(Colors.text, Offset(0f, size.height - 1.5.dp.toPx()), Size(size.width, 1.5.dp.toPx()))
                        }.padding(vertical = 8.dp),
                        textStyle = TextStyle(Colors.text, fontSize = 18.sp, fontFamily = AppFont),
                        singleLine = true,
                        cursorBrush = SolidColor(Colors.accent),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
                if (color != null) {
                    Text("Colour", color = Colors.textGrey, fontSize = 13.sp)
                    for (row in Colors.folderOrder.chunked(6)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            for (i in row) {
                                Box(
                                    Modifier.size(34.dp).clip(CircleShape).background(Colors.folders[i])
                                        .clickable { chosen = i },
                                    Alignment.Center,
                                ) { if (i == chosen) Text("✓", color = Colors.text, fontSize = 18.sp) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                { dismiss(); done(text.text.trim(), chosen) },
                enabled = name == null || text.text.isNotBlank(),
            ) { Text(action) }
        },
        dismissButton = { TextButton(dismiss) { Text("Cancel", color = Colors.text) } },
    )
}

/** Choose a destination. [excluded] hides folders that cannot be chosen, such as the one being moved. */
@Composable
fun FolderPicker(
    store: Store,
    dismiss: () -> Unit,
    excluded: Set<String> = emptySet(),
    rootLabel: String = "No folder",
    pick: (String?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = Colors.menu,
        title = { Text("Move to folder", fontSize = 18.sp) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                for ((folder, depth) in listOf(null to 0) + store.tree().filter { it.first.id !in excluded }) {
                    Row(
                        Modifier.fillMaxWidth().clickable { dismiss(); pick(folder?.id) }
                            .padding(start = (20 * depth).dp, top = 12.dp, bottom = 12.dp),
                        Arrangement.spacedBy(16.dp),
                        Alignment.CenterVertically,
                    ) {
                        Icon(Icons.folder, null, tint = folder?.let { Colors.folders[it.color] } ?: Colors.textGrey)
                        Text(folder?.name ?: rootLabel, color = Colors.text, fontSize = 16.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("Cancel") } },
    )
}
