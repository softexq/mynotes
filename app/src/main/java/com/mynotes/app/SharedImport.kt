package com.mynotes.app

import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val SAMSUNG_NOTES = "com.samsung.android.app.notes"
private const val FOLDER_ID = "samsung-notes"
private const val FOLDER_NAME = "Samsung Notes"

/** The files another app shared with this one (Word, PDF, PowerPoint, Samsung Notes, pictures, text), if that is what [intent] is. */
fun sharedFiles(context: Context, intent: Intent): List<Incoming> {
    if (!isAcceptedType(intent.type) || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return emptyList()
    @Suppress("DEPRECATION")
    val files = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        else -> emptyList()
    }
    // Only what the sender handed over: never a path, and nothing of this app's own.
    val handed = files.filter { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority?.startsWith(context.packageName) == false }
    if (handed.isNotEmpty()) return handed.map { Incoming(uri = it) }
    // Some apps, Samsung Notes for a text file, hand over the words themselves.
    val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(1_000_000)
    if (intent.action == Intent.ACTION_SEND && intent.type == PLAIN && !text.isNullOrBlank()) {
        val title = (intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TITLE))?.toString().orEmpty()
        return listOf(Incoming(text = text, title = title))
    }
    return emptyList()
}

/** The notes made from shared files, ready to add. [empty] had nothing in them, [failed] could not be read. */
private class Prepared(
    val notes: List<Note>, val redrawn: Set<String>, val empty: Int, val failed: Int,
    /** Notes made from files that keep only the text, such as a Samsung Notes file. */
    val textOnly: Int = 0,
)

/** Call off the main thread. Drawing pages are written here; the notes themselves are added by the caller. */
private fun prepare(context: Context, store: Store, files: List<Incoming>, progress: (Int) -> Unit): Prepared {
    val notes = ArrayList<Note>()
    var empty = 0
    var failed = 0
    var textOnly = 0
    val redrawn = HashSet<String>()
    // Pictures of the pages of one note arrive as separate files; they become one note.
    val pictures = LinkedHashMap<String, MutableList<Pair<String, Uri>>>()
    files.forEachIndexed { i, incoming ->
        progress(i + 1)
        runCatching {
            if (incoming.text != null) {
                val now = System.currentTimeMillis()
                notes.add(
                    Note(
                        id = "st-" + hashOf(incoming.text.toByteArray()), title = incoming.title.trim(), body = incoming.text.trim(),
                        folderId = FOLDER_ID, created = now, modified = now, splitPages = true,
                    )
                )
                return@runCatching
            }
            val uri = incoming.uri ?: error("Nothing to read")
            val name = displayName(context, uri)
            val kind = kindOf(context.contentResolver.getType(uri), name) ?: error("This kind of file cannot be read")
            when (kind) {
                Kind.Word -> {
                    val input = context.contentResolver.openInputStream(uri) ?: error("The file cannot be read")
                    val made = notesFrom(store, input.use { readWordNote(name, it) }, redrawn)
                    if (made.isEmpty()) empty++ else notes.addAll(made)
                }
                Kind.Picture -> {
                    val parts = nameParts(name)
                    pictures.getOrPut("${parts.title}\u0000${parts.date}") { ArrayList() }.add(name to uri)
                }
                Kind.Pdf -> notes.add(pdfNote(context, store, uri, name))
                Kind.Samsung, Kind.PowerPoint, Kind.Plain -> {
                    val bytes = readLimited(context, uri)
                    val body = when (kind) {
                        Kind.Samsung -> samsungFileText(bytes)
                        Kind.PowerPoint -> slidesText(bytes)
                        else -> String(bytes, Charsets.UTF_8).trim()
                    }
                    if (body.isBlank()) {
                        empty++
                    } else {
                        val parts = nameParts(name)
                        val date = parts.date ?: System.currentTimeMillis()
                        notes.add(
                            Note(
                                id = "st-" + hashOf(kind.name.toByteArray(), bytes), title = parts.title, body = body,
                                folderId = FOLDER_ID, created = date, modified = date, splitPages = true,
                            )
                        )
                        if (kind != Kind.Plain) textOnly++
                    }
                }
            }
        }.onFailure { failed++ }
    }
    for ((key, group) in pictures) {
        runCatching {
            val ordered = group.sortedBy { (name, _) -> Regex("""(\d+)\.\w+$""").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
            val data = ordered.map { readLimited(context, it.second) }
            val id = "sp-" + hashOf(*data.toTypedArray())
            val file = store.pdfFile(id)
            if (!file.exists()) picturesToPdf(data, file)
            val count = PdfPages(file).let { pages -> pages.sizes.size.also { pages.close() } }
            val parts = nameParts(ordered.first().first)
            val date = parts.date ?: System.currentTimeMillis()
            notes.add(
                Note(
                    id = id, title = parts.title.ifBlank { "Pictures " + SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(date)) },
                    folderId = FOLDER_ID, created = date, modified = date, pdf = count,
                )
            )
        }.onFailure { failed++ }
    }
    return Prepared(notes, redrawn, empty, failed, textOnly)
}

