package com.mynotes.app

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

/*
 * Reads the Word files that Samsung Notes makes when notes are shared. Each file is one note: its
 * name carries the title and a date, and handwriting is a see-through picture laid over the page.
 */

/** A picture on a page of the note. Places and sizes are in points. */
class Picture(val page: Int, val x: Float, val y: Float, val width: Float, val height: Float, val image: ByteArray)

class WordNote(
    val title: String,
    val date: Long,
    val body: String,
    val styles: List<StyleRun>,
    val align: Int,
    val pictures: List<Picture>,
    val pageWidth: Int,
    val pageHeight: Int,
    /** What tells this note from others. It does not change when the way of tidying the text does. */
    val identity: String,
)

/** Samsung writes ordinary text at this size, in half points. It becomes the app's ordinary size. */
private const val USUAL_SIZE = 61
private const val APP_SIZE = 17

/** A shared file may come from any app, so there is a limit to what is taken into memory. */
private const val MAX_BYTES = 48 * 1024 * 1024

// Samsung's "black" for ordinary text on its white page. It becomes the app's ordinary colour.
private val UsualColors = setOf("252525", "000000")

private val Name = Regex("""^(.*?)\s*_(\d{6})_(\d{6})(?:\s*\(\d+\))?$""")

fun readWordNote(fileName: String, input: InputStream): WordNote {
    val parts = wantedParts(input)
    val document = xml(parts["word/document.xml"] ?: throw IOException("Not a Word file"))
    val markers = parts["word/numbering.xml"]?.let(::listMarkers).orEmpty()
    val targets = parts["word/_rels/document.xml.rels"]?.let { bytes ->
        xml(bytes).all("Relationship").associate { it.getAttribute("Id") to it.getAttribute("Target") }
    }.orEmpty()

    val size = document.all("w:pgSz").firstOrNull()
    val margin = document.all("w:pgMar").firstOrNull()
    fun twips(element: Element?, name: String, otherwise: Int) = element?.getAttribute(name)?.toIntOrNull() ?: otherwise
    val pageWidth = (twips(size, "w:w", 11900) / 20).coerceIn(100, 3000)
    val pageHeight = (twips(size, "w:h", 16840) / 20).coerceIn(100, 3000)
    val marginLeft = twips(margin, "w:left", 0) / 20f
    val marginTop = twips(margin, "w:top", 0) / 20f

    val text = StringBuilder()
    val styles = ArrayList<CharStyle>()
    fun add(piece: String, style: CharStyle) {
        text.append(piece)
        repeat(piece.length) { styles.add(style) }
    }

    val pictures = ArrayList<Picture>()
    val alignments = HashSet<Int>()
    val counters = HashMap<String, Int>()
    var breaks = 0
    var firstStartsPage = false
    // Where in the text the empty lines are that Samsung only writes to start a new page.
    val pageMarks = HashSet<Int>()

    document.all("w:p").forEachIndexed { index, paragraph ->
        val settings = paragraph.child("w:pPr")
        val startsPage = settings?.child("w:pageBreakBefore")?.on() == true
        if (startsPage) {
            breaks++
            if (index == 0) firstStartsPage = true
            val empty = settings?.child("w:numPr") == null && paragraph.all("w:t").all { it.textContent.isBlank() }
            if (empty && index > 0) pageMarks.add(text.length)
        }
        val page = (breaks - if (firstStartsPage) 1 else 0).coerceIn(0, MAX_PDF_PAGES - 1)
        if (index > 0) add("\n", Plain)

        val list = settings?.child("w:numPr")
        if (list == null) {
            counters.clear()
        } else {
            val id = list.child("w:numId")?.getAttribute("w:val").orEmpty()
            val depth = list.child("w:ilvl")?.getAttribute("w:val")?.toIntOrNull()?.coerceIn(0, 6) ?: 0
            val marker = markers[id] ?: "• "
            val written = if (marker.isEmpty()) {
                val next = (counters[id] ?: 0) + 1
                counters[id] = next
                "$next. "
            } else {
                marker
            }
            add("    ".repeat(depth) + written, Plain)
        }

        var typed = false
        for (run in paragraph.all("w:r")) {
            // Samsung puts the highlight colour in a second block of settings, so all of them are read.
            val style = styleOf(run.children().filter { it.tagName == "w:rPr" }.flatMap { it.children() })
            for (part in run.children()) {
                when (part.tagName) {
                    "w:t" -> add(part.textContent, style).also { typed = typed || part.textContent.isNotBlank() }
                    "w:tab" -> add("    ", style)
                    "w:cr" -> add("\n", style)
                    "w:br" -> if (part.getAttribute("w:type") != "page") add("\n", style)
                }
            }
        }
        if (typed) {
            alignments.add(
                when (settings?.child("w:jc")?.getAttribute("w:val")) {
                    "center" -> 1
                    "right", "end" -> 2
                    else -> 0
                }
            )
        }

        for (frame in paragraph.all("wp:anchor") + paragraph.all("wp:inline")) {
            val id = frame.all("a:blip").firstOrNull()?.getAttribute("r:embed") ?: continue
            val image = parts["word/" + targets[id].orEmpty().removePrefix("/word/")] ?: continue
            val extent = frame.child("wp:extent") ?: continue
            fun points(value: String?) = (value?.trim()?.toLongOrNull() ?: 0L) / 12700f
            fun place(name: String, margin: Float): Float {
                val position = frame.child(name) ?: return margin
                val from = if (position.getAttribute("relativeFrom") == "page") 0f else margin
                return from + points(position.child("wp:posOffset")?.textContent)
            }
            pictures.add(
                Picture(
                    page, place("wp:positionH", marginLeft), place("wp:positionV", marginTop),
                    points(extent.getAttribute("cx")), points(extent.getAttribute("cy")), image,
                )
            )
        }
    }

    val length = text.toString().trimEnd().length
    val base = fileName.removeSuffix(".docx")
    val named = Name.find(base)
    val date = named?.let {
        runCatching { SimpleDateFormat("yyMMddHHmmss", Locale.US).parse(it.groupValues[2] + it.groupValues[3])?.time }.getOrNull()
    }
    // "Notes" is what Samsung calls the file of a note that has no title.
    val title = if (named == null) base else named.groupValues[1].trim().takeUnless { it == "Notes" }.orEmpty()

    val when_ = date ?: System.currentTimeMillis()
    val identity = "$title\u0000$when_\u0000${text.substring(0, length)}\u0000${compress(styles.subList(0, length))}"

    // The page marks go, and so do empty lines above the first thing written.
    var kept = (0 until length).filterNot { it in pageMarks }
    val first = kept.indexOfFirst { !text[it].isWhitespace() }
    if (first >= 0) {
        var start = first
        while (start > 0 && text[kept[start - 1]] != '\n') start--
        kept = kept.subList(start, kept.size)
    }

    return WordNote(
        title, when_, String(CharArray(kept.size) { text[kept[it]] }), compress(kept.map { styles[it] }),
        alignments.singleOrNull() ?: 0, pictures, pageWidth, pageHeight, identity,
    )
}

