package com.mynotes.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Drawer(store: Store, state: ListState, open: (Screen) -> Unit, modifier: Modifier = Modifier) {
    val go = { scope: Scope ->
        state.scope = scope
        state.drawerOpen = false
    }
    val live = store.live

    Column(
        modifier.padding(top = Sizes.drawerTop).width(Sizes.drawerWidth).fillMaxHeight()
            .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
            .background(Colors.drawer)
            .verticalScroll(rememberScrollState())
    ) {
        Box(Modifier.fillMaxWidth().height(Sizes.drawerHeader)) {
            IconTap(
                Icons.gear, "Settings",
                Modifier.align(Alignment.CenterStart).padding(start = 232.dp),
                tint = Colors.textGrey,
            ) {
                state.drawerOpen = false
                open(Screen.Settings)
            }
        }
        DrawerRow(Icons.notebook, "All notes", live.size, state.scope == Scope.All) { go(Scope.All) }
        DrawerRow(Icons.trash, "Recycle bin", store.binned.size + store.binnedFolders.size, state.scope == Scope.Bin) {
            go(Scope.Bin)
        }
        Canvas(Modifier.fillMaxWidth().height(19.dp).padding(horizontal = 23.dp)) {
            drawLine(
                Colors.divider,
                Offset(0f, size.height / 2), Offset(size.width, size.height / 2),
                strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 5.dp.toPx())),
            )
        }
        DrawerRow(
            if (state.foldersExpanded) Icons.foldersOpen else Icons.foldersClosed,
            "Folders", store.itemCount(null), state.scope == Scope.Folders,
            onIcon = { state.foldersExpanded = !state.foldersExpanded },
        ) { go(Scope.Folders) }
        if (state.foldersExpanded) {
            // Subfolders show once their parent is opened with the folder icon.
            val shown = store.tree().filter { (folder, _) ->
                store.path(folder.parentId).all { it.id in state.openFolders }
            }
            for ((folder, depth) in shown) {
                val parent = store.children(folder.id).isNotEmpty()
                val opened = folder.id in state.openFolders
                DrawerRow(
                    Icons.folder, folder.name, store.itemCount(folder.id),
                    state.scope == Scope.InFolder(folder.id),
                    indent = Sizes.drawerIndent + 22.dp * depth, tint = Colors.folders[folder.color],
                    chevron = if (!parent) null else if (opened) Icons.collapse else Icons.expand,
                    onIcon = if (!parent) null else {
                        {
                            state.openFolders =
                                if (opened) state.openFolders - folder.id else state.openFolders + folder.id
                        }
                    },
                ) { go(Scope.InFolder(folder.id)) }
            }
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
            Pill("Manage folders", modifier = Modifier.width(216.dp)) {
                state.drawerOpen = false
                open(Screen.ManageFolders)
            }
        }
    }
}

@Composable
private fun DrawerRow(
    icon: ImageVector,
    label: String,
    count: Int,
    selected: Boolean,
    indent: Dp = 0.dp,
    tint: Color = Colors.text,
    onIcon: (() -> Unit)? = null,
    chevron: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Sizes.drawerInset).heightIn(min = Sizes.drawerRow)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Colors.drawerSelected else Color.Transparent)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.padding(start = indent + Sizes.drawerIconCenter - Sizes.drawerInset - 20.dp).size(40.dp)
                .then(if (onIcon != null) Modifier.clickable(onClick = onIcon) else Modifier),
            Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint)
            if (chevron != null) Icon(chevron, "Show subfolders", Modifier.offset(x = (-22).dp).size(14.dp), Colors.textGrey)
        }
        Text(
            label,
            Modifier.weight(1f).padding(
                start = Sizes.drawerTextStart - Sizes.drawerIconCenter - 20.dp,
                top = 12.dp, bottom = 12.dp,
            ),
            Colors.text, fontSize = Sizes.drawerText,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Text(
            "$count",
            Modifier.padding(end = Sizes.drawerCountEnd - Sizes.drawerInset),
            Colors.textGrey, fontSize = Sizes.drawerCount,
        )
    }
}
