package com.mynotes.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Our own outline icons on a 24x24 grid. */
object Icons {
    private fun icon(path: String, width: Float = 1.7f): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = PathParser().parsePathString(path).toNodes(),
                stroke = SolidColor(Color.White),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()

    val menu = icon("M4 6h16 M4 12h16 M4 18h16")
    val importPdf = icon("M11 21H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h7l5 5v4 M14 3v5h5 M17 15v6 M14 18h6 M8.500 13h6 M8.500 16.500h3")
    val search = icon("M10.5 4a6.5 6.5 0 1 1 0 13a6.5 6.5 0 1 1 0-13z M15.5 15.5L20 20")
    val more = icon("M12 5v0.1 M12 12v0.1 M12 19v0.1", 2.8f)
    val back = icon("M15 4L7 12l8 8")
    val compose = icon("M12 4H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-6 M17.5 3.5a2 2 0 0 1 3 3L12 15l-4 1l1-4z")
    val gear = icon("M10 3h4l0.6 2.6l1.8 1l2.5-0.8l2 3.5l-1.9 1.8v1.8l1.9 1.8l-2 3.5l-2.5-0.8l-1.8 1L14 21h-4l-0.6-2.6l-1.8-1l-2.5 0.8l-2-3.5l1.9-1.8v-1.8L3.1 9.300l2-3.5l2.5 0.8l1.8-1z M12 9a3 3 0 1 1 0 6a3 3 0 1 1 0-6z")
    val notebook = icon("M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z M5 8h3 M5 12h3 M5 16h3")
    val trash = icon("M4 6h16 M9 6V3.500h6V6 M6 6l1 14.5h10L18 6 M10 10v7 M14 10v7")
    val folder = icon("M3 7a2 2 0 0 1 2-2h4l2.500 2.500H19a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val foldersOpen = icon("M7 6V5a1 1 0 0 1 1-1h3l2 2h6a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2 M3 9a1.5 1.5 0 0 1 1.5-1.5H8L10 9.500h5.500a1.500 1.500 0 0 1 1.500 1.500v7.500A1.500 1.500 0 0 1 15.500 20h-11A1.500 1.500 0 0 1 3 18.500z M7.500 13l2.500 2.500l2.500-2.500")
    val foldersClosed = icon("M7 6V5a1 1 0 0 1 1-1h3l2 2h6a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2 M3 9a1.5 1.5 0 0 1 1.5-1.5H8L10 9.500h5.500a1.500 1.500 0 0 1 1.500 1.500v7.500A1.500 1.500 0 0 1 15.500 20h-11A1.500 1.500 0 0 1 3 18.500z M8.500 12l2.500 2.500l-2.500 2.500")
    val expand = icon("M6 9.500l6 6l6-6")
    val collapse = icon("M6 14.500l6-6l6 6")
    val sort = icon("M6 5v14 M3.500 16.500L6 19l2.500-2.500 M12 6h9 M12 11h6 M12 16h4")
    val toTop = icon("M6 6.500h12 M6 17l6-6l6 6", 2f)
    val up = icon("M12 20V5 M6 11l6-6l6 6")
    val down = icon("M12 4v15 M6 13l6 6l6-6")
    val undo = icon("M8 5L4 9l4 4 M4 9h11a5 5 0 0 1 5 5v5")
    val redo = icon("M16 5l4 4l-4 4 M20 9H9a5 5 0 0 0-5 5v5")
    val book = icon("M12 6c-2-1.500-5-1.500-8-0.500v13c3-1 6-1 8 0.500c2-1.500 5-1.500 8-0.500v-13c-3-1-6-1-8 0.500z M12 6v13")
    val close = icon("M6 6l12 12 M18 6L6 18")
    val share = icon("M17 3.500a2.500 2.500 0 1 1 0 5a2.500 2.500 0 1 1 0-5z M6 9.500a2.500 2.500 0 1 1 0 5a2.500 2.500 0 1 1 0-5z M17 15.500a2.500 2.500 0 1 1 0 5a2.500 2.500 0 1 1 0-5z M8.300 11l6.400-3.800 M8.300 13l6.400 3.800")
    val moveTo = icon("M3 7a2 2 0 0 1 2-2h4l2.500 2.500H19a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z M8.500 13h7 M13 10.500l2.500 2.500l-2.500 2.500")
    val rename = icon("M4 20l1 -4L16.5 4.5a2 2 0 0 1 3 3L8 19z M14.5 6.5l3 3")
    val palette = icon("M12 3a9 9 0 1 0 0 18c1.5 0 2 -1 1.5 -2.2c-0.6 -1.4 0.2 -2.8 1.8 -2.8H18a3 3 0 0 0 3 -3c0 -5.5 -4 -10 -9 -10z M7.5 12v0.1 M9 8v0.1 M13.5 7v0.1 M17 10v0.1")
    val restore = icon("M5 12a7 7 0 1 0 2.500-5.400 M7 3v4h4")
    val keyboard = icon("M4 6h16a1.500 1.500 0 0 1 1.500 1.500v9A1.500 1.500 0 0 1 20 18H4a1.500 1.500 0 0 1-1.500-1.500v-9A1.500 1.500 0 0 1 4 6z M6 10v0.1 M10 10v0.1 M14 10v0.1 M18 10v0.1 M8 14.500h8")
    val pen = icon("M16 3l5 5L11 18c-2 1-4 2-7 1c1-1 1-3 2-5z M13 6l5 5")
    val marker = icon("M15 3l6 6l-8 8H9l-2-2v-4z M7 15l-3 3h5l1-1")
    val eraser = icon("M14 4l6 6l-9 9H8l-4-4a1.500 1.500 0 0 1 0-2z M9 9l6 6")
    val lasso = icon("M4 8V6a2 2 0 0 1 2-2h2 M11 4h2 M16 4h2a2 2 0 0 1 2 2v2 M20 11v2 M20 16v2a2 2 0 0 1-2 2h-2 M13 20h-2 M8 20H6a2 2 0 0 1-2-2v-2 M4 13v-2")
    val numbers = icon("M10 6h11 M10 12h11 M10 18h11 M4 4.500h1V8 M3.500 10.500h2l-2 3h2 M3.500 16h2l-1.200 1.500c1.800 0 1.700 2.500-0.800 2.200")
    val bullets = icon("M9 6h12 M9 12h12 M9 18h12 M4 6v0.1 M4 12v0.1 M4 18v0.1", 2.2f)
    val alignLeft = icon("M4 6h16 M4 12h9 M4 18h13")
    val alignCenter = icon("M4 6h16 M8 12h8 M6 18h12")
    val alignRight = icon("M4 6h16 M11 12h9 M7 18h13")
    val indent = icon("M4 5h16 M11 10h9 M11 14h9 M4 19h16 M4 9l3 3l-3 3")
    val outdent = icon("M4 5h16 M11 10h9 M11 14h9 M4 19h16 M7 9l-3 3l3 3")
    val checkbox = icon("M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z M8 12l3 3l5-6")
}
