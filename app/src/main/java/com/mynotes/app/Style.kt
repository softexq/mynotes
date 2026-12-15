package com.mynotes.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** All colors. Change a value here and it changes everywhere. */
object Colors {
    val screen = Color(0xFF010101)
    /** Around a page that is shown smaller than the window. */
    val offPage = Color(0xFF252525)
    val card = Color(0xFF171717)
    /** The page number at the corner of a long note. */
    val pageNumber = Color(0xFF5A5A5A)
    /** Behind the word that was searched for, where it is in a note. */
    val searched = Color(0xFFCA6753)
    /** The text of a note, a little softer than the rest of the writing. */
    val noteText = Color(0xFFDADADA)
    val noteLink = Color(0xFF0054FF)
    /** The number at the bottom of each page. */
    val pageFooter = Color(0xFF4D4D52)
    val drawer = Color(0xFF171717)
    val drawerSelected = Color(0xFF3A3A3A)
    val manageButton = Color(0xFF343434)
    val fab = Color(0xFF3A3A3D)
    val menu = Color(0xFF272727)
    val bar = Color(0xFF252525)
    val tileBorder = Color(0xFF4C4C4E)
    val chipBorder = Color(0xFF666666)
    val divider = Color(0xFF525252)
    val text = Color(0xFFFAFAFA)
    val textGrey = Color(0xFF999999)
    val accent = Color(0xFFF4684A)
    val popup = Color(0xFF252528)
    val danger = Color(0xFFE5483D)
    val link = Color(0xFF5B9DFF)
    val cardDivider = Color(0xFF3A3A3A)
    val switchOff = Color(0xFF5A5A5A)
    val paperLine = Color(0xFF2C2C2C)
    val pageBreak = Color(0xFF222222)

    val folders = listOf(
        Color(0xFF5485EE), Color(0xFF009E7C), Color(0xFFFF7043), Color(0xFF939393),
        Color(0xFFFF4133), Color(0xFFFFC107), Color(0xFFBB5FCB), Color(0xFF8BC34A),
        Color(0xFF47D6DC), Color(0xFFF6B7B4), Color(0xFFA4BDFD), Color(0xFF7E6967),
    )

    /** The order the colours are offered in, as positions in [folders]. */
    val folderOrder = listOf(3, 4, 2, 5, 7, 1, 8, 9, 6, 10, 0, 11)
    const val defaultFolder = 3
}

/**
 * Positions and sizes, measured on the original at 1080x2340 (1 dp = 3.075 px).
 * The comment on each block is the element's name in the original's layout.
 */
object Sizes {
    // appbar_layout / toolbar
    val appbarExpanded = 295.dp
    val toolbarHeight = 72.dp
    val titleTop = 97.dp
    val titleExpanded = 31.sp
    val subtitle = 16.sp
    val titleCollapsed = 22.sp
    val menuIconCenter = 36.dp
    val searchIconFromRight = 72.dp
    val importIconFromRight = 113.dp
    val moreIconFromRight = 37.dp

    // sub_folder_list_item
    val folderTileWidth = 71.5.dp
    val folderTileHeight = 56.dp
    val folderTileGap = 10.dp

    // noteslist_recyclerview / thumbnail_container
    val gridPadding = 18.dp
    val gridGap = 18.dp
    val cardAspect = 456f / 642f
    val cardRadius = 12.dp
    val cardPadding = 16.dp
    val cardText = 13.5.sp
    val cardTitle = 15.5.sp
    val cardDate = 13.sp
    val cardRowGap = 40.dp
    val cardFade = 21.dp

    // inflate_note_fab
    val fab = 56.dp
    val fabMargin = 24.dp

    // The arrow that jumps back to the top of the list.
    val topButton = 39.dp
    val topButtonBottom = 20.dp

    // drawer_recyclerview
    val drawerWidth = 296.dp
    val drawerTop = 16.dp
    val drawerHeader = 64.dp
    val drawerRow = 53.dp
    val drawerInset = 8.dp
    val drawerIconCenter = 33.dp
    val drawerTextStart = 64.dp
    val drawerIndent = 30.dp
    val drawerCountEnd = 30.dp
    val drawerText = 18.sp
    val drawerCount = 14.sp
}

/** Samsung's system font; other phones fall back to their default. */
@OptIn(ExperimentalTextApi::class)
val AppFont = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.Bold).map { Font(DeviceFontFamilyName("sec"), it) }
)
