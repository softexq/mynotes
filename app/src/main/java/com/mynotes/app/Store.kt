package com.mynotes.app

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

data class Note(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val body: String = "",
    val folderId: String? = null,
    val textSize: Int = 17,
    val created: Long = System.currentTimeMillis(),
    val modified: Long = System.currentTimeMillis(),
    val deleted: Long = 0,
    val styles: List<StyleRun> = emptyList(),
    val align: Int = 0,
    val ink: Int = 0,
    val favourite: Boolean = false,
    /** Set when the note went to the Recycle bin inside a folder: that folder's id. */
    val binnedWith: String? = null,
    val template: Int = 0,
    val splitPages: Boolean = false,
    val landscape: Boolean = false,
    /** Number of pages of the imported PDF, or 0 for an ordinary note. */
    val pdf: Int = 0,
) {
    val isBlank get() = title.isBlank() && body.isBlank() && ink == 0 && pdf == 0
}

data class Folder(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val color: Int,
    val parentId: String? = null,
    val deleted: Long = 0,
    /** Set when the folder went to the Recycle bin inside another: that folder's id. */
    val binnedWith: String? = null,
)

/** Days a deleted note or folder stays in the Recycle bin. */
private const val BIN_DAYS = 30
private const val DAY_MS = 24 * 60 * 60 * 1000L