/** A PDF stays as it is, with pages that can be drawn on. */
private fun pdfNote(context: Context, store: Store, uri: Uri, name: String): Note {
    val bytes = readLimited(context, uri)
    val id = "sp-" + hashOf(bytes)
    val file = store.pdfFile(id)
    if (!file.exists()) file.writeBytes(bytes)
    val count = try {
        PdfPages(file).let { pages -> pages.sizes.size.also { pages.close() } }
    } catch (e: Exception) {
        file.delete()
        throw e
    }
    require(count in 1..MAX_PDF_PAGES) { "The PDF has no pages or too many" }
    val parts = nameParts(name)
    val date = parts.date ?: System.currentTimeMillis()
    val title = parts.title.ifBlank { "PDF " + SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(date)) }
    return Note(id = id, title = title, folderId = FOLDER_ID, created = date, modified = date, pdf = count)
}
/** The typed text stays a note that can be edited; drawings become a page that can be drawn on. */
private fun notesFrom(store: Store, word: WordNote, redrawn: MutableSet<String>): List<Note> {
    val drawn = word.pictures.filter { hasInk(it.image) }
    val hash = MessageDigest.getInstance("SHA-256")
    hash.update(word.identity.toByteArray())
    drawn.forEach { hash.update(it.image) }
    // The same note always gets the same id, so bringing it over twice does not copy it.
    val id = "sn-" + hash.digest().take(10).joinToString("") { "%02x".format(it) }

    val notes = ArrayList<Note>()
    val text = word.body.isNotBlank() || drawn.isEmpty() && word.title.isNotBlank()
    if (text) {
        notes.add(
            Note(
                id = id, title = word.title, body = word.body, styles = word.styles, align = word.align,
                folderId = FOLDER_ID, created = word.date, modified = word.date, splitPages = true,
            )
        )
    }
    if (drawn.isNotEmpty()) {
        val pdfId = "$id-d"
        val pages = drawn.maxOf { it.page } + 1
        val here = store.note(pdfId)
        // Pages that have been drawn on since are left as they are.
        if (here == null || store.untouched(here)) {
            val file = store.pdfFile(pdfId)
            val before = if (file.exists()) file.length() else null
            writePages(file, word, drawn, pages)
            if (before != null && before != file.length()) {
                redrawn.add(pdfId)
                forgetThumbnail(pdfId)
            }
        }
        val title = when {
            word.title.isBlank() -> "Handwriting " + SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(word.date))
            text -> word.title + " (handwriting)"
            else -> word.title
        }
        notes.add(Note(id = pdfId, title = title, folderId = FOLDER_ID, created = word.date, modified = word.date, pdf = pages))
    }
    return notes
}

/** Samsung sends an empty layer for some notes; those are not worth a page. */
private fun hasInk(image: ByteArray): Boolean {
    val bitmap = BitmapFactory.decodeByteArray(image, 0, image.size) ?: return false
    val row = IntArray(bitmap.width)
    val found = (0 until bitmap.height).any { y ->
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        row.any { it ushr 24 > 8 }
    }
    bitmap.recycle()
    return found
}

private fun writePages(file: File, word: WordNote, pictures: List<Picture>, pages: Int) {
    val document = PdfDocument()
    try {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for (number in 0 until pages) {
            val page = document.startPage(PdfDocument.PageInfo.Builder(word.pageWidth, word.pageHeight, number + 1).create())
            page.canvas.drawColor(Color.BLACK)
            for (picture in pictures.filter { it.page == number }) {
                val bitmap = forDarkPage(picture.image) ?: continue
                val place = RectF(picture.x, picture.y, picture.x + picture.width, picture.y + picture.height)
                page.canvas.drawBitmap(bitmap, null, place, paint)
            }
            document.finishPage(page)
        }
        file.outputStream().use { document.writeTo(it) }
    } finally {
        document.close()
    }
}

/**
 * Samsung sends the ink as it looks on white paper. The pages here are dark, so black and dark grey
 * ink are turned light, as Samsung Notes itself shows them in dark mode. Colours stay as they are.
 */
