package com.mynotes.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/*
 * What Samsung Notes can hand over besides a Word file: its own file, a PDF, a PowerPoint file, pictures of the
 * pages and a text file. Word keeps the most (styles, handwriting); the others are read as well as they can be.
 */

const val WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
const val POWERPOINT = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
const val PDF = "application/pdf"
const val SAMSUNG_FILE = "application/sdoc"
const val PLAIN = "text/plain"

/** One thing another app shared: a file, or only some text. */
class Incoming(val uri: Uri? = null, val text: String? = null, val title: String = "")

/** The kinds of file that can be brought in. */
enum class Kind { Word, Pdf, PowerPoint, Samsung, Plain, Picture }

/** What a shared file is, from its type and, if that says nothing, its name. */
fun kindOf(type: String?, name: String): Kind? = when {
    type == WORD -> Kind.Word
    type == PDF -> Kind.Pdf
    type == POWERPOINT -> Kind.PowerPoint
    type == SAMSUNG_FILE -> Kind.Samsung
    type == PLAIN -> Kind.Plain
    type != null && type.startsWith("image/") -> Kind.Picture
    else -> when (name.substringAfterLast('.', "").lowercase()) {
        "docx" -> Kind.Word
        "pdf" -> Kind.Pdf
        "pptx" -> Kind.PowerPoint
        "sdocx" -> Kind.Samsung
        "txt" -> Kind.Plain
        "jpg", "jpeg", "png", "webp" -> Kind.Picture
        else -> null
    }
}

fun isAcceptedType(type: String?) =
    type != null && (type in setOf(WORD, PDF, POWERPOINT, SAMSUNG_FILE, PLAIN) || type.startsWith("image/"))

/** A title and the day a note was made, as Samsung puts them in the name of a file: "Title_240131_154500". */
class NameParts(val title: String, val date: Long?)

private val SamsungName = Regex("""^(.*?)\s*_(\d{6})_(\d{6})(?:_\d+)?(?:\s*\(\d+\))?$""")

fun nameParts(fileName: String): NameParts {
    val base = fileName.substringBeforeLast('.', fileName)
    val found = SamsungName.find(base) ?: return NameParts(base.trim(), null)
    val date = runCatching {
        SimpleDateFormat("yyMMddHHmmss", Locale.US).parse(found.groupValues[2] + found.groupValues[3])?.time
    }.getOrNull()
    // "Notes" is what Samsung calls the file of a note that has no title.
    return NameParts(found.groupValues[1].trim().takeUnless { it == "Notes" }.orEmpty(), date)
}

fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }.orEmpty()

/** The bytes of a shared file; a file may come from any app, so there is a limit. */
fun readLimited(context: Context, uri: Uri): ByteArray {
    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("The file cannot be read")
    return input.use { readAll(it) }
}

private fun readAll(input: InputStream): ByteArray {
    val out = ByteArrayOutputStream()
    val chunk = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(chunk)
        if (n < 0) break
        total += n
        if (total > 48L * 1024 * 1024) throw IOException("The file is too large")
        out.write(chunk, 0, n)
    }
    return out.toByteArray()
}

fun hashOf(vararg parts: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256")
    parts.forEach { digest.update(it) }
    return digest.digest().take(10).joinToString("") { "%02x".format(it) }
}

/** The parts of a zip file by name, only those [wanted] says yes to. */
private fun zipParts(bytes: ByteArray, wanted: (String) -> Boolean): Map<String, ByteArray> {
    val parts = LinkedHashMap<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val name = (zip.nextEntry ?: break).name
            if (wanted(name)) parts[name] = readAll(zip)
        }
    }
    return parts
}

/**
 * The text of a Samsung Notes file. The file is a closed format; its text is kept as plain 16-bit characters
 * between other data, so the longest stretch of text is taken. Formatting and handwriting are lost.
 */
fun samsungFileText(bytes: ByteArray): String {
    val note = zipParts(bytes) { it == "note.note" }["note.note"] ?: throw IOException("Not a Samsung Notes file")
    fun isText(unit: Int) = when (unit) {
        0x0A, 0x09 -> true
        in 0x20..0x7E, in 0xA0..0x24F, in 0x2010..0x2027, in 0x2030..0x205E, 0x20AC, in 0x2190..0x21FF,
        in 0x2600..0x27BF, in 0xD800..0xDFFF -> true
        else -> false
    }
    var best = ""
    var bestLetters = 0
    for (alignment in 0..1) {
        // Pieces of text, with where each starts and stops.
        val pieces = ArrayList<Triple<Int, Int, String>>()
        var i = alignment
        var start = -1
        val text = StringBuilder()
        while (i + 1 < note.size) {
            val unit = (note[i].toInt() and 0xFF) or ((note[i + 1].toInt() and 0xFF) shl 8)
            if (isText(unit)) {
                if (start < 0) start = i
                text.append(unit.toChar())
            } else if (start >= 0) {
                pieces.add(Triple(start, i, text.toString()))
                text.setLength(0)
                start = -1
            }
            i += 2
        }
        if (start >= 0) pieces.add(Triple(start, i, text.toString()))
        // Pieces close to each other belong together.
        var group = StringBuilder()
        var end = -1000
        fun close() {
            val letters = group.count { it.isLetter() }
            if (letters > bestLetters) {
                bestLetters = letters
                best = group.toString()
            }
        }
        for ((from, to, piece) in pieces) {
            if (piece.length < 3) continue
            if (from - end > 64) {
                close()
                group = StringBuilder()
            }
            group.append(piece)
            end = to
        }
        close()
    }
    // The data after the last piece of text can add a stray mark.
    return best.trim().trimEnd { !(it.isLetterOrDigit() || it in ".)]}\"'?…%") }
}

/** The words on the slides of a PowerPoint file, a line for each paragraph. */
fun slidesText(bytes: ByteArray): String {
    val slides = zipParts(bytes) { Regex("""ppt/slides/slide\d+\.xml""").matches(it) }
    val order = slides.keys.sortedBy { it.filter(Char::isDigit).toInt() }
    val lines = ArrayList<String>()
    for (name in order) {
        val data = slides.getValue(name)
        if ("<!DOCTYPE" in String(data, 0, minOf(data.size, 4096), Charsets.UTF_8)) continue
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(data)).documentElement
        val paragraphs = root.getElementsByTagName("a:p")
        for (p in 0 until paragraphs.length) {
            val texts = (paragraphs.item(p) as Element).getElementsByTagName("a:t")
            val line = (0 until texts.length).joinToString("") { texts.item(it).textContent }
            if (line.isNotBlank()) lines.add(line)
        }
    }
    return lines.joinToString("\n")
}

/** Pictures of pages, one under the other, as a PDF that can be drawn on. */
fun picturesToPdf(pictures: List<ByteArray>, file: java.io.File) {
    val document = PdfDocument()
    try {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        pictures.take(MAX_PDF_PAGES).forEachIndexed { number, data ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@forEachIndexed
            val options = BitmapFactory.Options().apply { inSampleSize = (bounds.outWidth / 1600).coerceAtLeast(1) }
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return@forEachIndexed
            val width = 595
            val height = (width.toLong() * bitmap.height / bitmap.width).toInt().coerceAtLeast(1)
            val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, number + 1).create())
            page.canvas.drawBitmap(bitmap, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
            document.finishPage(page)
            bitmap.recycle()
        }
        require(document.pages.isNotEmpty()) { "The pictures cannot be read" }
        file.outputStream().use { document.writeTo(it) }
    } finally {
        document.close()
    }
}