class Store(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "notes.json"))
    private val writer = Executors.newSingleThreadExecutor()

    // Handwriting is kept in one file per note, so typing does not rewrite every drawing.
    private val inkDir = File(context.filesDir, "ink").apply { mkdirs() }
    private val inkCache = HashMap<String, List<InkStroke>>()
    private fun inkFile(id: String) = AtomicFile(File(inkDir, id))

    private val pdfDir = File(context.filesDir, "pdf").apply { mkdirs() }
    fun pdfFile(id: String) = File(pdfDir, id)

    fun ink(note: Note): List<InkStroke> = if (note.ink == 0) emptyList() else inkCache.getOrPut(note.id) {
        val file = inkFile(note.id)
        if (!file.baseFile.exists()) emptyList()
        else DataInputStream(ByteArrayInputStream(file.readFully())).readInk()
    }

    fun putInk(id: String, strokes: List<InkStroke>) {
        inkCache[id] = strokes
        writer.execute { write(inkFile(id), ByteArrayOutputStream().also { DataOutputStream(it).writeInk(strokes) }.toByteArray()) }
    }

    private fun write(target: AtomicFile, bytes: ByteArray) {
        val out = target.startWrite()
        try {
            out.write(bytes)
            target.finishWrite(out)
        } catch (e: java.io.IOException) {
            target.failWrite(out)
        }
    }

    val notes = mutableStateListOf<Note>()

    /** Every folder, including those in the Recycle bin. */
    val folders = mutableStateListOf<Folder>()

    init {
        if (file.baseFile.exists()) load(String(file.readFully(), Charsets.UTF_8))
        purge()
    }

    val live get() = notes.filter { it.deleted == 0L }

    /** What the Recycle bin lists. Things deleted along with a folder stay inside it. */
    val binned get() = notes.filter { it.deleted != 0L && it.binnedWith == null }
    val binnedFolders get() = folders.filter { it.deleted != 0L && it.binnedWith == null }

    fun note(id: String) = notes.firstOrNull { it.id == id }

    /** A folder that is not in the Recycle bin. */
    fun folder(id: String?) = folders.firstOrNull { it.id == id && it.deleted == 0L }

    fun put(note: Note) {
        val i = notes.indexOfFirst { it.id == note.id }
        if (i < 0) notes.add(note) else notes[i] = note
        save()
    }

    fun remove(ids: Collection<String>) {
        notes.removeAll { it.id in ids }
        ids.forEach { id ->
            inkCache.remove(id)
            writer.execute {
                inkFile(id).delete()
                pdfFile(id).delete()
            }
        }
        save()
    }

    fun bin(ids: Collection<String>) = change(ids) { it.copy(deleted = System.currentTimeMillis(), binnedWith = null) }

    fun restore(ids: Collection<String>) = change(ids) { note ->
        note.copy(deleted = 0, binnedWith = null, folderId = note.folderId?.takeIf { folder(it) != null })
    }

    fun move(ids: Collection<String>, folderId: String?) = change(ids) { it.copy(folderId = folderId) }

    fun favourite(ids: Collection<String>, on: Boolean) = change(ids) { it.copy(favourite = on) }

    fun duplicate(originals: List<Note>) {
        for (note in originals) {
            val now = System.currentTimeMillis()
            val copy = note.copy(id = UUID.randomUUID().toString(), created = now, modified = now)
            if (note.ink > 0) putInk(copy.id, ink(note))
            if (note.pdf > 0) runCatching { pdfFile(note.id).copyTo(pdfFile(copy.id)) }
            put(copy)
        }
    }

    fun daysLeft(deleted: Long) = BIN_DAYS - ((System.currentTimeMillis() - deleted) / DAY_MS).toInt()

    /** Deletes for good whatever has been in the Recycle bin too long. */
    fun purge() {
        val oldFolders = binnedFolders.filter { daysLeft(it.deleted) <= 0 }
        if (oldFolders.isNotEmpty()) removeFolders(oldFolders.map { it.id })
        val oldNotes = binned.filter { daysLeft(it.deleted) <= 0 }
        if (oldNotes.isNotEmpty()) remove(oldNotes.map { it.id })
    }

    fun put(folder: Folder) {
        val i = folders.indexOfFirst { it.id == folder.id }
        if (i < 0) folders.add(folder) else folders[i] = folder
        save()
    }

    fun children(parentId: String?) = folders.filter { it.deleted == 0L && it.parentId == parentId }

    /** Every folder with how deep it sits, parents before their children. */
    fun tree(parentId: String? = null, depth: Int = 0): List<Pair<Folder, Int>> =
        children(parentId).flatMap { listOf(it to depth) + tree(it.id, depth + 1) }

    /** The folder and everything inside it. */
    fun subtree(id: String): Set<String> = setOf(id) + tree(id).map { it.first.id }

    /** From the top folder down to this one. */
    fun path(id: String?): List<Folder> = folder(id)?.let { path(it.parentId) + it } ?: emptyList()

    /** What a folder shows as its number: the folders and notes directly inside. */
    fun itemCount(id: String?) = children(id).size + live.count { it.folderId == id }

    /** The same number for a folder in the Recycle bin. */
    fun binnedCount(id: String) = folders.count { it.parentId == id && it.binnedWith != null } +
        notes.count { it.folderId == id && it.binnedWith != null }

    fun newFolderName() = generateSequence(1) { it + 1 }.map { "Folder $it" }
        .first { name -> folders.none { it.deleted == 0L && it.name == name } }

    fun moveFolders(ids: Collection<String>, parentId: String?) {
        for (i in folders.indices) {
            val id = folders[i].id
            // A folder cannot go inside itself.
            if (id in ids && (parentId == null || parentId !in subtree(id))) folders[i] = folders[i].copy(parentId = parentId)
        }
        save()
    }

    /** Moves a folder and everything in it to the Recycle bin. */
    fun binFolder(folder: Folder) {
        if (folder(folder.id) == null) return
        val inside = subtree(folder.id)
        val now = System.currentTimeMillis()
        for (i in folders.indices) {
            val f = folders[i]
            if (f.id in inside) folders[i] = f.copy(deleted = now, binnedWith = folder.id.takeIf { it != f.id })
        }
        for (i in notes.indices) {
            val n = notes[i]
            if (n.folderId in inside && n.deleted == 0L) notes[i] = n.copy(deleted = now, binnedWith = folder.id)
        }
        save()
    }

    fun restoreFolders(ids: Collection<String>) {
        for (i in folders.indices) {
            val f = folders[i]
            if (f.id in ids || f.binnedWith in ids) folders[i] = f.copy(deleted = 0, binnedWith = null)
        }
        for (i in notes.indices) {
            if (notes[i].binnedWith in ids) notes[i] = notes[i].copy(deleted = 0, binnedWith = null)
        }
        // A folder whose parent is still deleted, or gone, comes back at the top.
        for (i in folders.indices) {
            val f = folders[i]
            if (f.deleted == 0L && f.parentId != null && folder(f.parentId) == null) folders[i] = f.copy(parentId = null)
        }
        save()
    }

    /** Deletes folders in the Recycle bin, and what is in them, for good. */
    fun removeFolders(ids: Collection<String>) {
        val inside = notes.filter { it.binnedWith in ids }.map { it.id }
        folders.removeAll { it.deleted != 0L && (it.id in ids || it.binnedWith in ids) }
        remove(inside)
    }

    fun emptyBin() {
        removeFolders(binnedFolders.map { it.id })
        remove(binned.map { it.id })
    }

    private fun change(ids: Collection<String>, edit: (Note) -> Note) {
        for (i in notes.indices) if (notes[i].id in ids) notes[i] = edit(notes[i])
        save()
    }

    private fun load(json: String) {
        val (savedNotes, savedFolders) = decodeLibrary(json)
        folders.addAll(savedFolders)
        notes.addAll(savedNotes)
    }

    private fun save() {
        val bytes = encodeLibrary(notes, folders)
        writer.execute { write(file, bytes) }
    }

    /**
     * Adds what a backup holds. Nothing here is removed or overwritten: a note that has changed since
     * the backup gets the backup's version beside it, and one that is in the Recycle bin comes back.
     * [ink] and [pdfs] hold the backup's handwriting and documents by note id.
     */
    fun merge(
        backupNotes: List<Note>,
        backupFolders: List<Folder>,
        ink: Map<String, ByteArray>,
        pdfs: Map<String, File>,
    ): Imported {
        var added = 0
        var restored = 0
        var folderCount = 0

        for (folder in backupFolders) {
            val i = folders.indexOfFirst { it.id == folder.id }
            if (i < 0) {
                folders.add(folder.copy(deleted = 0, binnedWith = null))
                folderCount++
            } else if (folders[i].deleted != 0L) {
                folders[i] = folders[i].copy(deleted = 0, binnedWith = null, parentId = folder.parentId)
                folderCount++
            }
        }
        // A folder whose parent is missing, or that would end up inside itself, comes back at the top.
        for (i in folders.indices) {
            val seen = hashSetOf(folders[i].id)
            var parent = folders[i].parentId
            while (parent != null && seen.add(parent)) parent = folder(parent)?.parentId
            val lost = folders[i].parentId != null && folder(folders[i].parentId) == null
            if (folders[i].deleted == 0L && (parent != null || lost)) folders[i] = folders[i].copy(parentId = null)
        }

        for (saved in backupNotes) {
            val strokes = ink[saved.id]?.let { DataInputStream(ByteArrayInputStream(it)).readInk() }.orEmpty()
            val incoming = saved.copy(
                folderId = saved.folderId?.takeIf { folder(it) != null }, deleted = 0, binnedWith = null,
            )
            var target = incoming
            var here = note(incoming.id)
            if (here != null && !sameContent(here, incoming, ink[saved.id])) {
                // The same id every time, so importing twice does not make a second copy.
                val id = "${saved.id}-b${saved.modified}"
                target = incoming.copy(id = id, title = incoming.displayName() + " (from backup)")
                here = note(id)
            }
            if (here == null) {
                if (target.ink > 0) putInk(target.id, strokes)
                pdfs[saved.id]?.let { if (!pdfFile(target.id).exists()) it.copyTo(pdfFile(target.id)) }
                notes.add(target)
                added++
            } else if (here.deleted != 0L) {
                val i = notes.indexOf(here)
                notes[i] = here.copy(deleted = 0, binnedWith = null, folderId = incoming.folderId)
                restored++
            }
        }
        save()
        return Imported(added, restored, folderCount)
    }

    /**
     * Adds notes brought over from another app, into [home]. A note that is already here is left as it
     * is, and one in the Recycle bin comes back. One that has not been edited since it was brought over
     * is brought up to date, and so are those in [redrawn], whose pages have been drawn again.
     */
    fun addImported(incoming: List<Note>, home: Folder?, redrawn: Set<String>): Imported {
        var added = 0
        var restored = 0
        var tidied = 0
        var moved = 0
        for (note in incoming) {
            val i = notes.indexOfFirst { it.id == note.id }
            if (i < 0) {
                notes.add(note.copy(folderId = home?.id))
                added++
            } else if (notes[i].deleted != 0L) {
                notes[i] = notes[i].copy(deleted = 0, binnedWith = null, folderId = home?.id)
                restored++
            } else if (untouched(notes[i])) {
                val fresh = notes[i].copy(
                    title = note.title, body = note.body, styles = note.styles, align = note.align, pdf = note.pdf,
                )
                if (fresh != notes[i] || note.id in redrawn) tidied++
                notes[i] = fresh
            }
            // Brought over earlier into the common folder: it goes to the one chosen now. A note put elsewhere
            // by hand stays where it was put.
            val now = notes.indexOfFirst { it.id == note.id }
            if (i >= 0 && notes[now].deleted == 0L && notes[now].folderId == note.folderId && note.folderId != home?.id) {
                notes[now] = notes[now].copy(folderId = home?.id)
                moved++
            }
        }
        var made = 0
        if (added + restored + tidied + moved > 0) {
            val i = if (home == null) -2 else folders.indexOfFirst { it.id == home.id }
            if (home == null) {
                // Into the main list: no folder is needed.
            } else if (i < 0) {
                folders.add(home)
                made = 1
            } else if (folders[i].deleted != 0L) {
                folders[i] = folders[i].copy(deleted = 0, binnedWith = null, parentId = null)
            }
            save()
        }
        return Imported(added, restored, made, tidied, moved)
    }

    /** Whether a note is still as it was when it was brought over from another app. */
    fun untouched(note: Note) = note.modified == note.created && note.ink == 0

    private fun sameContent(here: Note, saved: Note, savedInk: ByteArray?) =
        here.title == saved.title && here.body == saved.body && here.styles == saved.styles &&
            here.align == saved.align && here.textSize == saved.textSize && here.template == saved.template &&
            here.splitPages == saved.splitPages && here.landscape == saved.landscape && here.pdf == saved.pdf &&
            inkBytes(ink(here)).contentEquals(savedInk ?: inkBytes(emptyList()))
}