private fun forDarkPage(image: ByteArray): Bitmap? {
    val options = BitmapFactory.Options().apply { inMutable = true }
    val bitmap = BitmapFactory.decodeByteArray(image, 0, image.size, options) ?: return null
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        for (x in row.indices) {
            val pixel = row[x]
            val red = pixel shr 16 and 0xFF
            val green = pixel shr 8 and 0xFF
            val blue = pixel and 0xFF
            val high = maxOf(red, green, blue)
            val grey = high - minOf(red, green, blue) < 48
            // Turning every bit over turns black to white and leaves how see-through it is.
            if (grey && high < 128) row[x] = pixel xor 0x00FFFFFF
        }
        bitmap.setPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
    }
    return bitmap
}

/** Asks before adding what was shared, shows how far it has got, then says what happened. */
@Composable
fun SharedImport(store: Store, files: List<Incoming>, done: () -> Unit) {
    if (files.isEmpty()) return
    val context = LocalContext.current.applicationContext
    val coroutines = rememberCoroutineScope()
    var at by remember(files) { mutableIntStateOf(0) }
    var working by remember(files) { mutableStateOf(false) }
    var result by remember(files) { mutableStateOf<String?>(null) }
    // Samsung Notes keeps no folder in what it shares, so where the notes go is chosen here.
    var home by remember(files) { mutableStateOf<Folder?>(store.folder(FOLDER_ID) ?: Folder(FOLDER_ID, FOLDER_NAME, color = 5)) }
    var choosing by remember(files) { mutableStateOf(false) }
    var naming by remember(files) { mutableStateOf(false) }

    fun start() {
        working = true
        coroutines.launch {
            val prepared = withContext(Dispatchers.IO) { prepare(context, store, files) { at = it } }
            val added = store.addImported(prepared.notes, home, prepared.redrawn)
            result = buildString {
                append("Notes added to ${home?.let { "the folder “${it.name}”" } ?: "the main list"}: ${added.notes}")
                if (added.moved > 0) append("\nMoved here from “$FOLDER_NAME”: ${added.moved}")
                if (added.restored > 0) append("\nBrought back from the Recycle bin: ${added.restored}")
                if (added.tidied > 0) append("\nBrought up to date: ${added.tidied}")
                val here = prepared.notes.size - added.notes - added.restored - added.tidied - added.moved
                if (here > 0) append("\nAlready here: $here")
                if (prepared.textOnly > 0) append("\nOnly the text could be taken (no formatting or handwriting): ${prepared.textOnly}. Share as Microsoft Word to keep everything.")
                if (prepared.empty > 0) append("\nEmpty, so left out: ${prepared.empty}")
                if (prepared.failed > 0) append("\nCould not be read: ${prepared.failed}")
            }
            working = false
        }
    }

    val count = if (files.size == 1) "1 file" else "${files.size} files"
    val message = result
    AlertDialog(
        onDismissRequest = { if (!working) done() },
        containerColor = Colors.menu,
        text = {
            when {
                message != null -> Text(message, color = Colors.text, fontSize = 16.sp, lineHeight = 24.sp)
                working -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp), Colors.accent)
                    Text("Bringing in $at of ${files.size}…", Modifier.padding(start = 18.dp), Colors.text, fontSize = 16.sp)
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Add $count shared with My Notes?", color = Colors.text, fontSize = 17.sp)
                    Row(
                        Modifier.fillMaxWidth().clickable { choosing = true }.padding(vertical = 8.dp),
                        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                    ) {
                        Icon(Icons.folder, null, tint = home?.let { Colors.folders[it.color.coerceIn(0, Colors.folders.lastIndex)] } ?: Colors.textGrey)
                        Column(Modifier.weight(1f)) {
                            Text("Into the folder", color = Colors.textGrey, fontSize = 13.sp)
                            Text(home?.name ?: "No folder", color = Colors.text, fontSize = 17.sp)
                        }
                        Text("Change", color = Colors.accent, fontSize = 15.sp)
                    }
                    Text(
                        "Samsung Notes does not tell which folder a note is in. Share the notes of one folder at a time to keep your folders the same.",
                        color = Colors.textGrey, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                }
            }
        },
        dismissButton = {
            if (!working && message == null) {
                Row {
                    TextButton({ naming = true }) { Text("New folder", color = Colors.text) }
                    TextButton(done) { Text("Cancel", color = Colors.text) }
                }
            }
        },
        confirmButton = {
            if (!working) {
                TextButton(if (message == null) ::start else done) {
                    Text(if (message == null) "Add" else "OK", color = Colors.accent, fontWeight = FontWeight.Bold)
                }
            }
        },
    )

    if (choosing) {
        FolderPicker(store, dismiss = { choosing = false }, rootLabel = "No folder") { id -> home = id?.let { store.folder(it) } }
    }
    if (naming) {
        FolderDialog("New folder", store.newFolderName(), 5, "Create", dismiss = { naming = false }) { name, color ->
            home = Folder(name = name, color = color)
        }
    }
}
