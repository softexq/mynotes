package com.mynotes.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** Sends the typed text, a picture of each note's handwriting, and imported PDFs with what was written on them. */
fun shareNotes(context: Context, store: Store, notes: List<Note>) {
    if (notes.isEmpty()) return
    // Read on this thread; the pictures and PDFs are made on another, as they can take a while.
    val jobs = notes.map { Triple(it, store.ink(it), store.pdfFile(it.id)) }
    val main = Handler(Looper.getMainLooper())

    thread {
        runCatching { build(context, jobs) }
            .onSuccess { send -> if (send != null) main.post { context.startActivity(Intent.createChooser(send, null)) } }
            .onFailure { main.post { Toast.makeText(context, "Could not share", Toast.LENGTH_SHORT).show() } }
    }
}

private fun build(context: Context, jobs: List<Triple<Note, List<InkStroke>, File>>): Intent? {
    val text = jobs.map { it.first }.filter { it.pdf == 0 }
        .map { listOf(it.title, it.body).filter(String::isNotBlank).joinToString("\n") }
        .filter(String::isNotBlank).joinToString("\n\n")
    val folder = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
    val files = ArrayList<File>()
    jobs.forEachIndexed { i, (note, ink, source) ->
        if (note.pdf > 0) {
            // One folder each, so two documents with the same name stay apart.
            val name = note.displayName().replace(Regex("[\\\\/:*?\"<>|\\n]"), "_").take(80)
            val file = File(File(folder, "${i + 1}").apply { mkdirs() }, "$name.pdf")
            if (ink.isEmpty()) source.copyTo(file) else writePdf(source, ink, file)
            files.add(file)
        } else if (ink.isNotEmpty()) {
            val file = File(folder, "handwriting-${i + 1}.png")
            file.outputStream().use { picture(ink).compress(Bitmap.CompressFormat.PNG, 100, it) }
            files.add(file)
        }
    }
    if (text.isEmpty() && files.isEmpty()) return null

    val uris = ArrayList<Uri>(files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) })
    val send = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
    send.type = when {
        files.isEmpty() -> "text/plain"
        files.all { it.extension == "png" } -> "image/png"
        files.all { it.extension == "pdf" } -> "application/pdf"
        else -> "*/*"
    }
    if (text.isNotEmpty()) send.putExtra(Intent.EXTRA_TEXT, text)
    if (uris.size == 1) send.putExtra(Intent.EXTRA_STREAM, uris[0])
    if (uris.size > 1) send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return send
}

private fun DrawOn(canvas: android.graphics.Canvas, width: Float, height: Float, draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(canvas), Size(width, height), draw)
}

/** A copy of the imported PDF with the handwriting on its pages. */
private fun writePdf(source: File, ink: List<InkStroke>, target: File) {
    val pages = PdfPages(source)
    val document = PdfDocument()
    try {
        // Page pictures are all held until the file is written, so long documents get less detail.
        val points = pages.sizes.sumOf { it.width.toLong() * it.height }
        val detail = minOf(2f, sqrt(50_000_000f / points))
        var top = 0f
        pages.sizes.forEachIndexed { i, size ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(size.width, size.height, i + 1).create())
            val image = pages.render(i, (size.width * detail).toInt())!!
            page.canvas.drawBitmap(image, null, Rect(0, 0, size.width, size.height), Paint(Paint.FILTER_BITMAP_FLAG))
            val unit = size.width / PAGE_WIDTH
            val height = PAGE_WIDTH * size.height / size.width
            val here = ink.filter { stroke -> (0 until stroke.count).any { stroke.y(it) in top..top + height } }
            page.canvas.translate(0f, -top * unit)
            DrawOn(page.canvas, size.width.toFloat(), size.height.toFloat()) { here.forEach { drawInk(it, unit) } }
            document.finishPage(page)
            top += height + PDF_GAP
        }
        target.outputStream().use { document.writeTo(it) }
    } finally {
        document.close()
        pages.close()
    }
}

private fun picture(ink: List<InkStroke>): Bitmap {
    val width = 1080
    val unit = width / PAGE_WIDTH
    val height = (bounds(ink)[3] * unit + 40).toInt().coerceIn(1, 8000)
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
        drawRect(Colors.screen)
        ink.forEach { drawInk(it, unit) }
    }
    return image.asAndroidBitmap()
}