/** How much an imported backup brought in. */
data class Imported(val notes: Int, val restored: Int, val folders: Int, val tidied: Int = 0, val moved: Int = 0)

/** Handwriting as it is stored in a file. */
fun inkBytes(strokes: List<InkStroke>): ByteArray =
    ByteArrayOutputStream().also { DataOutputStream(it).writeInk(strokes) }.toByteArray()

private fun JSONObject.textOrNull(key: String) = optString(key).ifEmpty { null }

/** Reads what [encodeLibrary] wrote. */
fun decodeLibrary(json: String): Pair<List<Note>, List<Folder>> {
    val root = JSONObject(json)
    val f = root.getJSONArray("folders")
    val folders = (0 until f.length()).map { i ->
        f.getJSONObject(i).let {
            Folder(
                it.getString("id"), it.getString("name"), it.getInt("color"), it.textOrNull("parent"),
                it.optLong("deleted"), it.textOrNull("with"),
            )
        }
    }
    val n = root.getJSONArray("notes")
    val notes = (0 until n.length()).map { i ->
        n.getJSONObject(i).let {
            Note(
                it.getString("id"), it.getString("title"), it.getString("body"),
                it.textOrNull("folder"), it.getInt("size"),
                it.getLong("created"), it.getLong("modified"), it.getLong("deleted"),
                styles = loadStyles(it.optJSONArray("styles")),
                align = it.optInt("align"),
                ink = it.optInt("ink"),
                favourite = it.optBoolean("fav"),
                binnedWith = it.textOrNull("with"),
                template = it.optInt("template"),
                // Notes brought over from Samsung Notes are shown in pages, as there.
                splitPages = it.optBoolean("split") || it.getString("id").let { id -> id.startsWith("sn-") || id.startsWith("st-") },
                landscape = it.optBoolean("landscape"),
                pdf = it.optInt("pdf"),
            )
        }
    }
    return notes to folders
}

