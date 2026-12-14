package com.mynotes.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException

/** Where backups are saved, as the user sees it. */
const val BACKUP_FOLDER = "Download/NoteBackups"

private const val LIBRARY = "library.json"
private val EntryName = Regex("(ink|pdf)/[A-Za-z0-9_-]{1,80}")

/** Everything a backup holds, gathered from the store before the slow work starts. */
class Contents(val notes: List<Note>, val folders: List<Folder>, val ink: Map<String, ByteArray>, val pdfs: Map<String, File>)

/** Call on the main thread. What is in the Recycle bin is left out. */
fun Store.contents(): Contents {
    val kept = live.filterNot { it.isBlank }
    return Contents(
        kept,
        folders.filter { it.deleted == 0L },
        kept.filter { it.ink > 0 }.associate { it.id to inkBytes(ink(it)) },
        kept.filter { it.pdf > 0 }.associate { it.id to pdfFile(it.id) },
    )
}

/** Writes an encrypted backup into [BACKUP_FOLDER] and returns its file name. Needs no permission. */
fun exportBackup(context: Context, contents: Contents, lock: Lock, secret: String): String {
    val name = "MyNotes-" + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date()) + ".mnbackup"
    val files = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/NoteBackups")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = files.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("No file")
    try {
        val out = files.openOutputStream(uri) ?: throw IOException("No file")
        out.use { raw ->
            ZipOutputStream(encrypting(raw, lock, secret)).use { zip ->
                fun entry(path: String, write: () -> Unit) {
                    zip.putNextEntry(ZipEntry(path))
                    write()
                    zip.closeEntry()
                }
                entry(LIBRARY) { zip.write(encodeLibrary(contents.notes, contents.folders)) }
                contents.ink.forEach { (id, bytes) -> entry("ink/$id") { zip.write(bytes) } }
                contents.pdfs.forEach { (id, file) -> entry("pdf/$id") { file.inputStream().use { it.copyTo(zip) } } }
            }
        }
        files.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Throwable) {
        files.delete(uri, null, null)
        throw e
    }
    return name
}

/** How the backup at [uri] is locked. Fails with a readable message if it is not a backup. */
fun backupLock(context: Context, uri: Uri): Lock =
    (context.contentResolver.openInputStream(uri) ?: throw IOException("No file")).use { readHeader(it).lock }

/**
 * Opens the whole backup before anything is added, so a wrong password or a damaged file changes
 * nothing. The handwriting and documents wait in [staging] until they are merged.
 */
fun readBackup(context: Context, uri: Uri, secret: String, staging: File): Contents {
    staging.deleteRecursively()
    staging.mkdirs()
    var library: ByteArray? = null
    val ink = HashMap<String, ByteArray>()
    val pdfs = HashMap<String, File>()
    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No file")
    input.use { raw ->
        val header = readHeader(raw)
        val plain = decrypting(raw, header, secret)
        val zip = ZipInputStream(plain)
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == LIBRARY) {
                library = zip.readBytes()
            } else if (EntryName.matches(entry.name)) {
                val (kind, id) = entry.name.split('/')
                if (kind == "ink") ink[id] = zip.readBytes()
                else pdfs[id] = File(staging, id).also { file -> file.outputStream().use { zip.copyTo(it) } }
            }
        }
        // Read to the very end, so that every piece of the file is checked.
        val rest = ByteArray(8192)
        while (plain.read(rest) >= 0) Unit
    }
    val (notes, folders) = decodeLibrary(String(requireNotNull(library) { "This backup is damaged" }, Charsets.UTF_8))
    return Contents(notes, folders, ink, pdfs)
}

/** What to tell the user when a backup cannot be opened or written. */
fun backupProblem(error: Throwable, lock: Lock?): String {
    val wrong = generateSequence(error) { it.cause }.any { it is AEADBadTagException }
    return when {
        wrong && lock == Lock.RecoveryKey -> "That recovery key does not open this file, or the file is damaged."
        wrong -> "Wrong password, or the file is damaged."
        error is IllegalArgumentException -> error.message ?: "This backup is damaged."
        else -> "Something went wrong with the file. Check that the phone has free space and try again."
    }
}
