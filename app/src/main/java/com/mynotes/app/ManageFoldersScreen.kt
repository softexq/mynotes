package com.mynotes.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ManageFoldersScreen(store: Store, close: () -> Unit) {
    var editing by remember { mutableStateOf<Folder?>(null) }
    var deleting by remember { mutableStateOf<Folder?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Icons.back, "Navigate up", onClick = close)
            Text("Manage folders", Modifier.padding(start = 4.dp), Colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            for ((folder, depth) in store.tree()) {
                Row(
                    Modifier.fillMaxWidth().clickable { editing = folder }.padding(start = (24 + 24 * depth).dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.folder, null, tint = Colors.folders[folder.color])
                    Text(folder.name, Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 16.dp), Colors.text, fontSize = 18.sp)
                    IconTap(Icons.trash, "Delete folder", tint = Colors.textGrey) { deleting = folder }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
            Pill("Create folder") { editing = Folder(name = store.newFolderName(), color = Colors.defaultFolder) }
        }
    }

    editing?.let { folder ->
        val new = store.folder(folder.id) == null
        FolderDialog(
            if (new) "Create folder" else "Edit folder", folder.name, folder.color,
            if (new) "Add" else "Save", { editing = null },
        ) { name, color -> store.put(folder.copy(name = name, color = color)) }
    }

    deleting?.let { folder ->
        Confirm("Move 1 folder and all the items in it to the Recycle bin?", "Move to Recycle bin", { deleting = null }, {
            store.binFolder(folder)
        })
    }
}
