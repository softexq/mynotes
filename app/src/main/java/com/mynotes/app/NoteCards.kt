package com.mynotes.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The title, or the name an untitled note is listed under. */
fun Note.displayName() = title.ifBlank {
    // Empty list markers do not count as typed text.
    val typed = body.any { !it.isWhitespace() && it !in "☐☑•" }
    val kind = if (pdf > 0) "PDF" else if (ink > 0 && !typed) "Handwritten note" else "Text note"
    "$kind " + SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(created))
}

/** One note in the list, drawn the way the chosen view draws it. [selected] is null outside selection mode. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteCard(
    note: Note,
    ink: List<InkStroke>,
    selected: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    mode: ViewMode = ViewMode.GridLarge,
    daysLeft: Int? = null,
    /** Which of its two dates the card shows: the one the list is ordered by. */
    time: Long = note.modified,
) {
    val tap = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    val date = formatDate(time) + if (note.favourite) "  ★" else ""
    val shape = RoundedCornerShape(Sizes.cardRadius)

    when (mode) {
        ViewMode.Detailed -> Box(
            Modifier.fillMaxWidth().padding(bottom = 20.dp).height(187.dp).clip(shape).background(Colors.card).then(tap),
        ) {
            Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 14.dp)) {
                Text(
                    note.displayName(), color = Colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(daysLeft?.let { "$it days" } ?: date, color = Colors.textGrey, fontSize = Sizes.cardDate)
                Preview(note, ink, Sizes.cardText, 4.dp, Modifier.padding(top = 6.dp).fillMaxSize())
            }
            SelectMark(selected, Alignment.TopEnd)
        }

        ViewMode.Simple -> Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp).height(68.dp).then(tap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Colors.card).border(0.5.dp, Colors.divider, RoundedCornerShape(10.dp))) {
                Preview(note, ink, 2.6.sp, 4.dp, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(start = 20.dp)) {
                Text(
                    note.displayName(), color = Colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(daysLeft?.let { "$it days" } ?: date, color = Colors.textGrey, fontSize = Sizes.cardDate)
            }
            if (selected != null) Box { SelectMark(selected, Alignment.Center) }
        }

        else -> Column(
            Modifier.fillMaxWidth().padding(bottom = Sizes.cardRowGap).then(tap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(mode.aspect).clip(shape).background(Colors.card)
                    .border(if (selected == true) 2.dp else 0.dp, if (selected == true) Colors.accent else Colors.card, shape)
            ) {
                Preview(note, ink, Sizes.cardText, Sizes.cardPadding, Modifier.fillMaxSize())
                if (daysLeft != null) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(21.dp).background(Color(0xF0121212)),
                        Alignment.Center,
                    ) { Text("$daysLeft days", color = Colors.text, fontSize = 11.sp) }
                }
                SelectMark(selected, Alignment.TopStart)
            }
            Text(
                note.displayName(), Modifier.padding(top = 9.dp), Colors.text, fontSize = Sizes.cardTitle,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(date, color = Colors.textGrey, fontSize = Sizes.cardDate)
        }
    }
}

/** The note's text and handwriting, shrunk into a card. */
@Composable
private fun Preview(note: Note, ink: List<InkStroke>, textSize: TextUnit, padding: Dp, modifier: Modifier) {
    Box(
        modifier.drawWithContent {
            drawContent()
            // The text runs to the bottom edge and fades into the card.
            // A PDF page is a picture, so it is not faded.
            val fade = if (note.pdf > 0) 0f else Sizes.cardFade.toPx().coerceAtMost(size.height / 3)
            val top = size.height - fade
            drawRect(
                Brush.verticalGradient(listOf(Colors.card.copy(alpha = 0f), Colors.card), startY = top, endY = size.height),
                topLeft = Offset(0f, top), size = Size(size.width, fade),
            )
        }
    ) {
        if (note.pdf > 0) PdfThumbnail(note.id, Modifier.fillMaxSize())
        Text(
            annotate(note.body.take(600), note.styles, textSize.value / note.textSize),
            Modifier.fillMaxSize().padding(start = padding, top = padding, end = padding),
            Colors.text, fontSize = textSize, overflow = TextOverflow.Clip,
            lineHeight = if (note.styles.any { it.style.size != null }) TextUnit.Unspecified else textSize * 1.55f,
            textAlign = listOf(TextAlign.Left, TextAlign.Center, TextAlign.Right)[note.align],
        )
        if (ink.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) { ink.forEach { drawInk(it, size.width / PAGE_WIDTH) } }
        }
    }
}

@Composable
private fun BoxScope.SelectMark(selected: Boolean?, where: Alignment) {
    if (selected != null) Check(selected, Modifier.align(where).padding(6.dp))
}

/** The round tick used in selection mode. */
@Composable
fun Check(on: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(20.dp).clip(CircleShape).background(if (on) Colors.accent else Colors.drawerSelected)
            .border(1.dp, if (on) Colors.accent else Colors.textGrey, CircleShape),
        Alignment.Center,
    ) { if (on) Text("✓", color = Colors.text, fontSize = 13.sp, lineHeight = 14.sp) }
}
