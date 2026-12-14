package com.mynotes.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Longer documents would not fit in one scrolling page. */
const val MAX_PDF_PAGES = 150

/** The space between two pages of a PDF, in page units. */
const val PDF_GAP = 16f

/** An open PDF. Android allows one page at a time, so rendering is synchronized. */
class PdfPages(file: File) {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(descriptor)
    private var closed = false

    /** Each page's size in points. */
    val sizes: List<Size> = (0 until minOf(renderer.pageCount, MAX_PDF_PAGES + 1)).map { i ->
        renderer.openPage(i).use { Size(it.width, it.height) }
    }

    /** The height of all pages and the gaps between them, in page units. */
    val length get() = sizes.sumOf { (PAGE_WIDTH * it.height / it.width + PDF_GAP).toDouble() }.toFloat()

    @Synchronized
    fun render(index: Int, width: Int): Bitmap? {
        if (closed || index !in sizes.indices) return null
        val size = sizes[index]
        val height = (width.toLong() * size.height / size.width).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        renderer.openPage(index).use { it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        return bitmap
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        renderer.close()
        descriptor.close()
    }
}

/** Copies a picked PDF into the app and makes the note for it. Call off the main thread. */
fun importPdf(context: Context, store: Store, uri: Uri, folderId: String?): Result<Note> {
    val id = UUID.randomUUID().toString()
    val file = store.pdfFile(id)
    return runCatching {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("The file cannot be read")
        input.use { from -> file.outputStream().use { from.copyTo(it) } }
        val pages = PdfPages(file)
        val count = pages.sizes.size
        pages.close()
        require(count > 0) { "The PDF has no pages" }
        require(count <= MAX_PDF_PAGES) { "PDFs over $MAX_PDF_PAGES pages are not supported" }

        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        val title = name?.removeSuffix(".pdf")?.removeSuffix(".PDF")?.takeIf { it.isNotBlank() }
            ?: ("PDF " + SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date()))
        Note(id = id, title = title, folderId = folderId, pdf = count)
    }.onFailure { file.delete() }
}

/** The pages under one another. Only those near the screen are kept as pictures. */
@Composable
fun PdfView(pages: PdfPages, scroll: ScrollState, viewport: Int, width: Int, zoom: Float = 1f) {
    val density = LocalDensity.current
    Column(Modifier.fillMaxWidth()) {
        var top = 0f
        pages.sizes.forEachIndexed { i, size ->
            val from = top
            val height = width.toFloat() * size.height / size.width
            val gap = width * PDF_GAP / PAGE_WIDTH
            val near by remember(from, height, viewport) {
                derivedStateOf { from < scroll.value + 2 * viewport && from + height > scroll.value - viewport }
            }
            val wanted = near
            // A page looked at closely is drawn finer, up to twice.
            val pixels = if (zoom > 1.2f) minOf((width * minOf(zoom, 2f)).toInt(), 2160) else minOf(width, 1600)
            val image by produceState<Bitmap?>(null, pages, i, wanted, pixels) {
                value = if (wanted) {
                    withContext(Dispatchers.IO) { runCatching { pages.render(i, pixels) }.getOrNull() }
                } else {
                    null
                }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(size.width.toFloat() / size.height).background(Color.White)) {
                image?.let { Image(it.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
            }
            Spacer(Modifier.height(with(density) { gap.toDp() }))
            top += height + gap
        }
    }
}

private val thumbnails = LruCache<String, Bitmap>(24)

/** For when a note's pages have been written again. */
fun forgetThumbnail(id: String) {
    thumbnails.remove(id)
}

/** A dark handwriting page takes the card's grey, so that its card shows like the others. */
private fun greyIfDark(page: Bitmap) {
    if (page.getPixel(0, 0) != android.graphics.Color.BLACK) return
    val pixels = IntArray(page.width * page.height)
    page.getPixels(pixels, 0, page.width, 0, 0, page.width, page.height)
    val grey = Colors.card.toArgb()
    for (i in pixels.indices) if (pixels[i] == android.graphics.Color.BLACK) pixels[i] = grey
    page.setPixels(pixels, 0, page.width, 0, 0, page.width, page.height)
}

/** The first page, for the note's card. */
@Composable
fun PdfThumbnail(id: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val image by produceState(thumbnails.get(id), id) {
        value = thumbnails.get(id) ?: withContext(Dispatchers.IO) {
            runCatching {
                val pages = PdfPages(File(File(context.filesDir, "pdf"), id))
                try {
                    pages.render(0, 360)?.also(::greyIfDark)
                } finally {
                    pages.close()
                }
            }.getOrNull()
        }?.also { thumbnails.put(id, it) }
    }
    image?.let { Image(it.asImageBitmap(), null, modifier, Alignment.TopCenter, ContentScale.FillWidth) }
}