/** The notes and folders as the text they are saved as. */
fun encodeLibrary(notes: List<Note>, folders: List<Folder>): ByteArray {
    val root = JSONObject()
    root.put("folders", JSONArray(folders.map {
        JSONObject().put("id", it.id).put("name", it.name).put("color", it.color).put("parent", it.parentId ?: "")
            .put("deleted", it.deleted).put("with", it.binnedWith ?: "")
    }))
    root.put("notes", JSONArray(notes.map {
        JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)
            .put("folder", it.folderId ?: "").put("size", it.textSize)
            .put("created", it.created).put("modified", it.modified).put("deleted", it.deleted)
            .put("styles", saveStyles(it.styles)).put("align", it.align).put("ink", it.ink).put("fav", it.favourite)
            .put("with", it.binnedWith ?: "").put("template", it.template).put("split", it.splitPages)
            .put("landscape", it.landscape).put("pdf", it.pdf)
    }))
    return root.toString().toByteArray(Charsets.UTF_8)
}

// Each run is [start, end, flags, colour, highlight, size]; 0 means none.
private fun loadStyles(runs: JSONArray?): List<StyleRun> = (0 until (runs?.length() ?: 0)).map { i ->
    val r = runs!!.getJSONArray(i)
    val flags = r.getInt(2)
    StyleRun(
        r.getInt(0), r.getInt(1),
        CharStyle(
            flags and 1 != 0, flags and 2 != 0, flags and 4 != 0, flags and 8 != 0,
            r.getInt(3).takeIf { it != 0 }, r.getInt(4).takeIf { it != 0 }, r.getInt(5).takeIf { it != 0 },
        ),
    )
}

private fun saveStyles(runs: List<StyleRun>) = JSONArray(runs.map {
    val s = it.style
    val flags = (if (s.bold) 1 else 0) + (if (s.italic) 2 else 0) + (if (s.underline) 4 else 0) + (if (s.strike) 8 else 0)
    JSONArray(listOf(it.start, it.end, flags, s.color ?: 0, s.highlight ?: 0, s.size ?: 0))
})