private fun styleOf(settings: List<Element>): CharStyle {
    fun setting(name: String) = settings.firstOrNull { it.tagName == name }
    fun has(name: String) = setting(name)?.on() == true
    fun colour(value: String?, usual: Set<String>) = value?.uppercase()
        ?.takeIf { it.length == 6 && it !in usual }
        ?.toIntOrNull(16)?.let { it or (0xFF shl 24) }
    val size = setting("w:sz")?.getAttribute("w:val")?.toIntOrNull()
        ?.let { (it * APP_SIZE / USUAL_SIZE.toFloat()).roundToInt().coerceIn(8, 72) }
    return CharStyle(
        bold = has("w:b"),
        italic = has("w:i"),
        underline = has("w:u"),
        strike = has("w:strike"),
        color = colour(setting("w:color")?.getAttribute("w:val"), UsualColors),
        highlight = colour(setting("w:shd")?.getAttribute("w:fill"), setOf("FFFFFF")),
        size = size?.takeIf { it != APP_SIZE },
    )
}

/** A setting such as bold is on when it is there, unless it says otherwise. */
private fun Element.on() = getAttribute("w:val") !in setOf("false", "0", "none")

/** What each list starts its lines with; empty means it counts. */
private fun listMarkers(bytes: ByteArray): Map<String, String> {
    val document = xml(bytes)
    val kinds = document.all("w:abstractNum").associate { list ->
        val level = list.all("w:lvl").firstOrNull()
        val symbol = level?.child("w:lvlText")?.getAttribute("w:val").orEmpty()
        val format = level?.child("w:numFmt")?.getAttribute("w:val")
        list.getAttribute("w:abstractNumId") to when {
            "☑" in symbol -> "☑ "
            "☐" in symbol -> "☐ "
            format == "bullet" || format == "none" -> "• "
            else -> ""
        }
    }
    return document.all("w:num").associate {
        it.getAttribute("w:numId") to (kinds[it.child("w:abstractNumId")?.getAttribute("w:val")] ?: "• ")
    }
}

private fun wantedParts(input: InputStream): Map<String, ByteArray> {
    val parts = HashMap<String, ByteArray>()
    var taken = 0
    val chunk = ByteArray(16 * 1024)
    ZipInputStream(input).use { zip ->
        while (true) {
            val name = (zip.nextEntry ?: break).name
            val wanted = name == "word/document.xml" || name == "word/numbering.xml" ||
                name == "word/_rels/document.xml.rels" || name.startsWith("word/media/")
            if (!wanted) continue
            val bytes = ByteArrayOutputStream()
            while (true) {
                val n = zip.read(chunk)
                if (n < 0) break
                taken += n
                if (taken > MAX_BYTES) throw IOException("The note is too large")
                bytes.write(chunk, 0, n)
            }
            parts[name] = bytes.toByteArray()
        }
    }
    return parts
}

private fun xml(bytes: ByteArray): Element {
    // Document types can make a small file grow without end, and Word files have none.
    if ("<!DOCTYPE" in String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8)) throw IOException("Not a Word file")
    return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
}

private fun Element.all(name: String): List<Element> {
    val found = getElementsByTagName(name)
    return (0 until found.length).map { found.item(it) as Element }
}

private fun Element.children(): List<Element> {
    val nodes = childNodes
    return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
}

private fun Element.child(name: String) = children().firstOrNull { it.tagName == name }
